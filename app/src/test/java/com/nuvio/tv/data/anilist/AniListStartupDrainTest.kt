package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.profile.ProfileManager
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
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
class AniListStartupDrainTest {
    private val ready = MutableStateFlow(false)
    private val active = MutableStateFlow(1)
    private val profileManager = mockk<ProfileManager> {
        every { activeProfileReady } returns ready
        every { activeProfileId } returns active
    }

    private val auth = FakeAniListAuth(active).apply { connect(1) }
    private val api = FakeAniListApi().apply {
        anime(5114L, status = AniListStatus.CURRENT, progress = 2)
        anime(21L, mediaId = 21L, episodes = null, status = AniListStatus.CURRENT, progress = 1000)
    }
    private val stores = InMemoryQueueStores()

    private fun TestScope.realQueue() =
        DefaultAniListWriteQueue(api, auth, stores.storage(), active, backgroundScope, warn = {})

    /** Two watches that fail to send, so both sit in profile 1's queue. */
    private suspend fun DefaultAniListWriteQueue.queueTwoWrites() {
        api.saveFailures += AniListApiException.Network(IOException("offline"))
        submit(1, "mal:5114", AniListWriteEvent.Watched(3))
        api.saveFailures += AniListApiException.Network(IOException("offline"))
        submit(1, "mal:21", AniListWriteEvent.Watched(1001))
    }

    @Test
    fun `app start drains the ready active profile's queue exactly once`() = runTest(UnconfinedTestDispatcher()) {
        val queue = mockk<AniListWriteQueue>(relaxed = true)
        ready.value = true
        val drain = AniListStartupDrain(queue, profileManager)

        drain.start(backgroundScope)
        // A second call in the same process start does not drain again.
        drain.start(backgroundScope)

        coVerify(exactly = 1) { queue.drain(1) }
        coVerify(exactly = 1) { queue.drain(any()) }
    }

    @Test
    fun `the drain waits for the active profile and runs against it, not an earlier id`() =
        runTest(UnconfinedTestDispatcher()) {
            val queue = mockk<AniListWriteQueue>(relaxed = true)
            AniListStartupDrain(queue, profileManager).start(backgroundScope)

            coVerify(exactly = 0) { queue.drain(any()) }

            // The stored active profile loads as 2 before it is marked ready.
            active.value = 2
            coVerify(exactly = 0) { queue.drain(any()) }
            ready.value = true

            coVerify(exactly = 1) { queue.drain(2) }
            coVerify(exactly = 0) { queue.drain(1) }
        }

    @Test
    fun `the queue drains at startup with only the write queue and the profile manager`() =
        runTest(UnconfinedTestDispatcher()) {
            val queue = realQueue()
            queue.queueTwoWrites()
            assertEquals(2, queue.pendingCount.first())
            assertEquals(emptyList<SavedEntry>(), api.saves)

            ready.value = true
            AniListStartupDrain(queue, profileManager).start(backgroundScope)

            assertEquals(0, queue.pendingCount.first())
            assertEquals(
                listOf(
                    SavedEntry("token-1-100", 51140L, 3, AniListStatus.CURRENT),
                    SavedEntry("token-1-100", 21L, 1001, AniListStatus.CURRENT)
                ),
                api.saves
            )
        }

    @Test
    fun `a profile that needs reconnection keeps its queued writes after the startup drain`() =
        runTest(UnconfinedTestDispatcher()) {
            val queue = realQueue()
            queue.queueTwoWrites()
            auth.markNeedsReconnection(1)
            val requests = api.requestCount

            ready.value = true
            AniListStartupDrain(queue, profileManager).start(backgroundScope)

            assertEquals(2, queue.pendingCount.first())
            assertEquals(requests, api.requestCount)
            assertEquals(emptyList<SavedEntry>(), api.saves)
        }
}
