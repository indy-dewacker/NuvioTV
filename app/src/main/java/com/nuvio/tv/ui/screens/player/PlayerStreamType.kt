package com.nuvio.tv.ui.screens.player

internal enum class PlayerStreamType(val label: String) {
    SERVER("Server"),
    CLOUD("Cloud"),
    LOCAL("Local"),
    DIRECT("Direct")
}

internal fun streamTypeOf(isServer: Boolean, contentType: String?, url: String): PlayerStreamType = when {
    isServer -> PlayerStreamType.SERVER
    contentType.equals("cloud", ignoreCase = true) -> PlayerStreamType.CLOUD
    url.startsWith("file:") || url.startsWith("content:") || url.startsWith("/") -> PlayerStreamType.LOCAL
    else -> PlayerStreamType.DIRECT
}

internal fun streamTypeLabel(type: PlayerStreamType, addonName: String?): String =
    if (type == PlayerStreamType.DIRECT && !addonName.isNullOrBlank()) "${type.label} · $addonName" else type.label

internal fun PlayerRuntimeController.currentStreamType(): PlayerStreamType =
    streamTypeOf(_uiState.value.isServerStream, contentType, currentStreamUrl)
