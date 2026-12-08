package xx.netkit

import java.io.ByteArrayOutputStream
import java.net.IDN

/**
 * The DNS wire format, free of Android and sockets: the queries the DNS lookup
 * and the LAN scanner's mDNS send, and the replies they read.
 */

/** The record types the lookup asks for and shows, in the order it shows them. */
enum class DnsType(val code: Int) {
    A(1), AAAA(28), CNAME(5), MX(15), NS(2), TXT(16), SOA(6), PTR(12);

    companion object {
        fun of(code: Int): DnsType? = entries.firstOrNull { it.code == code }
    }
}

/** What a name lookup asks: every type a domain usually has. A reverse lookup asks [DnsType.PTR] alone. */
val DOMAIN_LOOKUP_TYPES = listOf(DnsType.A, DnsType.AAAA, DnsType.CNAME, DnsType.MX, DnsType.NS, DnsType.TXT, DnsType.SOA)

const val DNS_RCODE_OK = 0
const val DNS_RCODE_NXDOMAIN = 3

/** One answer record; [value] is its data as people write it: an address, a name, "10 mail.example.com". */
data class DnsRecord(val name: String, val type: DnsType, val ttl: Long, val value: String)

data class DnsReply(val id: Int, val rcode: Int, val truncated: Boolean, val records: List<DnsRecord>)

/** The usual name of a reply code, "SERVFAIL", or its number. */
fun dnsRcodeName(rcode: Int): String = when (rcode) {
    0 -> "NOERROR"
    1 -> "FORMERR"
    2 -> "SERVFAIL"
    3 -> "NXDOMAIN"
    4 -> "NOTIMP"
    5 -> "REFUSED"
    else -> rcode.toString()
}

/** What to ask for an input: the name in the form DNS carries, and the types to ask. */
data class DnsLookup(val name: String, val types: List<DnsType>)

private const val MAX_LABEL = 63
private const val MAX_NAME = 253
private val LABEL = Regex("^[A-Za-z0-9_]([A-Za-z0-9_-]*[A-Za-z0-9_])?$")

/**
 * The lookup for what was typed: an address gets its reverse name and PTR; a
 * domain, in any script, its ASCII form and [DOMAIN_LOOKUP_TYPES]. Null when it
 * is neither. A trailing dot is allowed; labels may hold "_", as in "_dmarc".
 */
fun dnsLookupFor(input: String): DnsLookup? {
    val text = input.trim().removeSuffix(".")
    if (text.isEmpty()) return null
    if (isIpLiteral(text)) return arpaNameOf(text)?.let { DnsLookup(it, listOf(DnsType.PTR)) }
    val ascii = try {
        IDN.toASCII(text, IDN.ALLOW_UNASSIGNED)
    } catch (_: IllegalArgumentException) {
        return null
    }
    if (ascii.length > MAX_NAME) return null
    val labels = ascii.split('.')
    if (labels.any { it.length > MAX_LABEL || !LABEL.matches(it) }) return null
    return DnsLookup(ascii.lowercase(), DOMAIN_LOOKUP_TYPES)
}

/** The in-addr.arpa or ip6.arpa name of an address literal; null for anything else. */
private fun arpaNameOf(literal: String): String? {
    parseIpv4(literal)?.let { return reverseArpaName(literal) }
    val bytes = ipv6Bytes(literal) ?: return null
    val nibbles = bytes.flatMap { b -> val v = b.toInt() and 0xFF; listOf(v shr 4, v and 0xF) }
    return nibbles.reversed().joinToString(".") { it.toString(16) } + ".ip6.arpa"
}

/** The 16 bytes of an IPv6 literal, "::" and an embedded IPv4 tail included; null when it is not one. */
fun ipv6Bytes(text: String): ByteArray? {
    var body = text
    val tail = mutableListOf<Int>()
    if ('.' in body) {
        val v4 = body.substringAfterLast(':')
        val value = parseIpv4(v4) ?: return null
        tail += (value shr 16).toInt()
        tail += (value and 0xFFFF).toInt()
        body = body.dropLast(v4.length)
        // "::ffff:1.2.3.4" leaves "::ffff:", "::1.2.3.4" leaves "::", which is kept whole.
        if (!body.endsWith("::")) body = body.removeSuffix(":")
    }
    fun groups(part: String): List<Int>? =
        if (part.isEmpty()) emptyList() else part.split(':').map { group ->
            if (group.length !in 1..4 || !group.all { it in '0'..'9' || it.lowercaseChar() in 'a'..'f' }) return null
            group.toInt(16)
        }
    val wanted = 8 - tail.size
    val halves = body.split("::")
    val all = when (halves.size) {
        1 -> groups(body)?.takeIf { it.size == wanted } ?: return null
        2 -> {
            val head = groups(halves[0]) ?: return null
            val rest = groups(halves[1]) ?: return null
            // "::" stands for one zero group at least.
            if (head.size + rest.size >= wanted) return null
            head + List(wanted - head.size - rest.size) { 0 } + rest
        }
        else -> return null
    } + tail
    return ByteArray(16) { i -> (all[i / 2] shr (if (i % 2 == 0) 8 else 0)).toByte() }
}

