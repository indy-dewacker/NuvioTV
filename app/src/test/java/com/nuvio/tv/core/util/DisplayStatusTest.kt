package com.nuvio.tv.core.util

import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayStatusTest {
    private val clock = Clock.fixed(Instant.parse("2026-07-15T12:00:00Z"), ZoneOffset.UTC)

    @Test
    fun `hero keeps the catalog status until details arrive`() {
        assertEquals("Currently Airing", preview().displayStatus(details = null, clock = clock))
    }

    @Test
    fun `status from the details wins over the catalog status`() {
        assertEquals("Not yet aired", preview().displayStatus(details(status = "Not yet aired"), clock))
        assertEquals("Finished Airing", preview().displayStatus(details(status = "Finished Airing"), clock))
    }

    @Test
    fun `details without a status keep the catalog status`() {
        assertEquals("Currently Airing", preview().displayStatus(details(status = null), clock))
        assertEquals("Currently Airing", preview().displayStatus(details(status = " "), clock))
    }

    @Test
    fun `a future release date shows not yet aired on hero and detail screen`() {
        for (date in listOf("2026-07-16", "2026-10-01T00:00:00.000Z")) {
            assertEquals("Not yet aired", preview(released = date).displayStatus(null, clock))
            assertEquals("Not yet aired", preview().displayStatus(details(released = date), clock))
            assertEquals("Not yet aired", meta(released = date).displayStatus(clock))
        }
        assertEquals("Not yet aired", preview(releaseInfo = "2027").displayStatus(null, clock))
        assertEquals("Not yet aired", meta(releaseInfo = "2027").displayStatus(clock))
        assertEquals("Not yet aired", preview(status = null, released = "2026-07-16").displayStatus(null, clock))
    }

    @Test
    fun `no date, a past date or only the current year does not override the status`() {
        assertEquals("Currently Airing", meta().displayStatus(clock))
        for ((released, info) in listOf("2026-07-14" to null, null to "2026", null to "2026-", "" to "2024-2027")) {
            assertEquals("Currently Airing", preview(released = released, releaseInfo = info).displayStatus(null, clock))
            assertEquals("Currently Airing", meta(released = released, releaseInfo = info).displayStatus(clock))
        }
    }

    @Test
    fun `a past date in the details replaces a future catalog date`() {
        assertEquals(
            "Currently Airing",
            preview(released = "2026-12-31")
                .displayStatus(details(status = "Currently Airing", released = "2026-07-01"), clock)
        )
    }

    private fun details(status: String? = null, released: String? = null) =
        DetailReleaseStatus(status = status, released = released, releaseInfo = null)

    private fun preview(
        status: String? = "Currently Airing",
        released: String? = null,
        releaseInfo: String? = null
    ) = MetaPreview(
        id = "mal:1",
        type = ContentType.SERIES,
        name = "Akira (Shin Anime)",
        poster = null,
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = releaseInfo,
        genres = emptyList(),
        status = status,
        released = released
    )

    private fun meta(released: String? = null, releaseInfo: String? = null) = Meta(
        id = "mal:1",
        type = ContentType.SERIES,
        name = "Akira (Shin Anime)",
        poster = null,
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = releaseInfo,
        status = "Currently Airing",
        genres = emptyList(),
        runtime = null,
        director = emptyList(),
        cast = emptyList(),
        videos = emptyList(),
        country = null,
        awards = null,
        language = null,
        links = emptyList(),
        released = released
    )
}
