package com.nuvio.tv.ui.screens.player

import android.net.Uri
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.nuvio.tv.data.local.InternalPlayerEngine
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.domain.model.Stream
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Drives the real rebuild (release, then initialize) up to where it reads the player settings. */
class PlayerRecoveryPauseTest {
    private data class Rebuild(val paused: Boolean, val positionMs: Long?)

    private val rebuilds = mutableListOf<Rebuild>()
    private val uiState = MutableStateFlow(PlayerUiState())
    private var userPaused = false
    private var enforceAutoplay = true
    private var safeAudioActive = false
    private var pcmForced = false
    private var exoPlayer: ExoPlayer? = null

    @After
    fun tearDown() = unmockkAll()

    @Test
    fun `a socket timeout while paused rebuilds paused at the position and play starts it`() = runTest {
        val controller = controller()
        userPaused = true

        controller.retryCurrentStreamAfterTimeout(fromPositionMs = 600_000L)
        runCurrent()

        assertEquals(listOf(Rebuild(paused = true, positionMs = 600_000L)), rebuilds)

        val player = readyPausedPlayer()
        exoPlayer = player
        controller.onEvent(PlayerEvent.OnPlayPause, showPlaybackControls = false)
        verify(exactly = 1) { player.play() }
        assertFalse(userPaused)
    }

    @Test
    fun `a socket timeout while playing rebuilds playing at the position`() = runTest {
        val controller = controller()

        controller.retryCurrentStreamAfterTimeout(fromPositionMs = 600_000L)
        runCurrent()

        assertEquals(listOf(Rebuild(paused = false, positionMs = 600_000L)), rebuilds)
        assertTrue(enforceAutoplay)
    }

    @Test
    fun `every audio fallback step while paused rebuilds paused`() = runTest {
        val controller = controller()
        userPaused = true

        assertTrue(controller.tryNextAudioFallbackStep(600_000L))
        runCurrent()
        safeAudioActive = true
        assertTrue(controller.tryNextAudioFallbackStep(600_000L))
        runCurrent()
        pcmForced = true
        assertTrue(controller.tryNextAudioFallbackStep(600_000L))
        runCurrent()

        assertEquals(List(3) { Rebuild(paused = true, positionMs = 600_000L) }, rebuilds)
        assertEquals(setOf(URL), controller.audioDisabledForcedStreamUrls)
    }

    @Test
    fun `a 416 while paused rebuilds paused at the start`() = runTest {
        val controller = controller()
        userPaused = true
        uiState.value = uiState.value.copy(pendingSeekPosition = 600_000L)

        controller.retryCurrentStreamFromStartAfter416()
        runCurrent()

        assertEquals(listOf(Rebuild(paused = true, positionMs = null)), rebuilds)
    }

    @Test
    fun `the other automatic retries while paused rebuild paused`() = runTest {
        val controller = controller()
        val retries = listOf<PlayerRuntimeController.(Long) -> Unit>(
            { retryCurrentStreamAfterUnexpectedNpe(it) },
            { retryCurrentStreamAfterMediaPeriodHolderCrash(it) },
            { retryCurrentStreamWithDolbyVisionFallback(it) },
            { retryCurrentStreamWithDv7Mode1Fallback(it) },
            { retryCurrentStreamWithVc1TrackSelectionBypass(it) },
        )

        retries.forEach { retry ->
            userPaused = true
            controller.retry(600_000L)
            runCurrent()
        }

        assertEquals(List(5) { Rebuild(paused = true, positionMs = 600_000L) }, rebuilds)
    }

    @Test
    fun `a second recovery before the rebuilt player is ready keeps the position`() = runTest {
        val controller = controller()

        controller.retryCurrentStreamAfterTimeout(fromPositionMs = 600_000L)
        runCurrent()
        // The rebuilt player has not sought yet, so it reports 0.
        controller.retryCurrentStreamAfterUnexpectedNpe(fromPositionMs = 0L)
        runCurrent()

        assertEquals(listOf<Long?>(600_000L, 600_000L), rebuilds.map { it.positionMs })
    }

    @Test
    fun `a recovery at position 0 after the seek was applied rebuilds at the start`() = runTest {
        val controller = controller()
        controller.retryCurrentStreamAfterTimeout(fromPositionMs = 600_000L)
        runCurrent()
        // The player became ready and sought; the viewer then went back to the start.
        uiState.value = uiState.value.copy(pendingSeekPosition = null)

        controller.retryCurrentStreamAfterUnexpectedNpe(fromPositionMs = 0L)
        runCurrent()

        assertEquals(null, rebuilds.last().positionMs)
    }

    @Test
    fun `two recoveries in a row stay paused`() = runTest {
        val controller = controller()
        userPaused = true

        controller.retryCurrentStreamAfterTimeout(600_000L)
        runCurrent()
        controller.retryCurrentStreamAfterUnexpectedNpe(600_000L)
        runCurrent()

        assertEquals(listOf(true, true), rebuilds.map { it.paused })
    }

