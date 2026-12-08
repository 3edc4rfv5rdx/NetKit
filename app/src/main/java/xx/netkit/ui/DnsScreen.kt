package xx.netkit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import xx.netkit.WhoisViewModel
import xx.netkit.WhoisState
import xx.netkit.WhoisFailure
import xx.netkit.WhoisField
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import xx.netkit.DnsFailure
import xx.netkit.DnsRecord
import xx.netkit.DnsServer
import xx.netkit.DnsState
import xx.netkit.DnsType
import xx.netkit.DnsViewModel
import xx.netkit.R
import xx.netkit.formatDuration
import xx.netkit.formatRtt

/** The two lookups the screen offers, picked above the results. */
private val MODES = listOf("DNS", "Whois")
private const val MODE_WHOIS = 1

@Composable
fun DnsScreen(dns: DnsViewModel, whois: WhoisViewModel, initial: String = initialHost(), modifier: Modifier = Modifier) {
    val state by dns.state.collectAsState()
    val whoisState by whois.state.collectAsState()
    var host by rememberSaveable { mutableStateOf(initial) }
    var serverIndex by rememberSaveable { mutableStateOf(0) }
    var mode by rememberSaveable { mutableStateOf(0) }
    LeaveEffect(stop = dns::stop, clear = dns::clear)
    LeaveEffect(stop = whois::stop, clear = whois::clear)
    val groups = remember(state.records) { state.records.groupBy { it.type }.toList() }
    val isWhois = mode == MODE_WHOIS
    val running = state.running || whoisState.running

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "host") {
            HostRow(
                host = host,
                onHostChange = { host = it },
                running = running,
                onStart = { if (isWhois) whois.start(host) else dns.start(host, DnsServer.entries[serverIndex]) },
                onStop = {
                    dns.stop()
                    whois.stop()
                },
                note = if (isWhois) whoisNote(whoisState) else dnsNote(state),
                isError = if (isWhois) whoisNoteIsError(whoisState) else state.failure != null,
            )
        }
        item(key = "mode") {
            OptionRow(options = MODES, selected = mode, enabled = !running, onPick = { mode = it })
        }
        if (isWhois) {
            whoisResults(whoisState)
            return@LazyColumn
        }
        item(key = "server") {
            OptionRow(
                options = DnsServer.entries.map { it.address ?: stringResource(R.string.dns_network) },
                selected = serverIndex,
                enabled = !running,
                onPick = { serverIndex = it },
            )
        }
        if (state.unanswered.isNotEmpty()) {
            item(key = "unanswered") {
                Text(
                    "${stringResource(R.string.dns_unanswered)}: ${state.unanswered.joinToString(", ") { it.name }}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        if (!state.running && state.failure == null && state.elapsedMs != null && state.records.isEmpty()) {
            item(key = "none") {
                Text(stringResource(R.string.dns_no_records), style = MaterialTheme.typography.bodyLarge)
            }
        }
        items(groups, key = { it.first }) { (type, records) -> TypeCard(type, records, state.asked) }
    }
}

/** Whois: the main fields, the servers asked, a referral that failed, and the last server's whole reply. */
private fun LazyListScope.whoisResults(state: WhoisState) {
    if (state.summary.isNotEmpty()) {
        item(key = "summary") {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                SelectionContainer {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        state.summary.forEach { (field, values) ->
                            InfoRow(stringResource(field.labelRes()), values.joinToString("\n"))
                        }
                    }
                }
            }
        }
    }
    if (state.servers.isNotEmpty()) {
        item(key = "servers") {
            Text(state.servers.joinToString(" → "), style = MaterialTheme.typography.bodyMedium)
        }
    }
    // A referral that failed after an earlier server answered: its reply stays, the failure under it.
    if (state.text != null && state.failure != null && state.failure != WhoisFailure.NOT_FOUND) {
        item(key = "partial") {
            Text(
                listOfNotNull(stringResource(R.string.probe_failed), state.failureText).joinToString(": "),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
    state.text?.let { text ->
        item(key = "text") {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                SelectionContainer {
                    Text(
                        text,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                    )
                }
            }
        }
    }
}

/** Under the host field for whois: what was asked, or why nothing came of it. */
@Composable
private fun whoisNote(state: WhoisState): String? = when {
    state.failure == WhoisFailure.BAD_NAME -> stringResource(R.string.dns_bad_name)
    state.failure == WhoisFailure.NOT_FOUND -> listOfNotNull(state.asked, stringResource(R.string.whois_not_found)).joinToString(": ")
    state.failure != null && state.text == null ->
        listOfNotNull(stringResource(R.string.probe_failed), state.failureText).joinToString(": ")
    else -> state.asked
}

/** The note is an error unless a failed referral left an earlier reply to show. */
private fun whoisNoteIsError(state: WhoisState): Boolean =
    state.failure != null && (state.text == null || state.failure == WhoisFailure.NOT_FOUND)

private fun WhoisField.labelRes(): Int = when (this) {
    WhoisField.REGISTRAR -> R.string.whois_registrar
    WhoisField.CREATED -> R.string.whois_created
    WhoisField.UPDATED -> R.string.whois_updated
    WhoisField.EXPIRES -> R.string.whois_expires
    WhoisField.STATUS -> R.string.whois_status
    WhoisField.NAME_SERVERS -> R.string.whois_name_servers
    WhoisField.NETWORK -> R.string.whois_network
    WhoisField.NET_NAME -> R.string.whois_net_name
    WhoisField.ORGANIZATION -> R.string.whois_organization
    WhoisField.COUNTRY -> R.string.whois_country
}

/** Under the host field: what was asked and how long it took, or why nothing came of it. */
@Composable
private fun dnsNote(state: DnsState): String? = when (state.failure) {
    DnsFailure.BAD_NAME -> stringResource(R.string.dns_bad_name)
    DnsFailure.NO_SUCH_DOMAIN -> stringResource(R.string.dns_no_such_domain)
    DnsFailure.SERVER_ERROR -> listOfNotNull(stringResource(R.string.dns_server_error), state.failureText).joinToString(": ")
    DnsFailure.TIMEOUT -> stringResource(R.string.dns_timeout)
    DnsFailure.FAILED -> listOfNotNull(stringResource(R.string.probe_failed), state.failureText).joinToString(": ")
    null -> listOfNotNull(
        state.asked,
        state.elapsedMs?.let { "${formatRtt(it)} ${stringResource(R.string.unit_ms)}" },
    ).joinToString(" · ").ifEmpty { null }
}

/** The records of one type: each value, the name it belongs to when that is not the one asked, and how long it may be kept. */
@Composable
private fun TypeCard(type: DnsType, records: List<DnsRecord>, asked: String?) {
    val units = durationUnits()
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AccentMark(type.name)
            records.forEach { record ->
                Row {
                    SelectionContainer(Modifier.weight(1f)) {
                        Column {
                            Text(record.value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            if (!record.name.equals(asked, ignoreCase = true)) {
                                Text(record.name, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    Text(
                        "TTL ${formatDuration(record.ttl.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), units)}",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
            }
        }
    }
}
