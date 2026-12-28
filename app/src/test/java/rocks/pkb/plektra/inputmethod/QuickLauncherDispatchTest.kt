package rocks.pkb.plektra.inputmethod

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.commands.CommandKind
import rocks.pkb.plektra.commands.CommandLaunchSpec
import rocks.pkb.plektra.commands.CommandSourceId
import rocks.pkb.plektra.commands.CommandTarget

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class QuickLauncherDispatchTest {
    private val launches = mutableListOf<String>()
    private var time = 10_000L

    private fun withLauncher(block: QuickLauncherActivity.() -> Unit) {
        val context = RuntimeEnvironment.getApplication()
        SettingsManager.getPreferences(context).edit().clear().commit()
        SettingsManager.setQuickLauncherAutoStartSingle(context, false)
        SettingsManager.setQuickLauncherAnimationDurationMs(context, 0)
        SettingsManager.setKeyboardLayout(context, "qwerty")
        val controller = Robolectric.buildActivity(QuickLauncherActivity::class.java)
        val activity = controller.get()
        activity.commandSource = {
            listOf(CommandTarget(
                id = "alpha", source = CommandSourceId.Apps, kind = CommandKind.App,
                label = "Alpha", launch = CommandLaunchSpec.InternalAction("test-only"),
                searchTokens = listOf("alpha")
            ))
        }
        activity.executeCommand = { launches.add(it.id) }
        controller.setup().windowFocusChanged(true)
        try {
            activity.block()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun QuickLauncherActivity.press(
        code: Int,
        meta: Int = 0,
        canceled: Boolean = false,
        beforeRelease: () -> Unit = {}
    ) {
        time += 100
        val down = KeyEvent(time, time, KeyEvent.ACTION_DOWN, code, 0, meta)
        assertTrue(window.callback.dispatchKeyEvent(down))
        beforeRelease()
        val up = KeyEvent(time, time + 20, KeyEvent.ACTION_UP, code, 0, meta)
        window.callback.dispatchKeyEvent(if (canceled) KeyEvent.changeFlags(up, KeyEvent.FLAG_CANCELED) else up)
    }

    @Test fun canceledBackAndEscapePreserveQueryAndSelectionThenEscapeClosesOnRelease() {
        assertEquals("KEYCODE_BACK", KeyboardEventTracker.getOutputKeyCodeName(KeyEvent.KEYCODE_BACK))
        assertEquals("ESCAPE", KeyboardEventTracker.getOutputKeyCodeName(KeyEvent.KEYCODE_ESCAPE))
        withLauncher {
            press(KeyEvent.KEYCODE_A)
            press(KeyEvent.KEYCODE_L)
            press(KeyEvent.KEYCODE_A, KeyEvent.META_CTRL_ON)
            for (key in listOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE)) {
                press(key, canceled = true) { assertFalse(isFinishing) }
                assertFalse(debugIsClosing())
                assertEquals("al", debugQueryText())
                assertEquals(0 to 2, debugQuerySelectionStart() to debugQuerySelectionEnd())
            }
            press(KeyEvent.KEYCODE_A)
            assertEquals("a", debugQueryText())
            assertEquals(1 to 1, debugQuerySelectionStart() to debugQuerySelectionEnd())
            press(KeyEvent.KEYCODE_ESCAPE) { assertFalse(isFinishing) }
            assertTrue(isFinishing)
            assertTrue(debugIsClosing())
            assertTrue(launches.isEmpty())
        }
    }

    @Test fun systemBackWhilePhysicalBackHeldRejectsLateEnterAndRelease() {
        withLauncher {
            press(KeyEvent.KEYCODE_A)
            assertEquals(listOf("alpha"), debugResults().map { it.id })
            press(KeyEvent.KEYCODE_BACK) {
                assertFalse(isFinishing)
                assertTrue(onBackPressedDispatcher.hasEnabledCallbacks())
                onBackPressedDispatcher.onBackPressed()
                assertTrue(debugIsClosing())
                assertTrue(isFinishing)
            }
            press(KeyEvent.KEYCODE_ENTER)
            assertTrue(launches.isEmpty())
        }
    }

    @Test fun enterDownRepeatUpAndLateUpLaunchOnlyOneCurrentMatch() {
        withLauncher {
            press(KeyEvent.KEYCODE_A)
            assertEquals("a", debugQueryText())
            press(KeyEvent.KEYCODE_ENTER) {
                assertEquals(listOf("alpha"), launches)
                window.callback.dispatchKeyEvent(KeyEvent(time, time + 10, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 1))
            }
            window.callback.dispatchKeyEvent(KeyEvent(time, time + 30, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0))
            assertEquals(listOf("alpha"), launches)
        }
    }
}
