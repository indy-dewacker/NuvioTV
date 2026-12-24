package com.nuvio.tv.ui.screens.player

import android.net.Uri
import io.mockk.every
import io.mockk.mockk

internal fun uriOf(url: String): Uri = mockk(relaxed = true) {
    every { this@mockk.toString() } returns url
    every { host } returns "127.0.0.1"
    every { path } returns "/file"
    every { getQueryParameter(any()) } returns null
}
