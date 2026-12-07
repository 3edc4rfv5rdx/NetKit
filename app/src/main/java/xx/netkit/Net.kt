package xx.netkit

/**
 * Network helpers free of Android, shared by every tool and covered by JVM tests.
 */

/** Dotted IPv4 mask for a prefix length, 24 -> 255.255.255.0. */
fun prefixToMask(prefix: Int): String {
    require(prefix in 0..32) { "IPv4 prefix out of range: $prefix" }
    // Shifting a 32-bit Int by 32 is a no-op on the JVM, so 0 is handled apart.
    val bits = if (prefix == 0) 0L else (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
    return longToIpv4(bits)
}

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
