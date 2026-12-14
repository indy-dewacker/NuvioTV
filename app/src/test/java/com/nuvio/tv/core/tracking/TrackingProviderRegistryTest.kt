package com.nuvio.tv.core.tracking

import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackingProviderRegistryTest {
    @Test
    fun `capability lookup requires connection`() {
        val connected = TrackingProviderRegistry(listOf(FakeProvider(TrackingProviderId.ANILIST, authenticated = true, scrobble = true)))
        val disconnected = TrackingProviderRegistry(listOf(FakeProvider(TrackingProviderId.ANILIST, authenticated = false, scrobble = true)))

        assertEquals(setOf(TrackingProviderId.ANILIST), connected.connectedProviderIds())
        assertEquals(listOf(TrackingProviderId.ANILIST), connected.connectedScrobblers().map { it.providerId })
        assertTrue(connected.isAuthenticated(TrackingProviderId.ANILIST))
        assertEquals(emptySet<TrackingProviderId>(), disconnected.connectedProviderIds())
        assertEquals(emptyList<TrackingProviderId>(), disconnected.connectedScrobblers().map { it.providerId })
        assertFalse(disconnected.isAuthenticated(TrackingProviderId.ANILIST))
    }

    @Test
    fun `removed trackers are not provider ids`() {
        assertNull(TrackingProviderId.fromStorage("trakt"))
        assertNull(TrackingProviderId.fromStorage("simkl"))
        assertNull(TrackingProviderId.fromStorage("mdblist"))
        assertEquals(listOf(TrackingProviderId.ANILIST), TrackingProviderId.entries)
    }

    @Test
    fun `anilist is a provider id read from storage in either case`() {
        assertEquals(TrackingProviderId.ANILIST, TrackingProviderId.fromStorage("anilist"))
        assertEquals(TrackingProviderId.ANILIST, TrackingProviderId.fromStorage("ANILIST"))
    }

    @Test
    fun `registry lists the AniList provider`() = kotlinx.coroutines.test.runTest {
        val aniList = com.nuvio.tv.data.anilist.AniListTrackingProvider(
            authRepository = object : com.nuvio.tv.data.anilist.AniListAuthRepository {
                override val state = MutableStateFlow<com.nuvio.tv.data.anilist.AniListAuthState>(
                    com.nuvio.tv.data.anilist.AniListAuthState.Disconnected
                )
                override fun state(profileId: Int) = state
                override suspend fun saveToken(profileId: Int, rawToken: String) = error("unused")
                override suspend fun disconnect(profileId: Int) = Unit
                override suspend fun markNeedsReconnection(profileId: Int) = Unit
                override suspend fun authScope(profileId: Int) = null
                override suspend fun isCurrent(scope: com.nuvio.tv.data.anilist.AniListAuthScope) = false
            },
            scrobbler = com.nuvio.tv.data.anilist.NoOpAniListScrobbler(),
            scope = backgroundScope
        )
        val registry = TrackingProviderRegistry(listOf(aniList))

        val providers = registry.providers()

        assertEquals(listOf(TrackingProviderId.ANILIST), providers.map { it.descriptor.id })
        assertEquals("AniList", providers.last().descriptor.displayName)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `registry rejects duplicate provider ids`() {
        TrackingProviderRegistry(
            listOf(
                FakeProvider(TrackingProviderId.ANILIST, authenticated = true),
                FakeProvider(TrackingProviderId.ANILIST, authenticated = false)
            )
        )
    }

    private class FakeProvider(
        id: TrackingProviderId,
        authenticated: Boolean,
        scrobble: Boolean = false
    ) : TrackingProvider {
        override val descriptor = TrackingProviderDescriptor(
            id = id,
            displayName = id.storageId,
            capabilities = if (scrobble) setOf(TrackingCapability.SCROBBLE) else emptySet()
        )
        override val isAuthenticated = MutableStateFlow(authenticated)
        override val scrobbler = if (scrobble) object : TrackingScrobbler {
            override val providerId = id
            override suspend fun scrobble(action: TrackingScrobbleAction, event: TrackingScrobbleEvent) = Unit
        } else {
            null
        }
    }
}
