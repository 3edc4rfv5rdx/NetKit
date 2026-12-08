package xx.netkit

import android.net.DnsResolver
import android.os.CancellationSignal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.random.Random

/** The DNS lookup's network side: one question, one reply. */

private const val DNS_PORT = 53
private const val UDP_WAIT_MS = 2000
private const val UDP_TRIES = 2
private const val TCP_WAIT_MS = 3000
private const val MAX_UDP_REPLY = 4096

/**
 * Asks the phone's own resolver, the one every app uses: the network's DNS
 * servers, or Private DNS when it is on. Throws IOException with the
 * resolver's reason when it gives no reply.
 */
suspend fun askSystemDns(name: String, type: DnsType): DnsReply = suspendCancellableCoroutine { cont ->
    val signal = CancellationSignal()
    cont.invokeOnCancellation { signal.cancel() }
    DnsResolver.getInstance().rawQuery(
        null, // the default network
        name,
        DnsResolver.CLASS_IN,
        type.code,
        DnsResolver.FLAG_EMPTY,
        Runnable::run,
        signal,
        object : DnsResolver.Callback<ByteArray> {
            override fun onAnswer(answer: ByteArray, rcode: Int) {
                val reply = parseDnsReply(answer)
                if (reply != null) cont.resume(reply) else cont.resumeWithException(IOException("unreadable reply"))
            }

            override fun onError(error: DnsResolver.DnsException) {
                cont.resumeWithException(IOException(error.message ?: "resolver error ${error.code}", error))
            }
        },
    )
}

/**
 * Asks [server] directly over UDP, and again over TCP when the reply did not
 * fit. Throws SocketTimeoutException when the server is silent, IOException
 * for anything else that went wrong.
 */
suspend fun askDnsServer(server: InetAddress, name: String, type: DnsType): DnsReply = withContext(Dispatchers.IO) {
    val id = Random.nextInt(1, 0xFFFF)
    val query = dnsQuery(id, name, type.code, recursion = true)
    val reply = askUdp(server, query, id)
    if (reply.truncated) askTcp(server, query, id) else reply
}

private fun askUdp(server: InetAddress, query: ByteArray, id: Int): DnsReply {
    DatagramSocket().use { socket ->
        socket.soTimeout = UDP_WAIT_MS
        repeat(UDP_TRIES) {
            socket.send(DatagramPacket(query, query.size, server, DNS_PORT))
            val buffer = ByteArray(MAX_UDP_REPLY)
            try {
                while (true) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    socket.receive(packet)
                    // A late reply to an earlier try, or a stray packet, is not this one.
                    val reply = parseDnsReply(buffer, packet.length) ?: continue
                    if (packet.address == server && reply.id == id) return reply
                }
            } catch (_: SocketTimeoutException) {
                // Sent again, once: UDP may simply have lost it.
            }
        }
    }
    throw SocketTimeoutException("no reply from ${server.hostAddress}")
}

private fun askTcp(server: InetAddress, query: ByteArray, id: Int): DnsReply {
    Socket().use { socket ->
        socket.connect(InetSocketAddress(server, DNS_PORT), TCP_WAIT_MS)
        socket.soTimeout = TCP_WAIT_MS
        // Over TCP every message is led by its length.
        socket.getOutputStream().apply {
            write(byteArrayOf((query.size shr 8).toByte(), query.size.toByte()) + query)
            flush()
        }
        val input = DataInputStream(socket.getInputStream())
        val data = ByteArray(input.readUnsignedShort())
        input.readFully(data)
        val reply = parseDnsReply(data) ?: throw IOException("unreadable reply")
        if (reply.id != id) throw IOException("reply to another query")
        return reply
    }
}
