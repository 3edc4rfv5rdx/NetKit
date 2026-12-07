package xx.netkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** Lines as Android's iputils-s20121221 prints them, taken from an emulator. */
class PingTest {

    @Test
    fun replyLines() {
        assertEquals(
            PingLine.Reply(1, 255, 26.9),
            parsePingLine("64 bytes from 8.8.8.8: icmp_seq=1 ttl=255 time=26.9 ms"),
        )
        assertEquals(
            PingLine.Reply(1, 64, 0.041),
            parsePingLine("64 bytes from ::1: icmp_seq=1 ttl=64 time=0.041 ms"),
        )
        // Slow replies come without decimals.
        assertEquals(PingLine.Reply(7, 50, 1234.0), parsePingLine("64 bytes from 1.2.3.4: icmp_seq=7 ttl=50 time=1234 ms"))
        // A duplicate is still a reply to its seq.
        assertEquals(PingLine.Reply(3, 64, 5.0), parsePingLine("64 bytes from 1.2.3.4: icmp_seq=3 ttl=64 time=5.0 ms (DUP!)"))
    }

    @Test
    fun noAnswerAndErrorLines() {
        assertEquals(PingLine.NoAnswer(2), parsePingLine("no answer yet for icmp_seq=2"))
        assertEquals(
            PingLine.Error(1, "10.0.2.2", "Destination Host Unreachable"),
            parsePingLine("From 10.0.2.2: icmp_seq=1 Destination Host Unreachable"),
        )
        assertEquals(
            PingLine.Error(4, "192.168.1.1", "Time to live exceeded"),
            parsePingLine("From 192.168.1.1 icmp_seq=4 Time to live exceeded"),
        )
    }

    @Test
    fun otherLinesIgnored() {
        assertNull(parsePingLine("PING 8.8.8.8 (8.8.8.8) 56(84) bytes of data."))
        assertNull(parsePingLine("--- 8.8.8.8 ping statistics ---"))
        assertNull(parsePingLine("3 packets transmitted, 3 received, 0% packet loss, time 401ms"))
        assertNull(parsePingLine("rtt min/avg/max/mdev = 24.238/25.168/26.917/1.237 ms"))
        assertNull(parsePingLine(""))
        assertNull(parsePingLine("connect: Network is unreachable"))
    }

    @Test
    fun transmittedFromSummary() {
        assertEquals(3, parseTransmitted("3 packets transmitted, 0 received, 100% packet loss, time 1017ms"))
        assertEquals(1, parseTransmitted("1 packets transmitted, 0 received, +1 errors, 100% packet loss, time 0ms"))
        assertNull(parseTransmitted("64 bytes from 8.8.8.8: icmp_seq=1 ttl=255 time=26.9 ms"))
    }

    @Test
    fun statsOfAMixedRun() {
        val tally = PingTally()
        tally.add(PingLine.Reply(1, 64, 10.0))
        tally.add(PingLine.NoAnswer(2))
        tally.add(PingLine.Reply(3, 64, 30.0))
        tally.add(PingLine.Reply(4, 64, 20.0))
        val stats = tally.stats()
        assertEquals(4, stats.sent)
        assertEquals(3, stats.received)
        assertEquals(25.0, stats.lossPercent!!, 1e-9)
        assertEquals(10.0, stats.minMs!!, 1e-9)
        assertEquals(20.0, stats.avgMs!!, 1e-9)
        assertEquals(30.0, stats.maxMs!!, 1e-9)
        // |30 - 10| and |20 - 30| between consecutive replies.
        assertEquals(15.0, stats.jitterMs!!, 1e-9)
    }

    @Test
    fun lateReplyOverridesNoAnswer() {
        val tally = PingTally()
        tally.add(PingLine.NoAnswer(1))
        assertTrue(tally.add(PingLine.Reply(1, 64, 900.0)))
        // And a no-answer after the reply changes nothing.
        assertFalse(tally.add(PingLine.NoAnswer(1)))
        assertEquals(ProbeState.OK, tally.probes().single().state)
        assertEquals(0.0, tally.stats().lossPercent!!, 1e-9)
    }

    @Test
    fun skippedSeqsAreLostWithoutDashO() {
        val tally = PingTally()
        tally.add(PingLine.Reply(3, 64, 10.0))
        assertEquals(listOf(ProbeState.LOST, ProbeState.LOST, ProbeState.OK), tally.probes().map { it.state })
        assertEquals(listOf(1, 2, 3), tally.probes().map { it.seq })
    }

    @Test
    fun errorIsALossWithItsWords() {
        val tally = PingTally()
        tally.add(PingLine.Error(1, "10.0.2.2", "Destination Host Unreachable"))
        val probe = tally.probes().single()
        assertEquals(ProbeState.ERROR, probe.state)
        assertEquals("10.0.2.2 Destination Host Unreachable", probe.message)
        assertEquals(100.0, tally.stats().lossPercent!!, 1e-9)
    }

    @Test
    fun finishMarksTheUnansweredTailLost() {
        val tally = PingTally()
        tally.add(PingLine.Reply(1, 64, 10.0))
        tally.add(PingLine.NoAnswer(2))
        // Ping said 3 went out; the last one never got a line.
        tally.finish(3)
        assertEquals(3, tally.stats().sent)
        assertEquals(ProbeState.LOST, tally.probes().last().state)
    }

    @Test
    fun emptyTallyHasNoNumbers() {
        val stats = PingTally().stats()
        assertEquals(0, stats.sent)
        assertNull(stats.lossPercent)
        assertNull(stats.avgMs)
        assertNull(stats.jitterMs)
    }

    @Test
    fun lastIsTheNewestReplyBySeq() {
        val tally = PingTally()
        tally.add(PingLine.Reply(2, 64, 20.0))
        tally.add(PingLine.Reply(1, 64, 10.0))
        tally.add(PingLine.NoAnswer(3))
        // Seq 1 arrived last, but seq 2 is the newest probe that was answered.
        assertEquals(20.0, tally.stats().lastMs!!, 1e-9)
    }

    @Test
    fun oneReplyHasNoJitter() {
        val tally = PingTally()
        tally.add(PingLine.Reply(1, 64, 10.0))
        assertNull(tally.stats().jitterMs)
    }

    @Test
    fun rttFormatting() {
        assertEquals("0.04", formatRtt(0.041, Locale.ROOT))
        assertEquals("26.9", formatRtt(26.9, Locale.ROOT))
        assertEquals("1234", formatRtt(1234.0, Locale.ROOT))
        assertEquals("26,9", formatRtt(26.9, Locale.forLanguageTag("ru")))
    }

    @Test
    fun oneDecimalFormatting() {
        assertEquals("1", formatOneDecimal(1.0, Locale.ROOT))
        assertEquals("0.2", formatOneDecimal(0.2, Locale.ROOT))
        assertEquals("33.3", formatOneDecimal(100.0 / 3, Locale.ROOT))
        assertEquals("2", formatOneDecimal(1.96, Locale.ROOT))
        assertEquals("0", formatOneDecimal(0.0, Locale.ROOT))
        assertEquals("0,5", formatOneDecimal(0.5, Locale.forLanguageTag("ru")))
    }

    @Test
    fun pingSecondsAlwaysUseADot() {
        val saved = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ru"))
            assertEquals("0.2", pingSeconds(0.2))
        } finally {
            Locale.setDefault(saved)
        }
    }
}
