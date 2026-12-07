package xx.netkit

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.URL

/** What carries the phone's traffic now. */
enum class Transport { WIFI, CELLULAR, ETHERNET, VPN, OTHER, NONE }

/** The Wi-Fi link as the system reports it; [ssid] needs location access and is null without it. */
data class WifiLink(val ssid: String?, val frequencyMhz: Int, val rssiDbm: Int, val linkSpeedMbps: Int)

/** The active network's addresses, everything read on the phone without going online. */
data class ConnectionInfo(
    val transport: Transport,
    val wifi: WifiLink? = null,
    /** "192.168.1.5" with its prefix length. */
    val ipv4: List<Pair<String, Int>> = emptyList(),
    /** Global IPv6 addresses only; link-local ones say nothing useful. */
    val ipv6: List<String> = emptyList(),
    val gateway: String? = null,
    val dns: List<String> = emptyList(),
    /** The Private DNS host when one is set by name and in use. */
    val privateDns: String? = null,
)

/** Reads the default network as it stands; cheap, so it can run on the main thread. */
fun readConnection(context: Context): ConnectionInfo {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val network = cm.activeNetwork ?: return ConnectionInfo(Transport.NONE)
    val caps = cm.getNetworkCapabilities(network) ?: return ConnectionInfo(Transport.NONE)
    val link = cm.getLinkProperties(network) ?: return ConnectionInfo(transportOf(caps))
    return ConnectionInfo(
        transport = transportOf(caps),
        wifi = (caps.transportInfo as? WifiInfo)?.let(::wifiLinkOf),
        ipv4 = link.linkAddresses
            .filter { it.address is Inet4Address }
            .map { it.address.hostAddress.orEmpty() to it.prefixLength },
        ipv6 = link.linkAddresses
            .map { it.address }
            .filter { it is Inet6Address && !it.isLinkLocalAddress && !it.isLoopbackAddress }
            .map { it.hostAddress.orEmpty().substringBefore('%') },
        gateway = defaultGateway(link),
        dns = link.dnsServers.map { it.hostAddress.orEmpty().substringBefore('%') },
        privateDns = link.privateDnsServerName.takeIf { link.isPrivateDnsActive },
    )
}

private fun transportOf(caps: NetworkCapabilities): Transport = when {
    // A VPN sits on top of another transport and carries the traffic: it wins.
    caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> Transport.VPN
    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Transport.WIFI
    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Transport.CELLULAR
    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Transport.ETHERNET
    else -> Transport.OTHER
}

private fun wifiLinkOf(info: WifiInfo): WifiLink {
    // Without location access the system hands out a placeholder, quoted or not.
    val ssid = info.ssid
        ?.takeUnless { it == WifiManager.UNKNOWN_SSID }
        ?.removeSurrounding("\"")
        ?.takeIf { it.isNotEmpty() }
    return WifiLink(ssid, info.frequency, info.rssi, info.linkSpeed)
}

/** The IPv4 default route's gateway first, as people expect it; IPv6 only when there is no IPv4 one. */
private fun defaultGateway(link: LinkProperties): String? {
    val gateways = link.routes
        .filter { it.isDefaultRoute && it.hasGateway() }
        .mapNotNull { it.gateway }
    val chosen = gateways.firstOrNull { it is Inet4Address } ?: gateways.firstOrNull()
    return chosen?.hostAddress?.substringBefore('%')
}

private const val PUBLIC_IP_URL = "https://api.ipify.org"
private const val PUBLIC_IP_TIMEOUT_MS = 5_000
private const val PUBLIC_IP_MAX_BYTES = 64

/**
 * The address the internet sees, from a public echo service. Blocking: call off
 * the main thread. Null when offline, on an error, or when the answer is not an
 * address — a captive portal's page, for one.
 */
fun fetchPublicIp(): String? {
    var connection: HttpURLConnection? = null
    return try {
        val opened = URL(PUBLIC_IP_URL).openConnection() as HttpURLConnection
        connection = opened
        opened.connectTimeout = PUBLIC_IP_TIMEOUT_MS
        opened.readTimeout = PUBLIC_IP_TIMEOUT_MS
        opened.instanceFollowRedirects = false
        if (opened.responseCode != HttpURLConnection.HTTP_OK) return null
        val bytes = opened.inputStream.use { readAtMost(it, PUBLIC_IP_MAX_BYTES) }
        String(bytes, Charsets.US_ASCII).trim().takeIf(::isIpLiteral)
    } catch (_: IOException) {
        null
    } finally {
        connection?.disconnect()
    }
}

/** Up to [limit] bytes; InputStream.readNBytes needs API 33. */
private fun readAtMost(input: InputStream, limit: Int): ByteArray {
    val buffer = ByteArray(limit)
    var filled = 0
    while (filled < limit) {
        val read = input.read(buffer, filled, limit - filled)
        if (read < 0) break
        filled += read
    }
    return buffer.copyOf(filled)
}
