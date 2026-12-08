package xx.netkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PortsTest {

    @Test
    fun portList() {
        assertEquals(listOf(22, 80, 443), parsePortList("443, 22,80"))
        assertEquals(listOf(22, 80), parsePortList("22 80;  22"))
        assertEquals((8000..8003).toList(), parsePortList("8000-8003"))
        // A dash with spaces, or the typographic one, is still a range.
        assertEquals((8000..8003).toList(), parsePortList("8000 - 8003"))
        assertEquals(listOf(1, 2, 3), parsePortList("1–3"))
        assertEquals(listOf(5, 6, 7, 10), parsePortList("10, 5-7, 6"))
        assertEquals(listOf(65535), parsePortList("65535"))
    }

    @Test
    fun portListRejects() {
        assertNull(parsePortList(""))
        assertNull(parsePortList(" , "))
        assertNull(parsePortList("0"))
        assertNull(parsePortList("65536"))
        assertNull(parsePortList("80, http"))
        assertNull(parsePortList("90-80"))
        assertNull(parsePortList("1-2-3"))
        assertNull(parsePortList("-80"))
        assertNull(parsePortList("80-"))
    }

    @Test
    fun sets() {
        assertEquals(1024, portsOf(PortSet.SYSTEM).size)
        assertEquals(MAX_PORT, portsOf(PortSet.ALL).size)
        val common = portsOf(PortSet.COMMON)
        assertEquals(common.sorted(), common)
        // Every common port is named, so a quick scan never shows a bare number.
        common.forEach { assertEquals(true, serviceName(it) != null) }
        assertEquals(true, 22 in common && 443 in common)
        assertEquals(emptyList<Int>(), portsOf(PortSet.CUSTOM))
    }

    @Test
    fun services() {
        assertEquals("SSH", serviceName(22))
        assertNull(serviceName(12345))
    }
}
