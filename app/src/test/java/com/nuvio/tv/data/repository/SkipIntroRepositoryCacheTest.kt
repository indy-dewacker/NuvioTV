package com.nuvio.tv.data.repository

import com.nuvio.tv.data.local.AnimeSkipSettingsDataStore
import com.nuvio.tv.data.remote.api.AniSkipApi
import com.nuvio.tv.data.remote.api.AnimeSkipApi
import com.nuvio.tv.data.remote.api.IntroDbApi
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import io.mockk.every
import io.mockk.mockk
import java.net.SocketTimeoutException
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

/** Only real answers may be cached: a failed request must be sent again by the next lookup. */
class SkipIntroRepositoryCacheTest {
    private val server = MockWebServer()
    private val routes = ConcurrentHashMap<String, () -> MockResponse>()
    private val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val aniSkipPaths: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val animeSkipEnabled = MutableStateFlow(true)

    private val intro = SkipInterval(10.0, 20.0, "intro", "introdb")
    private val credits = SkipInterval(100.0, 200.0, "movie-credits", "introdb")
    private val opening = SkipInterval(30.0, 40.0, "op", "aniskip")
    private val animeSkipOpening = SkipInterval(50.0, 60.0, "op", "animeskip")

    private val movie: suspend (SkipIntroRepository) -> List<SkipInterval> = { it.getMovieSkipIntervals("tt0133093") }
    private val imdb: suspend (SkipIntroRepository) -> List<SkipInterval> = { it.getSkipIntervals("tt0388629", 1, 1) }
    private val mal: suspend (SkipIntroRepository) -> List<SkipInterval> = { it.getSkipIntervalsForMal("21", 1) }
    private val kitsu: suspend (SkipIntroRepository) -> List<SkipInterval> = { it.getSkipIntervalsForKitsu("12", 1) }
    private val episodeLookups = mapOf("imdb" to imdb, "mal" to mal, "kitsu" to kitsu)

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val route = routeOf(request)
                if (route == ANISKIP) aniSkipPaths += request.path.orEmpty().substringBefore('?')
                requests += route
                return routes[route]?.invoke() ?: status(404)
            }
        }
        server.start()
        resetRoutes()
    }

    @After
    fun tearDown() = server.shutdown()

    private fun routeOf(request: RecordedRequest): String {
        val path = request.path.orEmpty()
        return when {
            path.startsWith("/segments") -> INTRODB
            path.startsWith("/skip-times/") -> ANISKIP
            path.startsWith("/graphql") ->
                if (request.body.readUtf8().contains("findShowsByExternalId")) SHOWS else EPISODES
            path.startsWith("/redirect") -> REDIRECT
            path.startsWith("/anime/episodes/") -> MAPPING
            path.contains("extended=full_anime_seasons") -> SEASONS
            path.startsWith("/anime/555") -> DETAILS
            path.startsWith("/anime/556") -> SIBLING
            else -> "unexpected $path"
        }
    }

    /** Every provider answers; only IntroDB knows segments. */
    private fun resetRoutes() {
        routes.clear()
        routes[INTRODB] = { json("""{"intro":{"start_sec":10,"end_sec":20},"outro":{"start_sec":100,"end_sec":200}}""") }
        routes[ANISKIP] = { json("""{"found":false}""") }
        routes[SHOWS] = { json("""{"data":{"findShowsByExternalId":[]}}""") }
        routes[EPISODES] = { json("""{"data":{"findEpisodesByShowId":[]}}""") }
        routes[REDIRECT] = { status(302).setHeader("Location", "https://simkl.com/anime/555/some-show") }
        routes[DETAILS] = {
            json("""{"ids":{"mal":"21","anilist":"21","kitsu":"12","imdb":"tt0388629"},"season":1}""")
        }
        routes[SEASONS] = { json("""{"mapped_tvdb_seasons":[{"simkl_id":556,"tvdb_season":2}]}""") }
        routes[SIBLING] = { json("""{"ids":{"mal":"22","anilist":"22"},"season":2}""") }
        routes[MAPPING] = {
            json("""[{"episode":1,"tvdb":{"season":1,"episode":1}},{"episode":7,"tvdb":{"season":2,"episode":1}}]""")
        }
    }

    private fun json(body: String) = MockResponse().setBody(body)
    private fun status(code: Int) = MockResponse().setResponseCode(code)
    /** The client throws the timeout itself on this answer, so no test depends on real waiting. */
    private fun timeout() = MockResponse().setHeader(TIMEOUT_HEADER, "1")
    private fun introDbWithoutSegments() { routes[INTRODB] = { json("{}") } }
    private fun aniSkipOpening() {
        routes[ANISKIP] = {
            json("""{"found":true,"results":[{"interval":{"startTime":30,"endTime":40},"skipType":"op"}]}""")
        }
    }
    private fun animeSkipShow() { routes[SHOWS] = { json("""{"data":{"findShowsByExternalId":[{"id":"s1"}]}}""") } }
    private fun animeSkipOpening() {
        animeSkipShow()
        routes[EPISODES] = {
            json(
                """{"data":{"findEpisodesByShowId":[{"number":"1","timestamps":[
                    {"at":50,"type":{"name":"Intro"}},{"at":60,"type":{"name":"Canon"}}]}]}}"""
            )
        }
    }

    private fun repository(introDbConfigured: Boolean = true): SkipIntroRepository {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                chain.proceed(chain.request()).also {
                    if (it.header(TIMEOUT_HEADER) != null) {
                        it.close()
                        throw SocketTimeoutException("simulated")
                    }
                }
            }
            .build()
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(client)
            .addConverterFactory(
                MoshiConverterFactory.create(Moshi.Builder().add(KotlinJsonAdapterFactory()).build())
            )
            .build()
        val settings = mockk<AnimeSkipSettingsDataStore> {
            every { clientId } returns MutableStateFlow("client")
            every { enabled } returns animeSkipEnabled
        }
        return SkipIntroRepository(
            introDbApi = retrofit.create(IntroDbApi::class.java),
            aniSkipApi = retrofit.create(AniSkipApi::class.java),
            animeSkipApi = retrofit.create(AnimeSkipApi::class.java),
            simklResolver = SimklIdResolver(
                client,
                SimklApiConfiguration("key", "nuvio", "1", server.url("/").toString().trimEnd('/'))
            ),
            animeSkipSettingsDataStore = settings
        ).also { it.introDbConfigured = introDbConfigured }
    }

    private fun sent(route: String) = requests.count { it == route }

    /** Runs [lookup] and returns its segments with the routes it requested. */
    private suspend fun SkipIntroRepository.run(
        lookup: suspend (SkipIntroRepository) -> List<SkipInterval>
    ): Pair<List<SkipInterval>, List<String>> {
        requests.clear()
        val result = lookup(this)
        return result to requests.toList()
    }

    @Test
    fun `an IntroDB timeout for a movie is asked again`() = runBlocking {
        val repository = repository()
        routes[INTRODB] = ::timeout
        assertEquals(emptyList<SkipInterval>(), movie(repository))

        resetRoutes()
        assertEquals(listOf(credits), movie(repository))
    }

    @Test
    fun `an IntroDB timeout for an episode is asked again for every id type`() = runBlocking {
        for ((name, lookup) in episodeLookups) {
            val repository = repository()
            resetRoutes()
            routes[INTRODB] = ::timeout
            assertEquals(name, emptyList<SkipInterval>(), lookup(repository))

            resetRoutes()
            assertEquals(name, "intro", lookup(repository).first().type)
            assertEquals(name, 10.0, lookup(repository).first().startTime, 0.0)
        }
    }

    @Test
    fun `a provider that answers 500 or 429 is asked again`() = runBlocking {
        for (code in listOf(500, 429)) for (route in listOf(INTRODB, ANISKIP, SHOWS, EPISODES)) {
            for ((name, lookup) in episodeLookups) {
                val label = "$route $code $name"
                val repository = repository()
                resetRoutes()
                introDbWithoutSegments()
                animeSkipShow()
                routes[route] = { status(code) }
                assertEquals(label, emptyList<SkipInterval>(), lookup(repository))

                when (route) {
                    INTRODB -> resetRoutes()
                    ANISKIP -> aniSkipOpening()
                    else -> animeSkipOpening()
                }
                val (result, asked) = repository.run(lookup)
                assertTrue(label, route in asked)
                val expected = when (route) {
                    INTRODB -> 10.0
                    ANISKIP -> 30.0
                    else -> 50.0
                }
                assertEquals(label, expected, result.first().startTime, 0.0)
            }
        }
    }

    @Test
    fun `a movie IntroDB error status is asked again`() = runBlocking {
        for (code in listOf(500, 429)) {
            val repository = repository()
            routes[INTRODB] = { status(code) }
            assertEquals(emptyList<SkipInterval>(), movie(repository))
            resetRoutes()
            assertEquals(listOf(credits), movie(repository))
        }
    }

    @Test
    fun `an unreadable answer is asked again`() = runBlocking {
        val repository = repository()
        routes[INTRODB] = { json("<html>") }
        assertEquals(emptyList<SkipInterval>(), movie(repository))
        resetRoutes()
        assertEquals(listOf(credits), movie(repository))
    }

    @Test
    fun `the segments of one provider survive the timeout of another and only that miss is retried`() = runBlocking {
        for ((name, lookup) in episodeLookups) {
            val repository = repository()
            resetRoutes()
            aniSkipOpening()
            routes[INTRODB] = ::timeout
            assertEquals(name, listOf(opening), lookup(repository))

            resetRoutes()
            aniSkipOpening()
            val (result, asked) = repository.run(lookup)
            assertTrue(name, INTRODB in asked)
            assertEquals(name, intro, result.first())
        }
    }

    @Test
    fun `a failed Anime-Skip show lookup is sent again for another episode of the show`() = runBlocking {
        for (failure in listOf(::timeout, { status(500) }, { status(429) })) {
            val repository = repository()
            resetRoutes()
            introDbWithoutSegments()
            routes[SHOWS] = failure
            assertEquals(emptyList<SkipInterval>(), repository.getSkipIntervalsForMal("21", 2))

            animeSkipOpening()
            assertEquals(listOf(animeSkipOpening), repository.getSkipIntervalsForMal("21", 1))
        }
    }

    @Test
    fun `an unknown Anime-Skip show is not looked up again`() = runBlocking {
        for (answer in listOf({ json("""{"data":{"findShowsByExternalId":[]}}""") }, { status(404) })) {
            val repository = repository()
            requests.clear()
            routes[SHOWS] = answer
            repository.getSkipIntervalsForMal("21", 1)
            repository.getSkipIntervalsForMal("21", 2)
            assertEquals(1, sent(SHOWS))
        }
    }

    @Test
    fun `an Anime-Skip answer without the requested field is asked again`() = runBlocking {
        for (route in listOf(SHOWS, EPISODES)) for (body in listOf("{}", """{"data":null}""", """{"data":{}}""")) {
            val repository = repository()
            resetRoutes()
            introDbWithoutSegments()
            animeSkipShow()
            routes[route] = { json(body) }
            assertEquals(emptyList<SkipInterval>(), mal(repository))

            animeSkipOpening()
            assertEquals("$route $body", listOf(animeSkipOpening), mal(repository))
        }
    }

    @Test
    fun `an Anime-Skip show that fails does not hide the segments of the next show`() = runBlocking {
        val repository = repository()
        introDbWithoutSegments()
        animeSkipOpening()
        val answer = routes.getValue(EPISODES)
        routes[SHOWS] = { json("""{"data":{"findShowsByExternalId":[{"id":"s1"},{"id":"s2"}]}}""") }
        routes[EPISODES] = { if (sent(EPISODES) == 1) timeout() else answer() }

        assertEquals(listOf(animeSkipOpening), mal(repository))
        assertTrue(EPISODES in repository.run(mal).second)
    }

    @Test
    fun `a failed Simkl id request is sent again and its providers are asked`() = runBlocking {
        for (route in listOf(REDIRECT, DETAILS)) for (failure in listOf(::timeout, { status(500) }, { status(429) })) {
            for ((name, lookup) in episodeLookups) {
                val repository = repository()
                resetRoutes()
                introDbWithoutSegments()
                animeSkipOpening()
                routes[route] = failure
                val first = repository.run(lookup).second
                assertTrue("$route $name", SHOWS !in first)

                resetRoutes()
                introDbWithoutSegments()
                animeSkipOpening()
                val (result, asked) = repository.run(lookup)
                assertTrue("$route $name", asked.containsAll(listOf(route, ANISKIP, SHOWS, EPISODES)))
                assertEquals("$route $name", listOf(animeSkipOpening), result)
            }
        }
    }

    @Test
    fun `a failed Simkl id request for a movie is sent again`() = runBlocking {
        val repository = repository()
        routes[REDIRECT] = { status(500) }
        assertEquals(emptyList<SkipInterval>(), repository.getMovieSkipIntervals("mal:21"))
        resetRoutes()
        assertEquals(listOf(credits), repository.getMovieSkipIntervals("mal:21"))
    }

    @Test
    fun `a failed Simkl season request is sent again and the season's own id is used`() = runBlocking {
        for (route in listOf(SEASONS, SIBLING)) for (failure in listOf(::timeout, { status(500) })) {
            val repository = repository()
            resetRoutes()
            routes[route] = failure
            repository.getSkipIntervals("tt0388629", 2, 1)

            resetRoutes()
            aniSkipPaths.clear()
            val asked = repository.run { it.getSkipIntervals("tt0388629", 2, 1) }.second
            assertTrue(route, route in asked)
            assertEquals(route, listOf("/skip-times/22/7"), aniSkipPaths.toList())
        }
    }

    @Test
    fun `a failed Simkl episode mapping request is sent again`() = runBlocking {
        for (failure in listOf(::timeout, { status(500) })) {
            val repository = repository()
            resetRoutes()
            routes[MAPPING] = failure
            repository.getSkipIntervals("tt0388629", 2, 1)

            resetRoutes()
            aniSkipPaths.clear()
            repository.getSkipIntervals("tt0388629", 2, 1)
            assertEquals(listOf("/skip-times/22/7"), aniSkipPaths.toList())

            for (lookup in listOf(mal, kitsu)) {
                val other = repository()
                routes[MAPPING] = failure
                assertTrue(INTRODB !in other.run(lookup).second)
                resetRoutes()
                assertEquals(intro, lookup(other).first())
            }
        }
    }

    @Test
    fun `a fully answered title is served from the cache`() = runBlocking {
        for ((name, lookup) in episodeLookups + ("movie" to movie)) for (withSegments in listOf(true, false)) {
            val repository = repository()
            resetRoutes()
            if (!withSegments) introDbWithoutSegments()
            val (first, asked) = repository.run(lookup)
            assertEquals(name, withSegments, first.isNotEmpty())
            assertTrue(name, asked.isNotEmpty())
            assertEquals(name, first to emptyList<String>(), repository.run(lookup))
        }
    }

    @Test
    fun `an id Simkl does not know is an answer`() = runBlocking {
        val answers = listOf(
            { status(404) },
            { status(200) },
            { status(302) },
            { status(302).setHeader("Location", "https://simkl.com/") }
        )
        val malMovie: suspend (SkipIntroRepository) -> List<SkipInterval> = { it.getMovieSkipIntervals("mal:21") }
        for (answer in answers) for ((name, lookup) in episodeLookups + ("movie" to malMovie)) {
            val repository = repository()
            routes[REDIRECT] = answer
            val (first, asked) = repository.run(lookup)
            assertTrue(name, REDIRECT in asked)
            assertEquals(name, first to emptyList<String>(), repository.run(lookup))
        }
    }

    @Test
    fun `a 404 counts as no segments`() = runBlocking {
        routes[INTRODB] = { status(404) }
        routes[ANISKIP] = { status(404) }
        for ((name, lookup) in episodeLookups + ("movie" to movie)) {
            val repository = repository()
            assertTrue(name, INTRODB in repository.run(lookup).second)
            assertEquals(name, emptyList<SkipInterval>() to emptyList<String>(), repository.run(lookup))
        }
    }

    @Test
    fun `a provider that is off or not configured does not prevent caching`() = runBlocking {
        aniSkipOpening()
        for ((name, lookup) in episodeLookups) {
            animeSkipEnabled.value = false
            val withoutAnimeSkip = repository()
            val (first, asked) = withoutAnimeSkip.run(lookup)
            assertTrue(name, ANISKIP in asked && SHOWS !in asked)
            assertEquals(name, first to emptyList<String>(), withoutAnimeSkip.run(lookup))

            animeSkipEnabled.value = true
            val withoutIntroDb = repository(introDbConfigured = false)
            val (result, sent) = withoutIntroDb.run(lookup)
            assertEquals(name, listOf(opening), result)
            assertTrue(name, INTRODB !in sent)
            assertEquals(name, listOf(opening) to emptyList<String>(), withoutIntroDb.run(lookup))
        }
    }

    @Test
    fun `a cancelled lookup caches nothing`() = runBlocking {
        val cases = listOf(INTRODB, ANISKIP, SHOWS, EPISODES, REDIRECT, DETAILS, MAPPING)
            .flatMap { route -> episodeLookups.map { (name, lookup) -> Triple(route, name, lookup) } } +
            Triple(INTRODB, "movie", movie)
        for ((route, name, lookup) in cases) {
            val label = "$route $name"
            val repository = repository()
            resetRoutes()
            animeSkipOpening()
            val running = CountDownLatch(1)
            val release = CountDownLatch(1)
            val answer = routes.getValue(route)
            routes[route] = {
                running.countDown()
                release.await(5, TimeUnit.SECONDS)
                answer()
            }
            val job = async(Dispatchers.IO) { lookup(repository) }
            assertTrue(label, running.await(5, TimeUnit.SECONDS))
            job.cancel()
            release.countDown()
            job.join()

            routes[route] = answer
            val (result, asked) = repository.run(lookup)
            assertTrue(label, route in asked)
            assertTrue(label, result.isNotEmpty())
        }
    }

    private companion object {
        const val TIMEOUT_HEADER = "X-Test-Timeout"
        const val INTRODB = "introdb"
        const val ANISKIP = "aniskip"
        const val SHOWS = "animeskip shows"
        const val EPISODES = "animeskip episodes"
        const val REDIRECT = "simkl redirect"
        const val DETAILS = "simkl details"
        const val SEASONS = "simkl seasons"
        const val SIBLING = "simkl sibling"
        const val MAPPING = "simkl mapping"
    }
}
