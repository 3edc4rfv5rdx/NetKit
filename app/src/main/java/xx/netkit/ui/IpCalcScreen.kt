package xx.netkit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import xx.netkit.IpCalcError
import xx.netkit.IpCalcInput
import xx.netkit.Ipv4Kind
import xx.netkit.Ipv4Subnet
import xx.netkit.R
import xx.netkit.ipv4Binary
import xx.netkit.longToIpv4
import xx.netkit.parseIpCalcInput

/** What the field holds when there is no address of the phone's own to start from. */
private const val FALLBACK_INPUT = "192.168.1.1/24"

/** The forms the field reads, shown under it. */
private const val INPUT_EXAMPLES = "192.168.1.10/24, 10.0.0.1 255.0.0.0"

/**
 * One field, results under it as you type. [initial] is the phone's own address
 * with its prefix, so the calculator opens on the network it is in.
 */
@Composable
fun IpCalcScreen(initial: String?, modifier: Modifier = Modifier) {
    var text by rememberSaveable { mutableStateOf(initial ?: FALLBACK_INPUT) }
    val input = remember(text) { parseIpCalcInput(text) }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val error = (input as? IpCalcInput.Bad)?.error
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(R.string.calc_input)) },
            // Uri: digits, dots and the slash on one keyboard.
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
            isError = error != null,
            supportingText = {
                Text(
                    when (error) {
                        IpCalcError.ADDRESS -> stringResource(R.string.calc_error_address)
                        IpCalcError.MASK -> stringResource(R.string.calc_error_mask)
                        null -> "${stringResource(R.string.calc_hint)}: $INPUT_EXAMPLES"
                    },
                )
            },
        )
        // A typo keeps the last good answer off the screen rather than showing a stale one.
        if (input is IpCalcInput.Ok) SubnetCard(input.subnet)
    }
}

@Composable
private fun SubnetCard(subnet: Ipv4Subnet) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        SelectionContainer(Modifier.padding(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val none = "—"
                InfoRow(stringResource(R.string.calc_address), longToIpv4(subnet.address))
                InfoRow(stringResource(R.string.row_network), "${longToIpv4(subnet.network)}/${subnet.prefix}")
                InfoRow(stringResource(R.string.row_mask), longToIpv4(subnet.mask))
                InfoRow(stringResource(R.string.calc_wildcard), longToIpv4(subnet.wildcard))
                InfoRow(stringResource(R.string.calc_broadcast), subnet.broadcast?.let(::longToIpv4) ?: none)
                InfoRow(stringResource(R.string.calc_first_host), longToIpv4(subnet.firstHost))
                InfoRow(stringResource(R.string.calc_last_host), longToIpv4(subnet.lastHost))
                InfoRow(stringResource(R.string.calc_hosts), groupDigits(subnet.hostCount))
                InfoRow(stringResource(R.string.calc_total), groupDigits(subnet.total))
                InfoRow(stringResource(R.string.calc_class), subnet.addressClass.toString())
                InfoRow(stringResource(R.string.calc_kind), stringResource(subnet.kind.labelRes()))

                Text(
                    stringResource(R.string.calc_binary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                val networkColor = MaterialTheme.colorScheme.primary
                BinaryLine(binaryWithNetworkBits(subnet.address, subnet.prefix, networkColor))
                BinaryLine(binaryWithNetworkBits(subnet.mask, subnet.prefix, networkColor))
            }
        }
    }
}

@Composable
private fun BinaryLine(text: AnnotatedString) {
    Text(text, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
}

/** The value bit by bit, its first [prefix] bits — the network part — in [color]. */
private fun binaryWithNetworkBits(value: Long, prefix: Int, color: Color): AnnotatedString {
    val bits = ipv4Binary(value)
    return buildAnnotatedString {
        var seen = 0
        for (ch in bits) {
            if (ch == '.') {
                append(ch)
                continue
            }
            if (seen < prefix) withStyle(SpanStyle(color = color)) { append(ch) } else append(ch)
            seen++
        }
    }
}

/** 16777214 -> "16 777 214": host counts run to ten digits. */
private fun groupDigits(value: Long): String =
    value.toString().reversed().chunked(3).joinToString(" ").reversed()

private fun Ipv4Kind.labelRes(): Int = when (this) {
    Ipv4Kind.THIS_NETWORK -> R.string.kind_this_network
    Ipv4Kind.PRIVATE -> R.string.kind_private
    Ipv4Kind.SHARED -> R.string.kind_shared
    Ipv4Kind.LOOPBACK -> R.string.kind_loopback
    Ipv4Kind.LINK_LOCAL -> R.string.kind_link_local
    Ipv4Kind.DOCUMENTATION -> R.string.kind_documentation
    Ipv4Kind.MULTICAST -> R.string.kind_multicast
    Ipv4Kind.RESERVED -> R.string.kind_reserved
    Ipv4Kind.BROADCAST -> R.string.kind_broadcast
    Ipv4Kind.PUBLIC -> R.string.kind_public
}
