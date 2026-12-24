package com.nuvio.tv.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class NuvioLayoutTokens(
    val sidebarContentOffset: Dp
)

object NuvioLayout {
    val tokens = NuvioLayoutTokens(
        sidebarContentOffset = 54.dp
    )
}
