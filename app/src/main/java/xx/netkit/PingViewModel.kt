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
import kotlinx.coroutines.withContext
import java.io.IOException

/** Why a run produced nothing. */
enum class PingFailure { UNKNOWN_HOST, FAILED }

data class PingState(
    val running: Boolean = false,
    /** The resolved address being pinged; null before resolving. */
    val address: String? = null,
    /** The address's reverse-DNS name, when names are looked up and it has one. */
    val hostname: String? = null,
    val probes: List<Probe> = emptyList(),
    val stats: PingStats? = null,
    val failure: PingFailure? = null,
    /** Ping's own last words for [PingFailure.FAILED], as it printed them. */
    val failureText: String? = null,
)

/**
 * One ping run at a time. Lives with the activity, so a run survives the
 * screen being recreated; the screen stops it when it is left.
 *
 * Every write to the state happens on the main thread, inside the run's own
 * job: a stopped run is cancelled and cannot write again.
 */
class PingViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(PingState())
    val state: StateFlow<PingState> = _state.asStateFlow()

    private var job: Job? = null

    /** [count] null pings until stopped. */
    fun start(host: String, count: Int?, intervalSeconds: Double) {
        stop()
        val target = host.trim()
        _state.value = PingState(running = true)
        job = viewModelScope.launch {
            try {
                ping(target, count, intervalSeconds)
            } finally {
                _state.update { it.copy(running = false) }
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
        _state.value = PingState()
    }

    private suspend fun ping(target: String, count: Int?, intervalSeconds: Double) {
        val address = withContext(Dispatchers.IO) { resolveHost(target) }
        if (address == null) {
            _state.value = PingState(failure = PingFailure.UNKNOWN_HOST)
            return
        }
        // Only a host that resolved goes into the history: a typo is not worth offering again.
        AppSettings.rememberHost(getApplication(), target)
        val numeric = address.hostAddress?.substringBefore('%')
        _state.update { it.copy(address = numeric) }
        // The name is looked up beside the pinging, so a slow reverse lookup does not hold up the
        // first probe; the run ends when both are done.
        coroutineScope {
            if (numeric != null && AppSettings.resolveNames.value) {
                launch {
                    val name = withContext(Dispatchers.IO) { reverseName(numeric) }
                    _state.update { it.copy(hostname = name) }
                }
            }
            val options = buildList {
                // -O: a probe with no reply by the time the next one goes is reported, so losses show as they happen.
                add("-O")
                add("-i"); add(pingSeconds(intervalSeconds))
                add("-W"); add(REPLY_WAIT_SECONDS.toString())
                if (count != null) { add("-c"); add(count.toString()) }
            }
            val tally = PingTally()
            var transmitted: Int? = null
            // What ping said that is neither a probe, the header nor the summary: its reason for giving up.
            var lastWords: String? = null
            try {
                pingLines(pingCommand(address, options)).collect { line ->
                    val parsed = parsePingLine(line)
                    if (parsed != null) {
                        if (tally.add(parsed)) publish(tally)
                        return@collect
                    }
                    val sent = parseTransmitted(line)
                    val text = line.trim()
                    when {
                        sent != null -> transmitted = sent
                        transmitted != null -> Unit // the rest of the summary
                        text.isEmpty() || text.startsWith("PING ") || text.startsWith("---") -> Unit
                        else -> lastWords = text
                    }
                }
            } catch (e: IOException) {
                fail(e.message)
                return@coroutineScope
            }
            // Ping exited on its own (a stop cancels before this): what it sent and never heard back from is lost.
            transmitted?.let {
                tally.finish(it)
                publish(tally)
            }
            if (tally.probes().isEmpty() && lastWords != null) fail(lastWords)
        }
    }

    private fun publish(tally: PingTally) {
        _state.update { it.copy(probes = tally.probes(), stats = tally.stats()) }
    }

    private fun fail(text: String?) {
        _state.update { it.copy(failure = PingFailure.FAILED, failureText = text) }
    }

    override fun onCleared() {
        stop()
    }

    private companion object {
        /** How long ping waits for the last replies of a counted run. */
        const val REPLY_WAIT_SECONDS = 2
    }
}
