package com.nuvio.tv.core.profile

import android.content.Context
import com.nuvio.tv.data.local.ProfileDataStore
import com.nuvio.tv.domain.model.UserProfile
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ProfileManagerSetActiveProfileTest {

    @Test
    fun `selecting a profile finishes only once that profile is the active one`() = runTest {
        val storedActiveId = MutableStateFlow(1)
        val profileDataStore = mockk<ProfileDataStore>(relaxed = true) {
            every { profilesList } returns flowOf(listOf(profile(1), profile(2)))
            every { activeProfileId } returns storedActiveId
            every { hasEverSelectedProfile } returns flowOf(true)
            every { rememberLastProfileEnabled } returns flowOf(false)
            every { confirmExitEnabled } returns flowOf(false)
            every { startupSplashEnabled } returns flowOf(true)
        }
        val manager = ProfileManager(profileDataStore, mockk(relaxed = true), emptySet(), mockk<Context>(relaxed = true))
        manager.profiles.first { it.size == 2 }

        val selection = launch(start = CoroutineStart.UNDISPATCHED) { manager.setActiveProfile(2) }

        // Written to disk, but the active-profile state still reports profile 1.
        coVerify(exactly = 1) { profileDataStore.setActiveProfile(2) }
        assertFalse(selection.isCompleted)

        storedActiveId.value = 2
        selection.join()
        assertEquals(2, manager.activeProfileId.value)
    }

    private fun profile(id: Int) = UserProfile(id = id, name = "Profile $id", avatarColorHex = "#1E88E5")
}
