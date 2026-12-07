package xx.netkit

import org.junit.Assert.assertEquals
import org.junit.Test

class WifiTest {

    @Test
    fun securityFromCapabilities() {
        assertEquals(WifiSecurity.WPA2, wifiSecurity("[WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS]"))
        assertEquals(WifiSecurity.WPA3, wifiSecurity("[RSN-SAE-CCMP][ESS][MFPR][MFPC]"))
        assertEquals(WifiSecurity.WPA2_WPA3, wifiSecurity("[RSN-PSK+SAE-CCMP][ESS][MFPC]"))
        assertEquals(WifiSecurity.WPA2_ENTERPRISE, wifiSecurity("[RSN-EAP/SHA1-CCMP][ESS]"))
        assertEquals(WifiSecurity.WPA3_ENTERPRISE, wifiSecurity("[RSN-EAP_SUITE_B_192-GCMP-256][ESS]"))
        assertEquals(WifiSecurity.WPA, wifiSecurity("[WPA-PSK-TKIP][ESS]"))
        assertEquals(WifiSecurity.WEP, wifiSecurity("[WEP][ESS]"))
        assertEquals(WifiSecurity.OWE, wifiSecurity("[RSN-OWE-CCMP][ESS]"))
        assertEquals(WifiSecurity.OPEN, wifiSecurity("[ESS]"))
        assertEquals(WifiSecurity.OPEN, wifiSecurity(""))
    }

    @Test
    fun widths() {
        assertEquals(20, channelWidthMhz(0))
        assertEquals(40, channelWidthMhz(1))
        assertEquals(80, channelWidthMhz(2))
        assertEquals(160, channelWidthMhz(3))
        assertEquals(160, channelWidthMhz(4))
        assertEquals(320, channelWidthMhz(5))
        assertEquals(20, channelWidthMhz(-1))
    }

    @Test
    fun centers() {
        assertEquals(5180, channelCenter(5180, 20, 0))
        assertEquals(5210, channelCenter(5180, 80, 5210))
        // Wide but no centre reported: the primary is the best there is.
        assertEquals(5180, channelCenter(5180, 80, 0))
    }

    @Test
    fun channelsBothWays() {
        for (band in WifiBand.entries) {
            for (ch in channelTicks(band)) assertEquals(ch, wifiChannel(channelFrequency(band, ch)))
        }
        assertEquals(2484, channelFrequency(WifiBand.GHZ_2_4, 14))
    }

    @Test
    fun listOrder() {
        fun ap(bssid: String, level: Int, connected: Boolean = false) =
            WifiAp("n", bssid, level, 2412, 20, 2412, WifiSecurity.WPA2, 4, connected)
        val sorted = sortForList(listOf(ap("a", -70), ap("b", -50), ap("c", -70, connected = true)))
        assertEquals(listOf("b", "c", "a"), sorted.map { it.bssid })
        // The same BSSID twice: one entry, the stronger.
        val once = sortForList(listOf(ap("a", -80), ap("a", -60)))
        assertEquals(listOf(-60), once.map { it.levelDbm })
    }

    @Test
    fun zoomKeepsThePointUnderTheFingers() {
        // 1000 px wide, scrolled 200, fingers at 100: the point at 300 is under them.
        // Doubled, that point is at 600, so the offset becomes 500.
        assertEquals(500f, anchoredOffset(200f, 100f, 1000f, 2000f, 400f), 0.001f)
        // Shrunk below the viewport: nothing to scroll.
        assertEquals(0f, anchoredOffset(200f, 100f, 1000f, 300f, 400f), 0.001f)
        // Pushed past the right end: held at the end.
        assertEquals(600f, anchoredOffset(600f, 400f, 1000f, 1000f, 400f), 0.001f)
        assertEquals(0f, anchoredOffset(50f, 10f, 0f, 500f, 400f), 0.001f)
    }
}
