package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.CardListStatus
import com.nuvio.tv.core.tracking.parseTrackingExternalIds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** [status] null: the title is not on the list. [removalLosesData]: the entry has progress, a score or dates. */
data class BookmarkState(val status: CardListStatus?, val removalLosesData: Boolean)

interface AniListBookmark {
    /** Null when AniList cannot track the title: the bookmark is hidden. */
    fun state(contentId: String): Flow<BookmarkState?>

    /** How many episodes AniList plans for the title; null while unknown or when it is not on the list. */
    fun plannedEpisodes(contentId: String): Flow<Int?> = flowOf(null)

    /** Returns at once; the work outlives the caller's screen. */
    fun setStatus(contentId: String, status: CardListStatus, isMovie: Boolean)

    /** Deletes the whole list entry. Returns at once, like [setStatus]. */
    fun remove(contentId: String)
}

class DefaultAniListBookmark(
    private val auth: AniListAuthRepository,
    private val provider: AniListTrackingProgressProvider,
    private val submit: suspend (Int, String, AniListWriteEvent) -> Unit,
    private val activeProfileId: StateFlow<Int>,
    private val scope: CoroutineScope
) : AniListBookmark {
    override fun state(contentId: String): Flow<BookmarkState?> {
        val ids = parseTrackingExternalIds(contentId)
        if (ids.mal == null && ids.anilist == null) return flowOf(null)
        return combine(auth.state, provider.listEntry(contentId)) { account, entry ->
            if (!isAniListOwned(ids, account)) return@combine null
            BookmarkState(
                status = entry?.status?.toListStatus(),
                removalLosesData = entry != null && (entry.progress > 0 || entry.hasUserData)
            )
        }.distinctUntilChanged()
    }

    override fun plannedEpisodes(contentId: String): Flow<Int?> =
        provider.listEntry(contentId).map { it?.episodes }.distinctUntilChanged()

    override fun setStatus(contentId: String, status: CardListStatus, isMovie: Boolean) =
        write(contentId, AniListWriteEvent.StatusSet(status.toAniListStatus(), isMovie))

    override fun remove(contentId: String) = write(contentId, AniListWriteEvent.Removed)

    private fun write(contentId: String, event: AniListWriteEvent) {
        val profileId = activeProfileId.value
        // Undispatched: the pick shows before this call returns.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val account = auth.authScope(profileId) ?: return@launch
            val pick = provider.showPick(account.userId, contentId, event) ?: return@launch
            try {
                submit(profileId, pick.entryKey, event)
            } finally {
                provider.pickSubmitted(pick)
            }
        }
    }
}
