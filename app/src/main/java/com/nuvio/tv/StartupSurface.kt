package com.nuvio.tv

/** What [MainActivity] shows once the app starts or the profile is switched. */
internal enum class StartupSurface {
    /** Profile data or the active profile's preferences are still loading. */
    Loading,
    ProfileSelection,
    /** The Essential-mode addon setup. */
    Setup,
    /** The nav host: experience-mode or layout selection on a first run, Home otherwise. */
    MainContent
}

/**
 * The startup rule. Profile selection shows when there is more than one profile and none was
 * picked this session, unless "remember last profile" picks the last one again. There is no
 * sign-in or account step (ADR-0006).
 */
internal fun resolveStartupSurface(
    profilesLoaded: Boolean,
    profileCount: Int,
    profileSelectedThisSession: Boolean,
    rememberLastProfile: Boolean,
    hasEverSelectedProfile: Boolean,
    profileSwitchedManually: Boolean,
    preferencesLoaded: Boolean,
    needsEssentialAddonSetup: Boolean
): StartupSurface {
    if (!profilesLoaded) return StartupSurface.Loading
    val profilePicked = profileSelectedThisSession ||
        shouldAutoSelectLastProfile(rememberLastProfile, hasEverSelectedProfile, profileSwitchedManually)
    return when {
        profileCount > 1 && !profilePicked -> StartupSurface.ProfileSelection
        !preferencesLoaded -> StartupSurface.Loading
        needsEssentialAddonSetup -> StartupSurface.Setup
        else -> StartupSurface.MainContent
    }
}

/** "Remember last profile" reopens the last profile, except after the user asked to switch. */
internal fun shouldAutoSelectLastProfile(
    rememberLastProfile: Boolean,
    hasEverSelectedProfile: Boolean,
    profileSwitchedManually: Boolean
): Boolean = rememberLastProfile && hasEverSelectedProfile && !profileSwitchedManually
