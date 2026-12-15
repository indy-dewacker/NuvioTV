package com.nuvio.tv.core.sync

import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.AnimeSkipSettingsDataStore
import com.nuvio.tv.domain.model.AuthState
import io.github.jan.supabase.postgrest.Postgrest
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderCredentialSyncServiceTest {
    private val animeSkip = mockk<AnimeSkipSettingsDataStore>(relaxed = true) {
        every { clientId } returns flowOf("client-1")
    }
    private val service = ProviderCredentialSyncService(
        postgrest = mockk<Postgrest>(relaxed = true),
        authManager = mockk<AuthManager>(relaxed = true) {
            every { authState } returns MutableStateFlow<AuthState>(AuthState.SignedOut)
        },
        profileManager = mockk<ProfileManager>(relaxed = true) {
            every { activeProfileId } returns MutableStateFlow(1)
        },
        animeSkipSettingsDataStore = animeSkip,
        syncClientIdentity = mockk<SyncClientIdentity>(relaxed = true)
    )

    @Test
    fun `a push carries only the anime skip credential, no debrid entry`() = runBlocking {
        val snapshot = service.currentSnapshot(1)

        assertEquals(listOf("animeskip"), snapshot.values.map { it.provider })
        assertEquals(listOf("client-1"), snapshot.values.map { it.value })
    }

    @Test
    fun `a pulled debrid credential writes nothing`() = runBlocking {
        service.applySnapshot(
            ProviderCredentialSnapshot(
                profileId = 1,
                values = listOf(ProviderCredentialValue("debrid:realdebrid", "api_key", "abc"))
            )
        )

        coVerify(exactly = 0) { animeSkip.setClientId(any()) }
    }

    @Test
    fun `a pulled anime skip credential is still applied`() = runBlocking {
        service.applySnapshot(
            ProviderCredentialSnapshot(
                profileId = 1,
                values = listOf(ProviderCredentialValue("animeskip", "client_id", "client-2"))
            )
        )

        coVerify(exactly = 1) { animeSkip.setClientId("client-2") }
    }
}
