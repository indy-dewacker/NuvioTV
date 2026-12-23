package com.nuvio.tv.ui.screens.home

import android.view.KeyEvent as AndroidKeyEvent
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.focusScale
import kotlinx.coroutines.delay

private const val UNDO_VISIBLE_MS = 6_000L
private const val LONG_PRESS_HINT_VISIBLE_MS = 8_000L

/** A card that was just removed from Continue Watching and can still be put back. */
data class RemovedFromContinueWatching(
    val title: String,
    /** Whether the removal also deleted a saved position, which the notice has to say. */
    val deletedPosition: Boolean
)

/**
 * Offers to put back a card that was just removed. It is its own window so Undo can take focus
 * without disturbing the row's focus restoration; Back closes it, and a direction closes it and
 * then moves on Home, so the press is not lost.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun RemovedFromContinueWatchingNotice(
    removed: RemovedFromContinueWatching,
    onUndo: () -> Unit,
    onDismiss: () -> Unit
) {
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val undoFocusRequester = remember { FocusRequester() }
    val accessibilityManager = LocalAccessibilityManager.current
    val homeView = LocalView.current
    var leaving by remember { mutableStateOf(false) }

    LaunchedEffect(removed) {
        delay(
            accessibilityManager?.calculateRecommendedTimeoutMillis(
                originalTimeoutMillis = UNDO_VISIBLE_MS,
                containsText = true,
                containsControls = true
            ) ?: UNDO_VISIBLE_MS
        )
        latestOnDismiss()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        LaunchedEffect(window) {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            undoFocusRequester.requestFocus()
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(NuvioTheme.spacing.xxl)
                .onPreviewKeyEvent { event ->
                    val native = event.nativeKeyEvent
                    val isDirection = native.keyCode in DIRECTION_KEYS
                    if (isDirection && native.action == AndroidKeyEvent.ACTION_DOWN && !leaving) {
                        leaving = true
                        onDismiss()
                        homeView.post {
                            val home = homeView.rootView
                            home.dispatchKeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, native.keyCode))
                            home.dispatchKeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_UP, native.keyCode))
                        }
                    }
                    isDirection
                },
            contentAlignment = Alignment.BottomCenter
        ) {
            NoticeSurface {
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .semantics { liveRegion = LiveRegionMode.Polite }
                ) {
                    Text(
                        text = stringResource(R.string.cw_removed_notice, removed.title),
                        style = MaterialTheme.typography.bodyLarge,
                        color = NuvioTheme.colors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (removed.deletedPosition) {
                        Text(
                            text = stringResource(R.string.cw_removed_notice_position),
                            style = MaterialTheme.typography.bodyMedium,
                            color = NuvioTheme.colors.TextSecondary
                        )
                    }
                }
                HomeActionButton(
                    text = stringResource(R.string.action_undo),
                    onClick = onUndo,
                    modifier = Modifier.focusRequester(undoFocusRequester)
                )
            }
        }
    }
}

/** Tells a new viewer that cards have a menu. It never takes focus. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun LongPressHint(
    onShown: () -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnShown by rememberUpdatedState(onShown)
    LaunchedEffect(Unit) {
        delay(LONG_PRESS_HINT_VISIBLE_MS)
        latestOnShown()
    }
    NoticeSurface(modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        Text(
            text = stringResource(R.string.home_long_press_hint),
            style = MaterialTheme.typography.bodyLarge,
            color = NuvioTheme.colors.TextPrimary
        )
    }
}

/** An empty Home with the one step that fills it. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun HomeEmptyState(
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val actionFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { actionFocusRequester.requestFocus() }
    }
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg, Alignment.CenterVertically)
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = NuvioTheme.colors.TextSecondary,
            textAlign = TextAlign.Center
        )
        HomeActionButton(
            text = actionLabel,
            onClick = onAction,
            modifier = Modifier.focusRequester(actionFocusRequester)
        )
    }
}

@Composable
private fun NoticeSurface(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    val shape = RoundedCornerShape(NuvioTheme.radii.lg)
    Row(
        modifier = modifier
            .widthIn(max = 640.dp)
            .background(NuvioTheme.colors.BackgroundElevated, shape)
            .border(NuvioTheme.spacing.hairline, NuvioTheme.colors.Border, shape)
            .padding(horizontal = NuvioTheme.spacing.xl, vertical = NuvioTheme.spacing.md),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xl),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HomeActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        scale = ButtonDefaults.scale(focusedScale = focusScale()),
        shape = ButtonDefaults.shape(RoundedCornerShape(NuvioTheme.radii.md)),
        colors = ButtonDefaults.colors(
            containerColor = NuvioTheme.colors.BackgroundCard,
            contentColor = NuvioTheme.colors.TextPrimary
        )
    ) {
        Text(text)
    }
}

private val DIRECTION_KEYS = setOf(
    AndroidKeyEvent.KEYCODE_DPAD_UP,
    AndroidKeyEvent.KEYCODE_DPAD_DOWN,
    AndroidKeyEvent.KEYCODE_DPAD_LEFT,
    AndroidKeyEvent.KEYCODE_DPAD_RIGHT
)
