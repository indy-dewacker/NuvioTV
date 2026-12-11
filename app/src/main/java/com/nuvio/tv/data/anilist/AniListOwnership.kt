package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.TrackingExternalIds
import com.nuvio.tv.core.tracking.TrackingMediaReference
import com.nuvio.tv.core.tracking.parseTrackingExternalIds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * Decides which items AniList owns (ADR-0001, ADR-0002): an item with a `mal:` or `anilist:` id,
 * while the profile holds an AniList account and "Use AniList for anime" is on.
 */
interface AniListOwnership {
    /** Whether a write for [media] goes to AniList for the active profile. */
    fun ownsWrite(media: TrackingMediaReference): Boolean

    /** True only while the active profile is connected and its toggle is on. */
    val readRoutingActive: StateFlow<Boolean>

    fun isAniListContentId(contentId: String?): Boolean
}

/**
 * The ownership rule. [AniListAuthState.NeedsReconnection] still owns the item, so its writes
 * queue for AniList instead of leaking to another tracker.
 */
fun isAniListOwned(
    ids: TrackingExternalIds,
    state: AniListAuthState,
    useAniListForAnime: Boolean
): Boolean = useAniListForAnime &&
    state !is AniListAuthState.Disconnected &&
    (ids.mal != null || ids.anilist != null)

class DefaultAniListOwnership(
    private val authRepository: AniListAuthRepository,
    private val settingsStore: AniListSettingsStore,
    scope: CoroutineScope
) : AniListOwnership {
    override val readRoutingActive: StateFlow<Boolean> = combine(
        authRepository.state,
        settingsStore.useAniListForAnime
    ) { state, enabled -> enabled && state is AniListAuthState.Connected }
        .stateIn(scope, SharingStarted.Eagerly, false)

    override fun ownsWrite(media: TrackingMediaReference): Boolean = isAniListOwned(
        ids = media.ids,
        state = authRepository.state.value,
        useAniListForAnime = settingsStore.useAniListForAnime.value
    )

    override fun isAniListContentId(contentId: String?): Boolean {
        val ids = parseTrackingExternalIds(contentId)
        return ids.mal != null || ids.anilist != null
    }
}
