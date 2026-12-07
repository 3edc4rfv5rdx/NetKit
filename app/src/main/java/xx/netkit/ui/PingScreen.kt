package xx.netkit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import xx.netkit.AppSettings
import xx.netkit.PingFailure
import xx.netkit.PingState
import xx.netkit.PingStats
import xx.netkit.PingViewModel
import xx.netkit.Probe
import xx.netkit.ProbeState
import xx.netkit.R
import xx.netkit.formatOneDecimal
import xx.netkit.formatRtt

/** Probes per run on offer, the first the default; null runs until stopped. */
private val COUNTS: List<Int?> = listOf(null, 3, 10, 60)

/** Seconds between probes on offer; 0.2 is the least ping allows an app. */
private val INTERVALS = listOf(1.0, 0.5, 0.2)

/** Bars in the chart: the newest probes, oldest on the left. */
private const val CHART_BARS = 60

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PingScreen(ping: PingViewModel, modifier: Modifier = Modifier) {
    val state by ping.state.collectAsState()
    // The last host used, or a well-known one the first time.
    var host by rememberSaveable { mutableStateOf(AppSettings.hostHistory.value.firstOrNull() ?: AppSettings.DEFAULT_HOST) }
    var countIndex by rememberSaveable { mutableStateOf(0) }
    var intervalIndex by rememberSaveable { mutableStateOf(0) }
    val focus = LocalFocusManager.current
    // Leaving the screen ends the run: nothing pings out of sight.
    DisposableEffect(ping) { onDispose { ping.stop() } }

    val start = {
        focus.clearFocus()
        ping.start(host, COUNTS[countIndex], INTERVALS[intervalIndex])
    }
    // Newest on top, so the latest probe is in view without scrolling.
    val newestFirst = remember(state.probes) { state.probes.asReversed() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "host") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HostField(
                    value = host,
                    onValueChange = { host = it },
                    onGo = start,
                    modifier = Modifier.weight(1f),
                    enabled = !state.running,
                    isError = state.failure != null,
                    supportingText = hostNote(state),
                )
                FilledIconButton(
                    onClick = { if (state.running) ping.stop() else start() },
                    enabled = state.running || host.isNotBlank(),
                    // As tall as the field beside it, so it reads as the screen's main button.
                    modifier = Modifier.padding(start = 8.dp).size(56.dp),
                ) {
                    val iconModifier = Modifier.size(32.dp)
                    if (state.running) {
                        Icon(Icons.Filled.Stop, stringResource(R.string.ping_stop), iconModifier)
                    } else {
                        Icon(Icons.Filled.PlayArrow, stringResource(R.string.ping_start), iconModifier)
                    }
                }
            }
        }
        item(key = "options") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OptionRow(
                    label = stringResource(R.string.ping_count),
                    options = COUNTS.map { it?.toString() ?: "∞" },
                    selected = countIndex,
                    enabled = !state.running,
                    onPick = { countIndex = it },
                )
                val seconds = stringResource(R.string.unit_s)
                OptionRow(
                    label = stringResource(R.string.ping_interval),
                    options = INTERVALS.map { "${formatOneDecimal(it)} $seconds" },
                    selected = intervalIndex,
                    enabled = !state.running,
                    onPick = { intervalIndex = it },
                )
            }
        }
        state.stats?.let { stats ->
            item(key = "stats") { StatsCard(stats, state.probes) }
        }
        items(newestFirst, key = { it.seq }) { ProbeRow(it) }
    }
}

/** Under the field: the address a name resolved to, or why nothing came of it. */
@Composable
private fun hostNote(state: PingState): String? = when (state.failure) {
    PingFailure.UNKNOWN_HOST -> stringResource(R.string.ping_unknown_host)
    PingFailure.FAILED -> listOfNotNull(stringResource(R.string.ping_failed), state.failureText).joinToString(": ")
    null -> state.address
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionRow(label: String, options: List<String>, selected: Int, enabled: Boolean, onPick: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(0.3f))
        SingleChoiceSegmentedButtonRow(Modifier.weight(0.7f)) {
            options.forEachIndexed { index, text ->
                SegmentedButton(
                    selected = index == selected,
                    onClick = { onPick(index) },
                    enabled = enabled,
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    colors = accentSegmentedColors(),
                    icon = {},
                ) { Text(text, style = MaterialTheme.typography.titleMedium, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun StatsCard(stats: PingStats, probes: List<Probe>) {
    val ms = stringResource(R.string.unit_ms)
    fun rtt(value: Double?) = value?.let { "${formatRtt(it)} $ms" } ?: "—"
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    InfoRow(stringResource(R.string.ping_sent), stats.sent.toString())
                    InfoRow(stringResource(R.string.ping_received), stats.received.toString())
                    InfoRow(
                        stringResource(R.string.ping_loss),
                        stats.lossPercent?.let { "${formatOneDecimal(it)} %" } ?: "—",
                    )
                    InfoRow(stringResource(R.string.ping_jitter), rtt(stats.jitterMs))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    InfoRow(stringResource(R.string.ping_min), rtt(stats.minMs))
                    InfoRow(stringResource(R.string.ping_avg), rtt(stats.avgMs))
                    InfoRow(stringResource(R.string.ping_max), rtt(stats.maxMs))
                }
            }
            RttChart(probes.takeLast(CHART_BARS))
        }
    }
}

/**
 * The newest round trips as bars, scaled to the slowest among them; a probe
 * that got no reply is a full-height bar in the error colour.
 */
@Composable
private fun RttChart(probes: List<Probe>) {
    val okColor = MaterialTheme.colorScheme.primary
    val lostColor = MaterialTheme.colorScheme.error
    val scaleMax = probes.mapNotNull { it.rttMs }.maxOrNull() ?: 0.0
    Canvas(Modifier.fillMaxWidth().height(56.dp)) {
        val slot = size.width / CHART_BARS
        val barWidth = slot * 0.7f
        probes.forEachIndexed { index, probe ->
            val rtt = probe.rttMs
            val (fraction, color) = when {
                probe.state != ProbeState.OK || rtt == null -> 1f to lostColor
                // A bar never vanishes: even the fastest reply shows as a sliver.
                scaleMax <= 0.0 -> 0.05f to okColor
                else -> (rtt / scaleMax).toFloat().coerceIn(0.05f, 1f) to okColor
            }
            val height = size.height * fraction
            drawRect(
                color = color,
                topLeft = Offset(index * slot, size.height - height),
                size = Size(barWidth, height),
            )
        }
    }
}

@Composable
private fun ProbeRow(probe: Probe) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            probe.seq.toString(),
            style = MaterialTheme.typography.bodyLarge,
            fontFamily = FontFamily.Monospace,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.weight(0.15f),
        )
        when (probe.state) {
            ProbeState.OK -> {
                Text(
                    probe.ttl?.let { "TTL $it" }.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.weight(0.35f),
                )
                Text(
                    "${formatRtt(probe.rttMs ?: 0.0)} ${stringResource(R.string.unit_ms)}",
                    style = MaterialTheme.typography.bodyLarge,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(0.5f),
                    textAlign = TextAlign.End,
                )
            }
            ProbeState.LOST -> ProbeProblem(stringResource(R.string.ping_no_answer), scheme.error)
            ProbeState.ERROR -> ProbeProblem(probe.message.orEmpty(), scheme.error)
        }
    }
}

@Composable
private fun RowScope.ProbeProblem(text: String, color: Color) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = color, modifier = Modifier.weight(0.85f))
}
