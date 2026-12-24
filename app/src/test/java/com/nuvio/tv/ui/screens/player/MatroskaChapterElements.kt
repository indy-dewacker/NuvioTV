package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.core.player.MatroskaAfrProbe

internal fun element(id: Long, vararg children: ByteArray): ByteArray =
    MatroskaAfrProbe.buildElement(id, children.fold(ByteArray(0)) { acc, child -> acc + child })

internal fun uint(id: Long, value: Long): ByteArray {
    var width = 1
    while (width < 8 && value ushr (width * 8) != 0L) width++
    return MatroskaAfrProbe.buildElement(id, ByteArray(width) { i -> (value ushr ((width - 1 - i) * 8)).toByte() })
}

internal fun text(id: Long, value: String): ByteArray = MatroskaAfrProbe.buildElement(id, value.toByteArray())

internal fun atom(startMs: Long, title: String?, hidden: Boolean = false, enabled: Boolean = true): ByteArray {
    val parts = mutableListOf(uint(0x91L, startMs * 1_000_000L))
    if (hidden) parts += uint(0x98L, 1L)
    if (!enabled) parts += uint(0x4598L, 0L)
    if (title != null) parts += element(0x80L, text(0x85L, title), text(0x437CL, "eng"))
    return element(0xB6L, *parts.toTypedArray())
}
