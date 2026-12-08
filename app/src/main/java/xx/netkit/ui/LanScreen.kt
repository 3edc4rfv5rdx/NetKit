package xx.netkit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.LaptopMac
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.PhoneIphone
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import xx.netkit.DeviceKind
import xx.netkit.LanBlocker
import xx.netkit.LanDevice
import xx.netkit.LanViewModel
import xx.netkit.R
import xx.netkit.Screen
import xx.netkit.formatRtt

/** The tools a found device can be handed to, by tap. */
private val HANDOFF_TOOLS = listOf(Screen.PING, Screen.TRACEROUTE, Screen.MTR, Screen.PORTS, Screen.DNS)

@Composable
fun LanScreen(lan: LanViewModel, onOpenTool: (Screen, String) -> Unit, modifier: Modifier = Modifier) {
    val state by lan.state.collectAsState()
    // Back from a tool opened on a device: the list where it was left.
    val listState = rememberLazyListState(lan.listIndex, lan.listOffset)
    // Leaving the screen ends the sweep; what it found stays for the way back.
    DisposableEffect(lan) {
        onDispose {
            lan.stop()
            lan.listIndex = listState.firstVisibleItemIndex
            lan.listOffset = listState.firstVisibleItemScrollOffset
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = listState,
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
            item(key = "progress") { ProgressRow(state.done, state.total) }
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
                    Icon(
                        deviceIcon(device.kind),
                        contentDescription = null,
                        tint = deviceColor(device.kind)?.let { readableOn(it, MaterialTheme.colorScheme.surfaceContainer) }
                            ?: MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(end = 12.dp).size(32.dp),
                    )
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
                device.model?.let { Text(it, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold) }
                if (device.openPorts.isNotEmpty()) {
                    Text(
                        "${stringResource(R.string.lan_ports)}: ${device.openPorts.joinToString(", ")}",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
        // Tinted with the accent, so the menu stands out from the white cards under it.
        DropdownMenu(
            expanded = menu,
            onDismissRequest = { menu = false },
            containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                .compositeOver(MaterialTheme.colorScheme.surface),
        ) {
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

private fun deviceIcon(kind: DeviceKind): ImageVector = when (kind) {
    DeviceKind.ROUTER -> Icons.Filled.Router
    // The robot, not a phone: the two phone outlines differ by a few pixels.
    DeviceKind.ANDROID -> Icons.Filled.Android
    DeviceKind.APPLE_MOBILE -> Icons.Filled.PhoneIphone
    DeviceKind.MAC -> Icons.Filled.LaptopMac
    DeviceKind.WINDOWS -> Icons.Filled.DesktopWindows
    DeviceKind.LINUX -> Icons.Filled.Terminal
    DeviceKind.PRINTER -> Icons.Filled.Print
    DeviceKind.TV -> Icons.Filled.Tv
    DeviceKind.NAS -> Icons.Filled.Storage
    DeviceKind.CAMERA -> Icons.Filled.Videocam
    DeviceKind.UNKNOWN -> Icons.Filled.Devices
}

/** How far a kind's colour is lifted toward white on a dark card. */
private const val DARK_LIFT = 0.4f

/**
 * [color] as it reads on [background]: on a dark card the deep ones (indigo,
 * brown) are lifted toward white, keeping their hue, so they do not sink into it.
 */
private fun readableOn(color: Color, background: Color): Color =
    if (background.luminance() < 0.5f) lerp(color, Color.White, DARK_LIFT) else color

/** One colour per kind, so kinds tell apart at a glance; null for unknown, drawn in the text colour. */
private fun deviceColor(kind: DeviceKind): Color? = when (kind) {
    DeviceKind.ROUTER -> Color(0xFFF57C00)
    DeviceKind.ANDROID -> Color(0xFF2E9E5B)
    DeviceKind.APPLE_MOBILE -> Color(0xFFE91E63)
    DeviceKind.MAC -> Color(0xFF8E24AA)
    DeviceKind.WINDOWS -> Color(0xFF0078D4)
    DeviceKind.LINUX -> Color(0xFF00897B)
    DeviceKind.PRINTER -> Color(0xFF6D4C41)
    DeviceKind.TV -> Color(0xFFD32F2F)
    DeviceKind.NAS -> Color(0xFF546E7A)
    DeviceKind.CAMERA -> Color(0xFF3949AB)
    DeviceKind.UNKNOWN -> null
}
