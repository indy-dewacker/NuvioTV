package com.nuvio.tv.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class NuvioCardComponentTokens(
    val width: Dp,
    val height: Dp,
    val cornerRadius: Dp,
    val focusedBorderWidth: Dp,
    val focusedScale: Float
)

@Immutable
data class NuvioSidebarComponentTokens(
    val legacyCollapsedWidth: Dp,
    val legacyExpandedWidth: Dp,
    val expandedWidth: Dp,
    val itemHeight: Dp,
    val itemWidth: Dp,
    val iconSize: Dp,
    val leadingVisual: Dp,
    val panelRadius: Dp,
    val contentGap: Dp
)

@Immutable
data class NuvioDialogComponentTokens(
    val actionSpacing: Dp
)

@Immutable
data class NuvioSettingsComponentTokens(
    val containerRadius: Dp,
    val secondaryCardRadius: Dp,
    val railItemHeight: Dp
)

@Immutable
data class NuvioComponentTokens(
    val posterCard: NuvioCardComponentTokens,
    val sidebar: NuvioSidebarComponentTokens,
    val dialog: NuvioDialogComponentTokens,
    val settings: NuvioSettingsComponentTokens
)

object NuvioComponents {
    val tokens = NuvioComponentTokens(
        posterCard = NuvioCardComponentTokens(
            width = 126.dp,
            height = 189.dp,
            cornerRadius = 12.dp,
            focusedBorderWidth = 2.dp,
            focusedScale = 1.02f
        ),
        sidebar = NuvioSidebarComponentTokens(
            legacyCollapsedWidth = 72.dp,
            legacyExpandedWidth = 196.dp,
            expandedWidth = 230.dp,
            itemHeight = 52.dp,
            itemWidth = 148.dp,
            iconSize = 22.dp,
            leadingVisual = 34.dp,
            panelRadius = 30.dp,
            contentGap = 14.dp
        ),
        dialog = NuvioDialogComponentTokens(
            actionSpacing = 12.dp
        ),
        settings = NuvioSettingsComponentTokens(
            containerRadius = 28.dp,
            secondaryCardRadius = 18.dp,
            railItemHeight = 56.dp
        )
    )
}
