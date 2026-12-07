package xx.netkit

/**
 * The Wi-Fi analyzer's model, free of Android so the JVM tests cover it.
 */

/** How a network is protected, from the strongest to none. */
enum class WifiSecurity(val label: String?) {
    WPA3_ENTERPRISE("WPA3-Enterprise"),
    WPA2_ENTERPRISE("WPA2-Enterprise"),
    WPA2_WPA3("WPA2/WPA3"),
    WPA3("WPA3"),
    WPA2("WPA2"),
    WPA("WPA"),
    WEP("WEP"),
    /** Enhanced Open: encrypted, but no password. */
    OWE("OWE"),
    /** No label of its own: the screen says it in the reader's language. */
    OPEN(null),
}

/**
 * ScanResult.capabilities read into one word, e.g. "[WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS]"
 * is WPA2, "[RSN-SAE-CCMP][ESS]" WPA3, "[RSN-PSK+SAE-CCMP]" the mixed mode.
 */
fun wifiSecurity(capabilities: String): WifiSecurity {
    val caps = capabilities.uppercase()
    val sae = "SAE" in caps
    val psk = "PSK" in caps
    return when {
        "EAP" in caps && ("SUITE_B_192" in caps || "EAP_SUITE_B" in caps || sae) -> WifiSecurity.WPA3_ENTERPRISE
        "EAP" in caps -> WifiSecurity.WPA2_ENTERPRISE
        sae && psk -> WifiSecurity.WPA2_WPA3
        sae -> WifiSecurity.WPA3
        // Before RSN: Enhanced Open is announced inside an RSN element too.
        "OWE" in caps -> WifiSecurity.OWE
        "RSN" in caps || "WPA2" in caps -> WifiSecurity.WPA2
        "WPA" in caps -> WifiSecurity.WPA
        "WEP" in caps -> WifiSecurity.WEP
        else -> WifiSecurity.OPEN
    }
}

/** ScanResult.channelWidth (CHANNEL_WIDTH_20MHZ = 0 … CHANNEL_WIDTH_320MHZ = 5) in MHz; 80+80 counts as 160. */
fun channelWidthMhz(code: Int): Int = when (code) {
    1 -> 40
    2 -> 80
    3, 4 -> 160
    5 -> 320
    else -> 20
}

data class WifiAp(
    /** Null for a hidden network. */
    val ssid: String?,
    val bssid: String,
    val levelDbm: Int,
    /** The primary channel's frequency. */
    val frequencyMhz: Int,
    val widthMhz: Int,
    /** The middle of the whole channel, which for 40 MHz and wider is not the primary. */
    val centerMhz: Int,
    val security: WifiSecurity,
    /** One of the WIFI_STANDARD_* values, as for [wifiStandardLabel]; 0 when unknown. */
    val standard: Int,
    val connected: Boolean,
) {
    val band: String? get() = wifiBand(frequencyMhz)
    val channel: Int? get() = wifiChannel(frequencyMhz)
}

/** The middle of the channel: the reported centre when there is one, else the primary frequency. */
fun channelCenter(frequencyMhz: Int, widthMhz: Int, centerFreq0: Int): Int =
    if (widthMhz > 20 && centerFreq0 > 0) centerFreq0 else frequencyMhz

/** The bands the analyzer offers, as [wifiBand] names them, with the span each is drawn over. */
enum class WifiBand(val key: String, val fromMhz: Int, val toMhz: Int) {
    GHZ_2_4("2.4", 2401, 2495),
    GHZ_5("5", 5150, 5895),
    GHZ_6("6", 5925, 7125),
}

/**
 * Strongest first; the connected network leads among equals so it is easy to find.
 * A BSSID heard twice (on two links of one radio) is kept once, at its strongest.
 */
fun sortForList(aps: List<WifiAp>): List<WifiAp> =
    aps.sortedWith(compareByDescending<WifiAp> { it.levelDbm }.thenByDescending { it.connected })
        .distinctBy { it.bssid }

/** The channels labelled under the graph of [band]: every 20 MHz channel, every other one in 6 GHz. */
fun channelTicks(band: WifiBand): List<Int> = when (band) {
    WifiBand.GHZ_2_4 -> (1..13).toList()
    WifiBand.GHZ_5 -> (36..64 step 4) + (100..144 step 4) + (149..177 step 4)
    WifiBand.GHZ_6 -> (1..233 step 8).toList()
}

/** The frequency of [channel] in [band]: the inverse of [wifiChannel]. */
fun channelFrequency(band: WifiBand, channel: Int): Int = when (band) {
    WifiBand.GHZ_2_4 -> if (channel == 14) 2484 else 2407 + channel * 5
    WifiBand.GHZ_5 -> 5000 + channel * 5
    WifiBand.GHZ_6 -> 5950 + channel * 5
}

/** How far the graph can be stretched by hand, against its drawn width. */
const val MIN_GRAPH_ZOOM = 0.5f
const val MAX_GRAPH_ZOOM = 4f

/**
 * The scroll offset that keeps the point under the fingers, [anchor] px from
 * the viewport's left, in place when the graph's width goes from [oldWidth]
 * to [newWidth]; kept within what the new width can scroll.
 */
fun anchoredOffset(offset: Float, anchor: Float, oldWidth: Float, newWidth: Float, viewport: Float): Float {
    if (oldWidth <= 0f) return 0f
    val moved = (offset + anchor) * newWidth / oldWidth - anchor
    return moved.coerceIn(0f, (newWidth - viewport).coerceAtLeast(0f))
}
