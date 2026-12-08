package xx.netkit

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import kotlin.random.Random

/** The scanner's network side: each probe answers for one address and gives up quickly. */

private const val TCP_TIMEOUT_MS = 500
private const val UDP_TIMEOUT_MS = 800
private const val MDNS_PORT = 5353
private const val NETBIOS_PORT = 137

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
