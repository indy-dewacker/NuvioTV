package com.nuvio.tv.data.anilist

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class OkHttpAniListApiTest {
    private val server = MockWebServer()
    private val api = OkHttpAniListApi(OkHttpClient(), server.url("/").toString())

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun `animeListCollection posts one bearer request and maps entries`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"data":{"MediaListCollection":{"lists":[
                  {"entries":[{"media":{"id":5114,"idMal":5114,"episodes":64,"format":"TV"},"status":"CURRENT","progress":12,"updatedAt":1700000000}]},
                  {"entries":[{"media":{"id":5114,"idMal":5114,"episodes":64,"format":"TV"},"status":"CURRENT","progress":12,"updatedAt":1700000000}]}
                ]}}}"""
            )
        )

        val entries = api.animeListCollection("tok", userId = 42L)

        assertEquals(
            listOf(
                AniListEntry(
                    mediaId = 5114,
                    idMal = 5114,
                    status = AniListStatus.CURRENT,
                    progress = 12,
                    episodes = 64,
                    format = "TV",
                    updatedAtEpochSec = 1700000000L
                )
            ),
            entries
        )
        assertEquals(1, server.requestCount)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("Bearer tok", request.getHeader("Authorization"))
        val body = request.jsonBody()
        assertTrue(body.query().contains("MediaListCollection(userId: \$userId, type: ANIME)"))
        assertEquals(42L, body.variable("userId").content.toLong())
    }

    @Test
    fun `mediaWithListEntry by MAL id queries idMal and returns a null entry when none exists`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"data":{"Media":{"id":5114,"idMal":5114,"episodes":64,"format":"TV","mediaListEntry":null}}}"""
            )
        )

        val media = api.mediaWithListEntry("tok", AniListMediaKey.Mal(5114))

        assertEquals(AniListMedia(id = 5114, idMal = 5114, episodes = 64, format = "TV", listEntry = null), media)
        val body = server.takeRequest().jsonBody()
        assertTrue(body.query().contains("Media(idMal: \$idMal"))
        assertEquals("5114", body.variable("idMal").content)
    }

    @Test
    fun `mediaWithListEntry maps the viewer's entry`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"data":{"Media":{"id":21,"idMal":21,"episodes":null,"format":"TV",
                   "mediaListEntry":{"status":"PAUSED","progress":1000,"updatedAt":5}}}}"""
            )
        )

        val media = api.mediaWithListEntry("tok", AniListMediaKey.AniList(21))

        assertEquals(
            AniListEntry(21, 21, AniListStatus.PAUSED, 1000, null, "TV", 5L),
            media?.listEntry
        )
        val body = server.takeRequest().jsonBody()
        assertTrue(body.query().contains("Media(id: \$id"))
        assertEquals("21", body.variable("id").content)
    }

    @Test
    fun `mediaWithListEntry asks for and maps the score and the completion date`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"data":{"Media":{"id":21,"idMal":21,"episodes":12,"format":"TV",
                   "mediaListEntry":{"status":"COMPLETED","progress":12,"score":7.5,"completedAt":{"year":2025}}}}}"""
            )
        )
        server.enqueue(
            MockResponse().setBody(
                """{"data":{"Media":{"id":21,"idMal":21,"episodes":12,"format":"TV",
                   "mediaListEntry":{"status":"PLANNING","progress":0,"score":0,"completedAt":{"year":null}}}}}"""
            )
        )

        val scored = api.mediaWithListEntry("tok", AniListMediaKey.Mal(21))?.listEntry
        val bare = api.mediaWithListEntry("tok", AniListMediaKey.Mal(21))?.listEntry

        assertEquals(true to true, scored?.hasScore to scored?.hasCompletionDate)
        assertEquals(false to false, bare?.hasScore to bare?.hasCompletionDate)
        assertTrue(server.takeRequest().jsonBody().query().contains("score startedAt { year } completedAt { year }"))
    }

    @Test
    fun `mediaWithListEntry returns null when AniList answers Not Found`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(404).setBody(
                """{"errors":[{"message":"Not Found.","status":404}],"data":{"Media":null}}"""
            )
        )

        assertNull(api.mediaWithListEntry("tok", AniListMediaKey.Mal(999999)))
    }

    @Test
    fun `saveEntry sends SaveMediaListEntry and returns the saved entry`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"data":{"SaveMediaListEntry":{"status":"CURRENT","progress":13,"updatedAt":1700000100,
                   "media":{"id":5114,"idMal":5114,"episodes":64,"format":"TV"}}}}"""
            )
        )

        val saved = api.saveEntry("tok", mediaId = 5114, progress = 13, status = AniListStatus.CURRENT)

        assertEquals(AniListEntry(5114, 5114, AniListStatus.CURRENT, 13, 64, "TV", 1700000100L), saved)
        val body = server.takeRequest().jsonBody()
        assertTrue(body.query().contains("SaveMediaListEntry(mediaId: \$mediaId, progress: \$progress, status: \$status, startedAt: \$startedAt, repeat: \$repeat)"))
        assertEquals("5114", body.variable("mediaId").content)
        assertEquals("13", body.variable("progress").content)
        assertEquals("CURRENT", body.variable("status").content)
        assertTrue("repeat" !in body.getValue("variables").jsonObject)
    }

    @Test
    fun `saveEntry sends the rewatch count and the entry's count is read back`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"data":{"SaveMediaListEntry":{"status":"COMPLETED","progress":12,"repeat":2,
                   "media":{"id":21,"idMal":21,"episodes":12,"format":"TV"}}}}"""
            )
        )

        val saved = api.saveEntry("tok", mediaId = 21, progress = 12, status = AniListStatus.COMPLETED, repeat = 2)

        assertEquals(2, saved.repeat)
        val body = server.takeRequest().jsonBody()
        assertEquals("2", body.variable("repeat").content)
        assertTrue(body.query().contains("completedAt { year } repeat"))
    }

    @Test
    fun `saveEntry sends the start date and deleteEntry the entry id`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"data":{"SaveMediaListEntry":{"id":9,"status":"COMPLETED","progress":64,"updatedAt":1,
                   "startedAt":{"year":2026},"media":{"id":5114,"idMal":5114,"episodes":64,"format":"TV"}}}}"""
            )
        )
        val saved = api.saveEntry("tok", 5114, 64, AniListStatus.COMPLETED, AniListDate(2026, 12, 13))
        assertEquals(9L, saved.listEntryId)
        assertTrue(saved.hasStartDate)
        val save = server.takeRequest().jsonBody()
        val start = save.getValue("variables").jsonObject.getValue("startedAt").jsonObject
        assertEquals(listOf("2026", "12", "13"), listOf("year", "month", "day").map { start.getValue(it).jsonPrimitive.content })

        server.enqueue(MockResponse().setBody("""{"data":{"DeleteMediaListEntry":{"deleted":true}}}"""))
        api.deleteEntry("tok", 9)
        val delete = server.takeRequest().jsonBody()
        assertTrue(delete.query().contains("DeleteMediaListEntry(id: \$id)"))
        assertEquals("9", delete.variable("id").content)
    }

    @Test
    fun `airingSchedule maps list state, upcoming episodes and the first episode air time`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"data":{"MediaListCollection":{"lists":[{"entries":[
                  {"status":"CURRENT","progress":2,"media":{"id":1,"idMal":10,"format":"TV",
                    "title":{"romaji":"Romaji","english":"English"},
                    "coverImage":{"extraLarge":"c"},"bannerImage":"b",
                    "firstAiring":{"nodes":[{"episode":1,"airingAt":1700000000}]},
                    "airingSchedule":{"nodes":[{"episode":3,"airingAt":1800000000}]}}},
                  {"status":"PLANNING","progress":0,"media":{"id":2,"idMal":null,"title":{"romaji":"Soon"},
                    "airingSchedule":{"nodes":[{"episode":1,"airingAt":1800000000}]}}},
                  {"status":"PLANNING","media":{"id":3,"title":{"romaji":"Unknown"},
                    "firstAiring":{"nodes":[{"episode":14,"airingAt":1700000000}]},"airingSchedule":{"nodes":[]}}}
                ]}]}}}"""
            )
        )

        val shows = api.airingSchedule("tok", userId = 42L)

        assertEquals(
            listOf(
                AniListAiringShow(
                    id = 1, idMal = 10, title = "English", poster = "c", banner = "b",
                    episodes = listOf(AniListAiringEpisode(3, 1800000000L)),
                    status = AniListStatus.CURRENT, progress = 2, format = "TV",
                    firstEpisodeAiringAtEpochSec = 1700000000L
                ),
                AniListAiringShow(
                    id = 2, idMal = null, title = "Soon", poster = null, banner = null,
                    episodes = listOf(AniListAiringEpisode(1, 1800000000L)),
                    status = AniListStatus.PLANNING, firstEpisodeAiringAtEpochSec = 1800000000L
                ),
                AniListAiringShow(
                    id = 3, idMal = null, title = "Unknown", poster = null, banner = null,
                    episodes = emptyList(), status = AniListStatus.PLANNING
                )
            ),
            shows
        )
        val query = Json.parseToJsonElement(server.takeRequest().body.readUtf8())
            .jsonObject["query"]!!.jsonPrimitive.content
        assertTrue(query.contains("status_in: [CURRENT, PLANNING]"))
    }

    @Test
    fun `viewer maps id and name`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"data":{"Viewer":{"id":42,"name":"neo"}}}"""))

        assertEquals(AniListViewer(42, "neo"), api.viewer("tok"))
    }

    @Test
    fun `HTTP 401 throws Unauthorized`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"errors":[{"message":"Unauthorized."}]}"""))

        val error = captureFailure { api.viewer("tok") }

        assertTrue(error is AniListApiException.Unauthorized)
    }

    @Test
    fun `HTTP 400 with Invalid token throws Unauthorized`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(400).setBody(
                """{"errors":[{"message":"Invalid token","status":400}],"data":null}"""
            )
        )

        val error = captureFailure { api.animeListCollection("tok", 1L) }

        assertTrue(error is AniListApiException.Unauthorized)
    }

    @Test
    fun `HTTP 429 throws RateLimited with Retry-After seconds`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "30").setBody("{}"))

        val error = captureFailure { api.viewer("tok") }

        assertEquals(30L, (error as AniListApiException.RateLimited).retryAfterSeconds)
    }

    @Test
    fun `HTTP 5xx throws Server with the code`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setResponseCode(599))

        assertEquals(500, (captureFailure { api.viewer("tok") } as AniListApiException.Server).httpCode)
        assertEquals(599, (captureFailure { api.viewer("tok") } as AniListApiException.Server).httpCode)
    }

    @Test
    fun `IOException throws Network`() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

        val error = captureFailure { api.viewer("tok") }

        assertTrue(error is AniListApiException.Network)
        assertNotNull(error.cause)
    }

    @Test
    fun `other GraphQL errors throw Invalid`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(400).setBody("""{"errors":[{"message":"Validation error"}],"data":null}""")
        )

        val error = captureFailure { api.saveEntry("tok", 1, 1, AniListStatus.CURRENT) }

        assertTrue(error is AniListApiException.Invalid)
        assertEquals("Validation error", error.message)
    }

    @Test
    fun `only an AniList error answer is a definitive rejection`() = runBlocking {
        val errors = """{"errors":[{"message":"Validation error"}],"data":null}"""
        val answers = listOf(
            MockResponse().setResponseCode(400).setBody(errors),
            MockResponse().setResponseCode(404).setBody(errors),
            MockResponse().setResponseCode(200).setBody(errors),
            MockResponse().setResponseCode(403).setBody(errors),
            MockResponse().setResponseCode(200).setBody("<html>Sign in</html>"),
            MockResponse().setResponseCode(404).setBody("<html>Not here</html>"),
            MockResponse().setResponseCode(200).setBody("""{"data":{"SaveMediaListEntry":null}}"""),
            MockResponse().setResponseCode(200).setBody("""{"data":{"DeleteMediaListEntry":{"deleted":false}}}""")
        )

        val definitive = answers.mapIndexed { index, answer ->
            server.enqueue(answer)
            val error = captureFailure {
                if (index == answers.lastIndex) api.deleteEntry("tok", 9)
                else api.saveEntry("tok", 1, 1, AniListStatus.CURRENT)
            }
            (error as AniListApiException.Invalid).definitive
        }

        assertEquals(listOf(true, true, true, false, false, false, false, true), definitive)
    }

    private suspend fun captureFailure(block: suspend () -> Any?): Throwable {
        try {
            block()
        } catch (error: Throwable) {
            return error
        }
        fail("expected a failure")
        throw AssertionError()
    }

    private fun okhttp3.mockwebserver.RecordedRequest.jsonBody(): JsonObject =
        Json.parseToJsonElement(body.readUtf8()).jsonObject

    private fun JsonObject.query(): String = getValue("query").jsonPrimitive.content

    private fun JsonObject.variable(name: String): JsonPrimitive =
        getValue("variables").jsonObject.getValue(name).jsonPrimitive
}
