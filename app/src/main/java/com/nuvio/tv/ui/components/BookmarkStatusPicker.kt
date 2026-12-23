package com.nuvio.tv.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.tracking.CardListStatus
import com.nuvio.tv.data.anilist.BookmarkState
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme

/** The bookmark button's label, or null when AniList cannot track the title and there is none. */
internal fun bookmarkMenuLabel(state: BookmarkState?): Int? = when {
    state == null -> null
    state.status == null -> R.string.bookmark_add
    else -> R.string.bookmark_change
}

/** The picker's rows. Rewatching only makes sense for a title that was already finished. */
internal fun bookmarkPickerStatuses(current: CardListStatus?): List<CardListStatus> = buildList {
    add(CardListStatus.WATCHING)
    add(CardListStatus.PLANNING)
    add(CardListStatus.COMPLETED)
    add(CardListStatus.PAUSED)
    add(CardListStatus.DROPPED)
    if (current == CardListStatus.COMPLETED || current == CardListStatus.REWATCHING) {
        add(CardListStatus.REWATCHING)
    }
}

/**
 * What a pick has to write: null when [picked] is already set. Completed goes through again, as it also
 * clears playback positions, which a title can have been given since.
 */
internal fun bookmarkStatusToWrite(current: CardListStatus?, picked: CardListStatus): CardListStatus? =
    picked.takeIf { it != current || it == CardListStatus.COMPLETED }

private fun CardListStatus.labelRes(): Int = when (this) {
    CardListStatus.WATCHING -> R.string.bookmark_status_watching
    CardListStatus.PLANNING -> R.string.bookmark_status_planning
    CardListStatus.COMPLETED -> R.string.bookmark_status_completed
    CardListStatus.PAUSED -> R.string.bookmark_status_paused
    CardListStatus.DROPPED -> R.string.bookmark_status_dropped
    CardListStatus.REWATCHING -> R.string.bookmark_status_rewatching
}

/** Picking or removing also calls [onDismiss], so the caller only has to write in the callbacks. */
@Composable
fun BookmarkStatusPicker(
    title: String,
    state: BookmarkState,
    onPick: (CardListStatus) -> Unit,
    onRemove: () -> Unit, // called only after any confirmation the picker shows
    onDismiss: () -> Unit
) {
    var confirmingRemoval by remember { mutableStateOf(false) }
    var cancelledRemoval by remember { mutableStateOf(false) }

    if (confirmingRemoval) {
        ConfirmDialog(
            title = stringResource(R.string.bookmark_remove_confirm_title),
            message = stringResource(R.string.bookmark_remove_confirm_message, title),
            confirmLabel = stringResource(R.string.bookmark_remove),
            onConfirm = {
                onRemove()
                onDismiss()
            },
            onDismiss = {
                confirmingRemoval = false
                cancelledRemoval = true
            }
        )
        return
    }

    val statuses = bookmarkPickerStatuses(state.status)
    val initialFocus = remember { FocusRequester() }
    // After a cancelled removal the focus goes back to the row that asked.
    val focusRemove = cancelledRemoval && state.status != null
    val focusedStatus = state.status ?: statuses.first()
    NuvioDialog(onDismiss = onDismiss, title = title) {
        // Wait for the dialog's window: after the confirmation closes, an earlier request is
        // overridden by the window's default focus on the first row.
        val windowFocused = LocalWindowInfo.current.isWindowFocused
        LaunchedEffect(windowFocused) {
            if (windowFocused) initialFocus.requestFocusAfterFrames()
        }
        Column(
            // The padding keeps the focused row's scale inside the scroll area's clip.
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(vertical = NuvioTheme.spacing.xs),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
        ) {
            statuses.forEach { status ->
                val isCurrent = status == state.status
                PickerRow(
                    label = stringResource(status.labelRes()),
                    isCurrent = isCurrent,
                    modifier = Modifier
                        .semantics { selected = isCurrent }
                        .then(
                            if (!focusRemove && status == focusedStatus) {
                                Modifier.focusRequester(initialFocus)
                            } else {
                                Modifier
                            }
                        ),
                    onClick = {
                        bookmarkStatusToWrite(state.status, status)?.let(onPick)
                        onDismiss()
                    }
                )
            }
            if (state.status != null) {
                PickerRow(
                    label = stringResource(R.string.bookmark_remove),
                    isCurrent = false,
                    modifier = if (focusRemove) Modifier.focusRequester(initialFocus) else Modifier,
                    onClick = {
                        if (state.removalLosesData) {
                            confirmingRemoval = true
                        } else {
                            onRemove()
                            onDismiss()
                        }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PickerRow(
    label: String,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        colors = ButtonDefaults.colors(
            containerColor = NuvioTheme.colors.BackgroundCard,
            contentColor = NuvioTheme.colors.TextPrimary
        )
    ) {
        Text(label, modifier = Modifier.weight(1f))
        if (isCurrent) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                modifier = Modifier.size(NuvioTheme.spacing.lg)
            )
        }
    }
}
