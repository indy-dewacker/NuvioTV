package com.nuvio.tv

import org.junit.Assert.assertEquals
import org.junit.Test

class StartupSurfaceTest {

    private fun resolve(
        profilesLoaded: Boolean = true,
        profileCount: Int,
        profileSelectedThisSession: Boolean = false,
        rememberLastProfile: Boolean = false,
        hasEverSelectedProfile: Boolean = false,
        profileSwitchedManually: Boolean = false,
        preferencesLoaded: Boolean = true,
        needsEssentialAddonSetup: Boolean = false
    ) = resolveStartupSurface(
        profilesLoaded = profilesLoaded,
        profileCount = profileCount,
        profileSelectedThisSession = profileSelectedThisSession,
        rememberLastProfile = rememberLastProfile,
        hasEverSelectedProfile = hasEverSelectedProfile,
        profileSwitchedManually = profileSwitchedManually,
        preferencesLoaded = preferencesLoaded,
        needsEssentialAddonSetup = needsEssentialAddonSetup
    )

    @Test
    fun `fresh install with one profile goes straight to the main content`() {
        assertEquals(StartupSurface.MainContent, resolve(profileCount = 1))
    }

    @Test
    fun `two profiles with none picked this session show profile selection`() {
        assertEquals(StartupSurface.ProfileSelection, resolve(profileCount = 2))
    }

    @Test
    fun `two profiles with remember last profile and an earlier pick go to the main content`() {
        assertEquals(
            StartupSurface.MainContent,
            resolve(profileCount = 2, rememberLastProfile = true, hasEverSelectedProfile = true)
        )
    }

    @Test
    fun `remember last profile without an earlier pick still shows profile selection`() {
        assertEquals(
            StartupSurface.ProfileSelection,
            resolve(profileCount = 2, rememberLastProfile = true, hasEverSelectedProfile = false)
        )
    }

    @Test
    fun `switching profile manually shows profile selection despite remember last profile`() {
        assertEquals(
            StartupSurface.ProfileSelection,
            resolve(
                profileCount = 2,
                rememberLastProfile = true,
                hasEverSelectedProfile = true,
                profileSwitchedManually = true
            )
        )
    }

    @Test
    fun `a profile picked this session goes to the main content`() {
        assertEquals(
            StartupSurface.MainContent,
            resolve(profileCount = 3, profileSelectedThisSession = true)
        )
    }

    @Test
    fun `nothing is decided until profile data has loaded`() {
        assertEquals(StartupSurface.Loading, resolve(profilesLoaded = false, profileCount = 1))
        assertEquals(StartupSurface.Loading, resolve(profilesLoaded = false, profileCount = 2))
    }

    @Test
    fun `profile selection does not wait for preferences`() {
        assertEquals(
            StartupSurface.ProfileSelection,
            resolve(profileCount = 2, preferencesLoaded = false)
        )
    }

    @Test
    fun `a resolved profile waits for its preferences`() {
        assertEquals(StartupSurface.Loading, resolve(profileCount = 1, preferencesLoaded = false))
    }

    @Test
    fun `essential mode without addons shows the addon setup`() {
        assertEquals(
            StartupSurface.Setup,
            resolve(profileCount = 1, needsEssentialAddonSetup = true)
        )
    }
}
