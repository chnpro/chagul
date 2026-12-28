package rocks.pkb.plektra.inputmethod

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickLauncherSubtitleContrastTest {
    @Test fun sameTranslucentHighlightFollowsTheSheet() {
        val modeTint = Color(0x94EB9B9B)
        assertEquals(Color.White, selectedCommandSubtitleColor(modeTint, Color(0xFF0C0D10)))
        assertEquals(Color.Black, selectedCommandSubtitleColor(modeTint, Color(0xFFE1DFE4)))
    }

    @Test fun customColorsRespectTheCaptionContrastFloor() {
        for (sheet in listOf(Color.White, Color.Black)) {
            for (intensity in 0..255) {
                for (alpha in listOf(0, 72, 148, 255)) {
                    val tint = Color(intensity, intensity, intensity, alpha)
                    val bg = tint.compositeOver(sheet).luminance()
                    val fg = selectedCommandSubtitleColor(tint, sheet).luminance()
                    val ratio = (maxOf(bg, fg) + 0.05f) / (minOf(bg, fg) + 0.05f)
                    assertTrue("sheet=$sheet tint=$tint ratio=$ratio", ratio >= 4.5f)
                }
            }
        }
    }
}
