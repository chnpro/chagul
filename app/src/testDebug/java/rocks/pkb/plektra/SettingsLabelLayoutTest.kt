package rocks.pkb.plektra

import android.content.Context
import android.os.SystemClock
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import rocks.pkb.plektra.data.layout.LayoutFileStore
import java.time.Duration

// Compose prefetch compares Robolectric frame timestamps with the JVM nanoTime clock.
// Match their origins before rendering so prefetch and subsequent frames can settle
// even when Robolectric resets uptime between tests in the same worker.
internal fun alignComposeFrameClock() {
    val gap = System.nanoTime() - SystemClock.elapsedRealtimeNanos()
    if (gap > 0) ShadowSystemClock.advanceBy(Duration.ofNanos(gap))
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ko-rKR-w360dp-h480dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsLabelLayoutTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun largeText() {
        alignComposeFrameClock()
        RuntimeEnvironment.setFontScale(1.5f)
        SettingsManager.getPreferences(context).edit().clear().commit()
    }

    private fun assertLabelFits(id: Int) {
        assertLabelFits(context.getString(id))
    }

    private fun measureLabel(text: String): Pair<TextLayoutResult, Rect> {
        val item = compose.onNodeWithText(text, useUnmergedTree = true)
        item.performScrollTo()
        val node = item.fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.single() to node.boundsInRoot
    }

    private fun assertLabelFits(text: String): TextLayoutResult {
        val (layout, visible) = measureLabel(text)
        // The semantics paragraph can span the entire column even when Text wraps its content.
        // Compare the actual line advances and last baseline area to the clipped node.
        val last = layout.lineCount - 1
        assertFalse(text, layout.didOverflowHeight)
        assertEquals(text, text.length, layout.getLineEnd(last))
        assertTrue(text, visible.height + 1f >= layout.getLineBottom(last))
        for (line in 0..last) {
            assertFalse(text, layout.isLineEllipsized(line))
            val width = layout.getLineRight(line) - layout.getLineLeft(line)
            assertTrue("$text width=$width visible=$visible", visible.width + 1f >= width)
        }
        return layout
    }

    private val localName = "KR71 두벌식 (Dubeolsik Keyboard)"

    private fun showLocalLayout(name: String, inputLocale: String = "ko") {
        val json = context.assets.open("common/layouts/korean_dubeolsik.json").bufferedReader().use {
            JSONObject(it.readText()).put("name", name)
        }
        LayoutFileStore.getLayoutFile(context, "kr71").writeText(json.toString())
        compose.setContent {
            KeyboardLayoutSettingsScreen(
                locale = inputLocale,
                initialLayout = "korean_dubeolsik",
                pickerMode = true,
                onBack = {},
                onLayoutSelected = { _, _ -> }
            )
        }
    }

    @Test fun koreanLocalTitleFitsBesideControlsAtLargeScale() {
        showLocalLayout(localName)
        assertTrue(assertLabelFits(localName).lineCount > 1)
    }

    @Test
    @Config(qualifiers = "ko-rKR-w574dp-h640dp-300dpi")
    fun koreanLocalTitleStaysOnOneLineWhenItFits() {
        RuntimeEnvironment.setFontScale(1.3f)
        showLocalLayout(localName)
        assertEquals(1, assertLabelFits(localName).lineCount)
    }

    @Test fun longLocalTitleKeepsFullSemanticsAndShowsEllipsisInKorean() {
        val name = localName.repeat(6)
        showLocalLayout(name, inputLocale = "en_US")
        val (layout, visible) = measureLabel(name)
        assertTrue(layout.lineCount > 1)
        assertTrue(layout.isLineEllipsized(layout.lineCount - 1))
        assertTrue(visible.height + 1f >= layout.getLineBottom(layout.lineCount - 1))
    }

    @Test
    @Config(qualifiers = "en-rUS-w360dp-h480dp-xhdpi")
    fun koreanInputLocaleDoesNotChangeEnglishTitlePolicy() {
        showLocalLayout(localName)
        val (layout, _) = measureLabel(localName)
        assertEquals(1, layout.lineCount)
        assertFalse(layout.isLineEllipsized(0))
    }

    @Test fun staticLayerShowsItsEntireName() {
        compose.setContent { VariationCustomizationScreen(onBack = {}) }
        assertLabelFits(R.string.long_press_modifier_alt)
    }

    @Test fun themeSelectionFitsBelowThePresetName() {
        compose.setContent { KeyboardThemeScreen(onBack = {}) }
        assertLabelFits(R.string.keyboard_theme_selected)
    }

    @Test fun navCaptionsFitUnderTheirIcons() {
        SettingsManager.setNavModeEnabled(context, true)
        compose.setContent { NavModeSettingsScreen(onBack = {}) }
        // Reveal the outer vertical scroller before addressing a horizontally scrollable row.
        compose.onNodeWithText(context.getString(R.string.nav_mode_revert_to_default)).performScrollTo()
        assertLabelFits(R.string.nav_mode_keycode_escape)
        assertLabelFits(R.string.nav_mode_action_undo)
    }
}
