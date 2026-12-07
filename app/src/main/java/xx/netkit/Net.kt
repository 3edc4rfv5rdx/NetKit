package xx.netkit

/**
 * Network helpers free of Android, shared by every tool and covered by JVM tests.
 */

/** Dotted IPv4 mask for a prefix length, 24 -> 255.255.255.0. */
fun prefixToMask(prefix: Int): String = longToIpv4(prefixToMaskValue(prefix))

/** Dotted form of the low 32 bits of [value]. */
fun longToIpv4(value: Long): String =
    (3 downTo 0).joinToString(".") { ((value shr (it * 8)) and 0xFF).toString() }

private val IPV4 = Regex("""^((25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\.){3}(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)$""")

// Loose on purpose: a body that is only hex digits and colons, with at least two
// colons, is an address and not a captive portal's page. No resolver is involved.
private val IPV6 = Regex("""^[0-9A-Fa-f:]{2,39}$""")

/** True for a bare IPv4 or IPv6 literal; never resolves anything. */
fun isIpLiteral(text: String): Boolean =
    IPV4.matches(text) || (IPV6.matches(text) && text.count { it == ':' } >= 2)

/** Wi-Fi band of a channel frequency, as the label people know it, or null. */
fun wifiBand(frequencyMhz: Int): String? = when (frequencyMhz) {
    in 2400..2500 -> "2.4"
    in 4900..5899 -> "5"
    in 5925..7125 -> "6"
    else -> null
}

/** The 32-bit value of a dotted IPv4 address, or null when [text] is not one. */
fun parseIpv4(text: String): Long? {
    if (!IPV4.matches(text)) return null
    return text.split('.').fold(0L) { acc, octet -> (acc shl 8) or octet.toLong() }
}

/** Prefix length of a dotted mask, or null when it is not a mask (its ones not all on the left). */
fun maskToPrefix(text: String): Int? {
    val value = parseIpv4(text) ?: return null
    val prefix = java.lang.Long.bitCount(value)
    return prefix.takeIf { prefixToMaskValue(it) == value }
}

/** The mask of a prefix as a 32-bit value. */
fun prefixToMaskValue(prefix: Int): Long {
    require(prefix in 0..32) { "IPv4 prefix out of range: $prefix" }
    // Shifting by 32 is a no-op on the JVM, so 0 is handled apart.
    return if (prefix == 0) 0L else (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
}

/** The channel number of a Wi-Fi frequency: 2412 -> 1, 2484 -> 14, 5180 -> 36, 5955 -> 1 (6 GHz); null off the bands. */
fun wifiChannel(frequencyMhz: Int): Int? = when (frequencyMhz) {
    2484 -> 14
    in 2412..2472 -> (frequencyMhz - 2407) / 5
    in 4915..5885 -> (frequencyMhz - 5000) / 5
    in 5955..7115 -> (frequencyMhz - 5950) / 5
    else -> null
}

/**
 * Signal as a percentage, the way phones and routers commonly show it:
 * −100 dBm and below is 0 %, −50 dBm and above 100 %, linear between.
 */
fun signalPercent(rssiDbm: Int): Int = (2 * (rssiDbm + 100)).coerceIn(0, 100)

/**
 * WifiInfo's standard as people know it; null when unknown. The numbers are
 * ScanResult's WIFI_STANDARD_* constants, written out so this stays free of Android.
 * 802.11ax on 6 GHz is sold as Wi-Fi 6E.
 */
fun wifiStandardLabel(standard: Int, frequencyMhz: Int): String? = when (standard) {
    1 -> "802.11a/b/g"
    4 -> "Wi‑Fi 4 (802.11n)"
    5 -> "Wi‑Fi 5 (802.11ac)"
    6 -> if (wifiBand(frequencyMhz) == "6") "Wi‑Fi 6E (802.11ax)" else "Wi‑Fi 6 (802.11ax)"
    7 -> "WiGig (802.11ad)"
    8 -> "Wi‑Fi 7 (802.11be)"
    else -> null
}

/** Units for [formatDuration], in the reader's language. */
data class DurationUnits(val day: String, val hour: String, val minute: String, val second: String)

/** "1 d 2 h", "45 min", "30 s": the two largest parts that are not zero. */
fun formatDuration(seconds: Int, units: DurationUnits): String {
    if (seconds < 60) return "$seconds ${units.second}"
    val parts = listOf(
        seconds / 86_400 to units.day,
        seconds % 86_400 / 3_600 to units.hour,
        seconds % 3_600 / 60 to units.minute,
    )
    return parts.dropWhile { it.first == 0 }.take(2).filter { it.first != 0 }
        .joinToString(" ") { (value, unit) -> "$value $unit" }
}
