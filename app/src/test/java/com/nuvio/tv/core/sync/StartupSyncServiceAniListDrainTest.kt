package com.nuvio.tv.core.sync

import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.anilist.AniListWriteQueue
import com.nuvio.tv.domain.model.AuthState
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test

class StartupSyncServiceAniListDrainTest {
    @Test
    fun `app start drains the active profile's AniList queue once the profile is ready`() {
        val ready = MutableStateFlow(false)
        val profileManager = mockk<ProfileManager>(relaxed = true) {
            every { activeProfileReady } returns ready
            every { activeProfileId } returns MutableStateFlow(2)
        }
        val authManager = mockk<AuthManager>(relaxed = true) {
            every { authState } returns MutableStateFlow<AuthState>(AuthState.Loading)
        }
        val queue = mockk<AniListWriteQueue>(relaxed = true)

        StartupSyncService(
            authManager = authManager,
            pluginSyncService = mockk(relaxed = true),
            addonSyncService = mockk(relaxed = true),
            collectionSyncService = mockk(relaxed = true),
            homeCatalogSettingsSyncService = mockk(relaxed = true),
            watchProgressSyncService = mockk(relaxed = true),
            librarySyncService = mockk(relaxed = true),
            watchedItemsSyncService = mockk(relaxed = true),
            profileSettingsSyncService = mockk(relaxed = true),
            providerCredentialSyncService = mockk(relaxed = true),
            profileSyncService = mockk(relaxed = true),
            pluginManager = mockk(relaxed = true),
            addonRepository = mockk(relaxed = true),
            watchProgressRepository = mockk(relaxed = true),
            libraryRepository = mockk(relaxed = true),
            watchProgressPreferences = mockk(relaxed = true),
            profileManager = profileManager,
            startupSyncPreferences = mockk(relaxed = true),
            cwEnrichmentCache = mockk(relaxed = true),
            aniListWriteQueue = queue
        )

        // The service starts its work on Dispatchers.IO: give it time to drain too early, if it would.
        Thread.sleep(500)
        coVerify(exactly = 0) { queue.drain(any()) }

        ready.value = true

        coVerify(timeout = 5_000, exactly = 1) { queue.drain(2) }
    }
}
