package xx.netkit

/** The port scanner's pure side: which ports a run covers, and what usually listens on them. */

const val MAX_PORT = 65535

/** The services most often found listening, by port. */
private val SERVICES: Map<Int, String> = mapOf(
    20 to "FTP data", 21 to "FTP", 22 to "SSH", 23 to "Telnet", 25 to "SMTP", 53 to "DNS",
    80 to "HTTP", 88 to "Kerberos", 110 to "POP3", 111 to "RPC", 119 to "NNTP", 135 to "MS RPC",
    139 to "NetBIOS", 143 to "IMAP", 179 to "BGP", 389 to "LDAP", 443 to "HTTPS", 445 to "SMB",
    465 to "SMTPS", 515 to "LPD", 548 to "AFP", 554 to "RTSP", 587 to "SMTP submission",
    631 to "IPP", 636 to "LDAPS", 853 to "DNS over TLS", 873 to "rsync", 993 to "IMAPS",
    995 to "POP3S", 1080 to "SOCKS", 1194 to "OpenVPN", 1433 to "MS SQL", 1521 to "Oracle",
    1723 to "PPTP", 1883 to "MQTT", 2049 to "NFS", 2375 to "Docker", 2376 to "Docker TLS",
    3128 to "Squid", 3306 to "MySQL", 3389 to "RDP", 5060 to "SIP", 5222 to "XMPP",
    5432 to "PostgreSQL", 5900 to "VNC", 5985 to "WinRM", 5986 to "WinRM TLS", 6379 to "Redis",
    7000 to "AirPlay", 7547 to "TR-069", 8000 to "HTTP alt", 8008 to "HTTP alt",
    8080 to "HTTP proxy", 8081 to "HTTP alt", 8291 to "Winbox", 8443 to "HTTPS alt",
    8728 to "RouterOS API", 8883 to "MQTT TLS", 8888 to "HTTP alt", 9000 to "HTTP alt",
    9090 to "HTTP alt", 9100 to "JetDirect", 9200 to "Elasticsearch", 10000 to "Webmin",
    11211 to "Memcached", 27017 to "MongoDB", 32400 to "Plex", 51820 to "WireGuard",
    62078 to "iPhone sync",
)

/** What usually listens on [port], or null when it is none of the well-known ones. */
fun serviceName(port: Int): String? = SERVICES[port]

/** The sets of ports a run can cover. */
enum class PortSet {
    /** The ports of [SERVICES]: a quick look at what a host offers. */
    COMMON,
    /** 1–1024, the system ports. */
    SYSTEM,
    ALL,
    /** Whatever the user typed, read by [parsePortList]. */
    CUSTOM,
}

/** The ports of a fixed set, ascending; empty for [PortSet.CUSTOM], which has none of its own. */
fun portsOf(set: PortSet): List<Int> = when (set) {
    PortSet.COMMON -> SERVICES.keys.sorted()
    PortSet.SYSTEM -> (1..1024).toList()
    PortSet.ALL -> (1..MAX_PORT).toList()
    PortSet.CUSTOM -> emptyList()
}

/**
 * Ports and ranges as people write them, "22, 80 8000-8100", separated by
 * commas or spaces: ascending, each once. Null when nothing is there or any
 * part is not a port or a range of them.
 */
fun parsePortList(text: String): List<Int>? {
    // "8000 - 8100" and "8000–8100" are one range, not two ports and a stray dash.
    val joined = text.replace(RANGE_DASH, "-")
    val parts = joined.split(',', ' ', ';').map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.isEmpty()) return null
    val ports = sortedSetOf<Int>()
    for (part in parts) {
        val ends = part.split('-')
        val first = ends.first().toPortOrNull() ?: return null
        val last = when (ends.size) {
            1 -> first
            2 -> ends[1].toPortOrNull() ?: return null
            else -> return null
        }
        if (last < first) return null
        ports.addAll(first..last)
    }
    return ports.toList()
}

private val RANGE_DASH = Regex("""\s*[-–]\s*""")

private fun String.toPortOrNull(): Int? = toIntOrNull()?.takeIf { it in 1..MAX_PORT }
