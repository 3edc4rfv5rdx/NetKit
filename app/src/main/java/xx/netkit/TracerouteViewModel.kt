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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetAddress

data class TraceState(
    val running: Boolean = false,
    val address: String? = null,
    /** Every TTL tried so far, in order; [visibleHops] cuts it at the end of the path. */
    val hops: List<Hop> = emptyList(),
    val failure: PingFailure? = null,
    val failureText: String? = null,
    /** Set once a run is over: whether the last hop is the target. */
    val reached: Boolean? = null,
)

/**
 * Traceroute over the system's ping: a probe with TTL 1, 2, 3 … each answered
 * by the router where it expired. Several TTLs are in flight at once, so a
 * silent router costs one timeout, not one per hop. Each router found is then
 * pinged directly for its round trip, and named by reverse DNS.
 *
 * Every write to the state happens on the main thread, inside the run's own
 * job: a stopped run is cancelled and cannot write again.
 */
class TracerouteViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(TraceState())
    val state: StateFlow<TraceState> = _state.asStateFlow()

    private var job: Job? = null

    fun start(host: String) {
        stop()
        val target = host.trim()
        _state.value = TraceState(running = true)
        job = viewModelScope.launch {
            try {
                trace(target)
            } finally {
                // A stopped run keeps what it found; the TTLs still in flight are dropped.
                _state.update { s -> s.copy(running = false, hops = s.hops.filter { it.status != HopStatus.PROBING }) }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    private suspend fun trace(target: String) {
        val address = withContext(Dispatchers.IO) { resolveHost(target) }
        if (address == null) {
            _state.value = TraceState(failure = PingFailure.UNKNOWN_HOST)
            return
        }
        AppSettings.rememberHost(getApplication(), target)
        _state.update {
            it.copy(
                address = address.hostAddress?.substringBefore('%'),
                hops = (1..MAX_HOPS).map { ttl -> Hop(ttl) },
            )
        }
        // Past the first TTL that ends the path, the probes are wasted: they are cancelled.
        var endTtl = MAX_HOPS
        val permits = Semaphore(PARALLEL_PROBES)
        val probes = HashMap<Int, Job>()
        coroutineScope {
            val scope = this
            for (ttl in 1..MAX_HOPS) {
                probes[ttl] = scope.launch {
                    val answer = permits.withPermit {
                        if (ttl > endTtl) return@launch
                        val options = listOf("-c", "1", "-t", ttl.toString(), "-W", HOP_WAIT_SECONDS.toString())
                        try {
                            hopAnswer(runPingToEnd(pingCommand(address, options)))
                        } catch (e: IOException) {
                            fail(e.message)
                            return@launch
                        }
                    }
                    val hopAddress = when (answer) {
                        is HopAnswer.Router -> answer.address
                        is HopAnswer.Unreachable -> answer.address
                        HopAnswer.Target -> address.hostAddress?.substringBefore('%')
                        HopAnswer.Silent -> null
                    }
                    updateHop(ttl) {
                        it.copy(
                            status = when (answer) {
                                is HopAnswer.Router -> HopStatus.ROUTER
                                is HopAnswer.Unreachable -> HopStatus.UNREACHABLE
                                HopAnswer.Target -> HopStatus.TARGET
                                HopAnswer.Silent -> HopStatus.SILENT
                            },
                            address = hopAddress,
                            message = (answer as? HopAnswer.Unreachable)?.message,
                        )
                    }
                    if ((answer == HopAnswer.Target || answer is HopAnswer.Unreachable) && ttl < endTtl) {
                        endTtl = ttl
                        probes.filterKeys { it > ttl }.values.forEach(Job::cancel)
                    }
                    if (hopAddress != null) {
                        scope.launch { nameHop(ttl, hopAddress) }
                        permits.withPermit { measureHop(ttl, hopAddress) }
                    }
                }
            }
        }
        _state.update { s ->
            val hops = visibleHops(s.hops)
            s.copy(hops = hops, reached = hops.lastOrNull()?.status == HopStatus.TARGET)
        }
    }

    /** A few pings straight at the hop, for its round trip and loss. */
    private suspend fun measureHop(ttl: Int, hopAddress: String) {
        val address = withContext(Dispatchers.IO) { InetAddress.getByName(hopAddress) }
        val options = listOf("-c", MEASURE_COUNT.toString(), "-i", pingSeconds(MEASURE_INTERVAL_SECONDS), "-W", HOP_WAIT_SECONDS.toString())
        val lines = try {
            runPingToEnd(pingCommand(address, options))
        } catch (_: IOException) {
            return
        }
        val tally = PingTally()
        lines.forEach { line -> parsePingLine(line)?.let(tally::add) }
        lines.firstNotNullOfOrNull(::parseTransmitted)?.let(tally::finish)
        updateHop(ttl) { it.copy(stats = tally.stats()) }
    }

    private suspend fun nameHop(ttl: Int, hopAddress: String) {
        val name = withContext(Dispatchers.IO) {
            // An address literal is not looked up; canonicalHostName asks reverse DNS.
            runCatching { InetAddress.getByName(hopAddress).canonicalHostName }.getOrNull()
        }
        if (name != null && name != hopAddress) updateHop(ttl) { it.copy(hostname = name) }
    }

    private fun updateHop(ttl: Int, change: (Hop) -> Hop) {
        _state.update { s -> s.copy(hops = s.hops.map { if (it.ttl == ttl) change(it) else it }) }
    }

    private fun fail(text: String?) {
        _state.update { it.copy(failure = PingFailure.FAILED, failureText = text) }
    }

    override fun onCleared() {
        stop()
    }

    private companion object {
        const val MAX_HOPS = 30
        /** TTLs probed at once; one ping process each. */
        const val PARALLEL_PROBES = 6
        const val HOP_WAIT_SECONDS = 1
        const val MEASURE_COUNT = 3
        const val MEASURE_INTERVAL_SECONDS = 0.2
    }
}
