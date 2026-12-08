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
 * Ports tried only on a device already found, for what they tell about it:
 * NetBIOS, AFP, printing, RDP, Synology, AirPlay, Chromecast, camera streams.
 */
val LAN_EXTRA_PORTS = listOf(139, 515, 548, 554, 631, 3389, 5000, 5001, 7000, 8008, 8009, 8554, 9100, 34567, 37777)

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
    /** Ports from [LAN_PORTS] and [LAN_EXTRA_PORTS] that accepted a connection, ascending. */
    val openPorts: List<Int> = emptyList(),
    /** What the device says it is, "Synology DS920+", from UPnP or its web page's title. */
    val model: String? = null,
    val isGateway: Boolean = false,
    val isSelf: Boolean = false,
)

/** What a device most likely is, for its icon. A guess from names, ports and the reply's TTL. */
enum class DeviceKind { ROUTER, ANDROID, APPLE_MOBILE, MAC, WINDOWS, LINUX, PRINTER, TV, NAS, CAMERA, UNKNOWN }

/** The names a device gave, by where they came from. */
data class LanNameSet(val mdns: String? = null, val netbios: String? = null, val dns: String? = null)

private val PRINTER_WORDS = listOf("printer", "laserjet", "officejet", "deskjet", "epson", "brother", "canon", "kyocera")
private val TV_WORDS = listOf("tv", "chromecast", "roku", "bravia", "firetv", "shield", "appletv", "mediarenderer", "webos", "tizen")
private val NAS_WORDS = listOf("nas", "synology", "diskstation", "qnap", "truenas", "unraid", "mycloud")
private val ROUTER_WORDS = listOf("router", "internetgatewaydevice", "wlanaccesspoint", "keenetic", "mikrotik", "routeros", "openwrt")
private val PRINTER_PORTS = listOf(9100, 631, 515)
private val CAST_PORTS = listOf(8008, 8009)
private val CAMERA_WORDS = listOf(
    "camera", "ipcam", "ipc", "nvr", "hikvision", "dahua", "reolink", "ezviz", "imou", "amcrest", "foscam", "uniview", "onvif",
)
/** RTSP, its alternate, Dahua's and XMeye's own: the ports a camera streams on. */
private val CAMERA_PORTS = listOf(554, 8554, 37777, 34567)
private val ANDROID_WORDS = listOf("android", "galaxy", "pixel", "redmi", "xiaomi", "huawei", "oneplus", "poco", "honor")
private val MAC_WORDS = listOf("mac", "macbook", "imac", "macmini", "mbp", "mba")

/**
 * The device's kind: its own names and what it says of itself first (people
 * and vendors name things for what they are), then ports only some kinds
 * listen on, then the reply's TTL, which each system starts from its own
 * number. [described] is what UPnP and its web page said: maker, model, type.
 */
fun deviceKind(
    names: LanNameSet,
    openPorts: List<Int>,
    ttl: Int?,
    isGateway: Boolean,
    isSelf: Boolean,
    described: List<String> = emptyList(),
): DeviceKind {
    if (isSelf) return DeviceKind.ANDROID
    if (isGateway) return DeviceKind.ROUTER
    val words = (listOfNotNull(names.mdns, names.netbios, names.dns) + described)
        .flatMap { it.lowercase().split(Regex("[^a-z0-9]+")) }
        .filter { it.isNotEmpty() }
    fun named(list: List<String>) = words.any { word -> list.any { word == it || (it.length > 3 && word.contains(it)) } }
    return when {
        words.any { it.startsWith("iphone") || it.startsWith("ipad") } || 62078 in openPorts -> DeviceKind.APPLE_MOBILE
        named(PRINTER_WORDS) || openPorts.any { it in PRINTER_PORTS } -> DeviceKind.PRINTER
        named(NAS_WORDS) -> DeviceKind.NAS
        named(CAMERA_WORDS) || openPorts.any { it in CAMERA_PORTS } -> DeviceKind.CAMERA
        named(TV_WORDS) || openPorts.any { it in CAST_PORTS } -> DeviceKind.TV
        named(ROUTER_WORDS) -> DeviceKind.ROUTER
        named(MAC_WORDS) || 548 in openPorts -> DeviceKind.MAC
        named(ANDROID_WORDS) -> DeviceKind.ANDROID
        3389 in openPorts -> DeviceKind.WINDOWS
        ttl != null && ttl in 65..128 -> DeviceKind.WINDOWS
        ttl != null && ttl > 128 -> DeviceKind.ROUTER
        // TTL 64 with a NetBIOS name or SSH: Samba or a server, so Linux.
        names.netbios != null || 22 in openPorts -> DeviceKind.LINUX
        else -> DeviceKind.UNKNOWN
    }
}

