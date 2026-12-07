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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import xx.netkit.AppSettings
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
