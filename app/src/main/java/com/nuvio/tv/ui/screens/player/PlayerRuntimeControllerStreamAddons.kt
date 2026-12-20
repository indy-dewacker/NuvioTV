package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.enabledAddons
import kotlinx.coroutines.flow.first

internal suspend fun PlayerRuntimeController.streamAddonsFor(@Suppress("UNUSED_PARAMETER") videoId: String): List<Addon> =
    addonRepository.getInstalledAddons().first().enabledAddons()

/** [addons]' names in stream-source order. */
internal fun PlayerRuntimeController.streamSourceOrder(addons: List<Addon>): List<String> =
    addons.map { it.displayName }
