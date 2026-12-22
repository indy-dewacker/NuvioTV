package com.nuvio.tv

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchIntentReplayTest {

    @Test
    fun `fresh launch from the Continue Watching row is handled`() {
        assertTrue(isFreshLaunchIntent(hasSavedInstanceState = false, intentFlags = 0))
    }

    @Test
    fun `activity recreated after process death does not replay the launch`() {
        assertFalse(isFreshLaunchIntent(hasSavedInstanceState = true, intentFlags = 0))
    }

    @Test
    fun `relaunch from Recents does not replay the launch`() {
        assertFalse(
            isFreshLaunchIntent(
                hasSavedInstanceState = false,
                intentFlags = Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY or Intent.FLAG_ACTIVITY_NEW_TASK
            )
        )
    }

    @Test
    fun `cold-start tile opens its title for the first main content only`() {
        val launch = ColdStartTileLaunch("tt0944947")

        assertEquals("tt0944947", launch.consume(layoutChosen = true))
        assertNull(launch.consume(layoutChosen = true))
        assertNull(launch.consume(layoutChosen = true))
    }

    @Test
    fun `cold-start tile is used up by a profile that still has to choose a layout`() {
        val launch = ColdStartTileLaunch("tt0944947")

        assertNull(launch.consume(layoutChosen = false))
        assertNull(launch.consume(layoutChosen = true))
    }
}