/** The names worth showing: blanks dropped, ".local" cut, each once whatever its letter case. */
fun lanNames(mdns: String?, netbios: String?, dns: String?, upnp: String? = null): List<String> =
    listOf(mdns?.removeSuffix(".")?.removeSuffix(".local"), netbios, dns?.removeSuffix("."), upnp)
        .mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
        .distinctBy { it.lowercase() }

/** [devices] with [device] in its place by address, replacing an earlier entry for the same one. */
fun withDevice(devices: List<LanDevice>, device: LanDevice): List<LanDevice> =
    (devices.filterNot { it.value == device.value } + device).sortedBy { it.value }

// ---------- UPnP and web pages ----------

const val SSDP_ADDRESS = "239.255.255.250"
const val SSDP_PORT = 1900

/** An SSDP search for every device and service: each answers with where its description is. */
fun ssdpSearch(waitSeconds: Int): ByteArray = (
    "M-SEARCH * HTTP/1.1\r\n" +
        "HOST: $SSDP_ADDRESS:$SSDP_PORT\r\n" +
        "MAN: \"ssdp:discover\"\r\n" +
        "MX: $waitSeconds\r\n" +
        "ST: ssdp:all\r\n\r\n"
    ).toByteArray(Charsets.US_ASCII)

/** The LOCATION of an SSDP answer: the URL of the device's description. Null when it has none. */
fun ssdpLocation(answer: String): String? =
    answer.lineSequence()
        .firstOrNull { it.startsWith("location:", ignoreCase = true) }
        ?.substringAfter(':')?.trim()?.takeIf { it.startsWith("http://", ignoreCase = true) }

/** What a UPnP device says of itself in its description. */
data class UpnpInfo(
    val friendlyName: String? = null,
    val manufacturer: String? = null,
    val modelName: String? = null,
    val modelNumber: String? = null,
    val deviceType: String? = null,
)

/** The first [tag] in [xml]: the root device's, since it comes before its embedded ones. */
private fun xmlValue(xml: String, tag: String): String? =
    Regex("<$tag>(.*?)</$tag>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        .find(xml)?.groupValues?.get(1)?.let(::cleanMarkupText)

/** A UPnP description's fields; null when it has none of them. */
fun parseUpnp(xml: String): UpnpInfo? {
    val info = UpnpInfo(
        friendlyName = xmlValue(xml, "friendlyName"),
        manufacturer = xmlValue(xml, "manufacturer"),
        modelName = xmlValue(xml, "modelName"),
        modelNumber = xmlValue(xml, "modelNumber"),
        deviceType = xmlValue(xml, "deviceType"),
    )
    return info.takeIf { it != UpnpInfo() }
}

/** The title of a web page, or null when it has none worth showing. */
fun htmlTitle(html: String): String? =
    Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        .find(html)?.groupValues?.get(1)?.let(::cleanMarkupText)

private const val MAX_MODEL_LENGTH = 60

/** Text out of XML or HTML: the five entities and numeric ones decoded, whitespace one space, a sane length. */
fun cleanMarkupText(raw: String): String? {
    val text = raw
        .replace(Regex("&#(\\d+);")) { m ->
            m.groupValues[1].toIntOrNull()?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) }.orEmpty()
        }
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")
        .replace("&amp;", "&")
        .replace(Regex("\\s+"), " ")
        .trim()
    return text.take(MAX_MODEL_LENGTH).takeIf { it.isNotEmpty() }
}

/**
 * The device's model as people say it, "Synology DS920+": maker, model name
 * and number, each once (a model name often repeats the maker). The web
 * page's title stands in when UPnP said nothing.
 */
fun deviceModel(upnp: UpnpInfo?, title: String?): String? {
    val parts = mutableListOf<String>()
    for (part in listOfNotNull(upnp?.manufacturer, upnp?.modelName, upnp?.modelNumber)) {
        if (parts.none { it.contains(part, ignoreCase = true) || part.contains(it, ignoreCase = true) }) parts += part
        // A model name that holds the maker replaces it.
        else if (parts.size == 1 && part.contains(parts[0], ignoreCase = true)) parts[0] = part
    }
    return parts.joinToString(" ").ifEmpty { null } ?: title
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
