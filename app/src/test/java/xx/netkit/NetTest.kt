package xx.netkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetTest {

    @Test
    fun maskForEveryEdgePrefix() {
        assertEquals("0.0.0.0", prefixToMask(0))
        assertEquals("128.0.0.0", prefixToMask(1))
        assertEquals("255.0.0.0", prefixToMask(8))
        assertEquals("255.255.255.0", prefixToMask(24))
        assertEquals("255.255.255.252", prefixToMask(30))
        assertEquals("255.255.255.254", prefixToMask(31))
        assertEquals("255.255.255.255", prefixToMask(32))
    }

    @Test(expected = IllegalArgumentException::class)
    fun maskRejectsPrefixAbove32() {
        prefixToMask(33)
    }

    @Test(expected = IllegalArgumentException::class)
    fun maskRejectsNegativePrefix() {
        prefixToMask(-1)
    }

    @Test
    fun ipv4ValueToText() {
        assertEquals("0.0.0.0", longToIpv4(0))
        assertEquals("192.168.1.5", longToIpv4(0xC0A80105L))
        assertEquals("255.255.255.255", longToIpv4(0xFFFFFFFFL))
        // Only the low 32 bits count.
        assertEquals("0.0.0.1", longToIpv4(0x100000001L))
    }

    @Test
    fun ipLiteralsAccepted() {
        assertTrue(isIpLiteral("8.8.8.8"))
        assertTrue(isIpLiteral("255.255.255.255"))
        assertTrue(isIpLiteral("0.0.0.0"))
        assertTrue(isIpLiteral("2001:db8::1"))
        assertTrue(isIpLiteral("::1"))
    }

    @Test
    fun nonAddressesRejected() {
        assertFalse(isIpLiteral(""))
        assertFalse(isIpLiteral("256.1.1.1"))
        assertFalse(isIpLiteral("1.2.3"))
        assertFalse(isIpLiteral("01.2.3.4"))
        assertFalse(isIpLiteral("1.2.3.4 "))
        assertFalse(isIpLiteral("example.com"))
        // A captive portal answers with a page, not an address.
        assertFalse(isIpLiteral("<html><body>Login</body></html>"))
        // Hex alone, or one colon, is not IPv6.
        assertFalse(isIpLiteral("deadbeef"))
        assertFalse(isIpLiteral("ab:cd"))
    }

    @Test
    fun wifiBands() {
        assertEquals("2.4", wifiBand(2412))
        assertEquals("2.4", wifiBand(2484))
        assertEquals("5", wifiBand(5180))
        assertEquals("5", wifiBand(5825))
        assertEquals("6", wifiBand(5955))
        assertEquals("6", wifiBand(7115))
        assertNull(wifiBand(0))
        assertNull(wifiBand(-1))
        assertNull(wifiBand(60480))
    }

    @Test
    fun wifiChannels() {
        assertEquals(1, wifiChannel(2412))
        assertEquals(6, wifiChannel(2437))
        assertEquals(13, wifiChannel(2472))
        assertEquals(14, wifiChannel(2484))
        assertEquals(36, wifiChannel(5180))
        assertEquals(165, wifiChannel(5825))
        assertEquals(1, wifiChannel(5955))
        assertEquals(233, wifiChannel(7115))
        assertNull(wifiChannel(0))
        assertNull(wifiChannel(2400))
    }

    @Test
    fun signalPercentages() {
        assertEquals(0, signalPercent(-127))
        assertEquals(0, signalPercent(-100))
        assertEquals(50, signalPercent(-75))
        assertEquals(100, signalPercent(-50))
        assertEquals(100, signalPercent(-30))
    }

    @Test
    fun wifiStandards() {
        assertEquals("Wi‑Fi 4 (802.11n)", wifiStandardLabel(4, 2437))
        assertEquals("Wi‑Fi 6 (802.11ax)", wifiStandardLabel(6, 5180))
        assertEquals("Wi‑Fi 6E (802.11ax)", wifiStandardLabel(6, 5955))
        assertNull(wifiStandardLabel(0, 5180))
    }

    @Test
    fun durations() {
        val u = DurationUnits("d", "h", "min", "s")
        assertEquals("30 s", formatDuration(30, u))
        assertEquals("1 min", formatDuration(60, u))
        assertEquals("1 h", formatDuration(3_600, u))
        assertEquals("1 h 30 min", formatDuration(5_400, u))
        assertEquals("1 d", formatDuration(86_400, u))
        // Two parts at most, and a zero in the middle is left out.
        assertEquals("1 d 1 h", formatDuration(90_061, u))
        assertEquals("2 d", formatDuration(2 * 86_400 + 59, u))
    }
}
