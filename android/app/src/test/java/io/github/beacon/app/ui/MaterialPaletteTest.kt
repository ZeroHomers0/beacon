package io.github.beacon.app.ui

import androidx.compose.ui.graphics.luminance
import io.github.beacon.app.ui.theme.materialPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MaterialPaletteTest {
    @Test fun wallpaperColorsKeepPageCardAndTextDistinct() {
        for (dark in listOf(false, true)) {
            val blue = materialPalette(0xff3665cf.toInt(), dark)
            val orange = materialPalette(0xffdf7628.toInt(), dark)
            assertNotEquals(blue.primary, orange.primary)
            for (scheme in listOf(blue, orange)) {
                assertEquals(scheme.surfaceContainer, scheme.background)
                assertEquals(scheme.surfaceBright, scheme.surfaceContainerLow)
                assertNotEquals(scheme.background, scheme.surfaceBright)
                assertEquals(dark, scheme.background.luminance() < .5f)
                for (surface in listOf(scheme.background, scheme.surfaceBright)) {
                    val text = scheme.onSurface.luminance()
                    val fill = surface.luminance()
                    assertTrue((maxOf(text, fill) + .05f) / (minOf(text, fill) + .05f) >= 4.5f)
                }
            }
        }
    }
}
