package xx.netkit

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import kotlin.random.Random

/** The scanner's network side: each probe answers for one address and gives up quickly. */

private const val TCP_TIMEOUT_MS = 500
private const val UDP_TIMEOUT_MS = 800
private const val MDNS_PORT = 5353
private const val NETBIOS_PORT = 137
private const val HTTP_TIMEOUT_MS = 2000
/** Enough for a page's title or a device description; the rest is not read. */
private const val MAX_PAGE_BYTES = 64 * 1024
private const val LOG_TAG = "NetKit"

/**
 * Blocking connects: many at once, more than Dispatchers.IO's usual 64, since
 * each one mostly waits out its timeout.
 */
const val CONNECT_PARALLEL = 256

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private val connectDispatcher = Dispatchers.IO.limitedParallelism(CONNECT_PARALLEL)

/** What a TCP connect told about a host. */
sealed interface TcpAnswer {
    data class Open(val ms: Double) : TcpAnswer
    /** Refused: the port is closed, but something at the address said so. */
    data class Closed(val ms: Double) : TcpAnswer
    data object Silent : TcpAnswer
}

suspend fun tcpProbe(address: InetAddress, port: Int, timeoutMs: Int = TCP_TIMEOUT_MS): TcpAnswer =
    withContext(connectDispatcher) {
        val started = System.nanoTime()
        fun elapsed() = (System.nanoTime() - started) / 1_000_000.0
        try {
            Socket().use { it.connect(InetSocketAddress(address, port), timeoutMs) }
            TcpAnswer.Open(elapsed())
        } catch (e: ConnectException) {
            // Refused comes back from the host; unreachable, from the phone's own failed lookup of it.
            if (e.message?.contains("ECONNREFUSED") == true) TcpAnswer.Closed(elapsed()) else TcpAnswer.Silent
        } catch (_: IOException) {
            TcpAnswer.Silent
        }
    }

/** One ping: its reply, or null with none. */
suspend fun pingOnce(address: InetAddress): PingLine.Reply? =
    runPingToEnd(pingCommand(address, listOf("-c", "1", "-W", "1")))
        .firstNotNullOfOrNull { parsePingLine(it) as? PingLine.Reply }

/** Sends [query] to [address]:[port] and returns the first reply, or null when none comes in time. */
private suspend fun udpAsk(address: InetAddress, port: Int, query: ByteArray): Pair<ByteArray, Int>? =
    withContext(connectDispatcher) {
        try {
            DatagramSocket().use { socket ->
                socket.soTimeout = UDP_TIMEOUT_MS
                socket.send(DatagramPacket(query, query.size, address, port))
                val buffer = ByteArray(1500)
                val packet = DatagramPacket(buffer, buffer.size)
                socket.receive(packet)
                buffer to packet.length
            }
        } catch (_: SocketTimeoutException) {
            null
        } catch (_: IOException) {
            null
        }
    }

/** The host's own mDNS name, asked of it directly: Apple devices, printers, Linux with Avahi answer. */
suspend fun mdnsName(address: InetAddress): String? {
    val id = Random.nextInt(1, 0xFFFF)
    val query = dnsPtrQuery(id, reverseArpaName(address.hostAddress.orEmpty()))
    val (reply, length) = udpAsk(address, MDNS_PORT, query) ?: return null
    // A legacy unicast reply echoes the id; some responders send 0 instead.
    return dnsPtrAnswer(reply, length, id) ?: dnsPtrAnswer(reply, length, 0)
}

/** The Windows or Samba machine name. */
suspend fun netbiosNameOf(address: InetAddress): String? {
    val (reply, length) = udpAsk(address, NETBIOS_PORT, netbiosStatusQuery(Random.nextInt(1, 0xFFFF))) ?: return null
    return netbiosName(reply, length)
}

/** All three names at once; reverse DNS goes to the network's DNS server, which often knows DHCP names. */
suspend fun lanNamesOf(address: InetAddress): LanNameSet = coroutineScope {
    val text = address.hostAddress.orEmpty()
    val mdns = async { mdnsName(address) }
    val netbios = async { netbiosNameOf(address) }
    val dns = async(connectDispatcher) { reverseName(text) }
    LanNameSet(mdns.await(), netbios.await(), dns.await())
}

/** Every port of [LAN_PORTS] at once. */
suspend fun tcpProbeAll(address: InetAddress): List<Pair<Int, TcpAnswer>> = coroutineScope {
    LAN_PORTS.map { port -> async { port to tcpProbe(address, port) } }.awaitAll()
}

/**
 * Asks every UPnP device on the network where its description is, and
 * gathers the answers for [waitMs]: description URL by the address that
 * answered. Answers come back to this socket directly, not by multicast, so
 * no multicast lock is needed. A network that will not carry the search gives
 * no answers rather than an error: the scan does well enough without them.
 */
suspend fun ssdpLocations(waitMs: Long): Map<String, String> = withContext(Dispatchers.IO) {
    val found = HashMap<String, String>()
    try {
        DatagramSocket().use { socket ->
            val query = ssdpSearch(waitSeconds = (waitMs / 1000).toInt().coerceAtLeast(1))
            val group = InetAddress.getByName(SSDP_ADDRESS)
            // Twice: UDP may lose one, and some devices miss the first.
            repeat(2) { socket.send(DatagramPacket(query, query.size, group, SSDP_PORT)) }
            val deadline = System.currentTimeMillis() + waitMs
            val buffer = ByteArray(2048)
            while (true) {
                val left = deadline - System.currentTimeMillis()
                if (left <= 0) break
                socket.soTimeout = left.toInt()
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                } catch (_: SocketTimeoutException) {
                    break
                }
                val from = packet.address.hostAddress ?: continue
                val location = ssdpLocation(String(buffer, 0, packet.length, Charsets.US_ASCII)) ?: continue
                // Only a description on the device itself: an answer cannot send the scan elsewhere.
                if (from !in found && runCatching { URL(location).host }.getOrNull() == from) found[from] = location
            }
        }
    } catch (e: IOException) {
        Log.w(LOG_TAG, "SSDP search failed", e)
    }
    found
}

/** The start of what [url] serves over plain HTTP, or null when it serves nothing in time. */
suspend fun httpText(url: String): String? = withContext(connectDispatcher) {
    val connection = try {
        URL(url).openConnection() as? HttpURLConnection ?: return@withContext null
    } catch (_: IOException) {
        return@withContext null
    }
    try {
        connection.connectTimeout = HTTP_TIMEOUT_MS
        connection.readTimeout = HTTP_TIMEOUT_MS
        // A redirect could lead off the device; its own page or nothing.
        connection.instanceFollowRedirects = false
        if (connection.responseCode !in 200..299) return@withContext null
        connection.inputStream.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (out.size() < MAX_PAGE_BYTES) {
                val read = input.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
            }
            out.toString(Charsets.UTF_8.name())
        }
    } catch (_: IOException) {
        // A device whose page does not load simply has no title to give.
        null
    } finally {
        connection.disconnect()
    }
}

/** Every port of [LAN_EXTRA_PORTS] that takes a connection. */
suspend fun openExtraPorts(address: InetAddress): List<Int> = coroutineScope {
    LAN_EXTRA_PORTS.map { port -> async { port.takeIf { tcpProbe(address, port) is TcpAnswer.Open } } }
        .awaitAll().filterNotNull()
}
