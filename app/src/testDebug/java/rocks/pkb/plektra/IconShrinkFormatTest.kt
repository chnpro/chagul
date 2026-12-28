package rocks.pkb.plektra

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "de-rDE-w574dp-h640dp-300dpi")
class IconShrinkFormatTest {
    @get:Rule val compose = createComposeRule()

    @Test fun literalZeroInGermanDescriptionAndFormattedTitleAreDistinct() {
        val app = RuntimeEnvironment.getApplication()
        SettingsManager.setTitan2EliteRoundedCornerInsetsEnabled(app, true)
        SettingsManager.setTitan2EliteMaxIconShrink(app, 20)
        compose.setContent { DisplayGeometryScreen(onBack = {}) }
        val description = app.getString(R.string.titan2_elite_max_icon_shrink_description)
        assertEquals(1, description.count { it == '%' })
        assertTrue(description.contains("0%. Die Positionierung bleibt aktiv."))
        compose.onNodeWithText(description).assertExists()
        compose.onNodeWithText("Maximale Icon-Verkleinerung: 20%").assertExists()
    }
}
