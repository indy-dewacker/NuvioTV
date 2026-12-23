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
    /**
     * Whether the title gets a bookmark. Known at once, while [state] first has to read the list, so
     * the whole-title watched button it replaces never shows in between.
     */
    fun offered(contentId: String): Flow<Boolean>

    /** Null when AniList cannot track the title: the bookmark is hidden. */
    fun state(contentId: String): Flow<BookmarkState?>

    /** How many episodes AniList plans for the title; null while unknown or when it is not on the list. */
    fun plannedEpisodes(contentId: String): Flow<Int?> = flowOf(null)

    /**
     * Returns at once; the work outlives the caller's screen. Completed also deletes the title's saved
     * playback positions, so it leaves Continue Watching (ADR-20261222-1729).
     */
    fun setStatus(contentId: String, status: CardListStatus, isMovie: Boolean)

    /** Deletes the whole list entry. Returns at once, like [setStatus]. */
    fun remove(contentId: String)
}

class DefaultAniListBookmark(
    private val auth: AniListAuthRepository,
    private val provider: AniListTrackingProgressProvider,
    private val submit: suspend (Int, String, AniListWriteEvent) -> Unit,
    /** Deletes the playback positions a profile saved for a movie or for every episode of a series. */
    private val clearPositions: suspend (profileId: Int, contentId: String) -> Unit,
    private val activeProfileId: StateFlow<Int>,
    private val scope: CoroutineScope
) : AniListBookmark {
    override fun offered(contentId: String): Flow<Boolean> {
        val ids = parseTrackingExternalIds(contentId)
        return auth.state.map { isAniListOwned(ids, it) }.distinctUntilChanged()
    }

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
            if (event is AniListWriteEvent.StatusSet && event.status == AniListStatus.COMPLETED) {
                // On its own: it neither waits for AniList nor holds up the write.
                val ids = provider.idsOf(contentId)
                scope.launch { ids.forEach { clearPositions(profileId, it) } }
            }
            try {
                submit(profileId, pick.entryKey, event)
            } finally {
                provider.pickSubmitted(pick)
            }
        }
    }
}
