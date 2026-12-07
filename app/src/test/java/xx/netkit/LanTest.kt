package xx.netkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream

class LanTest {

    @Test
    fun scanRange() {
        val phone = parseIpv4("192.168.1.77")!!
        val (s24, r24) = lanScanRange(phone, 24)
        assertEquals(24, s24.prefix)
        assertEquals(parseIpv4("192.168.1.1"), r24.first)
        assertEquals(parseIpv4("192.168.1.254"), r24.last)
        // /22 is still whole: 1022 hosts.
        val (_, r22) = lanScanRange(phone, 22)
        assertEquals(1022L, r22.last - r22.first + 1)
        // Wider is cut to the /24 around the phone.
        val (s16, r16) = lanScanRange(phone, 16)
        assertEquals(24, s16.prefix)
        assertEquals(parseIpv4("192.168.1.1"), r16.first)
        // /31: both addresses are hosts.
        val (_, r31) = lanScanRange(parseIpv4("10.0.0.0")!!, 31)
        assertEquals(2L, r31.last - r31.first + 1)
    }

    @Test
    fun names() {
        assertEquals(listOf("iPhone", "NAS", "nas.home"), lanNames("iPhone.local.", "NAS", "nas.home."))
        assertEquals(listOf("box"), lanNames("box.local", "BOX", "  "))
        assertEquals(emptyList<String>(), lanNames(null, null, null))
    }

    @Test
    fun devicesStayInAddressOrder() {
        val a = LanDevice("10.0.0.9", 9, 1.0)
        val b = LanDevice("10.0.0.2", 2, 1.0)
        val list = withDevice(withDevice(emptyList(), a), b)
        assertEquals(listOf(2L, 9L), list.map { it.value })
        val renamed = withDevice(list, a.copy(names = listOf("x")))
        assertEquals(2, renamed.size)
        assertEquals(listOf("x"), renamed.last().names)
    }

    @Test
    fun arpaName() {
        assertEquals("5.1.168.192.in-addr.arpa", reverseArpaName("192.168.1.5"))
    }

    /** A reply as a responder builds it: the question echoed, the answer's name a pointer to it. */
    private fun ptrReply(id: Int, question: String, target: String): ByteArray {
        val query = dnsPtrQuery(id, question)
        val out = ByteArrayOutputStream()
        out.write(query, 0, 2)
        out.write(byteArrayOf(0x84.toByte(), 0, 0, 1, 0, 1, 0, 0, 0, 0))
        out.write(query, 12, query.size - 12)
        out.write(byteArrayOf(0xC0.toByte(), 12, 0, 12, 0, 1, 0, 0, 0, 120))
        val rdata = ByteArrayOutputStream()
        for (label in target.split('.')) {
            rdata.write(label.length); rdata.write(label.toByteArray())
        }
        rdata.write(0)
        out.write(0); out.write(rdata.size())
        out.write(rdata.toByteArray())
        return out.toByteArray()
    }

    @Test
    fun ptrAnswer() {
        val reply = ptrReply(0x1234, "5.1.168.192.in-addr.arpa", "Ivans-iPhone.local")
        assertEquals("Ivans-iPhone.local", dnsPtrAnswer(reply, id = 0x1234))
        assertNull(dnsPtrAnswer(reply, id = 0x9999))
        // Cut short: no answer rather than a crash.
        assertNull(dnsPtrAnswer(reply, reply.size - 5))
        assertNull(dnsPtrAnswer(ByteArray(3)))
    }

    @Test
    fun ptrPointerLoopDoesNotHang() {
        val reply = ptrReply(1, "1.0.0.10.in-addr.arpa", "x.local").copyOf()
        // Point the answer's data at itself.
        val rdata = reply.size - "x.local".length - 2
        reply[rdata] = 0xC0.toByte(); reply[rdata + 1] = rdata.toByte()
        assertNull(dnsPtrAnswer(reply))
    }

    @Test
    fun netbiosQueryEncodesStar() {
        val q = netbiosStatusQuery(7)
        assertEquals(12 + 34 + 4, q.size)
        assertEquals(32, q[12].toInt())
        assertEquals("CKAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", String(q, 13, 32))
        assertEquals(0x21, q[q.size - 3].toInt())
    }

    private fun nbEntry(name: String, suffix: Int, group: Boolean): ByteArray =
        name.padEnd(15).toByteArray(Charsets.ISO_8859_1) + byteArrayOf(suffix.toByte(), if (group) 0x80.toByte() else 0x04, 0)

    @Test
    fun netbiosNameFromStatus() {
        val head = netbiosStatusQuery(7).copyOfRange(0, 12 + 34)
        val entries = nbEntry("WORKGROUP", 0, group = true) + nbEntry("DESKTOP-1", 0x20, group = false) +
            nbEntry("DESKTOP-1", 0, group = false)
        val reply = head + byteArrayOf(0, 0x21, 0, 1, 0, 0, 0, 0, 0, (1 + entries.size).toByte(), 3) + entries
        assertEquals("DESKTOP-1", netbiosName(reply))
        assertNull(netbiosName(reply, reply.size - 10))
    }

    @Test
    fun kinds() {
        fun kind(mdns: String? = null, netbios: String? = null, dns: String? = null, ports: List<Int> = emptyList(), ttl: Int? = 64) =
            deviceKind(LanNameSet(mdns, netbios, dns), ports, ttl, isGateway = false, isSelf = false)
        assertEquals(DeviceKind.ANDROID, deviceKind(LanNameSet(), emptyList(), null, isGateway = true, isSelf = true))
        assertEquals(DeviceKind.ROUTER, deviceKind(LanNameSet(), emptyList(), 64, isGateway = true, isSelf = false))
        assertEquals(DeviceKind.APPLE_MOBILE, kind(mdns = "Ivans-iPhone.local"))
        assertEquals(DeviceKind.APPLE_MOBILE, kind(ports = listOf(62078)))
        assertEquals(DeviceKind.MAC, kind(mdns = "Ivans-MacBook-Pro.local"))
        assertEquals(DeviceKind.PRINTER, kind(dns = "HP-LaserJet-M15.home"))
        assertEquals(DeviceKind.TV, kind(mdns = "Living-Room-TV.local"))
        assertEquals(DeviceKind.ANDROID, kind(dns = "Galaxy-S23.lan"))
        assertEquals(DeviceKind.WINDOWS, kind(netbios = "DESKTOP-1", ttl = 128))
        assertEquals(DeviceKind.LINUX, kind(netbios = "NAS"))
        assertEquals(DeviceKind.LINUX, kind(ports = listOf(22)))
        assertEquals(DeviceKind.ROUTER, kind(ttl = 255))
        assertEquals(DeviceKind.UNKNOWN, kind())
        // A word merely containing a short keyword does not count: "machine" is not a Mac, "tvorog" not a TV.
        assertEquals(DeviceKind.UNKNOWN, kind(dns = "machine.tvorog.lan"))
    }
}
