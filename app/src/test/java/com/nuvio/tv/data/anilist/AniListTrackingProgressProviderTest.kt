package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.CardListStatus
import com.nuvio.tv.core.tracking.TrackingProgressProvider
import com.nuvio.tv.core.tracking.TrackingProgressProviderRegistry
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.core.tracking.TrackingRefreshIntent
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.ui.screens.home.CwMetaSummary
import com.nuvio.tv.ui.screens.home.CwVideoSummary
import com.nuvio.tv.ui.screens.home.resolveNextUpVideoFromMeta
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AniListTrackingProgressProviderTest {

    @Test
    fun `the registry returns the AniList provider`() = runTest(UnconfinedTestDispatcher()) {
        val provider = Fixture(this).provider
        val registry = TrackingProgressProviderRegistry(setOf(provider))

        assertSame(provider, registry.provider(TrackingProviderId.ANILIST))
    }

    @Test
    fun `a CURRENT entry watches episodes 1 to progress`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(idMal = 5114, progress = 12, episodes = 64)))
        fixture.load()
        val provider = fixture.provider

        assertTrue(provider.isWatched("mal:5114", null, 1, 12).first())
        assertFalse(provider.isWatched("mal:5114", null, 1, 13).first())
        val episodes = provider.episodeProgress("mal:5114").first()
        assertEquals((1..12).map { 1 to it }.toSet(), episodes.keys)
        assertTrue(episodes.values.all { it.isCompleted() })
        assertNull(episodes[1 to 13])
    }

    @Test
    fun `a COMPLETED entry watches every episode`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(
            this,
            listOf(entry(idMal = 5114, status = AniListStatus.COMPLETED, progress = 64, episodes = 64))
        )
        fixture.load()
        val provider = fixture.provider

        assertTrue((1..64).all { provider.isWatched("mal:5114", null, 1, it).first() })
        assertTrue(provider.isWatched("mal:5114", null, null, null).first())
        assertEquals(64, provider.watchedShowEpisodes()["mal:5114"]?.size)
    }

    @Test
    fun `an entry without a MAL id is keyed by its AniList id`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(mediaId = 21, idMal = null, progress = 3, episodes = null)))
        fixture.load()
        val provider = fixture.provider

        assertEquals(setOf("anilist:21"), provider.watchedShowEpisodes().keys)
        assertTrue(provider.isWatched("anilist:21", null, 1, 3).first())
        assertEquals("anilist:21", provider.nextUpSeeds.first().single().contentId)
    }

    @Test
    fun `a completed MOVIE entry is a watched movie and a current one is not`() = runTest(UnconfinedTestDispatcher()) {
        val completed = Fixture(
            this,
            listOf(entry(idMal = 28851, status = AniListStatus.COMPLETED, progress = 1, episodes = 1, format = "MOVIE"))
        )
        completed.load()
        assertEquals(setOf("mal:28851"), completed.provider.watchedMovieIds.first())

        val current = Fixture(
            this,
            listOf(entry(idMal = 28851, status = AniListStatus.CURRENT, progress = 0, episodes = 1, format = "MOVIE"))
        )
        current.load()
        assertEquals(emptySet<String>(), current.provider.watchedMovieIds.first())
    }

    @Test
    fun `Next Up seeds come only from CURRENT entries with an episode left`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(
            this,
            listOf(
                entry(mediaId = 1, idMal = 101, progress = 12, episodes = 64),
                entry(mediaId = 2, idMal = 102, progress = 64, episodes = 64),
                entry(mediaId = 3, idMal = 103, progress = 0, episodes = 12),
                entry(mediaId = 4, idMal = 104, status = AniListStatus.PLANNING, progress = 0, episodes = 12),
                entry(mediaId = 5, idMal = 105, status = AniListStatus.PAUSED, progress = 5, episodes = 12)
            )
        )
        fixture.load()

        val seeds = fixture.provider.nextUpSeeds.first()

        assertEquals(setOf("mal:101" to 13, "mal:103" to 1), seeds.map { it.contentId to it.nextEpisode() }.toSet())
        assertTrue(seeds.all { it.season == 1 && it.isCompleted() })
    }

    @Test
    fun `a still airing CURRENT entry seeds the episode after its progress`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(idMal = 7, progress = 7, episodes = null)))
        fixture.load()

        assertEquals(listOf("mal:7" to 8), fixture.provider.nextUpSeeds.first().map { it.contentId to it.nextEpisode() })
    }

    @Test
    fun `one refresh sends one request and concurrent refreshes share it`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(idMal = 5114, progress = 12, episodes = 64)))
        fixture.load()
        assertEquals(1, fixture.api.requests)

        val gate = CompletableDeferred<List<AniListEntry>>()
        fixture.api.respond = { gate.await() }
        val first = async { fixture.provider.refresh(TrackingRefreshIntent.USER_INITIATED) }
        val second = async { fixture.provider.refresh(TrackingRefreshIntent.USER_INITIATED) }
        val third = async { fixture.provider.refresh(TrackingRefreshIntent.INVALIDATED) }
        assertFalse(first.isCompleted || second.isCompleted || third.isCompleted)

        gate.complete(listOf(entry(idMal = 5114, progress = 13, episodes = 64)))
        first.await(); second.await(); third.await()

        assertEquals(2, fixture.api.requests)
        assertTrue(fixture.provider.isWatched("mal:5114", null, 1, 13).first())
    }

    @Test
    fun `the write queue drains before each collection request`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(idMal = 5114, progress = 12, episodes = 64)))

        fixture.load()
        fixture.load()

        assertEquals(listOf("drain:1", "collection", "drain:1", "collection"), fixture.events)
    }

    @Test
    fun `a failed refresh keeps the last complete list`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(idMal = 5114, progress = 12, episodes = 64)))
        fixture.load()
        val provider = fixture.provider

        listOf(
            AniListApiException.Network(IOException("offline")),
            AniListApiException.Server(503),
            AniListApiException.RateLimited(30)
        ).forEach { failure ->
            fixture.api.respond = { throw failure }
            provider.refresh(TrackingRefreshIntent.USER_INITIATED)

            assertTrue(provider.isWatched("mal:5114", null, 1, 12).first())
            assertTrue(provider.remoteProgressLoaded.first())
            assertTrue(provider.isAuthenticated.first())
        }
        assertEquals(4, fixture.api.requests)
    }

    @Test
    fun `an unauthorized refresh marks reconnection and keeps the list`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(idMal = 5114, progress = 12, episodes = 64)))
        fixture.load()
        fixture.api.respond = { throw AniListApiException.Unauthorized() }

        fixture.provider.refresh(TrackingRefreshIntent.USER_INITIATED)

        assertTrue(fixture.authStorage.read(1)!!.needsReconnection)
        assertTrue(fixture.auth.state.value is AniListAuthState.NeedsReconnection)
        assertTrue(fixture.provider.isWatched("mal:5114", null, 1, 12).first())
        assertEquals(42L, fixture.collections.load(1)?.userId)
    }

    @Test
    fun `after a restart the list is restored from disk before any refresh`() = runTest(UnconfinedTestDispatcher()) {
        val collections = InMemoryCollectionStorage()
        collections.save(1, AniListCollectionSnapshot(42, listOf(entry(idMal = 5114, progress = 12, episodes = 64))))
        collections.save(2, AniListCollectionSnapshot(7, listOf(entry(idMal = 9, progress = 1, episodes = 12))))
        val fixture = Fixture(this, collections = collections)
        val pending = CompletableDeferred<List<AniListEntry>>()
        fixture.api.respond = { pending.await() }

        assertTrue(fixture.provider.remoteProgressLoaded.first())
        assertTrue(fixture.provider.isWatched("mal:5114", null, 1, 12).first())
        assertFalse(fixture.provider.isWatched("mal:9", null, 1, 1).first())
    }

    @Test
    fun `a disk copy of another AniList account is not restored`() = runTest(UnconfinedTestDispatcher()) {
        val collections = InMemoryCollectionStorage()
        collections.save(1, AniListCollectionSnapshot(99, listOf(entry(idMal = 5114, progress = 12, episodes = 64))))
        val fixture = Fixture(this, collections = collections)
        fixture.api.respond = { CompletableDeferred<List<AniListEntry>>().await() }

        assertFalse(fixture.provider.remoteProgressLoaded.first())
        assertFalse(fixture.provider.isWatched("mal:5114", null, 1, 12).first())
    }

    @Test
    fun `a profile switch during a refresh discards its result`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)
        fixture.authStorage.write(2, AniListStoredAuth("tok2", 77, "trinity", expiresAtEpochMs = 10L))
        val gate = CompletableDeferred<List<AniListEntry>>()
        fixture.api.respond = { gate.await() }
        val refresh = async { fixture.provider.refresh(TrackingRefreshIntent.USER_INITIATED) }

        fixture.activeProfileId.value = 2
        gate.complete(listOf(entry(idMal = 5114, progress = 12, episodes = 64)))
        refresh.await()

        assertNull(fixture.collections.load(1))
        assertNull(fixture.collections.load(2))
        assertFalse(fixture.provider.remoteProgressLoaded.first())
        fixture.api.respond = { emptyList() }
        assertFalse(fixture.provider.isWatched("mal:5114", null, 1, 12).first())
    }

    @Test
    fun `a reconnect to another user during a refresh discards its result`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)
        val gate = CompletableDeferred<List<AniListEntry>>()
        fixture.api.respond = { gate.await() }
        val refresh = async { fixture.provider.refresh(TrackingRefreshIntent.USER_INITIATED) }

        fixture.authStorage.write(1, AniListStoredAuth("tok-other", 99, "smith", expiresAtEpochMs = 10L))
        gate.complete(listOf(entry(idMal = 5114, progress = 12, episodes = 64)))
        refresh.await()

        assertNull(fixture.collections.load(1))
        fixture.api.respond = { emptyList() }
        assertFalse(fixture.provider.isWatched("mal:5114", null, 1, 12).first())
    }

    @Test
    fun `profile 1's list is never shown for profile 2 and disconnecting deletes it`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(idMal = 5114, progress = 12, episodes = 64)))
        fixture.load()
        fixture.authStorage.write(2, AniListStoredAuth("tok2", 77, "trinity", expiresAtEpochMs = 10L))

        val profile1List = listOf(entry(idMal = 5114, progress = 12, episodes = 64))
        fixture.api.respond = { if (fixture.api.lastToken == "tok") profile1List else emptyList() }

        fixture.activeProfileId.value = 2
        assertFalse(fixture.provider.remoteProgressLoaded.first())
        assertFalse(fixture.provider.isWatched("mal:5114", null, 1, 12).first())
        assertEquals(emptyMap<String, Set<Pair<Int, Int>>>(), fixture.provider.watchedShowEpisodes())

        fixture.activeProfileId.value = 1
        assertTrue(fixture.provider.isWatched("mal:5114", null, 1, 12).first())
        assertEquals(42L, fixture.collections.load(1)?.userId)

        fixture.auth.disconnect(1)

        assertNull(fixture.collections.load(1))
        assertFalse(fixture.provider.isWatched("mal:5114", null, 1, 12).first())
    }

    @Test
    fun `isAuthenticated is true only while Connected`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)
        assertTrue(fixture.provider.isAuthenticated.first())

        fixture.auth.markNeedsReconnection(1)
        assertFalse(fixture.provider.isAuthenticated.first())

        fixture.auth.disconnect(1)
        assertFalse(fixture.provider.isAuthenticated.first())
    }

    @Test
    fun `a NeedsReconnection profile does not refresh`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this)
        fixture.auth.markNeedsReconnection(1)

        fixture.provider.refresh(TrackingRefreshIntent.USER_INITIATED)

        assertEquals(0, fixture.api.requests)
    }

    @Test
    fun `optimistic changes apply until cleared`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(idMal = 5114, progress = 12, episodes = 64)))
        fixture.load()
        val provider = fixture.provider

        provider.applyOptimisticRemoval("mal:5114", 1, 8)
        assertTrue(provider.isWatched("mal:5114", null, 1, 7).first())
        assertTrue((8..12).none { provider.isWatched("mal:5114", null, 1, it).first() })

        provider.applyOptimisticProgress(episodeRow("mal:5114", 13), quiet = false)
        assertTrue(provider.isWatched("mal:5114", null, 1, 13).first())

        provider.clearOptimistic()
        assertTrue((1..12).all { provider.isWatched("mal:5114", null, 1, it).first() })
        assertFalse(provider.isWatched("mal:5114", null, 1, 13).first())
    }

    @Test
    fun `a watch during a rewatch keeps rewatching and shows the episode`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(status = AniListStatus.REPEATING, progress = 0, episodes = 12)))
        fixture.load()

        fixture.provider.applyOptimisticProgress(episodeRow("mal:5114", 1), quiet = false)

        assertEquals(CardListStatus.REWATCHING, fixture.provider.listStatusLookup.first().statusOf("mal:5114"))
        assertTrue(fixture.provider.isWatched("mal:5114", null, 1, 1).first())
        fixture.provider.applyOptimisticRemoval("mal:5114", null, null)
        assertEquals(CardListStatus.REWATCHING, fixture.provider.listStatusLookup.first().statusOf("mal:5114"))
    }

    @Test
    fun `a rewatching title offers the episode after its progress`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(
            this,
            listOf(
                entry(mediaId = 1, idMal = 5114, status = AniListStatus.REPEATING, progress = 3, episodes = 12),
                entry(mediaId = 2, idMal = 21, status = AniListStatus.REPEATING, progress = 0, episodes = 12)
            )
        )
        fixture.load()

        val next = fixture.provider.nextUpSeeds.first().associate { it.contentId to it.nextEpisode() }

        assertEquals(mapOf<String, Int?>("mal:5114" to 4, "mal:21" to 1), next)
        assertEquals(
            setOf("mal:5114", "anilist:1", "mal:21", "anilist:2"),
            fixture.provider.rewatchingSeriesIds.first()
        )
    }

    @Test
    fun `optimistic removal of episode 8 holds until the next refresh`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(idMal = 5114, progress = 12, episodes = 64)))
        fixture.load()
        fixture.provider.applyOptimisticRemoval("mal:5114", 1, 8)
        assertFalse(fixture.provider.isWatched("mal:5114", null, 1, 8).first())

        fixture.load()

        assertTrue(fixture.provider.isWatched("mal:5114", null, 1, 8).first())
    }

    @Test
    fun `allProgress holds no partial positions even with a loaded list`() = runTest(UnconfinedTestDispatcher()) {
        val fixture = Fixture(this, listOf(entry(idMal = 5114, progress = 12, episodes = 64)))
        fixture.load()

        assertTrue(fixture.provider.episodeProgress("mal:5114").first().isNotEmpty())
        assertEquals(emptyList<WatchProgress>(), fixture.provider.allProgress.first())
    }

    @Test
    fun `the disk codec round-trips a collection`() {
        val snapshot = AniListCollectionSnapshot(
            42,
            listOf(
                entry(mediaId = 21, idMal = null, progress = 3, episodes = null),
                AniListEntry(5, 28851, AniListStatus.COMPLETED, 1, 1, "MOVIE", 1_700_000_000L)
            )
        )

        assertEquals(snapshot, AniListCollectionCodec.decode(AniListCollectionCodec.encode(snapshot)))
        assertNull(AniListCollectionCodec.decode("{\"userId\":1,\"entries\":[{\"mediaId\":1,\"status\":\"NOPE\",\"progress\":0}]}"))
    }

    /** The episode the home screen's Next Up offers for this seed, read from addon meta shaped like AIOMetadata's. */
    @Test
    fun `a queued unmark that deletes the entry takes it off at once`() {
        for (episode in listOf(1, null)) {
            val projection = projectionAfterUnmark(AniListStatus.CURRENT, episode)

            assertNull("episode $episode", projection.listStatus("mal:5114"))
            assertEquals("episode $episode", emptyList<WatchProgress>(), projection.nextUpSeeds)
        }
    }

    @Test
    fun `a queued unmark of the whole rewatch keeps the entry`() {
        for (episode in listOf(1, null)) {
            val projection = projectionAfterUnmark(AniListStatus.REPEATING, episode)

            assertEquals(CardListStatus.REWATCHING, projection.listStatus("mal:5114"))
            assertFalse(projection.isWatched("mal:5114", 1))
        }
    }

    private fun projectionAfterUnmark(status: AniListStatus, episode: Int?) = AniListProgressProjection(
        entries = listOf(entry(idMal = 5114, status = status, progress = 5, episodes = 12)),
        writes = listOf(AniListQueuedWrite("mal:5114", 42, AniListWriteEvent.Unmarked(episode), "a"))
    )

    private fun WatchProgress.nextEpisode(): Int? =
        resolveNextUpVideoFromMeta(this, addonMeta(contentId), showUnairedNextUp = false)?.episode

    private fun addonMeta(contentId: String) = CwMetaSummary(
        contentId, contentId, null, null, null, null, emptyList(), null, null, null,
        (1..64).map { episode ->
            CwVideoSummary("kitsu:1:$episode", "Episode $episode", "2020-01-01T00:00:00Z", null, 1, episode, null)
        }
    )

    private fun episodeRow(contentId: String, episode: Int) = WatchProgress(
        contentId = contentId,
        contentType = "series",
        name = contentId,
        poster = null,
        backdrop = null,
        logo = null,
        videoId = "$contentId:1:$episode",
        season = 1,
        episode = episode,
        episodeTitle = null,
        position = 1_000L,
        duration = 1_000L,
        lastWatched = 0L
    )

    private class Fixture(
        testScope: TestScope,
        initial: List<AniListEntry> = emptyList(),
        val collections: InMemoryCollectionStorage = InMemoryCollectionStorage()
    ) {
        val events = mutableListOf<String>()
        val activeProfileId = MutableStateFlow(1)
        val authStorage = InMemoryAniListAuthStorage().apply {
            write(1, AniListStoredAuth("tok", 42, "neo", expiresAtEpochMs = 10L))
        }
        val api = FakeApi(events, initial)
        private val scope: CoroutineScope = testScope.backgroundScope
        val auth = DefaultAniListAuthRepository(api, authStorage, activeProfileId, scope, nowEpochMs = { 0L })
        private val queue = object : AniListWriteQueue {
            override val pendingCount = MutableStateFlow(0)
            override suspend fun drain(profileId: Int) {
                events += "drain:$profileId"
            }
        }
        val provider = AniListTrackingProgressProvider(
            api = api,
            auth = auth,
            writeQueue = queue,
            storage = collections,
            activeProfileId = activeProfileId,
            scope = scope,
            now = { 0L }
        )

        suspend fun load() = provider.refresh(TrackingRefreshIntent.USER_INITIATED)
    }

    private class FakeApi(
        private val events: MutableList<String>,
        initial: List<AniListEntry>
    ) : AniListApi {
        var requests = 0
        var lastToken: String? = null
        var respond: suspend () -> List<AniListEntry> = { initial }

        override suspend fun animeListCollection(token: String, userId: Long): List<AniListEntry> {
            requests += 1
            lastToken = token
            events += "collection"
            return respond()
        }

        override suspend fun viewer(token: String) = error("unused")
        override suspend fun mediaWithListEntry(token: String, key: AniListMediaKey) = error("unused")
        override suspend fun deleteEntry(token: String, listEntryId: Long) = error("unused")
        override suspend fun saveEntry(
            token: String, mediaId: Long, progress: Int, status: AniListStatus, startedAt: AniListDate?,
            repeat: Int?
        ) =
            error("unused")
    }

    internal class InMemoryCollectionStorage : AniListCollectionStorage {
        private val snapshots = mutableMapOf<Int, AniListCollectionSnapshot>()
        override suspend fun load(profileId: Int) = snapshots[profileId]
        override suspend fun save(profileId: Int, snapshot: AniListCollectionSnapshot) {
            snapshots[profileId] = snapshot
        }
        override suspend fun remove(profileId: Int) {
            snapshots.remove(profileId)
        }
    }

    private companion object {
        fun entry(
            mediaId: Long = 1,
            idMal: Long? = 5114,
            status: AniListStatus = AniListStatus.CURRENT,
            progress: Int,
            episodes: Int?,
            format: String? = "TV"
        ) = AniListEntry(mediaId, idMal, status, progress, episodes, format, updatedAtEpochSec = 1_700_000_000L)
    }
}
