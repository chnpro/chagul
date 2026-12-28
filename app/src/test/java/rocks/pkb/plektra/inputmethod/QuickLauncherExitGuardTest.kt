package rocks.pkb.plektra.inputmethod

import android.app.KeyguardManager
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import androidx.activity.BackEventCompat
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.commands.CommandKind
import rocks.pkb.plektra.commands.CommandLaunchSpec
import rocks.pkb.plektra.commands.CommandSourceId
import rocks.pkb.plektra.commands.CommandTarget
import rocks.pkb.plektra.core.ModifierStateController

/** Exercises callbacks on a known recipient. Window routing is measured separately on the AVD. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class QuickLauncherExitGuardTest : HangulInputFixture() {
    private val executions = mutableListOf<String>()

    private fun launcher(test: QuickLauncherActivity.() -> Unit) {
        SettingsManager.setQuickLauncherAutoStartSingle(app, false)
        SettingsManager.setQuickLauncherLimitResults(app, false)
        SettingsManager.setQuickLauncherAnimationDurationMs(app, 0)
        val owner = Robolectric.buildActivity(QuickLauncherActivity::class.java)
        val activity = owner.get()
        activity.commandSource = {
            listOf(CommandTarget(
                id = "alpha", source = CommandSourceId.Apps, kind = CommandKind.App,
                label = "Alpha", launch = CommandLaunchSpec.InternalAction("test-only"),
                searchTokens = listOf("alpha")
            ))
        }
        activity.executeCommand = { executions.add(it.id) }
        owner.setup().windowFocusChanged(true)
        try {
            activity.test()
        } finally {
            owner.pause().stop().destroy()
        }
    }

    private fun QuickLauncherActivity.edge(code: Int, cancel: Boolean = false, repeat: Boolean = false) {
        time += 80
        assertTrue(onKeyDown(code, hardwareEdge(code, time)))
        if (repeat) {
            assertTrue(onKeyDown(code, hardwareEdge(code, time, time + 12, repeat = 1)))
            assertFalse(isFinishing)
            assertFalse(debugIsClosing())
        }
        onKeyUp(code, hardwareEdge(code, time, time + 25, KeyEvent.ACTION_UP,
            flags = if (cancel) KeyEvent.FLAG_CANCELED else 0))
    }

    @Test fun cancelledBackGestureAndRepeatedEscapeAndBackKeepTheSelectedQuery() {
        shadowOf(app.getSystemService(InputMethodManager::class.java)).setCurrentInputMethodSubtype(englishQwerty())
        launcher {
            edge(KeyEvent.KEYCODE_A)
            assertEquals("a", debugQueryText())
            edge(KeyEvent.KEYCODE_B)
            assertEquals("ab", debugQueryText())
            time += 80
            assertTrue(onKeyDown(KeyEvent.KEYCODE_A, hardwareEdge(KeyEvent.KEYCODE_A, time, meta = KeyEvent.META_CTRL_ON)))
            onKeyUp(KeyEvent.KEYCODE_A, hardwareEdge(KeyEvent.KEYCODE_A, time, time + 25, KeyEvent.ACTION_UP,
                meta = KeyEvent.META_CTRL_ON))
            onBackPressedDispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            onBackPressedDispatcher.dispatchOnBackCancelled()
            assertFalse(isFinishing)
            assertEquals(0 to 2, debugQuerySelectionStart() to debugQuerySelectionEnd())
            for (code in listOf(KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BACK)) {
                edge(code, cancel = true, repeat = true)
                assertFalse(debugIsClosing())
                assertFalse(isFinishing)
                assertEquals("ab", debugQueryText())
                assertEquals(0 to 2, debugQuerySelectionStart() to debugQuerySelectionEnd())
            }
            edge(KeyEvent.KEYCODE_ESCAPE, repeat = true)
            assertTrue(isFinishing && debugIsClosing())
        }
        assertTrue(executions.isEmpty())
    }

    private fun changeTarget(type: Int, lock: Boolean, dismiss: Int) {
        this.type("gks")
        val original = editor
        val keyguard = app.getSystemService(KeyguardManager::class.java)
        val next = HangulTestEditor("target")
        try {
            launcher {
                original.expect("한")
                assertEquals(listOf("alpha"), debugResults().map { it.id })
                edge(dismiss, repeat = true)
                assertTrue(debugIsClosing() && isFinishing)
                service.onFinishInput()
                if (lock) {
                    shadowOf(keyguard).setIsDeviceLocked(true)
                    assertTrue(keyguard.isDeviceLocked)
                }
                start(next, type = type)
                assertSame(next, service.currentInputConnection)
                // onStartInput adds this exact flag to editable fields and retains the class and variation.
                val actualType = checkNotNull(service.currentInputEditorInfo).inputType
                assertEquals(type, actualType and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION))
                assertEquals(type or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, actualType)
                for (code in listOf(KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_ENTER)) {
                    time += 80
                    assertTrue(onKeyDown(code, hardwareEdge(code, time)))
                    assertTrue(onKeyUp(code, hardwareEdge(code, time, time + 25, KeyEvent.ACTION_UP)))
                }
                assertTrue(onKeyUp(dismiss, hardwareEdge(dismiss, time - 160, time + 30, KeyEvent.ACTION_UP)))
                assertEquals("", debugQueryText())
                assertTrue(executions.isEmpty())
            }
            shadowOf(Looper.getMainLooper()).idleFor(600, TimeUnit.MILLISECONDS)
            original.expect("한")
            next.expect("target")
            assertEquals(6, next.caret)
            for (target in listOf(original, next)) {
                assertTrue(target.actions.isEmpty() && target.menuActions.isEmpty())
                assertEquals(0, target.ordinaryDeletes)
            }
            assertTrue(executions.isEmpty())
        } finally {
            if (lock) shadowOf(keyguard).setIsDeviceLocked(false)
        }
    }

    @Test fun escapeThenNewFieldCannotReceiveOldLauncherInput() =
        changeTarget(InputType.TYPE_CLASS_TEXT, false, KeyEvent.KEYCODE_ESCAPE)

    @Test fun backThenPasswordCannotReceiveOldLauncherInput() =
        changeTarget(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, false, KeyEvent.KEYCODE_BACK)

    @Test fun escapeThenDeviceLockCannotReceiveOldLauncherInput() =
        changeTarget(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD, true, KeyEvent.KEYCODE_ESCAPE)

    @Test fun immediateReopenRejectsOldDismissReleaseAndAcceptsFreshDubeolsik() {
        launcher {
            edge(KeyEvent.KEYCODE_BACK, repeat = true)
            assertTrue(isFinishing)
        }
        launcher {
            assertTrue(onKeyUp(KeyEvent.KEYCODE_BACK, hardwareEdge(KeyEvent.KEYCODE_BACK, time, time + 45, KeyEvent.ACTION_UP)))
            assertFalse(isFinishing)
            assertEquals("", debugQueryText())
            assertTrue(keyboard.dubeolsik)
            for (key in "gksrmf") edge(KeyEvent.KEYCODE_A + (key - 'a'))
            assertEquals("한글", debugQueryText())
            assertTrue(executions.isEmpty())
        }
        editor.expect("")
    }

    @Test fun heldShiftAndCtrlAreReleasedAcrossDismissal() {
        val modifiers = field("modifierStateController").get(service) as ModifierStateController
        for (key in listOf(KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_CTRL_LEFT)) {
            val held = { if (key == KeyEvent.KEYCODE_SHIFT_LEFT) modifiers.shiftPhysicallyPressed else modifiers.ctrlPhysicallyPressed }
            time += 200
            val down = time
            service.onKeyDown(key, hardwareEdge(key, down, device = 0))
            assertTrue(held())
            launcher {
                edge(KeyEvent.KEYCODE_ESCAPE)
                assertTrue(isFinishing)
            }
            service.onKeyUp(key, hardwareEdge(key, down, down + 160, KeyEvent.ACTION_UP, device = 0))
            assertFalse(held())
        }
        assertTrue(executions.isEmpty())
        editor.expect("")
    }
}
