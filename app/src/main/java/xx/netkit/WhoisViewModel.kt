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
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

/** Why a whois lookup has nothing, or not everything, to show. */
enum class WhoisFailure { BAD_NAME, NOT_FOUND, TIMEOUT, FAILED }

data class WhoisState(
    val running: Boolean = false,
    /** The name or address asked; a subdomain the registry does not know is asked again one level up. */
    val asked: String? = null,
    /** The servers asked, in order; the last one's reply is [text]. */
    val servers: List<String> = emptyList(),
    val text: String? = null,
    val summary: List<Pair<WhoisField, List<String>>> = emptyList(),
    /** With [text] set, a referral that failed: what is shown is the last server that answered. */
    val failure: WhoisFailure? = null,
    val failureText: String? = null,
)

/**
 * Whois over TCP port 43: IANA first, then each server a reply refers to, the
 * last answer shown. Every write to the state happens on the main thread,
 * inside the run's own job.
 */
class WhoisViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(WhoisState())
    val state: StateFlow<WhoisState> = _state.asStateFlow()

    private var job: Job? = null

    fun start(host: String) {
        stop()
        val query = whoisQueryFor(host)
        if (query == null) {
            _state.value = WhoisState(failure = WhoisFailure.BAD_NAME)
            return
        }
        _state.value = WhoisState(running = true, asked = query)
        job = viewModelScope.launch {
            try {
                look(host.trim(), query)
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
        _state.value = WhoisState()
    }

    private suspend fun look(typed: String, first: String) {
        var query: String = first
        while (true) {
            _state.update { it.copy(asked = query, servers = emptyList()) }
            val found = follow(query) ?: return
            // A subdomain is not registered by itself: its domain is, one level up or more.
            val parent = whoisParent(query)
            if (!whoisNotFound(found) || parent == null) break
            query = parent
        }
        val text = _state.value.text
        if (text != null && whoisNotFound(text)) {
            _state.update { it.copy(failure = WhoisFailure.NOT_FOUND) }
        } else if (text != null) {
            AppSettings.rememberHost(getApplication(), typed)
        }
    }

    /**
     * Asks [query] of IANA and then of every server referred to, showing each
     * reply as it comes. Returns the last reply, or null when not even the
     * first server answered.
     */
    private suspend fun follow(query: String): String? {
        var server = WHOIS_ROOT
        var last: String? = null
        repeat(MAX_HOPS) {
            val reply = try {
                withContext(Dispatchers.IO) { ask(server, query) }
            } catch (e: IOException) {
                val failure = if (e is SocketTimeoutException) WhoisFailure.TIMEOUT else WhoisFailure.FAILED
                _state.update { it.copy(failure = failure, failureText = "$server: ${e.message ?: e.javaClass.simpleName}") }
                return last
            }
            last = reply
            _state.update {
                it.copy(
                    servers = it.servers + server,
                    text = cleanWhois(reply),
                    summary = whoisSummary(reply),
                    failure = null,
                    failureText = null,
                )
            }
            val next = whoisReferral(reply)
            if (next == null || next == server || next in _state.value.servers) return reply
            server = next
        }
        return last
    }

    /** One question to one server: the query and CRLF out, everything until it hangs up back. */
    private fun ask(server: String, query: String): String {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(server, WHOIS_PORT), CONNECT_TIMEOUT_MS)
            socket.soTimeout = READ_TIMEOUT_MS
            socket.getOutputStream().apply {
                write("$query\r\n".toByteArray(Charsets.UTF_8))
                flush()
            }
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            val input = socket.getInputStream()
            while (out.size() < MAX_REPLY) {
                val read = input.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
            }
            return out.toString(Charsets.UTF_8.name())
        }
    }

    override fun onCleared() {
        stop()
    }

    private companion object {
        const val WHOIS_PORT = 43
        const val CONNECT_TIMEOUT_MS = 5000
        const val READ_TIMEOUT_MS = 10_000
        /** IANA, the registry, the registrar, and one more for a registry that refers twice. */
        const val MAX_HOPS = 4
        const val MAX_REPLY = 256 * 1024
    }
}
