package com.nuvio.tv.ui.screens.settings

internal enum class SettingsRailGroup {
    YOU,
    LOOK,
    WATCH,
    SERVICES,
    SYSTEM
}

/** The entries on the rail. Everything else in Settings is a [SettingsPage] under one of these. */
internal enum class SettingsCategory(val group: SettingsRailGroup) {
    PROFILES(SettingsRailGroup.YOU),
    APPEARANCE(SettingsRailGroup.LOOK),
    PLAYBACK(SettingsRailGroup.WATCH),
    TRACKING(SettingsRailGroup.SERVICES),
    ADVANCED(SettingsRailGroup.SYSTEM)
}

/** A page opened from a rail entry that holds more than one. */
internal enum class SettingsPage {
    THEME,
    LAYOUT,
    PLAYBACK,
    CONTENT_DISCOVERY,
    ADVANCED,
    ABOUT,
    DEBUG,
    ANIME_SKIP
}

internal fun visibleSettingsCategories(
    isPrimaryProfile: Boolean,
    @Suppress("UNUSED_PARAMETER") isEssentialMode: Boolean,
    @Suppress("UNUSED_PARAMETER") isDebugBuild: Boolean
): List<SettingsCategory> = SettingsCategory.entries.filter { category ->
    category != SettingsCategory.PROFILES || isPrimaryProfile
}

/**
 * The pages a rail entry lists. Two or more mean the entry opens a list of them first; fewer mean
 * the entry is the page. Tracking lists none: it opens AniList directly and reaches Anime Skip
 * from a row of its own.
 */
internal fun settingsPages(
    category: SettingsCategory,
    isEssentialMode: Boolean,
    isDebugBuild: Boolean
): List<SettingsPage> = when (category) {
    SettingsCategory.APPEARANCE -> listOf(SettingsPage.THEME, SettingsPage.LAYOUT)
    SettingsCategory.PLAYBACK -> listOf(SettingsPage.PLAYBACK, SettingsPage.CONTENT_DISCOVERY)
    SettingsCategory.ADVANCED -> buildList {
        add(SettingsPage.ADVANCED)
        add(SettingsPage.ABOUT)
        if (isDebugBuild && !isEssentialMode) add(SettingsPage.DEBUG)
    }
    SettingsCategory.PROFILES, SettingsCategory.TRACKING -> emptyList()
}

internal fun List<SettingsCategory>.startsNewGroup(index: Int): Boolean =
    index > 0 && this[index - 1].group != this[index].group
