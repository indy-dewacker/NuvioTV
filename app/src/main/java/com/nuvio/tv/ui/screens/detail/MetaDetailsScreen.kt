package com.nuvio.tv.ui.screens.detail

import com.nuvio.tv.ui.util.isRtlLayout
import com.nuvio.tv.ui.components.LocalPlaybackAvailability
import com.nuvio.tv.ui.navigation.LocalDetailChildClosedEpoch
import com.nuvio.tv.ui.navigation.LocalDetailChildOverlayVisible
import android.widget.Toast

import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.NuvioMotion

import android.view.KeyEvent
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import com.nuvio.tv.ui.theme.NuvioColors
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewResponder
import androidx.compose.foundation.relocation.bringIntoViewResponder
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.Stable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.runtime.State
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.nuvio.tv.R
import com.nuvio.tv.core.tracking.CardListStatus
import com.nuvio.tv.data.anilist.BookmarkState
import com.nuvio.tv.ui.util.dpadVerticalFastScroll
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import com.nuvio.tv.ui.util.localizedGenreLabel
import com.nuvio.tv.ui.util.recompositionHighlighter
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.clip
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.crossfade
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.isSeriesLikeType
import com.nuvio.tv.domain.model.EpisodeOptionsOverlayStyle
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.resolveContentLanguage
import com.nuvio.tv.domain.model.NextToWatch
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.ui.components.ErrorState
import com.nuvio.tv.ui.components.MetaDetailsSkeleton
import com.nuvio.tv.ui.components.PlayManualOverrideDialog
import com.nuvio.tv.ui.components.SynopsisOverlay
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

private enum class RestoreTarget {
    HERO,
    EPISODE
}

private class DetailTapScroll {
    var rapidDown: Boolean = false
    var lastKey: Int = 0
    var lastDownAt: Long = 0L
}

private const val RAPID_DOWN_TAP_MS = 280L
private const val LOADING_SKELETON_DELAY_MS = 300L
private const val LEFT_GRADIENT_FADE_FRACTION = 0.78f

private data class DetailReturnEpisodeFocusRequest(
    val season: Int?,
    val episode: Int?,
    val allowSeasonAdvance: Boolean = true
)

private fun resolveDetailReturnEpisodeFocusTarget(
    meta: Meta,
    request: DetailReturnEpisodeFocusRequest?
): Video? {
    val requestedSeason = request?.season ?: return null
    val requestedEpisode = request.episode ?: return null

    val orderedEpisodes = meta.videos
        .filter { it.season != null && it.episode != null }
        .sortedWith(compareBy({ it.season }, { it.episode }))
    if (orderedEpisodes.isEmpty()) return null

    val matchedIndex = orderedEpisodes.indexOfFirst {
        it.season == requestedSeason && it.episode == requestedEpisode
    }
    if (matchedIndex < 0) return null

    return orderedEpisodes[matchedIndex]
}

private data class SeasonEpisodes(val season: Int, val episodes: List<Video>)

internal fun resolveVisibleEpisodeRestoreId(
    requestedId: String?,
    episodesForSeason: List<Video>,
    nextVideoId: String?
): String? {
    requestedId?.let { id ->
        if (episodesForSeason.any { it.id == id }) return id
    }
    nextVideoId?.let { id ->
        if (episodesForSeason.any { it.id == id }) return id
    }
    return episodesForSeason.firstOrNull()?.id
}

internal fun resolveReturnFocusSeason(
    playedSeason: Int?,
    selectedSeason: Int,
    nextSeason: Int?,
    availableSeasons: Collection<Int>,
    hasWaitedForSeasonAdvance: Boolean = false
): Int? {
    val next = nextSeason?.takeIf { it in availableSeasons }
    val played = playedSeason?.takeIf { it in availableSeasons }
    val selected = selectedSeason.takeIf { it in availableSeasons }
    return when {
        next != null && played != null && next > played -> next
        hasWaitedForSeasonAdvance &&
            selected != null &&
            played != null &&
            selected > played -> selected
        played != null -> played
        next != null -> next
        else -> selected
    }
}

internal fun isLastEpisodeOfSeason(
    allVideos: List<Video>,
    season: Int?,
    episode: Int?
): Boolean {
    if (season == null || episode == null) return false
    val lastEpisode = allVideos
        .filter { it.season == season }
        .mapNotNull { it.episode }
        .maxOrNull() ?: return false
    return episode >= lastEpisode
}

internal fun hasLaterAvailableSeason(
    playedSeason: Int?,
    availableSeasons: Collection<Int>
): Boolean = playedSeason != null && availableSeasons.any { it > playedSeason }

internal fun shouldWaitForReturnFocusSeasonAdvance(
    playedSeason: Int?,
    playedEpisode: Int?,
    nextSeason: Int?,
    allVideos: List<Video>,
    availableSeasons: Collection<Int>
): Boolean {
    if (!isLastEpisodeOfSeason(allVideos, playedSeason, playedEpisode)) return false
    if (!hasLaterAvailableSeason(playedSeason, availableSeasons)) return false
    return nextSeason == null || (playedSeason != null && nextSeason <= playedSeason)
}

internal sealed class ReturnFocusStep {
    data object WaitForSeasonAdvance : ReturnFocusStep()
    data class SelectSeason(val season: Int) : ReturnFocusStep()
    data class RestoreEpisode(val episodeId: String, val consumeRequest: Boolean) : ReturnFocusStep()
    data object Idle : ReturnFocusStep()
}

internal fun resolveImmediateNextEpisodeId(
    allVideos: List<Video>,
    fromEpisodeId: String?,
    nextVideoId: String?
): String? {
    if (fromEpisodeId == null || nextVideoId == null || fromEpisodeId == nextVideoId) return null
    val ordered = allVideos
        .filter { it.season != null && it.episode != null }
        .sortedWith(compareBy({ it.season }, { it.episode }))
    val index = ordered.indexOfFirst { it.id == fromEpisodeId }
    if (index < 0 || index + 1 >= ordered.size) return null
    return ordered[index + 1].id.takeIf { it == nextVideoId }
}

internal fun resolveReturnFocusStep(
    playedSeason: Int?,
    playedEpisode: Int?,
    selectedSeason: Int,
    nextSeason: Int?,
    availableSeasons: Collection<Int>,
    allVideos: List<Video>,
    requestedEpisodeId: String?,
    episodesForSeason: List<Video>,
    nextVideoId: String?,
    alreadyRestoredId: String?,
    hasWaitedForSeasonAdvance: Boolean,
    allowWaitForSeasonAdvance: Boolean = true
): ReturnFocusStep {
    val advancedNextId = resolveImmediateNextEpisodeId(
        allVideos = allVideos,
        fromEpisodeId = requestedEpisodeId,
        nextVideoId = nextVideoId
    )
    val focusEpisodeId = advancedNextId ?: requestedEpisodeId
    val focusVideo = focusEpisodeId?.let { id -> allVideos.firstOrNull { it.id == id } }
    val focusSeason = focusVideo?.season ?: playedSeason
    val focusEpisode = focusVideo?.episode ?: playedEpisode

    val waitingForAdvance = allowWaitForSeasonAdvance &&
        advancedNextId == null &&
        shouldWaitForReturnFocusSeasonAdvance(
            playedSeason = playedSeason,
            playedEpisode = playedEpisode,
            nextSeason = nextSeason,
            allVideos = allVideos,
            availableSeasons = availableSeasons
        )
    val bingeAheadOfProgress = nextSeason != null &&
        playedSeason != null &&
        nextSeason < playedSeason
    if (waitingForAdvance && !hasWaitedForSeasonAdvance && !bingeAheadOfProgress) {
        return ReturnFocusStep.WaitForSeasonAdvance
    }

    val exitIsFinale = isLastEpisodeOfSeason(allVideos, focusSeason, focusEpisode)
    val seasonToShow = when {
        advancedNextId != null ->
            focusSeason?.takeIf { it in availableSeasons }
        requestedEpisodeId != null && !exitIsFinale ->
            playedSeason?.takeIf { it in availableSeasons }
                ?: resolveReturnFocusSeason(
                    playedSeason = playedSeason,
                    selectedSeason = selectedSeason,
                    nextSeason = nextSeason,
                    availableSeasons = availableSeasons,
                    hasWaitedForSeasonAdvance = hasWaitedForSeasonAdvance
                )
        else -> resolveReturnFocusSeason(
            playedSeason = playedSeason,
            selectedSeason = selectedSeason,
            nextSeason = nextSeason,
            availableSeasons = availableSeasons,
            hasWaitedForSeasonAdvance = hasWaitedForSeasonAdvance
        )
    }
    if (seasonToShow != null && seasonToShow != selectedSeason) {
        return ReturnFocusStep.SelectSeason(seasonToShow)
    }

    val restoreEpisodeId = resolveVisibleEpisodeRestoreId(
        requestedId = focusEpisodeId,
        episodesForSeason = episodesForSeason,
        nextVideoId = nextVideoId
    ) ?: return ReturnFocusStep.Idle

    if (restoreEpisodeId == alreadyRestoredId) {
        return ReturnFocusStep.Idle
    }

    return ReturnFocusStep.RestoreEpisode(
        episodeId = restoreEpisodeId,
        consumeRequest = !waitingForAdvance || bingeAheadOfProgress
    )
}

private const val RETURN_FOCUS_SEASON_ADVANCE_WAIT_MS = 400L



private fun formatDetailYearRange(releaseInfo: String?): String? {
    if (releaseInfo.isNullOrBlank()) return null
    return releaseInfo.trim()
}

