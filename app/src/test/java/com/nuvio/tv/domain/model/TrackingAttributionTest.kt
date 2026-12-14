package com.nuvio.tv.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackingAttributionTest {
    @Test
    fun `resolver selects matching provider and content`() {
        val result = resolveTrackingAttribution(
            contentId = "tt123",
            providerId = "anilist",
            items = sequenceOf(
                attributedItem("tt123", "other", "https://example.com/movies/123"),
                attributedItem("tt123", "anilist", "https://anilist.co/anime/456"),
                attributedItem("tt999", "anilist", "https://anilist.co/anime/999")
            )
        )

        assertEquals("anilist", result?.providerId)
        assertEquals("anilist:456", result?.providerItemId)
        assertEquals("https://anilist.co/anime/456", result?.sourceUrl)
    }

    @Test
    fun `resolver ignores missing and blank attribution`() {
        assertNull(
            resolveTrackingAttribution(
                contentId = "tt123",
                providerId = "anilist",
                items = sequenceOf(
                    attributedItem("tt123", "anilist", " "),
                    attributedItem("tt999", "anilist", "https://anilist.co/anime/999")
                )
            )
        )
    }

    private fun attributedItem(
        contentId: String,
        providerId: String,
        sourceUrl: String?
    ): TrackingAttributedItem = object : TrackingAttributedItem {
        override val trackingContentId = contentId
        override val trackingProviderId = providerId
        override val trackingProviderItemId = "anilist:456"
        override val trackingSourceUrl = sourceUrl
    }
}
