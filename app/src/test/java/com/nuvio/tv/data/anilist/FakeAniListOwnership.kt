package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.TrackingMediaReference
import com.nuvio.tv.core.tracking.parseTrackingExternalIds
import kotlinx.coroutines.flow.MutableStateFlow

/** AniList ownership with read routing set by the test; off by default, as with no account. */
class FakeAniListOwnership(readRouting: Boolean = false) : AniListOwnership {
    override val readRoutingActive = MutableStateFlow(readRouting)

    override fun ownsWrite(media: TrackingMediaReference): Boolean =
        readRoutingActive.value && (media.ids.mal != null || media.ids.anilist != null)

    override fun isAniListContentId(contentId: String?): Boolean {
        val ids = parseTrackingExternalIds(contentId)
        return ids.mal != null || ids.anilist != null
    }
}