private fun applyDither(bmp: android.graphics.Bitmap) {
    val pixels = IntArray(bmp.width * bmp.height)
    bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
    val rng = java.util.Random(0)
    for (i in pixels.indices) {
        val p = pixels[i]
        val a = (p ushr 24) and 0xFF
        val r = (p ushr 16) and 0xFF
        val g = (p ushr 8) and 0xFF
        val b = p and 0xFF
        val noise = rng.nextInt(3) - 1
        pixels[i] = ((a shl 24) or
            ((r + noise).coerceIn(0, 255) shl 16) or
            ((g + noise).coerceIn(0, 255) shl 8) or
            (b + noise).coerceIn(0, 255))
    }
    bmp.setPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun MetaDetailsScreen(
    viewModel: MetaDetailsViewModel = hiltViewModel(),
    returnFocusSeason: Int? = null,
    returnFocusEpisode: Int? = null,
    returnFocusAllowSeasonAdvance: Boolean = true,
    heroRestoreToken: Int = 0,
    heroBackdropUrl: String? = null,
    playOnLoad: Boolean = false,
    playOnLoadManually: Boolean = false,
    onBackPress: () -> Unit,
    onReturnFocusConsumed: () -> Unit = {},
    onPlayClick: (
        videoId: String,
        contentType: String,
        contentId: String,
        title: String,
        poster: String?,
        backdrop: String?,
        logo: String?,
        season: Int?,
        episode: Int?,
        episodeName: String?,
        genres: String?,
        year: String?,
        runtime: Int?,
        contentLanguage: String?
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
    onPlayManuallyClick: (
        videoId: String,
        contentType: String,
        contentId: String,
        title: String,
        poster: String?,
        backdrop: String?,
        logo: String?,
        season: Int?,
        episode: Int?,
        episodeName: String?,
        genres: String?,
        year: String?,
        runtime: Int?,
        contentLanguage: String?
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
    onPlayStartFromBeginningClick: (
        videoId: String,
        contentType: String,
        contentId: String,
        title: String,
        poster: String?,
        backdrop: String?,
        logo: String?,
        season: Int?,
        episode: Int?,
        episodeName: String?,
        genres: String?,
        year: String?,
        runtime: Int?,
        contentLanguage: String?
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> }
) {
    val playbackAvailability = LocalPlaybackAvailability.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val posterCardCornerRadiusDp by viewModel.posterCardCornerRadiusDp.collectAsStateWithLifecycle()
    val bookmark by viewModel.bookmark.collectAsStateWithLifecycle()
    val bookmarkOffered by viewModel.bookmarkOffered.collectAsStateWithLifecycle()
    val effectiveAutoplayEnabled by viewModel.effectiveAutoplayEnabled.collectAsStateWithLifecycle(
        initialValue = false
    )
    val playOnLoadConsumed = rememberSaveable { mutableStateOf(false) }
    val playOnLoadHandoffDispatched = rememberSaveable { mutableStateOf(false) }
    val playOnLoadReturnObserved = rememberSaveable { mutableStateOf(false) }
    val suppressInitialPlayOnLoadContent = playOnLoad && !playOnLoadReturnObserved.value
    val playOnLoadReturnContentReady = !uiState.isLoading && uiState.meta != null
    var playOnLoadReturnRevealRequested by remember(playOnLoad) { mutableStateOf(!playOnLoad) }
    var playOnLoadReturnContentRevealed by remember(playOnLoad) { mutableStateOf(!playOnLoad) }

    LaunchedEffect(playOnLoad, playOnLoadReturnObserved.value, playOnLoadReturnContentReady) {
        if (!playOnLoad || (playOnLoadReturnObserved.value && playOnLoadReturnContentReady)) {
            playOnLoadReturnRevealRequested = true
        }
    }
    val playOnLoadReturnContentAlpha by animateFloatAsState(
        targetValue = if (playOnLoadReturnRevealRequested) 1f else 0f,
        animationSpec = NuvioMotion.mediumTween(),
        label = "playOnLoadReturnContentAlpha",
        finishedListener = { playOnLoadReturnContentRevealed = it == 1f }
    )

    val childOverlayVisible = LocalDetailChildOverlayVisible.current
    BackHandler(enabled = !childOverlayVisible) {
        onBackPress()
    }

    val ratingViewModel: RatingViewModel = hiltViewModel()
    val ratingContext = LocalContext.current
    LaunchedEffect(ratingViewModel) {
        ratingViewModel.results.collect { result ->
            val message = when {
                !result.saved -> ratingContext.getString(
                    R.string.rating_failed,
                    result.provider?.let { ratingContext.getString(trackingProviderNameRes(it)) }.orEmpty()
                )
                result.removed -> ratingContext.getString(R.string.rating_removed)
                else -> ratingContext.getString(R.string.rating_saved)
            }
            viewModel.onEvent(MetaDetailsEvent.OnShowMessage(message, isError = !result.saved))
        }
    }

    LaunchedEffect(uiState.userMessage) {
        if (uiState.userMessage != null) {
            delay(2500)
            viewModel.onEvent(MetaDetailsEvent.OnClearMessage)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        if (
            playOnLoad &&
            playOnLoadHandoffDispatched.value &&
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        ) {
            playOnLoadReturnObserved.value = true
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    if (playOnLoad && playOnLoadHandoffDispatched.value) {
                        playOnLoadReturnObserved.value = true
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val rootBackgroundColor = NuvioTheme.colors.Background
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind { drawRect(rootBackgroundColor) }
    ) {
        when {
            uiState.isLoading -> {
                if (playOnLoad && !playOnLoadReturnContentRevealed) {
                    PlaybackHandoffBackdrop(backdropUrl = heroBackdropUrl)
                } else {
                    if (!heroBackdropUrl.isNullOrBlank()) {
                        val localContext = LocalContext.current
                        val localDensity = LocalDensity.current
                        val configuration = LocalConfiguration.current
                        val loadingBackdropWidthPx = remember(configuration, localDensity) {
                            with(localDensity) { configuration.screenWidthDp.dp.roundToPx() }
                        }
                        val loadingBackdropHeightPx = remember(configuration, localDensity) {
                            with(localDensity) { configuration.screenHeightDp.dp.roundToPx() }
                        }
                        val loadingBackdropRequest = remember(localContext, heroBackdropUrl, loadingBackdropWidthPx, loadingBackdropHeightPx) {
                            ImageRequest.Builder(localContext)
                                .data(heroBackdropUrl)
                                .crossfade(false)
                                .size(width = loadingBackdropWidthPx, height = loadingBackdropHeightPx)
                                .build()
                        }
                        AsyncImage(
                            model = loadingBackdropRequest,
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxSize(),
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.TopEnd
                        )
                    }
                    var showLoadingSkeleton by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) {
                        delay(LOADING_SKELETON_DELAY_MS)
                        showLoadingSkeleton = true
                    }
                    if (showLoadingSkeleton) {
                        MetaDetailsSkeleton(
                            backdropAware = !heroBackdropUrl.isNullOrBlank()
                        )
                    }
                }
            }
            uiState.error != null -> {
                ErrorState(
                    message = uiState.error ?: stringResource(R.string.error_generic),
                    onRetry = { viewModel.onEvent(MetaDetailsEvent.OnRetry) },
                    requestFocus = true
                )
            }
            uiState.meta != null -> {
                val meta = uiState.meta!!
                val context = LocalContext.current
                val genresString = remember(meta.genres) {
                    meta.genres.takeIf { it.isNotEmpty() }
                        ?.joinToString(" • ") { localizedGenreLabel(context, it) }
                }
                val yearString = remember(meta.releaseInfo) {
                    formatDetailYearRange(meta.releaseInfo)
                }
                val playEpisode: (Video) -> Unit = playEpisode@{ video ->
                    if (!playbackAvailability.canStream(meta.apiType, video.id, meta.id, video)) {
                        Toast.makeText(context, R.string.playback_unavailable_message, Toast.LENGTH_SHORT).show()
                        return@playEpisode
                    }
                    onPlayClick(
                        video.id,
                        meta.apiType,
                        meta.id,
                        meta.name,
                        video.thumbnail ?: meta.poster,
                        meta.backdropUrl,
                        meta.logo,
                        video.season,
                        video.episode,
                        video.title,
                        null,
                        null,
                        video.runtime,
                        meta.resolveContentLanguage()
                    )
                }
                val playEpisodeManually: (Video) -> Unit = playEpisodeManually@{ video ->
                    if (!playbackAvailability.canStream(meta.apiType, video.id, meta.id, video)) {
                        Toast.makeText(context, R.string.playback_unavailable_message, Toast.LENGTH_SHORT).show()
                        return@playEpisodeManually
                    }
                    onPlayManuallyClick(
                        video.id,
                        meta.apiType,
                        meta.id,
                        meta.name,
                        video.thumbnail ?: meta.poster,
                        meta.backdropUrl,
                        meta.logo,
                        video.season,
                        video.episode,
                        video.title,
                        null,
                        null,
                        video.runtime,
                        meta.resolveContentLanguage()
                    )
                }
                val playTitle: (String) -> Unit = playTitle@{ videoId ->
                    if (!playbackAvailability.canStream(meta.apiType, videoId, meta.id)) {
                        Toast.makeText(context, R.string.playback_unavailable_message, Toast.LENGTH_SHORT).show()
                        return@playTitle
                    }
                    onPlayClick(
                        videoId,
                        meta.apiType,
                        meta.id,
                        meta.name,
                        meta.poster,
                        meta.backdropUrl,
                        meta.logo,
                        null,
                        null,
                        null,
                        genresString,
                        yearString,
                        null,
                        meta.resolveContentLanguage()
                    )
                }
                val playTitleManually: (String) -> Unit = playTitleManually@{ videoId ->
                    if (!playbackAvailability.canStream(meta.apiType, videoId, meta.id)) {
                        Toast.makeText(context, R.string.playback_unavailable_message, Toast.LENGTH_SHORT).show()
                        return@playTitleManually
                    }
                    onPlayManuallyClick(
                        videoId,
                        meta.apiType,
                        meta.id,
                        meta.name,
                        meta.poster,
                        meta.backdropUrl,
                        meta.logo,
                        null,
                        null,
                        null,
                        genresString,
                        yearString,
                        null,
                        meta.resolveContentLanguage()
                    )
                }
                val isSeries = remember(meta.type, meta.videos) {
                    meta.type == ContentType.SERIES || meta.videos.isNotEmpty()
                }
                val playOnLoadVideo = remember(meta, uiState.nextToWatch, uiState.episodesForSeason) {
                    resolveHeroPlaybackVideo(
                        meta = meta,
                        nextToWatch = uiState.nextToWatch,
                        episodesForSeason = uiState.episodesForSeason
                    )
                }

                LaunchedEffect(
                    playOnLoad,
                    playOnLoadManually,
                    playOnLoadConsumed.value,
                    isSeries,
                    uiState.nextToWatch,
                    playOnLoadVideo?.id,
                    playbackAvailability
                ) {
                    if (!playOnLoad || playOnLoadConsumed.value || (isSeries && uiState.nextToWatch == null)) {
                        return@LaunchedEffect
                    }
                    if (!playbackAvailability.isLoaded) return@LaunchedEffect
                    playOnLoadConsumed.value = true
                    if (uiState.shufflePoolEmpty) {
                        playOnLoadReturnObserved.value = true
                        return@LaunchedEffect
                    }
                    if (!playbackAvailability.canStream(meta.apiType, playOnLoadVideo?.id ?: meta.id, meta.id, playOnLoadVideo)) {
                        playOnLoadReturnObserved.value = true
                        Toast.makeText(context, R.string.playback_unavailable_message, Toast.LENGTH_SHORT).show()
                        return@LaunchedEffect
                    }
                    playOnLoadHandoffDispatched.value = true
                    if (playOnLoadVideo != null) {
                        if (playOnLoadManually) {
                            playEpisodeManually(playOnLoadVideo)
                        } else {
                            playEpisode(playOnLoadVideo)
                        }
                    } else if (playOnLoadManually) {
                        playTitleManually(meta.id)
                    } else {
                        playTitle(meta.id)
                    }
                }

                if (suppressInitialPlayOnLoadContent) {
                    PlaybackHandoffBackdrop(backdropUrl = heroBackdropUrl ?: meta.backdropUrl)
                    return@Box
                }
                if (playOnLoad && !playOnLoadReturnContentRevealed) {
                    PlaybackHandoffBackdrop(backdropUrl = heroBackdropUrl ?: meta.backdropUrl)
                }
                MetaDetailsContent(
                    modifier = Modifier.graphicsLayer {
                        alpha = playOnLoadReturnContentAlpha
                    },
                    drawBackground = playOnLoad && !playOnLoadReturnContentRevealed,
                    heroBackdropUrl = heroBackdropUrl,
                    meta = meta,
                    detailReturnEpisodeFocusRequest = DetailReturnEpisodeFocusRequest(
                        season = returnFocusSeason,
                        episode = returnFocusEpisode,
                        allowSeasonAdvance = returnFocusAllowSeasonAdvance
                    ),
                    onDetailReturnEpisodeFocusConsumed = onReturnFocusConsumed,
                    lastFocusedEpisodeIdBySeason = viewModel.lastFocusedEpisodeIdBySeason,
                    heroRestoreToken = heroRestoreToken,
                    seasons = uiState.seasons,
                    selectedSeason = uiState.selectedSeason,
                    episodesForSeason = uiState.episodesForSeason,
                    bookmark = bookmark,
                    bookmarkOffered = bookmarkOffered,
                    nextToWatch = uiState.nextToWatch,
                    episodeProgressMap = uiState.episodeProgressMap,
                    watchedEpisodes = uiState.watchedEpisodes,
                    episodeWatchedPendingKeys = uiState.episodeWatchedPendingKeys,
                    blurUnwatchedEpisodes = uiState.blurUnwatchedEpisodes,
                    seasonPostersEnabled = uiState.seasonPostersEnabled,
                    randomEpisodeEnabled = uiState.randomEpisodeEnabled,
                    episodeShuffle = uiState.episodeShuffle,
                    shufflePoolEmpty = uiState.shufflePoolEmpty,
                    onEpisodeShuffleChange = viewModel::setEpisodeShuffle,
                    episodeOptionsOverlayStyle = uiState.episodeOptionsOverlayStyle,
                    showFullReleaseDate = uiState.showFullReleaseDate,
                    isMovieWatched = uiState.isMovieWatched,
                    isMovieWatchedPending = uiState.isMovieWatchedPending,
                    posterCardCornerRadiusDp = posterCardCornerRadiusDp,
                    onSeasonSelected = { viewModel.onEvent(MetaDetailsEvent.OnSeasonSelected(it)) },
                    onEpisodeClick = playEpisode,
                    onEpisodeManualPlayClick = playEpisodeManually,
                    onPlayClick = playTitle,
                    onPlayManuallyClick = playTitleManually,
                    onEpisodeStartFromBeginningClick = onEpisodeStartFromBeginningClick@{ video ->
                        if (!playbackAvailability.canStream(meta.apiType, video.id, meta.id, video)) {
                            Toast.makeText(context, R.string.playback_unavailable_message, Toast.LENGTH_SHORT).show()
                            return@onEpisodeStartFromBeginningClick
                        }
                        onPlayStartFromBeginningClick(
                            video.id,
                            meta.apiType,
                            meta.id,
                            meta.name,
                            video.thumbnail ?: meta.poster,
                            meta.backdropUrl,
                            meta.logo,
                            video.season,
                            video.episode,
                            video.title,
                            null,
                            null,
                            video.runtime,
                            meta.resolveContentLanguage()
                        )
                    },
                    onPlayStartFromBeginningClick = onPlayStartFromBeginningClick@{ videoId ->
                        if (!playbackAvailability.canStream(meta.apiType, videoId, meta.id)) {
                            Toast.makeText(context, R.string.playback_unavailable_message, Toast.LENGTH_SHORT).show()
                            return@onPlayStartFromBeginningClick
                        }
                        onPlayStartFromBeginningClick(
                            videoId,
                            meta.apiType,
                            meta.id,
                            meta.name,
                            meta.poster,
                            meta.backdropUrl,
                            meta.logo,
                            null,
                            null,
                            null,
                            genresString,
                            yearString,
                            null,
                            meta.resolveContentLanguage()
                        )
                    },
                    showManualPlayOption = effectiveAutoplayEnabled,
                    onBookmarkStatusPicked = { viewModel.onEvent(MetaDetailsEvent.OnBookmarkStatusPicked(it)) },
                    onBookmarkRemoved = { viewModel.onEvent(MetaDetailsEvent.OnBookmarkRemoved) },
                    onToggleMovieWatched = { viewModel.onEvent(MetaDetailsEvent.OnToggleMovieWatched) },
                    onToggleEpisodeWatched = { video ->
                        viewModel.onEvent(MetaDetailsEvent.OnToggleEpisodeWatched(video))
                    },
                    onMarkSeasonWatched = { season ->
                        viewModel.onEvent(MetaDetailsEvent.OnMarkSeasonWatched(season))
                    },
                    onMarkSeasonUnwatched = { season ->
                        viewModel.onEvent(MetaDetailsEvent.OnMarkSeasonUnwatched(season))
                    },
                    onMarkPreviousEpisodesWatched = { video ->
                        viewModel.onEvent(MetaDetailsEvent.OnMarkPreviousEpisodesWatched(video))
                    },
                    onMarkPreviousSeasonsWatched = { season ->
                        viewModel.onEvent(MetaDetailsEvent.OnMarkPreviousSeasonsWatched(season))
                    },
                    isSeasonFullyWatched = { season ->
                        viewModel.isSeasonFullyWatched(season)
                    },
                )
            }
        }

        val aniListUnmark by viewModel.aniListUnmarkConfirmation.collectAsStateWithLifecycle()
        aniListUnmark?.let { request ->
            AniListUnmarkConfirmationDialog(
                request = request,
                onConfirm = { viewModel.onEvent(MetaDetailsEvent.OnAniListUnmarkConfirmed) },
                onDismiss = { viewModel.onEvent(MetaDetailsEvent.OnAniListUnmarkCancelled) },
                status = bookmark?.status
            )
        }

        val message = uiState.userMessage
        if (!message.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = NuvioTheme.spacing.xl)
                    .background(
                        color = NuvioTheme.colors.BackgroundElevated,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .then(
                        if (uiState.userMessageIsError) {
                            Modifier.border(2.dp, NuvioColors.Error, RoundedCornerShape(12.dp))
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = NuvioTheme.colors.TextPrimary
                )
            }
        }
    }
}


@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
private fun MetaDetailsContent(
    modifier: Modifier = Modifier,
    drawBackground: Boolean = false,
    heroBackdropUrl: String? = null,
    meta: Meta,
    detailReturnEpisodeFocusRequest: DetailReturnEpisodeFocusRequest? = null,
    onDetailReturnEpisodeFocusConsumed: () -> Unit,
    lastFocusedEpisodeIdBySeason: MutableMap<Int, String>,
    heroRestoreToken: Int = 0,
    seasons: List<Int>,
    selectedSeason: Int,
    episodesForSeason: List<Video>,
    bookmark: BookmarkState?,
    bookmarkOffered: Boolean,
    nextToWatch: NextToWatch?,
    episodeProgressMap: Map<Pair<Int, Int>, WatchProgress>,
    watchedEpisodes: Set<Pair<Int, Int>>,
    episodeWatchedPendingKeys: Set<String>,
    blurUnwatchedEpisodes: Boolean,
    seasonPostersEnabled: Boolean,
    randomEpisodeEnabled: Boolean,
    episodeShuffle: com.nuvio.tv.domain.model.EpisodeShuffleSettings,
    shufflePoolEmpty: Boolean,
    onEpisodeShuffleChange: suspend (com.nuvio.tv.domain.model.EpisodeShuffleSettings) -> Boolean,
    episodeOptionsOverlayStyle: EpisodeOptionsOverlayStyle,
    showFullReleaseDate: Boolean,
    isMovieWatched: Boolean,
    isMovieWatchedPending: Boolean,
    posterCardCornerRadiusDp: Int = 12,
    onSeasonSelected: (Int) -> Unit,
    onEpisodeClick: (Video) -> Unit,
    onEpisodeManualPlayClick: (Video) -> Unit,
    onEpisodeStartFromBeginningClick: (Video) -> Unit = {},
    onPlayClick: (String) -> Unit,
    onPlayManuallyClick: (String) -> Unit,
    onPlayStartFromBeginningClick: (String) -> Unit = {},
    showManualPlayOption: Boolean,
    onBookmarkStatusPicked: (CardListStatus) -> Unit,
    onBookmarkRemoved: () -> Unit,
    onToggleMovieWatched: () -> Unit,
    onToggleEpisodeWatched: (Video) -> Unit,
    onMarkSeasonWatched: (Int) -> Unit,
    onMarkSeasonUnwatched: (Int) -> Unit,
    onMarkPreviousEpisodesWatched: (Video) -> Unit,
    onMarkPreviousSeasonsWatched: (Int) -> Unit,
    isSeasonFullyWatched: (Int) -> Boolean,
) {
    val playbackAvailability = LocalPlaybackAvailability.current
    val isSeries = remember(meta.type, meta.videos) {
        meta.type == ContentType.SERIES || meta.videos.isNotEmpty()
    }
    val defaultSeriesVideo = remember(meta.behaviorHints?.defaultVideoId, meta.videos) {
        val defaultVideoId = meta.behaviorHints?.defaultVideoId
        meta.videos.firstOrNull { it.id == defaultVideoId && it.available != false }
    }
    val nextEpisode = remember(episodesForSeason) { episodesForSeason.firstOrNull() }
    val heroVideo = remember(meta, nextToWatch, episodesForSeason) {
        resolveHeroPlaybackVideo(
            meta = meta,
            nextToWatch = nextToWatch,
            episodesForSeason = episodesForSeason
        )
    }
    val isPlayEnabled = playbackAvailability.canStream(meta.apiType, heroVideo?.id ?: meta.id, meta.id, heroVideo)
    val canPlayEpisode = remember(playbackAvailability, meta.apiType, meta.id) {
        { video: Video -> playbackAvailability.canStream(meta.apiType, video.id, meta.id, video) }
    }
    val nestedPrefetchStrategy = remember { LazyListPrefetchStrategy(nestedPrefetchItemCount = 2) }
    val detailCacheWindow = remember { LazyLayoutCacheWindow(aheadFraction = 1f, behindFraction = 1f) }
    // Returning from the player to a series opens straight on the episode row, so the hero never flashes.
    val opensOnEpisodeRow = isSeries && seasons.isNotEmpty() &&
        detailReturnEpisodeFocusRequest?.season != null &&
        detailReturnEpisodeFocusRequest.episode != null
    val listState = rememberLazyListState(
        cacheWindow = detailCacheWindow,
        initialFirstVisibleItemIndex = if (opensOnEpisodeRow) 1 else 0
    )
    var savedRestoreScrollIndex by rememberSaveable(meta.id) { mutableIntStateOf(-1) }
    var savedRestoreScrollOffset by rememberSaveable(meta.id) { mutableIntStateOf(0) }
    var pinnedPageIndex by remember { mutableIntStateOf(-1) }
    var pinnedPageOffset by remember { mutableIntStateOf(0) }
    var detailFastScrolling by remember { mutableStateOf(false) }
    var detailFastScrollToken by remember { mutableIntStateOf(0) }
    val detailFastScrollingState = rememberUpdatedState(detailFastScrolling)
    // Suppress auto-scroll when hero buttons get focus
    val heroNoScrollResponder = remember {
        object : BringIntoViewResponder {
            override fun calculateRectForParent(localRect: Rect): Rect = Rect.Zero
            override suspend fun bringChildIntoView(localRect: () -> Rect?) { }
        }
    }
    val selectedSeasonFocusRequester = remember { FocusRequester() }
    val heroPlayButtonFocusRequester = remember { FocusRequester() }
    var synopsisTruncated by remember(meta.id, meta.description) { mutableStateOf(false) }
    val heroPlayFocusRequester = if (synopsisTruncated || !(shufflePoolEmpty || isPlayEnabled)) null else heroPlayButtonFocusRequester
    val randomEpisodeFocusRequester = remember { FocusRequester() }
    var pendingRestoreType by rememberSaveable { mutableStateOf<RestoreTarget?>(null) }
    var pendingRestoreEpisodeId by rememberSaveable { mutableStateOf<String?>(null) }
    var restoreFocusToken by rememberSaveable { mutableIntStateOf(0) }
    // Season + direction (1 = focus first episode, -1 = focus last episode) requested by
    // pressing past the edge of the episode row. Resolved once the new season's episodes load.
    var pendingSeasonEdgeFocus by remember(meta.id) { mutableStateOf<Pair<Int, Int>?>(null) }
    var seasonEdgePageScroll by remember(meta.id) { mutableStateOf<Pair<Int, Int>?>(null) }
    var restoreOnNextResume by rememberSaveable { mutableStateOf(false) }
    var consumeReturnEpisodeFocusOnClear by rememberSaveable(meta.id) { mutableStateOf(false) }
    var initialHeroFocusRequested by rememberSaveable(meta.id) { mutableStateOf(false) }
    var showHeroPlayOptionsDialog by rememberSaveable(meta.id) { mutableStateOf(false) }
    var showRatingDialog by rememberSaveable(meta.id) { mutableStateOf(false) }
    val titleRatingMedia = remember(meta) { meta.ratingReference() }
    val titleRatingState by rememberRatingState(titleRatingMedia)
    var showSynopsisOverlay by rememberSaveable(meta.id) { mutableStateOf(false) }
    var showRandomEpisodeOverlay by rememberSaveable(meta.id) { mutableStateOf(false) }
    var randomEpisodePlaybackPending by rememberSaveable(meta.id) { mutableStateOf(false) }
    var stoppingShuffle by remember(meta.id) { mutableStateOf(false) }
    val showRandomEpisodeButton = remember(randomEpisodeEnabled, isSeries, meta.videos, episodeShuffle.enabled) {
        randomEpisodeEnabled && isSeries && (episodeShuffle.enabled || meta.videos.any {
            (it.season ?: 0) > 0 && (it.episode ?: 0) > 0
        })
    }
    LaunchedEffect(showRandomEpisodeButton) {
        if (!showRandomEpisodeButton) showRandomEpisodeOverlay = false
    }
    var lastReturnFocusRestoreId by rememberSaveable(
        meta.id,
        detailReturnEpisodeFocusRequest?.season,
        detailReturnEpisodeFocusRequest?.episode
    ) {
        mutableStateOf<String?>(null)
    }
    var returnEpisodeFocusDismissed by remember(
        meta.id,
        detailReturnEpisodeFocusRequest?.season,
        detailReturnEpisodeFocusRequest?.episode
    ) {
        mutableStateOf(false)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val childClosedEpoch = LocalDetailChildClosedEpoch.current
    val suppressDetailRowRelocation = pendingRestoreType == RestoreTarget.EPISODE
    val defaultBringIntoViewSpec = LocalBringIntoViewSpec.current
    val detailPageBringIntoViewSpec = remember(defaultBringIntoViewSpec) {
        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        object : BringIntoViewSpec {
            override val scrollAnimationSpec = defaultBringIntoViewSpec.scrollAnimationSpec

            override fun calculateScrollDistance(
                offset: Float,
                size: Float,
                containerSize: Float
            ): Float {
                if (detailFastScrollingState.value) return 0f
                return defaultBringIntoViewSpec.calculateScrollDistance(offset, size, containerSize)
            }
        }
    }
    var seasonTabsHeightPx by remember { mutableIntStateOf(0) }
    var episodesRowHeightPx by remember { mutableIntStateOf(0) }
    val detailRowBringIntoViewResponder = remember(suppressDetailRowRelocation) {
        object : BringIntoViewResponder {
            override fun calculateRectForParent(localRect: Rect): Rect {
                if (suppressDetailRowRelocation) return Rect.Zero
                if (seasonTabsHeightPx <= 0 || episodesRowHeightPx <= 0) return localRect
                return Rect(localRect.left, 0f, localRect.right, (seasonTabsHeightPx + episodesRowHeightPx).toFloat())
            }

            override suspend fun bringChildIntoView(localRect: () -> Rect?) { }
        }
    }
    var lastDetailDpadKey by rememberSaveable(meta.id) { mutableIntStateOf(0) }
    val tapScroll = remember { DetailTapScroll() }
    var offscreenHeroFocusJob by remember { mutableStateOf<Job?>(null) }

    fun focusHeroFromOffscreen(): Boolean {
        if (offscreenHeroFocusJob?.isActive == true) return true
        if (listState.layoutInfo.visibleItemsInfo.any { it.key == "hero" }) return false
        offscreenHeroFocusJob = coroutineScope.launch {
            if (listState.firstVisibleItemIndex == 1) {
                listState.scroll { scrollBy(-(listState.firstVisibleItemScrollOffset + 2f)) }
            } else {
                listState.animateScrollToItem(0)
            }
            // Wait for hero composition/layout and truncated synopsis state to settle
            // before delegating to normal upward focus traversal.
            withFrameNanos { }
            withFrameNanos { }
            if (lastDetailDpadKey != KeyEvent.KEYCODE_DPAD_UP) return@launch
            if (!focusManager.moveFocus(FocusDirection.Up)) {
                listState.animateScrollToItem(0)
                runCatching { heroPlayButtonFocusRequester.requestFocus() }
            }
        }
        return true
    }
    val episodeRowStayVerticalResponder = remember(lastDetailDpadKey, pendingRestoreType) {
        object : BringIntoViewResponder {
            override fun calculateRectForParent(localRect: Rect): Rect {
                val stayVertical = pendingRestoreType == RestoreTarget.EPISODE ||
                    lastDetailDpadKey == KeyEvent.KEYCODE_DPAD_LEFT ||
                    lastDetailDpadKey == KeyEvent.KEYCODE_DPAD_RIGHT
                return when {
                    stayVertical -> Rect(localRect.left, 0f, localRect.right, 0f)
                    episodesRowHeightPx > 0 -> Rect(
                        localRect.left,
                        -seasonTabsHeightPx.toFloat(),
                        localRect.right,
                        episodesRowHeightPx.toFloat()
                    )
                    else -> localRect
                }
            }

            override suspend fun bringChildIntoView(localRect: () -> Rect?) { }
        }
    }

    suspend fun animateDetailScrollTo(index: Int, offset: Int) {
        if (index < 0) return
        val currentIndex = listState.firstVisibleItemIndex
        val currentOffset = listState.firstVisibleItemScrollOffset
        if (currentIndex == index) {
            val delta = (offset - currentOffset).toFloat()
            if (kotlin.math.abs(delta) > 1f) {
                listState.animateScrollBy(delta, NuvioMotion.slowTween())
            }
            return
        }
        listState.animateScrollToItem(index, offset)
    }

    fun remainingDetailScrollPx(): Int {
        val info = listState.layoutInfo
        val lastVisible = info.visibleItemsInfo.lastOrNull() ?: return 0
        val tail = (lastVisible.offset + lastVisible.size - info.viewportEndOffset).coerceAtLeast(0)
        return if (lastVisible.index < info.totalItemsCount - 1) Int.MAX_VALUE else tail
    }

    fun clearPendingRestore() {
        savedRestoreScrollIndex = -1
        savedRestoreScrollOffset = 0
        val shouldConsumeReturnFocus = consumeReturnEpisodeFocusOnClear
        pendingRestoreType = null
        pendingRestoreEpisodeId = null
        restoreFocusToken = 0
        restoreOnNextResume = false
        consumeReturnEpisodeFocusOnClear = false
        if (shouldConsumeReturnFocus) {
            onDetailReturnEpisodeFocusConsumed()
        }
    }

    fun dismissReturnEpisodeFocus() {
        val hasRequest = detailReturnEpisodeFocusRequest?.season != null &&
            detailReturnEpisodeFocusRequest.episode != null
        if (hasRequest || consumeReturnEpisodeFocusOnClear) {
            returnEpisodeFocusDismissed = true
            consumeReturnEpisodeFocusOnClear = false
            onDetailReturnEpisodeFocusConsumed()
        }
    }

    fun markHeroRestore() {
        restoreOnNextResume = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        pendingRestoreType = RestoreTarget.HERO
        pendingRestoreEpisodeId = null
    }

    fun markEpisodeRestore(episodeId: String, restoreOnResume: Boolean = true) {
        restoreOnNextResume = restoreOnResume &&
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        restoreFocusToken = 0
        pendingRestoreType = RestoreTarget.EPISODE
        pendingRestoreEpisodeId = episodeId
    }

    LaunchedEffect(heroRestoreToken) {
        if (heroRestoreToken > 0) {
            markHeroRestore()
            restoreFocusToken += 1
        }
    }

    val childOverlayVisible = LocalDetailChildOverlayVisible.current
    fun launchPendingFocusRestore() {
        if (childOverlayVisible) return
        if (!restoreOnNextResume || pendingRestoreType == null) return
        restoreOnNextResume = false
        val index = savedRestoreScrollIndex
        val offset = savedRestoreScrollOffset
        coroutineScope.launch {
            if (index >= 0) {
                animateDetailScrollTo(index, offset)
            }
            restoreFocusToken += 1
        }
    }

    LaunchedEffect(childClosedEpoch, childOverlayVisible) {
        if (childClosedEpoch > 0 && !childOverlayVisible) {
            launchPendingFocusRestore()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                randomEpisodePlaybackPending = false
                launchPendingFocusRestore()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(pendingSeasonEdgeFocus, selectedSeason, episodesForSeason) {
        val (targetSeason, direction) = pendingSeasonEdgeFocus ?: return@LaunchedEffect
        if (selectedSeason != targetSeason) return@LaunchedEffect
        if (episodesForSeason.none { it.season == targetSeason }) return@LaunchedEffect
        val distinctEpisodes = episodesForSeason.distinctBy { it.id }
        val target = if (direction > 0) distinctEpisodes.firstOrNull() else distinctEpisodes.lastOrNull()
        pendingSeasonEdgeFocus = null
        target ?: return@LaunchedEffect
        markEpisodeRestore(target.id, restoreOnResume = false)
        restoreFocusToken += 1
        // Swapping the episode row drops focus for a moment, which lets the page scroll away from
        // the season tabs. Put the page back where it was once the new episode holds focus.
        // Launched outside this effect: clearing pendingSeasonEdgeFocus above restarts the effect.
        val (pageIndex, pageOffset) = seasonEdgePageScroll ?: return@LaunchedEffect
        seasonEdgePageScroll = null
        coroutineScope.launch {
            snapshotFlow { pendingRestoreType == RestoreTarget.EPISODE }.first { !it }
            listState.scrollToItem(pageIndex, pageOffset)
        }
    }

    LaunchedEffect(
        pendingRestoreType,
        pendingRestoreEpisodeId,
        selectedSeason,
        seasons
    ) {
        if (pendingRestoreType != RestoreTarget.EPISODE) return@LaunchedEffect
        val episodeId = pendingRestoreEpisodeId ?: return@LaunchedEffect
        val targetSeason = meta.videos
            .firstOrNull { it.id == episodeId }
            ?.season
            ?.takeIf { it in seasons }
            ?: return@LaunchedEffect
        if (targetSeason != selectedSeason) {
            onSeasonSelected(targetSeason)
        }
    }

    LaunchedEffect(
        meta.id,
        detailReturnEpisodeFocusRequest?.season,
        detailReturnEpisodeFocusRequest?.episode,
        detailReturnEpisodeFocusRequest?.allowSeasonAdvance,
        returnEpisodeFocusDismissed,
        selectedSeason,
        nextToWatch?.nextSeason,
        nextToWatch?.nextVideoId,
        episodesForSeason.size,
        episodesForSeason.firstOrNull()?.id,
        meta.videos.size
    ) {
        if (!isSeries || returnEpisodeFocusDismissed) {
            return@LaunchedEffect
        }
        val request = detailReturnEpisodeFocusRequest
        if (request?.season == null || request.episode == null) {
            return@LaunchedEffect
        }
        val targetEpisode = resolveDetailReturnEpisodeFocusTarget(
            meta = meta,
            request = request
        )
        if (targetEpisode == null) {
            initialHeroFocusRequested = true
            return@LaunchedEffect
        }
        if (episodesForSeason.isEmpty()) {
            initialHeroFocusRequested = true
            return@LaunchedEffect
        }

        suspend fun applyReturnFocusStep(step: ReturnFocusStep) {
            when (step) {
                ReturnFocusStep.WaitForSeasonAdvance -> {
                    delay(RETURN_FOCUS_SEASON_ADVANCE_WAIT_MS)
                    // If nextToWatch advanced, this effect is cancelled and restarted.
                    // Otherwise fall through with the same snapshot as a fallback restore.
                    applyReturnFocusStep(
                        resolveReturnFocusStep(
                            playedSeason = targetEpisode.season,
                            playedEpisode = targetEpisode.episode,
                            selectedSeason = selectedSeason,
                            nextSeason = nextToWatch?.nextSeason,
                            availableSeasons = seasons,
                            allVideos = meta.videos,
                            requestedEpisodeId = targetEpisode.id,
                            episodesForSeason = episodesForSeason,
                            nextVideoId = nextToWatch?.nextVideoId,
                            alreadyRestoredId = lastReturnFocusRestoreId,
                            hasWaitedForSeasonAdvance = true,
                            allowWaitForSeasonAdvance = request.allowSeasonAdvance
                        )
                    )
                }
                is ReturnFocusStep.SelectSeason -> {
                    onSeasonSelected(step.season)
                }
                is ReturnFocusStep.RestoreEpisode -> {
                    lastReturnFocusRestoreId = step.episodeId
                    // Prevent the default hero autofocus from stealing focus after the episode restore completes.
                    initialHeroFocusRequested = true
                    consumeReturnEpisodeFocusOnClear = step.consumeRequest
                    markEpisodeRestore(step.episodeId, restoreOnResume = false)
                    restoreFocusToken += 1
                    if (seasons.isNotEmpty()) {
                        // Ensure the episodes row is composed before requesting focus on a card.
                        listState.scrollToItem(1)
                    }
                }
                ReturnFocusStep.Idle -> Unit
            }
        }

        applyReturnFocusStep(
            resolveReturnFocusStep(
                playedSeason = targetEpisode.season,
                playedEpisode = targetEpisode.episode,
                selectedSeason = selectedSeason,
                nextSeason = nextToWatch?.nextSeason,
                availableSeasons = seasons,
                allVideos = meta.videos,
                requestedEpisodeId = targetEpisode.id,
                episodesForSeason = episodesForSeason,
                nextVideoId = nextToWatch?.nextVideoId,
                alreadyRestoredId = lastReturnFocusRestoreId,
                hasWaitedForSeasonAdvance = false,
                allowWaitForSeasonAdvance = request.allowSeasonAdvance
            )
        )
    }

    // Track if scrolled past hero (first item)
    val isScrolledPastHero by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 ||
            (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset > 200)
        }
    }

    var seasonOptionsDialogSeason by remember { mutableStateOf<Int?>(null) }
    val seasonPosterStyle = remember(seasonPostersEnabled, meta, seasons) {
        if (!seasonPostersEnabled) {
            null
        } else {
            resolveSeasonPosters(meta, seasons)?.let { posters ->
                SeasonPosterTabsStyle(
                    posters = seasons.associateWith { season -> posters[season] ?: meta.poster }
                )
            }
        }
    }
    // Tracks whether the initial auto-scroll to the "next to play" episode has fired.
    // Once it fires, no more auto-scrolls happen for the lifetime of this detail screen.
    var initialEpisodeScrollDone by remember(meta.id) { mutableStateOf(false) }
    val episodeFocusRequestersBySeason = remember(meta.id) { mutableMapOf<Int, MutableMap<String, FocusRequester>>() }
    val seasonEpisodeFocusRequesters = remember(selectedSeason, episodesForSeason) {
        val byEpisodeId = episodeFocusRequestersBySeason.getOrPut(selectedSeason) { mutableMapOf() }
        episodesForSeason.forEach { episode ->
            if (!byEpisodeId.containsKey(episode.id)) {
                byEpisodeId[episode.id] = FocusRequester()
            }
        }
        byEpisodeId.keys.retainAll(episodesForSeason.map { it.id }.toSet())
        byEpisodeId
    }
    val seasonDownFocusRequester = remember(selectedSeason, episodesForSeason, seasonEpisodeFocusRequesters, lastFocusedEpisodeIdBySeason[selectedSeason], nextToWatch, defaultSeriesVideo, pendingRestoreType, pendingRestoreEpisodeId) {
        val nextEpisodeId = if (pendingRestoreType == RestoreTarget.EPISODE) {
            null
        } else {
            nextToWatch?.nextVideoId
                ?: nextToWatch?.let { ntw -> episodesForSeason.firstOrNull { it.season == ntw.nextSeason && it.episode == ntw.nextEpisode }?.id }
                ?: defaultSeriesVideo?.id?.takeIf { defaultId -> episodesForSeason.any { it.id == defaultId } }
        }
        val preferredEpisodeId = lastFocusedEpisodeIdBySeason[selectedSeason]
            ?: nextEpisodeId?.takeIf { episodesForSeason.any { ep -> ep.id == it } }
        (preferredEpisodeId?.let { seasonEpisodeFocusRequesters[it] })
            ?: episodesForSeason.firstOrNull()?.id?.let { seasonEpisodeFocusRequesters[it] }
    }


    // Backdrop alpha for crossfade
    val backgroundColor = NuvioTheme.colors.Background

    // Pre-compute gradient brushes once

    // Stable hero play callback
    val heroPlayClick = remember(heroVideo, meta.id, onEpisodeClick, onPlayClick, isPlayEnabled) {
        {
            if (isPlayEnabled) markHeroRestore()
            if (heroVideo != null) {
                onEpisodeClick(heroVideo)
            } else {
                onPlayClick(meta.id)
            }
        }
    }
    val heroPlayManualClick = remember(heroVideo, meta.id, onEpisodeManualPlayClick, onPlayManuallyClick, isPlayEnabled) {
        {
            if (isPlayEnabled) markHeroRestore()
            if (heroVideo != null) {
                onEpisodeManualPlayClick(heroVideo)
            } else {
                onPlayManuallyClick(meta.id)
            }
        }
    }
    val heroPlayStartFromBeginningClick = remember(heroVideo, meta.id, onEpisodeStartFromBeginningClick, onPlayStartFromBeginningClick, isPlayEnabled) {
        {
            if (isPlayEnabled) markHeroRestore()
            if (heroVideo != null) {
                onEpisodeStartFromBeginningClick(heroVideo)
            } else {
                onPlayStartFromBeginningClick(meta.id)
            }
        }
    }
    val episodeClick = remember(onEpisodeClick, canPlayEpisode) {
        { video: Video ->
            if (canPlayEpisode(video)) markEpisodeRestore(video.id)
            onEpisodeClick(video)
        }
    }
    val episodeManualClick = remember(onEpisodeManualPlayClick, canPlayEpisode) {
        { video: Video ->
            if (canPlayEpisode(video)) markEpisodeRestore(video.id)
            onEpisodeManualPlayClick(video)
        }
    }
    LaunchedEffect(
        pendingRestoreType,
        pendingRestoreEpisodeId,
        initialHeroFocusRequested,
        detailReturnEpisodeFocusRequest?.season,
        detailReturnEpisodeFocusRequest?.episode
    ) {
        if (
            !initialHeroFocusRequested &&
            pendingRestoreType == null &&
            pendingRestoreEpisodeId == null &&
            detailReturnEpisodeFocusRequest?.season == null &&
            detailReturnEpisodeFocusRequest?.episode == null
        ) {
            repeat(3) {
                if (initialHeroFocusRequested) return@repeat
                heroPlayButtonFocusRequester.requestFocusAfterFrames()
                delay(80)
            }
        }
    }

    // Pre-compute screen dimensions to avoid BoxWithConstraints subcomposition overhead
    val configuration = LocalConfiguration.current
    val localContext = LocalContext.current
    val localDensity = LocalDensity.current
    val isRtl = isRtlLayout()
    val screenWidthDp = remember(configuration) { configuration.screenWidthDp.dp }
    val screenHeightDp = remember(configuration) { configuration.screenHeightDp.dp }
    val backdropWidthPx = remember(screenWidthDp, localDensity) {
        with(localDensity) { screenWidthDp.roundToPx() }
    }
    val backdropHeightPx = remember(screenHeightDp, localDensity) {
        with(localDensity) { screenHeightDp.roundToPx() }
    }
    val hasHeroBackdrop = !heroBackdropUrl.isNullOrBlank()
    val seedBackdropUrl = heroBackdropUrl?.takeIf { it.isNotBlank() }
    val backdropDataUrl = meta.backdropUrl ?: meta.poster
    val shouldReuseSeedBackdrop = seedBackdropUrl != null && seedBackdropUrl == backdropDataUrl
    val shouldShowSeedBackdropUnderlay = seedBackdropUrl != null && !shouldReuseSeedBackdrop
    val heroBackdropRequest = remember(
        localContext,
        seedBackdropUrl,
        backdropWidthPx,
        backdropHeightPx
    ) {
        seedBackdropUrl?.let {
            ImageRequest.Builder(localContext)
                .data(it)
                .crossfade(false)
                .size(width = backdropWidthPx, height = backdropHeightPx)
                .build()
        }
    }
    val backdropRequest = remember(
        localContext,
        backdropDataUrl,
        shouldReuseSeedBackdrop,
        hasHeroBackdrop,
        heroBackdropRequest,
        backdropWidthPx,
        backdropHeightPx
    ) {
        if (shouldReuseSeedBackdrop && heroBackdropRequest != null) {
            heroBackdropRequest
        } else {
            ImageRequest.Builder(localContext)
                .data(backdropDataUrl)
                .apply { if (shouldShowSeedBackdropUnderlay) crossfade(400) else if (hasHeroBackdrop) crossfade(false) else crossfade(400) }
                .size(width = backdropWidthPx, height = backdropHeightPx)
                .build()
        }
    }

    val leftGradientBitmap = remember(backgroundColor, backdropWidthPx, backdropHeightPx, isRtl) {
        val w = backdropWidthPx.coerceAtLeast(1)
        val h = backdropHeightPx.coerceAtLeast(1)
        val transparent = backgroundColor.copy(alpha = 0f).toArgb()
        val bmp = android.graphics.Bitmap.createBitmap(w, 2, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val fadeWidth = w * LEFT_GRADIENT_FADE_FRACTION
        val shader = if (isRtl) {
            android.graphics.LinearGradient(
                w.toFloat(), 0f, w - fadeWidth, 0f,
                intArrayOf(
                    backgroundColor.copy(alpha = 1f).toArgb(),
                    backgroundColor.copy(alpha = 0.95f).toArgb(),
                    backgroundColor.copy(alpha = 0.84f).toArgb(),
                    backgroundColor.copy(alpha = 0.70f).toArgb(),
                    backgroundColor.copy(alpha = 0.52f).toArgb(),
                    backgroundColor.copy(alpha = 0.34f).toArgb(),
                    backgroundColor.copy(alpha = 0.18f).toArgb(),
                    backgroundColor.copy(alpha = 0.07f).toArgb(),
                    transparent
                ),
                floatArrayOf(0f, 0.10f, 0.22f, 0.36f, 0.52f, 0.66f, 0.78f, 0.90f, 1f),
                android.graphics.Shader.TileMode.CLAMP
            )
        } else {
            android.graphics.LinearGradient(
                0f, 0f, fadeWidth, 0f,
                intArrayOf(
                    backgroundColor.copy(alpha = 1f).toArgb(),
                    backgroundColor.copy(alpha = 0.95f).toArgb(),
                    backgroundColor.copy(alpha = 0.84f).toArgb(),
                    backgroundColor.copy(alpha = 0.70f).toArgb(),
                    backgroundColor.copy(alpha = 0.52f).toArgb(),
                    backgroundColor.copy(alpha = 0.34f).toArgb(),
                    backgroundColor.copy(alpha = 0.18f).toArgb(),
                    backgroundColor.copy(alpha = 0.07f).toArgb(),
                    transparent
                ),
                floatArrayOf(0f, 0.10f, 0.22f, 0.36f, 0.52f, 0.66f, 0.78f, 0.90f, 1f),
                android.graphics.Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), 2f, android.graphics.Paint().apply {
            this.shader = shader
        })
        bmp.asImageBitmap()
    }
    // Animated gradient alpha (moved outside subcomposition scope)

    // Always-composed bottom gradient alpha (avoids add/remove during scroll)

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                if (!drawBackground) return@drawBehind
                drawRect(backgroundColor)
            }
            .onPreviewKeyEvent { randomEpisodePlaybackPending }
    ) {
        // Sticky background backdrop
        BackdropLayer(
            backdropRequest = backdropRequest,
            heroBackdropRequest = if (shouldShowSeedBackdropUnderlay) heroBackdropRequest else null,
            isScrolledPastHero = isScrolledPastHero,
            leftGradient = leftGradientBitmap,
        )

        // Single scrollable column with hero + content
        CompositionLocalProvider(
            LocalBringIntoViewSpec provides detailPageBringIntoViewSpec
        ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .recompositionHighlighter()
                .onPreviewKeyEvent { event ->
                    val native = event.nativeKeyEvent
                    if (native.action == KeyEvent.ACTION_DOWN) {
                        when (native.keyCode) {
                            KeyEvent.KEYCODE_DPAD_UP,
                            KeyEvent.KEYCODE_DPAD_DOWN,
                            KeyEvent.KEYCODE_DPAD_LEFT,
                            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                lastDetailDpadKey = native.keyCode
                                tapScroll.lastKey = native.keyCode
                                if (native.keyCode != KeyEvent.KEYCODE_DPAD_UP) {
                                    offscreenHeroFocusJob?.cancel()
                                }
                            }
                        }
                        if (native.keyCode == KeyEvent.KEYCODE_DPAD_DOWN && native.repeatCount == 0) {
                            val now = SystemClock.uptimeMillis()
                            tapScroll.rapidDown = now - tapScroll.lastDownAt <= RAPID_DOWN_TAP_MS
                            tapScroll.lastDownAt = now
                            if (tapScroll.rapidDown) {
                                coroutineScope.launch {
                                    val beforeIndex = listState.firstVisibleItemIndex
                                    val beforeOffset = listState.firstVisibleItemScrollOffset
                                    repeat(2) { withFrameNanos { } }
                                    val moved = listState.firstVisibleItemIndex != beforeIndex ||
                                        kotlin.math.abs(listState.firstVisibleItemScrollOffset - beforeOffset) > 2
                                    if (moved || listState.isScrollInProgress || !listState.canScrollForward) {
                                        return@launch
                                    }
                                    val remaining = remainingDetailScrollPx()
                                    val step = when {
                                        remaining <= 0 -> return@launch
                                        remaining == Int.MAX_VALUE -> with(localDensity) { 240.dp.toPx() }
                                        else -> remaining.toFloat()
                                    }
                                    listState.scroll { scrollBy(step) }
                                }
                            }
                        } else if (native.keyCode != KeyEvent.KEYCODE_DPAD_DOWN) {
                            tapScroll.rapidDown = false
                        }
                    }
                    false
                }
                .dpadVerticalFastScroll(
                    scrollableState = listState,
                    throttleHorizontalRepeats = false,
                    onFastScrollingChanged = { active ->
                        if (active) {
                            detailFastScrollToken += 1
                            detailFastScrolling = true
                            pinnedPageIndex = -1
                            pinnedPageOffset = 0
                        }
                    },
                    shouldHaltForward = {
                        val info = listState.layoutInfo
                        val lastIdx = info.totalItemsCount - 1
                        val lastVisible = info.visibleItemsInfo.lastOrNull { it.index == lastIdx }
                        lastIdx >= 0 && lastVisible != null &&
                            lastVisible.offset + lastVisible.size <= info.viewportEndOffset
                    },
                    resolveVerticalLanding = { sign ->
                        val layoutInfo = listState.layoutInfo
                        val visibleItems = layoutInfo.visibleItemsInfo
                        val lastIdx = layoutInfo.totalItemsCount - 1
                        val viewportEnd = layoutInfo.viewportEndOffset
                        val lastItemAtBottom = lastIdx >= 0 &&
                            visibleItems.lastOrNull { it.index == lastIdx }?.let {
                                it.offset + it.size <= viewportEnd
                            } == true
                        val upwardTopItem = if (sign < 0) {
                            visibleItems.firstOrNull()?.takeIf { it.offset > -it.size / 2 }
                        } else {
                            null
                        }
                        val target = when {
                            lastItemAtBottom -> visibleItems.lastOrNull { it.index == lastIdx }
                            upwardTopItem != null -> upwardTopItem
                            else -> visibleItems.firstOrNull { it.offset >= 0 }
                                ?: visibleItems.firstOrNull()
                        }
                        fun requesterForKey(key: Any?): FocusRequester? {
                            val name = key as? String ?: return null
                            return when {
                                name == "hero" -> heroPlayButtonFocusRequester
                                name == "season_tabs" -> selectedSeasonFocusRequester
                                name.startsWith("episodes_") || (name == "episodes" && !showsSeasonTabs(seasons)) ->
                                    seasonDownFocusRequester ?: selectedSeasonFocusRequester
                                else -> null
                            }
                        }
                        val primary = requesterForKey(target?.key)
                        val fallback = visibleItems.firstNotNullOfOrNull { item ->
                            requesterForKey(item.key)?.takeIf { it != primary }
                        }
                        val landingToken = detailFastScrollToken
                        coroutineScope.launch {
                            try {
                                val candidates = listOfNotNull(primary, fallback)
                                repeat(6) {
                                    for (requester in candidates) {
                                        val focused = runCatching {
                                            requester.requestFocus(FocusDirection.Enter)
                                        }.getOrDefault(false)
                                        if (focused) return@launch
                                    }
                                    withFrameNanos { }
                                }
                            } finally {
                                if (detailFastScrollToken == landingToken) {
                                    detailFastScrolling = false
                                }
                            }
                        }
                        null
                    }
                ),
            state = listState
        ) {
            // Hero as first item in the lazy column
            item(key = "hero", contentType = "hero") {
                Box(modifier = Modifier.bringIntoViewResponder(heroNoScrollResponder)) {
                    val regularEpisodes = remember(meta.videos) {
                        meta.videos.mapNotNull { video ->
                            val season = video.season?.takeIf { it > 0 } ?: return@mapNotNull null
                            video.episode?.let { season to it }
                        }.distinct()
                    }
                    HeroContentSection(
                        meta = meta,
                        episodeCount = if (isSeries) regularEpisodes.size else 0,
                        watchedEpisodeCount = regularEpisodes.count {
                            it in watchedEpisodes || episodeProgressMap[it]?.isCompleted() == true
                        },
                        nextEpisode = nextEpisode,
                        nextToWatch = nextToWatch,
                        onPlayClick = { if (shufflePoolEmpty) showRandomEpisodeOverlay = true else heroPlayClick() },
                        isPlayEnabled = shufflePoolEmpty || isPlayEnabled,
                        onPlayLongPress = if (!shufflePoolEmpty && isPlayEnabled && (showManualPlayOption || nextToWatch?.isResume == true)) {
                            { showHeroPlayOptionsDialog = true }
                        } else {
                            null
                        },
                        bookmark = bookmark,
                        bookmarkOffered = bookmarkOffered,
                        onBookmarkStatusPicked = onBookmarkStatusPicked,
                        onBookmarkRemoved = onBookmarkRemoved,
                        isMovieWatched = isMovieWatched,
                        isMovieWatchedPending = isMovieWatchedPending,
                        onToggleMovieWatched = onToggleMovieWatched,
                        ratingState = titleRatingState,
                        onRateClick = { showRatingDialog = true },
                        showFullReleaseDate = showFullReleaseDate,
                        showRandomEpisodeButton = showRandomEpisodeButton,
                        onRandomEpisodeClick = {
                            if (!episodeShuffle.enabled) {
                                showRandomEpisodeOverlay = true
                            } else if (!stoppingShuffle) {
                                stoppingShuffle = true
                                coroutineScope.launch {
                                    try {
                                        onEpisodeShuffleChange(episodeShuffle.copy(enabled = false))
                                    } finally {
                                        stoppingShuffle = false
                                    }
                                }
                            }
                        },
                        episodeShuffle = episodeShuffle,
                        shuffleActionPending = stoppingShuffle,
                        randomEpisodeFocusRequester = randomEpisodeFocusRequester,
                        playButtonFocusRequester = heroPlayButtonFocusRequester,
                        onHeroActionFocused = {
                            if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                                coroutineScope.launch {
                                    listState.animateScrollToItem(0)
                                }
                            }
                            initialHeroFocusRequested = true
                            if (pendingRestoreType != RestoreTarget.HERO) {
                                clearPendingRestore()
                            }
                        },
                        restorePlayFocusToken = if (pendingRestoreType == RestoreTarget.HERO) restoreFocusToken else 0,
                        onPlayFocusRestored = {
                            initialHeroFocusRequested = true
                            clearPendingRestore()
                        },
                        onShowFullDescription = { showSynopsisOverlay = true },
                        onTruncationChanged = { synopsisTruncated = it }
                    )
                }
            }

            // Season tabs and episodes for series
            val showSeasonTabs = isSeries && showsSeasonTabs(seasons)
            val showEpisodesRow = isSeries && seasons.isNotEmpty()
            if (showSeasonTabs) {
                item(key = "season_tabs", contentType = "season_tabs") {
                    Box(
                        modifier = Modifier
                            .onSizeChanged { seasonTabsHeightPx = it.height }
                            .bringIntoViewResponder(detailRowBringIntoViewResponder)
                            .onPreviewKeyEvent { event ->
                                val native = event.nativeKeyEvent
                                native.keyCode == KeyEvent.KEYCODE_DPAD_UP &&
                                    native.action == KeyEvent.ACTION_DOWN &&
                                    native.repeatCount == 0 &&
                                    focusHeroFromOffscreen()
                            }
                    ) {
                        SeasonTabs(
                            seasons = seasons,
                            selectedSeason = selectedSeason,
                            onSeasonSelected = { season ->
                                dismissReturnEpisodeFocus()
                                onSeasonSelected(season)
                            },
                            onSeasonLongPress = { seasonOptionsDialogSeason = it },
                            selectedTabFocusRequester = selectedSeasonFocusRequester,
                            upFocusRequester = heroPlayFocusRequester,
                            downFocusRequester = seasonDownFocusRequester,
                            isFocusEnabled = pendingRestoreType != RestoreTarget.EPISODE,
                            posterStyle = seasonPosterStyle
                        )
                    }
                }
            }
            if (showEpisodesRow) {
                item(key = "episodes", contentType = "episodes") {
                    val seasonOrder = remember(seasons) { seasonTabOrder(seasons) }
                    AnimatedContent(
                        targetState = SeasonEpisodes(selectedSeason, episodesForSeason),
                        contentKey = { it.season },
                        transitionSpec = {
                            val from = seasonOrder.indexOf(initialState.season)
                            val to = seasonOrder.indexOf(targetState.season)
                            val direction = if (to >= from) 1 else -1
                            val enter = slideInHorizontally(NuvioMotion.mediumTween()) { width -> direction * width / 4 } +
                                fadeIn(NuvioMotion.mediumTween())
                            val exit = slideOutHorizontally(NuvioMotion.mediumTween()) { width -> -direction * width / 4 } +
                                fadeOut(NuvioMotion.focusTween())
                            enter togetherWith exit using SizeTransform(clip = false)
                        },
                        label = "seasonEpisodesSwitch"
                    ) { rowState ->
                        // The outgoing season's row stays composed while it animates out; keep it out of
                        // focus, restore and scroll handling so it can't act on the new season's state.
                        val isCurrentRow = rowState.season == selectedSeason
                        val rowSeason = rowState.season
                        val rowEpisodes = rowState.episodes
                        val rowEpisodeFocusRequesters = if (isCurrentRow) {
                            seasonEpisodeFocusRequesters
                        } else {
                            remember(rowSeason) {
                                episodeFocusRequestersBySeason.getOrPut(rowSeason) { mutableMapOf() }
                            }
                        }
                        val visibleEpisodeRestoreId = if (isCurrentRow && pendingRestoreType == RestoreTarget.EPISODE) {
                            resolveVisibleEpisodeRestoreId(
                                requestedId = pendingRestoreEpisodeId,
                                episodesForSeason = rowEpisodes,
                                nextVideoId = nextToWatch?.nextVideoId
                            )
                        } else {
                            null
                        }
                        Box(
                            modifier = Modifier
                                .onSizeChanged { episodesRowHeightPx = it.height }
                                .bringIntoViewResponder(episodeRowStayVerticalResponder)
                                .onPreviewKeyEvent { event ->
                                    val native = event.nativeKeyEvent
                                    !showSeasonTabs &&
                                        native.keyCode == KeyEvent.KEYCODE_DPAD_UP &&
                                        native.action == KeyEvent.ACTION_DOWN &&
                                        native.repeatCount == 0 &&
                                        focusHeroFromOffscreen()
                                }
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.detail_hold_for_options),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = NuvioTheme.extendedColors.textSecondary,
                                    modifier = Modifier.padding(horizontal = NuvioTheme.spacing.xxxl)
                                )
                                EpisodesRow(
                                    episodes = rowEpisodes,
                                    episodeProgressMap = episodeProgressMap,
                                    watchedEpisodes = watchedEpisodes,
                                    episodeWatchedPendingKeys = episodeWatchedPendingKeys,
                                    blurUnwatchedEpisodes = blurUnwatchedEpisodes,
                                    episodeOptionsOverlayStyle = episodeOptionsOverlayStyle,
                                    posterCardCornerRadiusDp = posterCardCornerRadiusDp,
                                    onEpisodeClick = episodeClick,
                                    canPlayEpisode = canPlayEpisode,
                                    onEpisodeManualPlayClick = episodeManualClick,
                                    onEpisodeStartFromBeginningClick = { video ->
                                        if (canPlayEpisode(video)) markEpisodeRestore(video.id)
                                        onEpisodeStartFromBeginningClick(video)
                                    },
                                    showManualPlayOption = showManualPlayOption,
                                    onToggleEpisodeWatched = onToggleEpisodeWatched,
                                    onMarkSeasonWatched = onMarkSeasonWatched,
                                    onMarkSeasonUnwatched = onMarkSeasonUnwatched,
                                    isSeasonFullyWatched = isSeasonFullyWatched(rowSeason),
                                    selectedSeason = rowSeason,
                                    onMarkPreviousEpisodesWatched = onMarkPreviousEpisodesWatched,
                                    upFocusRequester = if (showSeasonTabs) selectedSeasonFocusRequester else heroPlayFocusRequester,
                                    episodeFocusRequesters = rowEpisodeFocusRequesters,
                                    onSeasonEdgeReached = onSeasonEdgeReached@{ direction ->
                                        if (pendingRestoreType == RestoreTarget.EPISODE || pendingSeasonEdgeFocus != null) {
                                            return@onSeasonEdgeReached false
                                        }
                                        val currentIndex = seasonOrder.indexOf(selectedSeason)
                                        val targetSeason = seasonOrder.getOrNull(currentIndex + direction)
                                        if (currentIndex < 0 || targetSeason == null) return@onSeasonEdgeReached false
                                        dismissReturnEpisodeFocus()
                                        seasonEdgePageScroll = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                                        pendingSeasonEdgeFocus = targetSeason to direction
                                        onSeasonSelected(targetSeason)
                                        true
                                    },
                                    restoreEpisodeId = visibleEpisodeRestoreId,
                                    restoreFocusToken = if (isCurrentRow && pendingRestoreType == RestoreTarget.EPISODE) restoreFocusToken else 0,
                                    onRestoreFocusHandled = {
                                        val isStaleEpisodeRestore =
                                            pendingRestoreType == RestoreTarget.EPISODE &&
                                                pendingRestoreEpisodeId != null &&
                                                visibleEpisodeRestoreId != null &&
                                                pendingRestoreEpisodeId != visibleEpisodeRestoreId
                                        if (!isStaleEpisodeRestore) {
                                            clearPendingRestore()
                                        }
                                    },
                                    onEpisodeFocused = { episodeId ->
                                        lastFocusedEpisodeIdBySeason[rowSeason] = episodeId
                                        if (lastDetailDpadKey == KeyEvent.KEYCODE_DPAD_UP && !showSeasonTabs) {
                                            val episodeListItemIndex = 1 + if (showSeasonTabs) 1 else 0
                                            val episodeItem = listState.layoutInfo.visibleItemsInfo
                                                .firstOrNull { it.index == episodeListItemIndex }
                                            if (episodeItem == null || episodeItem.offset < 0) {
                                                coroutineScope.launch {
                                                    listState.animateScrollToItem(episodeListItemIndex)
                                                }
                                            }
                                        }
                                    },
                                    scrollToEpisodeId = if (!isCurrentRow || lastFocusedEpisodeIdBySeason[rowSeason] != null) {
                                        null
                                    } else if (!initialEpisodeScrollDone && pendingRestoreType != RestoreTarget.EPISODE) {
                                        val ntwId = nextToWatch?.nextVideoId
                                            ?: nextToWatch?.let { ntw -> rowEpisodes.firstOrNull { it.season == ntw.nextSeason && it.episode == ntw.nextEpisode }?.id }
                                        if (ntwId != null) {
                                            ntwId
                                        } else if (nextToWatch != null) {
                                            // nextToWatch resolved but target is in a different season — mark done and fall through.
                                            initialEpisodeScrollDone = true
                                            defaultSeriesVideo?.id?.takeIf { defaultId -> rowEpisodes.any { it.id == defaultId } }
                                        } else {
                                            // nextToWatch not yet calculated — emit null so LaunchedEffect waits.
                                            null
                                        }
                                    } else if (lastFocusedEpisodeIdBySeason[rowSeason] == null && !initialEpisodeScrollDone && pendingRestoreType != RestoreTarget.EPISODE) {
                                        // Initial scroll not yet done; fall back to default only if user hasn't focused anything yet.
                                        defaultSeriesVideo?.id?.takeIf { defaultId -> rowEpisodes.any { it.id == defaultId } }
                                    } else null,
                                    onScrollToEpisodeHandled = {
                                        initialEpisodeScrollDone = true
                                    },
                                    anchorEpisodeId = lastFocusedEpisodeIdBySeason[rowSeason],
                                    windowResetKey = meta.id,
                                    ratingMedia = { video -> meta.ratingReference(video) },
                                    isInteractive = isCurrentRow
                                )
                            }
                        }
                    }
            }
        }

        }
        }

        seasonOptionsDialogSeason?.let { season ->
            val hasPreviousSeasons = remember(season, seasons) {
                seasons.any { it != 0 && it < season }
            }
            SeasonOptionsDialog(
                season = season,
                isFullyWatched = isSeasonFullyWatched(season),
                hasPreviousSeasons = hasPreviousSeasons,
                onDismiss = { seasonOptionsDialogSeason = null },
                onMarkSeasonWatched = {
                    onMarkSeasonWatched(season)
                    seasonOptionsDialogSeason = null
                },
                onMarkSeasonUnwatched = {
                    onMarkSeasonUnwatched(season)
                    seasonOptionsDialogSeason = null
                },
                onMarkPreviousSeasonsWatched = {
                    onMarkPreviousSeasonsWatched(season)
                    seasonOptionsDialogSeason = null
                }
            )
        }

        if (showRatingDialog && titleRatingState.isAvailable) {
            RatingDialog(
                media = titleRatingMedia,
                title = meta.name,
                state = titleRatingState,
                onDismiss = { showRatingDialog = false }
            )
        }

        if (showHeroPlayOptionsDialog && isPlayEnabled) {
            PlayManualOverrideDialog(
                title = meta.name,
                subtitle = nextToWatch?.displayText ?: stringResource(R.string.hero_play),
                onDismiss = { showHeroPlayOptionsDialog = false },
                showPlayManually = showManualPlayOption,
                onPlayManually = {
                    showHeroPlayOptionsDialog = false
                    heroPlayManualClick()
                },
                showStartFromBeginning = nextToWatch?.isResume == true,
                onStartFromBeginning = {
                    showHeroPlayOptionsDialog = false
                    heroPlayStartFromBeginningClick()
                }
            )
        }

        if (showRandomEpisodeOverlay && showRandomEpisodeButton) {
            EpisodeShuffleDialog(
                meta = meta,
                shuffleSettings = episodeShuffle,
                onSaveSettings = onEpisodeShuffleChange,
                watchedEpisodes = watchedEpisodes,
                episodeProgress = episodeProgressMap,
                blurUnwatchedEpisodes = blurUnwatchedEpisodes,
                showManualPlayOption = showManualPlayOption,
                onDismiss = {
                    showRandomEpisodeOverlay = false
                    coroutineScope.launch { randomEpisodeFocusRequester.requestFocusAfterFrames() }
                },
                onPlay = { video ->
                    if (canPlayEpisode(video)) {
                        randomEpisodePlaybackPending = true
                        showRandomEpisodeOverlay = false
                        video.season?.let(onSeasonSelected)
                    }
                    episodeClick(video)
                },
                onPlayManually = { video ->
                    if (canPlayEpisode(video)) {
                        randomEpisodePlaybackPending = true
                        showRandomEpisodeOverlay = false
                        video.season?.let(onSeasonSelected)
                    }
                    episodeManualClick(video)
                },
                onStartFromBeginning = { video ->
                    if (canPlayEpisode(video)) {
                        randomEpisodePlaybackPending = true
                        showRandomEpisodeOverlay = false
                        video.season?.let(onSeasonSelected)
                        markEpisodeRestore(video.id)
                    }
                    onEpisodeStartFromBeginningClick(video)
                }
            )
        }

        meta.description?.takeIf { showSynopsisOverlay && it.isNotBlank() }?.let { synopsis ->
            SynopsisOverlay(
                title = meta.name,
                description = synopsis,
                onDismiss = { showSynopsisOverlay = false }
            )
        }
        if (randomEpisodePlaybackPending) {
            PlaybackHandoffBackdrop(backdropUrl = heroBackdropUrl ?: meta.backdropUrl)
        }
    }
}

