package xx.netkit.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import xx.netkit.DurationUnits
import xx.netkit.formatDuration
import xx.netkit.hasWifiNameAccess
import xx.netkit.signalPercent
import xx.netkit.wifiChannel
import xx.netkit.wifiStandardLabel
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.NetworkPing
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.SettingsEthernet
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import xx.netkit.ConnectionInfo
import xx.netkit.ConnectionState
import xx.netkit.ConnectionViewModel
import xx.netkit.PublicIpStatus
import xx.netkit.R
import xx.netkit.Screen
import xx.netkit.Transport
import xx.netkit.WifiLink
import xx.netkit.prefixToMask

/**
 * Tiles per row: two, so each name fits on one line under its icon in large
 * type ("IP-калькулятор" does not fit a quarter of the width).
 */
private const val TILE_COLUMNS = 2
private val TILE_HEIGHT = 76.dp

/** Coarse is asked with fine so the system dialog offers the choice; only fine reveals the name. */
private val WIFI_NAME_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

/** The current connection on top, the tools as tiles under it. */
@Composable
fun HomeScreen(connection: ConnectionViewModel, onOpen: (Screen) -> Unit, modifier: Modifier = Modifier) {
    val state by connection.state.collectAsState()
    // Laid out to fit a phone without scrolling; the scroll is only a fallback
    // for a small screen or large system font.
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Either answer re-reads the network: granted, the name shows; refused, the button stays.
        val askWifiName = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions(),
        ) { connection.refresh() }
        ConnectionCard(
            state,
            onRefresh = connection::refresh,
            onAskWifiName = { askWifiName.launch(WIFI_NAME_PERMISSIONS) },
        )
        ToolTiles(onOpen)
    }
}

@Composable
private fun ConnectionCard(state: ConnectionState, onRefresh: () -> Unit, onAskWifiName: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Card(colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    transportLabel(state.info),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.refresh))
                }
            }
            // Addresses are there to be copied: a long press selects any of them.
            SelectionContainer(Modifier.padding(end = 12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    // The public address first and large: it is what is looked for most often.
                    Text(
                        stringResource(R.string.row_public_ip),
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurfaceVariant,
                    )
                    BasicText(
                        publicIpText(state),
                        style = MaterialTheme.typography.displayMedium.copy(
                            color = scheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        maxLines = 1,
                        // Three times the rows' size where it fits; an IPv4 address of 15
                        // characters steps down to the width of the phone.
                        autoSize = TextAutoSize.StepBased(minFontSize = 20.sp, maxFontSize = PUBLIC_IP_MAX_SIZE),
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    state.info?.let { ConnectionRows(it, onAskWifiName) }
                }
            }
        }
    }
}

/** About three times a result row's text. */
private val PUBLIC_IP_MAX_SIZE = 54.sp

@Composable
private fun ConnectionRows(info: ConnectionInfo, onAskWifiName: () -> Unit) {
    info.wifi?.let { WifiRows(it, onAskWifiName) }
    // One interface can hold several addresses; each gets its own row.
    info.ipv4.forEach { (address, prefix) ->
        InfoRow(stringResource(R.string.row_local_ip), "$address/$prefix")
        if (prefix in 0..32) InfoRow(stringResource(R.string.row_mask), prefixToMask(prefix))
    }
    info.ipv6.forEach { InfoRow(stringResource(R.string.row_ipv6), it) }
    info.gateway?.let { InfoRow(stringResource(R.string.row_gateway), it) }
    if (info.dns.isNotEmpty()) InfoRow(stringResource(R.string.row_dns), info.dns.joinToString("\n"))
    info.privateDns?.let { InfoRow(stringResource(R.string.row_private_dns), it) }
    info.wifi?.dhcpServer?.let { InfoRow(stringResource(R.string.row_dhcp_server), it) }
    info.wifi?.leaseSeconds?.let { InfoRow(stringResource(R.string.row_lease), formatDuration(it, durationUnits())) }
    info.deviceName?.let { InfoRow(stringResource(R.string.row_device_name), it) }
}

