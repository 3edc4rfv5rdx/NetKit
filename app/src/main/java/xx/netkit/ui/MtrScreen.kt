package xx.netkit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import xx.netkit.MtrViewModel
import xx.netkit.PingStats
import xx.netkit.R
import xx.netkit.formatOneDecimal
import xx.netkit.formatRtt
import xx.netkit.shownHops

@Composable
fun MtrScreen(mtr: MtrViewModel, initial: String = initialHost(), modifier: Modifier = Modifier) {
    val state by mtr.state.collectAsState()
    var host by rememberSaveable { mutableStateOf(initial) }
    // Leaving the screen ends the run: nothing probes out of sight.
    DisposableEffect(mtr) { onDispose { mtr.stop() } }
    val hops = remember(state.hops) { shownHops(state.hops) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "host") {
            HostRow(
                host = host,
                onHostChange = { host = it },
                running = state.running,
                onStart = { mtr.start(host) },
                onStop = mtr::stop,
                note = hostNote(state.failure, state.failureText, state.address),
                isError = state.failure != null,
            )
        }
        item(key = "names") { ResolveNamesRow(enabled = !state.running) }
        items(hops, key = { it.ttl }) { hop ->
            HopCard(hop, below = { hop.stats?.let { MtrMetrics(it) } })
        }
    }
}

/** Loss, then the newest, average, best and worst round trip, in columns as mtr has them (best and worst as min and max). */
@Composable
private fun MtrMetrics(stats: PingStats) {
    val scheme = MaterialTheme.colorScheme
    fun rtt(value: Double?) = value?.let(::formatRtt) ?: "—"
    val loss = stats.lossPercent
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, start = 36.dp)) {
        Metric(
            stringResource(R.string.ping_loss),
            loss?.let { "${formatOneDecimal(it)}%" } ?: "—",
            // Any loss at all shows in the error colour: it is what MTR is run to find.
            if (loss != null && loss > 0) scheme.error else scheme.onSurface,
        )
        Metric(stringResource(R.string.mtr_last), rtt(stats.lastMs), scheme.onSurface)
        Metric(stringResource(R.string.ping_avg), rtt(stats.avgMs), scheme.onSurface)
        Metric(stringResource(R.string.ping_min), rtt(stats.minMs), scheme.onSurface)
        Metric(stringResource(R.string.ping_max), rtt(stats.maxMs), scheme.onSurface)
    }
}

@Composable
private fun RowScope.Metric(label: String, value: String, color: Color) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, color = color, maxLines = 1)
    }
}
