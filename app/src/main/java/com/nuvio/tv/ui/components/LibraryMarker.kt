package com.nuvio.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import com.nuvio.tv.R
import com.nuvio.tv.core.tracking.LibraryMembershipLookup
import com.nuvio.tv.core.tracking.ListStatusLookup
import com.nuvio.tv.core.tracking.NoListStatusLookup
import com.nuvio.tv.core.tracking.CardListStatus
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.accentBrush

val LocalLibraryMembershipLookup = staticCompositionLocalOf<State<LibraryMembershipLookup>> {
    mutableStateOf(LibraryMembershipLookup { _, _ -> false })
}

val LocalListStatusLookup = staticCompositionLocalOf<State<ListStatusLookup>> {
    mutableStateOf(NoListStatusLookup)
}

/** The tracker list status of [itemId], or null when it is not listed. */
@Composable
fun rememberListStatus(itemId: String): CardListStatus? =
    LocalListStatusLookup.current.value.statusOf(itemId)

@Composable
fun ListStatusMarker(
    status: CardListStatus,
    modifier: Modifier = Modifier,
    size: Dp = 21.dp,
    iconSize: Dp = 14.dp
) {
    val palette = NuvioTheme.palette
    val iconPadding = ((size - iconSize) / 2f).coerceAtLeast(0.dp)
    val (icon: ImageVector, description: Int) = when (status) {
        CardListStatus.WATCHING -> Icons.Default.PlayArrow to R.string.cd_list_status_watching
        CardListStatus.REWATCHING -> Icons.Default.Repeat to R.string.cd_list_status_rewatching
        CardListStatus.PLANNING -> Icons.Default.Bookmark to R.string.cd_list_status_planning
        CardListStatus.PAUSED -> Icons.Default.Pause to R.string.cd_list_status_paused
        CardListStatus.DROPPED -> Icons.Default.Close to R.string.cd_list_status_dropped
        CardListStatus.COMPLETED -> Icons.Default.Check to R.string.episodes_cd_watched
    }
    Icon(
        imageVector = icon,
        tint = palette.onSecondary,
        contentDescription = stringResource(description),
        modifier = modifier
            .size(size)
            .shadow(10.dp, shape = CircleShape, spotColor = Color.Transparent)
            .background(palette.accentBrush(), CircleShape)
            .padding(iconPadding)
    )
}

@Composable
fun LibraryMarker(
    modifier: Modifier = Modifier,
    size: Dp = 21.dp,
    iconSize: Dp = 14.dp
) {
    val palette = NuvioTheme.palette
    val iconPadding = ((size - iconSize) / 2f).coerceAtLeast(0.dp)

    Icon(
        imageVector = Icons.Default.Bookmark,
        tint = palette.onSecondary,
        contentDescription = stringResource(R.string.cd_in_library),
        modifier = modifier
            .size(size)
            .shadow(10.dp, shape = CircleShape, spotColor = Color.Transparent)
            .background(palette.accentBrush(), CircleShape)
            .padding(iconPadding)
    )
}
