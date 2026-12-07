package xx.netkit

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