    @Test
    fun `play pressed after a paused recovery makes the next recovery play`() = runTest {
        val controller = controller()
        userPaused = true
        controller.retryCurrentStreamAfterTimeout(600_000L)
        runCurrent()

        exoPlayer = readyPausedPlayer()
        controller.onEvent(PlayerEvent.OnPlayPause, showPlaybackControls = false)
        exoPlayer = null
        controller.retryCurrentStreamAfterTimeout(600_000L)
        runCurrent()

        assertEquals(listOf(true, false), rebuilds.map { it.paused })
    }

    @Test
    fun `play without audio starts playing when the video was paused`() = runTest {
        val controller = controller()
        userPaused = true

        controller.onEvent(PlayerEvent.OnPlayWithoutAudio)
        runCurrent()

        assertEquals(listOf(false), rebuilds.map { it.paused })
        assertEquals(setOf(URL), controller.audioDisabledForcedStreamUrls)
    }

    @Test
    fun `retry starts playing when the video was paused`() = runTest {
        val controller = controller()
        userPaused = true

        controller.onEvent(PlayerEvent.OnRetry)
        runCurrent()

        assertEquals(listOf(false), rebuilds.map { it.paused })
    }

    @Test
    fun `another source or episode starts playing when the video was paused`() = runTest {
        val controller = controller()

        userPaused = true
        controller.switchToSourceStream(stream())
        runCurrent()
        userPaused = true
        controller.switchToEpisodeStream(stream())
        runCurrent()

        // Each switch also reads the settings elsewhere, so there can be more than one entry a switch.
        assertTrue(rebuilds.size >= 2)
        assertTrue(rebuilds.none { it.paused })
    }

    /**
     * Tunneled video reports no first frame while paused. Without an assumed one the loading overlay
     * stays, and the start-up timeout swaps the paused source for another one that plays.
     */
    @Test
    fun `a paused tunneled rebuild assumes its first frame on ready without playing`() = runTest {
        val controller = controller()
        userPaused = true

        controller.retryCurrentStreamAfterTimeout(600_000L)
        runCurrent()

        val ready = PlayerStartupPlaybackPolicy.onStateReady(
            PlayerStartupPlaybackPolicy.ReadyState(
                shouldEnforceAutoplayOnFirstReady = enforceAutoplay,
                hasRenderedFirstFrame = false,
                userPausedManually = userPaused,
                startPaused = true,
                isTunneledPlayback = true
            )
        )
        assertTrue(ready.nextState.hasRenderedFirstFrame)
        assertEquals(
            PlayerStartupPlaybackPolicy.ReadyAction.TunneledFirstReady(setPlayWhenReady = false, callPlay = false),
            ready.action
        )
    }

    private fun readyPausedPlayer(): ExoPlayer = mockk<ExoPlayer>(relaxed = true).also { player ->
        every { player.playbackState } returns Player.STATE_READY
        every { player.isPlaying } returns false
        every { player.playWhenReady } returns false
    }

    private fun TestScope.controller(): PlayerRuntimeController {
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns mockk(relaxed = true)
        // Every rebuild reads the settings once; it stops there, so no real player is built.
        val settingsStore = mockk<PlayerSettingsDataStore>(relaxed = true)
        every { settingsStore.playerSettings } returns flow<PlayerSettings> {
            rebuilds += Rebuild(paused = userPaused, positionMs = uiState.value.pendingSeekPosition)
            awaitCancellation()
        }
        val controller = mockk<PlayerRuntimeController>(relaxed = true)
        every { controller.scope } returns backgroundScope
        every { controller._uiState } returns uiState
        every { controller._playbackTimeline } returns MutableStateFlow(PlaybackTimelineState())
        every { controller.playerSettingsDataStore } returns settingsStore
        every { controller.currentInternalPlayerEngine } returns InternalPlayerEngine.EXOPLAYER
        every { controller.currentStreamUrl } returns URL
        every { controller.currentHeaders } returns emptyMap()
        every { controller._exoPlayer } answers { exoPlayer }
        every { controller.sourceStreamsScope } returns null
        every { controller.streamName } returns "Source"
        every { controller.currentVideoTrackIsLikelyVc1 } returns false
        every { controller.timeoutRecoveryAttempts } returns 0
        every { controller.hasRetriedCurrentStreamAfter416 } returns false
        every { controller.safeAudioForcedStreamUrls } returns mutableSetOf()
        val audioDisabledUrls = mutableSetOf<String>()
        every { controller.audioDisabledForcedStreamUrls } returns audioDisabledUrls
        every { controller.isSafeAudioModeActiveForCurrentPlayback } answers { safeAudioActive }
        every { controller.hasTriedAudioPcmFallback } answers { pcmForced }
        every { controller.isAudioDisabledForCurrentPlayback } returns false

        every { controller.userPausedManually } answers { userPaused }
        every { controller.userPausedManually = any() } answers { userPaused = firstArg() }
        every { controller.shouldEnforceAutoplayOnFirstReady } answers { enforceAutoplay }
        every { controller.shouldEnforceAutoplayOnFirstReady = any() } answers { enforceAutoplay = firstArg() }
        return controller
    }

    private fun stream() = Stream(
        name = "Other",
        title = null,
        description = null,
        url = "https://example.test/other.mkv",
        ytId = null,
        externalUrl = null,
        behaviorHints = null,
        addonName = "Addon",
        addonLogo = null
    )

    private companion object {
        const val URL = "https://example.test/video.mkv"
    }
}
