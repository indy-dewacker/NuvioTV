package com.nuvio.tv.ui.screens.home

import androidx.compose.runtime.mutableStateOf
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ModernHomeStoresTest {

    @Test
    fun `extractYearText formats both LocalDate and OffsetDateTime identically and falls back cleanly`() {
        val localDate = extractYearText(
            type = ContentType.MOVIE,
            releaseInfo = "2024",
            released = "2024-03-15",
            showFullDate = true
        )
        val offsetDateTime = extractYearText(
            type = ContentType.MOVIE,
            releaseInfo = "2024",
            released = "2024-03-15T00:00:00.000Z",
            showFullDate = true
        )
        assertNotNull(localDate)
        assertEquals(localDate, offsetDateTime)
        val cachedSecond = extractYearText(
            type = ContentType.MOVIE,
            releaseInfo = "2024",
            released = "2024-03-15",
            showFullDate = true
        )
        assertSame(localDate, cachedSecond)
        assertEquals(
            "2022-2025",
            extractYearText(ContentType.SERIES, "2022-2025", "2022-01-01", showFullDate = true)
        )
    }

    @Test
    fun `TargetFocusStore flips only previous and incoming focus target slots`() {
        val store = TargetFocusStore()
        val slot0 = mutableStateOf(false)
        val slot1 = mutableStateOf(false)
        val slot2 = mutableStateOf(false)
        store.register(TargetFocusStore.slotKey("rowA", 0), slot0)
        store.register(TargetFocusStore.slotKey("rowA", 1), slot1)
        store.register(TargetFocusStore.slotKey("rowB", 0), slot2)

        store.updateTargets(TargetFocusStore.slotKey("rowA", 0), null)
        assertTrue(slot0.value)
        assertFalse(slot1.value)
        assertFalse(slot2.value)

        store.updateTargets(TargetFocusStore.slotKey("rowA", 1), TargetFocusStore.slotKey("rowB", 0))
        assertFalse(slot0.value)
        assertTrue(slot1.value)
        assertTrue(slot2.value)
    }
}
