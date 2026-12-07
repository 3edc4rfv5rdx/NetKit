package xx.netkit

import android.app.Application
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the public address lookup stands. */
enum class PublicIpStatus { LOADING, DONE, FAILED }

data class ConnectionState(
    val info: ConnectionInfo? = null,
    val publicIpStatus: PublicIpStatus = PublicIpStatus.LOADING,
    val publicIp: String? = null,
)

/**
 * The home screen's connection block. Watches the default network while the app
 * is in front ([start]/[stop]) and re-reads it on every change, the public
 * address included; [refresh] does the same on demand.
 */
class ConnectionViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(ConnectionState())
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val connectivity = app.getSystemService(ConnectivityManager::class.java)
    private var refreshJob: Job? = null
    private var watching = false

    // Called on the system's connectivity thread; one change arrives as several
    // callbacks in a row, so they are folded into one refresh.
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = scheduleRefresh()
        override fun onLost(network: Network) = scheduleRefresh()
        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) = scheduleRefresh()
    }

    /** From the activity's onStart. Registering fires onAvailable at once, which does the first read. */
    fun start() {
        if (watching) return
        watching = true
        connectivity.registerDefaultNetworkCallback(callback)
        // With no network at all nothing fires: read once anyway.
        scheduleRefresh()
    }

    /** From the activity's onStop: nothing is fetched while the app is not seen. */
    fun stop() {
        if (!watching) return
        watching = false
        connectivity.unregisterNetworkCallback(callback)
        refreshJob?.cancel()
    }

    fun refresh() = launchRefresh(debounce = false)

    private fun scheduleRefresh() {
        viewModelScope.launch { launchRefresh(debounce = true) }
    }

    /** The newest request wins: an earlier one still waiting or fetching is dropped. */
    private fun launchRefresh(debounce: Boolean) {
        // A callback queued just before stop() must not start a fetch after it.
        if (!watching) return
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            if (debounce) delay(REFRESH_DEBOUNCE_MS)
            val info = readConnection(getApplication())
            if (info.transport == Transport.NONE) {
                _state.value = ConnectionState(info, PublicIpStatus.FAILED, null)
                return@launch
            }
            // The local part shows at once; the old public address stays visible
            // until the new answer replaces it.
            _state.value = _state.value.copy(info = info, publicIpStatus = PublicIpStatus.LOADING)
            val publicIp = withContext(Dispatchers.IO) { fetchPublicIp() }
            _state.value = _state.value.copy(
                publicIp = publicIp,
                publicIpStatus = if (publicIp != null) PublicIpStatus.DONE else PublicIpStatus.FAILED,
            )
        }
    }

    override fun onCleared() {
        stop()
    }

    private companion object {
        const val REFRESH_DEBOUNCE_MS = 300L
    }
}
