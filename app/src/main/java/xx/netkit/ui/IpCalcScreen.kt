package xx.netkit.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledIconButton
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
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
    // The prefix asked for; null until the user picks one. Kept apart from the
    // input, so editing the address does not lose it, and fitted to each new subnet.
    var requestedSplit by rememberSaveable { mutableStateOf<Int?>(null) }
    val input = remember(text) { parseIpCalcInput(text) }
    val subnet = (input as? IpCalcInput.Ok)?.subnet
    val splitRange = subnet?.let { it.prefix + 1..it.maxSplitPrefix }
    val split = splitRange?.takeUnless { it.isEmpty() }?.let { range ->
        (requestedSplit ?: range.first).coerceIn(range)
    }

    // One lazy list for everything: the parts of a large split run to millions
    // of rows, and only the ones on screen are ever worked out.
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "input") {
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
                trailingIcon = { if (text.isNotEmpty()) ClearButton { text = "" } },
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
        }
        // A typo keeps the last good answer off the screen rather than showing a stale one.
        if (subnet == null) return@LazyColumn
        item(key = "subnet") { SubnetCard(subnet) }
        if (split == null || splitRange == null) return@LazyColumn
        item(key = "split") {
            SplitControl(
                subnet = subnet,
                split = split,
                canLess = split > splitRange.first,
                canMore = split < splitRange.last,
                onChange = { requestedSplit = it },
            )
        }
        val own = subnet.splitIndexOfAddress(split)
        items(count = subnet.splitCount(split), key = { "part$it" }) { index ->
            SplitPartCard(index, subnet.splitPart(split, index), isOwn = index == own)
        }
    }
}

/** "Split into /27", the round − and + in the accent that change it, and how many parts that makes. */
@Composable
private fun SplitControl(subnet: Ipv4Subnet, split: Int, canLess: Boolean, canMore: Boolean, onChange: (Int) -> Unit) {
    Column(Modifier.padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.calc_split),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            FilledIconButton(onClick = { onChange(split - 1) }, enabled = canLess) {
                Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.calc_split_less))
            }
            Text(
                "/$split",
                style = MaterialTheme.typography.titleMedium,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            FilledIconButton(onClick = { onChange(split + 1) }, enabled = canMore) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.calc_split_more))
            }
        }
        InfoRow(stringResource(R.string.calc_subnets), groupDigits(subnet.splitCount(split).toLong()))
    }
}

/** One part of the split; the one the typed address falls in is outlined. */
@Composable
private fun SplitPartCard(index: Int, part: Ipv4Subnet, isOwn: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Card(
        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer),
        border = if (isOwn) BorderStroke(2.dp, scheme.primary) else null,
    ) {
        SelectionContainer(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        groupDigits(index + 1L),
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 12.dp),
                    )
                    Text(
                        "${longToIpv4(part.network)}/${part.prefix}",
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                InfoRow(
                    "${stringResource(R.string.calc_host_range)} (${groupDigits(part.hostCount)})",
                    hostRange(part),
                )
                InfoRow(stringResource(R.string.calc_broadcast), part.broadcast?.let(::longToIpv4) ?: NONE)
            }
        }
    }
}

/** "192.168.1.33 – 192.168.1.62", or the one address of a /32. */
private fun hostRange(part: Ipv4Subnet): String =
    if (part.firstHost == part.lastHost) longToIpv4(part.firstHost)
    else "${longToIpv4(part.firstHost)} \u2013 ${longToIpv4(part.lastHost)}"

/** Shown where a subnet has no such address: the broadcast of a /31 or /32. */
private const val NONE = "\u2014"

@Composable
private fun SubnetCard(subnet: Ipv4Subnet) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        SelectionContainer(Modifier.padding(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                InfoRow(stringResource(R.string.calc_address), longToIpv4(subnet.address))
                InfoRow(stringResource(R.string.row_network), "${longToIpv4(subnet.network)}/${subnet.prefix}")
                InfoRow(stringResource(R.string.row_mask), longToIpv4(subnet.mask))
                InfoRow(stringResource(R.string.calc_wildcard), longToIpv4(subnet.wildcard))
                InfoRow(stringResource(R.string.calc_broadcast), subnet.broadcast?.let(::longToIpv4) ?: NONE)
                InfoRow(stringResource(R.string.calc_first_host), longToIpv4(subnet.firstHost))
                InfoRow(stringResource(R.string.calc_last_host), longToIpv4(subnet.lastHost))
                InfoRow(stringResource(R.string.calc_hosts), groupDigits(subnet.hostCount))
                InfoRow(stringResource(R.string.calc_total), groupDigits(subnet.total))
                InfoRow(stringResource(R.string.calc_class), subnet.addressClass.toString())
                InfoRow(stringResource(R.string.calc_kind), stringResource(subnet.kind.labelRes()))

                Text(
                    stringResource(R.string.calc_binary),
                    style = MaterialTheme.typography.bodyLarge,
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
    // Small on purpose: 35 monospaced characters have to fit a phone's width.
    Text(text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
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
