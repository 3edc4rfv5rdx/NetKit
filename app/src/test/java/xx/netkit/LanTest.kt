package xx.netkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
        assertEquals(DeviceKind.NAS, kind(netbios = "NAS"))
        assertEquals(DeviceKind.LINUX, kind(netbios = "HOMESERVER"))
        assertEquals(DeviceKind.LINUX, kind(ports = listOf(22)))
        assertEquals(DeviceKind.ROUTER, kind(ttl = 255))
        assertEquals(DeviceKind.UNKNOWN, kind())
        // A word merely containing a short keyword does not count: "machine" is not a Mac, "tvorog" not a TV.
        assertEquals(DeviceKind.UNKNOWN, kind(dns = "machine.tvorog.lan"))
    }

    @Test
    fun kindsFromPortsAndDescriptions() {
        fun kind(ports: List<Int> = emptyList(), described: List<String> = emptyList(), ttl: Int? = 64) =
            deviceKind(LanNameSet(), ports, ttl, isGateway = false, isSelf = false, described = described)
        assertEquals(DeviceKind.PRINTER, kind(ports = listOf(80, 9100)))
        assertEquals(DeviceKind.TV, kind(ports = listOf(8008, 8009)))
        assertEquals(DeviceKind.WINDOWS, kind(ports = listOf(445, 3389), ttl = 64))
        assertEquals(DeviceKind.MAC, kind(ports = listOf(548)))
        assertEquals(DeviceKind.CAMERA, kind(ports = listOf(80, 554)))
        assertEquals(DeviceKind.CAMERA, kind(described = listOf("Hikvision", "DS-2CD2043G2-I")))
        assertEquals(DeviceKind.NAS, kind(ports = listOf(548, 5000), described = listOf("Synology", "DS920+")))
        assertEquals(DeviceKind.TV, kind(described = listOf("urn:schemas-upnp-org:device:MediaRenderer:1")))
        assertEquals(DeviceKind.ROUTER, kind(described = listOf("urn:schemas-upnp-org:device:InternetGatewayDevice:1")))
    }

    @Test
    fun ssdp() {
        val search = String(ssdpSearch(2), Charsets.US_ASCII)
        assertTrue(search.startsWith("M-SEARCH * HTTP/1.1\r\n"))
        assertTrue("MX: 2\r\n" in search && search.endsWith("\r\n\r\n"))
        val answer = "HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\nLocation: http://192.168.1.1:1900/rootDesc.xml\r\nST: upnp:rootdevice\r\n"
        assertEquals("http://192.168.1.1:1900/rootDesc.xml", ssdpLocation(answer))
        assertNull(ssdpLocation("HTTP/1.1 200 OK\r\nST: x\r\n"))
        assertNull(ssdpLocation("LOCATION: https://192.168.1.1/x.xml"))
    }

    @Test
    fun upnpAndTitle() {
        val xml = """
            <root><device>
              <deviceType>urn:schemas-upnp-org:device:MediaServer:1</deviceType>
              <friendlyName>DiskStation</friendlyName>
              <manufacturer>Synology</manufacturer>
              <modelName>DS920+</modelName>
              <modelNumber>DS920+</modelNumber>
              <deviceList><device><friendlyName>Inner</friendlyName></device></deviceList>
            </device></root>
        """.trimIndent()
        val info = parseUpnp(xml)!!
        assertEquals("DiskStation", info.friendlyName)
        assertEquals("Synology DS920+", deviceModel(info, null))
        // A model name that holds the maker stands alone.
        assertEquals("Samsung TV Q60", deviceModel(UpnpInfo(manufacturer = "Samsung", modelName = "Samsung TV Q60"), null))
        assertEquals("Router", deviceModel(null, "Router"))
        assertNull(parseUpnp("<html></html>"))
        assertEquals("AT&T Box <1>", htmlTitle("<html><head><TITLE lang=en>\n  AT&amp;T   Box &lt;1&gt;\n</TITLE>"))
        assertEquals("A", cleanMarkupText("&#65;"))
        assertEquals("x", cleanMarkupText("x&#99999999;"))
        assertNull(htmlTitle("<title> </title>"))
    }
}
