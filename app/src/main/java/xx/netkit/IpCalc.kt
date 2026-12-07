package xx.netkit

/** What an IPv4 address is for, by the ranges set aside for special use. */
enum class Ipv4Kind { THIS_NETWORK, PRIVATE, SHARED, LOOPBACK, LINK_LOCAL, DOCUMENTATION, MULTICAST, RESERVED, BROADCAST, PUBLIC }

/** An IPv4 address inside its subnet, with everything the calculator shows worked out. */
data class Ipv4Subnet(val address: Long, val prefix: Int) {
    init {
        require(address in 0..0xFFFFFFFFL) { "Not a 32-bit address: $address" }
        require(prefix in 0..32) { "IPv4 prefix out of range: $prefix" }
    }

    val mask: Long get() = prefixToMaskValue(prefix)
    val wildcard: Long get() = mask xor 0xFFFFFFFFL
    val network: Long get() = address and mask
    val last: Long get() = network or wildcard

    /** Every address in the subnet, network and broadcast included. */
    val total: Long get() = 1L shl (32 - prefix)

    /**
     * Null for /31 and /32: a /31 is a point-to-point link whose two addresses
     * are both hosts (RFC 3021), and a /32 is one host.
     */
    val broadcast: Long? get() = if (prefix >= 31) null else last

    val firstHost: Long get() = if (prefix >= 31) network else network + 1
    val lastHost: Long get() = if (prefix >= 31) last else last - 1
    val hostCount: Long get() = if (prefix >= 31) total else total - 2

    /** The historic class, by the first octet; still how many people name a range. */
    val addressClass: Char get() = when ((address shr 24).toInt()) {
        in 0..127 -> 'A'
        in 128..191 -> 'B'
        in 192..223 -> 'C'
        in 224..239 -> 'D'
        else -> 'E'
    }

    val kind: Ipv4Kind get() = ipv4Kind(address)

    /** The longest prefix this subnet can be split into; kept so the part count fits an Int. */
    val maxSplitPrefix: Int get() = minOf(32, prefix + MAX_SPLIT_BITS)

    /** How many /[splitPrefix] subnets this one holds. */
    fun splitCount(splitPrefix: Int): Int {
        requireSplit(splitPrefix)
        return 1 shl (splitPrefix - prefix)
    }

    /** The [index]-th /[splitPrefix] subnet, counted from this one's network address. */
    fun splitPart(splitPrefix: Int, index: Int): Ipv4Subnet {
        requireSplit(splitPrefix)
        require(index in 0 until splitCount(splitPrefix)) { "Part $index out of range" }
        return Ipv4Subnet(network + (index.toLong() shl (32 - splitPrefix)), splitPrefix)
    }

    /** Which /[splitPrefix] part [address] falls in. */
    fun splitIndexOfAddress(splitPrefix: Int): Int {
        requireSplit(splitPrefix)
        return ((address - network) shr (32 - splitPrefix)).toInt()
    }

    private fun requireSplit(splitPrefix: Int) =
        require(splitPrefix in prefix + 1..maxSplitPrefix) { "Cannot split /$prefix into /$splitPrefix" }

    private companion object {
        /** 2^30 parts at most: the list addresses them by Int. */
        const val MAX_SPLIT_BITS = 30
    }
}

/** Special-use ranges (RFC 6890 and the ones it lists), the most specific first. */
private val SPECIAL_RANGES = listOf(
    "255.255.255.255/32" to Ipv4Kind.BROADCAST,
    "0.0.0.0/8" to Ipv4Kind.THIS_NETWORK,
    "10.0.0.0/8" to Ipv4Kind.PRIVATE,
    "100.64.0.0/10" to Ipv4Kind.SHARED,
    "127.0.0.0/8" to Ipv4Kind.LOOPBACK,
    "169.254.0.0/16" to Ipv4Kind.LINK_LOCAL,
    "172.16.0.0/12" to Ipv4Kind.PRIVATE,
    "192.0.2.0/24" to Ipv4Kind.DOCUMENTATION,
    "192.168.0.0/16" to Ipv4Kind.PRIVATE,
    "198.51.100.0/24" to Ipv4Kind.DOCUMENTATION,
    "203.0.113.0/24" to Ipv4Kind.DOCUMENTATION,
    "224.0.0.0/4" to Ipv4Kind.MULTICAST,
    "240.0.0.0/4" to Ipv4Kind.RESERVED,
).map { (cidr, kind) ->
    val (address, prefix) = cidr.split('/')
    Ipv4Subnet(parseIpv4(address)!!, prefix.toInt()) to kind
}

fun ipv4Kind(address: Long): Ipv4Kind =
    SPECIAL_RANGES.firstOrNull { (range, _) -> address and range.mask == range.network }?.second
        ?: Ipv4Kind.PUBLIC

/** Why the calculator's input was not understood. */
enum class IpCalcError { ADDRESS, MASK }

sealed interface IpCalcInput {
    data class Ok(val subnet: Ipv4Subnet) : IpCalcInput
    data class Bad(val error: IpCalcError) : IpCalcInput
}

/**
 * The calculator's one field: an address with an optional prefix or mask after
 * a slash or a space, "192.168.1.10/24", "192.168.1.10 255.255.255.0",
 * "10.0.0.1/255.0.0.0". No prefix means a single host, /32.
 */
fun parseIpCalcInput(text: String): IpCalcInput {
    val parts = text.trim().split('/', ' ', '\t').filter { it.isNotEmpty() }
    if (parts.isEmpty() || parts.size > 2) return IpCalcInput.Bad(IpCalcError.ADDRESS)
    val address = parseIpv4(parts[0]) ?: return IpCalcInput.Bad(IpCalcError.ADDRESS)
    val prefix = when {
        parts.size == 1 -> 32
        parts[1].contains('.') -> maskToPrefix(parts[1])
        // Digits only, and short: "024" or a 20-digit number is not a prefix.
        parts[1].length <= 2 && parts[1].all(Char::isDigit) -> parts[1].toInt().takeIf { it in 0..32 }
        else -> null
    } ?: return IpCalcInput.Bad(IpCalcError.MASK)
    return IpCalcInput.Ok(Ipv4Subnet(address, prefix))
}

/** "11000000.10101000.00000001.00001010": the address bit by bit, octets apart. */
fun ipv4Binary(value: Long): String =
    (3 downTo 0).joinToString(".") { ((value shr (it * 8)) and 0xFF).toString(2).padStart(8, '0') }
