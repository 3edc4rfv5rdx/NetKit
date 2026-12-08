package xx.netkit

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/** What came of the last send. */
sealed interface WolStatus {
    data class Sent(val device: WolDevice) : WolStatus
    data object BadMac : WolStatus
    /** Not on Wi-Fi or Ethernet: a broadcast would not reach the machine's network. */
    data object NotLocal : WolStatus
    data class Failed(val text: String?) : WolStatus
}

/**
 * Sends magic packets to the broadcast address of the phone's network, and
 * keeps every machine sent to in [AppSettings.wolDevices]. Every write to the
 * status happens on the main thread, inside the send's own job.
 */
class WolViewModel(app: Application) : AndroidViewModel(app) {

    private val _status = MutableStateFlow<WolStatus?>(null)
    val status: StateFlow<WolStatus?> = _status.asStateFlow()

    private var job: Job? = null

    /** [name] may be empty: the machine is then known by its MAC. */
    fun send(name: String, macText: String) {
        val mac = parseMac(macText)
        if (mac == null) {
            _status.value = WolStatus.BadMac
            return
        }
        send(WolDevice(name.trim(), formatMac(mac)))
    }

    fun send(device: WolDevice) {
        job?.cancel()
        // A saved device's MAC was checked when it was saved.
        val mac = parseMac(device.mac) ?: return
        val info = readConnection(getApplication())
        if (info.transport != Transport.WIFI && info.transport != Transport.ETHERNET) {
            _status.value = WolStatus.NotLocal
            return
        }
        val targets = wolTargets(info)
        _status.value = null
        job = viewModelScope.launch {
            _status.value = try {
                withContext(Dispatchers.IO) { broadcast(magicPacket(mac), targets) }
                AppSettings.rememberWolDevice(getApplication(), device)
                WolStatus.Sent(device)
            } catch (e: IOException) {
                WolStatus.Failed(e.message)
            }
        }
    }

    /** Leaving the screen forgets the last status: it opens without one next time. */
    fun clear() {
        job?.cancel()
        job = null
        _status.value = null
    }

    /**
     * The network's own broadcast address, which routers pass on to every port,
     * and the all-ones one, which some phones send only out of the Wi-Fi.
     */
    private fun wolTargets(info: ConnectionInfo): List<String> {
        val subnet = info.ipv4.firstOrNull()?.let { (address, prefix) ->
            parseIpv4(address)?.let { Ipv4Subnet(it, prefix).broadcast }
        }
        return listOfNotNull(subnet?.let(::longToIpv4), "255.255.255.255").distinct()
    }

    private fun broadcast(packet: ByteArray, targets: List<String>) {
        DatagramSocket().use { socket ->
            socket.broadcast = true
            for (target in targets) {
                // A literal: no lookup.
                socket.send(DatagramPacket(packet, packet.size, InetAddress.getByName(target), WOL_PORT))
            }
        }
    }

    override fun onCleared() {
        job?.cancel()
    }
}
