package com.nuvio.tv.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class NuvioStrokeTokens(
    val none: Dp,
    val hairline: Dp,
    val thin: Dp,
    val medium: Dp,
    val focus: Dp,
    val heavy: Dp,
    val progress: Dp,
    val divider: Dp
)

@Immutable
data class NuvioEffectTokens(
    val blurPanel: Dp
)

object NuvioStrokes {
    val tokens = NuvioStrokeTokens(
        none = 0.dp,
        hairline = 1.dp,
        thin = 1.5.dp,
        medium = 2.dp,
        focus = 2.dp,
        heavy = 3.dp,
        progress = 4.dp,
        divider = 1.dp
    )
}

object NuvioEffects {
    val tokens = NuvioEffectTokens(
        blurPanel = 26.dp
    )
}
