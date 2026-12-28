package rocks.pkb.plektra.inputmethod

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.R
import rocks.pkb.plektra.SettingsManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ko-rKR-w574dp-h640dp-300dpi")
class QuickLauncherFocusTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun noMatchEnterDoesNotClickFocusedCloseButtonButExplicitClickStillCloses() {
        RuntimeEnvironment.setFontScale(1.3f)
        val app = RuntimeEnvironment.getApplication()
        SettingsManager.setQuickLauncherPillMode(app, false)
        SettingsManager.setQuickLauncherAnimationDurationMs(app, 0)
        val controller = Robolectric.buildActivity(QuickLauncherActivity::class.java)
        val activity = controller.get()
        activity.commandSource = { emptyList() }
        activity.executeCommand = { error("No command should run") }
        controller.setup().windowFocusChanged(true)
        try {
            val close = compose.onNodeWithContentDescription(activity.getString(R.string.quick_launcher_close))
            close.performSemanticsAction(SemanticsActions.RequestFocus)
            close.assertIsFocused().performKeyInput { pressKey(Key.Enter) }
            compose.waitForIdle()
            assertFalse(activity.isFinishing)
            assertFalse(activity.debugIsClosing())
            close.performClick()
            assertTrue(activity.isFinishing)
            assertTrue(activity.debugIsClosing())
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
