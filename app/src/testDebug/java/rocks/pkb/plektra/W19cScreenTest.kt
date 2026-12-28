package rocks.pkb.plektra

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsManager.LauncherShortcut
import rocks.pkb.plektra.SettingsManager.isQuickLauncherCommand
import rocks.pkb.plektra.commands.CommandLaunchSpec
import rocks.pkb.plektra.commands.PlektraCommandSource
import rocks.pkb.plektra.ui.theme.PlektraTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ko-rKR-w411dp-h1400dp")
class W19cScreenTest {
    @get:Rule val compose = createComposeRule()
    private val app: Context = ApplicationProvider.getApplicationContext()

    @Before fun reset() {
        SettingsManager.getPreferences(app).edit().clear().commit()
    }

    @Test fun nightlyWarningPrecedesTheButtonAndOnlyTheTapAppliesSettings() {
        assumeTrue(BuildConfig.RELEASE_CHANNEL == "nightly")
        SettingsManager.setAppLanguageTag(app, "ko")
        SettingsManager.setKeyboardLayoutList(app, listOf("qwerty", "azerty"))
        compose.setContent { PlektraTheme { TutorialScreen(onComplete = {}) } }
        val warning = compose.onNodeWithText(app.getString(R.string.w19c_devs_choice_warning))
        val button = compose.onNodeWithText("개발자 추천값 적용")
        assertTrue(warning.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.bottom <=
            button.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top)
        assertEquals("ko", SettingsManager.getAppLanguageTag(app))
        assertEquals(listOf("qwerty", "azerty"), SettingsManager.getKeyboardLayoutList(app))
        button.performClick()
        compose.waitForIdle()
        assertNull(SettingsManager.getAppLanguageTag(app))
        assertEquals(listOf("qwertz"), SettingsManager.getKeyboardLayoutList(app))
        assertTrue(SettingsManager.getSuggestionsEnabled(app))
    }

