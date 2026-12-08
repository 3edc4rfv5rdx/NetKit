package xx.netkit

import android.annotation.SuppressLint
import android.net.http.X509TrustManagerExtensions
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import javax.security.auth.x500.X500Principal

/** The HTTP check's network side. Both calls block. */

private const val TIMEOUT_MS = 8000

/** One request of a redirect chain: what came back, or why nothing did. */
data class HttpHop(
    val url: String,
    val status: Int? = null,
    val message: String? = null,
    val ms: Double? = null,
    /** The Server header: what software answered. */
    val server: String? = null,
    val location: String? = null,
    val error: String? = null,
)

/** A server's certificate and how its connection was secured. */
data class CertInfo(
    val host: String,
    val subject: String?,
    /** The names the certificate is good for: its DNS and IP alternative names. */
    val names: List<String>,
    val issuer: String?,
    val notBeforeMs: Long,
    val notAfterMs: Long,
    val protocol: String?,
    val cipher: String?,
    /** Why the phone would not trust it; null when it would. */
    val trustError: String?,
    val nameMatches: Boolean,
)

/** A GET of [url] that reads the status and headers and not the body; redirects are left to the caller. */
fun fetchHop(url: String): HttpHop {
    val started = System.nanoTime()
    val connection = try {
        URL(url).openConnection() as HttpURLConnection
    } catch (e: IOException) {
        return HttpHop(url, error = e.message ?: e.javaClass.simpleName)
    }
    return try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.setRequestProperty("User-Agent", "NetKit")
        val status = connection.responseCode
        HttpHop(
            url = url,
            status = status,
            message = connection.responseMessage,
            ms = (System.nanoTime() - started) / 1_000_000.0,
            server = connection.getHeaderField("Server"),
            location = connection.getHeaderField("Location"),
        )
    } catch (e: IOException) {
        HttpHop(url, error = e.message ?: e.javaClass.simpleName)
    } finally {
        connection.disconnect()
    }
}

/**
 * Does a TLS handshake with [host]:[port] that accepts any certificate, so an
 * expired or self-signed one can still be shown, then asks the phone's own
 * trust store and host name check what they make of it. Nothing is sent over
 * the connection. Throws IOException when there is no handshake at all.
 */
fun inspectCertificate(host: String, port: Int): CertInfo {
    val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(AcceptAll), null) }
    (context.socketFactory.createSocket() as SSLSocket).use { socket ->
        // The name the server picks its certificate by; an address is not one.
        if (!isIpLiteral(host)) {
            socket.sslParameters = socket.sslParameters.apply { serverNames = listOf(SNIHostName(host)) }
        }
        socket.connect(InetSocketAddress(host, port), TIMEOUT_MS)
        socket.soTimeout = TIMEOUT_MS
        socket.startHandshake()
        val session = socket.session
        val chain = session.peerCertificates.filterIsInstance<X509Certificate>()
        val leaf = chain.firstOrNull() ?: throw IOException("no certificate")
        val trustError = try {
            val authType = if (leaf.publicKey.algorithm == "EC") "ECDHE_ECDSA" else "ECDHE_RSA"
            X509TrustManagerExtensions(systemTrustManager()).checkServerTrusted(chain.toTypedArray(), authType, host)
            null
        } catch (e: CertificateException) {
            e.message ?: e.javaClass.simpleName
        }
        val subjectName = leaf.subjectX500Principal.getName(X500Principal.RFC2253)
        val issuerName = leaf.issuerX500Principal.getName(X500Principal.RFC2253)
        return CertInfo(
            host = host,
            subject = nameAttribute(subjectName, "CN"),
            // Types 2 and 7: DNS names and IP addresses.
            names = leaf.subjectAlternativeNames.orEmpty()
                .filter { it.size >= 2 && (it[0] == 2 || it[0] == 7) }
                .mapNotNull { it[1] as? String },
            issuer = listOfNotNull(nameAttribute(issuerName, "O"), nameAttribute(issuerName, "CN"))
                .distinct().joinToString(" · ").ifEmpty { null },
            notBeforeMs = leaf.notBefore.time,
            notAfterMs = leaf.notAfter.time,
            protocol = session.protocol,
            cipher = session.cipherSuite,
            trustError = trustError,
            nameMatches = HttpsURLConnection.getDefaultHostnameVerifier().verify(host, session),
        )
    }
}

private fun systemTrustManager(): X509TrustManager {
    val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    factory.init(null as KeyStore?)
    return factory.trustManagers.filterIsInstance<X509TrustManager>().first()
}

/**
 * Lets any certificate through the handshake, for looking at it only: the
 * socket it serves carries no data, and trust is judged afterwards by the
 * system's own trust manager.
 */
@SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
private object AcceptAll : X509TrustManager {
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}
