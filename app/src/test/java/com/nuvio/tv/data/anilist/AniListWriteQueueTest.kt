package com.nuvio.tv.data.anilist

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class AniListWriteQueueTest {
    private val active = MutableStateFlow(1)
    private val auth = FakeAniListAuth(active).apply { connect(1) }
    private val api = FakeAniListApi().apply {
        anime(5114L, status = AniListStatus.CURRENT, progress = 2)
        anime(21L, mediaId = 21L, episodes = null, status = AniListStatus.CURRENT, progress = 1000)
    }
    private val stores = InMemoryQueueStores()

    /** A new instance over the same stores is a restarted app. */
    private fun TestScope.queue() = DefaultAniListWriteQueue(api, auth, stores.storage(), active, backgroundScope, warn = {})

    private suspend fun DefaultAniListWriteQueue.watch(entryKey: String, episode: Int, profileId: Int = 1) =
        submit(profileId, entryKey, AniListWriteEvent.Watched(episode))

    private suspend fun DefaultAniListWriteQueue.queued(profileId: Int = 1) =
        stores.storage().read(profileId).map { it.entryKey to it.event }

    private fun network() = AniListApiException.Network(IOException("offline"))

    private fun saved(progress: Int, mediaId: Long = 51140L, token: String = "token-1-100") =
        SavedEntry(token, mediaId, progress, AniListStatus.CURRENT)

    @Test
    fun `a failed write is queued and survives a restart`() = runTest(UnconfinedTestDispatcher()) {
        for (failure in listOf(network(), AniListApiException.RateLimited(30L), AniListApiException.Server(503))) {
            stores.stores.clear()
            api.saveFailures += failure
            queue().watch("mal:5114", 3)

            assertEquals(failure::class.simpleName, 1, queue().pendingCount.first())
            assertEquals(listOf("mal:5114" to AniListWriteEvent.Watched(3)), queue().queued())
        }
    }

    @Test
    fun `the queue keeps the latest event per entry`() = runTest(UnconfinedTestDispatcher()) {
        val queue = queue()
        api.saveFailures += network()
        queue.watch("mal:5114", 3)
        api.saveFailures += network()
        queue.watch("mal:5114", 4)

        assertEquals(1, queue.pendingCount.first())
        assertEquals(listOf("mal:5114" to AniListWriteEvent.Watched(4)), queue.queued())

        api.lookupFailures += network()
        queue.watch("mal:21", 1001)

        assertEquals(2, queue.pendingCount.first())
    }

    @Test
    fun `a lower watch that AniList already covers keeps a queued higher watch`() = runTest(UnconfinedTestDispatcher()) {
        // AniList progress is 5; watching episode 6 fails and is queued.
        api.anime(5114L, status = AniListStatus.CURRENT, progress = 5)
        val queue = queue()
        api.saveFailures += network()
        queue.watch("mal:5114", 6)

        // A rewatch of episode 3 needs no write, so it is DONE at once.
        queue.watch("mal:5114", 3)

        assertEquals(listOf("mal:5114" to AniListWriteEvent.Watched(6)), queue.queued())
        queue.drain(1)
        assertEquals(listOf(saved(6)), api.saves)
    }

    @Test
    fun `a lower watch queued offline keeps a queued higher watch`() = runTest(UnconfinedTestDispatcher()) {
        val queue = queue()
        api.saveFailures += network()
        queue.watch("mal:5114", 6)
        api.saveFailures += network()
        queue.watch("mal:5114", 3)

        assertEquals(listOf("mal:5114" to AniListWriteEvent.Watched(6)), queue.queued())

        auth.markNeedsReconnection(1)
        queue.watch("mal:5114", 4)
        assertEquals(listOf("mal:5114" to AniListWriteEvent.Watched(6)), queue.queued())
    }

    @Test
    fun `an unmark supersedes a queued higher watch`() = runTest(UnconfinedTestDispatcher()) {
        val queue = queue()
        api.saveFailures += network()
        queue.watch("mal:5114", 6)
        api.saveFailures += network()
        queue.submit(1, "mal:5114", AniListWriteEvent.Unmarked(2))

        assertEquals(listOf("mal:5114" to AniListWriteEvent.Unmarked(2)), queue.queued())
    }

    @Test
    fun `a drain at app start writes the queued item and empties the queue`() = runTest(UnconfinedTestDispatcher()) {
        api.saveFailures += network()
        queue().watch("mal:5114", 3)

        val restarted = queue()
        restarted.drain(1)

        assertEquals(listOf(saved(3)), api.saves)
        assertEquals(0, restarted.pendingCount.first())
    }

    @Test
    fun `a drain cut short keeps what AniList has not confirmed`() = runTest(UnconfinedTestDispatcher()) {
        val queue = queue()
        api.saveFailures += network()
        queue.watch("mal:5114", 3)
        api.saveFailures += network()
        queue.watch("mal:21", 1001)
        api.saveFailures += network()

        queue.drain(1)

        // The first item failed again: nothing was sent, both items wait.
        assertEquals(emptyList<SavedEntry>(), api.saves)
        assertEquals(listOf("mal:5114", "mal:21"), queue.queued().map { it.first })

        queue().drain(1)
        assertEquals(listOf(saved(3), saved(1001, mediaId = 21L)), api.saves)
        assertEquals(0, queue.pendingCount.first())
    }

    @Test
    fun `an item is removed only after its save returns`() = runTest(UnconfinedTestDispatcher()) {
        api.saveFailures += network()
        queue().watch("mal:5114", 3)
        var queuedDuringSave = -1
        val queue = queue()
        api.afterLookup = { queuedDuringSave = stores.storage().read(1).size }

        queue.drain(1)

        assertEquals(1, queuedDuringSave)
        assertEquals(0, queue.pendingCount.first())
    }

    @Test
    fun `a rate limit stops the drain and keeps that item and every later one`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(30L, mediaId = 30L)
        val queue = queue()
        for (key in listOf("mal:30", "mal:5114", "mal:21")) {
            api.saveFailures += network()
            queue.watch(key, if (key == "mal:21") 1001 else 3)
        }
        val lookupsBefore = api.lookups.size
        // The second item's lookup is rate limited.
        api.afterLookup = {
            if (api.lookups.size == lookupsBefore + 2) throw AniListApiException.RateLimited(60L)
        }

        queue.drain(1)

        assertEquals(listOf(SavedEntry("token-1-100", 30L, 3, AniListStatus.CURRENT)), api.saves)
        assertEquals(lookupsBefore + 2, api.lookups.size)
        assertEquals(listOf("mal:5114", "mal:21"), queue.queued().map { it.first })
    }

    @Test
    fun `an unauthorized write marks the profile, queues the event and keeps the queue`() =
        runTest(UnconfinedTestDispatcher()) {
            val queue = queue()
            api.saveFailures += network()
            queue.watch("mal:21", 1001)
            api.saveFailures += AniListApiException.Unauthorized()

            queue.watch("mal:5114", 3)

            assertEquals(listOf(1), auth.markedNeedsReconnection)
            assertEquals(listOf("mal:21", "mal:5114"), queue.queued().map { it.first })
        }

    @Test
    fun `an unauthorized drain marks the profile and keeps the queue`() = runTest(UnconfinedTestDispatcher()) {
        api.saveFailures += network()
        queue().watch("mal:5114", 3)
        api.saveFailures += AniListApiException.Unauthorized()

        val queue = queue()
        queue.drain(1)

        assertEquals(listOf(1), auth.markedNeedsReconnection)
        assertEquals(1, queue.pendingCount.first())
    }

    @Test
    fun `a write whose account changes before the save is queued for its profile, not sent`() =
        runTest(UnconfinedTestDispatcher()) {
            auth.connect(2, userId = 200L)
            val queue = queue()
            // Profile 1 reconnects to another AniList user between the lookup and the save.
            api.afterLookup = { auth.connect(1, userId = 300L) }

            queue.watch("mal:5114", 3)

            assertEquals(emptyList<SavedEntry>(), api.saves)
            assertEquals(
                listOf(Triple("mal:5114", 100L, AniListWriteEvent.Watched(3))),
                stores.storage().read(1).map { Triple(it.entryKey, it.userId, it.event) }
            )
            assertEquals(emptyList<AniListQueuedWrite>(), stores.storage().read(2))
        }

    @Test
    fun `a write never goes out after its scope stopped being current`() = runTest(UnconfinedTestDispatcher()) {
        val queue = queue()
        var checks = 0
        // The token changes right before the second check, the one in front of the save.
        auth.beforeIsCurrent = { if (++checks == 2) auth.connect(1, userId = 100L, token = "rotated") }

        queue.watch("mal:5114", 3)

        assertEquals(emptyList<SavedEntry>(), api.saves)
        assertEquals(1, queue.pendingCount.first())
    }

    @Test
    fun `a manual disconnect empties that profile's queue only`() = runTest(UnconfinedTestDispatcher()) {
        auth.connect(2, userId = 200L)
        val queue = queue()
        api.saveFailures += network()
        queue.watch("mal:5114", 3, profileId = 1)
        api.saveFailures += network()
        queue.watch("mal:5114", 3, profileId = 2)

        auth.disconnect(1)

        assertEquals(0, stores.storage().read(1).size)
        assertEquals(1, stores.storage().read(2).size)
    }

    @Test
    fun `needs reconnection keeps the queue, queues new events offline and skips the startup drain`() =
        runTest(UnconfinedTestDispatcher()) {
            val queue = queue()
            api.saveFailures += network()
            queue.watch("mal:5114", 3)
            auth.markNeedsReconnection(1)
            val requests = api.requestCount

            assertEquals(1, queue.pendingCount.first())
            queue.watch("mal:21", 1001)
            queue().drain(1)

            assertEquals(requests, api.requestCount)
            assertEquals(2, queue.pendingCount.first())
        }

    @Test
    fun `reconnecting drains the queue at once`() = runTest(UnconfinedTestDispatcher()) {
        val queue = queue()
        auth.markNeedsReconnection(1)
        queue.watch("mal:5114", 3)
        queue.watch("mal:21", 1001)
        assertEquals(0, api.requestCount)

        auth.connect(1, userId = 100L, token = "token-new")

        assertEquals(
            listOf(saved(3, token = "token-new"), saved(1001, mediaId = 21L, token = "token-new")),
            api.saves
        )
        assertEquals(0, queue.pendingCount.first())
    }

    @Test
    fun `reconnecting to another AniList user drops the old account's items`() = runTest(UnconfinedTestDispatcher()) {
        val queue = queue()
        auth.markNeedsReconnection(1)
        queue.watch("mal:5114", 3)

        auth.connect(1, userId = 999L)

        assertEquals(emptyList<SavedEntry>(), api.saves)
        assertEquals(0, queue.pendingCount.first())
    }

    private fun MockWebServer.queueOverHttp(scope: TestScope) = DefaultAniListWriteQueue(
        OkHttpAniListApi(OkHttpClient(), url("/").toString()),
        auth, stores.storage(), active, scope.backgroundScope, warn = {}
    )

    @Test
    fun `a 403 or a non-JSON 200 while draining leaves every write queued`() = runTest(UnconfinedTestDispatcher()) {
        val disabled = MockResponse().setResponseCode(403)
            .setBody("""{"errors":[{"message":"The AniList API has been temporarily disabled.","status":403}],"data":null}""")
        val portal = MockResponse().setResponseCode(200).setBody("<html>Sign in to the network</html>")
        for (key in listOf("mal:5114", "mal:21")) {
            stores.storage().put(1, AniListQueuedWrite(key, 100L, AniListWriteEvent.Watched(1001)))
        }

        for (answer in listOf(disabled, portal)) {
            MockWebServer().use { server ->
                server.enqueue(answer)
                val queue = server.queueOverHttp(this)
                queue.drain(1)

                assertEquals(listOf("mal:5114", "mal:21"), queue.queued().map { it.first })
            }
        }
    }

    @Test
    fun `a write AniList definitively rejects is dropped and the drain goes on`() = runTest(UnconfinedTestDispatcher()) {
        val queue = queue()
        api.saveFailures += network()
        queue.watch("mal:5114", 3)
        api.saveFailures += network()
        queue.watch("mal:21", 1001)
        api.saveFailures += AniListApiException.Invalid("Validation error", definitive = true)

        queue.drain(1)

        assertEquals(listOf(saved(1001, mediaId = 21L)), api.saves)
        assertEquals(0, queue.pendingCount.first())
    }

    @Test
    fun `a caller cancelled during the request leaves the write queued for a later drain`() =
        runTest(UnconfinedTestDispatcher()) {
            val queue = queue()
            api.afterLookup = { awaitCancellation() }
            val caller = launch { queue.watch("mal:5114", 3) }
            assertEquals(1, api.lookups.size)

            caller.cancelAndJoin()

            assertEquals(listOf("mal:5114" to AniListWriteEvent.Watched(3)), queue.queued())
            api.afterLookup = {}
            queue.drain(1)
            assertEquals(listOf(saved(3)), api.saves)
            assertEquals(0, queue.pendingCount.first())
        }

    @Test
    fun `a caller cancelled while waiting its turn leaves the write queued`() = runTest(UnconfinedTestDispatcher()) {
        val queue = queue()
        api.afterLookup = { awaitCancellation() }
        val first = launch { queue.watch("mal:5114", 3) }
        val second = launch { queue.watch("mal:21", 1001) }

        second.cancelAndJoin()

        assertEquals(listOf("mal:5114", "mal:21"), queue.queued().map { it.first })
        first.cancelAndJoin()
    }

    @Test
    fun `an older write that succeeds keeps a newer one queued meanwhile`() = runTest(UnconfinedTestDispatcher()) {
        val queue = queue()
        val firstAnswer = CompletableDeferred<Unit>()
        api.afterLookup = { if (api.lookups.size == 1) firstAnswer.await() else awaitCancellation() }
        val older = launch { queue.watch("mal:5114", 3) }
        val newer = launch { queue.submit(1, "mal:5114", AniListWriteEvent.Unmarked(2)) }

        firstAnswer.complete(Unit)
        older.join()
        newer.cancelAndJoin()

        assertEquals(listOf(saved(3)), api.saves)
        assertEquals(listOf("mal:5114" to AniListWriteEvent.Unmarked(2)), queue.queued())
    }

    @Test
    fun `a success does not remove the same mark made again after an unmark`() = runTest(UnconfinedTestDispatcher()) {
        val queue = queue()
        val firstAnswer = CompletableDeferred<Unit>()
        api.afterLookup = { if (api.lookups.size == 1) firstAnswer.await() else awaitCancellation() }
        val first = launch { queue.watch("mal:5114", 3) }
        val unmark = launch { queue.submit(1, "mal:5114", AniListWriteEvent.Unmarked(2)) }
        val again = launch { queue.watch("mal:5114", 3) }

        firstAnswer.complete(Unit)
        first.join()
        again.cancelAndJoin()
        unmark.cancelAndJoin()

        assertEquals(
            listOf("mal:5114" to AniListWriteEvent.Unmarked(2), "mal:5114" to AniListWriteEvent.Watched(3)),
            queue.queued()
        )
    }

    @Test
    fun `a write replaced while an older one is being sent is not sent`() = runTest(UnconfinedTestDispatcher()) {
        val triggers = mapOf<String, suspend (DefaultAniListWriteQueue) -> Unit>(
            "drain" to { queue -> queue.drain(1) },
            "submit" to { queue -> queue.watch("mal:5114", 12) }
        )
        for ((name, trigger) in triggers) {
            stores.stores.clear()
            api.saves.clear()
            api.repeats.clear()
            api.anime(5114L, episodes = 12, status = AniListStatus.COMPLETED, progress = 12)
            val queue = queue()
            api.offline = true
            queue.pick(AniListStatus.REPEATING)
            queue.watch("mal:5114", 12)
            api.offline = false
            var unmark: Job? = null
            api.afterLookup = {
                if (unmark == null) unmark = launch { queue.submit(1, "mal:5114", AniListWriteEvent.Unmarked(12)) }
            }

            trigger(queue)
            unmark?.join()

            assertEquals(name, listOf(AniListStatus.REPEATING to 0), savedStates())
            assertEquals(name, listOf<Int?>(null), api.repeats)
            assertEquals(name, AniListStatus.REPEATING to 0, entry())
            assertEquals(name, 0, queue.pendingCount.first())
        }
    }

    private suspend fun DefaultAniListWriteQueue.pick(status: AniListStatus, entryKey: String = "mal:5114") =
        submit(1, entryKey, AniListWriteEvent.StatusSet(status))

    private suspend fun DefaultAniListWriteQueue.remove() = submit(1, "mal:5114", AniListWriteEvent.Removed)

    private fun entry() = api.media.getValue(AniListMediaKey.Mal(5114L)).listEntry?.let { it.status to it.progress }

    private fun watching(progress: Int, episodes: Int? = 12) =
        api.anime(5114L, episodes = episodes, status = AniListStatus.CURRENT, progress = progress)

    private fun savedStates() = api.saves.map { it.status to it.progress }

    @Test
    fun `offline, a status keeps the queued episode and lands after it`() = runTest(UnconfinedTestDispatcher()) {
        watching(5)
        val queue = queue()
        api.offline = true
        queue.watch("mal:5114", 6)
        queue.pick(AniListStatus.PAUSED)
        assertEquals(2, queue.pendingCount.first())

        api.offline = false
        queue.drain(1)

        assertEquals(AniListStatus.PAUSED to 6, entry())
        assertEquals(0, queue.pendingCount.first())
    }

    @Test
    fun `offline, completed then rewatching ends at rewatching from zero`() = runTest(UnconfinedTestDispatcher()) {
        watching(5)
        val queue = queue()
        api.offline = true
        queue.pick(AniListStatus.COMPLETED)
        queue.pick(AniListStatus.REPEATING)

        api.offline = false
        queue.drain(1)

        assertEquals(listOf(AniListStatus.COMPLETED to 12, AniListStatus.REPEATING to 0), savedStates())
        assertEquals(AniListStatus.REPEATING to 0, entry())
    }

    @Test
    fun `a rewatching write sent again after progress moved writes nothing`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(5114L, episodes = 12, status = AniListStatus.COMPLETED, progress = 12)
        val queue = queue()
        queue.pick(AniListStatus.REPEATING)
        api.anime(5114L, episodes = 12, status = AniListStatus.REPEATING, progress = 3)

        queue.pick(AniListStatus.REPEATING)

        assertEquals(listOf(AniListStatus.REPEATING to 0), savedStates())
        assertEquals(AniListStatus.REPEATING to 3, entry())
        assertEquals(0, queue.pendingCount.first())
    }

    @Test
    fun `a rewatch completion whose answer got lost is not counted again`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(5114L, episodes = 12, status = AniListStatus.REPEATING, progress = 11, repeat = 1)
        api.lostAnswers.add(network())
        val queue = queue()

        queue.watch("mal:5114", 12)
        queue.drain(1)

        assertEquals(listOf<Int?>(2), api.repeats)
        assertEquals(2, api.media.getValue(AniListMediaKey.Mal(5114L)).listEntry?.repeat)
        assertEquals(0, queue.pendingCount.first())
    }

    @Test
    fun `completed picked on a rewatch counts it once when picked again`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(5114L, episodes = 12, status = AniListStatus.REPEATING, progress = 3, repeat = 1)
        val queue = queue()

        queue.pick(AniListStatus.COMPLETED)
        queue.pick(AniListStatus.COMPLETED)

        assertEquals(AniListStatus.COMPLETED to 12, entry())
        assertEquals(2, api.media.getValue(AniListMediaKey.Mal(5114L)).listEntry?.repeat)
    }

    @Test
    fun `completed picked offline on a rewatch is counted once, also when its answer got lost`() =
        runTest(UnconfinedTestDispatcher()) {
            api.anime(5114L, episodes = 12, status = AniListStatus.REPEATING, progress = 3, repeat = 1)
            val queue = queue()
            api.offline = true
            queue.pick(AniListStatus.COMPLETED)
            assertEquals(1, queue.pendingCount.first())

            api.offline = false
            api.lostAnswers.add(network())
            queue.drain(1)
            queue.drain(1)

            assertEquals(AniListStatus.COMPLETED to 12, entry())
            assertEquals(2, api.media.getValue(AniListMediaKey.Mal(5114L)).listEntry?.repeat)
            assertEquals(0, queue.pendingCount.first())
        }

    @Test
    fun `offline, status, watch and status are sent in order`() = runTest(UnconfinedTestDispatcher()) {
        watching(5)
        val queue = queue()
        api.offline = true
        queue.pick(AniListStatus.PAUSED)
        queue.watch("mal:5114", 7)
        queue.pick(AniListStatus.DROPPED)

        api.offline = false
        queue.drain(1)

        assertEquals(
            listOf(AniListStatus.PAUSED to 5, AniListStatus.CURRENT to 7, AniListStatus.DROPPED to 7),
            savedStates()
        )
    }

    @Test
    fun `offline, the same status twice queues one write`() = runTest(UnconfinedTestDispatcher()) {
        val queue = queue()
        api.offline = true
        queue.pick(AniListStatus.PAUSED)
        queue.pick(AniListStatus.PAUSED)

        assertEquals(listOf("mal:5114" to AniListWriteEvent.StatusSet(AniListStatus.PAUSED)), queue.queued())
    }

    @Test
    fun `the same status picked again while connected sends the waiting one`() = runTest(UnconfinedTestDispatcher()) {
        val queue = queue()
        api.offline = true
        queue.pick(AniListStatus.PAUSED)
        api.offline = false

        queue.pick(AniListStatus.PAUSED)

        assertEquals(listOf(AniListStatus.PAUSED to 2), savedStates())
        assertEquals(0, queue.pendingCount.first())
    }

    @Test
    fun `offline, a removal drops what was queued and a later status starts fresh`() =
        runTest(UnconfinedTestDispatcher()) {
            watching(5)
            api.anime(21L, mediaId = 21L, episodes = null, status = AniListStatus.CURRENT, progress = 1000)
            val queue = queue()
            api.offline = true
            queue.watch("mal:21", 1001)
            queue.watch("mal:5114", 6)
            queue.remove()

            assertEquals(
                listOf("mal:21" to AniListWriteEvent.Watched(1001), "mal:5114" to AniListWriteEvent.Removed),
                queue.queued()
            )
            queue.pick(AniListStatus.PLANNING)
            api.offline = false
            queue.drain(1)

            assertEquals(listOf(51141L), api.deletes)
            assertEquals(listOf(AniListStatus.CURRENT to 1001, AniListStatus.PLANNING to 0), savedStates())
            assertEquals(AniListStatus.PLANNING to 0, entry())
        }

    @Test
    fun `removing a title that is not on the list sends nothing and leaves the queue`() =
        runTest(UnconfinedTestDispatcher()) {
            api.anime(5114L)
            val queue = queue()

            queue.remove()

            assertEquals(1, api.lookups.size)
            assertEquals(emptyList<Long>(), api.deletes)
            assertEquals(emptyList<SavedEntry>(), api.saves)
            assertEquals(0, queue.pendingCount.first())
        }

    @Test
    fun `a new write sends the older one for its entry first and leaves other entries`() =
        runTest(UnconfinedTestDispatcher()) {
            watching(5)
            val queue = queue()
            api.offline = true
            queue.watch("mal:21", 1001)
            queue.watch("mal:5114", 6)
            api.offline = false

            queue.pick(AniListStatus.PAUSED)

            assertEquals(listOf(AniListStatus.CURRENT to 6, AniListStatus.PAUSED to 6), savedStates())
            assertEquals(listOf("mal:21" to AniListWriteEvent.Watched(1001)), queue.queued())
        }

    @Test
    fun `a temporary error holds the later writes of the entry, also after a restart`() =
        runTest(UnconfinedTestDispatcher()) {
            watching(5)
            api.saveFailures += network()
            queue().watch("mal:5114", 6)
            api.saveFailures += AniListApiException.Server(503)

            val restarted = queue()
            restarted.pick(AniListStatus.PAUSED)

            assertEquals(emptyList<SavedEntry>(), api.saves)
            assertEquals(
                listOf(
                    "mal:5114" to AniListWriteEvent.Watched(6),
                    "mal:5114" to AniListWriteEvent.StatusSet(AniListStatus.PAUSED)
                ),
                restarted.queued()
            )
            queue().drain(1)
            assertEquals(listOf(AniListStatus.CURRENT to 6, AniListStatus.PAUSED to 6), savedStates())
        }

    @Test
    fun `a status picked on an expired login is sent after reconnecting`() = runTest(UnconfinedTestDispatcher()) {
        val queue = queue()
        auth.markNeedsReconnection(1)
        queue.pick(AniListStatus.DROPPED)
        assertEquals(1, queue.pendingCount.first())

        auth.connect(1)

        assertEquals(listOf(AniListStatus.DROPPED to 2), savedStates())
        assertEquals(0, queue.pendingCount.first())
    }

    @Test
    fun `a manual disconnect drops a picked status`() = runTest(UnconfinedTestDispatcher()) {
        val queue = queue()
        auth.markNeedsReconnection(1)
        queue.pick(AniListStatus.DROPPED)
        assertEquals(1, queue.pendingCount.first())

        auth.disconnect(1)

        assertEquals(0, queue.pendingCount.first())
    }

    @Test
    fun `pending writes are the active profile's, oldest first`() = runTest(UnconfinedTestDispatcher()) {
        auth.connect(2, userId = 200L)
        val queue = queue()
        api.offline = true
        queue.pick(AniListStatus.PAUSED)
        queue.watch("mal:21", 1001)

        assertEquals(
            listOf("mal:5114" to AniListWriteEvent.StatusSet(AniListStatus.PAUSED), "mal:21" to AniListWriteEvent.Watched(1001)),
            queue.pendingWrites.first().map { it.entryKey to it.event }
        )
        active.value = 2
        assertEquals(emptyList<AniListQueuedWrite>(), queue.pendingWrites.first())
    }

    @Test
    fun `a status write sends neither score nor dates`() = runTest(UnconfinedTestDispatcher()) {
        stores.storage().put(1, AniListQueuedWrite("mal:5114", 100L, AniListWriteEvent.StatusSet(AniListStatus.PAUSED), "a"))
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(
                """{"data":{"Media":{"id":7,"idMal":5114,"episodes":12,"format":"TV","mediaListEntry":""" +
                    """{"id":70,"status":"CURRENT","progress":5,"score":8,"startedAt":{"year":2025}}}}}"""
            ))
            server.enqueue(MockResponse().setBody(
                """{"data":{"SaveMediaListEntry":{"id":70,"status":"PAUSED","progress":5,""" +
                    """"media":{"id":7,"idMal":5114,"episodes":12,"format":"TV"}}}}"""
            ))
            val queue = server.queueOverHttp(this)

            queue.drain(1)

            server.takeRequest()
            val save = checkNotNull(server.takeRequest(5, TimeUnit.SECONDS)) { "no save was sent" }
            val variables = Json.parseToJsonElement(save.body.readUtf8())
                .jsonObject.getValue("variables")
            assertEquals(Json.parseToJsonElement("""{"mediaId":7,"progress":5,"status":"PAUSED"}"""), variables)
            assertEquals(emptyList<AniListQueuedWrite>(), stores.storage().read(1))
        }
    }

    @Test
    fun `pending count follows the active profile`() = runTest(UnconfinedTestDispatcher()) {
        auth.connect(2, userId = 200L)
        val queue = queue()
        api.saveFailures += network()
        queue.watch("mal:5114", 3, profileId = 1)

        assertEquals(1, queue.pendingCount.first())
        active.value = 2
        assertEquals(0, queue.pendingCount.first())
    }
}
