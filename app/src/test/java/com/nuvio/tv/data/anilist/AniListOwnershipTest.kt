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
    fun `connected owns mal and anilist ids only`() {
        assertTrue(isAniListOwned(TrackingExternalIds(mal = 5114), connected))
        assertTrue(isAniListOwned(TrackingExternalIds(anilist = 21), connected))
        assertFalse(isAniListOwned(TrackingExternalIds(imdb = "tt0388629"), connected))
        assertFalse(isAniListOwned(TrackingExternalIds(kitsu = 1), connected))
    }

    @Test
    fun `Disconnected never owns, NeedsReconnection still owns`() {
        val ids = TrackingExternalIds(mal = 5114)
        assertFalse(isAniListOwned(ids, AniListAuthState.Disconnected))
        assertTrue(isAniListOwned(ids, needsReconnection))
    }

    @Test
    fun `readRoutingActive is true only while Connected`() = runTest(UnconfinedTestDispatcher()) {
        val auth = FakeAuth(connected)
        val ownership = DefaultAniListOwnership(auth, backgroundScope)
        assertTrue(ownership.readRoutingActive.value)

        auth.state.value = needsReconnection
        assertFalse(ownership.readRoutingActive.value)

        auth.state.value = connected
        assertTrue(ownership.readRoutingActive.value)

        auth.state.value = AniListAuthState.Disconnected
        assertFalse(ownership.readRoutingActive.value)
    }

    @Test
    fun `ownsWrite applies the rule to the active profile`() = runTest(UnconfinedTestDispatcher()) {
        val auth = FakeAuth(needsReconnection)
        val ownership = DefaultAniListOwnership(auth, backgroundScope)
        val anime = TrackingMediaReference(kind = TrackingMediaKind.ANIME, ids = TrackingExternalIds(mal = 5114))

        assertTrue(ownership.ownsWrite(anime))
        auth.state.value = AniListAuthState.Disconnected
        assertFalse(ownership.ownsWrite(anime))
    }

    @Test
    fun `isAniListContentId accepts mal and anilist ids only`() = runTest(UnconfinedTestDispatcher()) {
        val ownership = DefaultAniListOwnership(FakeAuth(connected), backgroundScope)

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
}
