package xx.netkit

import org.junit.Assert.assertEquals
import org.junit.Test

/** Lines from a phone's iputils-s20121221, ping -n -c1 -t TTL -W1 8.8.8.8. */
class TraceTest {

    @Test
    fun routerTargetUnreachableSilent() {
        assertEquals(
            HopAnswer.Router("172.16.252.1"),
            hopAnswer(listOf("PING 8.8.8.8 (8.8.8.8) 56(84) bytes of data.", "From 172.16.252.1: icmp_seq=1 Time to live exceeded")),
        )
        assertEquals(
            HopAnswer.Target,
            hopAnswer(listOf("PING 8.8.8.8 (8.8.8.8) 56(84) bytes of data.", "64 bytes from 8.8.8.8: icmp_seq=1 ttl=117 time=26.0 ms")),
        )
        assertEquals(
            HopAnswer.Unreachable("10.0.2.2", "Destination Host Unreachable"),
            hopAnswer(listOf("From 10.0.2.2: icmp_seq=1 Destination Host Unreachable")),
        )
        assertEquals(
            HopAnswer.Silent,
            hopAnswer(listOf("PING 8.8.8.8 (8.8.8.8) 56(84) bytes of data.", "", "--- 8.8.8.8 ping statistics ---", "1 packets transmitted, 0 received, 100% packet loss, time 0ms")),
        )
        assertEquals(HopAnswer.Silent, hopAnswer(emptyList()))
    }

    private fun hops(vararg statuses: HopStatus) = statuses.mapIndexed { i, s -> Hop(i + 1, s) }

    @Test
    fun pathEndsAtTargetOrDeadEnd() {
        val trace = hops(HopStatus.ROUTER, HopStatus.SILENT, HopStatus.TARGET, HopStatus.TARGET, HopStatus.PROBING)
        assertEquals(listOf(1, 2, 3), visibleHops(trace).map { it.ttl })
        val dead = hops(HopStatus.UNREACHABLE, HopStatus.PROBING)
        assertEquals(listOf(1), visibleHops(dead).map { it.ttl })
        // No end yet: everything.
        assertEquals(3, visibleHops(hops(HopStatus.ROUTER, HopStatus.PROBING, HopStatus.PROBING)).size)
    }

    @Test
    fun shownWhileRunning() {
        // Hop 3 answered before hop 2: 2 stays as probing, and one more probing row after 3.
        val trace = hops(HopStatus.ROUTER, HopStatus.PROBING, HopStatus.ROUTER, HopStatus.PROBING, HopStatus.PROBING)
        assertEquals(listOf(1, 2, 3, 4), shownHops(trace).map { it.ttl })
        // Nothing heard yet: one probing row.
        assertEquals(listOf(1), shownHops(hops(HopStatus.PROBING, HopStatus.PROBING)).map { it.ttl })
        // Ended at the target: no row past it.
        assertEquals(listOf(1, 2), shownHops(hops(HopStatus.ROUTER, HopStatus.TARGET, HopStatus.PROBING)).map { it.ttl })
    }
}
