package xx.netkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WolTest {

    @Test
    fun macForms() {
        val expected = "AA:BB:CC:0D:0E:0F"
        listOf("aa:bb:cc:0d:0e:0f", "AA-BB-CC-0D-0E-0F", "aabb.cc0d.0e0f", "AABBCC0D0E0F", " aa bb cc 0d 0e 0f ")
            .forEach { assertEquals(it, expected, formatMac(parseMac(it)!!)) }
        assertNull(parseMac(""))
        assertNull(parseMac("AA:BB:CC:DD:EE"))
        assertNull(parseMac("AA:BB:CC:DD:EE:FF:00"))
        assertNull(parseMac("GG:BB:CC:DD:EE:FF"))
        assertNull(parseMac("+A:BB:CC:DD:EE:FF"))
    }

    @Test
    fun packet() {
        val mac = parseMac("01:02:03:04:05:06")!!
        val packet = magicPacket(mac)
        assertEquals(102, packet.size)
        (0 until 6).forEach { assertEquals(0xFF.toByte(), packet[it]) }
        assertEquals(1.toByte(), packet[6])
        assertEquals(6.toByte(), packet[11])
        assertEquals(1.toByte(), packet[96])
        assertEquals(6.toByte(), packet[101])
    }

    @Test
    fun savedList() {
        val a = WolDevice("NAS", "AA:BB:CC:DD:EE:01")
        val b = WolDevice("PC", "AA:BB:CC:DD:EE:02")
        val renamed = WolDevice("Desk PC", "AA:BB:CC:DD:EE:02")
        assertEquals(listOf(renamed, a), withWolDevice(listOf(a, b), renamed))
        val list = listOf(a, WolDevice("", "AA:BB:CC:DD:EE:03"), WolDevice("tab\there", "AA:BB:CC:DD:EE:04"))
        val back = decodeWolDevices(encodeWolDevices(list))
        assertEquals(listOf(a, list[1], WolDevice("tab here", "AA:BB:CC:DD:EE:04")), back)
        assertEquals(emptyList<WolDevice>(), decodeWolDevices(null))
        assertEquals(emptyList<WolDevice>(), decodeWolDevices("broken line"))
    }
}
