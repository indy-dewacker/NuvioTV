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
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import com.nuvio.tv.R
import com.nuvio.tv.core.tracking.ListStatusLookup
import com.nuvio.tv.core.tracking.NoListStatusLookup
import com.nuvio.tv.core.tracking.CardListStatus
import com.nuvio.tv.ui.theme.NuvioColors
import com.nuvio.tv.ui.theme.NuvioTheme

val LocalListStatusLookup = staticCompositionLocalOf<State<ListStatusLookup>> {
    mutableStateOf(NoListStatusLookup)
}

/** The tracker list status of [itemId], or null when it is not listed. */
@Composable
fun rememberListStatus(itemId: String): CardListStatus? =
    LocalListStatusLookup.current.value.statusOf(itemId)

/**
 * The status that the row around a card already names, such as Planning in a Planning row. A marker
 * for that status would only repeat the row title, so [ListStatusMarker] leaves it out.
 */
val LocalImpliedListStatus = staticCompositionLocalOf<CardListStatus?> { null }

private const val IMPLIED_STATUS_MIN_ITEMS = 3
private const val IMPLIED_STATUS_SHARE = 0.8f

/** The status nearly all of [statuses] share, or null for a mixed row. */
internal fun impliedListStatus(statuses: List<CardListStatus?>): CardListStatus? {
    if (statuses.size < IMPLIED_STATUS_MIN_ITEMS) return null
    val (status, count) = statuses.filterNotNull().groupingBy { it }.eachCount().maxByOrNull { it.value } ?: return null
    return status.takeIf { count >= statuses.size * IMPLIED_STATUS_SHARE }
}

@Composable
fun rememberImpliedListStatus(itemIds: List<String>): CardListStatus? {
    val lookup = LocalListStatusLookup.current.value
    return remember(itemIds, lookup) { impliedListStatus(itemIds.map(lookup::statusOf)) }
}

/** Keeps card markers clear of the badge that addons draw into a poster's top right corner. */
val PosterMarkerTopInset = 32.dp

@Composable
fun ListStatusMarker(
    status: CardListStatus,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    iconSize: Dp = 12.dp
) {
    if (status == LocalImpliedListStatus.current) return
    val iconPadding = ((size - iconSize) / 2f).coerceAtLeast(0.dp)
    val (icon: ImageVector, description: Int) = when (status) {
        CardListStatus.WATCHING -> Icons.Default.PlayArrow to R.string.cd_list_status_watching
        CardListStatus.REWATCHING -> Icons.Default.Repeat to R.string.cd_list_status_rewatching
        CardListStatus.PLANNING -> Icons.Default.Bookmark to R.string.cd_list_status_planning
        CardListStatus.PAUSED -> Icons.Default.Pause to R.string.cd_list_status_paused
        CardListStatus.DROPPED -> Icons.Default.Close to R.string.cd_list_status_dropped
        CardListStatus.COMPLETED -> Icons.Default.Check to R.string.episodes_cd_watched
    }
    // A dark disc with a tinted icon, so the focus ring stays the brightest thing on the card.
    val tint: Color = when (status) {
        CardListStatus.WATCHING -> NuvioColors.Info
        CardListStatus.REWATCHING -> NuvioColors.Success
        CardListStatus.PAUSED -> NuvioColors.Warning
        CardListStatus.DROPPED -> NuvioColors.Error
        CardListStatus.PLANNING, CardListStatus.COMPLETED -> NuvioTheme.colors.TextPrimary
    }
    Icon(
        imageVector = icon,
        tint = tint,
        contentDescription = stringResource(description),
        modifier = modifier
            .size(size)
            .background(NuvioTheme.colors.Background.copy(alpha = 0.72f), CircleShape)
            .padding(iconPadding)
    )
}
