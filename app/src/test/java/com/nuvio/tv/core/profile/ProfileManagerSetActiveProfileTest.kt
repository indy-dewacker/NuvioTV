package com.nuvio.tv.core.profile

import android.content.Context
import com.nuvio.tv.data.local.ProfileDataStore
import com.nuvio.tv.domain.model.UserProfile
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ProfileManagerSetActiveProfileTest {

    /** The id on disk. */
    private val storedId = MutableStateFlow(1)

    /** The id as it reaches [ProfileManager.activeProfileId], which trails [storedId]. */
    private val observedId = MutableStateFlow(1)

    @Test
    fun `selecting a profile finishes only once that profile is the active one`() = runTest {
        val manager = manager()

        val selection = select(manager, 2)
        testScheduler.advanceUntilIdle()
        assertEquals(2, storedId.value)
        assertFalse(selection.isCompleted)

        observedId.value = 2
        selection.join()
        assertEquals(2, manager.activeProfileId.value)
    }

    @Test
    fun `selecting a profile that is deleted meanwhile still finishes`() = runTest {
        val manager = manager()
        val selection = select(manager, 2)

        // The delete resets the stored id before the active id ever became 2.
        storedId.value = 1

        withTimeout(1_000) { selection.join() }
        assertEquals(1, manager.activeProfileId.value)
    }

    @Test
    fun `selecting a profile that another pick overtakes still finishes`() = runTest {
        val manager = manager()
        val selection = select(manager, 2)

        storedId.value = 3
        observedId.value = 3
        manager.activeProfileId.first { it == 3 }

        withTimeout(1_000) { selection.join() }
    }

    private fun CoroutineScope.select(manager: ProfileManager, id: Int) =
        launch(start = CoroutineStart.UNDISPATCHED) { manager.setActiveProfile(id) }

    private suspend fun manager(): ProfileManager {
        val profileDataStore = mockk<ProfileDataStore>(relaxed = true) {
            every { profilesList } returns flowOf(listOf(profile(1), profile(2), profile(3)))
            every { activeProfileId } returns observedId
            every { hasEverSelectedProfile } returns flowOf(true)
            every { rememberLastProfileEnabled } returns flowOf(false)
            every { confirmExitEnabled } returns flowOf(false)
            every { startupSplashEnabled } returns flowOf(true)
        }
        coEvery { profileDataStore.setActiveProfile(any()) } answers { storedId.value = firstArg() }
        val manager = ProfileManager(profileDataStore, mockk(relaxed = true), emptySet(), mockk<Context>(relaxed = true))
        manager.profiles.first { it.size == 3 }
        // The manager keeps the trailing flow it was built with; a new read sees the disk.
        every { profileDataStore.activeProfileId } returns storedId
        return manager
    }

    private fun profile(id: Int) = UserProfile(id = id, name = "Profile $id", avatarColorHex = "#1E88E5")
}
