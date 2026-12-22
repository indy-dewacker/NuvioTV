package com.nuvio.tv.ui.components

import androidx.compose.runtime.Composable
import com.nuvio.tv.core.tracking.CardListStatus
import com.nuvio.tv.data.anilist.BookmarkState

/** Stub until the Home ticket: draws nothing. */
@Composable
fun BookmarkStatusPicker(
    title: String,
    state: BookmarkState,
    onPick: (CardListStatus) -> Unit,
    onRemove: () -> Unit, // called only after any confirmation the picker shows
    onDismiss: () -> Unit
) = Unit
