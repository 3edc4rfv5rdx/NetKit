package xx.netkit

/**
 * Reading the output of the system's ping (iputils, as Android ships it) and
 * keeping score. Free of Android, so the JVM tests cover it.
 */

/** One line of ping's output, as far as it concerns a probe. */
sealed interface PingLine {
    /** "64 bytes from 8.8.8.8: icmp_seq=1 ttl=117 time=12.3 ms" */
    data class Reply(val seq: Int, val ttl: Int?, val rttMs: Double) : PingLine

    /** "no answer yet for icmp_seq=2", printed under -O when the next probe goes out. */
    data class NoAnswer(val seq: Int) : PingLine

    /** "From 10.0.0.1: icmp_seq=3 Destination Host Unreachable", or Time to live exceeded. */
    data class Error(val seq: Int, val from: String, val message: String) : PingLine
}

private val REPLY = Regex("""^\d+ bytes from .*?icmp_seq=(\d+)(?: ttl=(\d+))?.*? time=([\d.]+) ms""")
private val NO_ANSWER = Regex("""^no answer yet for icmp_seq=(\d+)""")
private val ERROR = Regex("""^From (\S+?):? icmp_seq=(\d+) (.+)$""")

/** The line's meaning, or null for headers, the summary, and anything else. */
fun parsePingLine(line: String): PingLine? {
    val text = line.trim()
    REPLY.find(text)?.let { m ->
        val rtt = m.groupValues[3].toDoubleOrNull() ?: return null
        return PingLine.Reply(m.groupValues[1].toInt(), m.groupValues[2].toIntOrNull(), rtt)
    }
    NO_ANSWER.find(text)?.let { return PingLine.NoAnswer(it.groupValues[1].toInt()) }
    ERROR.find(text)?.let { m ->
        return PingLine.Error(m.groupValues[2].toInt(), m.groupValues[1], m.groupValues[3].trim())
    }
    return null
}

/** Where one probe stands. */
enum class ProbeState { OK, LOST, ERROR }

data class Probe(
    val seq: Int,
    val state: ProbeState,
    val rttMs: Double? = null,
    val ttl: Int? = null,
    /** The router's address and its words, for [ProbeState.ERROR]. */
    val message: String? = null,
)

data class PingStats(
    /** Probes with an outcome; one still in flight is not in the tally yet. */
    val sent: Int,
    val received: Int,
    val minMs: Double?,
    val avgMs: Double?,
    val maxMs: Double?,
    /** Mean difference between consecutive round trips, in seq order (RFC 3550's idea, unsmoothed). */
    val jitterMs: Double?,
    /** The newest reply's round trip. */
    val lastMs: Double? = null,
) {
    val lossPercent: Double? get() = if (sent == 0) null else (sent - received) * 100.0 / sent
}

/**
 * The probes of one run by seq. Fed line by line; a reply always wins, so one
 * that arrives after ping gave up on it ("no answer yet") still counts.
 */
class PingTally {
    private val probes = sortedMapOf<Int, Probe>()

    /** Returns true when the line changed anything. */
    fun add(line: PingLine): Boolean {
        when (line) {
            is PingLine.Reply -> {
                probes[line.seq] = Probe(line.seq, ProbeState.OK, line.rttMs, line.ttl)
                // A probe skipped over without a word was lost: without -O ping says nothing about it.
                for (seq in 1 until line.seq) {
                    if (seq !in probes) probes[seq] = Probe(seq, ProbeState.LOST)
                }
            }
            is PingLine.NoAnswer -> {
                if (probes[line.seq]?.state == ProbeState.OK) return false
                probes[line.seq] = Probe(line.seq, ProbeState.LOST)
            }
            is PingLine.Error -> {
                if (probes[line.seq]?.state == ProbeState.OK) return false
                probes[line.seq] = Probe(line.seq, ProbeState.ERROR, message = "${line.from} ${line.message}")
            }
        }
        return true
    }

    /**
     * Ping has exited on its own after [transmitted] probes: any of them with no
     * outcome had its full wait and is lost. Not called when the user stops the
     * run, so the probe in flight then is left out instead of counted lost.
     */
    fun finish(transmitted: Int) {
        for (seq in 1..transmitted) {
            if (seq !in probes) probes[seq] = Probe(seq, ProbeState.LOST)
        }
    }

    fun probes(): List<Probe> = probes.values.toList()

    fun stats(): PingStats {
        val all = probes.values
        val rtts = all.mapNotNull { if (it.state == ProbeState.OK) it.rttMs else null }
        val jitter = if (rtts.size < 2) null else rtts.zipWithNext { a, b -> kotlin.math.abs(b - a) }.average()
        return PingStats(
            sent = all.size,
            received = rtts.size,
            minMs = rtts.minOrNull(),
            avgMs = rtts.takeIf { it.isNotEmpty() }?.average(),
            maxMs = rtts.maxOrNull(),
            jitterMs = jitter,
            lastMs = rtts.lastOrNull(),
        )
    }
}

private val TRANSMITTED = Regex("""^(\d+) packets transmitted""")

/** The count from ping's closing summary, "3 packets transmitted, …", or null. */
fun parseTransmitted(line: String): Int? = TRANSMITTED.find(line.trim())?.groupValues?.get(1)?.toIntOrNull()

/** "0.04", "12.3", "245": a round trip in ms with as many decimals as are worth reading. */
fun formatRtt(ms: Double, locale: java.util.Locale = java.util.Locale.getDefault()): String = when {
    ms < 1 -> String.format(locale, "%.2f", ms)
    ms < 100 -> String.format(locale, "%.1f", ms)
    else -> String.format(locale, "%.0f", ms)
}

/** 0.2 -> "0.2", 1.0 -> "1", 33.333 -> "33.3", 1.96 -> "2": one decimal, none when it rounds to zero. */
fun formatOneDecimal(value: Double, locale: java.util.Locale = java.util.Locale.getDefault()): String {
    val tenths = Math.round(value * 10)
    return if (tenths % 10 == 0L) (tenths / 10).toString() else String.format(locale, "%.1f", tenths / 10.0)
}
