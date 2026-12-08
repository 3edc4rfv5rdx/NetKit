package xx.netkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpTest {

    @Test
    fun startUrl() {
        assertEquals("https://example.com/", httpStartUrl(" example.com "))
        assertEquals("http://example.com/", httpStartUrl("http://example.com"))
        assertEquals("https://example.com:8443/", httpStartUrl("example.com:8443"))
        assertEquals("https://example.com/?q=1", httpStartUrl("example.com?q=1"))
        assertEquals("https://example.com/a/b", httpStartUrl("https://example.com/a/b"))
        assertEquals("https://8.8.8.8/", httpStartUrl("8.8.8.8"))
        assertEquals("https://xn--d1acufc.xn--p1ai/", httpStartUrl("домен.рф"))
        assertNull(httpStartUrl(""))
        assertNull(httpStartUrl("ftp://example.com"))
        assertNull(httpStartUrl("exa mple.com"))
        assertNull(httpStartUrl("https://"))
    }

    @Test
    fun redirects() {
        assertEquals("https://example.com/new", redirectTarget("http://example.com/old", "https://example.com/new"))
        assertEquals("https://example.com/b", redirectTarget("https://example.com/a/x", "/b"))
        assertEquals("https://example.com/a/y", redirectTarget("https://example.com/a/x", "y"))
        assertNull(redirectTarget("https://example.com/", "ftp://example.com/"))
        assertNull(redirectTarget("https://example.com/", "market://details?id=x"))
        assertTrue(isRedirect(301) && isRedirect(308))
        assertFalse(isRedirect(200) || isRedirect(304))
    }

    @Test
    fun names() {
        val name = "CN=R11,O=Let's Encrypt,C=US"
        assertEquals("R11", nameAttribute(name, "CN"))
        assertEquals("Let's Encrypt", nameAttribute(name, "o"))
        assertEquals("Example, Inc.", nameAttribute("CN=example.com,O=Example\\, Inc.", "O"))
        assertEquals("A, B", nameAttribute("O=\"A, B\",CN=x", "O"))
        assertNull(nameAttribute(name, "OU"))
    }

    @Test
    fun days() {
        val day = 86_400_000L
        assertEquals(10, daysLeft(10 * day + 5, 0))
        assertEquals(0, daysLeft(day - 1, 0))
        assertEquals(-1, daysLeft(0, 1))
    }
}
