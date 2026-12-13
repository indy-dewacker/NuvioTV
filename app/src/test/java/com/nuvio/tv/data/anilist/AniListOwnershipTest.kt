package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.TrackingExternalIds
import com.nuvio.tv.core.tracking.TrackingMediaKind
import com.nuvio.tv.core.tracking.TrackingMediaReference
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AniListOwnershipTest {
    private val connected = AniListAuthState.Connected(42, "neo", 2_000_000_000_000L)
    private val needsReconnection = AniListAuthState.NeedsReconnection(42, "neo", 2_000_000_000_000L)

    @Test
    fun `connected with the toggle on owns mal and anilist ids only`() {
        assertTrue(isAniListOwned(TrackingExternalIds(mal = 5114), connected, true))
        assertTrue(isAniListOwned(TrackingExternalIds(anilist = 21), connected, true))
        assertFalse(isAniListOwned(TrackingExternalIds(imdb = "tt0388629"), connected, true))
        assertFalse(isAniListOwned(TrackingExternalIds(kitsu = 1), connected, true))
    }

    @Test
    fun `toggle off or Disconnected never owns, NeedsReconnection still owns`() {
        val ids = TrackingExternalIds(mal = 5114)
        assertFalse(isAniListOwned(ids, connected, false))
        assertFalse(isAniListOwned(ids, AniListAuthState.Disconnected, true))
        assertTrue(isAniListOwned(ids, needsReconnection, true))
    }

    @Test
    fun `readRoutingActive is true only while Connected with the toggle on`() = runTest(UnconfinedTestDispatcher()) {
        val auth = FakeAuth(connected)
        val settings = FakeSettings(true)
        val ownership = DefaultAniListOwnership(auth, settings, backgroundScope)
        assertTrue(ownership.readRoutingActive.value)

        auth.state.value = needsReconnection
        assertFalse(ownership.readRoutingActive.value)

        auth.state.value = connected
        settings.useAniListForAnime.value = false
        assertFalse(ownership.readRoutingActive.value)

        settings.useAniListForAnime.value = true
        auth.state.value = AniListAuthState.Disconnected
        assertFalse(ownership.readRoutingActive.value)
    }

    @Test
    fun `ownsWrite applies the rule to the active profile`() = runTest(UnconfinedTestDispatcher()) {
        val auth = FakeAuth(needsReconnection)
        val settings = FakeSettings(true)
        val ownership = DefaultAniListOwnership(auth, settings, backgroundScope)
        val anime = TrackingMediaReference(kind = TrackingMediaKind.ANIME, ids = TrackingExternalIds(mal = 5114))

        assertTrue(ownership.ownsWrite(anime))
        settings.useAniListForAnime.value = false
        assertFalse(ownership.ownsWrite(anime))
    }

    @Test
    fun `isAniListContentId accepts mal and anilist ids only`() = runTest(UnconfinedTestDispatcher()) {
        val ownership = DefaultAniListOwnership(FakeAuth(connected), FakeSettings(true), backgroundScope)

        assertTrue(ownership.isAniListContentId("mal:5114"))
        assertTrue(ownership.isAniListContentId("anilist:21"))
        assertFalse(ownership.isAniListContentId("tt0388629"))
        assertFalse(ownership.isAniListContentId(null))
    }

    private class FakeAuth(initial: AniListAuthState) : AniListAuthRepository {
        override val state = MutableStateFlow(initial)
        override fun state(profileId: Int): Flow<AniListAuthState> = state
        override suspend fun saveToken(profileId: Int, rawToken: String) = error("unused")
        override suspend fun disconnect(profileId: Int) = Unit
        override suspend fun markNeedsReconnection(profileId: Int) = Unit
        override suspend fun authScope(profileId: Int): AniListAuthScope? = null
        override suspend fun isCurrent(scope: AniListAuthScope) = false
    }

    private class FakeSettings(initial: Boolean) : AniListSettingsStore {
        override val useAniListForAnime = MutableStateFlow(initial)
        override fun useAniListForAnime(profileId: Int): Flow<Boolean> = useAniListForAnime
        override suspend fun setUseAniListForAnime(profileId: Int, enabled: Boolean) {
            useAniListForAnime.value = enabled
        }
    }
}
