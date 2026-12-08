package xx.netkit

import java.util.Locale

/** Wake-on-LAN's pure side: MAC addresses, the magic packet, the saved machines. */

/** The port a magic packet goes to; any port wakes a NIC, 9 is the one everyone uses. */
const val WOL_PORT = 9

private const val MAC_BYTES = 6
private val MAC_SEPARATORS = Regex("[:\\-. ]")

/**
 * The six bytes of a MAC as people write it: "AA:BB:CC:DD:EE:FF", with dashes,
 * as "aabb.ccdd.eeff" or bare hex. Null for anything else.
 */
fun parseMac(text: String): ByteArray? {
    val hex = text.trim().replace(MAC_SEPARATORS, "")
    if (hex.length != MAC_BYTES * 2 || !hex.all { it in '0'..'9' || it.lowercaseChar() in 'a'..'f' }) return null
    return ByteArray(MAC_BYTES) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

/** "AA:BB:CC:DD:EE:FF". */
fun formatMac(mac: ByteArray): String =
    mac.joinToString(":") { String.format(Locale.ROOT, "%02X", it.toInt() and 0xFF) }

/** Six bytes of FF, then the MAC sixteen times: what a sleeping network card listens for. */
fun magicPacket(mac: ByteArray): ByteArray {
    require(mac.size == MAC_BYTES) { "A MAC is $MAC_BYTES bytes, not ${mac.size}" }
    return ByteArray(MAC_BYTES) { 0xFF.toByte() } + ByteArray(16 * MAC_BYTES) { mac[it % MAC_BYTES] }
}

/** A machine to wake; [mac] as [formatMac] writes it. */
data class WolDevice(val name: String, val mac: String)

/**
 * [device] to the front of [devices]; one saved earlier with the same MAC goes,
 * so sending again under a new name renames it.
 */
fun withWolDevice(devices: List<WolDevice>, device: WolDevice): List<WolDevice> =
    listOf(device) + devices.filterNot { it.mac == device.mac }

/** One machine per line, name and MAC split by a tab: neither can hold one. */
fun encodeWolDevices(devices: List<WolDevice>): String =
    devices.joinToString("\n") { "${it.name.replace(Regex("[\\t\\n]"), " ")}\t${it.mac}" }

fun decodeWolDevices(text: String?): List<WolDevice> =
    text.orEmpty().split('\n').mapNotNull { line ->
        val name = line.substringBefore('\t', "")
        val mac = parseMac(line.substringAfter('\t', ""))?.let(::formatMac) ?: return@mapNotNull null
        WolDevice(name, mac)
    }
