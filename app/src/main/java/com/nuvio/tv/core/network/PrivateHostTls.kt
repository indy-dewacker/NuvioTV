package com.nuvio.tv.core.network

import okhttp3.OkHttpClient
import java.net.InetAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Accepts self-signed or otherwise untrusted certificates from private network hosts (home media
 * servers, self-hosted add-ons). Every other host is verified against the system trust store.
 * The choice is made per connection, so each redirect hop gets the rule of its own host.
 */
internal fun OkHttpClient.Builder.allowUntrustedCertificatesFromPrivateHosts(
    verifiedSocketFactory: SSLSocketFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
): OkHttpClient.Builder {
    val trustAnyCertificate = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
    val unverifiedSocketFactory = SSLContext.getInstance("TLS")
        .apply { init(null, arrayOf<TrustManager>(trustAnyCertificate), SecureRandom()) }
        .socketFactory
    val verifyHostname = OkHttpClient().hostnameVerifier
    return sslSocketFactory(
        PerHostSocketFactory(verifiedSocketFactory, unverifiedSocketFactory),
        trustAnyCertificate
    ).hostnameVerifier(
        HostnameVerifier { host, session -> isPrivateNetworkHost(host) || verifyHostname.verify(host, session) }
    )
}

/**
 * True for private, loopback and link-local IP addresses and for local names. Decided from the name
 * alone: a public name that resolves to a private address is not private.
 */
internal fun isPrivateNetworkHost(host: String): Boolean {
    val name = host.removePrefix("[").removeSuffix("]").removeSuffix(".").lowercase()
    if (name.isEmpty()) return false
    if (':' in name) {
        // An IPv6 literal, so no DNS lookup happens here.
        val address = runCatching { InetAddress.getByName(name) }.getOrNull() ?: return false
        val uniqueLocal = address.address.size == 16 && (address.address[0].toInt() and 0xfe) == 0xfc
        return uniqueLocal || address.isPrivateRange()
    }
    val ipv4 = IPV4.matchEntire(name)
    if (ipv4 != null) {
        val bytes = ipv4.groupValues.drop(1).map { it.toInt() }
        if (bytes.any { it > 255 }) return false
        return InetAddress.getByAddress(ByteArray(4) { bytes[it].toByte() }).isPrivateRange()
    }
    // A number without dots is another spelling of an IPv4 address, not a local name.
    if ('.' !in name) return !NUMERIC_HOST.matches(name)
    return LOCAL_SUFFIXES.any { name.endsWith(it) }
}

private fun InetAddress.isPrivateRange(): Boolean =
    isLoopbackAddress || isSiteLocalAddress || isLinkLocalAddress

// No leading zeros: some resolvers read them as octal.
private val IPV4 = Regex("""(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})""")
private val NUMERIC_HOST = Regex("""\d+|0x[0-9a-f]*""")
private val LOCAL_SUFFIXES = listOf(".localhost", ".local", ".lan", ".internal", ".home.arpa")

private class PerHostSocketFactory(
    private val verified: SSLSocketFactory,
    private val unverified: SSLSocketFactory
) : SSLSocketFactory() {
    override fun getDefaultCipherSuites(): Array<String> = verified.defaultCipherSuites
    override fun getSupportedCipherSuites(): Array<String> = verified.supportedCipherSuites

    /** The overload OkHttp uses; [host] is the host of the URL being connected to. */
    override fun createSocket(socket: Socket, host: String, port: Int, autoClose: Boolean): Socket =
        (if (isPrivateNetworkHost(host)) unverified else verified).createSocket(socket, host, port, autoClose)

    override fun createSocket(host: String, port: Int): Socket = verified.createSocket(host, port)

    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
        verified.createSocket(host, port, localHost, localPort)

    override fun createSocket(host: InetAddress, port: Int): Socket = verified.createSocket(host, port)

    override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
        verified.createSocket(address, port, localAddress, localPort)
}
