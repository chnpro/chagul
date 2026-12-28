package rocks.pkb.plektra

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import rocks.pkb.plektra.ui.theme.AppAppearancePreferences
import rocks.pkb.plektra.ui.theme.AppDarkSurfaceStyle
import rocks.pkb.plektra.ui.theme.AppSettingsStyle
import rocks.pkb.plektra.ui.theme.AppThemeMode
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w411dp-h1400dp")
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class SettingsStyleSwitchAndLinkTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private var scenario: ActivityScenario<SettingsActivity>? = null

    @Before
    fun setup() {
        SettingsManager.getPreferences(context).edit().clear().commit()
    }

    @After
    fun tearDown() {
        scenario?.close()
        scenario = null
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h1400dp")
    fun appIconDestinationHasFiveChoicesAndNavigationDoesNotWriteADefault() {
        val page = SettingsPage(SettingsDestination.Customization, SettingsActivity.CUSTOMIZATION_DESTINATION_APP_ICON)
        for (tag in listOf("en", "ko")) {
            SettingsManager.setAppLanguageTag(context, tag)
            ActivityScenario.launch<SettingsActivity>(Intent(context, SettingsActivity::class.java)
                .putSettingsPage(page)).use {
                compose.waitForIdle()
                // The historical method ID is retained for comparison. D1 is the sole public icon.
                compose.onNodeWithText("Chagul 챠글").assertIsDisplayed()
                assertEquals(listOf(AppIconVariant.Chagul), AppIconVariant.entries.toList())
                for (legacy in listOf("closed_orange", "open_orange", "closed_blue", "open_blue", "orange", "blue", "kr")) {
                    assertEquals(AppIconVariant.Chagul, AppIconVariant.decode(legacy))
                }
                compose.onAllNodes(hasText(if (tag == "ko") "테두리 있음" else "Framed")).assertCountEquals(0)
                compose.onAllNodes(hasText(if (tag == "ko") "테두리 없음" else "Open")).assertCountEquals(0)
                assertFalse(SettingsManager.getPreferences(context).contains(SettingsManager.KEY_APP_ICON_VARIANT))
            }
        }
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h1400dp")
    fun missingLanguagePacksShowTheEmptyStateWithoutRemovingStoredChoices() {
        SettingsManager.setAdditionalImeSubtypes(context, setOf("de"))
        SettingsManager.setAppLanguageTag(context, "ko")
        ActivityScenario.launch(LanguagesActivity::class.java).use { scenario ->
            compose.waitForIdle()
            var message = ""
            scenario.onActivity { message = it.getString(R.string.languages_no_available) }
            compose.onNodeWithText(message).assertIsDisplayed()
            for (code in listOf("DE", "IT", "EN")) compose.onNodeWithText(code).assertDoesNotExist()
            assertEquals(setOf("de"), SettingsManager.getAdditionalImeSubtypes(context))
        }
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h1400dp")
    fun dictionaryLanguageFilterTracksTheDeviceAcrossUiLanguageChanges() {
        // Three installed, validated synthetic dictionaries exercise the same language filter.
        for (language in listOf("de", "en", "it")) installTestDictionary(context, language, "sample")
        SettingsManager.setAdditionalImeSubtypes(context, setOf("de"))
        SettingsManager.setCustomInputStyles(context, "ko_KR:korean_dubeolsik")
        for (tag in listOf(null, "de", "ko", "en")) {
            SettingsManager.setAppLanguageTag(context, tag)
            ActivityScenario.launch(LanguagesActivity::class.java).use { activity ->
                compose.waitForIdle()
                activity.onActivity {
                    assertEquals(tag ?: "en", it.resources.configuration.locales[0].language)
                }
                // Only the device language is excluded, including while the UI is in German.
                compose.onNodeWithText("EN").assertDoesNotExist()
                compose.onNodeWithText("DE").assertIsDisplayed()
                compose.onNodeWithText("IT").assertIsDisplayed()
                assertEquals(setOf("de"), SettingsManager.getAdditionalImeSubtypes(context))
                assertEquals("ko_KR:korean_dubeolsik", SettingsManager.getCustomInputStyles(context))
            }
        }
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h1400dp")
    fun bothSelectionAndRecreationReflectKoreanEnglishAndSystemDefault() {
        val intent = Intent(context, SettingsActivity::class.java)
            .putSettingsPage(SettingsPage(SettingsDestination.AppLanguage))
        scenario = ActivityScenario.launch(intent)
        compose.waitForIdle()
        compose.onNodeWithText("System default").assertIsSelected()
        for (tag in AppLocaleManager.choices.filterNotNull()) {
            val title = appLanguageChoiceLabels(context, tag, Locale.ENGLISH).first
            // The device language also appears as a subtitle on System default.
            assertTrue(compose.onAllNodes(hasText(title)).fetchSemanticsNodes().isNotEmpty())
        }
        compose.onNodeWithText("한국어").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals("ko", SettingsManager.getAppLanguageTag(context))
        compose.onNodeWithText("앱 표시 언어").assertIsDisplayed()
        compose.onNodeWithText("한국어").assertIsSelected()
        scenario!!.recreate()
        compose.waitForIdle()
        compose.onNodeWithText("한국어").assertIsSelected()
        compose.onNode(hasText("English").and(hasText("영어"))).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("App language").assertIsDisplayed()
        assertEquals("en", SettingsManager.getAppLanguageTag(context))
        compose.onNodeWithText("System default").performScrollTo().performClick()
        compose.waitForIdle()
        assertFalse(SettingsManager.getPreferences(context).contains(SettingsManager.KEY_APP_LANGUAGE_TAG))
        compose.onNodeWithText("System default").assertIsSelected()
    }

    @Test
    fun restoredRegionalTagSelectsTheLanguageWithoutRewritingIt() {
        SettingsManager.setAppLanguageTag(context, "ko-KR")
        scenario = ActivityScenario.launch(Intent(context, SettingsActivity::class.java)
            .putSettingsPage(SettingsPage(SettingsDestination.AppLanguage)))
        compose.waitForIdle()
        compose.onNodeWithText("한국어").assertIsSelected()
        assertEquals("ko-KR", SettingsManager.getAppLanguageTag(context))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "en-rUS-w360dp-h480dp-xhdpi")
    fun koreanSearchLeavesTheRequestedRowVisibleAfterHighlighting() {
        RuntimeEnvironment.setFontScale(1.5f)
        SettingsManager.setAppLanguageTag(context, "ko")
        val ko = AppLocaleManager.wrapContext(context)
        for ((query, id) in listOf(
            "개인" to SettingLinkIds.AUTO_CORRECTION_USER_DICTIONARY,
            "쌍자음" to SettingLinkIds.TEXT_INPUT_HANGUL_DOUBLE_TAP,
            "사전 기반" to SettingLinkIds.AUTO_CORRECTION_AUTO_REPLACE
        )) {
            val title = ko.getString(requireNotNull(SettingLinkRegistry.byId(id)).titleRes)
            val link = ActivityScenario.launch(SettingsActivity::class.java).use { home ->
                compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))
                    .performTextInput(query)
                compose.onNode(hasText(title) and hasClickAction()).performClick()
                compose.waitForIdle()
                var started: Intent? = null
                home.onActivity { started = shadowOf(it).nextStartedActivity }
                assertEquals("${rocks.pkb.plektra.BuildConfig.APPLICATION_ID}://setting/$id", started?.dataString)
                requireNotNull(started)
            }
            ActivityScenario.launch<SettingsActivity>(link).use {
                // Observe the automatic scroll only. A test-driven scroll would hide a regression.
                compose.waitForIdle()
                val row = compose.onNode(hasText(title) and hasClickAction())
                    .assertIsDisplayed().fetchSemanticsNode()
                assertEquals(id, row.size.height.toFloat(), row.boundsInRoot.height, 1f)
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "en-rUS-w360dp-h480dp-xhdpi")
    fun largeTextSettingLinkSheetKeepsAllActionsReachable() {
        RuntimeEnvironment.setFontScale(1.5f)
        SettingsManager.setAppLanguageTag(context, "ko")
        val intent = Intent(context, SettingsActivity::class.java)
            .putSettingsPage(SettingsPage(SettingsDestination.KeyboardsDevices))
        scenario = ActivityScenario.launch(intent)
        compose.onNode(hasText("임시 전환", substring = true) and
            SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))
            .performSemanticsAction(SemanticsActions.OnLongClick)
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand))
            .performSemanticsAction(SemanticsActions.Expand)
        for (label in listOf("복사", "공유")) {
            val button = compose.onNode(hasText(label) and hasClickAction())
                .performScrollTo().assertIsDisplayed().fetchSemanticsNode()
            assertTrue(label, button.size.height > 0)
            assertEquals(label, button.size.height.toFloat(), button.boundsInRoot.height, 1f)
        }
    }

    @Test
    fun deepLinkToLayoutStyleOpensAppearanceAndBackFinishesCleanly() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("${rocks.pkb.plektra.BuildConfig.APPLICATION_ID}://setting/${SettingLinkIds.APP_APPEARANCE_SETTINGS_STYLE}"))
            .setClass(context, SettingsActivity::class.java)
        scenario = ActivityScenario.launch(intent)
        compose.waitForIdle()

        // Layout style section and both options are reachable and the heading carries heading semantics.
        val styleHeading = context.getString(R.string.app_appearance_layout_style_title)
        compose.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
                .and(hasText(styleHeading))
        ).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.app_appearance_layout_style_compact_dividers))
            .assertIsSelected()

        // Switch live to Material style and verify preference and summary update immediately.
        compose.onNodeWithText(context.getString(R.string.app_appearance_layout_style_material))
            .performScrollTo()
            .performClick()
        compose.waitForIdle()

        assertEquals(AppSettingsStyle.MATERIAL, SettingsManager.getAppSettingsStyle(context))
        compose.onNodeWithText(context.getString(R.string.app_appearance_layout_style_material))
            .assertIsSelected()
        assertTrue(
            currentAppAppearanceSummary(context).contains(context.getString(R.string.app_appearance_summary_material))
        )

        // Back finishes the deep-linked activity cleanly.
        compose.onNodeWithContentDescription(context.getString(R.string.settings_back_content_description))
            .performClick()
        compose.waitForIdle()
        scenario!!.onActivity { activity ->
            assertTrue("Back on deep-linked Appearance should finish Activity", activity.isFinishing)
        }
    }

    @Test
    fun externalStyleChangeUpdatesOpenSettingsScreenLive() {
        val intent = Intent(context, SettingsActivity::class.java)
            .putSettingsPage(SettingsPage(SettingsDestination.AppAppearance))
        scenario = ActivityScenario.launch(intent)
        compose.waitForIdle()

        compose.onNodeWithText(context.getString(R.string.app_appearance_layout_style_compact_dividers))
            .assertIsSelected()

        SettingsManager.setAppSettingsStyle(context, AppSettingsStyle.MATERIAL)
        compose.waitForIdle()

        compose.onNodeWithText(context.getString(R.string.app_appearance_layout_style_material))
            .assertIsSelected()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [33], qualifiers = "w411dp-h1800dp")
    fun bothLayoutStylesRenderGerman150PercentWithoutClipping() {
        val german = Configuration(context.resources.configuration).apply {
            setLocale(Locale.GERMAN)
            fontScale = 1.5f
        }
        @Suppress("DEPRECATION")
        context.resources.updateConfiguration(german, context.resources.displayMetrics)
        SettingsManager.setAppLanguageTag(context, "de")

        for (style in AppSettingsStyle.entries) {
            SettingsManager.setAppAppearancePreferences(
                context,
                AppAppearancePreferences(
                    themeMode = AppThemeMode.DARK,
                    darkSurfaceStyle = AppDarkSurfaceStyle.OLED,
                    dynamicColor = false,
                    settingsStyle = style
                )
            )
            val intent = Intent(context, SettingsActivity::class.java)
                .putSettingsPage(SettingsPage(SettingsDestination.AppAppearance))
            val s = ActivityScenario.launch<SettingsActivity>(intent)
            try {
                compose.waitForIdle()
                val nodes = compose.onAllNodes(
                    SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
                ).fetchSemanticsNodes()
                assertTrue("Expected laid-out text nodes for $style", nodes.isNotEmpty())
                nodes.forEach { node ->
                    val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                    node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
                    layouts.forEach { layout ->
                        val cut = layout.didOverflowHeight || (0 until layout.lineCount).any(layout::isLineEllipsized)
                        assertFalse("Cut text in $style: ${layout.layoutInput.text}", cut)
                    }
                }
            } finally {
                s.close()
            }
        }
    }
}
