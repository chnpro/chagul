package rocks.pkb.plektra

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ko-rKR-w574dp-h640dp-300dpi")
class SettingsContentChangeTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun setup() {
        RuntimeEnvironment.setFontScale(1.3f)
        SettingsManager.getPreferences(app).edit().clear().commit()
    }

    @Test fun editingFiltersAndClearsWithoutChangingRules() {
        val rules = mapOf("alpha" to "하나", "beta" to "둘")
        SettingsManager.saveCustomAutoCorrections(app, "ko", rules)
        compose.setContent { AutoCorrectEditScreen(languageCode = "ko", onBack = {}) }
        val field = compose.onNode(hasSetTextAction())
        val first = compose.onNodeWithText("하나", useUnmergedTree = true)
        val second = compose.onNodeWithText("둘", useUnmergedTree = true)
        first.assertExists()
        second.assertExists()
        field.performTextReplacement("al")
        first.assertExists()
        second.assertDoesNotExist()
        field.performTextReplacement("be")
        first.assertDoesNotExist()
        second.assertExists()
        compose.onNodeWithContentDescription(app.getString(R.string.auto_correct_clear_search)).performClick()
        first.assertExists()
        second.assertExists()
        assertEquals(rules, SettingsManager.getCustomAutoCorrections(app, "ko"))
    }

    @Test fun lastExplicitLanguageSelectionWinsAfterRapidUpdates() {
        SettingsManager.setAutoCorrectEnabledLanguages(app, setOf("de"))
        compose.setContent { AutoCorrectSettingsScreen(onBack = {}) }
        fun toggle(label: String) = compose.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch) and hasContentDescription(label)
        )
        toggle("Deutsch").assertIsOn()
        toggle("English").assertIsOff()
        compose.runOnIdle {
            SettingsManager.setAutoCorrectEnabledLanguages(app, setOf("fr"))
            SettingsManager.setAutoCorrectEnabledLanguages(app, setOf("en", "de"))
            SettingsManager.setAutoCorrectEnabledLanguages(app, setOf("en"))
        }
        toggle("Deutsch").assertIsOff()
        toggle("English").assertIsOn()
        toggle("Español").assertIsOff()
        toggle("Français").assertDoesNotExist()
        assertEquals(setOf("en"), SettingsManager.getAutoCorrectEnabledLanguages(app))
    }

    @Test fun pickerPreservesCurrentSelectionAcrossRecompositionAndUsesNextLocale() {
        val layout = mutableStateOf("ko" to "korean_dubeolsik")
        val inset = mutableStateOf(0.dp)
        var backCount = 0
        val choices = mutableListOf<Pair<String, String>>()
        SettingsManager.setKeyboardLayout(app, "qwertz")
        compose.setContent {
            val (locale, initial) = layout.value
            KeyboardLayoutSettingsScreen(
                modifier = Modifier.padding(horizontal = inset.value),
                locale = locale, initialLayout = initial, pickerMode = true,
                onLayoutSelected = { language, id -> choices.add(language to id) },
                onBack = { backCount++ }
            )
        }
        compose.waitForIdle()
        assertEquals("ko" to "korean_dubeolsik", choices.last())
        compose.onNodeWithText(app.getString(R.string.keyboard_layout_no_conversion))
            .performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals("ko" to "qwerty", choices.last())
        compose.runOnIdle { inset.value = 12.dp }
        compose.onNodeWithContentDescription(app.getString(R.string.settings_back_content_description)).performClick()
        compose.waitForIdle()
        assertEquals(1, backCount)
        assertEquals("ko" to "qwerty", choices.last())
        compose.runOnIdle {
            layout.value = "en" to "qwerty"
            layout.value = "de" to "qwertz"
        }
        compose.waitForIdle()
        assertEquals("de" to "qwertz", choices.last())
        assertEquals("qwertz", SettingsManager.getKeyboardLayout(app))
    }
}
