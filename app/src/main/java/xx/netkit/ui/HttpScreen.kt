package xx.netkit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import xx.netkit.CERT_WARN_DAYS
import xx.netkit.CertInfo
import xx.netkit.HttpChainEnd
import xx.netkit.HttpHop
import xx.netkit.HttpViewModel
import xx.netkit.R
import xx.netkit.daysLeft
import xx.netkit.formatRtt
import java.text.DateFormat
import java.util.Date

/** How many of a certificate's names are listed before the rest are only counted. */
private const val NAMES_SHOWN = 6

@Composable
fun HttpScreen(http: HttpViewModel, initial: String = initialHost(), modifier: Modifier = Modifier) {
    val state by http.state.collectAsState()
    var host by rememberSaveable { mutableStateOf(initial) }
    LeaveEffect(stop = http::stop, clear = http::clear)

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
                onStart = { http.start(host) },
                onStop = http::stop,
                note = if (state.badUrl) stringResource(R.string.http_bad_url) else null,
                isError = state.badUrl,
            )
        }
        itemsIndexed(state.hops, key = { index, _ -> "hop$index" }) { _, hop -> HopCard(hop) }
        state.chainEnd?.let { end ->
            item(key = "end") {
                Text(
                    stringResource(if (end == HttpChainEnd.LOOP) R.string.http_loop else R.string.http_too_many),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        state.certError?.let { error ->
            item(key = "cert_error") {
                Text(
                    "${stringResource(R.string.http_cert_failed)}: $error",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        state.cert?.let { cert -> item(key = "cert") { CertCard(cert) } }
    }
}

/** One request: the status in a filled mark, the time, the address, and what answered or went wrong. */
@Composable
private fun HopCard(hop: HttpHop) {
    val scheme = MaterialTheme.colorScheme
    Card(colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val status = hop.status
                if (status != null) {
                    // A failing status is told by the mark's fill, not only by a tint of text.
                    val fill = if (status >= 400) scheme.error else scheme.primary
                    val onFill = if (status >= 400) scheme.onError else scheme.onPrimary
                    Text(
                        status.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = onFill,
                        modifier = Modifier
                            .background(fill, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                    Text(
                        hop.message.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f).padding(start = 12.dp),
                    )
                } else {
                    Text(
                        stringResource(R.string.probe_failed),
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.error,
                        modifier = Modifier.weight(1f),
                    )
                }
                hop.ms?.let {
                    Text("${formatRtt(it)} ${stringResource(R.string.unit_ms)}", style = MaterialTheme.typography.bodyLarge)
                }
            }
            SelectionContainer {
                Text(hop.url, style = MaterialTheme.typography.bodyLarge, fontFamily = FontFamily.Monospace)
            }
            hop.server?.let { InfoRow(stringResource(R.string.http_server), it) }
            hop.error?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = scheme.error) }
        }
    }
}

/** The certificate: whom it is for, who issued it, its dates, the connection, and every problem with it. */
@Composable
private fun CertCard(cert: CertInfo) {
    val scheme = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val dates = DateFormat.getDateInstance(DateFormat.MEDIUM, locale)
    val days = daysLeft(cert.notAfterMs, System.currentTimeMillis())
    val dayUnit = stringResource(R.string.unit_day)
    Card(colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AccentMark("${stringResource(R.string.http_certificate)} · ${cert.host}")
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    cert.subject?.let { InfoRow(stringResource(R.string.http_subject), it) }
                    if (cert.names.isNotEmpty()) {
                        val shown = cert.names.take(NAMES_SHOWN).joinToString("\n")
                        val more = cert.names.size - NAMES_SHOWN
                        InfoRow(stringResource(R.string.http_names), if (more > 0) "$shown\n+$more" else shown)
                    }
                    cert.issuer?.let { InfoRow(stringResource(R.string.http_issuer), it) }
                    InfoRow(stringResource(R.string.http_valid_from), dates.format(Date(cert.notBeforeMs)))
                    InfoRow(
                        stringResource(R.string.http_valid_until),
                        "${dates.format(Date(cert.notAfterMs))} ($days $dayUnit)",
                    )
                    cert.protocol?.let { InfoRow(stringResource(R.string.http_protocol), it) }
                    cert.cipher?.let { InfoRow(stringResource(R.string.http_cipher), it) }
                }
            }
            val problems = buildList {
                if (days < 0) add(stringResource(R.string.http_expired))
                else if (days < CERT_WARN_DAYS) add(stringResource(R.string.http_expiring))
                if (!cert.nameMatches) add(stringResource(R.string.http_name_mismatch))
                cert.trustError?.let { add("${stringResource(R.string.http_not_trusted)}: $it") }
            }
            if (problems.isEmpty()) {
                Text(stringResource(R.string.http_trusted), style = MaterialTheme.typography.bodyLarge, color = scheme.primary)
            } else {
                problems.forEach { Text(it, style = MaterialTheme.typography.bodyLarge, color = scheme.error) }
            }
        }
    }
}
