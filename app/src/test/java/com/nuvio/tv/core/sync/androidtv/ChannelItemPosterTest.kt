package com.nuvio.tv.core.sync.androidtv

import com.nuvio.tv.data.local.CachedInProgressItem
import com.nuvio.tv.data.local.CachedNextUpItem
import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelItemPosterTest {

    @Test
    fun `in-progress channel item keeps the addon poster unchanged`() {
        val item = CachedInProgressItem(
            contentId = "mal:1", contentType = "series", name = "Show",
            poster = "https://aio.example/poster/1.jpg", backdrop = "https://aio.example/bg/1.jpg",
            logo = null, videoId = "mal:1:1:2", season = 1, episode = 2, episodeTitle = null,
            position = 10L, duration = 100L, lastWatched = 5L, progressPercent = null
        )

        val progress = item.toWatchProgress(useEpisodeThumbnails = false)

        assertEquals("https://aio.example/poster/1.jpg", progress.poster)
        assertEquals("https://aio.example/bg/1.jpg", progress.backdrop)
    }

    @Test
    fun `next-up channel item keeps the addon poster unchanged`() {
        val item = CachedNextUpItem(
            contentId = "mal:2", contentType = "series", name = "Other",
            poster = "https://aio.example/poster/2.jpg", backdrop = "https://aio.example/bg/2.jpg",
            logo = null, videoId = "mal:2:1:3", season = 1, episode = 3, episodeTitle = null,
            thumbnail = null, lastWatched = 7L, sortTimestamp = 7L
        )

        val progress = item.toWatchProgress(useEpisodeThumbnails = false)

        assertEquals("https://aio.example/poster/2.jpg", progress.poster)
        assertEquals("https://aio.example/bg/2.jpg", progress.backdrop)
    }
}