/** An IPv6 address as RFC 5952 writes it: lower case, the longest run of zero groups as "::". */
fun formatIpv6(bytes: ByteArray): String {
    val groups = (0 until 8).map { ((bytes[2 * it].toInt() and 0xFF) shl 8) or (bytes[2 * it + 1].toInt() and 0xFF) }
    var bestStart = -1
    var bestLength = 1 // a single zero group is not shortened
    var i = 0
    while (i < 8) {
        if (groups[i] == 0) {
            val start = i
            while (i < 8 && groups[i] == 0) i++
            if (i - start > bestLength) {
                bestStart = start
                bestLength = i - start
            }
        } else {
            i++
        }
    }
    fun hex(range: IntRange) = range.joinToString(":") { groups[it].toString(16) }
    if (bestStart < 0) return hex(0..7)
    return hex(0 until bestStart) + "::" + hex(bestStart + bestLength..7)
}

/** A one-question query for [name] of [type]; [recursion] asks a resolver to find the answer itself. */
fun dnsQuery(id: Int, name: String, type: Int, recursion: Boolean): ByteArray {
    val out = ByteArrayOutputStream()
    fun u16(v: Int) { out.write(v shr 8 and 0xFF); out.write(v and 0xFF) }
    u16(id)
    u16(if (recursion) 0x0100 else 0)
    u16(1); u16(0); u16(0); u16(0)
    for (label in name.removeSuffix(".").split('.').filter { it.isNotEmpty() }) {
        val bytes = label.toByteArray(Charsets.UTF_8)
        out.write(bytes.size); out.write(bytes)
    }
    out.write(0)
    u16(type)
    u16(1) // IN
    return out.toByteArray()
}

/**
 * A reply's header and answer records, of the types in [DnsType]; others are
 * passed over. Null when it is cut short or does not parse.
 */
fun parseDnsReply(data: ByteArray, length: Int = data.size): DnsReply? = try {
    val r = DnsReader(data, length)
    val flags = r.u16(2)
    var at = 12
    repeat(r.u16(4)) { at = r.skipName(at) + 4 }
    val records = mutableListOf<DnsRecord>()
    repeat(r.u16(6)) {
        val name = r.readName(at)
        at = r.skipName(at)
        val code = r.u16(at)
        val ttl = (r.u16(at + 4).toLong() shl 16) or r.u16(at + 6).toLong()
        val rdLength = r.u16(at + 8)
        val rdata = at + 10
        if (rdLength > 0) r.u8(rdata + rdLength - 1) // the whole data is there
        DnsType.of(code)?.let { type -> records += DnsRecord(name, type, ttl, r.rdataText(type, rdata, rdLength)) }
        at = rdata + rdLength
    }
    DnsReply(id = r.u16(0), rcode = flags and 0xF, truncated = flags and 0x0200 != 0, records = records)
} catch (_: IndexOutOfBoundsException) {
    null
}

/** A record's data as text, by its type. */
private fun DnsReader.rdataText(type: DnsType, at: Int, length: Int): String = when (type) {
    DnsType.A -> {
        if (length != 4) throw IndexOutOfBoundsException("A of $length bytes")
        (0 until 4).joinToString(".") { u8(at + it).toString() }
    }
    DnsType.AAAA -> {
        if (length != 16) throw IndexOutOfBoundsException("AAAA of $length bytes")
        formatIpv6(ByteArray(16) { u8(at + it).toByte() })
    }
    DnsType.CNAME, DnsType.NS, DnsType.PTR -> readName(at)
    DnsType.MX -> "${u16(at)} ${readName(at + 2)}"
    DnsType.TXT -> buildString {
        // One or more strings, each led by its length; they read as one text.
        var i = at
        while (i < at + length) {
            val size = u8(i)
            if (i + 1 + size > at + length) throw IndexOutOfBoundsException("TXT string past its record")
            append(String(data, i + 1, size, Charsets.UTF_8))
            i += 1 + size
        }
    }
    DnsType.SOA -> {
        val primary = readName(at)
        val mailbox = skipName(at).let { readName(it) }
        val serialAt = skipName(skipName(at))
        val serial = (u16(serialAt).toLong() shl 16) or u16(serialAt + 2).toLong()
        "$primary $mailbox $serial"
    }
}

// ---------- mDNS ----------

/** "192.168.1.5" → "5.1.168.192.in-addr.arpa", the name a reverse lookup asks for. */
fun reverseArpaName(address: String): String = address.split('.').reversed().joinToString(".") + ".in-addr.arpa"

/**
 * A one-question DNS query for the PTR record of [name], as a legacy unicast
 * mDNS query: sent straight to a host's port 5353, it is answered to the sender.
 */
fun dnsPtrQuery(id: Int, name: String): ByteArray = dnsQuery(id, name, DnsType.PTR.code, recursion = false)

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
            if (type == DnsType.PTR.code) {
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

/** Reads a DNS-shaped message; every read past [length] throws IndexOutOfBoundsException. */
internal class DnsReader(val data: ByteArray, val length: Int) {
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
