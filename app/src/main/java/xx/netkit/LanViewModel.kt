package xx.netkit

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.InetAddress

/** Why there is nothing to scan. */
enum class LanBlocker {
    /** Not on Wi-Fi or Ethernet: a mobile network or a VPN is not a LAN to sweep. */
    NOT_LOCAL,
    NO_IPV4,
}

data class LanState(
    val running: Boolean = false,
    /** "192.168.1.0/24": what is or was scanned. */
    val subnet: String? = null,
    val total: Int = 0,
    val done: Int = 0,
    val devices: List<LanDevice> = emptyList(),
    val blocker: LanBlocker? = null,
)

/**
 * Sweeps the phone's subnet: every address gets a ping and TCP connects at
 * once, and an address that answers either is asked for its names. Hosts are
 * probed [PARALLEL_HOSTS] at a time. Every write to the state happens on the
 * main thread, inside the run's own job.
 */
class LanViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(LanState())
    val state: StateFlow<LanState> = _state.asStateFlow()

    private var job: Job? = null

    /** Where the list was scrolled when the screen was left, to come back to the same place. */
    var listIndex = 0
    var listOffset = 0

    fun start() {
        stop()
        val info = readConnection(getApplication())
        if (info.transport != Transport.WIFI && info.transport != Transport.ETHERNET) {
            _state.value = LanState(blocker = LanBlocker.NOT_LOCAL)
            return
        }
        val (ownText, prefix) = info.ipv4.firstOrNull() ?: run {
            _state.value = LanState(blocker = LanBlocker.NO_IPV4)
            return
        }
        val own = parseIpv4(ownText) ?: run {
            _state.value = LanState(blocker = LanBlocker.NO_IPV4)
            return
        }
        val gateway = info.gateway?.let(::parseIpv4)
        val (subnet, range) = lanScanRange(own, prefix)
        val self = LanDevice(
            address = ownText,
            value = own,
            rttMs = null,
            names = listOfNotNull(info.deviceName),
            kind = DeviceKind.ANDROID,
            isGateway = own == gateway,
            isSelf = true,
        )
        _state.value = LanState(
            running = true,
            subnet = "${longToIpv4(subnet.network)}/${subnet.prefix}",
            total = (range.last - range.first + 1).toInt(),
            done = 0,
            devices = listOf(self),
        )
        job = viewModelScope.launch {
            try {
                sweep(range, own, gateway)
            } finally {
                _state.update { it.copy(running = false) }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    private suspend fun sweep(range: LongRange, own: Long, gateway: Long?) = coroutineScope {
        val permits = Semaphore(PARALLEL_HOSTS)
        for (value in range) {
            if (value == own) {
                _state.update { it.copy(done = it.done + 1) }
                continue
            }
            launch {
                val found = permits.withPermit { probe(value, gateway) }
                _state.update { state ->
                    state.copy(
                        done = state.done + 1,
                        devices = found?.let { withDevice(state.devices, it) } ?: state.devices,
                    )
                }
                // Names come after the device is on the list: they take up to a second more.
                if (found != null) {
                    // A literal: no lookup, no blocking.
                    val names = lanNamesOf(InetAddress.getByName(found.address))
                    val named = found.copy(
                        names = lanNames(names.mdns, names.netbios, names.dns),
                        kind = deviceKind(names, found.openPorts, found.ttl, found.isGateway, isSelf = false),
                    )
                    if (named != found) {
                        _state.update { state -> state.copy(devices = withDevice(state.devices, named)) }
                    }
                }
            }
        }
    }

    /** Ping and every TCP port at once; null when nothing at [value] answered. */
    private suspend fun probe(value: Long, gateway: Long?): LanDevice? = coroutineScope {
        val text = longToIpv4(value)
        // A literal: no lookup, no blocking.
        val address = InetAddress.getByName(text)
        val ping = async { pingOnce(address) }
        val tcp = async { tcpProbeAll(address) }
        val reply = ping.await()
        val rtt = reply?.rttMs
        val ports = tcp.await()
        val heard = ports.map { it.second }.filter { it != TcpAnswer.Silent }
        if (rtt == null && heard.isEmpty()) return@coroutineScope null
        val connectMs = heard.minOfOrNull {
            when (it) {
                is TcpAnswer.Open -> it.ms
                is TcpAnswer.Closed -> it.ms
                TcpAnswer.Silent -> Double.MAX_VALUE
            }
        }
        val open = ports.filter { it.second is TcpAnswer.Open }.map { it.first }.sorted()
        LanDevice(
            address = text,
            value = value,
            rttMs = rtt ?: connectMs,
            ttl = reply?.ttl,
            kind = deviceKind(LanNameSet(), open, reply?.ttl, value == gateway, isSelf = false),
            openPorts = open,
            isGateway = value == gateway,
        )
    }

    override fun onCleared() {
        stop()
    }

    private companion object {
        const val PARALLEL_HOSTS = 32
    }
}
