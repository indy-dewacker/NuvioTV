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
    fun `fanout reports a provider failure`() = runTest {
        val failing = FakeScrobbler(TrackingProviderId.ANILIST, IllegalStateException("offline"))
        val event = TrackingScrobbleEvent(
            media = TrackingMediaReference(
                kind = TrackingMediaKind.MOVIE,
                ids = TrackingExternalIds(imdb = "tt0111161")
            ),
            progressPercent = 42.5
        )

        val failures = dispatchTrackingScrobble(
            scrobblers = listOf(failing),
            action = TrackingScrobbleAction.PAUSE,
            event = event
        )

        assertEquals(listOf(TrackingScrobbleAction.PAUSE), failing.actions)
        assertEquals(listOf(TrackingProviderId.ANILIST), failures.map { it.providerId })
    }

    @Test
    fun `seek fanout targets only providers that restart sessions`() = runTest {
        val restarting = FakeScrobbler(TrackingProviderId.ANILIST, seekPolicy = TrackingSeekScrobblePolicy.STOP_AND_RESTART)
        val plain = FakeScrobbler(TrackingProviderId.ANILIST)
        val event = TrackingScrobbleEvent(
            media = TrackingMediaReference(
                kind = TrackingMediaKind.MOVIE,
                ids = TrackingExternalIds(imdb = "tt0111161")
            ),
            progressPercent = 55.0
        )

        dispatchTrackingSeekScrobble(
            scrobblers = listOf(restarting, plain),
            action = TrackingScrobbleAction.STOP,
            event = event
        )

        assertEquals(1, restarting.callCount)
        assertEquals(0, plain.callCount)
    }

    @Test
    fun `a sessionless scrobble reaches only the scrobblers that accept it`() = runTest {
        val refusing = FakeScrobbler(TrackingProviderId.ANILIST)
        val accepting = FakeScrobbler(TrackingProviderId.ANILIST, acceptsSessionless = true)
        val event = TrackingScrobbleEvent(
            media = TrackingMediaReference(
                kind = TrackingMediaKind.MOVIE,
                ids = TrackingExternalIds(imdb = "tt0111161")
            ),
            progressPercent = 92.0,
            sessionless = true
        )

        dispatchTrackingScrobble(
            scrobblers = listOf(refusing, accepting),
            action = TrackingScrobbleAction.PAUSE,
            event = event
        )

        assertEquals(0, refusing.callCount)
        assertEquals(1, accepting.callCount)
    }

    @Test
    fun `a sessioned scrobble still reaches every scrobbler`() = runTest {
        val refusing = FakeScrobbler(TrackingProviderId.ANILIST)
        val accepting = FakeScrobbler(TrackingProviderId.ANILIST, acceptsSessionless = true)
        val event = TrackingScrobbleEvent(
            media = TrackingMediaReference(
                kind = TrackingMediaKind.MOVIE,
                ids = TrackingExternalIds(imdb = "tt0111161")
            ),
            progressPercent = 40.0
        )

        dispatchTrackingScrobble(
            scrobblers = listOf(refusing, accepting),
            action = TrackingScrobbleAction.PAUSE,
            event = event
        )

        assertEquals(1, refusing.callCount)
        assertEquals(1, accepting.callCount)
    }

    @Test
    fun `an AniList-owned stop reaches the AniList scrobbler`() = runTest {
        val setup = RoutingSetup()

        setup.coordinator.scrobble(TrackingScrobbleAction.STOP, event(TrackingExternalIds(mal = 5114)))

        assertEquals(listOf(TrackingScrobbleAction.STOP), setup.aniList.actions)
    }

    @Test
    fun `a stop for an imdb item reaches no tracker`() = runTest {
        val setup = RoutingSetup()

        setup.coordinator.scrobble(TrackingScrobbleAction.STOP, event(TrackingExternalIds(imdb = "tt0903747")))

        assertEquals(0, setup.aniList.callCount)
    }

    @Test
    fun `with the toggle off a mal stop never reaches AniList`() = runTest {
        val setup = RoutingSetup(useAniListForAnime = false)

        setup.coordinator.scrobble(TrackingScrobbleAction.STOP, event(TrackingExternalIds(mal = 5114)))

        assertEquals(0, setup.aniList.callCount)
    }

    @Test
    fun `with AniList disconnected a mal stop reaches no tracker`() = runTest {
        val setup = RoutingSetup(state = AniListAuthState.Disconnected)

        setup.coordinator.scrobble(TrackingScrobbleAction.STOP, event(TrackingExternalIds(mal = 5114)))

        assertEquals(0, setup.aniList.callCount)
    }

    @Test
    fun `while AniList needs reconnection a mal stop still goes to AniList`() = runTest {
        val setup = RoutingSetup(state = AniListAuthState.NeedsReconnection(42, "neo", 2_000_000_000_000L))

        setup.coordinator.scrobble(TrackingScrobbleAction.STOP, event(TrackingExternalIds(mal = 5114)))

        assertEquals(1, setup.aniList.callCount)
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
    }

    @Test
    fun `seek scrobbles follow the same routing`() = runTest {
        val setup = RoutingSetup(seekPolicy = TrackingSeekScrobblePolicy.STOP_AND_RESTART)

        setup.coordinator.scrobbleSeek(TrackingScrobbleAction.STOP, event(TrackingExternalIds(mal = 5114)))
        assertEquals(1, setup.aniList.callCount)

        setup.coordinator.scrobbleSeek(TrackingScrobbleAction.STOP, event(TrackingExternalIds(imdb = "tt0903747")))
        assertEquals(1, setup.aniList.callCount)
    }

    @Test
    fun `preparePlayback reaches AniList only for an AniList-owned item`() = runTest {
        val setup = RoutingSetup()

        setup.coordinator.preparePlayback(media(TrackingExternalIds(mal = 5114)))
        assertEquals(1, setup.aniList.prepareCount)

        setup.coordinator.preparePlayback(media(TrackingExternalIds(imdb = "tt0903747")))
        assertEquals(1, setup.aniList.prepareCount)
    }

    @Test
    fun `the sessionless filter still applies to an AniList-owned item`() = runTest {
        val setup = RoutingSetup()

        setup.coordinator.scrobble(
            TrackingScrobbleAction.PAUSE,
            event(TrackingExternalIds(mal = 5114)).copy(sessionless = true)
        )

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
        seekPolicy: TrackingSeekScrobblePolicy = TrackingSeekScrobblePolicy.NONE
    ) {
        val aniList = FakeScrobbler(TrackingProviderId.ANILIST, seekPolicy = seekPolicy)
        val coordinator = TrackingScrobbleCoordinator(
            providerRegistry = TrackingProviderRegistry(
                listOf(ScrobbleProvider(aniList, authenticated = state !is AniListAuthState.Disconnected))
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
