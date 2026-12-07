package xx.netkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IpCalcTest {

    private fun ok(text: String): Ipv4Subnet {
        val input = parseIpCalcInput(text)
        assertTrue("$text should parse, got $input", input is IpCalcInput.Ok)
        return (input as IpCalcInput.Ok).subnet
    }

    private fun bad(text: String): IpCalcError {
        val input = parseIpCalcInput(text)
        assertTrue("$text should not parse, got $input", input is IpCalcInput.Bad)
        return (input as IpCalcInput.Bad).error
    }

    @Test
    fun ordinarySlash24() {
        val s = ok("192.168.1.10/24")
        assertEquals("192.168.1.0", longToIpv4(s.network))
        assertEquals("255.255.255.0", longToIpv4(s.mask))
        assertEquals("0.0.0.255", longToIpv4(s.wildcard))
        assertEquals("192.168.1.255", longToIpv4(s.broadcast!!))
        assertEquals("192.168.1.1", longToIpv4(s.firstHost))
        assertEquals("192.168.1.254", longToIpv4(s.lastHost))
        assertEquals(254L, s.hostCount)
        assertEquals(256L, s.total)
        assertEquals('C', s.addressClass)
        assertEquals(Ipv4Kind.PRIVATE, s.kind)
    }

    @Test
    fun everyInputFormGivesTheSameSubnet() {
        val expected = Ipv4Subnet(parseIpv4("10.1.2.3")!!, 8)
        assertEquals(expected, ok("10.1.2.3/8"))
        assertEquals(expected, ok("10.1.2.3 8"))
        assertEquals(expected, ok("10.1.2.3 255.0.0.0"))
        assertEquals(expected, ok("10.1.2.3/255.0.0.0"))
        assertEquals(expected, ok("  10.1.2.3 / 8  "))
    }

    @Test
    fun bareAddressIsOneHost() {
        val s = ok("8.8.8.8")
        assertEquals(32, s.prefix)
        assertEquals(1L, s.hostCount)
        assertNull(s.broadcast)
        assertEquals(s.address, s.firstHost)
        assertEquals(s.address, s.lastHost)
        assertEquals(Ipv4Kind.PUBLIC, s.kind)
    }

    @Test
    fun slash31HasTwoHostsAndNoBroadcast() {
        val s = ok("10.0.0.1/31")
        assertEquals(2L, s.hostCount)
        assertNull(s.broadcast)
        assertEquals("10.0.0.0", longToIpv4(s.firstHost))
        assertEquals("10.0.0.1", longToIpv4(s.lastHost))
    }

    @Test
    fun slash30HasTwoHostsAndABroadcast() {
        val s = ok("10.0.0.1/30")
        assertEquals(2L, s.hostCount)
        assertEquals("10.0.0.3", longToIpv4(s.broadcast!!))
    }

    @Test
    fun slash0CoversEverything() {
        val s = ok("1.2.3.4/0")
        assertEquals(0L, s.network)
        assertEquals(1L shl 32, s.total)
        assertEquals((1L shl 32) - 2, s.hostCount)
        assertEquals("255.255.255.255", longToIpv4(s.broadcast!!))
    }

    @Test
    fun badAddresses() {
        assertEquals(IpCalcError.ADDRESS, bad(""))
        assertEquals(IpCalcError.ADDRESS, bad("   "))
        assertEquals(IpCalcError.ADDRESS, bad("256.0.0.1/24"))
        assertEquals(IpCalcError.ADDRESS, bad("1.2.3/24"))
        assertEquals(IpCalcError.ADDRESS, bad("host.example/24"))
        assertEquals(IpCalcError.ADDRESS, bad("1.2.3.4/24/8"))
    }

    @Test
    fun badMasks() {
        assertEquals(IpCalcError.MASK, bad("1.2.3.4/33"))
        assertEquals(IpCalcError.MASK, bad("1.2.3.4/-1"))
        assertEquals(IpCalcError.MASK, bad("1.2.3.4/abc"))
        assertEquals(IpCalcError.MASK, bad("1.2.3.4/999999999999999999999"))
        // Ones not all on the left.
        assertEquals(IpCalcError.MASK, bad("1.2.3.4 255.0.255.0"))
        assertEquals(IpCalcError.MASK, bad("1.2.3.4 0.255.255.255"))
    }

    @Test
    fun masksBothWays() {
        for (prefix in 0..32) assertEquals(prefix, maskToPrefix(prefixToMask(prefix)))
        assertNull(maskToPrefix("255.255.255.1"))
        assertNull(maskToPrefix("not a mask"))
    }

    @Test
    fun kindsOfAddresses() {
        fun kind(text: String) = ipv4Kind(parseIpv4(text)!!)
        assertEquals(Ipv4Kind.THIS_NETWORK, kind("0.0.0.0"))
        assertEquals(Ipv4Kind.PRIVATE, kind("10.255.255.255"))
        assertEquals(Ipv4Kind.PRIVATE, kind("172.16.0.1"))
        assertEquals(Ipv4Kind.PRIVATE, kind("172.31.255.255"))
        assertEquals(Ipv4Kind.PUBLIC, kind("172.32.0.1"))
        assertEquals(Ipv4Kind.SHARED, kind("100.64.0.1"))
        assertEquals(Ipv4Kind.PUBLIC, kind("100.128.0.1"))
        assertEquals(Ipv4Kind.LOOPBACK, kind("127.0.0.1"))
        assertEquals(Ipv4Kind.LINK_LOCAL, kind("169.254.10.20"))
        assertEquals(Ipv4Kind.DOCUMENTATION, kind("203.0.113.7"))
        assertEquals(Ipv4Kind.MULTICAST, kind("239.255.255.250"))
        assertEquals(Ipv4Kind.RESERVED, kind("250.1.1.1"))
        assertEquals(Ipv4Kind.BROADCAST, kind("255.255.255.255"))
        assertEquals(Ipv4Kind.PUBLIC, kind("8.8.8.8"))
    }

    @Test
    fun classesByFirstOctet() {
        assertEquals('A', ok("127.0.0.1").addressClass)
        assertEquals('B', ok("128.0.0.1").addressClass)
        assertEquals('B', ok("191.255.0.1").addressClass)
        assertEquals('C', ok("223.0.0.1").addressClass)
        assertEquals('D', ok("224.0.0.1").addressClass)
        assertEquals('E', ok("240.0.0.1").addressClass)
    }

    @Test
    fun binaryForm() {
        assertEquals("11000000.10101000.00000001.00001010", ipv4Binary(parseIpv4("192.168.1.10")!!))
        assertEquals("00000000.00000000.00000000.00000000", ipv4Binary(0))
    }

    @Test
    fun slash24IntoSlash27() {
        val s = ok("192.168.1.70/24")
        assertEquals(8, s.splitCount(27))
        val second = s.splitPart(27, 1)
        assertEquals("192.168.1.32", longToIpv4(second.network))
        assertEquals("192.168.1.33", longToIpv4(second.firstHost))
        assertEquals("192.168.1.62", longToIpv4(second.lastHost))
        assertEquals("192.168.1.63", longToIpv4(second.broadcast!!))
        val last = s.splitPart(27, 7)
        assertEquals("192.168.1.224", longToIpv4(last.network))
        assertEquals("192.168.1.255", longToIpv4(last.broadcast!!))
        // .70 is in .64-.95, the third part.
        assertEquals(2, s.splitIndexOfAddress(27))
    }

    @Test
    fun splitDownToSingleHosts() {
        val s = ok("10.0.0.5/30")
        assertEquals(4, s.splitCount(32))
        assertEquals("10.0.0.7", longToIpv4(s.splitPart(32, 3).network))
        // .5 is the second address of .4/30: the first /31, the second /32.
        assertEquals(0, s.splitIndexOfAddress(31))
        assertEquals(1, s.splitIndexOfAddress(32))
    }

    @Test
    fun splitIsCappedSoTheCountFitsAnInt() {
        val all = ok("0.0.0.0/0")
        assertEquals(30, all.maxSplitPrefix)
        assertEquals(1 shl 30, all.splitCount(30))
        assertEquals("255.255.255.252", longToIpv4(all.splitPart(30, (1 shl 30) - 1).network))
        assertEquals(32, ok("10.0.0.0/8").maxSplitPrefix)
        assertEquals(32, ok("10.0.0.1/32").maxSplitPrefix)
    }

    @Test(expected = IllegalArgumentException::class)
    fun splitIntoAShorterPrefixRefused() {
        ok("10.0.0.0/24").splitCount(24)
    }

    @Test(expected = IllegalArgumentException::class)
    fun splitPastTheCapRefused() {
        ok("0.0.0.0/0").splitCount(31)
    }

    @Test(expected = IllegalArgumentException::class)
    fun splitPartOutOfRangeRefused() {
        ok("10.0.0.0/24").splitPart(25, 2)
    }
}
