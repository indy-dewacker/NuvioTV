package com.nuvio.tv.core.server

import com.google.gson.Gson
import fi.iki.elonen.NanoHTTPD
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.test.assertFailsWith

class AniListConnectServerTest {
    private val submitted = mutableListOf<String>()

    private fun server(result: (String) -> Result<String> = { Result.success("Mira") }) =
        AniListConnectServer(
            clientId = "12345",
            submitToken = { token ->
                submitted += token
                result(token)
            }
        )

    @Test
    fun `page links to the AniList implicit grant and has a token field`() {
        val response = server().serve(FakeSession(NanoHTTPD.Method.GET, "/"))

        assertEquals(NanoHTTPD.Response.Status.OK, response.status)
        val page = response.bodyText()
        assertTrue(
            page,
            page.contains("href=\"https://anilist.co/api/v2/oauth/authorize?client_id=12345&amp;response_type=token\"")
        )
        assertTrue(page.contains(">Open AniList</a>"))
        assertTrue(page.contains("<textarea id=\"token\""))
    }

    @Test
    fun `authorize url carries the client id and asks for a token`() {
        assertEquals(
            "https://anilist.co/api/v2/oauth/authorize?client_id=12345&response_type=token",
            AniListConnectServer.authorizeUrl("12345")
        )
    }

    @Test
    fun `a posted token is saved trimmed and answers with the user name`() {
        val response = server().serve(tokenPost("  abc.def.ghi \n"))

        assertEquals(NanoHTTPD.Response.Status.OK, response.status)
        assertEquals(listOf("abc.def.ghi"), submitted)
        val body = response.json()
        assertEquals("connected", body["status"])
        assertEquals("Mira", body["userName"])
        assertEquals("Connected as Mira. You can close this page.", body["message"])
    }

    @Test
    fun `an empty or blank token is refused without saving`() {
        val server = server()

        val empty = server.serve(tokenPost(""))
        val blank = server.serve(tokenPost("   \t "))
        val missing = server.serve(rawPost("{}"))

        listOf(empty, blank, missing).forEach { response ->
            assertEquals(NanoHTTPD.Response.Status.BAD_REQUEST, response.status)
            assertEquals("Paste the token from AniList first.", response.json()["error"])
        }
        assertEquals(emptyList<String>(), submitted)
    }

    @Test
    fun `a failed save answers with the reason`() {
        val server = server { Result.failure(IllegalStateException("AniList rejected the access token")) }

        val response = server.serve(tokenPost("abc.def.ghi"))

        assertEquals(NanoHTTPD.Response.Status.BAD_REQUEST, response.status)
        assertEquals("Could not connect AniList: AniList rejected the access token", response.json()["error"])
    }

    @Test
    fun `a double submit saves once and answers success twice`() {
        val server = server()

        val first = server.serve(tokenPost("abc.def.ghi"))
        val second = server.serve(tokenPost("abc.def.ghi"))

        assertEquals(listOf("abc.def.ghi"), submitted)
        assertEquals(NanoHTTPD.Response.Status.OK, first.status)
        assertEquals(NanoHTTPD.Response.Status.OK, second.status)
        assertEquals("Connected as Mira. You can close this page.", second.json()["message"])
    }

    @Test
    fun `a token posted again after a failed save is tried again`() {
        var fail = true
        val server = server { if (fail) Result.failure(IOException("offline")) else Result.success("Mira") }

        server.serve(tokenPost("abc.def.ghi"))
        fail = false
        val retry = server.serve(tokenPost("abc.def.ghi"))

        assertEquals(listOf("abc.def.ghi", "abc.def.ghi"), submitted)
        assertEquals(NanoHTTPD.Response.Status.OK, retry.status)
    }

    @Test
    fun `unknown paths are not found`() {
        val response = server().serve(FakeSession(NanoHTTPD.Method.GET, "/api/token"))

        assertEquals(NanoHTTPD.Response.Status.NOT_FOUND, response.status)
    }

    @Test
    fun `a stopped server no longer answers`() {
        val server = AniListConnectServer(clientId = "12345", submitToken = { Result.success("Mira") }, port = 0)
        server.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
        val url = URL("http://127.0.0.1:${server.listeningPort}/")
        try {
            assertEquals(200, (url.openConnection() as HttpURLConnection).responseCode)
        } finally {
            server.stop()
        }

        assertFailsWith<IOException> {
            val connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = 2_000
            connection.readTimeout = 2_000
            connection.responseCode
        }
    }

    private fun tokenPost(token: String) = rawPost(Gson().toJson(mapOf("token" to token)))

    private fun rawPost(body: String) = FakeSession(NanoHTTPD.Method.POST, "/api/token", body)

    private fun NanoHTTPD.Response.bodyText(): String {
        val output = java.io.ByteArrayOutputStream()
        data.copyTo(output)
        return output.toString(StandardCharsets.UTF_8.name())
    }

    @Suppress("UNCHECKED_CAST")
    private fun NanoHTTPD.Response.json(): Map<String, Any?> =
        Gson().fromJson(bodyText(), Map::class.java) as Map<String, Any?>

    private class FakeSession(
        private val method: NanoHTTPD.Method,
        private val uri: String,
        body: String = ""
    ) : NanoHTTPD.IHTTPSession {
        private val bytes = body.toByteArray(StandardCharsets.UTF_8)

        override fun execute() = Unit
        override fun getCookies(): NanoHTTPD.CookieHandler? = null
        override fun getHeaders(): Map<String, String> = mapOf(
            "content-length" to bytes.size.toString(),
            "content-type" to "application/json; charset=utf-8"
        )
        override fun getInputStream(): InputStream = ByteArrayInputStream(bytes)
        override fun getMethod(): NanoHTTPD.Method = method
        @Deprecated("Deprecated in NanoHTTPD")
        override fun getParms(): Map<String, String> = emptyMap()
        override fun getParameters(): Map<String, List<String>> = emptyMap()
        override fun getQueryParameterString(): String? = null
        override fun getUri(): String = uri
        @Deprecated("Deprecated in NanoHTTPD")
        override fun parseBody(files: MutableMap<String, String>) {
            error("parseBody should not be used")
        }
        override fun getRemoteIpAddress(): String = "127.0.0.1"
        override fun getRemoteHostName(): String = "localhost"
    }
}