    @Test fun leavingFirstPageHidesBothRecommendationAndWarning() {
        compose.setContent { PlektraTheme { TutorialScreen(onComplete = {}) } }
        compose.onNodeWithText("다음").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("개발자 추천값 적용").assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.w19c_devs_choice_warning)).assertDoesNotExist()
    }

    @Test fun conflictExplainsAndPerformsReplacementWithBothOptions() {
        val space = KeyEvent.KEYCODE_SPACE
        SettingsManager.setLauncherShortcut(app, space, "example.fake", "Example")
        SettingsManager.setLauncherShortcutsEnabled(app, false)
        SettingsManager.setQuickLauncherTextFieldShortcuts(app, false)
        compose.setContent { PlektraTheme { TutorialQuickLauncherPageContent() } }
        val explanation = app.getString(R.string.tutorial_quick_launcher_mapping_conflict_description, "Example")
        compose.onNodeWithText(explanation).assertIsDisplayed()
        val original = requireNotNull(SettingsManager.getLauncherShortcut(app, space))
        assertEquals("example.fake", original.packageName)
        assertEquals("Example", original.appName)
        assertFalse(SettingsManager.isQuickLauncherShortcut(app, space))
        assertFalse(SettingsManager.getLauncherShortcutsEnabled(app))
        assertFalse(SettingsManager.getQuickLauncherTextFieldShortcuts(app))
        compose.onNodeWithText("QuickLauncher로 교체하고 켜기").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertTrue(SettingsManager.isQuickLauncherShortcut(app, space))
        assertTrue(SettingsManager.getLauncherShortcutsEnabled(app))
        assertTrue(SettingsManager.getQuickLauncherTextFieldShortcuts(app))
        compose.onNodeWithText("QuickLauncher로 교체하고 켜기").assertDoesNotExist()
        compose.onNodeWithText(explanation).assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.tutorial_quick_launcher_mapping_conflict_title))
            .assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.tutorial_quick_launcher_button)).assertIsDisplayed()
    }

    @Test fun conflictCheckUsesAllQuickLauncherFormsAndAllowsUnassignedSpace() {
        val space = KeyEvent.KEYCODE_SPACE
        // Complete default assignment first so reading an empty slot won't initialize it.
        SettingsManager.setQuickLauncherShortcut(app, space)
        SettingsManager.removeLauncherShortcut(app, space)
        assertNull(SettingsManager.getLauncherShortcut(app, space))
        assertFalse(SettingsManager.isQuickLauncherShortcut(app, space))
        assertFalse(shouldShowQuickLauncherMappingConflict(app))

        fun checkMapping(shortcut: LauncherShortcut, quickLauncher: Boolean) {
            assertEquals(quickLauncher, shortcut.isQuickLauncherCommand())
            SettingsManager.setLauncherAction(app, space, shortcut)
            assertEquals(quickLauncher, SettingsManager.isQuickLauncherShortcut(app, space))
            assertEquals(!quickLauncher, shouldShowQuickLauncherMappingConflict(app))
        }
        checkMapping(LauncherShortcut(type = LauncherShortcut.TYPE_QUICK_LAUNCHER), true)
        val command = LauncherShortcut(type = LauncherShortcut.TYPE_COMMAND)
        checkMapping(command.copy(commandId = PlektraCommandSource.COMMAND_QUICK_LAUNCHER), true)
        val launch = CommandLaunchSpec.InternalAction(PlektraCommandSource.ACTION_OPEN_QUICK_LAUNCHER)
        checkMapping(command.copy(commandLaunch = launch), true)
        checkMapping(LauncherShortcut(type = LauncherShortcut.TYPE_SHORTCUT, appName = "QuickLauncher"), false)
    }

    @Test fun openingPageWithSavedQuickLauncherKeepsOptionsUntouched() {
        val space = KeyEvent.KEYCODE_SPACE
        SettingsManager.setQuickLauncherShortcut(app, space)
        SettingsManager.setLauncherShortcutsEnabled(app, false)
        SettingsManager.setQuickLauncherTextFieldShortcuts(app, false)
        val saved = SettingsManager.getLauncherShortcut(app, space)
        compose.setContent { PlektraTheme { TutorialQuickLauncherPageContent() } }
        compose.onNodeWithText(app.getString(R.string.tutorial_quick_launcher_button)).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.tutorial_quick_launcher_mapping_conflict_title))
            .assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.tutorial_quick_launcher_mapping_conflict_button))
            .assertDoesNotExist()
        assertEquals(saved, SettingsManager.getLauncherShortcut(app, space))
        assertTrue(SettingsManager.isQuickLauncherShortcut(app, space))
        assertFalse(SettingsManager.getLauncherShortcutsEnabled(app))
        assertFalse(SettingsManager.getQuickLauncherTextFieldShortcuts(app))
    }

    @Test fun shortEnlargedPageScrollsThroughTheExplanationAndBothActions() {
        val space = KeyEvent.KEYCODE_SPACE
        SettingsManager.setLauncherShortcut(app, space, "example.fake", "Example")
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                PlektraTheme {
                    Box(Modifier.size(360.dp, 323.dp)) { TutorialQuickLauncherPageContent() }
                }
            }
        }
        val message = app.getString(R.string.tutorial_quick_launcher_mapping_conflict_description, "Example")
        val settings = compose.onNodeWithText("QuickLauncher 설정 열기")
        compose.onNodeWithText(message).performScrollTo().assertIsDisplayed()
        settings.performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("QuickLauncher로 교체하고 켜기").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText(message).assertDoesNotExist()
        settings.performScrollTo().assertIsDisplayed()
        assertTrue(SettingsManager.isQuickLauncherShortcut(app, space))
    }

    @Test fun settingsBackRefreshesTheSamePageEvenWhenTheResultIsCanceled() {
        val space = KeyEvent.KEYCODE_SPACE
        SettingsManager.setQuickLauncherShortcut(app, space)
        SettingsManager.setLauncherShortcutsEnabled(app, false)
        SettingsManager.setQuickLauncherTextFieldShortcuts(app, false)
        var request: Int? = null
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?
                ) {
                    val intent = contract.createIntent(app, input)
                    assertEquals(SettingsActivity::class.java.name, intent.component?.className)
                    assertEquals(SettingsActivity.CUSTOMIZATION_DESTINATION_LAUNCHER_SHORTCUTS,
                        intent.getStringExtra(SettingsActivity.EXTRA_CUSTOMIZATION_DESTINATION))
                    request = requestCode
                }
            }
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                PlektraTheme { TutorialQuickLauncherPageContent() }
            }
        }
        fun backAfter(change: () -> Unit) {
            compose.onNodeWithText("QuickLauncher 설정 열기").assertIsDisplayed().performClick()
            compose.runOnIdle {
                change()
                val saved = SettingsManager.getPreferences(app).all
                assertTrue(owner.activityResultRegistry.dispatchResult(requireNotNull(request), Activity.RESULT_CANCELED, null))
                request = null
                assertEquals(saved, SettingsManager.getPreferences(app).all)
            }
            compose.waitForIdle()
            assertFalse(SettingsManager.getLauncherShortcutsEnabled(app))
            assertFalse(SettingsManager.getQuickLauncherTextFieldShortcuts(app))
        }
        fun description(name: String) = compose.onNodeWithText(
            app.getString(R.string.tutorial_quick_launcher_mapping_conflict_description, name)
        )
        val replace = compose.onNodeWithText("QuickLauncher로 교체하고 켜기")
        backAfter { SettingsManager.setLauncherShortcut(app, space, "app.clock", "시계") }
        description("시계").assertIsDisplayed()
        replace.assertIsDisplayed()
        backAfter { }
        description("시계").assertIsDisplayed()
        backAfter { SettingsManager.setLauncherShortcut(app, space, "app.other", "Other") }
        description("시계").assertDoesNotExist()
        description("Other").assertIsDisplayed()
        backAfter { SettingsManager.setQuickLauncherShortcut(app, space) }
        description("Other").assertDoesNotExist()
        replace.assertDoesNotExist()
        backAfter { SettingsManager.removeLauncherShortcut(app, space) }
        assertNull(SettingsManager.getSavedLauncherShortcut(app, space))
        replace.assertDoesNotExist()
    }

    @Test fun accessibleDelayStepsDoNotChangeKoreanDoubleTap() {
        SettingsManager.setHangulDoubleTapEnabled(app, true)
        SettingsManager.setHangulDoubleTapIntervalMs(app, 250L)
        val min = SettingsManager.getMinAccessibilitySuggestionsAnnouncementDelayMs()
        SettingsManager.setAccessibilitySuggestionsAnnouncementDelayMs(app, min)
        compose.setContent { PlektraTheme { AccessibilitySettingsScreen(onBack = {}) } }
        compose.onNodeWithText("단어 추천 변경 안내").assertExists()
        compose.onNodeWithText("두 번째 행 탐색").assertExists()
        compose.onNodeWithContentDescription("안내 지연 시간 50밀리초 늘리기").performScrollTo().performClick()
        assertEquals(min + 50L, SettingsManager.getAccessibilitySuggestionsAnnouncementDelayMs(app))
        compose.onNodeWithContentDescription("안내 지연 시간 50밀리초 줄이기").performScrollTo().performClick()
        assertEquals(min, SettingsManager.getAccessibilitySuggestionsAnnouncementDelayMs(app))
        assertTrue(SettingsManager.getHangulDoubleTapEnabled(app))
        assertEquals(250L, SettingsManager.getHangulDoubleTapIntervalMs(app))
    }

    @Test fun missingChoiceNoteAndPairExplanationKeepPartialAction() {
        val calls = mutableListOf<Boolean>()
        compose.setContent {
            PlektraTheme {
                RestoreScopeDialog(true, {}, calls::add, missingChoice = true)
            }
        }
        compose.onNodeWithText(app.getString(R.string.restore_overwrite) + "\n\n" +
            app.getString(R.string.restore_switch_pair_message) + "\n\n" +
            app.getString(R.string.ordinary_restore_scope)).assertExists()
        compose.onNodeWithText(app.getString(R.string.restore_switch_scope_message), substring = true).assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.ordinary_restore_partial)).performClick()
        assertEquals(listOf(false), calls)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-rUS-w411dp-h1400dp")
