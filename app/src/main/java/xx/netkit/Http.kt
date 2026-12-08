package xx.netkit

import java.net.IDN
import java.net.URI
import java.net.URISyntaxException

/** The HTTP check's pure side: what to fetch, where a redirect leads, and certificate names. */

/**
 * The URL to start from: as typed when it has an http or https scheme, with
 * https:// added when it has none. Null when it is not a URL with a host.
 */
fun httpStartUrl(input: String): String? {
    val text = input.trim()
    if (text.isEmpty() || text.any { it.isWhitespace() }) return null
    val withScheme = asciiHost(if ("://" in text) text else "https://$text") ?: return null
    val uri = try {
        URI(withScheme)
    } catch (_: URISyntaxException) {
        return null
    }
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https" || uri.host.isNullOrEmpty()) return null
    // "example.com" alone is fetched as "example.com/", as a browser does.
    if (!uri.rawPath.isNullOrEmpty()) return withScheme
    val authorityEnd = withScheme.indexOf("://") + 3 + uri.rawAuthority.length
    return withScheme.substring(0, authorityEnd) + "/" + withScheme.substring(authorityEnd)
}

/** [url] with a host in any script written in its ASCII form, "домен.рф" as "xn--d1acufc.xn--p1ai". */
private fun asciiHost(url: String): String? {
    val start = url.indexOf("://") + 3
    val end = url.indexOfAny(charArrayOf('/', '?', '#'), start).let { if (it < 0) url.length else it }
    val authority = url.substring(start, end)
    if (authority.all { it.code < 128 }) return url
    val host = authority.substringAfterLast('@').substringBefore(':')
    val ascii = try {
        IDN.toASCII(host, IDN.ALLOW_UNASSIGNED)
    } catch (_: IllegalArgumentException) {
        return null
    }
    return url.substring(0, start) + authority.replace(host, ascii) + url.substring(end)
}

/**
 * Where a redirect's Location leads, read against the URL that sent it; null
 * when it does not parse or leads off the web, to ftp: or an app's scheme.
 */
fun redirectTarget(from: String, location: String): String? = try {
    URI(from).resolve(location.trim())
        .takeIf { (it.scheme.equals("http", true) || it.scheme.equals("https", true)) && !it.host.isNullOrEmpty() }
        ?.toString()
} catch (_: URISyntaxException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

/** Whether a status sends the client on: 301, 302, 303, 307, 308. */
fun isRedirect(status: Int): Boolean = status in setOf(301, 302, 303, 307, 308)

/**
 * One attribute of an X.500 name, "CN" of "CN=example.com, O=Example\, Inc.":
 * its first value, unescaped. Null when the name has none.
 */
fun nameAttribute(name: String, key: String): String? {
    var i = 0
    while (i < name.length) {
        val equals = name.indexOf('=', i)
        if (equals < 0) return null
        val attribute = name.substring(i, equals).trim()
        val value = StringBuilder()
        var j = equals + 1
        var quoted = false
        while (j < name.length) {
            val c = name[j]
            when {
                c == '\\' && j + 1 < name.length -> {
                    value.append(name[j + 1])
                    j += 2
                    continue
                }
                c == '"' -> quoted = !quoted
                (c == ',' || c == '+') && !quoted -> break
                else -> value.append(c)
            }
            j++
        }
        if (attribute.equals(key, ignoreCase = true)) return value.toString().trim()
        i = j + 1
    }
    return null
}

/** Whole days from [nowMs] to [untilMs], negative once it has passed. */
fun daysLeft(untilMs: Long, nowMs: Long): Long = Math.floorDiv(untilMs - nowMs, 86_400_000L)

/** Fewer days left than this, and the expiry shows as a warning. */
const val CERT_WARN_DAYS = 14
