package com.nuvio.tv.ui.screens.detail

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeasonTabsVisibilityTest {
    @Test
    fun `one season group hides the tabs`() {
        assertFalse(showsSeasonTabs(listOf(1)))
        assertFalse(showsSeasonTabs(listOf(0)))
        assertFalse(showsSeasonTabs(emptyList()))
    }

    @Test
    fun `two or more season groups show the tabs`() {
        assertTrue(showsSeasonTabs(listOf(0, 1)))
        assertTrue(showsSeasonTabs(listOf(1, 2)))
    }
}