class W19cAdvancedEntryTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app: Context = ApplicationProvider.getApplicationContext()

    @Before fun reset() {
        SettingsManager.getPreferences(app).edit().clear().commit()
        SettingsManager.setAppLanguageTag(app, "ko")
        SettingsManager.setTutorialCompleted(app)
    }

    @Test fun previewHidesRecommendationsAndSkipKeepsTheExistingVersionPolicy() {
        assertFalse(BuildConfig.ENABLE_GITHUB_UPDATE_CHECKS)
        SettingsManager.markWhatsNewSeen(app, "previous")
        val intent = Intent(app, TutorialActivity::class.java)
            .putExtra(TutorialActivity.EXTRA_UPDATE_TUTORIAL, true)
            .putExtra(TutorialActivity.EXTRA_PREVIEW_UPDATE_TUTORIAL, true)
        ActivityScenario.launch<TutorialActivity>(intent).use {
            compose.onNodeWithText("개발자 추천값 적용").assertDoesNotExist()
            compose.onNodeWithText("누르면 앱 표시 언어가", substring = true).assertDoesNotExist()
            assertEquals("previous", SettingsManager.getLastSeenWhatsNewVersion(app))
            compose.onNodeWithText("건너뛰기").performClick()
            compose.waitForIdle()
            assertEquals(BuildConfig.VERSION_NAME, SettingsManager.getLastSeenWhatsNewVersion(app))
        }
    }

    @Test fun advancedSearchSwitchesChildrenInPlaceAndRevealsTheSelectedRows() {
        SettingsManager.setSettingsFullscreenEnabled(app, true)
        val intent = Intent(app, SettingsActivity::class.java).putSettingsPage(SettingsPage(SettingsDestination.Advanced))
        ActivityScenario.launch<SettingsActivity>(intent).use { scenario ->
            fun select(query: String, title: String) {
                compose.onNodeWithContentDescription("설정 검색").performClick()
                compose.onNode(hasSetTextAction() and isFocused()).performTextInput(query)
                val results = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "설정 검색")
                compose.onNode(hasText(title) and hasClickAction() and hasAnyAncestor(results)).performClick()
                compose.waitForIdle()
                compose.onNodeWithText(title).assertIsDisplayed()
                scenario.onActivity { assertNull(shadowOf(it).nextStartedActivity) }
            }
            select("진단", "트랙패드 진단")
            compose.onNodeWithText("파일에서 복원").assertDoesNotExist()
            select("restore", "파일에서 복원")
            compose.onNodeWithText("트랙패드 진단").assertDoesNotExist()
            select("typing", "Typing Works — Test")
            select("typing", "Typing Works — Test")
            select("trackpad", "트랙패드 진단")
            compose.onNodeWithText("파일에서 복원").assertDoesNotExist()
        }
    }

    @Test fun inlineWarningAndTutorialReentryUseTheAppLanguage() {
        val intent = Intent(app, SettingsActivity::class.java).putSettingsPage(SettingsPage(SettingsDestination.Advanced))
        ActivityScenario.launch<SettingsActivity>(intent).use { scenario ->
            val ko = AppLocaleManager.wrapContext(app, "ko")
            compose.onNodeWithText(ko.getString(R.string.restore_from_file_description)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("투명 키보드 내보내기").performScrollTo().assertIsDisplayed()
            scenario.onActivity { assertNull(shadowOf(it).nextStartedActivity) }
            compose.onNodeWithText("릴리스 노트 미리보기").performScrollTo().performClick()
            scenario.onActivity {
                val preview = requireNotNull(shadowOf(it).nextStartedActivity)
                assertEquals(TutorialActivity::class.java.name, preview.component?.className)
                assertTrue(preview.getBooleanExtra(TutorialActivity.EXTRA_UPDATE_TUTORIAL, false))
                assertTrue(preview.getBooleanExtra(TutorialActivity.EXTRA_PREVIEW_UPDATE_TUTORIAL, false))
                assertTrue(SettingsManager.isTutorialCompleted(it))
            }
            compose.onNodeWithText("튜토리얼 다시 보기").performScrollTo().performClick()
            scenario.onActivity {
                val tutorial = requireNotNull(shadowOf(it).nextStartedActivity)
                assertEquals(TutorialActivity::class.java.name, tutorial.component?.className)
                assertFalse(tutorial.hasExtra(TutorialActivity.EXTRA_UPDATE_TUTORIAL))
                assertFalse(SettingsManager.isTutorialCompleted(it))
            }
        }
    }
}
