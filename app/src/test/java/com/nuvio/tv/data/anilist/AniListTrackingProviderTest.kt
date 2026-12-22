package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.TrackingCapability
import com.nuvio.tv.core.tracking.TrackingProviderId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AniListTrackingProviderTest {
    @Test
    fun `descriptor and authentication follow the auth state`() = runTest(UnconfinedTestDispatcher()) {
        val storage = InMemoryAniListAuthStorage()
        val repository = DefaultAniListAuthRepository(
            api = UnusedApi,
            storage = storage,
            activeProfileId = MutableStateFlow(1),
            scope = backgroundScope,
            nowEpochMs = { 0L }
        )
        val scrobbler = NoOpAniListScrobbler()
        val provider = AniListTrackingProvider(repository, scrobbler, backgroundScope)

        assertEquals(TrackingProviderId.ANILIST, provider.descriptor.id)
        assertEquals("AniList", provider.descriptor.displayName)
        assertEquals(
            setOf(
                TrackingCapability.AUTHENTICATION,
                TrackingCapability.WATCHED_READ,
                TrackingCapability.WATCHED_WRITE,
                TrackingCapability.PROGRESS_READ,
                TrackingCapability.SCROBBLE
            ),
            provider.descriptor.capabilities
        )
        assertSame(scrobbler, provider.scrobbler)
        assertEquals(TrackingProviderId.ANILIST, provider.scrobbler.providerId)
        assertFalse(provider.isAuthenticated.value)

        storage.write(1, AniListStoredAuth("tok", 42, "neo", expiresAtEpochMs = 10L))
        repository.markNeedsReconnection(1)
        assertTrue(provider.isAuthenticated.value)

        storage.write(1, AniListStoredAuth("tok", 42, "neo", expiresAtEpochMs = 10L))
        repository.removeProfile(1)
        assertFalse(provider.isAuthenticated.value)
    }

    @Test
    fun `isAuthenticated is true while Connected`() = runTest(UnconfinedTestDispatcher()) {
        val storage = InMemoryAniListAuthStorage()
        storage.write(1, AniListStoredAuth("tok", 42, "neo", expiresAtEpochMs = 10L))
        val repository = DefaultAniListAuthRepository(UnusedApi, storage, MutableStateFlow(1), backgroundScope, { 0L })

        assertEquals(AniListAuthState.Connected(42, "neo", 10L), repository.state.value)
        assertTrue(AniListTrackingProvider(repository, NoOpAniListScrobbler(), backgroundScope).isAuthenticated.value)
    }

    @Test
    fun `write queue stub reports nothing pending`() = runTest {
        val queue = EmptyAniListWriteQueue()
        queue.drain(1)
        assertEquals(0, queue.pendingCount.first())
    }

    private object UnusedApi : AniListApi {
        override suspend fun viewer(token: String) = error("unused")
        override suspend fun animeListCollection(token: String, userId: Long) = error("unused")
        override suspend fun mediaWithListEntry(token: String, key: AniListMediaKey) = error("unused")
        override suspend fun deleteEntry(token: String, listEntryId: Long) = error("unused")
        override suspend fun saveEntry(
            token: String, mediaId: Long, progress: Int, status: AniListStatus, startedAt: AniListDate?,
            repeat: Int?
        ) =
            error("unused")
    }
}
