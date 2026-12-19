package com.nuvio.tv.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusRingStyleTest {
    @Test
    fun standardThemeUsesItsSolidFocusColor() {
        val style = createFocusRingStyle(ThemeColors.Ocean)

        assertEquals(Color(0xFF42A5F5), style.solidColor)
        assertTrue(style.brush() is SolidColor)
    }
}
