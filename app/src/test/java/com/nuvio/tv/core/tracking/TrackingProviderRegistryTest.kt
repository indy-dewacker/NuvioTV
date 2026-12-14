package com.nuvio.tv.core.tracking

import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackingProviderRegistryTest {
    @Test
    fun `registry order is deterministic and capability lookup requires connection`() {
        val simkl = FakeProvider(TrackingProviderId.SIMKL, authenticated = true, scrobble = true)
        val mdblist = FakeProvider(TrackingProviderId.MDBLIST, authenticated = false, scrobble = true)
        val registry = TrackingProviderRegistry(listOf(simkl, mdblist))

        assertEquals(listOf(TrackingProviderId.SIMKL, TrackingProviderId.MDBLIST), registry.providers().map { it.descriptor.id })
        assertEquals(setOf(TrackingProviderId.SIMKL), registry.connectedProviderIds())
        assertEquals(listOf(TrackingProviderId.SIMKL), registry.connectedScrobblers().map { it.providerId })
        assertFalse(registry.isAuthenticated(TrackingProviderId.MDBLIST))
        assertTrue(registry.isAuthenticated(TrackingProviderId.SIMKL))
    }

    @Test
    fun `anilist is a provider id read from storage in either case`() {
        assertEquals(TrackingProviderId.ANILIST, TrackingProviderId.fromStorage("anilist"))
        assertEquals(TrackingProviderId.ANILIST, TrackingProviderId.fromStorage("ANILIST"))
    }

    @Test
    fun `registry lists the AniList provider last`() = kotlinx.coroutines.test.runTest {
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
        val registry = TrackingProviderRegistry(
            listOf(aniList, FakeProvider(TrackingProviderId.MDBLIST, authenticated = true))
        )

        val providers = registry.providers()

        assertEquals(listOf(TrackingProviderId.MDBLIST, TrackingProviderId.ANILIST), providers.map { it.descriptor.id })
        assertEquals("AniList", providers.last().descriptor.displayName)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `registry rejects duplicate provider ids`() {
        TrackingProviderRegistry(
            listOf(
                FakeProvider(TrackingProviderId.MDBLIST, authenticated = true),
                FakeProvider(TrackingProviderId.MDBLIST, authenticated = false)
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
