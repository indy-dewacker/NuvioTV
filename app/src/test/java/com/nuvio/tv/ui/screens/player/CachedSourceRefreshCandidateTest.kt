package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CachedSourceRefreshCandidateTest {
    private val failedUrl = "https://cdn.example.com/dld/old?token=expired"
    private val expected = CachedSourceIdentity(
        addonName = "Torrents",
        streamName = "4K",
        filename = null,
        bingeGroup = null
    )

    private fun stream(
        name: String = "4K",
        url: String? = null,
        addonName: String = "Torrents",
        filename: String? = null,
    ) = Stream(
        name = name,
        title = null,
        description = null,
        url = url,
        ytId = null,
        infoHash = null,
        fileIdx = null,
        externalUrl = null,
        behaviorHints = filename?.let {
            StreamBehaviorHints(notWebReady = null, bingeGroup = null, countryWhitelist = null, proxyHeaders = null, filename = it)
        },
        addonName = addonName,
        addonLogo = null
    )

    @Test
    fun streamWithoutAUrlIsNotACandidate() {
        val noUrl = stream()

        assertNull(findCachedSourceRefreshCandidate(listOf(noUrl), failedUrl, expected))
    }

    @Test
    fun addonStreamWithTheFailedUrlIsSkipped() {
        val same = stream(url = failedUrl)

        assertNull(findCachedSourceRefreshCandidate(listOf(same), failedUrl, expected))
    }

    @Test
    fun sameFilenameWinsOverAnotherStreamWithTheSameName() {
        val other = stream(url = "https://example.com/other.mkv")
        val same = stream(name = "4K HDR", url = "https://example.com/same.mkv", filename = "Movie.mkv")

        val candidate = findCachedSourceRefreshCandidate(
            listOf(other, same),
            failedUrl,
            expected.copy(streamName = null, filename = "Movie.mkv")
        )

        assertEquals(same, candidate)
    }

    @Test
    fun otherAddonIsNeverACandidate() {
        val other = stream(url = "https://other.example/new.mkv", addonName = "Other")

        assertNull(findCachedSourceRefreshCandidate(listOf(other), failedUrl, expected))
    }
}
