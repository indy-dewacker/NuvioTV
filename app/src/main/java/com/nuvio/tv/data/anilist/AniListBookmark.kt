package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.CardListStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** [status] null: the title is not on the list. [removalLosesData]: the entry has progress, a score or dates. */
data class BookmarkState(val status: CardListStatus?, val removalLosesData: Boolean)

interface AniListBookmark {
    /** Null when AniList cannot track the title: the bookmark is hidden. */
    fun state(contentId: String): Flow<BookmarkState?>

    /** Returns at once; the work outlives the caller's screen. */
    fun setStatus(contentId: String, status: CardListStatus, isMovie: Boolean)

    /** Deletes the whole list entry. Returns at once, like [setStatus]. */
    fun remove(contentId: String)
}

/** Stub until the state ticket: no title is trackable and a pick does nothing. */
class NoOpAniListBookmark : AniListBookmark {
    override fun state(contentId: String): Flow<BookmarkState?> = flowOf(null)

    override fun setStatus(contentId: String, status: CardListStatus, isMovie: Boolean) = Unit

    override fun remove(contentId: String) = Unit
}
