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
import java.net.URI
import java.security.GeneralSecurityException

/** Why a redirect chain ended before a final answer. */
enum class HttpChainEnd { LOOP, TOO_MANY }

data class HttpState(
    val running: Boolean = false,
    val badUrl: Boolean = false,
    val hops: List<HttpHop> = emptyList(),
    val chainEnd: HttpChainEnd? = null,
    val cert: CertInfo? = null,
    /** Why there is no certificate to show for an https address. */
    val certError: String? = null,
)

/**
 * Fetches a URL and every redirect after it, one request at a time, then
 * looks at the certificate of the last https host. Every write to the state
 * happens on the main thread, inside the run's own job.
 */
class HttpViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(HttpState())
    val state: StateFlow<HttpState> = _state.asStateFlow()

    private var job: Job? = null

    fun start(input: String) {
        stop()
        val url = httpStartUrl(input)
        if (url == null) {
            _state.value = HttpState(badUrl = true)
            return
        }
        _state.value = HttpState(running = true)
        job = viewModelScope.launch {
            try {
                check(input.trim(), url)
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
        _state.value = HttpState()
    }

    private suspend fun check(typed: String, start: String) {
        var url = start
        while (true) {
            val hop = withContext(Dispatchers.IO) { fetchHop(url) }
            _state.update { it.copy(hops = it.hops + hop) }
            if (hop.status != null && _state.value.hops.size == 1) AppSettings.rememberHost(getApplication(), typed)
            val status = hop.status ?: break
            val next = hop.location?.let { redirectTarget(url, it) }
            if (!isRedirect(status) || next == null) break
            val end = when {
                _state.value.hops.any { it.url == next } -> HttpChainEnd.LOOP
                _state.value.hops.size >= MAX_REDIRECTS -> HttpChainEnd.TOO_MANY
                else -> null
            }
            if (end != null) {
                _state.update { it.copy(chainEnd = end) }
                break
            }
            url = next
        }
        // The certificate a visitor ends up being shown: the last https host of the chain.
        val secure = _state.value.hops.lastOrNull { it.url.startsWith("https:", ignoreCase = true) } ?: return
        val uri = URI(secure.url)
        val port = if (uri.port > 0) uri.port else HTTPS_PORT
        val host = uri.host?.removePrefix("[")?.removeSuffix("]") ?: return
        try {
            val cert = withContext(Dispatchers.IO) { inspectCertificate(host, port) }
            _state.update { it.copy(cert = cert) }
        } catch (e: IOException) {
            _state.update { it.copy(certError = e.message ?: e.javaClass.simpleName) }
        } catch (e: GeneralSecurityException) {
            _state.update { it.copy(certError = e.message ?: e.javaClass.simpleName) }
        }
    }

    override fun onCleared() {
        stop()
    }

    private companion object {
        const val MAX_REDIRECTS = 10
        const val HTTPS_PORT = 443
    }
}
