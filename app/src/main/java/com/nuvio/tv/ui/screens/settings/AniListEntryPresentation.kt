package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.nuvio.tv.data.anilist.AniListAuthState

/** The status value the AniList row shows on its trailing side. */
internal enum class AniListEntryStatus { CONNECT, CONNECTED, RECONNECT }

internal data class AniListEntryPresentation(
    val status: AniListEntryStatus,
    val subtitleLines: List<String>
)

/** The resource texts the AniList row is built from, passed in so the row logic stays plain Kotlin. */
internal class AniListEntryTexts(
    val description: String,
    val connectedAs: (userName: String) -> String,
    val expires: (date: String) -> String,
    val pendingChanges: (count: Int) -> String
)

internal fun aniListEntryPresentation(
    state: AniListSettingsUiState,
    texts: AniListEntryTexts,
    formatDate: (Long) -> String = { formatAniListExpiryDate(it) }
): AniListEntryPresentation {
    val pendingLine = state.pendingCount.takeIf { it > 0 }?.let(texts.pendingChanges)
    return when (val auth = state.authState) {
        AniListAuthState.Disconnected -> AniListEntryPresentation(
            status = AniListEntryStatus.CONNECT,
            subtitleLines = listOf(texts.description)
        )
        is AniListAuthState.Connected -> AniListEntryPresentation(
            status = AniListEntryStatus.CONNECTED,
            subtitleLines = listOfNotNull(
                texts.connectedAs(auth.userName),
                texts.expires(formatDate(auth.expiresAtEpochMs)),
                pendingLine
            )
        )
        is AniListAuthState.NeedsReconnection -> AniListEntryPresentation(
            status = AniListEntryStatus.RECONNECT,
            subtitleLines = listOfNotNull(
                texts.connectedAs(auth.userName),
                auth.expiresAtEpochMs?.let { texts.expires(formatDate(it)) },
                pendingLine
            )
        )
    }
}

/** The "Use AniList for anime" toggle shows only while an account is linked. */
internal fun showsAniListToggle(state: AniListSettingsUiState): Boolean = state.hasAccount

internal enum class AniListEntryAction { CONFIRM_DISCONNECT, START_CONNECT }

/**
 * What choosing the AniList row does. AniList has no account dialog: a linked account goes straight
 * to the disconnect confirmation, any other state (disconnected or needing reconnection) to the QR page.
 */
internal fun aniListEntryAction(authState: AniListAuthState): AniListEntryAction =
    if (authState is AniListAuthState.Connected) {
        AniListEntryAction.CONFIRM_DISCONNECT
    } else {
        AniListEntryAction.START_CONNECT
    }

/** Calls [onLeave] when this leaves the composition: the connect page listens only while the screen shows. */
@Composable
internal fun StopAniListConnectOnLeave(onLeave: () -> Unit) {
    val currentOnLeave by rememberUpdatedState(onLeave)
    DisposableEffect(Unit) {
        onDispose { currentOnLeave() }
    }
}
