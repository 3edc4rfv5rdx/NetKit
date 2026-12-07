package xx.netkit

/**
 * What one TTL-limited probe found, read from ping's output. Free of Android,
 * so the JVM tests cover it.
 */
sealed interface HopAnswer {
    /** A router on the way said the probe's time to live ran out. */
    data class Router(val address: String) : HopAnswer

    /** The target itself answered: the path ends here. */
    data object Target : HopAnswer

    /** A router said the target cannot be reached; nothing past it will answer either. */
    data class Unreachable(val address: String, val message: String) : HopAnswer

    /** Nobody answered in time: a router that does not reply to expired probes. */
    data object Silent : HopAnswer
}

/** The first line that says anything decides; ping -c 1 prints at most one. */
fun hopAnswer(lines: List<String>): HopAnswer {
    for (line in lines) {
        when (val parsed = parsePingLine(line)) {
            is PingLine.Reply -> return HopAnswer.Target
            is PingLine.Error ->
                return if (parsed.message.contains("Time to live exceeded", ignoreCase = true)) {
                    HopAnswer.Router(parsed.from)
                } else {
                    HopAnswer.Unreachable(parsed.from, parsed.message)
                }
            is PingLine.NoAnswer, null -> Unit
        }
    }
    return HopAnswer.Silent
}

enum class HopStatus { PROBING, ROUTER, TARGET, UNREACHABLE, SILENT }

data class Hop(
    val ttl: Int,
    val status: HopStatus = HopStatus.PROBING,
    val address: String? = null,
    /** The address's reverse-DNS name, when it has one. */
    val hostname: String? = null,
    /** Round trips to [address] itself, measured after it was found. */
    val stats: PingStats? = null,
    /** The router's words for [HopStatus.UNREACHABLE]. */
    val message: String? = null,
)

/** The hops a trace ends with: up to the first that is the target or a dead end. */
fun visibleHops(hops: List<Hop>): List<Hop> {
    val end = hops.indexOfFirst { it.status == HopStatus.TARGET || it.status == HopStatus.UNREACHABLE }
    return if (end < 0) hops else hops.subList(0, end + 1)
}

/**
 * What the list shows while a trace runs: the path up to the farthest hop
 * heard from, and one row still probing past it as the sign of progress.
 * Rows probing below that are kept: their answers are on the way.
 */
fun shownHops(hops: List<Hop>): List<Hop> {
    val path = visibleHops(hops)
    val lastDone = path.indexOfLast { it.status != HopStatus.PROBING }
    return path.take(minOf(path.size, lastDone + 2))
}
