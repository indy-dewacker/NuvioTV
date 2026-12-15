package com.nuvio.tv.ui.screens.stream

import com.nuvio.tv.domain.model.Stream

/** Keeps each addon's streams together, in the order the addons first appear and the streams arrived. */
internal fun groupStreamsByProvider(streams: List<Stream>): List<Stream> =
    streams.groupBy { it.addonName }.flatMap { it.value }
