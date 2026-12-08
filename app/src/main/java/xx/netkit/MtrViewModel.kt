package xx.netkit

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetAddress

data class MtrState(
    val running: Boolean = false,
    val address: String? = null,
    /** Every TTL tried, in order; [shownHops] cuts it at the end of the path. */
    val hops: List<Hop> = emptyList(),
    val failure: PingFailure? = null,
    val failureText: String? = null,
)

/**
 * MTR: the path found the way traceroute finds it, then every hop on it pinged
 * without end, one ping process per hop, each keeping its own loss and round
 * trips. A hop that never answered its TTL probe stays silent: it is not
 * pinged, there is no address to ping.
 *
 * Every write to the state happens on the main thread, inside the run's own
 * job: a stopped run is cancelled and cannot write again.
 */
class MtrViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(MtrState())
    val state: StateFlow<MtrState> = _state.asStateFlow()

    private var job: Job? = null

    fun start(host: String) {
        stop()
        val target = host.trim()
        _state.value = MtrState(running = true)
        job = viewModelScope.launch {
            try {
                run(target)
            } finally {
                // A stopped run keeps what it gathered; the TTLs still in flight are dropped.
                _state.update { s -> s.copy(running = false, hops = s.hops.filter { it.status != HopStatus.PROBING }) }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    /** Stops the run and drops what it found: the screen opens empty next time. */
    fun clear() {
        stop()
        // The run's own last write lands on this empty state and keeps it empty.
        _state.value = MtrState()
    }

    private suspend fun run(target: String) {
        val address = withContext(Dispatchers.IO) { resolveHost(target) }
        if (address == null) {
            _state.value = MtrState(failure = PingFailure.UNKNOWN_HOST)
            return
        }
        AppSettings.rememberHost(getApplication(), target)
        // Read once: a run keeps the choice it started with.
        val resolveNames = AppSettings.resolveNames.value
        _state.update {
            it.copy(
                address = address.hostAddress?.substringBefore('%'),
                hops = (1..MAX_HOPS).map { ttl -> Hop(ttl) },
            )
        }
        try {
            // Returns only when stopped: the hop monitors it launches run until then.
            probeHops(address, MAX_HOPS, PARALLEL_PROBES, HOP_WAIT_SECONDS) { ttl, answer ->
                val found = hopAddress(answer, address)
                updateHop(ttl) {
                    it.copy(
                        status = hopStatus(answer),
                        address = found,
                        message = (answer as? HopAnswer.Unreachable)?.message,
                    )
                }
                if (found != null) {
                    if (resolveNames) launch { nameHop(ttl, found) }
                    launch { monitorHop(ttl, found) }
                }
            }
        } catch (e: IOException) {
            _state.update { it.copy(failure = PingFailure.FAILED, failureText = e.message) }
        }
    }

    /** Pings the hop every [INTERVAL_SECONDS] until stopped, its tally on screen after each line. */
    private suspend fun monitorHop(ttl: Int, hopAddress: String) {
        val address = withContext(Dispatchers.IO) { InetAddress.getByName(hopAddress) }
        val options = listOf("-O", "-i", pingSeconds(INTERVAL_SECONDS), "-W", HOP_WAIT_SECONDS.toString())
        val tally = PingTally()
        try {
            pingLines(pingCommand(address, options)).collect { line ->
                val parsed = parsePingLine(line) ?: return@collect
                if (tally.add(parsed)) {
                    val stats = tally.stats()
                    updateHop(ttl) { it.copy(stats = stats) }
                }
            }
        } catch (_: IOException) {
            // One hop that cannot be pinged leaves the others running.
        }
    }

    private suspend fun nameHop(ttl: Int, hopAddress: String) {
        val name = withContext(Dispatchers.IO) { reverseName(hopAddress) }
        if (name != null) updateHop(ttl) { it.copy(hostname = name) }
    }

    private fun updateHop(ttl: Int, change: (Hop) -> Hop) {
        _state.update { s -> s.copy(hops = s.hops.map { if (it.ttl == ttl) change(it) else it }) }
    }

    override fun onCleared() {
        stop()
    }

    private companion object {
        const val MAX_HOPS = 30
        /** TTLs probed at once while the path is found; one ping process each. */
        const val PARALLEL_PROBES = 6
        const val HOP_WAIT_SECONDS = 1
        const val INTERVAL_SECONDS = 1.0
    }
}
