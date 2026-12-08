package xx.netkit.ui

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import xx.netkit.AppSettings
import xx.netkit.PingFailure
import xx.netkit.R
import xx.netkit.hostSuggestions

/**
 * The host field every probing tool opens with. The hosts used before drop
 * down under it: those containing what is typed while typing, all of them
 * from the arrow at the right.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostField(
    value: String,
    onValueChange: (String) -> Unit,
    onGo: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null,
) {
    val history by AppSettings.hostHistory.collectAsState()
    var expanded by remember { mutableStateOf(false) }
    // The arrow shows the whole list; typing narrows it to matches.
    var showAll by remember { mutableStateOf(false) }
    val suggestions = remember(history, value, showAll) { hostSuggestions(history, value, showAll) }

    ExposedDropdownMenuBox(
        expanded = expanded && suggestions.isNotEmpty(),
        onExpandedChange = { open ->
            expanded = open
            showAll = open
        },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = {
                onValueChange(it)
                expanded = true
                showAll = false
            },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable, enabled),
            enabled = enabled,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge,
            label = { Text(stringResource(R.string.host)) },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (value.isNotEmpty() && enabled) {
                        ClearButton {
                            onValueChange("")
                            expanded = false
                        }
                    }
                    if (history.isNotEmpty()) {
                        ExposedDropdownMenuDefaults.TrailingIcon(
                            expanded = expanded && suggestions.isNotEmpty(),
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.SecondaryEditable, enabled)
                                .padding(end = 12.dp),
                        )
                    }
                }
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
                autoCorrectEnabled = false,
            ),
            keyboardActions = KeyboardActions(onGo = {
                expanded = false
                if (value.isNotBlank()) onGo()
            }),
            supportingText = supportingText?.let { text -> @Composable { Text(text) } },
            isError = isError,
        )
        ExposedDropdownMenu(
            expanded = expanded && suggestions.isNotEmpty(),
            onDismissRequest = { expanded = false },
        ) {
            suggestions.forEach { host ->
                DropdownMenuItem(
                    text = { Text(host, style = MaterialTheme.typography.bodyLarge) },
                    onClick = {
                        onValueChange(host)
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

/** A host field opens on the last host used, or a well-known one the first time. */
fun initialHost(): String = AppSettings.hostHistory.value.firstOrNull() ?: AppSettings.DEFAULT_HOST

/**
 * The top of every probing tool: the host field and the round Start/Stop in
 * the accent beside it, as tall as the field so it reads as the screen's main button.
 * [canStart] false holds the start back while the tool's other input is not usable.
 */
@Composable
fun HostRow(
    host: String,
    onHostChange: (String) -> Unit,
    running: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    note: String?,
    isError: Boolean,
    canStart: Boolean = true,
) {
    val focus = LocalFocusManager.current
    val start = {
        // The keyboard's Go starts too, so the check is here and not only on the button.
        if (canStart) {
            focus.clearFocus()
            onStart()
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        HostField(
            value = host,
            onValueChange = onHostChange,
            onGo = start,
            modifier = Modifier.weight(1f),
            enabled = !running,
            isError = isError,
            supportingText = note,
        )
        RunButton(
            running = running,
            onStart = start,
            onStop = onStop,
            enabled = running || (host.isNotBlank() && canStart),
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** The round Start/Stop in the accent: every tool's main button. */
@Composable
fun RunButton(
    running: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    FilledIconButton(
        onClick = { if (running) onStop() else onStart() },
        enabled = enabled,
        modifier = modifier.size(56.dp),
    ) {
        val iconModifier = Modifier.size(32.dp)
        if (running) {
            Icon(Icons.Filled.Stop, stringResource(R.string.stop), iconModifier)
        } else {
            Icon(Icons.Filled.PlayArrow, stringResource(R.string.start), iconModifier)
        }
    }
}

/** Under the host field: the address a name resolved to, or why nothing came of it. */
@Composable
fun hostNote(failure: PingFailure?, failureText: String?, address: String?, hostname: String? = null): String? =
    when (failure) {
        PingFailure.UNKNOWN_HOST -> stringResource(R.string.unknown_host)
        PingFailure.FAILED -> listOfNotNull(stringResource(R.string.probe_failed), failureText).joinToString(": ")
        null -> listOfNotNull(address, hostname).joinToString(" · ").ifEmpty { null }
    }

/**
 * The tick for reverse-DNS names, one setting shared by ping, traceroute and
 * MTR. Locked while a run is going: a run keeps the choice it started with.
 */
@Composable
fun ResolveNamesRow(enabled: Boolean) {
    val context = LocalContext.current
    val resolve by AppSettings.resolveNames.collectAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = resolve, enabled = enabled, role = Role.Checkbox) {
                AppSettings.setResolveNames(context, it)
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The row takes the tap; the box only shows the state.
        Checkbox(checked = resolve, onCheckedChange = null, enabled = enabled)
        Text(
            stringResource(R.string.resolve_names),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

/**
 * Leaving a probing tool ends its run and drops its results, so it opens empty
 * next time. The phone turning or changing language recreates the screen
 * without the user leaving it: then the run only stops, and what it found stays.
 */
@Composable
fun LeaveEffect(stop: () -> Unit, clear: () -> Unit) {
    val activity = LocalActivity.current
    DisposableEffect(Unit) {
        onDispose { if (activity?.isChangingConfigurations == true) stop() else clear() }
    }
}
