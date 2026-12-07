package xx.netkit.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.text.font.FontWeight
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
import xx.netkit.wifiBand

/** Tiles per row; two rows hold all eight tools. */
private const val TILE_COLUMNS = 4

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
        ConnectionCard(state, onRefresh = connection::refresh)
        ToolTiles(onOpen)
    }
}

@Composable
private fun ConnectionCard(state: ConnectionState, onRefresh: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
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
                    state.info?.let { ConnectionRows(it) }
                    InfoRow(stringResource(R.string.row_public_ip), publicIpText(state))
                }
            }
        }
    }
}

@Composable
private fun ConnectionRows(info: ConnectionInfo) {
    info.wifi?.let { InfoRow(stringResource(R.string.row_wifi), wifiText(it)) }
    // One interface can hold several addresses; each gets its own row.
    info.ipv4.forEach { (address, prefix) ->
        InfoRow(stringResource(R.string.row_local_ip), "$address/$prefix")
        if (prefix in 0..32) InfoRow(stringResource(R.string.row_mask), prefixToMask(prefix))
    }
    info.ipv6.forEach { InfoRow(stringResource(R.string.row_ipv6), it) }
    info.gateway?.let { InfoRow(stringResource(R.string.row_gateway), it) }
    if (info.dns.isNotEmpty()) InfoRow(stringResource(R.string.row_dns), info.dns.joinToString("\n"))
    info.privateDns?.let { InfoRow(stringResource(R.string.row_private_dns), it) }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.4f),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.6f),
        )
    }
}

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

/** "5 GHz · −55 dBm · 866 Mbps"; a part the system did not report is left out. */
@Composable
private fun wifiText(wifi: WifiLink): String {
    val parts = mutableListOf<String>()
    wifiBand(wifi.frequencyMhz)?.let { parts += "$it ${stringResource(R.string.unit_ghz)}" }
    // Android reports −127 when it has no reading.
    if (wifi.rssiDbm in -126..-1) parts += "−${-wifi.rssiDbm} ${stringResource(R.string.unit_dbm)}"
    if (wifi.linkSpeedMbps > 0) parts += "${wifi.linkSpeedMbps} ${stringResource(R.string.unit_mbps)}"
    return parts.joinToString(" · ")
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
        modifier = modifier.aspectRatio(1f).clickable { onOpen(tool) },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            Modifier.fillMaxSize().padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                tool.icon(),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp),
            )
            Text(
                stringResource(tool.titleRes),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                maxLines = 2,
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
