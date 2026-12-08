package xx.netkit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonColors
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import xx.netkit.ACCENT_COUNT
import xx.netkit.DurationUnits
import xx.netkit.R
import xx.netkit.ThemeMode

// ---------- Theme ----------

// The window is a distinct tone from the containers, so dialogs and cards stand
// out against the screen behind them. Dark as in Steps; light a shade deeper than
// Steps' F1F2F4, so the white cards read clearly against it.
val WindowLight = Color(0xFFE2E4E8)
val WindowDark = Color(0xFF121212)
private val TonalButtonDark = Color(0xFF5A5A5A)

private val LightColors = lightColorScheme(
    background = WindowLight,
    surface = WindowLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color.White,
)

private val DarkColors = darkColorScheme(
    background = WindowDark,
    surface = WindowDark,
    surfaceContainerLowest = Color(0xFF1A1A1A),
    surfaceContainerLow = Color(0xFF1F1F1F),
    surfaceContainer = Color(0xFF242424),
    surfaceContainerHigh = Color(0xFF2A2A2A),
    surfaceContainerHighest = Color(0xFF303030),
    // Tonal buttons must read as buttons against the dark window.
    secondaryContainer = TonalButtonDark,
    onSecondaryContainer = Color.White,
)

/**
 * Accent choices, the same six as in Steps: mid-tones that hold contrast on
 * both windows and carry white text as a button fill.
 */
val AccentPalette = listOf(
    Color(0xFF00897B), // teal
    Color(0xFF1E88E5), // blue
    Color(0xFF5C6BC0), // indigo
    Color(0xFF8E24AA), // purple
    Color(0xFFEF6C00), // orange
    Color(0xFFE53935), // red
).also { check(it.size == ACCENT_COUNT) }

fun accentAt(index: Int): Color = AccentPalette[index.coerceIn(AccentPalette.indices)]

/** Free of Compose, so the activity can ask it before the first frame. */
fun isDarkTheme(mode: ThemeMode, systemInDark: Boolean): Boolean = when (mode) {
    ThemeMode.SYSTEM -> systemInDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/** Every text style a step larger than Material's, for reading at arm's length. */
private const val TEXT_SCALE = 1.15f

// Arithmetic on an unspecified size throws; Material's styles specify both, the guard is for a future one that does not.
private fun TextStyle.scaled(): TextStyle = copy(
    fontSize = if (fontSize.isSpecified) fontSize * TEXT_SCALE else fontSize,
    lineHeight = if (lineHeight.isSpecified) lineHeight * TEXT_SCALE else lineHeight,
)

private val AppTypography = Typography().let { t ->
    Typography(
        displayLarge = t.displayLarge.scaled(),
        displayMedium = t.displayMedium.scaled(),
        displaySmall = t.displaySmall.scaled(),
        headlineLarge = t.headlineLarge.scaled(),
        headlineMedium = t.headlineMedium.scaled(),
        headlineSmall = t.headlineSmall.scaled(),
        titleLarge = t.titleLarge.scaled(),
        titleMedium = t.titleMedium.scaled(),
        titleSmall = t.titleSmall.scaled(),
        bodyLarge = t.bodyLarge.scaled(),
        bodyMedium = t.bodyMedium.scaled(),
        bodySmall = t.bodySmall.scaled(),
        labelLarge = t.labelLarge.scaled(),
        labelMedium = t.labelMedium.scaled(),
        labelSmall = t.labelSmall.scaled(),
    )
}

@Composable
fun NetKitTheme(themeMode: ThemeMode, accentIndex: Int, content: @Composable () -> Unit) {
    val dark = isDarkTheme(themeMode, isSystemInDarkTheme())
    val base = if (dark) DarkColors else LightColors
    val scheme = base.copy(
        primary = accentAt(accentIndex),
        onPrimary = Color.White,
        // No grey text anywhere: what Material draws in the muted tone — labels,
        // field hints, secondary lines — is black or white like the rest.
        onSurfaceVariant = base.onSurface,
    )
    MaterialTheme(colorScheme = scheme, typography = AppTypography, content = content)
}

// ---------- Fields ----------

/** The X at the end of a text field that empties it. */
@Composable
private fun ClearButton(onClear: () -> Unit) {
    IconButton(onClick = onClear) {
        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.clear))
    }
}

/**
 * Every text field of the app: one line in large type, with the X that empties
 * it and leaves the cursor in it. [focusOnOpen] puts the cursor in when the
 * screen opens, at the end of what is there, without bringing up the
 * keyboard. [trailing] goes after the X.
 */
