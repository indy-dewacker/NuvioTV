package com.nuvio.tv.core.util

import androidx.compose.runtime.Immutable
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.MetaPreview
import java.time.Clock
import java.time.LocalDate

private val YEAR_REGEX = Regex("""\b(19|20)\d{2}\b""")

fun MetaPreview.isUnreleased(
    today: LocalDate,
    clock: Clock = Clock.systemDefaultZone()
): Boolean = isUnreleased(released, releaseInfo, today, clock)

private fun isUnreleased(
    released: String?,
    releaseInfo: String?,
    today: LocalDate,
    clock: Clock
): Boolean {
    released?.trim()?.takeIf { it.isNotEmpty() }?.let { rawReleased ->
        isEpisodeReleaseAired(rawReleased, clock)?.let { hasAired ->
            return !hasAired
        }
    }

    val info = releaseInfo ?: return false
    isEpisodeReleaseAired(info.trim(), clock)?.let { hasAired ->
        return !hasAired
    }
    val yearStr = YEAR_REGEX.find(info)?.value ?: return false
    val year = yearStr.toIntOrNull() ?: return false
    return year > today.year
}

internal const val STATUS_NOT_YET_AIRED = "Not yet aired"

/** What a title's full details say about its airing state, kept for the home heroes. */
@Immutable
data class DetailReleaseStatus(
    val status: String?,
    val released: String?,
    val releaseInfo: String?
)

internal fun Meta.toDetailReleaseStatus(): DetailReleaseStatus =
    DetailReleaseStatus(status = status, released = released, releaseInfo = releaseInfo)

/** Status to show for a title: a release date in the future wins over any status text. */
private fun displayStatus(
    status: String?,
    released: String?,
    releaseInfo: String?,
    clock: Clock
): String? =
    if (isUnreleased(released, releaseInfo, LocalDate.now(clock), clock)) STATUS_NOT_YET_AIRED else status

internal fun Meta.displayStatus(clock: Clock = Clock.systemDefaultZone()): String? =
    displayStatus(status, released, releaseInfo, clock)

/** Catalog status, replaced field by field by the full [details] once those are known. */
internal fun MetaPreview.displayStatus(
    details: DetailReleaseStatus?,
    clock: Clock = Clock.systemDefaultZone()
): String? = displayStatus(
    status = details?.status?.takeIf { it.isNotBlank() } ?: status,
    released = details?.released?.takeIf { it.isNotBlank() } ?: released,
    releaseInfo = details?.releaseInfo?.takeIf { it.isNotBlank() } ?: releaseInfo,
    clock = clock
)

fun CatalogRow.filterReleasedItems(
    today: LocalDate,
    clock: Clock = Clock.systemDefaultZone()
): CatalogRow {
    val filtered = items.filterNot { it.isUnreleased(today, clock) }
    return if (filtered.size == items.size) this else copy(items = filtered)
}

/**
 * True when the item carries no release information at all. Only meaningful for
 * sources where dates are authoritative (e.g. TMDB, where a movie without a
 * release_date is unannounced); addon metadata often legitimately omits dates.
 */
fun MetaPreview.hasNoReleaseInfo(): Boolean =
    released.isNullOrBlank() && releaseInfo.isNullOrBlank()
