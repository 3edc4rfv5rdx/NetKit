package xx.netkit.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlinx.coroutines.delay
import xx.netkit.R
import xx.netkit.WIFI_PERMISSIONS
import xx.netkit.WifiAp
import xx.netkit.WifiBand
import xx.netkit.WifiBlocker
import xx.netkit.WifiScanViewModel
import xx.netkit.channelFrequency
import xx.netkit.channelTicks
import xx.netkit.formatDuration
import xx.netkit.sortForList
import xx.netkit.wifiStandardLabel

/** The graph's vertical span: the weakest level drawn at the bottom, the strongest at the top. */
private const val GRAPH_MIN_DBM = -100
private const val GRAPH_MAX_DBM = -20
private val GRAPH_HEIGHT = 240.dp

/** One colour per network, picked by its BSSID so it keeps its colour between scans. */
private val ApColors = listOf(
    Color(0xFFE53935), Color(0xFF1E88E5), Color(0xFF43A047), Color(0xFFFB8C00),
    Color(0xFF8E24AA), Color(0xFF00ACC1), Color(0xFFD81B60), Color(0xFF7CB342),
    Color(0xFF3949AB), Color(0xFFF4511E), Color(0xFF00897B), Color(0xFFC0CA33),
)

private fun apColor(ap: WifiAp): Color = ApColors[Math.floorMod(ap.bssid.hashCode(), ApColors.size)]

