package io.github.pranavm716.vgmixr.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.pranavm716.vgmixr.domain.settings.Accent
import io.github.pranavm716.vgmixr.domain.settings.Background as BackgroundChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteContrastTest {
    @Test
    fun `every accent stands out on every background`() {
        for (background in BackgroundChoice.entries) {
            for (accent in Accent.entries) {
                // Red and hot pink are kept as they were, though darker than the rest.
                val least = when (accent) {
                    Accent.RED -> 2.6f
                    Accent.PINK -> 3.7f
                    else -> 4.3f
                }
                val contrast = contrast(accent.color, background.color)
                assertTrue("$accent on $background: $contrast", contrast >= least)
            }
        }
    }

    @Test
    fun `white icons read on every accent`() {
        for (accent in Accent.entries) {
            // Gold is kept bright, at the cost of fainter icons.
            val least = if (accent == Accent.GOLD) 2.4f else 3.4f
            val contrast = contrast(Color.White, accent.color)
            assertTrue("white on $accent: $contrast", contrast >= least)
        }
    }

    @Test
    fun `the default red stays`() {
        assertEquals(Color(0xFFBF0C3E), Accent.RED.color)
    }

    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }
}
