package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.data.local.PlayerPreference
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.domain.model.Stream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceFallbackTest {
    private val settings = PlayerSettings(
        streamAutoPlayFallbackOnFailure = true,
        streamAutoPlayMode = StreamAutoPlayMode.FIRST_STREAM
    )
    private val candidates = (1..5).map { index -> stream(name = "Source $index", url = "https://example.com/source-$index.mkv") }

    private fun stream(
        name: String = "4K",
        url: String? = null
    ) = Stream(
        name = name,
        title = null,
        description = null,
        url = url,
        ytId = null,
        externalUrl = null,
        behaviorHints = null,
        addonName = "Test",
        addonLogo = null
    )

    @Test
    fun differentLinksHaveDifferentKeys() {
        assertNotEquals(
            stream(url = "https://example.com/a.mkv").sourceFallbackKey(),
            stream(url = "https://example.com/b.mkv").sourceFallbackKey()
        )
    }

    @Test
    fun fallbackAppliesOnlyWithAutoSelectionAndTheInternalPlayer() {
        val enabled = PlayerSettings(streamAutoPlayFallbackOnFailure = true, streamAutoPlayMode = StreamAutoPlayMode.FIRST_STREAM)

        assertTrue(enabled.streamAutoPlayFallbackActive)
        assertFalse(enabled.copy(streamAutoPlayMode = StreamAutoPlayMode.MANUAL).streamAutoPlayFallbackActive)
        assertFalse(enabled.copy(playerPreference = PlayerPreference.EXTERNAL).streamAutoPlayFallbackActive)
        assertFalse(enabled.copy(streamAutoPlayFallbackOnFailure = false).streamAutoPlayFallbackActive)
    }

    @Test
    fun nextCandidateIsTheFirstMatchNotTriedYet() {
        val next = next(candidates, triedKeys = setOf(candidates[0].sourceFallbackKey()))

        assertEquals(candidates[1], next)
    }

    @Test
    fun noCandidateWhenEverySourceWasTried() {
        assertNull(next(candidates, triedKeys = candidates.map { it.sourceFallbackKey() }.toSet()))
    }

    @Test
    fun regexModeOnlyFallsBackToMatchingSources() {
        val regexSettings = settings.copy(streamAutoPlayMode = StreamAutoPlayMode.REGEX_MATCH, streamAutoPlayRegex = "Source 3")

        assertEquals(candidates[2], next(candidates, settings = regexSettings))
    }

    private fun next(
        streams: List<Stream>,
        settings: PlayerSettings = this.settings,
        triedKeys: Set<String> = emptySet()
    ) = nextSourceFallbackCandidate(
        streams = streams,
        settings = settings,
        installedAddonNames = setOf("Test"),
        triedKeys = triedKeys
    )
}