@Composable
fun WifiScreen(scan: WifiScanViewModel, modifier: Modifier = Modifier) {
    val state by scan.state.collectAsState()
    // Scanning only while the screen is open and the app is in front: a background
    // app gets one scan in half an hour, so asking from there is wasted.
    LifecycleStartEffect(scan) {
        scan.start()
        onStopOrDispose { scan.stop() }
    }
    // The band of the network we are on, until the reader picks one.
    var bandIndex by rememberSaveable { mutableIntStateOf(-1) }
    val connectedBand = state.aps.firstOrNull { it.connected }?.let { bandOf(it) }
    val band = WifiBand.entries.getOrNull(bandIndex) ?: connectedBand ?: WifiBand.GHZ_2_4
    val shown = remember(state.aps, band) { sortForList(state.aps.filter { bandOf(it) == band }) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val blocker = state.blocker
        if (blocker != null) {
            item(key = "blocker") { BlockerCard(blocker, onGranted = scan::scanNow) }
            return@LazyColumn
        }
        item(key = "status") { ScanStatus(state.updatedAt, state.throttled, onRefresh = scan::scanNow) }
        item(key = "band") {
            val ghz = stringResource(R.string.unit_ghz)
            OptionRow(
                options = WifiBand.entries.map { "${it.key} $ghz" },
                selected = band.ordinal,
                enabled = true,
                onPick = { bandIndex = it },
            )
        }
        item(key = "graph") { ChannelGraph(band, shown) }
        if (shown.isEmpty()) {
            item(key = "none") {
                Text(
                    stringResource(R.string.wifi_none),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
        items(shown, key = { it.bssid }) { ApCard(it) }
    }
}

private fun bandOf(ap: WifiAp): WifiBand? = WifiBand.entries.firstOrNull { it.key == ap.band }

/** How old the shown results are, ticking, and the button for a fresh scan. */
@Composable
private fun ScanStatus(updatedAt: Long, throttled: Boolean, onRefresh: () -> Unit) {
    val ageSeconds by produceState(0, updatedAt) {
        while (true) {
            value = ((System.currentTimeMillis() - updatedAt) / 1000).toInt().coerceAtLeast(0)
            delay(1000)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (updatedAt > 0) {
                Text(
                    stringResource(R.string.wifi_scanned_ago, formatDuration(ageSeconds, durationUnits())),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            if (throttled) {
                Text(stringResource(R.string.wifi_throttled), style = MaterialTheme.typography.bodyMedium)
            }
        }
        IconButton(onClick = onRefresh) {
            Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.refresh))
        }
    }
}

/** What stands between the screen and a scan, and the one button that removes it. */
@Composable
private fun BlockerCard(blocker: WifiBlocker, onGranted: () -> Unit) {
    val context = LocalContext.current
    // A second refusal means the system no longer shows its dialog: then only the app's settings help.
    var refused by rememberSaveable { mutableStateOf(false) }
    val askPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        if (result.values.none { it }) refused = true
        onGranted()
    }
    // Coming back from the system's settings restarts the screen's scanning, which re-reads everything.
    val openSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    val (text, button) = when (blocker) {
        WifiBlocker.NO_PERMISSION -> R.string.wifi_needs_permission to R.string.allow
        WifiBlocker.LOCATION_OFF -> R.string.wifi_needs_location to R.string.open_settings
        WifiBlocker.WIFI_OFF -> R.string.wifi_is_off to R.string.open_settings
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(text), style = MaterialTheme.typography.bodyLarge)
            Button(onClick = {
                when (blocker) {
                    WifiBlocker.NO_PERMISSION -> if (refused) {
                        openSettings.launch(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                        )
                    } else {
                        askPermission.launch(WIFI_PERMISSIONS)
                    }
                    WifiBlocker.LOCATION_OFF -> openSettings.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    WifiBlocker.WIFI_OFF -> openSettings.launch(Intent(Settings.Panel.ACTION_WIFI))
                }
            }) { Text(stringResource(button), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

/**
 * Every network of the band as a hill over the channels it covers, as high as
 * its signal: overlapping hills are networks that share air.
 */
@Composable
private fun ChannelGraph(band: WifiBand, aps: List<WifiAp>) {
    val measurer = rememberTextMeasurer()
    val ink = MaterialTheme.colorScheme.onSurface
    val labelStyle = TextStyle(fontSize = 12.sp, color = ink)
    val nameStyle = TextStyle(fontSize = 13.sp)
    val hidden = stringResource(R.string.wifi_hidden)
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Canvas(Modifier.fillMaxWidth().height(GRAPH_HEIGHT).padding(8.dp)) {
            val left = 36.dp.toPx()
            val bottom = size.height - 20.dp.toPx()
            val top = 4.dp.toPx()
            val width = size.width - left
            fun x(mhz: Float) = left + (mhz - band.fromMhz) / (band.toMhz - band.fromMhz) * width
            fun y(dbm: Int) = bottom - (dbm.coerceIn(GRAPH_MIN_DBM, GRAPH_MAX_DBM) - GRAPH_MIN_DBM).toFloat() /
                (GRAPH_MAX_DBM - GRAPH_MIN_DBM) * (bottom - top)

            // Level lines every 20 dB, labelled at the left.
            for (dbm in GRAPH_MIN_DBM..GRAPH_MAX_DBM step 20) {
                val ly = y(dbm)
                drawLine(ink.copy(alpha = 0.2f), Offset(left, ly), Offset(size.width, ly), 1.dp.toPx())
                val label = measurer.measure(dbm.toString(), labelStyle)
                drawText(label, topLeft = Offset(0f, ly - label.size.height / 2f))
            }
            for (channel in channelTicks(band)) {
                val label = measurer.measure(channel.toString(), labelStyle)
                val cx = x(channelFrequency(band, channel).toFloat())
                drawText(label, topLeft = Offset(cx - label.size.width / 2f, bottom + 2.dp.toPx()))
            }
            // Weakest first, so the strong ones are drawn over them.
            for (ap in aps.sortedBy { it.levelDbm }) {
                val color = apColor(ap)
                val half = ap.widthMhz / 2f
                val x0 = x(ap.centerMhz - half)
                val x1 = x(ap.centerMhz + half)
                val peak = y(ap.levelDbm)
                val slope = (x1 - x0) * 0.15f
                val hill = Path().apply {
                    moveTo(x0, bottom)
                    cubicTo(x0 + slope / 2, bottom, x0 + slope / 2, peak, x0 + slope, peak)
                    lineTo(x1 - slope, peak)
                    cubicTo(x1 - slope / 2, peak, x1 - slope / 2, bottom, x1, bottom)
                }
                drawPath(hill, color.copy(alpha = 0.18f))
                drawPath(hill, color, style = Stroke(width = (if (ap.connected) 4 else 2).dp.toPx()))
                val name = measurer.measure(
                    ap.ssid ?: hidden,
                    nameStyle.copy(color = color),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    constraints = Constraints(maxWidth = (x1 - x0).toInt().coerceAtLeast(1) + 60.dp.roundToPx()),
                )
                val nx = ((x0 + x1) / 2 - name.size.width / 2f).coerceIn(left, size.width - name.size.width)
                drawText(name, topLeft = Offset(nx, (peak - name.size.height).coerceAtLeast(0f)))
            }
        }
    }
}

/** One network: its colour from the graph, name, level, then channel, width, protection, standard and MAC. */
@Composable
private fun ApCard(ap: WifiAp) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(14.dp).background(apColor(ap), CircleShape))
                Text(
                    ap.ssid ?: stringResource(R.string.wifi_hidden),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                )
                Text(dbmText(ap.levelDbm), style = MaterialTheme.typography.titleMedium)
            }
            if (ap.connected) ConnectedBadge()
            val details = buildList {
                ap.channel?.let { add("${stringResource(R.string.channel)} $it") }
                add("${ap.widthMhz} ${stringResource(R.string.unit_mhz)}")
                add(ap.security.label ?: stringResource(R.string.wifi_open))
                wifiStandardLabel(ap.standard, ap.frequencyMhz)?.let { add(it) }
            }
            Text(details.joinToString(" · "), style = MaterialTheme.typography.bodyLarge)
            Text(ap.bssid, style = MaterialTheme.typography.bodyLarge, fontFamily = FontFamily.Monospace)
        }
    }
}

/** The network we are on: a filled accent mark, not a tint, so it reads at a glance. */
@Composable
private fun ConnectedBadge() {
    Text(
        stringResource(R.string.wifi_connected),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}
