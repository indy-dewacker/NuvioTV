package com.nuvio.tv.data.anilist

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tracking.CardListStatus
import com.nuvio.tv.core.tracking.TrackingRefreshIntent
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.WatchProgressPreferences
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import com.nuvio.tv.domain.model.WatchProgress

@OptIn(ExperimentalCoroutinesApi::class)
class AniListBookmarkTest {
    private val stores = InMemoryQueueStores()

    @Test
    fun `a title that is not on the list has a state without a status`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)

        assertEquals(BookmarkState(null, removalLosesData = false), fixture.state("mal:52991"))
    }

    @Test
    fun `an id AniList cannot track has no state and ignores picks`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)

        fixture.bookmark.setStatus("tt0388629", CardListStatus.PLANNING, isMovie = false)
        fixture.bookmark.remove("kitsu:7442")

        assertNull(fixture.state("tt0388629"))
        assertNull(fixture.state("kitsu:7442"))
        assertEquals(emptyList(), fixture.queue.submitted)
    }

    @Test
    fun `a disconnected account has no state and an expired login keeps it`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)

        fixture.auth.markNeedsReconnection(1)
        assertEquals(BookmarkState(null, false), fixture.state("mal:52991"))

        fixture.auth.disconnect(1)
        assertNull(fixture.state("mal:52991"))
    }

    @Test
    fun `the bookmark is offered on AniList ids until the account is disconnected`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)
        val offered = mutableListOf<Boolean>()
        backgroundScope.launch { fixture.bookmark.offered("mal:5114").collect(offered::add) }

        assertEquals(true, fixture.bookmark.offered("anilist:154587").first())
        assertEquals(false, fixture.bookmark.offered("tt0903747").first())
        assertEquals(false, fixture.bookmark.offered("kitsu:7442").first())

        fixture.auth.markNeedsReconnection(1)
        assertEquals(listOf(true), offered)

        fixture.auth.disconnect(1)
        assertEquals(listOf(true, false), offered)
    }

    @Test
    fun `the bookmark is offered while the list is still being read`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)
        fixture.api.respond = { awaitCancellation() }

        assertEquals(true, fixture.bookmark.offered("mal:5114").first())
    }

    @Test
    fun `picking completed clears the positions of that title at once`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)
        fixture.savePositions()
        // AniList never answers: the positions must not wait for it.
        fixture.queue.answer = CompletableDeferred()

        fixture.bookmark.setStatus("mal:199", CardListStatus.COMPLETED, isMovie = true)
        assertEquals(setOf("mal:52991", "mal:5299"), fixture.stoppedTitles())

        fixture.bookmark.setStatus("mal:52991", CardListStatus.COMPLETED, isMovie = false)
        assertEquals(setOf("mal:5299"), fixture.stoppedTitles())
    }

    @Test
    fun `picking completed clears positions saved under the title's other id`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(AniListStatus.CURRENT, progress = 2)))
        fixture.load()
        fixture.positions.saveProgress(stopped("mal:52991", episode = 3))

        fixture.bookmark.setStatus("anilist:154587", CardListStatus.COMPLETED, isMovie = false)

        assertEquals(emptySet(), fixture.stoppedTitles())
    }

    @Test
    fun `picking completed clears the positions while the login has expired`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)
        fixture.savePositions()
        fixture.auth.markNeedsReconnection(1)

        fixture.bookmark.setStatus("mal:199", CardListStatus.COMPLETED, isMovie = true)

        assertEquals(setOf("mal:52991", "mal:5299"), fixture.stoppedTitles())
    }

    /** What takes the title out of the local Next Up seeds then (WatchProgressRepositoryLocalAniListReadsTest). */
    @Test
    fun `only a Completed pick counts the title as watched while the login has expired`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)
        fixture.auth.markNeedsReconnection(1)
        suspend fun watched() = fixture.provider.isWatched("mal:52991", null, null, null).first()

        fixture.bookmark.setStatus("mal:52991", CardListStatus.WATCHING, isMovie = false)
        assertEquals(false, watched())

        fixture.bookmark.setStatus("mal:52991", CardListStatus.COMPLETED, isMovie = false)
        assertEquals(true, watched())

        fixture.auth.disconnect(1)
        assertEquals(false, watched())
    }

    @Test
    fun `other statuses and a removal keep the positions`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)
        fixture.savePositions()

        (CardListStatus.entries - CardListStatus.COMPLETED).forEach { status ->
            fixture.bookmark.setStatus("mal:199", status, isMovie = true)
        }
        fixture.bookmark.remove("mal:199")

        assertEquals(400L, fixture.positions.getAllRawEntries()["mal:199"]?.position)
    }

    @Test
    fun `a pick is accepted while the login has expired`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)
        fixture.auth.markNeedsReconnection(1)

        fixture.bookmark.setStatus("mal:52991", CardListStatus.PAUSED, isMovie = false)

        assertEquals("mal:52991", fixture.queue.submitted.single().entryKey)
        assertEquals(CardListStatus.PAUSED, fixture.state("mal:52991")?.status)
    }

    @Test
    fun `an AniList id finds the entry stored under its MAL id`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(AniListStatus.PAUSED, progress = 3)))
        fixture.load()

        assertEquals(CardListStatus.PAUSED, fixture.state("anilist:154587")?.status)

        fixture.bookmark.setStatus("anilist:154587", CardListStatus.DROPPED, isMovie = false)

        assertEquals("mal:52991", fixture.queue.submitted.single().entryKey)
        assertEquals(CardListStatus.DROPPED, fixture.state("mal:52991")?.status)
    }

    @Test
    fun `a pick shows in the state and on the card before AniList answers`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)
        fixture.load()
        fixture.queue.answer = CompletableDeferred()

        fixture.bookmark.setStatus("mal:52991", CardListStatus.PLANNING, isMovie = false)

        assertEquals(CardListStatus.PLANNING, fixture.state("mal:52991")?.status)
        assertEquals(CardListStatus.PLANNING, fixture.badge("mal:52991"))
        assertEquals(
            AniListWriteEvent.StatusSet(AniListStatus.PLANNING),
            fixture.queue.submitted.single().event
        )
    }

    @Test
    fun `Completed fills the progress and Rewatching resets it`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(AniListStatus.CURRENT, progress = 5)))
        fixture.load()

        fixture.bookmark.setStatus("mal:52991", CardListStatus.COMPLETED, isMovie = false)
        assertEquals((1..12).map { 1 to it }.toSet(), fixture.watched("mal:52991"))

        fixture.bookmark.setStatus("mal:52991", CardListStatus.REWATCHING, isMovie = false)
        assertEquals(emptySet(), fixture.watched("mal:52991"))
        assertEquals(CardListStatus.REWATCHING, fixture.state("mal:52991")?.status)
    }

    @Test
    fun `other picks keep the progress`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(AniListStatus.CURRENT, progress = 5)))
        fixture.load()

        fixture.bookmark.setStatus("mal:52991", CardListStatus.PAUSED, isMovie = false)

        assertEquals((1..5).map { 1 to it }.toSet(), fixture.watched("mal:52991"))
    }

    @Test
    fun `a removal takes the status and the card badge away at once`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(AniListStatus.CURRENT, progress = 5)))
        fixture.load()
        assertEquals(CardListStatus.WATCHING, fixture.badge("mal:52991"))
        fixture.queue.answer = CompletableDeferred()

        fixture.bookmark.remove("mal:52991")

        assertEquals(BookmarkState(null, false), fixture.state("mal:52991"))
        assertNull(fixture.badge("mal:52991"))
        assertEquals(emptySet(), fixture.watched("mal:52991"))
        assertEquals(AniListWriteEvent.Removed, fixture.queue.submitted.single().event)
    }

    @Test
    fun `a removal also hides an episode watched just before`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(AniListStatus.CURRENT, progress = 5)))
        fixture.load()
        fixture.provider.applyOptimisticRemoval("mal:52991", 1, 4)

        fixture.bookmark.remove("mal:52991")

        assertNull(fixture.state("mal:52991")?.status)
        assertEquals(emptySet(), fixture.watched("mal:52991"))
    }

    @Test
    fun `a queued pick is shown after an offline restart`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)
        fixture.collections.save(1, AniListCollectionSnapshot(42, listOf(entry(AniListStatus.CURRENT, progress = 5))))
        fixture.api.respond = { throw AniListApiException.Network(IOException("offline")) }
        fixture.queue.enqueue(1, "mal:52991", AniListWriteEvent.StatusSet(AniListStatus.COMPLETED))
        fixture.queue.enqueue(1, "mal:21", AniListWriteEvent.StatusSet(AniListStatus.COMPLETED, isMovie = true))
        val restarted = fixture.restart()

        assertEquals(CardListStatus.COMPLETED, restarted.state("mal:52991").first()?.status)
        assertEquals(12, restarted.provider.episodeProgress("mal:52991").first().size)
        assertEquals(setOf("mal:21"), restarted.provider.watchedMovieIds.first())
    }

    @Test
    fun `queued watches and unmarks are shown after a restart`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)
        fixture.collections.save(1, AniListCollectionSnapshot(42, listOf(entry(AniListStatus.CURRENT, progress = 5))))
        fixture.api.respond = { throw AniListApiException.Network(IOException("offline")) }
        fixture.queue.enqueue(1, "mal:52991", AniListWriteEvent.Watched(7))
        fixture.queue.enqueue(1, "mal:52991", AniListWriteEvent.Unmarked(3))
        val restarted = fixture.restart()

        assertEquals(setOf(1 to 1, 1 to 2), restarted.provider.episodeProgress("mal:52991").first().keys)
    }

    @Test
    fun `a queued pick survives a successful refresh`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(AniListStatus.CURRENT, progress = 5)))
        fixture.load()
        fixture.bookmark.setStatus("mal:52991", CardListStatus.PAUSED, isMovie = false)

        fixture.load()

        assertEquals(CardListStatus.PAUSED, fixture.state("mal:52991")?.status)
    }

    @Test
    fun `a pick the queue replaced unsent no longer shows its progress`() = runTest(UnconfinedTestDispatcher()) {
        listOf(
            CardListStatus.COMPLETED to CardListStatus.PAUSED,
            CardListStatus.REWATCHING to CardListStatus.WATCHING
        ).forEach { (replaced, latest) ->
            val fixture = Fixture(this, listOf(entry(AniListStatus.CURRENT, progress = 5)))
            fixture.load()

            fixture.bookmark.setStatus("mal:52991", replaced, isMovie = false)
            fixture.bookmark.setStatus("mal:52991", latest, isMovie = false)

            assertEquals(latest, fixture.state("mal:52991")?.status)
            assertEquals((1..5).map { 1 to it }.toSet(), fixture.watched("mal:52991"), "$replaced then $latest")
        }
    }

    @Test
    fun `a pick replaced while it is still being submitted stops showing once submit returns`() =
        runTest(UnconfinedTestDispatcher()) {
            val fixture = Fixture(this, listOf(entry(AniListStatus.CURRENT, progress = 5)))
            fixture.load()
            val answer = CompletableDeferred<Unit>()
            fixture.queue.answer = answer

            fixture.bookmark.setStatus("mal:52991", CardListStatus.COMPLETED, isMovie = false)
            fixture.bookmark.setStatus("mal:52991", CardListStatus.PAUSED, isMovie = false)
            answer.complete(Unit)

            assertEquals((1..5).map { 1 to it }.toSet(), fixture.watched("mal:52991"))
        }

    @Test
    fun `a confirmed pick keeps its progress under a later pick`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(AniListStatus.CURRENT, progress = 5)))
        fixture.load()

        fixture.bookmark.setStatus("mal:52991", CardListStatus.COMPLETED, isMovie = false)
        fixture.queue.answered()
        fixture.bookmark.setStatus("mal:52991", CardListStatus.PAUSED, isMovie = false)

        assertEquals(12, fixture.watched("mal:52991").size)
    }

    @Test
    fun `a confirmed pick holds until the next refresh`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(AniListStatus.CURRENT, progress = 5)))
        fixture.load()
        fixture.bookmark.setStatus("mal:52991", CardListStatus.PAUSED, isMovie = false)

        fixture.queue.answered()
        assertEquals(CardListStatus.PAUSED, fixture.state("mal:52991")?.status)

        fixture.api.respond = { listOf(entry(AniListStatus.DROPPED, progress = 5)) }
        fixture.load()
        assertEquals(CardListStatus.DROPPED, fixture.state("mal:52991")?.status)
    }

    @Test
    fun `a pick confirmed while a refresh is reading the list still shows after it`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(AniListStatus.CURRENT, progress = 5)))
        fixture.load()
        val list = CompletableDeferred<List<AniListEntry>>()
        fixture.api.respond = { list.await() }
        val refresh = async { fixture.load() }

        fixture.bookmark.setStatus("mal:52991", CardListStatus.PAUSED, isMovie = false)
        fixture.queue.answered()
        list.complete(listOf(entry(AniListStatus.CURRENT, progress = 5)))
        refresh.await()

        assertEquals(CardListStatus.PAUSED, fixture.state("mal:52991")?.status)
    }

    @Test
    fun `a refused pick gives way to the list at the next refresh`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(AniListStatus.CURRENT, progress = 5)))
        fixture.load()
        fixture.bookmark.setStatus("mal:52991", CardListStatus.PAUSED, isMovie = false)
        // The drain before the read is where AniList refuses it: it leaves the queue unsaved.
        fixture.queue.onDrain = { fixture.queue.answered() }

        fixture.load()

        assertEquals(CardListStatus.WATCHING, fixture.state("mal:52991")?.status)
    }

    @Test
    fun `removing loses data only with progress, a score or a date`() = runTest(UnconfinedTestDispatcher()) {
        val bare = entry(AniListStatus.PLANNING, progress = 0)
        val cases = listOf(
            bare to false,
            bare.copy(progress = 3) to true,
            bare.copy(hasScore = true) to true,
            bare.copy(hasStartDate = true) to true,
            bare.copy(hasCompletionDate = true) to true
        )
        val fixture = Fixture(this)
        cases.forEach { (entry, loses) ->
            fixture.api.respond = { listOf(entry) }
            fixture.load()

            assertEquals(BookmarkState(CardListStatus.PLANNING, loses), fixture.state("mal:52991"), "$entry")
        }
    }

    @Test
    fun `removing a movie watched since the last read loses data`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)
        fixture.load()
        fixture.provider.applyOptimisticProgress(watchedMovie("mal:21"), quiet = false)

        assertEquals(BookmarkState(CardListStatus.COMPLETED, removalLosesData = true), fixture.state("mal:21"))

        fixture.api.respond = { throw AniListApiException.Network(IOException("offline")) }
        fixture.queue.enqueue(1, "mal:5", AniListWriteEvent.Watched(episode = null, isMovie = true))

        assertEquals(
            BookmarkState(CardListStatus.COMPLETED, removalLosesData = true),
            fixture.restart().state("mal:5").first()
        )
    }

    @Test
    fun `a list cached without score and dates loads and may lose data until refreshed`() = runTest(UnconfinedTestDispatcher()) {
        val old = AniListCollectionCodec.decode(
            """{"userId":42,"entries":[{"mediaId":154587,"idMal":52991,"status":"PLANNING","progress":0,"episodes":12}]}"""
        )!!
        val collections = AniListTrackingProgressProviderTest.InMemoryCollectionStorage()
        collections.save(1, old)
        val fixture = Fixture(this, listOf(entry(AniListStatus.PLANNING, progress = 0)), collections)
        val list = CompletableDeferred<List<AniListEntry>>()
        fixture.api.respond = { list.await() }

        assertEquals(BookmarkState(CardListStatus.PLANNING, true), fixture.state("mal:52991"))

        list.complete(listOf(entry(AniListStatus.PLANNING, progress = 0)))
        assertEquals(BookmarkState(CardListStatus.PLANNING, false), fixture.state("mal:52991"))
    }

    @Test
    fun `a pick stays with the profile it was made on`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)
        fixture.authStorage.write(2, AniListStoredAuth("tok2", 77, "trinity", expiresAtEpochMs = 10L))
        fixture.api.respond = {
            if (fixture.api.lastToken == "tok") listOf(entry(AniListStatus.CURRENT, progress = 5))
            else listOf(entry(AniListStatus.DROPPED, progress = 1))
        }
        fixture.load()
        fixture.queue.answer = CompletableDeferred()

        fixture.bookmark.setStatus("mal:52991", CardListStatus.PAUSED, isMovie = false)
        fixture.activeProfileId.value = 2
        fixture.load()

        assertEquals(CardListStatus.DROPPED, fixture.state("mal:52991")?.status)
        assertEquals(listOf(1), fixture.queue.submittedProfiles)
        assertEquals(42L, fixture.queue.submitted.single().userId)

        fixture.activeProfileId.value = 1
        assertEquals(CardListStatus.PAUSED, fixture.state("mal:52991")?.status)
    }

    @Test
    fun `a pick is sent although nothing observes the title`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)
        val answer = CompletableDeferred<Unit>()
        fixture.queue.answer = answer

        fixture.bookmark.setStatus("mal:52991", CardListStatus.WATCHING, isMovie = false)
        answer.complete(Unit)

        assertEquals(listOf("mal:52991"), fixture.queue.sent)
    }

    @Test
    fun `a queue without its own pending writes lists none`() = runTest {
        assertEquals(emptyList(), EmptyAniListWriteQueue().pendingWrites.first())
    }

    @Test
    fun `status and removal events are read back from storage`() = runTest {
        val storage = stores.storage()
        val status = AniListQueuedWrite("mal:5114", 100L, AniListWriteEvent.StatusSet(AniListStatus.PAUSED), "a")
        val removed = AniListQueuedWrite("mal:21", 100L, AniListWriteEvent.Removed, "b")

        storage.put(1, status)
        storage.put(1, removed)

        assertEquals(listOf(status, removed), storage.read(1))
    }

    @Test
    fun `a queue stored before these events still reads back`() = runTest {
        val storage = stores.storage()
        storage.read(1)
        stores.stores.getValue(1).edit { preferences ->
            preferences[stringPreferencesKey("pending_writes")] =
                """[{"entryKey":"mal:5114","userId":100,"event":{"type":"watched","episode":3},"submissionId":"a"},""" +
                    """{"entryKey":"mal:21","userId":100,"event":{"type":"unmarked","episode":5},"submissionId":"b"}]"""
        }

        assertEquals(
            listOf(
                AniListQueuedWrite("mal:5114", 100L, AniListWriteEvent.Watched(3), "a"),
                AniListQueuedWrite("mal:21", 100L, AniListWriteEvent.Unmarked(5), "b")
            ),
            storage.read(1)
        )
    }

    private fun watchedMovie(contentId: String) = WatchProgress(
        contentId = contentId, contentType = "movie", name = contentId, poster = null, backdrop = null,
        logo = null, videoId = contentId, season = null, episode = null, episodeTitle = null,
        position = 0L, duration = 0L, lastWatched = 0L, progressPercent = 100f
    )

    private fun entry(status: AniListStatus, progress: Int) = AniListEntry(
        mediaId = 154587, idMal = 52991, status = status, progress = progress, episodes = 12,
        format = "TV", updatedAtEpochSec = null
    )

    private class Fixture(
        testScope: TestScope,
        initial: List<AniListEntry> = emptyList(),
        val collections: AniListCollectionStorage = AniListTrackingProgressProviderTest.InMemoryCollectionStorage()
    ) {
        private val scope: CoroutineScope = testScope.backgroundScope
        val activeProfileId = MutableStateFlow(1)
        val authStorage = InMemoryAniListAuthStorage().apply {
            write(1, AniListStoredAuth("tok", 42, "neo", expiresAtEpochMs = 10L))
        }
        val api = ListApi(initial)
        val auth = DefaultAniListAuthRepository(api, authStorage, activeProfileId, scope, nowEpochMs = { 0L })
        val queue = FakeQueue(activeProfileId) { profileId -> authStorage.read(profileId)!!.userId }
        val provider by lazy { newProvider() }
        val bookmark by lazy { bookmarkOn(provider) }

        private fun newProvider() = AniListTrackingProgressProvider(
            api, auth, queue, collections, activeProfileId, scope, now = { 0L }
        )

        val positions = positionStore(activeProfileId)

        private fun bookmarkOn(provider: AniListTrackingProgressProvider) = DefaultAniListBookmark(
            auth, provider, queue::submit,
            clearPositions = { profileId, contentId -> positions.removeProgress(contentId, profileId = profileId) },
            activeProfileId, scope
        )

        /** A movie, a series episode and a series whose id starts like the other one's, each at 40%. */
        suspend fun savePositions() {
            positions.saveProgress(stopped("mal:199", episode = null))
            positions.saveProgress(stopped("mal:52991", episode = 3))
            positions.saveProgress(stopped("mal:5299", episode = 3))
        }

        /** The titles with a saved position, read from storage: the store's flows follow it later. */
        suspend fun stoppedTitles() = positions.getAllRawEntries().values.map { it.contentId }.toSet()

        /** A new process: nothing in memory, the same disk and queue. */
        fun restart() = Restarted(newProvider()).also { it.bookmark = bookmarkOn(it.provider) }

        class Restarted(val provider: AniListTrackingProgressProvider) {
            lateinit var bookmark: AniListBookmark
            fun state(contentId: String) = bookmark.state(contentId)
        }

        suspend fun load() = provider.refresh(TrackingRefreshIntent.USER_INITIATED)
        suspend fun state(contentId: String) = bookmark.state(contentId).first()
        suspend fun badge(contentId: String) = provider.listStatusLookup.first().statusOf(contentId)
        suspend fun watched(contentId: String) = provider.episodeProgress(contentId).first().keys
    }

    private companion object {
        fun stopped(contentId: String, episode: Int?) = WatchProgress(
            contentId = contentId, contentType = if (episode == null) "movie" else "series", name = contentId,
            poster = null, backdrop = null, logo = null, videoId = contentId, season = episode?.let { 1 },
            episode = episode, episodeTitle = null, position = 400L, duration = 1_000L, lastWatched = 1L
        )

        fun positionStore(activeProfileId: MutableStateFlow<Int>): WatchProgressPreferences {
            val stores = mutableMapOf<Pair<Int, String>, TestPreferencesStore>()
            val factory = mockk<ProfileDataStoreFactory>()
            every { factory.get(any(), any()) } answers {
                stores.getOrPut(firstArg<Int>() to secondArg<String>()) { TestPreferencesStore() }
            }
            val profiles = mockk<ProfileManager>()
            every { profiles.activeProfileId } returns activeProfileId
            return WatchProgressPreferences(factory, profiles)
        }
    }

    /** Keeps every write until [answered], as a queue that cannot reach AniList would. */
    private class FakeQueue(
        private val activeProfileId: MutableStateFlow<Int>,
        private val userIdOf: (Int) -> Long
    ) : AniListWriteQueue {
        private val queued = MutableStateFlow<Map<Int, List<AniListQueuedWrite>>>(emptyMap())
        val submitted = mutableListOf<AniListQueuedWrite>()
        val submittedProfiles = mutableListOf<Int>()
        val sent = mutableListOf<String>()
        var answer: CompletableDeferred<Unit>? = null
        var onDrain: () -> Unit = {}
        private var ids = 0

        override val pendingCount = MutableStateFlow(0)
        override val pendingWrites: Flow<List<AniListQueuedWrite>> =
            combine(queued, activeProfileId) { all, profileId -> all[profileId].orEmpty() }

        fun enqueue(profileId: Int, entryKey: String, event: AniListWriteEvent): AniListQueuedWrite {
            val write = AniListQueuedWrite(entryKey, userIdOf(profileId), event, "s${ids++}")
            // One write per entry, as the real queue stores them.
            queued.update { all ->
                all + (profileId to all[profileId].orEmpty().filterNot { it.entryKey == entryKey } + write)
            }
            return write
        }

        suspend fun submit(profileId: Int, entryKey: String, event: AniListWriteEvent) {
            submittedProfiles += profileId
            submitted += enqueue(profileId, entryKey, event)
            answer?.await()
            sent += entryKey
        }

        /** AniList decided on everything queued, accepting or refusing it. */
        fun answered() {
            queued.value = emptyMap()
        }

        override suspend fun drain(profileId: Int) = onDrain()
    }

    private class ListApi(initial: List<AniListEntry>) : AniListApi {
        var lastToken: String? = null
        var respond: suspend () -> List<AniListEntry> = { initial }

        override suspend fun animeListCollection(token: String, userId: Long): List<AniListEntry> {
            lastToken = token
            return respond()
        }

        override suspend fun viewer(token: String) = error("unused")
        override suspend fun mediaWithListEntry(token: String, key: AniListMediaKey) = error("unused")
        override suspend fun deleteEntry(token: String, listEntryId: Long) = error("unused")
        override suspend fun saveEntry(
            token: String, mediaId: Long, progress: Int, status: AniListStatus, startedAt: AniListDate?,
            repeat: Int?
        ) = error("unused")
    }
}
