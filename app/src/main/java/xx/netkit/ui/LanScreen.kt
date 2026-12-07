package xx.netkit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import xx.netkit.LanBlocker
import xx.netkit.LanDevice
import xx.netkit.LanViewModel
import xx.netkit.R
import xx.netkit.Screen
import xx.netkit.formatRtt

/** The tools a found device can be handed to, by tap. */
private val HANDOFF_TOOLS = listOf(Screen.PING, Screen.TRACEROUTE, Screen.MTR)

@Composable
fun LanScreen(lan: LanViewModel, onOpenTool: (Screen, String) -> Unit, modifier: Modifier = Modifier) {
    val state by lan.state.collectAsState()
    // Leaving the screen ends the sweep; what it found stays for the way back.
    DisposableEffect(lan) { onDispose { lan.stop() } }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "head") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val blocker = state.blocker
                    val headline = when {
                        blocker == LanBlocker.NOT_LOCAL -> stringResource(R.string.lan_not_local)
                        blocker == LanBlocker.NO_IPV4 -> stringResource(R.string.lan_no_ipv4)
                        state.subnet != null -> state.subnet
                        else -> stringResource(R.string.lan_hint)
                    }
                    Text(headline.orEmpty(), style = MaterialTheme.typography.titleMedium)
                    if (state.subnet != null) {
                        val count = state.devices.size
                        Text(
                            "${stringResource(R.string.lan_found)}: $count",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
                RunButton(running = state.running, onStart = lan::start, onStop = lan::stop)
            }
        }
        if (state.running && state.total > 0) {
            item(key = "progress") {
                LinearProgressIndicator(
                    progress = { state.done.toFloat() / state.total },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        items(state.devices, key = { it.value }) { device ->
            DeviceCard(device, onOpenTool)
        }
    }
}

/** One device: address and round trip, its names, the ports that took a connection; a tap offers the tools. */
@Composable
private fun DeviceCard(device: LanDevice, onOpenTool: (Screen, String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Card(
            onClick = { menu = true },
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        device.address,
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.weight(1f),
                    )
                    device.rttMs?.let {
                        Text("${formatRtt(it)} ${stringResource(R.string.unit_ms)}", style = MaterialTheme.typography.titleMedium)
                    }
                }
                val marks = buildList {
                    if (device.isSelf) add(stringResource(R.string.lan_this_device))
                    if (device.isGateway) add(stringResource(R.string.row_gateway))
                }
                if (marks.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { marks.forEach { AccentMark(it) } }
                }
                device.names.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
                if (device.openPorts.isNotEmpty()) {
                    Text(
                        "${stringResource(R.string.lan_ports)}: ${device.openPorts.joinToString(", ")}",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            HANDOFF_TOOLS.forEach { tool ->
                DropdownMenuItem(
                    text = { Text(stringResource(tool.titleRes), style = MaterialTheme.typography.bodyLarge) },
                    onClick = {
                        menu = false
                        onOpenTool(tool, device.address)
                    },
                )
            }
        }
    }
}
