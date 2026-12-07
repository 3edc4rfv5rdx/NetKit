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

/** Why a run produced nothing. */
enum class PingFailure { UNKNOWN_HOST, FAILED }

data class PingState(
    val running: Boolean = false,
    /** The resolved address being pinged; null before resolving. */
    val address: String? = null,
    val probes: List<Probe> = emptyList(),
    val stats: PingStats? = null,
    val failure: PingFailure? = null,
    /** Ping's own last words for [PingFailure.FAILED], as it printed them. */
    val failureText: String? = null,
)

/**
 * One ping run at a time. Lives with the activity, so a run survives the
 * screen being recreated; the screen stops it when it is left.
 */
class PingViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(PingState())
    val state: StateFlow<PingState> = _state.asStateFlow()

    /**
     * One run's own handle. A stopped run may still be unwinding on the IO
     * thread when the next one starts; everything it does afterwards checks
     * [stopped] on its own handle, so it never writes into the new run's state.
     */
    private class Run {
        @Volatile var stopped = false
        @Volatile var process: Process? = null
    }

    private var current: Run? = null
    private var job: Job? = null

    /** [count] null pings until stopped. */
    fun start(host: String, count: Int?, intervalSeconds: Double) {
        stop()
        val target = host.trim()
        val run = Run()
        current = run
        _state.value = PingState(running = true)
        job = viewModelScope.launch {
            try {
                val address = withContext(Dispatchers.IO) { resolveHost(target) }
                if (run.stopped) return@launch
                if (address == null) {
                    _state.value = PingState(failure = PingFailure.UNKNOWN_HOST)
                    return@launch
                }
                _state.update { it.copy(address = address.hostAddress?.substringBefore('%')) }
                // Only a host that resolved goes into the history: a typo is not worth offering again.
                AppSettings.rememberHost(getApplication(), target)
                val options = buildList {
                    // -O: a probe with no reply by the time the next one goes is reported, so losses show as they happen.
                    add("-O")
                    add("-i"); add(pingSeconds(intervalSeconds))
                    add("-W"); add(REPLY_WAIT_SECONDS.toString())
                    if (count != null) { add("-c"); add(count.toString()) }
                }
                withContext(Dispatchers.IO) { run(run, pingCommand(address, options)) }
            } finally {
                // A stopped run was already marked so by stop(), and a newer one may be running by now.
                if (!run.stopped) _state.update { it.copy(running = false) }
            }
        }
    }

    fun stop() {
        val run = current ?: return
        run.stopped = true
        run.process?.destroy()
        job?.cancel()
        job = null
        current = null
        _state.update { it.copy(running = false) }
    }

    /** Reads ping line by line until it exits or is stopped. Blocking. */
    private fun run(run: Run, command: List<String>) {
        val tally = PingTally()
        var transmitted: Int? = null
        // What ping said that is neither a probe, the header nor the summary: its reason for giving up.
        var lastWords: String? = null
        val process = try {
            startPingProcess(command)
        } catch (e: IOException) {
            fail(run, e.message)
            return
        }
        run.process = process
        // Stopped between the start and the line above: nobody else will destroy it.
        if (run.stopped) process.destroy()
        try {
            process.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    if (run.stopped) break
                    val parsed = parsePingLine(line)
                    if (parsed != null) {
                        if (tally.add(parsed)) publish(run, tally)
                        continue
                    }
                    val count = parseTransmitted(line)
                    val text = line.trim()
                    when {
                        count != null -> transmitted = count
                        transmitted != null -> Unit // the rest of the summary
                        text.isEmpty() || text.startsWith("PING ") || text.startsWith("---") -> Unit
                        else -> lastWords = text
                    }
                }
            }
        } catch (_: IOException) {
            // The stream closes under the reader when the run is stopped.
        } finally {
            process.destroy()
            run.process = null
        }
        if (run.stopped) return
        // Ping exited on its own: what it sent and never heard back from is lost.
        transmitted?.let {
            tally.finish(it)
            publish(run, tally)
        }
        if (tally.probes().isEmpty() && lastWords != null) fail(run, lastWords)
    }

    // Written from the IO thread while stop() writes from the main one: update()
    // retries on a clash, and the check inside it sees a stop that came first.
    private fun publish(run: Run, tally: PingTally) {
        val probes = tally.probes()
        val stats = tally.stats()
        _state.update { if (run.stopped) it else it.copy(probes = probes, stats = stats) }
    }

    private fun fail(run: Run, text: String?) {
        _state.update { if (run.stopped) it else it.copy(failure = PingFailure.FAILED, failureText = text) }
    }

    override fun onCleared() {
        stop()
    }

    private companion object {
        /** How long ping waits for the last replies of a counted run. */
        const val REPLY_WAIT_SECONDS = 2
    }
}
