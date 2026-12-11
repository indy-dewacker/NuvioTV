package com.nuvio.tv.ui.screens.detail

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.theme.NuvioTheme

/** Asks before an unmark that lowers the AniList progress, built like the tracker removal dialog. */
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
            message = stringResource(R.string.anilist_unmark_episode_message, name)
        }
        is AniListUnmarkRequest.Season -> {
            title = stringResource(R.string.anilist_unmark_season_title)
            message = stringResource(R.string.anilist_unmark_season_message, request.season)
        }
    }
    NuvioDialog(
        onDismiss = onDismiss,
        title = title,
        subtitle = message,
        width = 560.dp,
        suppressFirstKeyUp = false
    ) {
        Button(
            onClick = onConfirm,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.anilist_unmark_confirm))
        }
        Button(
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.colors(
                containerColor = NuvioTheme.colors.BackgroundCard,
                contentColor = NuvioTheme.colors.TextPrimary
            )
        ) {
            Text(stringResource(R.string.action_cancel))
        }
    }
}
