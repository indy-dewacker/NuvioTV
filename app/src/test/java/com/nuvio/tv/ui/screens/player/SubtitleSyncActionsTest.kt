package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleSyncActionsTest {
    private fun panel(override: AutoSyncOverride? = null) =
        SubtitleSyncPanelState(subtitleUrl = "https://subs/a.srt", override = override)

    @Test
    fun `a synced subtitle only offers turning auto sync off`() {
        assertEquals(listOf(SubtitleSyncAction.DISABLE), subtitleSyncActions(panel()))
    }

    @Test
    fun `turned off subtitle only offers turning it back on`() {
        assertEquals(
            listOf(SubtitleSyncAction.ENABLE),
            subtitleSyncActions(panel(override = AutoSyncOverride.DISABLED)),
        )
    }
}
