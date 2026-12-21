package com.nuvio.tv.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsCatalogTest {

    @Test
    fun `primary profile sees the whole rail in group order`() {
        assertEquals(
            listOf(
                SettingsCategory.PROFILES,
                SettingsCategory.APPEARANCE,
                SettingsCategory.PLAYBACK,
                SettingsCategory.TRACKING,
                SettingsCategory.ADVANCED
            ),
            visibleSettingsCategories(isPrimaryProfile = true, isEssentialMode = false, isDebugBuild = true)
        )
    }

    @Test
    fun `secondary profile does not see profiles`() {
        val categories = visibleSettingsCategories(false, isEssentialMode = false, isDebugBuild = false)
        assertFalse(SettingsCategory.PROFILES in categories)
        assertEquals(SettingsCategory.APPEARANCE, categories.first())
    }

    @Test
    fun `rail never shows more than five entries`() {
        allCombinations().forEach { assertTrue(it.size <= 5) }
    }

    @Test
    fun `tracking is on the rail and opens directly`() {
        allCombinations().forEach { assertTrue(SettingsCategory.TRACKING in it) }
        assertTrue(settingsPages(SettingsCategory.TRACKING, false, false).isEmpty())
    }

    @Test
    fun `appearance and watching list their pages`() {
        assertEquals(
            listOf(SettingsPage.THEME, SettingsPage.LAYOUT),
            settingsPages(SettingsCategory.APPEARANCE, false, false)
        )
        assertEquals(
            listOf(SettingsPage.PLAYBACK, SettingsPage.CONTENT_DISCOVERY),
            settingsPages(SettingsCategory.PLAYBACK, true, false)
        )
    }

    @Test
    fun `debug page is only in debug builds outside essential mode`() {
        assertTrue(SettingsPage.DEBUG in settingsPages(SettingsCategory.ADVANCED, false, true))
        assertFalse(SettingsPage.DEBUG in settingsPages(SettingsCategory.ADVANCED, false, false))
        assertFalse(SettingsPage.DEBUG in settingsPages(SettingsCategory.ADVANCED, true, true))
        assertEquals(SettingsPage.ABOUT, settingsPages(SettingsCategory.ADVANCED, true, false).last())
    }

    @Test
    fun `each group is contiguous in every configuration`() {
        allCombinations().forEach { categories ->
            val runs = categories.map { it.group }.fold(mutableListOf<SettingsRailGroup>()) { acc, g ->
                if (acc.lastOrNull() != g) acc.add(g)
                acc
            }
            assertEquals(runs.distinct(), runs)
        }
    }

    @Test
    fun `dividers are placed only where the group changes`() {
        val categories = visibleSettingsCategories(true, isEssentialMode = false, isDebugBuild = false)
        assertFalse(categories.startsNewGroup(0))
        assertTrue(categories.startsNewGroup(categories.indexOf(SettingsCategory.TRACKING)))
    }

    private fun allCombinations(): List<List<SettingsCategory>> =
        listOf(true, false).flatMap { primary ->
            listOf(true, false).flatMap { essential ->
                listOf(true, false).map { debug -> visibleSettingsCategories(primary, essential, debug) }
            }
        }
}
