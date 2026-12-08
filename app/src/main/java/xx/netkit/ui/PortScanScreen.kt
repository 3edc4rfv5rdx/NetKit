package xx.netkit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import xx.netkit.OpenPort
import xx.netkit.PortScanState
import xx.netkit.PortScanViewModel
import xx.netkit.PortSet
import xx.netkit.R
import xx.netkit.formatRtt
import xx.netkit.parsePortList
import xx.netkit.portsOf
import xx.netkit.serviceName

/** What the custom field shows as an example of what it reads. */
private const val PORT_LIST_EXAMPLE = "22, 80, 8000-8100"

@Composable
fun PortScanScreen(scan: PortScanViewModel, initial: String = initialHost(), modifier: Modifier = Modifier) {
    val state by scan.state.collectAsState()
    var host by rememberSaveable { mutableStateOf(initial) }
    var setIndex by rememberSaveable { mutableStateOf(0) }
    var custom by rememberSaveable { mutableStateOf("") }
    LeaveEffect(stop = scan::stop, clear = scan::clear)

    val set = PortSet.entries[setIndex]
    val customPorts = remember(custom) { parsePortList(custom) }
    val ports = if (set == PortSet.CUSTOM) customPorts else portsOf(set)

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
                onStart = { ports?.let { scan.start(host, it) } },
                onStop = scan::stop,
                note = hostNote(state.failure, null, state.address),
                isError = state.failure != null,
                canStart = ports != null,
            )
        }
        item(key = "set") {
            OptionRow(
                options = PortSet.entries.map { setLabel(it) },
                selected = setIndex,
                enabled = !state.running,
                onPick = { setIndex = it },
            )
        }
        if (set == PortSet.CUSTOM) {
            item(key = "custom") {
                val invalid = custom.isNotBlank() && customPorts == null
                OutlinedTextField(
                    value = custom,
                    onValueChange = { custom = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.running,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge,
                    label = { Text(stringResource(R.string.ports_list)) },
                    trailingIcon = if (custom.isNotEmpty() && !state.running) {
                        { ClearButton { custom = "" } }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, autoCorrectEnabled = false),
                    supportingText = {
                        Text(
                            if (invalid) {
                                stringResource(R.string.ports_list_invalid)
                            } else {
                                "${stringResource(R.string.calc_hint)} $PORT_LIST_EXAMPLE"
                            },
                        )
                    },
                    isError = invalid,
                )
            }
        }
        if (state.running && state.total > 0) {
            item(key = "progress") { ProgressRow(state.done, state.total) }
        }
        if (state.done > 0) {
            item(key = "tally") { TallyCard(state) }
        }
        items(state.open, key = { it.port }) { OpenPortCard(it) }
    }
}

@Composable
private fun setLabel(set: PortSet): String = when (set) {
    PortSet.COMMON -> stringResource(R.string.ports_common)
    PortSet.SYSTEM -> "1–1024"
    PortSet.ALL -> stringResource(R.string.ports_all)
    PortSet.CUSTOM -> stringResource(R.string.ports_custom)
}

/** How the ports scanned so far answered. */
@Composable
private fun TallyCard(state: PortScanState) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            InfoRow(stringResource(R.string.ports_open), state.open.size.toString())
            InfoRow(stringResource(R.string.ports_closed), state.closed.toString())
            InfoRow(stringResource(R.string.ping_no_answer), state.silent.toString())
        }
    }
}

/** An open port: its number, what usually listens there, and the handshake's time. */
@Composable
private fun OpenPortCard(open: OpenPort) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SelectionContainer {
                Text(
                    open.port.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.width(88.dp),
                )
            }
            Text(
                serviceName(open.port).orEmpty(),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${formatRtt(open.ms)} ${stringResource(R.string.unit_ms)}",
                style = MaterialTheme.typography.bodyLarge,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}
