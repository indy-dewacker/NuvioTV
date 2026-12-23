package com.nuvio.tv.core.player

import android.app.Activity
import android.content.Intent
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The result shapes external players return, times in ms. */
class ExternalPlayerResultContractTest {

    @Test
    fun `a user exit with Int position and duration keeps both`() {
        assertEquals(
            ExternalPlayerResult(positionMs = 600_000, durationMs = 1_440_000, endedByUser = true),
            parse(intent("position" to 600_000, "duration" to 1_440_000, "end_by" to "user"))
        )
    }

    @Test
    fun `a VLC result with zero duration has no duration and counts as a user exit`() {
        assertEquals(
            ExternalPlayerResult(positionMs = 600_000, durationMs = null, endedByUser = true),
            parse(intent("extra_position" to 600_000L, "extra_duration" to 0L))
        )
    }

    @Test
    fun `only end_by completion is a completion without position or duration`() {
        assertEquals(
            ExternalPlayerResult(positionMs = 0, durationMs = null, endedByUser = false),
            parse(intent("end_by" to "playback_completion"))
        )
    }

    @Test
    fun `a completion whose position was reset to zero reports the end position`() {
        assertEquals(
            ExternalPlayerResult(positionMs = 1_440_000, durationMs = 1_440_000, endedByUser = false),
            parse(intent("position" to 0, "duration" to 1_440_000, "end_by" to "playback_completion"))
        )
    }

    @Test
    fun `an mpv-android OK result without extras is a completion`() {
        assertEquals(
            ExternalPlayerResult(positionMs = 0, durationMs = null, endedByUser = false),
            parse(intent(action = MPV_RESULT_ACTION))
        )
    }

    @Test
    fun `a canceled mpv-android result without extras is dropped`() {
        assertNull(parse(intent(action = MPV_RESULT_ACTION), resultCode = Activity.RESULT_CANCELED))
    }

    @Test
    fun `a user exit without a position is dropped`() {
        assertNull(parse(intent("end_by" to "user")))
    }

    @Test
    fun `a missing intent is dropped`() {
        assertNull(parse(null))
    }

    private fun parse(intent: Intent?, resultCode: Int = Activity.RESULT_OK): ExternalPlayerResult? =
        ExternalPlayerResultContract().parseResult(resultCode, intent)

    /** Like a real Intent, a getter for another type than the stored one returns the default. */
    private fun intent(vararg extras: Pair<String, Any>, action: String? = null): Intent {
        val values = extras.toMap()
        return mockk(relaxed = true) {
            every { this@mockk.action } returns action
            every { getStringExtra(any()) } answers { values[firstArg<String>()] as? String }
            every { getLongExtra(any(), any()) } answers { values[firstArg<String>()] as? Long ?: secondArg() }
            every { getIntExtra(any(), any()) } answers { values[firstArg<String>()] as? Int ?: secondArg() }
        }
    }

    private companion object {
        const val MPV_RESULT_ACTION = "is.xyz.mpv.MPVActivity.result"
    }
}
