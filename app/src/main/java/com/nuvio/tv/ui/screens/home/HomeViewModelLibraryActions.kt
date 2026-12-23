package com.nuvio.tv.ui.screens.home

import android.util.Log
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.tracking.CardListStatus
import com.nuvio.tv.core.tracking.buildTrackingMediaReference
import com.nuvio.tv.data.anilist.BookmarkState
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.model.isSeriesLikeType
import com.nuvio.tv.ui.screens.detail.AniListUnmarkRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

fun HomeViewModel.bookmarkState(contentId: String): Flow<BookmarkState?> = aniListBookmark.state(contentId)

fun HomeViewModel.bookmarkOffered(contentId: String): Flow<Boolean> = aniListBookmark.offered(contentId)

fun HomeViewModel.setBookmarkStatus(item: MetaPreview, status: CardListStatus) {
    aniListBookmark.setStatus(item.id, status, isMovie = item.apiType.equals("movie", ignoreCase = true))
}

fun HomeViewModel.removeBookmark(contentId: String) {
    aniListBookmark.remove(contentId)
}

fun HomeViewModel.togglePosterMovieWatched(item: MetaPreview) {
    if (isSeriesLikeType(item.apiType)) return
    val statusKey = homeItemStatusKey(item.id, item.apiType)
    if (statusKey in _uiState.value.movieWatchedPending) return

    _uiState.update { state ->
        state.copy(movieWatchedPending = state.movieWatchedPending + statusKey)
    }

    viewModelScope.launch {
        val currentlyWatched = _uiState.value.movieWatchedStatus[statusKey] == true
        runCatching {
            if (currentlyWatched) {
                watchProgressRepository.removeFromHistory(item.id, videoId = item.imdbId)
            } else {
                watchProgressRepository.markAsCompleted(buildCompletedMovieProgress(item))
            }
        }.onFailure { error ->
            Log.w(HomeViewModel.TAG, "Failed to toggle poster watched status for ${item.id}: ${error.message}")
        }
        _uiState.update { state ->
            state.copy(movieWatchedPending = state.movieWatchedPending - statusKey)
        }
    }
}

private fun buildCompletedMovieProgress(item: MetaPreview): WatchProgress {
    return WatchProgress(
        contentId = item.id,
        contentType = item.apiType,
        name = item.name,
        poster = item.poster,
        backdrop = item.backdropUrl,
        logo = item.logo,
        videoId = item.id,
        season = null,
        episode = null,
        episodeTitle = null,
        position = 1L,
        duration = 1L,
        lastWatched = System.currentTimeMillis(),
        progressPercent = 100f
    )
}

/** A series unmark from the card menu that waits for the user, because AniList stores a counter. */
val HomeViewModel.aniListUnmarkConfirmation: StateFlow<AniListUnmarkRequest?>
    get() = aniListUnmarkGate.pending

/** Runs the confirmed unmark. It only ever unmarks: a series no longer watched by then is left alone. */
fun HomeViewModel.confirmAniListUnmark() {
    aniListUnmarkGate.confirm() ?: return
    val item = heldSeriesUnmark ?: return
    if (_uiState.value.movieWatchedStatus[homeItemStatusKey(item.id, item.apiType)] != true) return
    togglePosterSeriesWatched(item, confirmedUnmark = true)
}

fun HomeViewModel.cancelAniListUnmark() {
    aniListUnmarkGate.cancel()
}

fun HomeViewModel.togglePosterSeriesWatched(item: MetaPreview) {
    togglePosterSeriesWatched(item, confirmedUnmark = false)
}

