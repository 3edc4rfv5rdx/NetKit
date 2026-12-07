package xx.netkit

import org.junit.Assert.assertEquals
import org.junit.Test

class HostHistoryTest {

    @Test
    fun newestGoesFirst() {
        assertEquals(listOf("b", "a"), addToHistory(listOf("a"), "b", 10))
    }

    @Test
    fun repeatMovesToFrontWithoutDuplicate() {
        assertEquals(listOf("a", "c", "b"), addToHistory(listOf("c", "a", "b"), "a", 10))
        // Letter case does not make a new host; the spelling typed last wins.
        assertEquals(listOf("Example.com", "x"), addToHistory(listOf("example.com", "x"), "Example.com", 10))
    }

    @Test
    fun cutToTheLimit() {
        val full = (1..10).map { "h$it" }
        val after = addToHistory(full, "new", 10)
        assertEquals(10, after.size)
        assertEquals("new", after.first())
        assertEquals("h9", after.last())
    }

    @Test
    fun blankAndPaddedInput() {
        assertEquals(listOf("a"), addToHistory(listOf("a"), "   ", 10))
        assertEquals(listOf("b", "a"), addToHistory(listOf("a"), "  b ", 10))
    }

    @Test
    fun suggestionsWhileTyping() {
        val history = listOf("8.8.8.8", "1.1.1.1", "google.com", "192.168.1.1")
        assertEquals(listOf("8.8.8.8"), hostSuggestions(history, "8.8", showAll = false))
        assertEquals(listOf("1.1.1.1", "192.168.1.1"), hostSuggestions(history, "1.1", showAll = false))
        assertEquals(listOf("google.com"), hostSuggestions(history, "GOO", showAll = false))
        // Nothing typed, nothing offered; the exact host typed is not offered back.
        assertEquals(emptyList<String>(), hostSuggestions(history, " ", showAll = false))
        assertEquals(emptyList<String>(), hostSuggestions(history, "google.com", showAll = false))
    }

    @Test
    fun arrowShowsEverything() {
        val history = listOf("a", "b")
        assertEquals(history, hostSuggestions(history, "zzz", showAll = true))
    }
}
