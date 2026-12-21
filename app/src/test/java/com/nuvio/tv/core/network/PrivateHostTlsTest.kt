package com.nuvio.tv.core.network

import android.content.Context
import com.nuvio.tv.core.di.NetworkModule
import com.nuvio.tv.ui.screens.player.PlayerPlaybackNetworking
import io.mockk.every
import io.mockk.mockk
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.InetAddress
import java.security.KeyStore
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.TrustManagerFactory

/** Untrusted certificates are accepted from private network hosts only. */
class PrivateHostTlsTest {

    @get:Rule
    val cacheDir = TemporaryFolder()

    /** Every name resolves to the test server. */
    private val loopback = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> = listOf(InetAddress.getByName("127.0.0.1"))
    }

    private val servers = mutableListOf<MockWebServer>()

    @After
    fun tearDown() = servers.forEach { it.shutdown() }

    private val playbackClient: OkHttpClient
        get() = PlayerPlaybackNetworking.privateHostTlsPlaybackHttpClient.newBuilder()
            .dns(loopback)
            .retryOnConnectionFailure(false)
            .build()

    private val addonClient: OkHttpClient
        get() {
            val context = mockk<Context>()
            every { context.cacheDir } returns cacheDir.root
            val base = OkHttpClient.Builder().dns(loopback).retryOnConnectionFailure(false).build()
            return NetworkModule.provideAddonPermissiveOkHttpClient(context, base)
        }

    @Test
    fun `the playback fallback rejects an untrusted certificate from a public host`() =
        assertPublicHostRejected(playbackClient)

    @Test
    fun `the addon client rejects an untrusted certificate from a public host`() =
        assertPublicHostRejected(addonClient)

    @Test
    fun `the playback fallback accepts an untrusted certificate from a private host`() =
        assertPrivateHostsAccepted(playbackClient)

    @Test
    fun `the addon client accepts an untrusted certificate from a private host`() =
        assertPrivateHostsAccepted(addonClient)

    @Test
    fun `the playback fallback verifies a public host reached by redirect`() =
        assertRedirectToPublicHostVerified(playbackClient)

    @Test
    fun `the addon client verifies a public host reached by redirect`() =
        assertRedirectToPublicHostVerified(addonClient)

    @Test
    fun `a public host with a trusted certificate is served`() {
        val server = server("/public-host-test.p12")
        server.enqueue(MockResponse().setBody("ok"))
        val trusted = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(keyStore("/public-host-test.p12")) }
        val client = OkHttpClient.Builder()
            .dns(loopback)
            .allowUntrustedCertificatesFromPrivateHosts(
                SSLContext.getInstance("TLS").apply { init(null, trusted.trustManagers, null) }.socketFactory
            )
            .build()

        client.get("https://media.example.com:${server.port}/video").use { assertEquals("ok", it.body!!.string()) }
    }

    @Test
    fun `private, loopback and link-local addresses and local names are private`() {
        listOf(
            "10.0.0.1", "172.16.0.1", "172.31.255.254", "192.168.1.10", "127.0.0.1", "169.254.1.1",
            "::1", "fe80::1", "fd12:3456::1", "fc00::1", "::ffff:192.168.1.10",
            "localhost", "nas", "nas.local", "NAS.Local.", "jellyfin.lan", "server.home.arpa",
            "media.internal", "app.localhost"
        ).forEach { assertTrue(it, isPrivateNetworkHost(it)) }
    }

    @Test
    fun `every other host is public`() {
        listOf(
            "8.8.8.8", "172.15.0.1", "172.32.0.1", "192.169.0.1", "010.0.0.1", "10.0.0.999", "134744072",
            "0x08080808", "2001:4860:4860::8888", "::ffff:8.8.8.8", "example.com", "10.0.0.1.example.com",
            "nas.local.example.com", "evil.notlocal", ""
        ).forEach { assertFalse(it, isPrivateNetworkHost(it)) }
    }

    private fun assertPublicHostRejected(client: OkHttpClient) {
        val server = server()

        assertThrows(SSLException::class.java) {
            client.get("https://media.example.com:${server.port}/video").close()
        }
        assertEquals(0, server.requestCount)
    }

    private fun assertPrivateHostsAccepted(client: OkHttpClient) {
        val server = server()

        // The test certificate only names 127.0.0.1, so "nas.local" also has a name mismatch.
        listOf("127.0.0.1", "nas.local").forEach { host ->
            server.enqueue(MockResponse().setBody("ok"))
            client.get("https://$host:${server.port}/video").use { assertEquals("ok", it.body!!.string()) }
        }
    }

    private fun assertRedirectToPublicHostVerified(client: OkHttpClient) {
        val server = server()
        server.enqueue(
            MockResponse().setResponseCode(302)
                .setHeader("Location", "https://media.example.com:${server.port}/landed")
        )
        server.enqueue(MockResponse().setBody("ok"))

        assertThrows(SSLException::class.java) {
            client.get("https://127.0.0.1:${server.port}/video").close()
        }
        assertEquals(1, server.requestCount)
    }

    private fun OkHttpClient.get(url: String) = newCall(Request.Builder().url(url).build()).execute()

    /** HTTPS server with a self-signed certificate from a test keystore. */
    private fun server(keyStoreResource: String = "/subtitle-redirect-test.p12"): MockWebServer {
        val password = "changeit".toCharArray()
        val keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
            .apply { init(keyStore(keyStoreResource), password) }.keyManagers
        val tls = SSLContext.getInstance("TLS").apply { init(keyManagers, null, null) }
        return MockWebServer().apply {
            useHttps(tls.socketFactory, false)
            start(InetAddress.getByName("127.0.0.1"), 0)
            servers += this
        }
    }

    private fun keyStore(resource: String): KeyStore {
        val stream = requireNotNull(javaClass.getResourceAsStream(resource)) { "$resource missing from test resources" }
        return KeyStore.getInstance("PKCS12").apply { stream.use { load(it, "changeit".toCharArray()) } }
    }
}
