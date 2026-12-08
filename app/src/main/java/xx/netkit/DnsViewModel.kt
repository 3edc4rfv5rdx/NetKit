package xx.netkit

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.InetAddress
import java.net.SocketTimeoutException

/** Who answers: the phone's own resolver, or a public one asked directly. */
enum class DnsServer(val address: String?) {
    SYSTEM(null),
    CLOUDFLARE("1.1.1.1"),
    GOOGLE("8.8.8.8"),
}

/** Why a lookup has nothing to show. */
enum class DnsFailure {
    BAD_NAME,
    NO_SUCH_DOMAIN,
    /** The server answered with an error code, in [DnsState.failureText]. */
    SERVER_ERROR,
    TIMEOUT,
    FAILED,
}

data class DnsState(
    val running: Boolean = false,
    /** The name asked, as DNS carries it: the ASCII form of a domain, the arpa name of an address. */
    val asked: String? = null,
    /** Every answer, by type in [DnsType] order, each once. */
    val records: List<DnsRecord> = emptyList(),
    val failure: DnsFailure? = null,
    val failureText: String? = null,
    /** Types that got no reply while others did: their records may be missing. */
    val unanswered: List<DnsType> = emptyList(),
    /** How long the whole lookup took, every type asked at once. */
    val elapsedMs: Double? = null,
)

/**
 * Asks every record type of a lookup at once. Every write to the state happens
 * on the main thread, inside the run's own job: a stopped run is cancelled and
 * cannot write again.
 */
class DnsViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(DnsState())
    val state: StateFlow<DnsState> = _state.asStateFlow()

    private var job: Job? = null

    fun start(host: String, server: DnsServer) {
        stop()
        val lookup = dnsLookupFor(host)
        if (lookup == null) {
            _state.value = DnsState(failure = DnsFailure.BAD_NAME)
            return
        }
        _state.value = DnsState(running = true, asked = lookup.name)
        job = viewModelScope.launch {
            try {
                look(host.trim(), lookup, server)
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
        _state.value = DnsState()
    }

    private suspend fun look(typed: String, lookup: DnsLookup, server: DnsServer) {
        val started = System.nanoTime()
        // A literal: no lookup, no blocking.
        val serverAddress = server.address?.let { InetAddress.getByName(it) }
        val outcomes: List<Result<DnsReply>> = coroutineScope {
            lookup.types.map { type ->
                async {
                    try {
                        Result.success(
                            if (serverAddress == null) askSystemDns(lookup.name, type)
                            else askDnsServer(serverAddress, lookup.name, type),
                        )
                    } catch (e: IOException) {
                        Result.failure(e)
                    }
                }
            }.awaitAll()
        }
        val elapsed = (System.nanoTime() - started) / 1_000_000.0
        val replies = outcomes.mapNotNull { it.getOrNull() }
        val records = replies.flatMap { it.records }.distinct().sortedBy { it.type.ordinal }
        if (records.isNotEmpty()) AppSettings.rememberHost(getApplication(), typed)
        val (failure, text) = when {
            records.isNotEmpty() -> null to null
            replies.any { it.rcode == DNS_RCODE_NXDOMAIN } -> DnsFailure.NO_SUCH_DOMAIN to null
            replies.any { it.rcode == DNS_RCODE_OK } -> null to null
            replies.isNotEmpty() -> DnsFailure.SERVER_ERROR to dnsRcodeName(replies.first().rcode)
            outcomes.all { it.exceptionOrNull() is SocketTimeoutException } -> DnsFailure.TIMEOUT to null
            else -> DnsFailure.FAILED to outcomes.firstNotNullOfOrNull { it.exceptionOrNull()?.message }
        }
        val unanswered = if (replies.isEmpty()) emptyList() else lookup.types.filterIndexed { i, _ -> outcomes[i].isFailure }
        _state.update {
            it.copy(records = records, failure = failure, failureText = text, unanswered = unanswered, elapsedMs = elapsed)
        }
    }

    override fun onCleared() {
        stop()
    }
}