@Composable
private fun PlaybackHandoffBackdrop(backdropUrl: String?) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (!backdropUrl.isNullOrBlank()) {
            val context = LocalContext.current
            val density = LocalDensity.current
            val configuration = LocalConfiguration.current
            val widthPx = remember(configuration, density) {
                with(density) { configuration.screenWidthDp.dp.roundToPx() }
            }
            val heightPx = remember(configuration, density) {
                with(density) { configuration.screenHeightDp.dp.roundToPx() }
            }
            val request = remember(context, backdropUrl, widthPx, heightPx) {
                ImageRequest.Builder(context)
                    .data(backdropUrl)
                    .crossfade(false)
                    .size(width = widthPx, height = heightPx)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopEnd
            )
        }
    }
}

@Composable
private fun BackdropLayer(
    backdropRequest: ImageRequest,
    heroBackdropRequest: ImageRequest? = null,
    isScrolledPastHero: Boolean,
    leftGradient: ImageBitmap,
) {
    var showHeroBackdropUnderlay by remember(heroBackdropRequest, backdropRequest) {
        mutableStateOf(heroBackdropRequest != null)
    }
    val backdropAlphaState = animateFloatAsState(
        targetValue = if (isScrolledPastHero) 0.15f else 1f,
        animationSpec = tween(durationMillis = if (isScrolledPastHero) 300 else 800),
        label = "backdropFade"
    )
    val gradientAlphaState = animateFloatAsState(
        targetValue = if (isScrolledPastHero) 0f else 1f,
        animationSpec = tween(durationMillis = if (isScrolledPastHero) 300 else 800),
        label = "gradientFade"
    )
    Box(modifier = Modifier.fillMaxSize()) {
        // Show hero backdrop from previous screen as persistent underlay
        // to prevent flash/re-render during navigation transition
        if (showHeroBackdropUnderlay && heroBackdropRequest != null) {
            AsyncImage(
                model = heroBackdropRequest,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                alpha = backdropAlphaState.value,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopEnd
            )
        }
        AsyncImage(
            model = backdropRequest,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            alpha = backdropAlphaState.value,
            onSuccess = { showHeroBackdropUnderlay = false },
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopEnd
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    onDrawBehind {
                        if (gradientAlphaState.value > 0f) {
                            val srcWidth = kotlin.math.ceil(leftGradient.width * LEFT_GRADIENT_FADE_FRACTION).toInt()
                                .coerceIn(1, leftGradient.width)
                            val dstWidth = kotlin.math.ceil(size.width * srcWidth / leftGradient.width).toInt()
                            val rtl = layoutDirection == LayoutDirection.Rtl
                            drawImage(
                                leftGradient,
                                srcOffset = androidx.compose.ui.unit.IntOffset(
                                    if (rtl) leftGradient.width - srcWidth else 0,
                                    0
                                ),
                                srcSize = androidx.compose.ui.unit.IntSize(srcWidth, leftGradient.height),
                                dstOffset = androidx.compose.ui.unit.IntOffset(
                                    if (rtl) size.width.toInt() - dstWidth else 0,
                                    0
                                ),
                                dstSize = androidx.compose.ui.unit.IntSize(dstWidth, size.height.toInt()),
                                alpha = gradientAlphaState.value,
                                filterQuality = androidx.compose.ui.graphics.FilterQuality.Low
                            )
                        }
                    }
                }
        )
    }
}

