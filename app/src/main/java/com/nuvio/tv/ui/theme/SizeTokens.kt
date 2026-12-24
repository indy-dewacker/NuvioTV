package com.nuvio.tv.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class NuvioButtonSizes(
    val defaultHeight: Dp
)

@Immutable
data class NuvioSidebarSizes(
    val leadingVisual: Dp
)

@Immutable
data class NuvioAvatarSizes(
    val md: Dp
)

@Immutable
data class NuvioPlayerSizes(
    val control: Dp
)

@Immutable
data class NuvioSizeTokens(
    val buttons: NuvioButtonSizes,
    val sidebar: NuvioSidebarSizes,
    val avatars: NuvioAvatarSizes,
    val player: NuvioPlayerSizes
)

object NuvioSizes {
    val tokens = NuvioSizeTokens(
        buttons = NuvioButtonSizes(
            defaultHeight = 52.dp
        ),
        sidebar = NuvioSidebarSizes(
            leadingVisual = 34.dp
        ),
        avatars = NuvioAvatarSizes(
            md = 48.dp
        ),
        player = NuvioPlayerSizes(
            control = 44.dp
        )
    )
}
