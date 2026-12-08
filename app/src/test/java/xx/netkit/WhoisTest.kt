package xx.netkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhoisTest {

    @Test
    fun query() {
        assertEquals("example.com", whoisQueryFor(" Example.com. "))
        assertEquals("8.8.8.8", whoisQueryFor("8.8.8.8"))
        assertEquals("xn--d1acufc.xn--p1ai", whoisQueryFor("домен.рф"))
        assertNull(whoisQueryFor("not a name"))
        assertEquals("sky.od.ua", whoisParent("randd.sky.od.ua"))
        assertEquals("od.ua", whoisParent("sky.od.ua"))
        assertNull(whoisParent("od.ua"))
        assertNull(whoisParent("10.1.2.3"))
    }

    @Test
    fun referral() {
        assertEquals("whois.nic.ua", whoisReferral("% IANA WHOIS server\n\nrefer:        whois.nic.ua\n\ndomain:       UA"))
        assertEquals(
            "whois.namecheap.com",
            whoisReferral("   Domain Name: EXAMPLE.COM\n   Registrar WHOIS Server: whois.namecheap.com\n"),
        )
        assertEquals("whois.ripe.net", whoisReferral("ReferralServer:  whois://whois.ripe.net:43"))
        assertNull(whoisReferral("ReferralServer:  rwhois://rwhois.example.net:4321"))
        assertNull(whoisReferral("   Registrar WHOIS Server: \n"))
        assertNull(whoisReferral("domain: example.com"))
    }

    @Test
    fun notFound() {
        assertTrue(whoisNotFound("No match for \"NOPE-XYZ.COM\".\n>>> Last update"))
        assertTrue(whoisNotFound("%ERROR:101: no entries found\n"))
        // whois.ua: ten comment lines, then its answer for a subdomain.
        assertTrue(whoisNotFound((1..10).joinToString("\n") { "% notice $it" } + "\nInvalid request.\n"))
        assertFalse(whoisNotFound("Domain Name: EXAMPLE.COM\nRegistrar: X"))
        // Legal text far below the record does not count.
        val record = (1..20).joinToString("\n") { "Field$it: value" }
        assertFalse(whoisNotFound("$record\nIf the record is not found, contact us"))
    }

    @Test
    fun clean() {
        assertEquals("a: 1\n\nb: 2", cleanWhois("% comment\r\n\r\na: 1\r\n\r\n\r\n# more\nb: 2   \n\n"))
    }

    @Test
    fun summary() {
        val reply = """
            Domain Name: EXAMPLE.COM
            Registrar WHOIS Server: whois.example-registrar.com
            Registrar: Example Registrar, Inc.
            Creation Date: 1995-08-14T04:00:00Z
            Registry Expiry Date: 2026-08-13T04:00:00Z
            Domain Status: clientDeleteProhibited https://icann.org/epp#clientDeleteProhibited
            Domain Status: clientTransferProhibited https://icann.org/epp#clientTransferProhibited
            Name Server: A.IANA-SERVERS.NET
            Name Server: B.IANA-SERVERS.NET
            Name Server: a.iana-servers.net
        """.trimIndent()
        assertEquals(
            listOf(
                WhoisField.REGISTRAR to listOf("Example Registrar, Inc."),
                WhoisField.CREATED to listOf("1995-08-14T04:00:00Z"),
                WhoisField.EXPIRES to listOf("2026-08-13T04:00:00Z"),
                WhoisField.STATUS to listOf("clientDeleteProhibited", "clientTransferProhibited"),
                WhoisField.NAME_SERVERS to listOf("a.iana-servers.net", "b.iana-servers.net"),
            ),
            whoisSummary(reply),
        )
        // ARIN lists the widest block first; the one asked about is the last.
        val arin = """
            NetRange:       8.0.0.0 - 8.127.255.255
            NetName:        LVLT-ORG-8-8
            OrgName:        Level 3 Parent, LLC
            Country:        US
            NetRange:       8.8.8.0 - 8.8.8.255
            NetName:        GOGL
            OrgName:        Google LLC
            Country:        US
        """.trimIndent()
        assertEquals(
            listOf(
                WhoisField.NETWORK to listOf("8.8.8.0 - 8.8.8.255"),
                WhoisField.NET_NAME to listOf("GOGL"),
                WhoisField.ORGANIZATION to listOf("Google LLC"),
                WhoisField.COUNTRY to listOf("US"),
            ),
            whoisSummary(arin),
        )
        // Hidden contacts do not replace the registrant's organization.
        val ua = "organization:       Skyline Telecom\nperson:             not published\norganization:       not published"
        assertEquals(listOf(WhoisField.ORGANIZATION to listOf("Skyline Telecom")), whoisSummary(ua))
    }
}