@Composable
fun TextInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    focusOnOpen: Boolean = false,
    isError: Boolean = false,
    supportingText: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    onCleared: () -> Unit = {},
    trailing: @Composable () -> Unit = {},
) {
    val focus = remember { FocusRequester() }
    // The field keeps its own cursor; a value set from outside (cleared, picked
    // from a list) shows with the cursor at its end.
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val shown = if (field.text == value) field else TextFieldValue(value, TextRange(value.length))
    // Once per screen: a list scrolled away from the field and back, or the phone
    // turned, brings it back without taking the focus again.
    var focusedOnce by rememberSaveable { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    if (focusOnOpen && !focusedOnce) {
        // Here and not on the screen: the field is on screen by the time it runs.
        LaunchedEffect(Unit) {
            focusedOnce = true
            focus.requestFocus()
            // The cursor only: the keyboard comes up when the field is tapped. Both
            // requests go out together on the next frame, and the later one wins.
            keyboard?.hide()
        }
    }
    OutlinedTextField(
        value = shown,
        onValueChange = {
            field = it
            if (it.text != value) onValueChange(it.text)
        },
        modifier = modifier.focusRequester(focus),
        enabled = enabled,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        label = { Text(label) },
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (value.isNotEmpty() && enabled) {
                    ClearButton {
                        onValueChange("")
                        onCleared()
                        focus.requestFocus()
                    }
                }
                trailing()
            }
        },
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        supportingText = supportingText?.let { text -> @Composable { Text(text) } },
        isError = isError,
    )
}

// ---------- Choices ----------

/**
 * Segmented buttons that read at a glance: the picked one filled with the
 * accent, the rest plain cards. A run in progress locks them; the pick stays
 * in the accent, only paler, so it still shows what is running.
 */
@Composable
fun accentSegmentedColors(): SegmentedButtonColors {
    val scheme = MaterialTheme.colorScheme
    return SegmentedButtonDefaults.colors(
        activeContainerColor = scheme.primary,
        activeContentColor = scheme.onPrimary,
        activeBorderColor = scheme.primary,
        inactiveContainerColor = scheme.surfaceContainer,
        inactiveContentColor = scheme.onSurface,
        inactiveBorderColor = scheme.outline,
        disabledActiveContainerColor = scheme.primary.copy(alpha = 0.55f),
        disabledActiveContentColor = scheme.onPrimary,
        disabledActiveBorderColor = scheme.primary.copy(alpha = 0.55f),
        disabledInactiveContainerColor = scheme.surfaceContainer,
        disabledInactiveContentColor = scheme.onSurface,
        disabledInactiveBorderColor = scheme.outline.copy(alpha = 0.38f),
    )
}

/**
 * One choice among a few, as accent-filled segmented buttons in large type;
 * with a [label], it stands at the left and the buttons take the rest.
 */
@Composable
fun OptionRow(
    options: List<String>,
    selected: Int,
    enabled: Boolean,
    onPick: (Int) -> Unit,
    label: String? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (label != null) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(0.3f))
        }
        SingleChoiceSegmentedButtonRow(if (label != null) Modifier.weight(0.7f) else Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, text ->
                SegmentedButton(
                    selected = index == selected,
                    onClick = { onPick(index) },
                    enabled = enabled,
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    colors = accentSegmentedColors(),
                    icon = {},
                ) { Text(text, style = MaterialTheme.typography.titleMedium, maxLines = 1) }
            }
        }
    }
}

/** Units for [formatDuration] in the reader's language. */
@Composable
fun durationUnits() = DurationUnits(
    day = stringResource(R.string.unit_day),
    hour = stringResource(R.string.unit_hour),
    minute = stringResource(R.string.unit_minute),
    second = stringResource(R.string.unit_s),
)

/** A signal level, "−54 dBm", with a true minus sign. */
@Composable
fun dbmText(dbm: Int): String {
    val number = if (dbm < 0) "\u2212${-dbm}" else dbm.toString()
    return "$number ${stringResource(R.string.unit_dbm)}"
}

/** A filled accent label, so a mark reads by its shape and not by a tint. */
@Composable
fun AccentMark(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

// ---------- Result rows ----------

/**
 * A label on the left, its value in bold on the right; the tools' result lines.
 * The label takes only its own width, so a long value such as a host range
 * gets the rest of the line.
 */
@Composable
fun InfoRow(label: String, value: String) {
    Row {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

/** A run's progress: the bar, and the percent done beside it. */
@Composable
fun ProgressRow(done: Int, total: Int) {
    val fraction = if (total > 0) done.toFloat() / total else 0f
    Row(verticalAlignment = Alignment.CenterVertically) {
        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.weight(1f))
        Text(
            "${(fraction * 100).toInt()} %",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

// ---------- Dialog pieces ----------

private val DIALOG_BUTTON_PADDING = PaddingValues(horizontal = 16.dp, vertical = 8.dp)

@Composable
fun DialogDismissButton(text: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, contentPadding = DIALOG_BUTTON_PADDING) {
        Text(text, maxLines = 1)
    }
}

/** Single choice from a labelled list; scrolls, since the language list can grow. */
@Composable
fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: T?,
    label: @Composable (T) -> String,
    onDismiss: () -> Unit,
    onPick: (T) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = option == selected, onClick = { onPick(option) })
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option == selected, onClick = { onPick(option) })
                        Text(
                            text = label(option),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = { DialogDismissButton(stringResource(R.string.cancel), onDismiss) },
    )
}

/** One accent colour, ringed when it is the one in force. */
@Composable
fun AccentSwatch(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(color = color, shape = CircleShape)
            .border(
                width = if (selected) 3.dp else 0.dp,
                color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                shape = CircleShape,
            )
            .clickable(onClick = onClick),
    )
}
