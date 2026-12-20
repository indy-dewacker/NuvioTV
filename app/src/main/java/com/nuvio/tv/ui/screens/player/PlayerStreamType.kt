package com.nuvio.tv.ui.screens.player

internal enum class PlayerStreamType(val label: String) {
    CLOUD("Cloud"),
    LOCAL("Local"),
    DIRECT("Direct")
}

internal fun streamTypeOf(contentType: String?, url: String): PlayerStreamType = when {
    contentType.equals("cloud", ignoreCase = true) -> PlayerStreamType.CLOUD
    url.startsWith("file:") || url.startsWith("content:") || url.startsWith("/") -> PlayerStreamType.LOCAL
    else -> PlayerStreamType.DIRECT
}

internal fun streamTypeLabel(type: PlayerStreamType, addonName: String?): String =
    if (type == PlayerStreamType.DIRECT && !addonName.isNullOrBlank()) "${type.label} · $addonName" else type.label

internal fun PlayerRuntimeController.currentStreamType(): PlayerStreamType =
    streamTypeOf(contentType, currentStreamUrl)
