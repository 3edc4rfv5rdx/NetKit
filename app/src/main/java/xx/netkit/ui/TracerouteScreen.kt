package xx.netkit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import xx.netkit.Hop
import xx.netkit.HopStatus
import xx.netkit.PingStats
import xx.netkit.R
import xx.netkit.TracerouteViewModel
import xx.netkit.formatOneDecimal
import xx.netkit.formatRtt
import xx.netkit.shownHops

@Composable
fun TracerouteScreen(trace: TracerouteViewModel, initial: String = initialHost(), modifier: Modifier = Modifier) {
    val state by trace.state.collectAsState()
    var host by rememberSaveable { mutableStateOf(initial) }
    // Leaving the screen ends the run: nothing probes out of sight.
    DisposableEffect(trace) { onDispose { trace.stop() } }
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
                onStart = { trace.start(host) },
                onStop = trace::stop,
                note = hostNote(state.failure, state.failureText, state.address),
                isError = state.failure != null,
            )
        }
        item(key = "names") { ResolveNamesRow(enabled = !state.running) }
        items(hops, key = { it.ttl }) { hop ->
            HopCard(hop, trailing = { hop.stats?.let { HopTiming(it) } })
        }
        if (state.reached == false && hops.isNotEmpty()) {
            item(key = "not_reached") {
                Text(
                    stringResource(R.string.trace_not_reached),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

/**
 * The hop's number and who answered, with their name; [trailing] at the right
 * and [below] under it, for what each tool measures.
 */
@Composable
fun HopCard(
    hop: Hop,
    trailing: @Composable () -> Unit = {},
    below: @Composable () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    Card(colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    hop.ttl.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Monospace,
                    color = scheme.onSurface,
                    modifier = Modifier.width(36.dp),
                )
                SelectionContainer(Modifier.weight(1f)) {
                    Column {
                        when (hop.status) {
                            HopStatus.PROBING -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            HopStatus.SILENT -> Text(
                                stringResource(R.string.ping_no_answer),
                                style = MaterialTheme.typography.bodyLarge,
                                color = scheme.onSurface,
                            )
                            else -> {
                                Text(
                                    hop.address.orEmpty(),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    // The destination stands out as where the path ends.
                                    color = if (hop.status == HopStatus.TARGET) scheme.primary else scheme.onSurface,
                                )
                                hop.hostname?.let {
                                    Text(it, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
                                }
                                hop.message?.let {
                                    Text(it, style = MaterialTheme.typography.bodyMedium, color = scheme.error)
                                }
                            }
                        }
                    }
                }
                trailing()
            }
            below()
        }
    }
}

/** Average round trip, and the loss under it when there was any. */
@Composable
private fun HopTiming(stats: PingStats) {
    val scheme = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 8.dp)) {
        Text(
            stats.avgMs?.let { "${formatRtt(it)} ${stringResource(R.string.unit_ms)}" } ?: "—",
            style = MaterialTheme.typography.bodyLarge,
            fontFamily = FontFamily.Monospace,
        )
        val loss = stats.lossPercent
        if (loss != null && loss > 0) {
            Text(
                "${formatOneDecimal(loss)} %",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.error,
            )
        }
    }
}
