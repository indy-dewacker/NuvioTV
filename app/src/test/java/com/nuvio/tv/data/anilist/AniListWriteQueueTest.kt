package com.nuvio.tv.data.anilist

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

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
            assertEquals(listOf(AniListQueuedWrite("mal:5114", 100L, AniListWriteEvent.Watched(3))), stores.storage().read(1))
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
