package xx.netkit

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Why there is nothing to show. */
enum class WifiBlocker { NO_PERMISSION, LOCATION_OFF, WIFI_OFF }

data class WifiScanState(
    val aps: List<WifiAp> = emptyList(),
    /** When the newest shown result was heard, ms since the epoch; 0 with none. */
    val updatedAt: Long = 0,
    /** The system turned down the last scan request: Android allows an app four in two minutes. */
    val throttled: Boolean = false,
    val blocker: WifiBlocker? = null,
)

/**
 * Scans for networks every [SCAN_PERIOD_MS] while the screen is open, which is
 * as often as Android lets an app in the foreground ask. Results come by
 * broadcast; whatever the system has cached is shown at once.
 */
class WifiScanViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(WifiScanState())
    val state: StateFlow<WifiScanState> = _state.asStateFlow()

    private val wifi = app.getSystemService(WifiManager::class.java)
    private var loop: Job? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = readResults()
    }

    /** From the screen when it opens, and after the permission is granted. */
    fun start() {
        if (loop != null) return
        val context = getApplication<Application>()
        // Not exported: the scan broadcast comes from the system, which reaches a receiver either way.
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        loop = viewModelScope.launch {
            while (isActive) {
                readResults()
                if (_state.value.blocker == null) requestScan()
                delay(SCAN_PERIOD_MS)
            }
        }
    }

    /** From the screen when it closes. */
    fun stop() {
        val running = loop ?: return
        running.cancel()
        loop = null
        getApplication<Application>().unregisterReceiver(receiver)
    }

    /** The refresh button: one scan now, if the system allows it. */
    fun scanNow() {
        readResults()
        if (_state.value.blocker == null) requestScan()
    }

    @Suppress("DEPRECATION") // startScan: deprecated without a replacement; still the only way to ask.
    private fun requestScan() {
        val accepted = wifi?.startScan() ?: false
        _state.update { it.copy(throttled = !accepted) }
    }

    private fun readResults() {
        val context = getApplication<Application>()
        val blocker = when {
            !hasWifiNameAccess(context) -> WifiBlocker.NO_PERMISSION
            wifi?.isWifiEnabled != true && wifi?.isScanAlwaysAvailable != true -> WifiBlocker.WIFI_OFF
            !context.getSystemService(LocationManager::class.java).isLocationEnabled -> WifiBlocker.LOCATION_OFF
            else -> null
        }
        if (blocker != null) {
            _state.update { it.copy(blocker = blocker) }
            return
        }
        val connected = readConnection(context).wifi?.bssid
        val results = try {
            wifi?.scanResults.orEmpty()
        } catch (_: SecurityException) {
            _state.update { it.copy(blocker = WifiBlocker.NO_PERMISSION) }
            return
        }
        val aps = results.map { apOf(it, connected) }
        // When the newest result was heard, not when it was read: a turned-down scan
        // leaves the cache as it was, and the screen should say how old it is.
        val newest = results.maxOfOrNull { it.timestamp } ?: 0L
        val heardAt = if (newest > 0) {
            System.currentTimeMillis() - (SystemClock.elapsedRealtime() - newest / 1000)
        } else {
            0L
        }
        _state.update { it.copy(aps = aps, updatedAt = heardAt, blocker = null) }
    }

    override fun onCleared() {
        stop()
    }

    private companion object {
        /** Four scans in two minutes is Android's limit for an app in the foreground. */
        const val SCAN_PERIOD_MS = 30_000L
    }
}

@Suppress("DEPRECATION") // SSID: wifiSsid replaces it only from API 33.
private fun apOf(result: ScanResult, connectedBssid: String?): WifiAp {
    val ssid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        result.wifiSsid?.toString()?.removeSurrounding("\"")
    } else {
        result.SSID
    }
    val width = channelWidthMhz(result.channelWidth)
    return WifiAp(
        ssid = ssid?.takeIf { it.isNotEmpty() },
        bssid = result.BSSID.orEmpty(),
        levelDbm = result.level,
        frequencyMhz = result.frequency,
        widthMhz = width,
        centerMhz = channelCenter(result.frequency, width, result.centerFreq0),
        security = wifiSecurity(result.capabilities.orEmpty()),
        standard = result.wifiStandard,
        connected = connectedBssid != null && result.BSSID.equals(connectedBssid, ignoreCase = true),
    )
}
