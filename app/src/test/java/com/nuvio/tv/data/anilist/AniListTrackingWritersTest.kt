package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.TrackingEpisode
import com.nuvio.tv.core.tracking.TrackingExternalIds
import com.nuvio.tv.core.tracking.TrackingHistoryItem
import com.nuvio.tv.core.tracking.TrackingMediaKind
import com.nuvio.tv.core.tracking.TrackingMediaReference
import com.nuvio.tv.core.tracking.TrackingScrobbleAction
import com.nuvio.tv.core.tracking.TrackingScrobbleEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AniListTrackingWritersTest {
    private val active = MutableStateFlow(1)
    private val auth = FakeAniListAuth(active).apply { connect(1) }
    private val api = FakeAniListApi()
    private val stores = InMemoryQueueStores()
    private val warnings = mutableListOf<String>()

    private fun TestScope.queue() =
        DefaultAniListWriteQueue(api, auth, stores.storage(), active, backgroundScope, warn = { warnings += it })

    private fun TestScope.writer() = AniListTrackingHistoryWriter(queue())

    private fun episode(mal: Long, number: Int) = TrackingMediaReference(
        kind = TrackingMediaKind.ANIME,
        ids = TrackingExternalIds(mal = mal),
        episode = TrackingEpisode(season = 1, number = number)
    )

    private fun whole(mal: Long, kind: TrackingMediaKind = TrackingMediaKind.ANIME) =
        TrackingMediaReference(kind = kind, ids = TrackingExternalIds(mal = mal))

    private suspend fun AniListTrackingHistoryWriter.watch(media: TrackingMediaReference) =
        addToHistory(1, listOf(TrackingHistoryItem(media)))

    private fun saved(progress: Int, status: AniListStatus, mediaId: Long = 51140L) =
        SavedEntry("token-1-100", mediaId, progress, status)

    @Test
    fun `episode 13 after progress 12 of 64 moves the entry to 13`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(5114L, status = AniListStatus.CURRENT, progress = 12)

        writer().watch(episode(5114L, 13))

        assertEquals(listOf(AniListMediaKey.Mal(5114L)), api.lookups)
        assertEquals(listOf(saved(13, AniListStatus.CURRENT)), api.saves)
    }

    @Test
    fun `episode 5 after progress 12 writes nothing`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(5114L, status = AniListStatus.CURRENT, progress = 12)

        writer().watch(episode(5114L, 5))

        assertEquals(emptyList<SavedEntry>(), api.saves)
        assertEquals(0, queue().pendingCount.first())
    }

    @Test
    fun `episode 3 of an anime not on the list creates the entry`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(5114L)

        writer().watch(episode(5114L, 3))

        assertEquals(listOf(saved(3, AniListStatus.CURRENT)), api.saves)
    }

    @Test
    fun `episode 64 of 64 completes the entry`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(5114L, status = AniListStatus.CURRENT, progress = 63)

        writer().watch(episode(5114L, 64))

        assertEquals(listOf(saved(64, AniListStatus.COMPLETED)), api.saves)
    }

    @Test
    fun `episode 4 resumes a planning, paused or dropped entry`() = runTest(UnconfinedTestDispatcher()) {
        for (status in listOf(AniListStatus.PLANNING, AniListStatus.PAUSED, AniListStatus.DROPPED)) {
            api.saves.clear()
            api.anime(5114L, status = status, progress = 0)

            writer().watch(episode(5114L, 4))

            assertEquals(status.name, listOf(saved(4, AniListStatus.CURRENT)), api.saves)
        }
    }

    @Test
    fun `an anime movie not on the list is written completed`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(2236L, mediaId = 2236L, episodes = 1, format = "MOVIE")

        writer().watch(whole(2236L))

        assertEquals(listOf(saved(1, AniListStatus.COMPLETED, mediaId = 2236L)), api.saves)
    }

    @Test
    fun `a watch of a completed entry writes nothing`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(5114L, status = AniListStatus.COMPLETED, progress = 64)

        writer().watch(episode(5114L, 13))

        assertEquals(1, api.lookups.size)
        assertEquals(emptyList<SavedEntry>(), api.saves)
    }

    @Test
    fun `marking the season of a rewatch completes it and counts it once`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(5114L, episodes = 12, status = AniListStatus.REPEATING, progress = 0)

        writer().addToHistory(1, (1..12).map { TrackingHistoryItem(episode(5114L, it)) })

        assertEquals(listOf(saved(12, AniListStatus.COMPLETED)), api.saves)
        assertEquals(listOf<Int?>(1), api.repeats)
    }

    @Test
    fun `an unmark of episode 8 rolls back to 7, also from completed`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(5114L, status = AniListStatus.CURRENT, progress = 12)
        writer().removeFromHistory(1, listOf(episode(5114L, 8)))

        api.anime(5114L, status = AniListStatus.COMPLETED, progress = 64)
        writer().removeFromHistory(1, listOf(episode(5114L, 8)))

        assertEquals(listOf(saved(7, AniListStatus.CURRENT), saved(7, AniListStatus.CURRENT)), api.saves)
    }

    @Test
    fun `an unmark past the progress writes nothing`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(5114L, status = AniListStatus.CURRENT, progress = 12)

        writer().removeFromHistory(1, listOf(episode(5114L, 20)))

        assertEquals(emptyList<SavedEntry>(), api.saves)
    }

    @Test
    fun `a removal batch writes once, back to before its lowest episode`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(5114L, status = AniListStatus.CURRENT, progress = 12)

        writer().removeFromHistory(1, listOf(episode(5114L, 9), episode(5114L, 6), episode(5114L, 7)))

        assertEquals(1, api.lookups.size)
        assertEquals(listOf(saved(5, AniListStatus.CURRENT)), api.saves)
    }

    @Test
    fun `marking a whole series in one batch completes the entry with one write`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(11061L, episodes = 148, status = AniListStatus.PLANNING, progress = 0)

        writer().addToHistory(1, (1..148).map { TrackingHistoryItem(episode(11061L, it)) })

        assertEquals(listOf(AniListMediaKey.Mal(11061L)), api.lookups)
        assertEquals(listOf(saved(148, AniListStatus.COMPLETED, mediaId = 110610L)), api.saves)
    }

    @Test
    fun `marking part of a series in one batch moves the entry to its highest episode with one write`() =
        runTest(UnconfinedTestDispatcher()) {
            api.anime(5114L, status = AniListStatus.CURRENT, progress = 2)

            writer().addToHistory(1, listOf(13, 3, 7).map { TrackingHistoryItem(episode(5114L, it)) })

            assertEquals(listOf(AniListMediaKey.Mal(5114L)), api.lookups)
            assertEquals(listOf(saved(13, AniListStatus.CURRENT)), api.saves)
        }

    @Test
    fun `a batch over two entries writes once per entry`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(5114L, status = AniListStatus.CURRENT, progress = 0)
        api.anime(11061L, episodes = 148, status = AniListStatus.CURRENT, progress = 0)

        writer().addToHistory(
            1,
            listOf(episode(5114L, 1), episode(11061L, 1), episode(5114L, 2), episode(11061L, 2))
                .map { TrackingHistoryItem(it) }
        )

        assertEquals(
            listOf(saved(2, AniListStatus.CURRENT), saved(2, AniListStatus.CURRENT, mediaId = 110610L)),
            api.saves
        )
    }

    @Test
    fun `a batch cancelled during its first request has stored every entry`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(5114L, status = AniListStatus.CURRENT, progress = 0)
        api.afterLookup = { awaitCancellation() }
        val writer = writer()
        val caller = launch {
            writer.addToHistory(1, listOf(episode(5114L, 1), episode(11061L, 2)).map { TrackingHistoryItem(it) })
        }

        caller.cancelAndJoin()

        assertEquals(listOf("mal:5114", "mal:11061"), stores.storage().read(1).map { it.entryKey })
    }

    @Test
    fun `an unmark made while a batch is still sending is not undone by the batch`() =
        runTest(UnconfinedTestDispatcher()) {
            api.anime(5114L, status = AniListStatus.CURRENT, progress = 0)
            api.anime(11061L, episodes = 148, status = AniListStatus.CURRENT, progress = 5)
            val firstAnswer = CompletableDeferred<Unit>()
            api.afterLookup = { if (api.lookups.size == 1) firstAnswer.await() }
            val writer = writer()
            val batch = launch {
                writer.addToHistory(1, listOf(episode(5114L, 1), episode(11061L, 12)).map { TrackingHistoryItem(it) })
            }
            val unmark = launch { writer.removeFromHistory(1, listOf(episode(11061L, 3))) }

            firstAnswer.complete(Unit)
            batch.join()
            unmark.join()

            assertEquals(
                listOf(saved(1, AniListStatus.CURRENT), saved(2, AniListStatus.CURRENT, mediaId = 110610L)),
                api.saves
            )
            assertEquals(emptyList<AniListQueuedWrite>(), stores.storage().read(1))
        }

    @Test
    fun `an unmark without an episode deletes the entry in one write`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(5114L, status = AniListStatus.COMPLETED, progress = 64)

        writer().removeFromHistory(1, listOf(whole(5114L)))

        assertEquals(listOf(51141L), api.deletes)
        assertEquals(emptyList<SavedEntry>(), api.saves)
    }

    @Test
    fun `unmarking every episode deletes the entry`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(5114L, status = AniListStatus.COMPLETED, progress = 64)

        writer().removeFromHistory(1, (1..64).map { episode(5114L, it) })

        assertEquals(listOf(51141L), api.deletes)
        assertEquals(1, api.lookups.size)
    }

    @Test
    fun `a whole-series mark on an entry without a start date sends one`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(5114L, status = AniListStatus.CURRENT, progress = 2, hasStartDate = false)

        writer().addToHistory(1, (1..64).map { TrackingHistoryItem(episode(5114L, it)) })

        assertEquals(listOf(saved(64, AniListStatus.COMPLETED)), api.saves)
        assertEquals(1, api.startDates.size)
        assertEquals(true, api.startDates.single() != null)
    }

    @Test
    fun `an item without a mal or anilist id makes no request`() = runTest(UnconfinedTestDispatcher()) {
        val show = TrackingMediaReference(
            kind = TrackingMediaKind.SHOW,
            ids = TrackingExternalIds(imdb = "tt0000001", tmdb = 12L),
            episode = TrackingEpisode(1, 1)
        )

        val writer = writer()
        val added = writer.addToHistory(1, listOf(TrackingHistoryItem(show)))
        val removed = writer.removeFromHistory(1, listOf(show))

        assertEquals(0, api.requestCount)
        assertEquals(0, added.attemptedCount)
        assertEquals(0, removed.attemptedCount)
    }

    @Test
    fun `an anilist id is looked up by AniList id`() = runTest(UnconfinedTestDispatcher()) {
        val media = TrackingMediaReference(
            kind = TrackingMediaKind.ANIME,
            ids = TrackingExternalIds(anilist = 21L),
            episode = TrackingEpisode(1, 2)
        )
        api.media[AniListMediaKey.AniList(21L)] = AniListMedia(21L, null, 1000, "TV", null)

        writer().watch(media)

        assertEquals(listOf(AniListMediaKey.AniList(21L)), api.lookups)
        assertEquals(listOf(SavedEntry("token-1-100", 21L, 2, AniListStatus.CURRENT)), api.saves)
    }

    @Test
    fun `an unknown MAL id writes and queues nothing and logs a warning`() = runTest(UnconfinedTestDispatcher()) {
        val queue = queue()

        AniListTrackingHistoryWriter(queue).watch(episode(999_999L, 1))

        assertEquals(1, api.lookups.size)
        assertEquals(emptyList<SavedEntry>(), api.saves)
        assertEquals(0, queue.pendingCount.first())
        assertEquals(1, warnings.size)
        assertTrue(warnings.single().contains("mal:999999"))
    }

    private fun stop(percent: Double, contentEnd: Double? = null) =
        TrackingScrobbleEvent(episode(5114L, 13), progressPercent = percent, contentEndPercent = contentEnd)

    @Test
    fun `a stop counts as a watch only past the completion bar or the content end`() =
        runTest(UnconfinedTestDispatcher()) {
            api.anime(5114L, status = AniListStatus.CURRENT, progress = 12)
            val scrobbler = DefaultAniListScrobbler(queue(), active)

            scrobbler.scrobble(TrackingScrobbleAction.STOP, stop(60.0))
            assertEquals(0, api.requestCount)

            scrobbler.scrobble(TrackingScrobbleAction.STOP, stop(85.0))
            assertEquals(listOf(saved(13, AniListStatus.CURRENT)), api.saves)
        }

    @Test
    fun `a stop past a known content end counts as a watch`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(5114L, status = AniListStatus.CURRENT, progress = 12)

        DefaultAniListScrobbler(queue(), active).scrobble(TrackingScrobbleAction.STOP, stop(60.0, contentEnd = 58.0))

        assertEquals(listOf(saved(13, AniListStatus.CURRENT)), api.saves)
    }

    @Test
    fun `start and pause never write`() = runTest(UnconfinedTestDispatcher()) {
        api.anime(5114L, status = AniListStatus.CURRENT, progress = 12)
        val scrobbler = DefaultAniListScrobbler(queue(), active)

        for (percent in listOf(10.0, 85.0, 100.0)) {
            scrobbler.scrobble(TrackingScrobbleAction.START, stop(percent, contentEnd = 5.0))
            scrobbler.scrobble(TrackingScrobbleAction.PAUSE, stop(percent, contentEnd = 5.0))
        }

        assertEquals(0, api.requestCount)
        assertTrue(scrobbler.acceptsSessionlessScrobbles)
    }

    @Test
    fun `the scrobbler writes for the active profile`() = runTest(UnconfinedTestDispatcher()) {
        auth.connect(2, userId = 200L)
        active.value = 2
        api.anime(5114L, status = AniListStatus.CURRENT, progress = 12)

        DefaultAniListScrobbler(queue(), active).scrobble(TrackingScrobbleAction.STOP, stop(90.0))

        assertEquals(listOf(SavedEntry("token-2-200", 51140L, 13, AniListStatus.CURRENT)), api.saves)
    }
}
