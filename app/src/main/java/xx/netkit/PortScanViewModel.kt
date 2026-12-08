package xx.netkit

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A port that took a connection, and how long the handshake took. */
data class OpenPort(val port: Int, val ms: Double)

data class PortScanState(
    val running: Boolean = false,
    /** The resolved address being scanned; null before resolving. */
    val address: String? = null,
    val failure: PingFailure? = null,
    val total: Int = 0,
    val open: List<OpenPort> = emptyList(),
    /** Refused: nothing listens there, but the host answered for it. */
    val closed: Int = 0,
    /** No answer in time: a firewall dropping it, or no host at all. */
    val silent: Int = 0,
) {
    val done: Int get() = open.size + closed + silent
}

/**
 * TCP connects to every port of a run, [CONNECT_PARALLEL] at a time. Every
 * write to the state happens on the main thread, inside the run's own job: a
 * stopped run is cancelled and cannot write again.
 */
class PortScanViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(PortScanState())
    val state: StateFlow<PortScanState> = _state.asStateFlow()

    private var job: Job? = null

    fun start(host: String, ports: List<Int>) {
        stop()
        val target = host.trim()
        _state.value = PortScanState(running = true, total = ports.size)
        job = viewModelScope.launch {
            try {
                scan(target, ports)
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
        _state.value = PortScanState()
    }

    private suspend fun scan(target: String, ports: List<Int>) {
        val address = withContext(Dispatchers.IO) { resolveHost(target) }
        if (address == null) {
            _state.value = PortScanState(failure = PingFailure.UNKNOWN_HOST)
            return
        }
        AppSettings.rememberHost(getApplication(), target)
        _state.update { it.copy(address = address.hostAddress?.substringBefore('%')) }
        // Workers take the next port as they free up, rather than one coroutine per port:
        // a run over all 65535 would otherwise hold them all at once. They share the
        // iterator safely, since all of them run on the main thread and take from it
        // without suspending in between.
        val next = ports.iterator()
        coroutineScope {
            repeat(minOf(CONNECT_PARALLEL, ports.size)) {
                launch {
                    while (next.hasNext()) {
                        val port = next.next()
                        val answer = tcpProbe(address, port, CONNECT_TIMEOUT_MS)
                        _state.update { s ->
                            when (answer) {
                                is TcpAnswer.Open -> s.copy(open = (s.open + OpenPort(port, answer.ms)).sortedBy { it.port })
                                is TcpAnswer.Closed -> s.copy(closed = s.closed + 1)
                                TcpAnswer.Silent -> s.copy(silent = s.silent + 1)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onCleared() {
        stop()
    }

    private companion object {
        /** Longer than the LAN sweep's: a host across the internet is slower to answer than one next door. */
        const val CONNECT_TIMEOUT_MS = 1500
    }
}
