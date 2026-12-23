package com.nuvio.tv.ui.screens.detail

import com.nuvio.tv.core.tracking.TrackingMediaReference
import com.nuvio.tv.domain.model.Video
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate

/** An unmark in the detail screen that waits for the user, because AniList stores a counter. */
sealed interface AniListUnmarkRequest {
    /** Unmarking episode N sets the AniList progress to N-1, so later episodes go too. */
    data class Episode(val video: Video, val season: Int, val episode: Int) : AniListUnmarkRequest

    /**
     * Unmarking a season lowers the AniList progress to its lowest unmarked episode minus one;
     * [removesEntry] when that is episode 1, which removes the entry from the AniList list.
     */
    data class Season(val season: Int, val removesEntry: Boolean = false) : AniListUnmarkRequest

    /**
     * Unmarking a whole series from the hero; [removesEntry] as in [Season]. The series has no bookmark,
     * or it would have no watched button, but the ids of its episodes name the AniList entry.
     */
    data class Title(val name: String, val removesEntry: Boolean) : AniListUnmarkRequest
}

/**
 * Holds at most one unmark of an AniList-owned item until the user confirms it. Items AniList does
 * not own pass straight through. Confirm hands the request out once, so a double press writes at
 * most one removal.
 */
class AniListUnmarkGate(private val ownsWrite: (TrackingMediaReference) -> Boolean) {
    private val _pending = MutableStateFlow<AniListUnmarkRequest?>(null)
    val pending: StateFlow<AniListUnmarkRequest?> = _pending.asStateFlow()

    /** True when the unmark must wait for confirmation. A request while one waits is ignored. */
    fun holds(media: TrackingMediaReference, request: AniListUnmarkRequest): Boolean {
        if (!ownsWrite(media)) return false
        _pending.compareAndSet(null, request)
        return true
    }

    /** The waiting request, handed out once; null when none waits. */
    fun confirm(): AniListUnmarkRequest? = _pending.getAndUpdate { null }

    fun cancel() {
        _pending.value = null
    }
}
