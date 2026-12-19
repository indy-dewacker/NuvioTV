package com.nuvio.tv.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionButton
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionRow

@Composable
internal fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cancelFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { cancelFocusRequester.requestFocusAfterFrames() }
    NuvioDialog(
        onDismiss = onDismiss,
        title = title,
        subtitle = message,
    ) {
        SettingsDialogActionRow {
            Box(modifier = Modifier.focusRequester(cancelFocusRequester)) {
                SettingsDialogActionButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismiss,
                )
            }
            SettingsDialogActionButton(
                text = confirmLabel,
                onClick = onConfirm,
                primary = true,
            )
        }
    }
}
