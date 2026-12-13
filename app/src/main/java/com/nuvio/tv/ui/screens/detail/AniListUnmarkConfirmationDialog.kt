package com.nuvio.tv.ui.screens.detail

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.party.ConfirmDialog

/** Asks before an unmark that lowers the AniList progress. Cancel has focus first. */
@Composable
fun AniListUnmarkConfirmationDialog(
    request: AniListUnmarkRequest,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val title: String
    val message: String
    when (request) {
        is AniListUnmarkRequest.Episode -> {
            val code = stringResource(R.string.season_episode_format, request.season, request.episode)
            val name = request.video.title.trim().takeIf(String::isNotBlank)?.let { "$code $it" } ?: code
            title = stringResource(R.string.anilist_unmark_episode_title)
            message = if (request.episode <= 1) {
                stringResource(R.string.anilist_unmark_removes_message, name)
            } else {
                stringResource(R.string.anilist_unmark_episode_message, name)
            }
        }
        is AniListUnmarkRequest.Season -> {
            title = stringResource(R.string.anilist_unmark_season_title)
            message = if (request.removesEntry) {
                stringResource(R.string.anilist_unmark_removes_message, stringResource(R.string.episodes_season, request.season))
            } else {
                stringResource(R.string.anilist_unmark_season_message, request.season)
            }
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
