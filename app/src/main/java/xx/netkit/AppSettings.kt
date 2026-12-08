package xx.netkit

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.content.res.XmlResourceParser
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** Light/dark override; SYSTEM follows the device setting. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** How many accents the palette offers; the colours themselves are in ui/Common.kt. */
const val ACCENT_COUNT = 6

/**
 * Process-wide settings, backed by SharedPreferences and exposed as [StateFlow]
 * for Compose. Call [load] once before the UI reads them.
 */
object AppSettings {
    private const val PREFS = "netkit"
    private const val KEY_THEME = "theme_mode"
    private const val KEY_ACCENT = "accent_index"
    private const val KEY_LANGUAGE = "language"
    private const val KEY_HOST_HISTORY = "host_history"
    private const val KEY_RESOLVE_NAMES = "resolve_names"
    private const val KEY_WOL_DEVICES = "wol_devices"
    /** One key per band: the band's name follows. */
    private const val KEY_GRAPH_ZOOM = "graph_zoom_"

    /** What a host field opens with before anything has been typed into one. */
    const val DEFAULT_HOST = "8.8.8.8"

    /** How many hosts the history keeps. */
    private const val HOST_HISTORY_SIZE = 10

    private val _themeMode = MutableStateFlow(ThemeMode.SYSTEM)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _accentIndex = MutableStateFlow(0)
    val accentIndex: StateFlow<Int> = _accentIndex.asStateFlow()

    /**
     * Hosts typed into the tools, newest first, each once: the host fields offer
     * them as you type. One list for every tool, so a host pinged is at hand in
     * the next tool too.
     */
    private val _hostHistory = MutableStateFlow<List<String>>(emptyList())
    val hostHistory: StateFlow<List<String>> = _hostHistory.asStateFlow()

    /**
     * Whether ping, traceroute and MTR look up the reverse-DNS name of every
     * address they show. Off, they stay numeric and send no DNS queries of their own.
     */
    private val _resolveNames = MutableStateFlow(true)
    val resolveNames: StateFlow<Boolean> = _resolveNames.asStateFlow()

    /** The machines Wake-on-LAN has sent to, the latest first. */
    private val _wolDevices = MutableStateFlow<List<WolDevice>>(emptyList())
    val wolDevices: StateFlow<List<WolDevice>> = _wolDevices.asStateFlow()

    fun load(context: Context) {
        val prefs = prefs(context)
        _themeMode.value = enumOr(prefs.getString(KEY_THEME, null), ThemeMode.SYSTEM)
        _accentIndex.value = prefs.getInt(KEY_ACCENT, 0).coerceIn(0, ACCENT_COUNT - 1)
        _hostHistory.value = prefs.getString(KEY_HOST_HISTORY, null)
            ?.split('\n')
            ?.filter { it.isNotBlank() }
            .orEmpty()
        _resolveNames.value = prefs.getBoolean(KEY_RESOLVE_NAMES, true)
        _wolDevices.value = decodeWolDevices(prefs.getString(KEY_WOL_DEVICES, null))
    }

    fun rememberWolDevice(context: Context, device: WolDevice) {
        saveWolDevices(context, withWolDevice(_wolDevices.value, device))
    }

    fun forgetWolDevice(context: Context, device: WolDevice) {
        saveWolDevices(context, _wolDevices.value.filterNot { it.mac == device.mac })
    }

    private fun saveWolDevices(context: Context, devices: List<WolDevice>) {
        _wolDevices.value = devices
        prefs(context).edit { putString(KEY_WOL_DEVICES, encodeWolDevices(devices)) }
    }

    fun setResolveNames(context: Context, resolve: Boolean) {
        _resolveNames.value = resolve
        prefs(context).edit { putBoolean(KEY_RESOLVE_NAMES, resolve) }
    }

    /** The Wi-Fi graph's stretch for one band, 1 when never set. */
    fun graphZoom(context: Context, bandKey: String): Float =
        prefs(context).getFloat(KEY_GRAPH_ZOOM + bandKey, 1f)

    fun setGraphZoom(context: Context, bandKey: String, zoom: Float) {
        prefs(context).edit { putFloat(KEY_GRAPH_ZOOM + bandKey, zoom) }
    }

    /** [host] to the front of the history; an earlier copy, in any letter case, goes. */
    fun rememberHost(context: Context, host: String) {
        val history = addToHistory(_hostHistory.value, host, HOST_HISTORY_SIZE)
        _hostHistory.value = history
        prefs(context).edit { putString(KEY_HOST_HISTORY, history.joinToString("\n")) }
    }

