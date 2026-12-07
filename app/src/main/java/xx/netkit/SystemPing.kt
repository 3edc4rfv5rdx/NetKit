package xx.netkit

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.coroutineScope
import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.Locale

/**
 * Running the system's ping, which every tool that probes a host builds on: an
 * app cannot open raw ICMP sockets, but /system/bin/ping may.
 */

/**
 * The host's address, IPv4 first when it has both: that is what most people
 * mean by "the address", and ping6 is the second choice everywhere. Blocking:
 * a name goes to DNS. Null when the name does not resolve.
 */
fun resolveHost(host: String): InetAddress? {
    // A leading dash would read as an option, were it ever passed on as it is.
    if (host.isEmpty() || host.startsWith('-') || host.any { it.isWhitespace() }) return null
    return try {
        val all = InetAddress.getAllByName(host)
        all.firstOrNull { it !is Inet6Address } ?: all.firstOrNull()
    } catch (_: UnknownHostException) {
        null
    } catch (_: SecurityException) {
        null
    }
}

/** ping or ping6 for [address] with [options], the address always last and always numeric. */
fun pingCommand(address: InetAddress, options: List<String>): List<String> {
    val binary = if (address is Inet6Address) "ping6" else "ping"
    return listOf(binary, "-n") + options + address.hostAddress.orEmpty().substringBefore('%')
}

/** Seconds as ping's -i and -W read them: a dot, whatever the phone's language. */
fun pingSeconds(seconds: Double): String = String.format(Locale.ROOT, "%.1f", seconds)

/**
 * Starts [command] with stderr folded into stdout, so ping's complaints come in
 * the same stream as its replies. Throws IOException when it cannot start.
 */
@Throws(IOException::class)
fun startPingProcess(command: List<String>): Process =
    ProcessBuilder(command).redirectErrorStream(true).start()

/**
 * Runs ping to the end and returns everything it printed. Cancelling the caller
 * kills the process at once, rather than waiting out ping's own timeouts.
 */
suspend fun runPingToEnd(command: List<String>): List<String> = pingLines(command).toList()

/**
 * Ping's output line by line, for as long as it runs. Cancelling the collector
 * kills the process at once; a process that cannot start fails the flow with
 * an IOException.
 */
fun pingLines(command: List<String>): Flow<String> = callbackFlow {
    val process = startPingProcess(command)
    launch {
        try {
            process.inputStream.bufferedReader().useLines { lines -> for (line in lines) send(line) }
        } catch (_: IOException) {
            // The stream closes under the reader when the process is killed.
        }
        close()
    }
    awaitClose { process.destroy() }
}.flowOn(Dispatchers.IO)

/**
 * Probes TTL 1, 2, 3 … up to [maxHops] toward [address], [parallel] at a time,
 * and hands each answer to [onAnswer] on the caller's dispatcher, in the
 * scope that waits for everything it launches. Past the first TTL that ends
 * the path — the target, or a router saying it is unreachable — nothing more
 * is probed. Returns when every probe and everything [onAnswer] launched is done.
 */
suspend fun probeHops(
    address: InetAddress,
    maxHops: Int,
    parallel: Int,
    waitSeconds: Int,
    onAnswer: CoroutineScope.(ttl: Int, answer: HopAnswer) -> Unit,
) = coroutineScope {
    var endTtl = maxHops
    val permits = Semaphore(parallel)
    val probes = HashMap<Int, Job>()
    for (ttl in 1..maxHops) {
        probes[ttl] = launch {
            val answer = permits.withPermit {
                if (ttl > endTtl) return@launch
                val options = listOf("-c", "1", "-t", ttl.toString(), "-W", waitSeconds.toString())
                hopAnswer(runPingToEnd(pingCommand(address, options)))
            }
            if (ttl > endTtl) return@launch
            if ((answer == HopAnswer.Target || answer is HopAnswer.Unreachable) && ttl < endTtl) {
                endTtl = ttl
                probes.filterKeys { it > ttl }.values.forEach(Job::cancel)
            }
            this@coroutineScope.onAnswer(ttl, answer)
        }
    }
}

/** The address a hop answered from; the target's own for the target. */
fun hopAddress(answer: HopAnswer, target: InetAddress): String? = when (answer) {
    is HopAnswer.Router -> answer.address
    is HopAnswer.Unreachable -> answer.address
    HopAnswer.Target -> target.hostAddress?.substringBefore('%')
    HopAnswer.Silent -> null
}

/** The hop's status for an answer. */
fun hopStatus(answer: HopAnswer): HopStatus = when (answer) {
    is HopAnswer.Router -> HopStatus.ROUTER
    is HopAnswer.Unreachable -> HopStatus.UNREACHABLE
    HopAnswer.Target -> HopStatus.TARGET
    HopAnswer.Silent -> HopStatus.SILENT
}

/** The reverse-DNS name of an address, or null when it has none. Blocking. */
fun reverseName(address: String): String? =
    // An address literal is not looked up; canonicalHostName asks reverse DNS.
    runCatching { InetAddress.getByName(address).canonicalHostName }.getOrNull()?.takeIf { it != address }
