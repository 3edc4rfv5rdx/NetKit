package xx.netkit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import xx.netkit.AppSettings
import xx.netkit.R
import xx.netkit.WolDevice
import xx.netkit.WolStatus
import xx.netkit.WolViewModel
import xx.netkit.parseMac

/** What the MAC field shows as an example of what it reads. */
private const val MAC_EXAMPLE = "AA:BB:CC:DD:EE:FF"

@Composable
fun WolScreen(wol: WolViewModel, modifier: Modifier = Modifier) {
    val status by wol.status.collectAsState()
    val devices by AppSettings.wolDevices.collectAsState()
    var name by rememberSaveable { mutableStateOf("") }
    var mac by rememberSaveable { mutableStateOf("") }
    // The MAC of the device whose delete waits for a yes.
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    LeaveEffect(stop = {}, clear = wol::clear)
    val focus = LocalFocusManager.current
    val send = {
        focus.clearFocus()
        wol.send(name, mac)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "name") {
            TextInput(
                value = name,
                onValueChange = { name = it },
                label = stringResource(R.string.wol_name),
                modifier = Modifier.fillMaxWidth(),
                focusOnOpen = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Next,
                ),
            )
        }
        item(key = "mac") {
            val bad = mac.isNotBlank() && parseMac(mac) == null
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextInput(
                    value = mac,
                    onValueChange = { mac = it },
                    label = stringResource(R.string.wol_mac),
                    modifier = Modifier.weight(1f),
                    isError = bad,
                    supportingText = if (bad) stringResource(R.string.wol_bad_mac) else "${stringResource(R.string.calc_hint)} $MAC_EXAMPLE",
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Send,
                    ),
                    keyboardActions = KeyboardActions(onSend = { if (parseMac(mac) != null) send() }),
                )
                FilledIconButton(
                    onClick = send,
                    enabled = parseMac(mac) != null,
                    modifier = Modifier.padding(start = 8.dp).size(56.dp),
                ) {
                    Icon(Icons.Filled.PowerSettingsNew, stringResource(R.string.wol_wake), Modifier.size(32.dp))
                }
            }
        }
        status?.let { item(key = "status") { StatusLine(it) } }
        items(devices, key = { it.mac }) { device ->
            DeviceCard(device, onWake = { wol.send(device) }, onDelete = { deleting = device.mac })
        }
    }

    val doomed = devices.firstOrNull { it.mac == deleting }
    if (doomed != null) {
        val context = LocalContext.current
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("${stringResource(R.string.wol_forget)}?") },
            text = { Text(deviceLabel(doomed), style = MaterialTheme.typography.bodyLarge) },
            confirmButton = {
                FilledTonalButton(onClick = {
                    AppSettings.forgetWolDevice(context, doomed)
                    deleting = null
                }) { Text(stringResource(R.string.wol_forget)) }
            },
            dismissButton = { DialogDismissButton(stringResource(R.string.cancel)) { deleting = null } },
        )
    }
}

@Composable
private fun StatusLine(status: WolStatus) {
    val scheme = MaterialTheme.colorScheme
    val (text, color) = when (status) {
        is WolStatus.Sent -> "${stringResource(R.string.wol_sent)}: ${status.device.name.ifEmpty { status.device.mac }}" to scheme.primary
        WolStatus.BadMac -> stringResource(R.string.wol_bad_mac) to scheme.error
        WolStatus.NotLocal -> stringResource(R.string.wol_not_local) to scheme.error
        is WolStatus.Failed -> listOfNotNull(stringResource(R.string.probe_failed), status.text).joinToString(": ") to scheme.error
    }
    Text(text, style = MaterialTheme.typography.titleMedium, color = color)
}

/** A device's name and MAC, as the delete question names it. */
private fun deviceLabel(device: WolDevice): String =
    listOf(device.name, device.mac).filter { it.isNotEmpty() }.joinToString("\n")

/** A saved machine: a tap wakes it, the bin forgets it. */
@Composable
private fun DeviceCard(device: WolDevice, onWake: () -> Unit, onDelete: () -> Unit) {
    Card(
        onClick = onWake,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.PowerSettingsNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(end = 12.dp).size(28.dp),
            )
            Column(Modifier.weight(1f)) {
                if (device.name.isNotEmpty()) Text(device.name, style = MaterialTheme.typography.titleMedium)
                Text(device.mac, style = MaterialTheme.typography.bodyLarge, fontFamily = FontFamily.Monospace)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.wol_forget))
            }
        }
    }
}
