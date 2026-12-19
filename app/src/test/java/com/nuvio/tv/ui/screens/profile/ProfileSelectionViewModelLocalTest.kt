package com.nuvio.tv.ui.screens.profile

import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.profile.ProfileSettingsCopier
import com.nuvio.tv.core.sync.ProfileSettingsSyncService
import com.nuvio.tv.core.sync.ProfileSyncService
import com.nuvio.tv.data.local.ThemeDataStore
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.screens.settings.ProfileSettingsViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileSelectionViewModelLocalTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val storedProfiles = MutableStateFlow(listOf(UserProfile(1, "Main", "#1E88E5")))
    private val profileManager = mockk<ProfileManager> {
        every { profiles } returns storedProfiles
        every { activeProfileId } returns MutableStateFlow(1)
        every { canCreateProfile } returns true
        coEvery { createProfile(any(), any(), any(), any(), any()) } answers {
            UserProfile(2, firstArg(), secondArg()).also { storedProfiles.value = storedProfiles.value + it }
        }
        coEvery { updateProfile(any()) } answers {
            val updated = firstArg<UserProfile>()
            storedProfiles.value = storedProfiles.value.map { if (it.id == updated.id) updated else it }
            true
        }
        coEvery { deleteProfile(any()) } answers {
            storedProfiles.value = storedProfiles.value.filterNot { it.id == firstArg<Int>() }
            true
        }
    }
    private val copier = mockk<ProfileSettingsCopier> {
        coEvery { copy(any(), any(), any()) } returns Result.success(Unit)
    }
    private val themeDataStore = mockk<ThemeDataStore> {
        every { observeThemeForProfile(any()) } returns flowOf(null)
    }

    private fun viewModel() = ProfileSelectionViewModel(profileManager, copier, themeDataStore)

    @Test
    fun `creating renaming and deleting a profile only changes the local profile list`() = runTest(mainDispatcherRule.dispatcher) {
        val viewModel = viewModel()

        var created: CreateProfileResult? = null
        viewModel.createProfile(name = "Mika", avatarColorHex = "#E91E63") { created = it }
        advanceUntilIdle()
        assertEquals(UserProfile(2, "Mika", "#E91E63"), (created as CreateProfileResult.Created).profile)
        assertEquals(listOf("Main", "Mika"), storedProfiles.value.map { it.name })

        viewModel.updateProfile(UserProfile(2, "Mika Chan", "#E91E63"))
        advanceUntilIdle()
        assertEquals(listOf("Main", "Mika Chan"), storedProfiles.value.map { it.name })

        viewModel.deleteProfile(2)
        advanceUntilIdle()
        assertEquals(listOf("Main"), storedProfiles.value.map { it.name })
    }

    @Test
    fun `profile settings creates renames and deletes profiles only in the local list`() = runTest(mainDispatcherRule.dispatcher) {
        val viewModel = ProfileSettingsViewModel(profileManager)

        viewModel.createProfile(
            name = "Mika",
            avatarColorHex = "#E91E63",
            usesPrimaryAddons = false,
            usesPrimaryPlugins = false
        )
        advanceUntilIdle()
        assertEquals(listOf("Main", "Mika"), storedProfiles.value.map { it.name })

        viewModel.updateProfile(UserProfile(2, "Mika Chan", "#E91E63"))
        advanceUntilIdle()
        assertEquals(listOf("Main", "Mika Chan"), storedProfiles.value.map { it.name })

        viewModel.deleteProfile(2)
        advanceUntilIdle()
        assertEquals(listOf("Main"), storedProfiles.value.map { it.name })
    }

    @Test
    fun `creating a profile from another profile copies settings locally`() = runTest(mainDispatcherRule.dispatcher) {
        val viewModel = viewModel()

        var created: CreateProfileResult? = null
        viewModel.createProfile(
            name = "Mika",
            avatarColorHex = "#E91E63",
            copyFromProfileId = 1,
            copyProviderCredentials = true
        ) { created = it }
        advanceUntilIdle()

        assertTrue((created as CreateProfileResult.Created).settingsCopyResult!!.isSuccess)
        coVerify(exactly = 1) { copier.copy(1, 2, true) }
    }

    @Test
    fun `profile view models take no sync service`() {
        val forbidden = setOf(ProfileSyncService::class.java, ProfileSettingsSyncService::class.java)
        listOf(ProfileSelectionViewModel::class.java, ProfileSettingsViewModel::class.java).forEach { type ->
            val parameterTypes = type.constructors.flatMap { it.parameterTypes.toList() }
            assertTrue("${type.simpleName} has no constructor", type.constructors.isNotEmpty())
            assertFalse(
                "${type.simpleName} depends on a sync service: $parameterTypes",
                parameterTypes.any { it in forbidden }
            )
        }
    }
}
