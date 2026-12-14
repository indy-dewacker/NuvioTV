package com.nuvio.tv.core.tracking

import com.nuvio.tv.data.anilist.AniListAuthState
import com.nuvio.tv.data.anilist.AniListOwnership
import com.nuvio.tv.data.anilist.isAniListOwned
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class TrackingScrobbleCoordinatorTest {
    @Test
    fun `fanout isolates a provider failure`() = runTest {
        val successful = FakeScrobbler(TrackingProviderId.MDBLIST)
        val failing = FakeScrobbler(TrackingProviderId.SIMKL, IllegalStateException("offline"))
        val anilist = FakeScrobbler(TrackingProviderId.ANILIST)
        val event = TrackingScrobbleEvent(
            media = TrackingMediaReference(
                kind = TrackingMediaKind.MOVIE,
                ids = TrackingExternalIds(imdb = "tt0111161")
            ),
            progressPercent = 42.5
        )

        val failures = dispatchTrackingScrobble(
            scrobblers = listOf(successful, failing, anilist),
            action = TrackingScrobbleAction.PAUSE,
            event = event
        )

        assertEquals(1, successful.callCount)
        assertEquals(1, failing.callCount)
        assertEquals(listOf(TrackingScrobbleAction.PAUSE), anilist.actions)
        assertEquals(listOf(TrackingScrobbleAction.PAUSE), successful.actions)
        assertEquals(listOf(TrackingScrobbleAction.PAUSE), failing.actions)
        assertEquals(listOf(TrackingProviderId.SIMKL), failures.map { it.providerId })
    }

    @Test
    fun `seek fanout targets only providers that restart sessions`() = runTest {
        val mdblist = FakeScrobbler(
            providerId = TrackingProviderId.MDBLIST,
            seekPolicy = TrackingSeekScrobblePolicy.STOP_AND_RESTART
        )
        val simkl = FakeScrobbler(TrackingProviderId.SIMKL)
        val anilist = FakeScrobbler(TrackingProviderId.ANILIST)
        val event = TrackingScrobbleEvent(
            media = TrackingMediaReference(
                kind = TrackingMediaKind.MOVIE,
                ids = TrackingExternalIds(imdb = "tt0111161")
            ),
            progressPercent = 55.0
        )

        dispatchTrackingSeekScrobble(
            scrobblers = listOf(mdblist, simkl, anilist),
            action = TrackingScrobbleAction.STOP,
            event = event
        )

        assertEquals(1, mdblist.callCount)
        assertEquals(0, simkl.callCount)
        assertEquals(0, anilist.callCount)
    }

    @Test
    fun `a sessionless scrobble reaches only the scrobblers that accept it`() = runTest {
        val mdblist = FakeScrobbler(TrackingProviderId.MDBLIST)
        val simkl = FakeScrobbler(TrackingProviderId.SIMKL, acceptsSessionless = true)
        val event = TrackingScrobbleEvent(
            media = TrackingMediaReference(
                kind = TrackingMediaKind.MOVIE,
                ids = TrackingExternalIds(imdb = "tt0111161")
            ),
            progressPercent = 92.0,
            sessionless = true
        )

        dispatchTrackingScrobble(
            scrobblers = listOf(mdblist, simkl),
            action = TrackingScrobbleAction.PAUSE,
            event = event
        )

        assertEquals(0, mdblist.callCount)
        assertEquals(1, simkl.callCount)
    }

    @Test
    fun `a sessioned scrobble still reaches every scrobbler`() = runTest {
        val mdblist = FakeScrobbler(TrackingProviderId.MDBLIST)
        val simkl = FakeScrobbler(TrackingProviderId.SIMKL, acceptsSessionless = true)
        val event = TrackingScrobbleEvent(
            media = TrackingMediaReference(
                kind = TrackingMediaKind.MOVIE,
                ids = TrackingExternalIds(imdb = "tt0111161")
            ),
            progressPercent = 40.0
        )

        dispatchTrackingScrobble(
            scrobblers = listOf(mdblist, simkl),
            action = TrackingScrobbleAction.PAUSE,
            event = event
        )

        assertEquals(1, mdblist.callCount)
        assertEquals(1, simkl.callCount)
    }

    @Test
    fun `an AniList-owned stop reaches the AniList scrobbler only`() = runTest {
        val setup = RoutingSetup()

        setup.coordinator.scrobble(TrackingScrobbleAction.STOP, event(TrackingExternalIds(mal = 5114)))

        assertEquals(listOf(TrackingScrobbleAction.STOP), setup.aniList.actions)
        assertEquals(0, setup.simkl.callCount)
        assertEquals(0, setup.mdblist.callCount)
    }

    @Test
    fun `a stop for an imdb item reaches Simkl and MDBList and not AniList`() = runTest {
        val setup = RoutingSetup()

        setup.coordinator.scrobble(TrackingScrobbleAction.STOP, event(TrackingExternalIds(imdb = "tt0903747")))

        assertEquals(listOf(TrackingScrobbleAction.STOP), setup.simkl.actions)
        assertEquals(listOf(TrackingScrobbleAction.STOP), setup.mdblist.actions)
        assertEquals(0, setup.aniList.callCount)
    }

    @Test
    fun `with the toggle off a mal stop takes the old path and never reaches AniList`() = runTest {
        val setup = RoutingSetup(useAniListForAnime = false)

        setup.coordinator.scrobble(TrackingScrobbleAction.STOP, event(TrackingExternalIds(mal = 5114)))

        assertEquals(1, setup.simkl.callCount)
        assertEquals(1, setup.mdblist.callCount)
        assertEquals(0, setup.aniList.callCount)
    }

    @Test
    fun `with AniList disconnected a mal stop takes the old path`() = runTest {
        val setup = RoutingSetup(state = AniListAuthState.Disconnected)

        setup.coordinator.scrobble(TrackingScrobbleAction.STOP, event(TrackingExternalIds(mal = 5114)))

        assertEquals(1, setup.simkl.callCount)
        assertEquals(1, setup.mdblist.callCount)
        assertEquals(0, setup.aniList.callCount)
    }

    @Test
    fun `while AniList needs reconnection a mal stop still goes to AniList only`() = runTest {
        val setup = RoutingSetup(state = AniListAuthState.NeedsReconnection(42, "neo", 2_000_000_000_000L))

        setup.coordinator.scrobble(TrackingScrobbleAction.STOP, event(TrackingExternalIds(mal = 5114)))

        assertEquals(1, setup.aniList.callCount)
        assertEquals(0, setup.simkl.callCount)
        assertEquals(0, setup.mdblist.callCount)
    }

    @Test
    fun `ownership is decided on the parent mal id, not the kitsu video id`() = runTest {
        val setup = RoutingSetup()
        val media = buildTrackingMediaReference(
            contentType = "series",
            parentMetaId = "mal:16498",
            videoId = "kitsu:7442:3",
            seasonNumber = 1,
            episodeNumber = 3
        )

        setup.coordinator.scrobble(TrackingScrobbleAction.STOP, TrackingScrobbleEvent(media, progressPercent = 95.0))

        assertEquals(1, setup.aniList.callCount)
        assertEquals(0, setup.simkl.callCount)
        assertEquals(0, setup.mdblist.callCount)
    }

    @Test
    fun `seek scrobbles follow the same routing`() = runTest {
        val setup = RoutingSetup(seekPolicy = TrackingSeekScrobblePolicy.STOP_AND_RESTART)

        setup.coordinator.scrobbleSeek(TrackingScrobbleAction.STOP, event(TrackingExternalIds(mal = 5114)))
        assertEquals(1, setup.aniList.callCount)
        assertEquals(0, setup.mdblist.callCount)
        assertEquals(0, setup.simkl.callCount)

        setup.coordinator.scrobbleSeek(TrackingScrobbleAction.STOP, event(TrackingExternalIds(imdb = "tt0903747")))
        assertEquals(1, setup.aniList.callCount)
        assertEquals(1, setup.mdblist.callCount)
        assertEquals(1, setup.simkl.callCount)
    }

    @Test
    fun `preparePlayback for an AniList-owned item never reaches Simkl`() = runTest {
        val setup = RoutingSetup()

        setup.coordinator.preparePlayback(media(TrackingExternalIds(mal = 5114)))
        assertEquals(0, setup.simkl.prepareCount)
        assertEquals(0, setup.mdblist.prepareCount)
        assertEquals(1, setup.aniList.prepareCount)

        setup.coordinator.preparePlayback(media(TrackingExternalIds(imdb = "tt0903747")))
        assertEquals(1, setup.simkl.prepareCount)
        assertEquals(1, setup.mdblist.prepareCount)
        assertEquals(1, setup.aniList.prepareCount)
    }

    @Test
    fun `the sessionless filter still applies on each side`() = runTest {
        val setup = RoutingSetup(simklAcceptsSessionless = true)

        setup.coordinator.scrobble(
            TrackingScrobbleAction.PAUSE,
            event(TrackingExternalIds(mal = 5114)).copy(sessionless = true)
        )
        assertEquals(0, setup.aniList.callCount)

        setup.coordinator.scrobble(
            TrackingScrobbleAction.PAUSE,
            event(TrackingExternalIds(imdb = "tt0903747")).copy(sessionless = true)
        )
        assertEquals(1, setup.simkl.callCount)
        assertEquals(0, setup.mdblist.callCount)
        assertEquals(0, setup.aniList.callCount)
    }

    private fun media(ids: TrackingExternalIds) = TrackingMediaReference(
        kind = if (ids.mal != null) TrackingMediaKind.ANIME else TrackingMediaKind.SHOW,
        ids = ids,
        episode = TrackingEpisode(season = 1, number = 3)
    )

    private fun event(ids: TrackingExternalIds) = TrackingScrobbleEvent(media = media(ids), progressPercent = 95.0)

    private class RoutingSetup(
        state: AniListAuthState = AniListAuthState.Connected(42, "neo", 2_000_000_000_000L),
        useAniListForAnime: Boolean = true,
        seekPolicy: TrackingSeekScrobblePolicy = TrackingSeekScrobblePolicy.NONE,
        simklAcceptsSessionless: Boolean = false
    ) {
        val mdblist = FakeScrobbler(TrackingProviderId.MDBLIST, seekPolicy = seekPolicy)
        val simkl = FakeScrobbler(
            TrackingProviderId.SIMKL,
            seekPolicy = seekPolicy,
            acceptsSessionless = simklAcceptsSessionless
        )
        val aniList = FakeScrobbler(TrackingProviderId.ANILIST, seekPolicy = seekPolicy)
        val coordinator = TrackingScrobbleCoordinator(
            providerRegistry = TrackingProviderRegistry(
                listOf(
                    ScrobbleProvider(mdblist, authenticated = true),
                    ScrobbleProvider(simkl, authenticated = true),
                    ScrobbleProvider(aniList, authenticated = state !is AniListAuthState.Disconnected)
                )
            ),
            aniListOwnership = RuleOwnership(state, useAniListForAnime)
        )
    }

    private class RuleOwnership(
        private val state: AniListAuthState,
        private val useAniListForAnime: Boolean
    ) : AniListOwnership {
        override fun ownsWrite(media: TrackingMediaReference) = isAniListOwned(media.ids, state, useAniListForAnime)
        override val readRoutingActive: StateFlow<Boolean> = MutableStateFlow(false)
        override fun isAniListContentId(contentId: String?) = error("unused")
    }

    private class ScrobbleProvider(
        override val scrobbler: TrackingScrobbler,
        authenticated: Boolean
    ) : TrackingProvider {
        override val descriptor = TrackingProviderDescriptor(
            id = scrobbler.providerId,
            displayName = scrobbler.providerId.storageId,
            capabilities = setOf(TrackingCapability.SCROBBLE)
        )
        override val isAuthenticated = MutableStateFlow(authenticated)
    }

    private class FakeScrobbler(
        override val providerId: TrackingProviderId,
        private val failure: Throwable? = null,
        private val seekPolicy: TrackingSeekScrobblePolicy = TrackingSeekScrobblePolicy.NONE,
        private val acceptsSessionless: Boolean = false
    ) : TrackingScrobbler {
        var callCount = 0
        var prepareCount = 0
        val actions = mutableListOf<TrackingScrobbleAction>()
        override val seekScrobblePolicy = seekPolicy
        override val acceptsSessionlessScrobbles = acceptsSessionless

        override suspend fun scrobble(action: TrackingScrobbleAction, event: TrackingScrobbleEvent) {
            callCount += 1
            actions += action
            failure?.let { throw it }
        }

        override suspend fun preparePlayback(media: TrackingMediaReference, progressPercent: Double) {
            prepareCount += 1
        }
    }
}
