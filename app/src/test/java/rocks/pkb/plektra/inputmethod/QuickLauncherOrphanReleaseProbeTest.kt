package rocks.pkb.plektra.inputmethod

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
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

/**
 * Diagnostic only. Forces the destination of each synthetic event at the window callback.
 * No real command, device input, external activity or assumption about Android routing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class QuickLauncherOrphanReleaseProbeTest {
    private val invoked = mutableListOf<String>()
    private val enter = KeyEvent.KEYCODE_ENTER
    private val escape = KeyEvent.KEYCODE_ESCAPE
    private val heldAt = 10_010L

    @Before fun defaults() {
        val app = RuntimeEnvironment.getApplication()
        SettingsManager.getPreferences(app).edit().clear().commit()
        assertFalse(SettingsManager.getQuickLauncherAutoStartSingle(app))
        assertFalse(SettingsManager.getQuickLauncherLimitResults(app))
    }

    private fun window(id: String, match: Boolean = true, test: QuickLauncherActivity.() -> Unit) {
        val owner = Robolectric.buildActivity(QuickLauncherActivity::class.java)
        val activity = owner.get()
        activity.commandSource = {
            if (!match) emptyList() else listOf(CommandTarget(
                id = id, source = CommandSourceId.Apps, kind = CommandKind.App, label = id,
                launch = CommandLaunchSpec.InternalAction("probe-only"), searchTokens = listOf(id)
            ))
        }
        // This stub completely replaces CommandExecutor. A successful request closes its own window.
        activity.executeCommand = { invoked.add(it.id) }
        owner.setup().windowFocusChanged(true)
        try {
            assertEquals("", activity.debugQueryText())
            assertEquals(if (match) listOf(id) else emptyList(), activity.debugResults().map { it.id })
            assertFalse(activity.debugIsClosing())
            assertFalse(activity.isFinishing)
            activity.test()
        } finally {
            owner.pause().stop().destroy()
        }
    }

    private fun QuickLauncherActivity.receive(event: KeyEvent) =
        window.callback.dispatchKeyEvent(event)

    private fun release(code: Int = enter, cancelled: Boolean = false) =
        hardwareEdge(code, heldAt, 10_200L, KeyEvent.ACTION_UP,
            flags = if (cancelled) KeyEvent.FLAG_CANCELED else 0)

    private fun oldWindow(code: Int = enter, deliverUpHere: Boolean = false): QuickLauncherActivity {
        lateinit var old: QuickLauncherActivity
        window("old") {
            old = this
            assertTrue(receive(hardwareEdge(escape, 10_000L)))
            assertTrue(receive(hardwareEdge(code, heldAt)))
            assertFalse(isFinishing)
            assertTrue(invoked.isEmpty())
            assertTrue(receive(hardwareEdge(escape, 10_000L, 10_020L, KeyEvent.ACTION_UP)))
            assertTrue(isFinishing && debugIsClosing())
            if (deliverUpHere) assertTrue(receive(release(code)))
            assertTrue(invoked.isEmpty())
        }
        return old
    }

    private fun splitRelease(code: Int, cancelled: Boolean, match: Boolean) {
        val old = oldWindow(code)
        window("new", match) {
            assertNotSame(old, this)
            assertTrue(invoked.isEmpty())
            receive(release(code, cancelled))
            assertEquals("A release without a press in this window must never execute a command",
                emptyList<String>(), invoked)
            assertFalse(debugIsClosing())
            assertFalse(isFinishing)
        }
    }

    @Test fun enterUpInClosingInstanceDoesNothing() {
        oldWindow(deliverUpHere = true)
        assertTrue(invoked.isEmpty())
    }

    @Test fun cancelledEnterUpInNewInstanceDoesNothing() = splitRelease(enter, true, true)
    @Test fun enterUpInEmptyNewInstanceDoesNothing() = splitRelease(enter, false, false)
    @Test fun xUpInNewInstanceDoesNothing() = splitRelease(KeyEvent.KEYCODE_X, false, true)
    @Test fun enterUpInNewInstanceWithMatchMustNotLaunch() = splitRelease(enter, false, true)

    @Test fun freshEnterPairUsesOnlyItsOwnResultOnce() {
        window("new") {
            assertTrue(receive(hardwareEdge(enter, heldAt)))
            assertEquals(listOf("new"), invoked)
            assertTrue(receive(release()))
            assertEquals(listOf("new"), invoked)
            assertTrue(isFinishing && debugIsClosing())
        }
    }
}
