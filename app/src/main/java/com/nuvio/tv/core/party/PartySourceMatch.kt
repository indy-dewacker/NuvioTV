package com.nuvio.tv.core.party

import com.nuvio.tv.domain.model.Stream

/** A guest's stream is the host's when both name the same file. */
internal fun PartySource.matches(stream: Stream): Boolean {
    val file = filename?.trim()?.takeIf { it.isNotEmpty() } ?: return false
    val streamFile = stream.behaviorHints?.filename?.trim()
    return !streamFile.isNullOrEmpty() && file.equals(streamFile, ignoreCase = true)
}
