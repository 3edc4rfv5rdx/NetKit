package xx.netkit

/**
 * Whois's pure side: what to ask, where a reply sends the question on, and the
 * few fields worth showing above the full text.
 */

/** Where every lookup starts: IANA knows which server holds each TLD and each address block. */
const val WHOIS_ROOT = "whois.iana.org"

/** What to send for an input: an address as it is, a domain in its ASCII form. Null for anything else. */
fun whoisQueryFor(input: String): String? {
    val text = input.trim().removeSuffix(".")
    if (isIpLiteral(text)) return text
    return dnsLookupFor(text)?.name
}

/**
 * The domain one level up, for a name the registry did not know:
 * "www.sky.od.ua" → "sky.od.ua". Null once only two labels are left, since
 * a TLD on its own is not registered by anyone.
 */
fun whoisParent(query: String): String? {
    if (isIpLiteral(query)) return null
    val labels = query.split('.')
    return if (labels.size > 2) labels.drop(1).joinToString(".") else null
}

/** The "key: value" of a reply line, the key in lower case; null for a line that is not one. */
private fun field(line: String): Pair<String, String>? {
    val colon = line.indexOf(':')
    if (colon <= 0) return null
    return line.substring(0, colon).trim().lowercase() to line.substring(colon + 1).trim()
}

/** The keys under which servers name the next server to ask. */
private val REFERRAL_KEYS = setOf("refer", "whois", "registrar whois server", "referralserver")

/**
 * The server a reply sends the question on to, as a bare host name: IANA's
 * "refer:", a thin registry's "Registrar WHOIS Server:", ARIN's
 * "ReferralServer: whois://…". Null when it names none, or only an rwhois or web one.
 */
fun whoisReferral(reply: String): String? {
    for (line in reply.lineSequence()) {
        val (key, value) = field(line) ?: continue
        if (key !in REFERRAL_KEYS || value.isEmpty()) continue
        val server = when {
            value.startsWith("whois://", ignoreCase = true) -> value.substring("whois://".length)
            "://" in value -> continue
            else -> value
        }.substringBefore('/').substringBefore(':').trim().lowercase()
        if (server.isNotEmpty() && ' ' !in server && '.' in server) return server
    }
    return null
}

private val NOT_FOUND = listOf(
    "no match", "not found", "no entries found", "no data found", "no object found", "nothing found",
    "status: free", "status: available", "domain not registered", "is available for registration",
    // whois.ua's answer for a subdomain, which it does not register.
    "invalid request",
)

/**
 * Record lines of a reply that may say "not found": servers say it at the
 * top, and legal text further down may not mean it. Comment lines count
 * apart, within [NOT_FOUND_HEAD]: RIPE says it in one, whois.ua after ten.
 */
private const val NOT_FOUND_LINES = 15
private const val NOT_FOUND_HEAD = 40

/** Whether a reply says the name is not registered there, in one of the ways servers say it. */
fun whoisNotFound(reply: String): Boolean {
    val head = reply.lineSequence().filter { it.isNotBlank() }.take(NOT_FOUND_HEAD).toList()
    val (comments, records) = head.partition { it.trimStart().startsWith('%') || it.trimStart().startsWith('#') }
    return (comments + records.take(NOT_FOUND_LINES)).any { line ->
        val lower = line.lowercase()
        NOT_FOUND.any { it in lower }
    }
}

/**
 * The reply as worth reading: comment lines ("%", "#") gone, runs of blank
 * lines one, no blank lines at the ends.
 */
fun cleanWhois(reply: String): String {
    val lines = reply.replace("\r", "").lines()
        .filterNot { it.trimStart().startsWith('%') || it.trimStart().startsWith('#') }
        .map { it.trimEnd() }
    val out = mutableListOf<String>()
    for (line in lines) {
        if (line.isEmpty() && (out.isEmpty() || out.last().isEmpty())) continue
        out += line
    }
    while (out.lastOrNull()?.isEmpty() == true) out.removeAt(out.lastIndex)
    return out.joinToString("\n")
}

/**
 * The fields shown above the full reply, in this order. A [many] field keeps
 * every value; a [last] one its last, since an address reply lists the
 * blocks from the widest to the one asked about.
 */
enum class WhoisField(val keys: Set<String>, val many: Boolean = false, val last: Boolean = false) {
    REGISTRAR(setOf("registrar", "sponsoring registrar")),
    CREATED(setOf("creation date", "created", "created on", "registered on", "registration date", "regdate")),
    UPDATED(setOf("updated date", "last updated", "last-modified", "modified", "updateddate")),
    EXPIRES(
        setOf(
            "registry expiry date", "registrar registration expiration date", "expiration date",
            "expiry date", "expires", "expires on", "paid-till",
        ),
    ),
    STATUS(setOf("domain status", "status"), many = true),
    NAME_SERVERS(setOf("name server", "nserver", "nameserver", "name servers"), many = true),
    NETWORK(setOf("inetnum", "inet6num", "netrange"), last = true),
    NET_NAME(setOf("netname"), last = true),
    ORGANIZATION(setOf("org-name", "orgname", "organization", "registrant organization"), last = true),
    COUNTRY(setOf("country", "registrant country"), last = true),
}

/** Values that stand in for hidden data: not worth a line of the summary. */
private val PLACEHOLDERS = setOf("not published", "n/a", "redacted for privacy", "data redacted", "not disclosed")

/**
 * The [WhoisField]s found in [reply], each with its first value, its last for
 * a [WhoisField.last] one, or every value for a [WhoisField.many] one, each
 * once. A status keeps only its code, not the ICANN link after it.
 */
fun whoisSummary(reply: String): List<Pair<WhoisField, List<String>>> {
    val found = LinkedHashMap<WhoisField, MutableList<String>>()
    for (line in reply.lineSequence()) {
        val (key, raw) = field(line) ?: continue
        if (raw.isEmpty() || raw.lowercase() in PLACEHOLDERS) continue
        val target = WhoisField.entries.firstOrNull { key in it.keys } ?: continue
        val value = when (target) {
            WhoisField.STATUS -> raw.substringBefore(" http").trim()
            WhoisField.NAME_SERVERS -> raw.substringBefore(' ').lowercase().removeSuffix(".")
            else -> raw
        }
        val values = found.getOrPut(target) { mutableListOf() }
        when {
            target.last -> {
                values.clear()
                values += value
            }
            (target.many || values.isEmpty()) && value !in values -> values += value
        }
    }
    return WhoisField.entries.mapNotNull { field -> found[field]?.let { field to it.toList() } }
}
