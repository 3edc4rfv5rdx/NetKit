package xx.netkit

/**
 * The LAN scanner's model and the two small UDP protocols it asks for names
 * with, free of Android and sockets so the JVM tests cover them.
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

// ---------- DNS wire format, for mDNS ----------

/** "192.168.1.5" → "5.1.168.192.in-addr.arpa", the name a reverse lookup asks for. */
fun reverseArpaName(address: String): String = address.split('.').reversed().joinToString(".") + ".in-addr.arpa"

/**
 * A one-question DNS query for the PTR record of [name], as a legacy unicast
 * mDNS query: sent straight to a host's port 5353, it is answered to the sender.
 */
fun dnsPtrQuery(id: Int, name: String): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    fun u16(v: Int) { out.write(v shr 8 and 0xFF); out.write(v and 0xFF) }
    u16(id); u16(0); u16(1); u16(0); u16(0); u16(0)
    for (label in name.split('.')) {
        val bytes = label.toByteArray(Charsets.UTF_8)
        out.write(bytes.size); out.write(bytes)
    }
    out.write(0)
    u16(12) // PTR
    u16(1) // IN
    return out.toByteArray()
}

/** The first PTR answer in a DNS [reply] to query [id], or null when there is none or it does not parse. */
fun dnsPtrAnswer(reply: ByteArray, length: Int = reply.size, id: Int? = null): String? = try {
    val r = DnsReader(reply, length)
    if (id != null && r.u16(0) != id) null else {
        val questions = r.u16(4)
        val answers = r.u16(6)
        var at = 12
        repeat(questions) { at = r.skipName(at) + 4 }
        var found: String? = null
        for (i in 0 until answers) {
            at = r.skipName(at)
            val type = r.u16(at)
            val rdLength = r.u16(at + 8)
            val rdata = at + 10
            if (type == 12) {
                found = r.readName(rdata)
                break
            }
            at = rdata + rdLength
        }
        found
    }
} catch (_: IndexOutOfBoundsException) {
    null
}

private class DnsReader(val data: ByteArray, val length: Int) {
    fun u8(at: Int): Int {
        if (at >= length) throw IndexOutOfBoundsException(at)
        return data[at].toInt() and 0xFF
    }

    fun u16(at: Int) = (u8(at) shl 8) or u8(at + 1)

    /** Where the name starting at [at] ends: past its last label, or past the pointer it ends in. */
    fun skipName(at: Int): Int {
        var i = at
        while (true) {
            val len = u8(i)
            when {
                len == 0 -> return i + 1
                len and 0xC0 == 0xC0 -> return i + 2
                else -> i += 1 + len
            }
        }
    }

    /** The name at [at], following compression pointers, at most a few dozen jumps. */
    fun readName(at: Int): String {
        val labels = mutableListOf<String>()
        var i = at
        var jumps = 0
        while (true) {
            val len = u8(i)
            when {
                len == 0 -> return labels.joinToString(".")
                len and 0xC0 == 0xC0 -> {
                    if (++jumps > 32) throw IndexOutOfBoundsException("pointer loop")
                    i = ((len and 0x3F) shl 8) or u8(i + 1)
                }
                else -> {
                    if (i + 1 + len > length) throw IndexOutOfBoundsException(i)
                    labels += String(data, i + 1, len, Charsets.UTF_8)
                    i += 1 + len
                }
            }
        }
    }
}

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
