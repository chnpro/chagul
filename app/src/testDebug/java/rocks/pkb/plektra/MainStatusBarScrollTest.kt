package rocks.pkb.plektra

import android.Manifest
import android.animation.ValueAnimator
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Insets
import android.view.WindowInsets
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import rocks.pkb.plektra.ui.theme.AppAppearancePreferences
import rocks.pkb.plektra.ui.theme.AppDarkSurfaceStyle
import rocks.pkb.plektra.ui.theme.AppThemeMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h480dp-notnight")
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class MainStatusBarScrollTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private var scenario: ActivityScenario<MainActivity>? = null
    private var workManagerStatic: org.mockito.MockedStatic<WorkManager>? = null
    private var previousDurationScale: Float = 1f

    @Before
    fun setup() {
        previousDurationScale = ValueAnimator.getDurationScale()
        ReflectionHelpers.callStaticMethod<Unit>(
            ValueAnimator::class.java,
            "setDurationScale",
            ReflectionHelpers.ClassParameter.from(Float::class.javaPrimitiveType, 0f)
        )
        SettingsManager.getPreferences(context).edit().clear().commit()
        SettingsManager.setTutorialCompleted(context)
        SettingsManager.markWhatsNewSeen(context, BuildConfig.VERSION_NAME)
        shadowOf(context.applicationContext as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val mockWorkManager = Mockito.mock(WorkManager::class.java)
        workManagerStatic = Mockito.mockStatic(WorkManager::class.java).also { mockStatic ->
            mockStatic.`when`<WorkManager> { WorkManager.getInstance(Mockito.any(Context::class.java)) }
                .thenReturn(mockWorkManager)
        }
    }

    @After
    fun tearDown() {
        scenario?.close()
        scenario = null
        workManagerStatic?.close()
        workManagerStatic = null
        ReflectionHelpers.callStaticMethod<Unit>(
            ValueAnimator::class.java,
            "setDurationScale",
            ReflectionHelpers.ClassParameter.from(Float::class.javaPrimitiveType, previousDurationScale)
        )
    }

    @Test
    fun returningFromSettingsReadsTheNewUiLanguageAndKeepsTheRecorder() {
        launchMain()
        lateinit var recording: MainRecording
        scenario!!.onActivity { recording = it.recording }
        scenario!!.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        SettingsManager.setAppLanguageTag(context, "ko")
        scenario!!.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        compose.waitForIdle()
        scenario!!.onActivity {
            assertEquals("물리 키보드로 입력해 보세요…", it.getString(R.string.test_field_placeholder))
            assertTrue(it.recording === recording)
        }
    }

    @Test
    fun koreanInputMethodPickerActionKeepsTheMainScreenAndRecorder() {
        SettingsManager.setAppLanguageTag(context, "ko")
        launchMain()
        lateinit var recording: MainRecording
        scenario!!.onActivity { recording = it.recording }
        compose.onNodeWithText("입력 방법 선택").performScrollTo().assertIsDisplayed().performClick()
        compose.waitForIdle()
        scenario!!.onActivity {
            assertFalse(it.isFinishing)
            assertTrue(recording === it.recording)
            assertTrue(SettingsManager.isTutorialCompleted(it))
        }
    }

    private fun launchMain() {
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java))
        compose.waitForIdle()
    }

    @Test
    fun bottomControlScrollsAboveImeAndNavigationInsetsAreNotCountedTwice() {
        launchMain()
        val label = context.getString(R.string.ignore_back_short)
        val vertical = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
            hasAnyDescendant(hasText(label))
        val navigation = 24
        fun dispatch(ime: Int): Float {
            scenario!!.onActivity { activity ->
                val decor = activity.window.decorView
                val insets = WindowInsets.Builder()
                    .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, navigation))
                    .setVisible(WindowInsets.Type.navigationBars(), true)
                    .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, ime))
                    .setVisible(WindowInsets.Type.ime(), ime > 0)
                    .build()
                // Keep the simulated bar in place across Robolectric layout passes.
                decor.setOnApplyWindowInsetsListener { _, _ -> insets }
                decor.dispatchApplyWindowInsets(insets)
                decor.requestLayout()
            }
            compose.waitForIdle()
            return compose.onNode(vertical).fetchSemanticsNode().boundsInRoot.bottom
        }

        val closed = dispatch(0)
        val open = dispatch(181)
        assertEquals(closed - (181 - navigation), open, 1f)
        val body = compose.onNode(vertical)
        val range = body.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue(range.maxValue() > 0f)
        body.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, range.maxValue()) }
        compose.waitForIdle()
        assertEquals(range.maxValue(), range.value(), 1f)
        val chip = compose.onNodeWithText(label).assertIsDisplayed().fetchSemanticsNode()
        val bottom = body.fetchSemanticsNode().boundsInRoot.bottom
        val detail = "closed=$closed open=$open scrolled=$bottom chip=${chip.boundsInRoot}"
        assertEquals(detail, open, bottom, 1f)
        assertEquals(detail, chip.size.height.toFloat(), chip.boundsInRoot.height, 1f)
        assertTrue(detail, chip.boundsInRoot.bottom <= open + 1f)
        assertEquals(closed, dispatch(0), 1f)
    }

    @Test
    fun openingHomeDoesNotBuildAnUpdateRequest() {
        Mockito.mockConstruction(Request.Builder::class.java).use { requests ->
            launchMain()
            compose.onNodeWithText(context.getString(R.string.app_name)).assertIsDisplayed()
            assertEquals(0, requests.constructed().size)
        }
    }

    @Test
    fun lightModeStatusIconsFollowScrollableDarkHeaderTopAndScrolledDown() {
        SettingsManager.setAppAppearancePreferences(
            context,
            AppAppearancePreferences(AppThemeMode.LIGHT, AppDarkSurfaceStyle.STANDARD, dynamicColor = false)
        )

        launchMain()

        // At top: dark CustomTopBar is visible behind status bar -> light status icons, dark nav icons
        val topHeaderBounds = compose.onNodeWithText(context.getString(R.string.app_name)).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("Expected header visible at top, bounds=$topHeaderBounds", topHeaderBounds.bottom > 0f)
        scenario!!.onActivity { activity ->
            val insets = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            assertFalse("Dark header at top requires light status bar icons", insets.isAppearanceLightStatusBars)
            assertTrue("Light Scaffold requires dark navigation bar icons", insets.isAppearanceLightNavigationBars)
        }

        // Scroll down past the dark header -> light content behind status bar -> dark status icons
        compose.onNodeWithText(context.getString(R.string.last_keyboard_event_title)).performScrollTo()
        compose.waitForIdle()

        val scrolledHeaderBounds = compose.onNodeWithText(context.getString(R.string.app_name)).fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected header scrolled out of top area, bounds=$scrolledHeaderBounds",
            scrolledHeaderBounds.bottom <= 0f
        )
        compose.onNodeWithText(context.getString(R.string.app_name)).assertIsNotDisplayed()
        scenario!!.onActivity { activity ->
            val insets = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            assertTrue(
                "Scrolled light content behind status bar requires dark status bar icons",
                insets.isAppearanceLightStatusBars
            )
            assertTrue(insets.isAppearanceLightNavigationBars)
        }

        // Scroll back to top -> dark header behind status bar again -> light status icons restored
        compose.onNodeWithText(context.getString(R.string.app_name)).performScrollTo()
        compose.waitForIdle()

        val restoredHeaderBounds = compose.onNodeWithText(context.getString(R.string.app_name)).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("Expected header visible again at top, bounds=$restoredHeaderBounds", restoredHeaderBounds.bottom > 0f)
        scenario!!.onActivity { activity ->
            val insets = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            assertFalse(
                "Scrolling back to dark header must restore light status bar icons",
                insets.isAppearanceLightStatusBars
            )
            assertTrue(insets.isAppearanceLightNavigationBars)
        }
    }

    @Test
    fun darkOledModeKeepsLightStatusIconsAtTopAndWhenScrolled() {
        SettingsManager.setAppAppearancePreferences(
            context,
            AppAppearancePreferences(AppThemeMode.DARK, AppDarkSurfaceStyle.OLED, dynamicColor = false)
        )

        launchMain()

        compose.onNodeWithText(context.getString(R.string.app_name)).assertIsDisplayed()
        scenario!!.onActivity { activity ->
            val insets = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            assertFalse(insets.isAppearanceLightStatusBars)
            assertFalse(insets.isAppearanceLightNavigationBars)
        }

        compose.onNodeWithText(context.getString(R.string.last_keyboard_event_title)).performScrollTo()
        compose.waitForIdle()

        compose.onNodeWithText(context.getString(R.string.app_name)).assertIsNotDisplayed()
        scenario!!.onActivity { activity ->
            val insets = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            assertFalse("Dark mode must keep light status icons when scrolled", insets.isAppearanceLightStatusBars)
            assertFalse("Dark mode must keep light nav icons when scrolled", insets.isAppearanceLightNavigationBars)
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h480dp-night")
    fun forcedLightOnDarkOsFollowsScrollableDarkHeaderTopAndScrolledDown() {
        SettingsManager.setAppAppearancePreferences(
            context,
            AppAppearancePreferences(AppThemeMode.LIGHT, AppDarkSurfaceStyle.STANDARD, dynamicColor = false)
        )

        launchMain()

        val topBounds = compose.onNodeWithText(context.getString(R.string.app_name)).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(topBounds.bottom > 0f)
        scenario!!.onActivity { activity ->
            val insets = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            assertFalse(insets.isAppearanceLightStatusBars)
            assertTrue(insets.isAppearanceLightNavigationBars)
        }

        compose.onNodeWithText(context.getString(R.string.last_keyboard_event_title)).performScrollTo()
        compose.waitForIdle()

        assertTrue(compose.onNodeWithText(context.getString(R.string.app_name)).fetchSemanticsNode().boundsInRoot.bottom <= 0f)
        scenario!!.onActivity { activity ->
            val insets = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            assertTrue(insets.isAppearanceLightStatusBars)
            assertTrue(insets.isAppearanceLightNavigationBars)
        }
    }
}
