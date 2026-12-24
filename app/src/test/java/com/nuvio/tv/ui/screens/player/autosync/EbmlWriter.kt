package com.nuvio.tv.ui.screens.player.autosync

internal fun ebmlId(id: Long): ByteArray {
    var len = 1
    while (len < 8 && id >= (1L shl (len * 8))) len++
    return ByteArray(len) { i -> ((id shr ((len - 1 - i) * 8)) and 0xFF).toByte() }
}

private fun ebmlVintSize(size: Long): ByteArray {
    for (len in 1..8) {
        if (size <= (1L shl (7 * len)) - 2L) {
            val out = ByteArray(len)
            var v = size
            for (i in len - 1 downTo 0) {
                out[i] = (v and 0xFF).toByte()
                v = v ushr 8
            }
            out[0] = (out[0].toInt() or (1 shl (8 - len))).toByte()
            return out
        }
    }
    error("EBML size too large: $size")
}

internal fun ebmlElem(id: Long, payload: ByteArray): ByteArray =
    ebmlId(id) + ebmlVintSize(payload.size.toLong()) + payload

internal fun ebmlUint(id: Long, value: Long): ByteArray {
    var len = 1
    while (len < 8 && value >= (1L shl (len * 8))) len++
    return ebmlElem(id, ByteArray(len) { i -> ((value shr ((len - 1 - i) * 8)) and 0xFF).toByte() })
}
