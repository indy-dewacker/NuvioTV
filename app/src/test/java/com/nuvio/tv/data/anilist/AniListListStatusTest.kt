package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.CardListStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AniListListStatusTest {
    private fun entry(mediaId: Long, mal: Long?, status: AniListStatus) = AniListEntry(
        mediaId = mediaId, idMal = mal, status = status, progress = 1, episodes = 12,
        format = "TV", updatedAtEpochSec = null
    )

    private val projection = AniListProgressProjection(
        listOf(
            entry(1, 21, AniListStatus.CURRENT),
            entry(2, 22, AniListStatus.REPEATING),
            entry(3, 23, AniListStatus.PLANNING),
            entry(4, 24, AniListStatus.PAUSED),
            entry(5, 25, AniListStatus.DROPPED),
            entry(6, null, AniListStatus.COMPLETED)
        )
    )

    @Test
    fun mapsEveryStatus() {
        assertEquals(CardListStatus.WATCHING, projection.listStatus("mal:21"))
        assertEquals(CardListStatus.REWATCHING, projection.listStatus("mal:22"))
        assertEquals(CardListStatus.PLANNING, projection.listStatus("mal:23"))
        assertEquals(CardListStatus.PAUSED, projection.listStatus("mal:24"))
        assertEquals(CardListStatus.DROPPED, projection.listStatus("mal:25"))
        assertEquals(CardListStatus.COMPLETED, projection.listStatus("anilist:6"))
    }

    @Test
    fun matchesByAnilistAliasAndIgnoresUnlisted() {
        assertEquals(CardListStatus.WATCHING, projection.listStatus("anilist:1"))
        assertNull(projection.listStatus("kitsu:1"))
        assertNull(projection.listStatus("tt0944947"))
        assertNull(AniListProgressProjection(emptyList()).listStatus("mal:21"))
    }
}
