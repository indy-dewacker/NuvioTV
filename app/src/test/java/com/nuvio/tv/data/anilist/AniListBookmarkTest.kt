package com.nuvio.tv.data.anilist

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.di.AniListModule
import com.nuvio.tv.core.tracking.CardListStatus
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AniListBookmarkTest {
    private val stores = InMemoryQueueStores()

    @Test
    fun `the bound stub reports a title as not trackable and ignores picks`() = runTest {
        val bookmark = AniListModule.bookmark()

        bookmark.setStatus("mal:52991", CardListStatus.PLANNING, isMovie = false)
        bookmark.remove("mal:52991")

        assertEquals(listOf<BookmarkState?>(null), bookmark.state("mal:52991").toList())
    }

    @Test
    fun `a queue without its own pending writes lists none`() = runTest {
        assertEquals(listOf(emptyList<AniListQueuedWrite>()), EmptyAniListWriteQueue().pendingWrites.toList())
    }

    @Test
    fun `status and removal events are read back from storage`() = runTest {
        val storage = stores.storage()
        val status = AniListQueuedWrite("mal:5114", 100L, AniListWriteEvent.StatusSet(AniListStatus.PAUSED), "a")
        val removed = AniListQueuedWrite("mal:21", 100L, AniListWriteEvent.Removed, "b")

        storage.put(1, status)
        storage.put(1, removed)

        assertEquals(listOf(status, removed), storage.read(1))
    }

    @Test
    fun `a queue stored before these events still reads back`() = runTest {
        val storage = stores.storage()
        storage.read(1)
        stores.stores.getValue(1).edit { preferences ->
            preferences[stringPreferencesKey("pending_writes")] =
                """[{"entryKey":"mal:5114","userId":100,"event":{"type":"watched","episode":3},"submissionId":"a"},""" +
                    """{"entryKey":"mal:21","userId":100,"event":{"type":"unmarked","episode":5},"submissionId":"b"}]"""
        }

        assertEquals(
            listOf(
                AniListQueuedWrite("mal:5114", 100L, AniListWriteEvent.Watched(3), "a"),
                AniListQueuedWrite("mal:21", 100L, AniListWriteEvent.Unmarked(5), "b")
            ),
            storage.read(1)
        )
    }

    @Test
    fun `status and removal events plan no write yet`() {
        val media = AniListMedia(
            id = 10,
            idMal = 1,
            episodes = 12,
            format = "TV",
            listEntry = AniListEntry(10, 1, AniListStatus.CURRENT, 3, 12, "TV", null, listEntryId = 11, hasStartDate = true)
        )

        assertNull(planAniListWrite(AniListWriteEvent.StatusSet(AniListStatus.PAUSED), media))
        assertNull(planAniListWrite(AniListWriteEvent.Removed, media))
    }
}
