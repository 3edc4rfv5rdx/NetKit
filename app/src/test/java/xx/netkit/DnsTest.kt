package xx.netkit

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class DnsTest {

    @Test
    fun lookupForDomain() {
        assertEquals(DnsLookup("example.com", DOMAIN_LOOKUP_TYPES), dnsLookupFor(" Example.COM. "))
        assertEquals("_dmarc.example.com", dnsLookupFor("_dmarc.example.com")?.name)
        assertEquals("xn--d1acufc.xn--p1ai", dnsLookupFor("домен.рф")?.name)
        assertNull(dnsLookupFor(""))
        assertNull(dnsLookupFor("a b.com"))
        assertNull(dnsLookupFor("-bad.com"))
        assertNull(dnsLookupFor("a..b"))
        assertNull(dnsLookupFor("x".repeat(64) + ".com"))
    }

    @Test
    fun lookupForAddress() {
        assertEquals(DnsLookup("8.8.8.8.in-addr.arpa", listOf(DnsType.PTR)), dnsLookupFor("8.8.8.8"))
        val v6 = dnsLookupFor("2001:db8::1")!!
        assertEquals(listOf(DnsType.PTR), v6.types)
        assertEquals("1." + "0.".repeat(23) + "8.b.d.0.1.0.0.2.ip6.arpa", v6.name)
    }

    @Test
    fun ipv6() {
        val loopback = ByteArray(16).also { it[15] = 1 }
        assertArrayEquals(loopback, ipv6Bytes("::1"))
        assertArrayEquals(ByteArray(16), ipv6Bytes("::"))
        val mapped = ipv6Bytes("::ffff:1.2.3.4")!!
        assertEquals(0xFF.toByte(), mapped[10])
        assertEquals(4.toByte(), mapped[15])
        assertNull(ipv6Bytes("1::2::3"))
        assertNull(ipv6Bytes("1:2:3:4:5:6:7:8:9"))
        assertNull(ipv6Bytes("1:2:3:4:5:6:7:8::"))
        assertNull(ipv6Bytes("12345::"))
        assertNull(ipv6Bytes("g::1"))

        assertEquals("::1", formatIpv6(loopback))
        assertEquals("::", formatIpv6(ByteArray(16)))
        assertEquals("2001:db8::1", formatIpv6(ipv6Bytes("2001:0DB8:0:0:0:0:0:1")!!))
        // The longest run is shortened; a single zero group is not.
        assertEquals("2001:0:0:1::1", formatIpv6(ipv6Bytes("2001:0:0:1:0:0:0:1")!!))
        assertEquals("1:0:2:3:4:5:6:7", formatIpv6(ipv6Bytes("1:0:2:3:4:5:6:7")!!))
    }

    @Test
    fun queryIsWellFormed() {
        val q = dnsQuery(0x1234, "example.com.", DnsType.MX.code, recursion = true)
        assertEquals(0x12, q[0].toInt())
        assertEquals(0x01, q[2].toInt()) // RD
        assertEquals(7, q[12].toInt())
        assertEquals(15, q[q.size - 3].toInt())
    }

    /** A reply to [query]: the question echoed, then [answers] as (type, data), each named by a pointer to the question. */
    private fun reply(query: ByteArray, rcode: Int, answers: List<Pair<Int, ByteArray>>, truncated: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(query, 0, 2)
        out.write(0x81 or (if (truncated) 0x02 else 0)); out.write(0x80 or rcode)
        out.write(byteArrayOf(0, 1, 0, answers.size.toByte(), 0, 0, 0, 0))
        out.write(query, 12, query.size - 12)
        for ((type, data) in answers) {
            out.write(byteArrayOf(0xC0.toByte(), 12, 0, type.toByte(), 0, 1, 0, 0, 0x0E, 0x10))
            out.write(data.size shr 8); out.write(data.size and 0xFF)
            out.write(data)
        }
        return out.toByteArray()
    }

    private fun name(vararg labels: String): ByteArray {
        val out = ByteArrayOutputStream()
        labels.forEach { out.write(it.length); out.write(it.toByteArray()) }
        out.write(0)
        return out.toByteArray()
    }

    @Test
    fun parsesRecords() {
        val q = dnsQuery(7, "example.com", 1, recursion = true)
        val data = reply(
            q, 0,
            listOf(
                1 to byteArrayOf(93, 184.toByte(), 216.toByte(), 34),
                15 to byteArrayOf(0, 10) + name("mail", "example", "com"),
                16 to byteArrayOf(3) + "v=s".toByteArray() + byteArrayOf(2) + "pf".toByteArray(),
                28 to (ipv6Bytes("2606:2800::1") ?: error("literal")),
                99 to byteArrayOf(1, 2), // a type not shown: passed over
            ),
        )
        val r = parseDnsReply(data)!!
        assertEquals(7, r.id)
        assertEquals(0, r.rcode)
        assertEquals(false, r.truncated)
        assertEquals(
            listOf(
                DnsRecord("example.com", DnsType.A, 3600, "93.184.216.34"),
                DnsRecord("example.com", DnsType.MX, 3600, "10 mail.example.com"),
                DnsRecord("example.com", DnsType.TXT, 3600, "v=spf"),
                DnsRecord("example.com", DnsType.AAAA, 3600, "2606:2800::1"),
            ),
            r.records,
        )
    }

    @Test
    fun parsesSoaAndFlags() {
        val q = dnsQuery(9, "example.com", 6, recursion = true)
        val soa = name("ns", "example", "com") + name("admin", "example", "com") + byteArrayOf(0x78, 0x45, 0x67, 0x01) + ByteArray(16)
        val r = parseDnsReply(reply(q, 0, listOf(6 to soa), truncated = true))!!
        assertTrue(r.truncated)
        assertEquals("ns.example.com admin.example.com 2017814273", r.records.single().value)
        val nx = parseDnsReply(reply(q, DNS_RCODE_NXDOMAIN, emptyList()))!!
        assertEquals(DNS_RCODE_NXDOMAIN, nx.rcode)
        assertEquals("SERVFAIL", dnsRcodeName(2))
    }

    @Test
    fun rejectsBroken() {
        val q = dnsQuery(1, "example.com", 1, recursion = true)
        val good = reply(q, 0, listOf(1 to byteArrayOf(1, 2, 3, 4)))
        assertNull(parseDnsReply(good, good.size - 1))
        // An A record of the wrong size.
        assertNull(parseDnsReply(reply(q, 0, listOf(1 to byteArrayOf(1, 2, 3)))))
        // A TXT string running past its record.
        assertNull(parseDnsReply(reply(q, 0, listOf(16 to byteArrayOf(9, 1)))))
        assertNull(parseDnsReply(ByteArray(5)))
    }
}