/** The Wi-Fi link: signal, speed, frequency and channel, standard, the router's MAC. */
@Composable
private fun WifiRows(wifi: WifiLink, onAskWifiName: () -> Unit) {
    if (wifi.ssid == null) WifiNameNote(onAskWifiName)
    // Android reports −127 when it has no reading.
    if (wifi.rssiDbm in -126..-1) {
        InfoRow(
            stringResource(R.string.row_signal),
            "\u2212${-wifi.rssiDbm} ${stringResource(R.string.unit_dbm)} · ${signalPercent(wifi.rssiDbm)} %",
        )
    }
    if (wifi.linkSpeedMbps > 0) {
        InfoRow(stringResource(R.string.row_link_speed), "${wifi.linkSpeedMbps} ${stringResource(R.string.unit_mbps)}")
    }
    if (wifi.frequencyMhz > 0) {
        val parts = buildList {
            add("${wifi.frequencyMhz} ${stringResource(R.string.unit_mhz)}")
            wifiChannel(wifi.frequencyMhz)?.let { add("${stringResource(R.string.channel)} $it") }
        }
        InfoRow(stringResource(R.string.row_frequency), parts.joinToString(" · "))
    }
    wifiStandardLabel(wifi.standard, wifi.frequencyMhz)?.let { InfoRow(stringResource(R.string.row_standard), it) }
    wifi.bssid?.let { InfoRow(stringResource(R.string.row_bssid), it) }
}

/**
 * Why the network has no name on screen, and the way to give it one: the
 * location permission, or location itself when that is off.
 */
@Composable
private fun WifiNameNote(onAskWifiName: () -> Unit) {
    val context = LocalContext.current
    if (!hasWifiNameAccess(context)) {
        TextButton(onClick = onAskWifiName, contentPadding = PaddingValues(0.dp)) {
            Text(stringResource(R.string.show_wifi_name), style = MaterialTheme.typography.bodyLarge)
        }
    } else {
        Text(
            stringResource(R.string.wifi_name_needs_location),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun durationUnits() = DurationUnits(
    day = stringResource(R.string.unit_day),
    hour = stringResource(R.string.unit_hour),
    minute = stringResource(R.string.unit_minute),
    second = stringResource(R.string.unit_s),
)

/** The card's heading: the kind of network, with the Wi-Fi name when the system gives it. */
@Composable
private fun transportLabel(info: ConnectionInfo?): String {
    val kind = when (info?.transport) {
        null -> return ""
        Transport.NONE -> return stringResource(R.string.no_connection)
        Transport.WIFI -> stringResource(R.string.net_wifi)
        Transport.CELLULAR -> stringResource(R.string.net_cellular)
        Transport.ETHERNET -> stringResource(R.string.net_ethernet)
        Transport.VPN -> stringResource(R.string.net_vpn)
        Transport.OTHER -> stringResource(R.string.net_other)
    }
    val ssid = info.wifi?.ssid
    return if (ssid != null) "$kind · $ssid" else kind
}

@Composable
private fun publicIpText(state: ConnectionState): String = when (state.publicIpStatus) {
    // While a new answer is on its way the last one stays, so the row does not blink.
    PublicIpStatus.LOADING -> state.publicIp ?: "…"
    PublicIpStatus.DONE -> state.publicIp.orEmpty()
    PublicIpStatus.FAILED -> stringResource(R.string.unavailable)
}

@Composable
private fun ToolTiles(onOpen: (Screen) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Screen.tools.chunked(TILE_COLUMNS).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { tool ->
                    ToolTile(tool, Modifier.weight(1f), onOpen)
                }
                // A short last row keeps the tiles the same width as above.
                repeat(TILE_COLUMNS - row.size) { Column(Modifier.weight(1f)) {} }
            }
        }
    }
}

@Composable
private fun ToolTile(tool: Screen, modifier: Modifier, onOpen: (Screen) -> Unit) {
    Card(
        modifier = modifier.height(TILE_HEIGHT).clickable { onOpen(tool) },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                tool.icon(),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp),
            )
            Text(
                stringResource(tool.titleRes),
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

private fun Screen.icon(): ImageVector = when (this) {
    Screen.PING -> Icons.Outlined.NetworkPing
    Screen.TRACEROUTE -> Icons.Outlined.Route
    Screen.MTR -> Icons.Outlined.Timeline
    Screen.WIFI -> Icons.Outlined.Wifi
    Screen.LAN -> Icons.Outlined.Devices
    Screen.PORTS -> Icons.Outlined.SettingsEthernet
    Screen.DNS -> Icons.Outlined.Dns
    Screen.IP_CALC -> Icons.Outlined.Calculate
    Screen.HOME, Screen.SETTINGS -> error("$this is not a tool")
}

/** Stands in for a tool until it is built. */
@Composable
fun ComingSoonScreen(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text(
            stringResource(R.string.coming_soon),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