private fun HomeViewModel.togglePosterSeriesWatched(item: MetaPreview, confirmedUnmark: Boolean) {
    val isSeries = item.apiType.equals("series", ignoreCase = true) ||
        item.apiType.equals("tv", ignoreCase = true)
    if (!isSeries) return
    val statusKey = homeItemStatusKey(item.id, item.apiType)
    if (statusKey in _uiState.value.movieWatchedPending) return

    val currentlyWatched = _uiState.value.movieWatchedStatus[statusKey] == true

    // A mark shows at once. An unmark shows once it is clear that nothing has to be asked first.
    _uiState.update { state ->
        state.copy(
            movieWatchedPending = state.movieWatchedPending + statusKey,
            movieWatchedStatus = state.movieWatchedStatus + (statusKey to true)
        )
    }

    viewModelScope.launch {
        runCatching {
            if (currentlyWatched) {
                unmarkSeriesWatched(item, confirmedUnmark)
            } else {
                markSeriesWatched(item)
            }
        }.onFailure { error ->
            Log.w(HomeViewModel.TAG, "Failed to toggle series watched for ${item.id}: ${error.message}")
            // Revert optimistic update on failure
            _uiState.update { state ->
                state.copy(
                    movieWatchedStatus = state.movieWatchedStatus + (statusKey to currentlyWatched)
                )
            }
        }
        _uiState.update { state ->
            state.copy(movieWatchedPending = state.movieWatchedPending - statusKey)
        }
    }
}

private suspend fun HomeViewModel.markSeriesWatched(item: MetaPreview) {
    val episodes = fetchSeriesEpisodes(item)
    // Without episodes the only mark left is a show-level one, which trackers answer by marking
    // every episode watched. Fail instead so the optimistic badge is reverted.
    check(episodes.isNotEmpty()) { "No episodes found for ${item.id}" }

    val progressList = episodes.map { video ->
        WatchProgress(
            contentId = item.id,
            contentType = item.apiType,
            name = item.name,
            poster = item.poster,
            backdrop = item.backdropUrl,
            logo = item.logo,
            videoId = video.id,
            season = video.season,
            episode = video.episode,
            episodeTitle = video.title,
            position = 1L,
            duration = 1L,
            lastWatched = System.currentTimeMillis(),
            progressPercent = 100f
        )
    }
    watchProgressRepository.markAsCompletedBatch(progressList)
    fullyWatchedSeriesIds.updateWithValidation(
        fullyWatchedSeriesIds.fullyWatchedSeriesIds.value + item.id,
        setOf(item.id)
    )
}

private suspend fun HomeViewModel.unmarkSeriesWatched(item: MetaPreview, confirmed: Boolean) {
    val episodes = fetchSeriesEpisodes(item)
    if (!confirmed && holdsSeriesUnmark(item, episodes)) return
    val statusKey = homeItemStatusKey(item.id, item.apiType)
    _uiState.update { it.copy(movieWatchedStatus = it.movieWatchedStatus + (statusKey to false)) }
    if (episodes.isEmpty()) {
        watchProgressRepository.removeFromHistory(item.id, videoId = item.imdbId)
        return
    }

    watchProgressRepository.removeFromHistoryBatch(
        contentId = item.id,
        videoId = item.imdbId,
        episodes = episodes.map { Triple(it.season!!, it.episode!!, it.id) }
    )
    fullyWatchedSeriesIds.updateWithValidation(
        fullyWatchedSeriesIds.fullyWatchedSeriesIds.value - item.id,
        setOf(item.id)
    )
}

/** An episode id can name the AniList entry when the series id does not. */
private fun HomeViewModel.holdsSeriesUnmark(item: MetaPreview, episodes: List<Video>): Boolean {
    val request = AniListUnmarkRequest.Title(
        name = item.name,
        removesEntry = episodes.any { it.episode!! <= 1 }
    )
    val held = episodes.any { video ->
        aniListUnmarkGate.holds(
            buildTrackingMediaReference(
                contentType = "series",
                parentMetaId = item.id,
                videoId = video.id,
                seasonNumber = video.season,
                episodeNumber = video.episode
            ),
            request
        )
    }
    // A request already waiting keeps its own series.
    if (aniListUnmarkGate.pending.value === request) heldSeriesUnmark = item
    return held
}

private suspend fun HomeViewModel.fetchSeriesEpisodes(item: MetaPreview): List<Video> {
    val type = if (item.apiType.equals("tv", ignoreCase = true)) "series" else item.apiType
    var episodes: List<Video> = emptyList()
    metaRepository.getMetaFromPrimaryAddon(type, item.id)
        .collect { networkResult ->
            if (networkResult is com.nuvio.tv.core.network.NetworkResult.Success) {
                episodes = networkResult.data.watchableEpisodes()
            }
        }
    return episodes
}
