package com.nuvio.tv.data.repository

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SimklIdResolverTest {
    private lateinit var server: MockWebServer
    private val seen = mutableListOf<RecordedRequest>()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                seen += request
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/redirect?to=simkl&kitsu=123") ->
                        MockResponse().setResponseCode(302).setHeader("Location", "https://simkl.com/anime/555/some-show")
                    path.startsWith("/redirect?to=simkl&mal=1000") ->
                        MockResponse().setResponseCode(302).setHeader("Location", "https://simkl.com/anime/555/some-show")
                    path.startsWith("/anime/555?extended=full") ->
                        MockResponse().setBody("""{"ids":{"mal":"1000","anilist":"2000","kitsu":"123"},"season":2}""")
                    path.startsWith("/anime/episodes/555") ->
                        MockResponse().setBody(
                            """[{"episode":1,"tvdb":{"season":2,"episode":5}},{"episode":2,"tvdb":{"season":2,"episode":6}}]"""
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun resolver(clientId: String = "test-key") = SimklIdResolver(
        OkHttpClient(),
        SimklApiConfiguration(
            clientId = clientId,
            appName = "nuvio",
            appVersion = "1",
            baseUrl = server.url("/").toString().trimEnd('/')
        )
    )

    @Test
    fun `kitsu id resolves to the mal and anilist ids with no login`() = runTest {
        val ids = resolver().resolveIds("kitsu", "123")

        assertEquals(555L, ids?.simklId)
        assertEquals("anime", ids?.type)
        assertEquals("1000", ids?.mal)
        assertEquals("2000", ids?.anilist)
        assertEquals(2, ids?.tvdbSeason)
        assertTrue(seen.isNotEmpty())
        assertTrue(seen.all { it.getHeader("Authorization") == null })
        assertTrue(seen.all { it.path.orEmpty().contains("client_id=test-key") })
    }

    @Test
    fun `mal id resolves to the same ids`() = runTest {
        val ids = resolver().resolveIds("mal", "1000")

        assertEquals("1000", ids?.mal)
        assertEquals("2000", ids?.anilist)
    }

    @Test
    fun `episode mapping returns the tvdb season and episode`() = runTest {
        val mapped = resolver().resolveEpisodeTvdb("kitsu", "123", 2)

        assertEquals(2 to 6, mapped)
        assertTrue(seen.all { it.getHeader("Authorization") == null })
    }

    @Test
    fun `a blank key resolves nothing and sends nothing`() = runTest {
        assertNull(resolver(clientId = "").resolveIds("kitsu", "123"))
        assertTrue(seen.isEmpty())
    }
}
