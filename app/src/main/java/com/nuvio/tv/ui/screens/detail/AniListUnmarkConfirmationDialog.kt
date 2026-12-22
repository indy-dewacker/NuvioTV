package com.nuvio.tv.ui.screens.detail

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.core.tracking.CardListStatus
import com.nuvio.tv.ui.components.ConfirmDialog

/** The dialog's body: a rewatch keeps the entry, so unmarking from episode 1 only lowers its progress. */
internal fun unmarkMessageRes(request: AniListUnmarkRequest, status: CardListStatus?): Int {
    val fromStart = when (request) {
        is AniListUnmarkRequest.Episode -> request.episode <= 1
        is AniListUnmarkRequest.Season -> request.removesEntry
        is AniListUnmarkRequest.Title -> request.removesEntry
    }
    return when {
        fromStart && status == CardListStatus.REWATCHING -> R.string.anilist_unmark_rewatch_message
        fromStart -> R.string.anilist_unmark_removes_message
        request is AniListUnmarkRequest.Episode -> R.string.anilist_unmark_episode_message
        request is AniListUnmarkRequest.Title -> R.string.anilist_unmark_title_message
        else -> R.string.anilist_unmark_season_message
    }
}

/** Asks before an unmark that lowers the AniList progress. Cancel has focus first. */
@Composable
fun AniListUnmarkConfirmationDialog(
    request: AniListUnmarkRequest,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    status: CardListStatus? = null
) {
    val messageRes = unmarkMessageRes(request, status)
    val title: String
    val message: String
    when (request) {
        is AniListUnmarkRequest.Episode -> {
            val code = stringResource(R.string.season_episode_format, request.season, request.episode)
            val name = request.video.title.trim().takeIf(String::isNotBlank)?.let { "$code $it" } ?: code
            title = stringResource(R.string.anilist_unmark_episode_title)
            message = stringResource(messageRes, name)
        }
        is AniListUnmarkRequest.Season -> {
            title = stringResource(R.string.anilist_unmark_season_title)
            message = if (messageRes == R.string.anilist_unmark_season_message) {
                stringResource(messageRes, request.season)
            } else {
                stringResource(messageRes, stringResource(R.string.episodes_season, request.season))
            }
        }
        is AniListUnmarkRequest.Title -> {
            title = stringResource(R.string.anilist_unmark_episode_title)
            message = stringResource(messageRes, request.name)
        }
    }
    ConfirmDialog(
        title = title,
        message = message,
        confirmLabel = stringResource(R.string.anilist_unmark_confirm),
        onConfirm = onConfirm,
        onDismiss = onDismiss
    )
}
