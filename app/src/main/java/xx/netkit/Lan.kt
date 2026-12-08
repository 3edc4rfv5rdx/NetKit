package xx.netkit

/**
 * The LAN scanner's model and NetBIOS, one of the protocols it asks for names
 * with (mDNS is in Dns.kt), free of Android and sockets so the JVM tests cover them.
 */

/** The longest prefix the scanner takes whole; a wider subnet is cut to the /24 around the phone. */
const val LAN_MAX_PREFIX_WHOLE = 22

/** The TCP ports tried on every address: a closed one still proves a host is there. */
val LAN_PORTS = listOf(80, 443, 22, 445, 8080, 62078)

/**
 * The addresses to scan for a phone at [address] (as a number) with [prefix]:
 * the subnet's hosts, or the /24 around the phone when the subnet is wider
 * than /[LAN_MAX_PREFIX_WHOLE]. The subnet the range came from goes with it.
 */
fun lanScanRange(address: Long, prefix: Int): Pair<Ipv4Subnet, LongRange> {
    val subnet = Ipv4Subnet(address, if (prefix < LAN_MAX_PREFIX_WHOLE) 24 else prefix)
    return subnet to (subnet.firstHost..subnet.lastHost)
}

data class LanDevice(
    val address: String,
    /** The address as a number, for sorting. */
    val value: Long,
    /** The ping round trip, or the TCP connect time when ping got no answer; null for the phone itself. */
    val rttMs: Double?,
    /** The TTL of the ping reply: 64 for Linux, Android and Apple, 128 for Windows, 255 for network gear. */
    val ttl: Int? = null,
    val kind: DeviceKind = DeviceKind.UNKNOWN,
    /** Distinct names from mDNS, NetBIOS and reverse DNS, in that order. */
    val names: List<String> = emptyList(),
    /** Ports from [LAN_PORTS] that accepted a connection. */
    val openPorts: List<Int> = emptyList(),
    val isGateway: Boolean = false,
    val isSelf: Boolean = false,
)

/** What a device most likely is, for its icon. A guess from names, ports and the reply's TTL. */
enum class DeviceKind { ROUTER, ANDROID, APPLE_MOBILE, MAC, WINDOWS, LINUX, PRINTER, TV, UNKNOWN }

/** The names a device gave, by where they came from. */
data class LanNameSet(val mdns: String? = null, val netbios: String? = null, val dns: String? = null)

private val PRINTER_WORDS = listOf("printer", "laserjet", "officejet", "deskjet", "epson", "brother", "canon", "kyocera")
private val TV_WORDS = listOf("tv", "chromecast", "roku", "bravia", "firetv", "shield", "appletv")
private val ANDROID_WORDS = listOf("android", "galaxy", "pixel", "redmi", "xiaomi", "huawei", "oneplus", "poco", "honor")
private val MAC_WORDS = listOf("mac", "macbook", "imac", "macmini", "mbp", "mba")

/**
 * The device's kind: its own names first (people and vendors name things for
 * what they are), then the port only iPhones and iPads listen on, then the
 * reply's TTL, which each system starts from its own number.
 */
fun deviceKind(names: LanNameSet, openPorts: List<Int>, ttl: Int?, isGateway: Boolean, isSelf: Boolean): DeviceKind {
    if (isSelf) return DeviceKind.ANDROID
    if (isGateway) return DeviceKind.ROUTER
    val words = listOfNotNull(names.mdns, names.netbios, names.dns)
        .flatMap { it.lowercase().split(Regex("[^a-z0-9]+")) }
        .filter { it.isNotEmpty() }
    fun named(list: List<String>) = words.any { word -> list.any { word == it || (it.length > 3 && word.contains(it)) } }
    return when {
        words.any { it.startsWith("iphone") || it.startsWith("ipad") } || 62078 in openPorts -> DeviceKind.APPLE_MOBILE
        named(PRINTER_WORDS) -> DeviceKind.PRINTER
        named(TV_WORDS) -> DeviceKind.TV
        named(MAC_WORDS) -> DeviceKind.MAC
        named(ANDROID_WORDS) -> DeviceKind.ANDROID
        ttl != null && ttl in 65..128 -> DeviceKind.WINDOWS
        ttl != null && ttl > 128 -> DeviceKind.ROUTER
        // TTL 64 with a NetBIOS name or SSH: Samba or a server, so Linux.
        names.netbios != null || 22 in openPorts -> DeviceKind.LINUX
        else -> DeviceKind.UNKNOWN
    }
}

/** The names worth showing: blanks dropped, ".local" cut, each once whatever its letter case. */
fun lanNames(mdns: String?, netbios: String?, dns: String?): List<String> =
    listOf(mdns?.removeSuffix(".")?.removeSuffix(".local"), netbios, dns?.removeSuffix("."))
        .mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
        .distinctBy { it.lowercase() }

/** [devices] with [device] in its place by address, replacing an earlier entry for the same one. */
fun withDevice(devices: List<LanDevice>, device: LanDevice): List<LanDevice> =
    (devices.filterNot { it.value == device.value } + device).sortedBy { it.value }

// ---------- NetBIOS node status ----------

/** A NetBIOS node status request for "*": every Windows or Samba machine answers it with its names. */
fun netbiosStatusQuery(id: Int): ByteArray {
    val name = ByteArray(16).also { it[0] = '*'.code.toByte() }
    val out = java.io.ByteArrayOutputStream()
    fun u16(v: Int) { out.write(v shr 8 and 0xFF); out.write(v and 0xFF) }
    u16(id); u16(0); u16(1); u16(0); u16(0); u16(0)
    out.write(32)
    for (b in name) {
        val v = b.toInt() and 0xFF
        out.write('A'.code + (v shr 4)); out.write('A'.code + (v and 0xF))
    }
    out.write(0)
    u16(0x21) // NBSTAT
    u16(1) // IN
    return out.toByteArray()
}

/** The machine's name from a node status [reply]: its first unique name of type 00. */
fun netbiosName(reply: ByteArray, length: Int = reply.size): String? = try {
    val r = DnsReader(reply, length)
    var at = r.skipName(12)
    at += 2 + 2 + 4 + 2 // type, class, TTL, data length
    val count = r.u8(at)
    at += 1
    var found: String? = null
    for (i in 0 until count) {
        val entry = at + i * 18
        val suffix = r.u8(entry + 15)
        val group = r.u8(entry + 16) and 0x80 != 0
        if (suffix == 0 && !group) {
            r.u8(entry + 17) // the whole entry is there
            found = String(reply, entry, 15, Charsets.ISO_8859_1).trim()
            break
        }
    }
    found?.takeIf { it.isNotEmpty() }
} catch (_: IndexOutOfBoundsException) {
    null
}
