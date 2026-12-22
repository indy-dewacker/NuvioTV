package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.ui.util.asStable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class HomeTextAndUndoTest {
    @Test
    fun `an open year range is closed and any other text stays`() {
        assertEquals("2026–present", extractYearOrRange("2026-", "%1\$s–present"))
        assertEquals("2026–present", extractYearOrRange(" 2026– ", "%1\$s–present"))
        assertEquals("2022-2025", extractYearOrRange("2022-2025", "%1\$s–present"))
        assertEquals("2026", extractYearOrRange("2026", "%1\$s–present"))
        assertEquals(null, extractYearOrRange(" ", "%1\$s–present"))
    }

    @Test
    fun `undo puts the card back where it was`() {
        val before = listOf(card("a"), card("b"), card("c"))
        val after = before.filterNot { it.contentId() == "b" }
        assertEquals(before, after.withRestored(before, "b"))
    }

    @Test
    fun `undo leaves a row that already shows the card again`() {
        val row = listOf(card("a"), card("b"))
        assertSame(row, row.withRestored(listOf(card("b"), card("a")), "b"))
    }

    @Test
    fun `undo fits a row that became shorter`() {
        val before = listOf(card("a"), card("b"), card("c"))
        assertEquals(listOf(card("c")), emptyList<ContinueWatchingItem>().withRestored(before, "c"))
    }

    @Test
    fun `hero extras add the score and only fill missing genres`() {
        val extras = HeroMetaExtras(malScore = 8.2, genres = listOf("Drama"))
        assertEquals(8.2, hero("Action").withExtras(extras).malScore!!, 0.0)
        assertEquals(listOf("Action"), hero("Action").withExtras(extras).genres.toList())
        assertEquals(listOf("Drama"), hero().withExtras(extras).genres.toList())
    }

    @Test
    fun `the hero counts to the planned total only when it is known and fits`() {
        val hero = hero().copy(episodeNumber = 11)
        assertEquals(11 to 24, hero.withExtras(HeroMetaExtras(plannedEpisodes = 24)).episodeOfTotal())
        assertEquals(null, hero.withExtras(HeroMetaExtras()).episodeOfTotal())
        assertEquals(null, hero.withExtras(HeroMetaExtras(plannedEpisodes = 10)).episodeOfTotal())
        assertEquals(null, hero().withExtras(HeroMetaExtras(plannedEpisodes = 24)).episodeOfTotal())
    }

    @Test
    fun `a folder summary fills a missing description only`() {
        val extras = HeroMetaExtras(summary = "A, B")
        assertEquals("A, B", hero().withExtras(extras).description)
        assertEquals("Own", hero().copy(description = "Own").withExtras(extras).description)
    }

    @Test
    fun `a folder names its first titles and says when there are more`() {
        val more = { shown: String -> "$shown and more" }
        assertEquals(null, folderSummary(listOf("", " "), more))
        assertEquals("A, B", folderSummary(listOf("A", "B", "A"), more))
        assertEquals("A, B, C, D and more", folderSummary(listOf("A", "B", "C", "D", "E"), more))
    }

    private fun hero(vararg genres: String) = HeroPreview(
        title = "T", logo = null, description = null, contentTypeText = null, yearText = null,
        genres = genres.toList().asStable(), poster = null, backdrop = null, imageUrl = null
    )

    private fun card(id: String) = ContinueWatchingItem.InProgress(
        WatchProgress(
            contentId = id, contentType = "series", name = id, poster = null, backdrop = null, logo = null,
            videoId = id, season = 1, episode = 1, episodeTitle = null, position = 1, duration = 10, lastWatched = 1
        )
    )
}