    fun setThemeMode(context: Context, mode: ThemeMode) {
        _themeMode.value = mode
        prefs(context).edit { putString(KEY_THEME, mode.name) }
    }

    fun setAccentIndex(context: Context, index: Int) {
        val clamped = index.coerceIn(0, ACCENT_COUNT - 1)
        _accentIndex.value = clamped
        prefs(context).edit { putInt(KEY_ACCENT, clamped) }
    }

    /**
     * The per-app language below API 33, where the platform does not keep one.
     * Read straight from the file: it is needed while the activity attaches,
     * before [load].
     */
    fun languageTag(context: Context): String = prefs(context).getString(KEY_LANGUAGE, null).orEmpty()

    fun setLanguageTag(context: Context, tag: String) {
        prefs(context).edit { putString(KEY_LANGUAGE, tag) }
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: fallback

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** [item] first, without its earlier copies, the list cut to [limit]. Blank items are not kept. */
fun addToHistory(history: List<String>, item: String, limit: Int): List<String> {
    val clean = item.trim()
    if (clean.isEmpty()) return history
    return (listOf(clean) + history.filterNot { it.equals(clean, ignoreCase = true) }).take(limit)
}

/**
 * What the drop-down offers: every host from the arrow; while typing, those
 * containing the text, in any letter case, but not the very host already typed.
 */
fun hostSuggestions(history: List<String>, typed: String, showAll: Boolean): List<String> {
    if (showAll) return history
    val text = typed.trim()
    if (text.isEmpty()) return emptyList()
    return history.filter { it.contains(text, ignoreCase = true) && !it.equals(text, ignoreCase = true) }
}

// ---------- Language ----------

/** One entry of the language picker; [tag] empty means "follow the device". */
data class LanguageOption(val tag: String, val label: String)

/**
 * The languages this build ships, read from res/xml/locales_config.xml, each
 * named in itself. Read from the XML directly: LocaleConfig, which would do it,
 * needs API 34.
 */
fun supportedLanguages(context: Context, systemLabel: String): List<LanguageOption> {
    val tags = mutableListOf<String>()
    context.resources.getXml(R.xml.locales_config).use { parser ->
        while (parser.next() != XmlResourceParser.END_DOCUMENT) {
            if (parser.eventType == XmlResourceParser.START_TAG && parser.name == "locale") {
                parser.getAttributeValue(ANDROID_NS, "name")?.let(tags::add)
            }
        }
    }
    val languages = tags.map { tag ->
        val locale = Locale.forLanguageTag(tag)
        LanguageOption(
            tag = tag,
            label = locale.getDisplayLanguage(locale)
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() },
        )
    }.sortedBy { it.label.lowercase(Locale.getDefault()) }
    return listOf(LanguageOption("", systemLabel)) + languages
}

private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

/**
 * The per-app language; empty for "follow the device". The platform holds it
 * from API 33, [AppSettings] below that.
 */
fun currentLanguageTag(context: Context): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.getSystemService(LocaleManager::class.java)
            .applicationLocales
            .takeUnless { it.isEmpty }
            ?.get(0)
            ?.toLanguageTag()
            .orEmpty()
    } else {
        AppSettings.languageTag(context)
    }

/**
 * From API 33 the system persists the choice and recreates the activity;
 * below that the app does both, and [localizedContext] applies it.
 */
fun setLanguageTag(activity: Activity, tag: String) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        activity.getSystemService(LocaleManager::class.java).applicationLocales =
            if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
    } else {
        AppSettings.setLanguageTag(activity, tag)
        activity.recreate()
    }
}

/**
 * The activity's base context in the chosen language, below API 33; from 33
 * the platform does this itself and [base] comes back as it is.
 */
fun localizedContext(base: Context): Context {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
    val tag = AppSettings.languageTag(base)
    val locale = if (tag.isEmpty()) Resources.getSystem().configuration.locales[0] else Locale.forLanguageTag(tag)
    // The shared About and updater modules pick their strings by the default
    // locale; set back to the device's too, so "follow the device" undoes an
    // earlier choice without a restart.
    Locale.setDefault(locale)
    if (tag.isEmpty()) return base
    // Only the locale is set: an empty Configuration overrides nothing else, so
    // orientation and screen size still follow the device.
    val override = Configuration().apply { setLocale(locale) }
    return base.createConfigurationContext(override)
}
