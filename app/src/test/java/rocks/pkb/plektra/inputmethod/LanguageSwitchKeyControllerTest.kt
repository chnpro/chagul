package rocks.pkb.plektra.inputmethod

import android.view.InputDevice
import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SwitchKeyPicker

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LanguageSwitchKeyControllerTest {
    private val keys = LanguageSwitchKeyController<String>()
    private val fn = SwitchKey(403, 251, 257, "titan2elite_qwerty", false, "a".repeat(64))
    private val down = 65786704L
    private fun edge(start: Long = down, duration: Long? = null, key: SwitchKey = fn,
        device: Int = 0, repeat: Int = 0, flags: Int = 12, meta: Int = 0) =
        KeyEvent(start, start + (duration ?: 0L), if (duration == null) 0 else 1,
            key.code, repeat, meta, device, key.scan, flags, key.source)

    private fun begin(event: KeyEvent = edge(), name: String = "A") {
        keys.observeDown(event)
        keys.acceptDown(event, name)
    }

    @Test fun measuredTitanDownAndUpSelectExactlyOnce() {
        assertTrue(fn.valid())
        assertTrue(SwitchKey.physical(edge()))
        begin()
        assertEquals("A", keys.takeUp(edge(duration = 175))?.token)
        assertNull(requireNotNull(keys.takeUp(edge(duration = 175))).token)
    }

    @Test fun duplicateExportDownKeepsTheFirstToken() {
        begin(edge(64585862))
        begin(edge(64585862), "replacement")
        assertEquals("A", keys.takeUp(edge(64585862, 93))?.token)
    }

    @Test fun durationMustBePositiveAndStrictlyBelow300() {
        listOf(-1L, 0L, 1L, 299L, 300L, 301L).forEachIndexed { index, duration ->
            val start = down + 500 * index
            begin(edge(start))
            assertEquals(duration in 1..299, keys.takeUp(edge(start, duration))?.token != null)
        }
    }

    @Test fun replayedPairAndOrphanUpCannotFireAgain() {
        assertNull(keys.takeUp(edge(duration = 9)))
        begin()
        assertNotNull(keys.takeUp(edge(duration = 60))?.token)
        begin()
        assertNull(keys.takeUp(edge(duration = 60))?.token)
        begin(edge(down + 90))
        assertNotNull(keys.takeUp(edge(down + 90, 45))?.token)
    }

    @Test fun canceledAndModifiedReleasesAreConsumedWithoutSwitching() {
        begin()
        assertNull(requireNotNull(keys.takeUp(edge(duration = 90, flags = KeyEvent.FLAG_CANCELED))).token)
        begin(edge(down + 500))
        assertNull(keys.takeUp(edge(down + 500, 90, meta = KeyEvent.META_CTRL_ON))?.token)
    }

    @Test fun repeatEvenWhenFilteredAndLongPressCallbackCancel() {
        begin()
        keys.observeDown(edge(repeat = 1))
        assertNull(keys.takeUp(edge(duration = 95))?.token)
        begin(edge(down + 500))
        assertTrue(keys.longPress(edge(down + 500)))
        assertNull(keys.takeUp(edge(down + 500, 40))?.token)
        begin(edge(down + 1000))
        assertNull(keys.takeUp(edge(down + 1000, 25, flags = KeyEvent.FLAG_LONG_PRESS))?.token)
    }

    @Test fun secondKeyInEitherOrderCancelsEvenAfterItsRelease() {
        val other = fn.copy(code = KeyEvent.KEYCODE_B, scan = 48)
        begin()
        keys.observeDown(edge(down + 5, key = other))
        assertNull(keys.takeUp(edge(down + 5, 10, other)))
        assertNull(keys.takeUp(edge(duration = 70))?.token)
        keys.observeDown(edge(down + 400, key = other))
        begin(edge(down + 430))
        keys.takeUp(edge(down + 400, 50, other))
        assertNull(keys.takeUp(edge(down + 430, 50))?.token)
    }

    @Test fun differentDeviceSourceScanOrDownTimeIsNotARelease() {
        for ((i, key) in listOf(fn, fn.copy(scan = 250), fn.copy(source = InputDevice.SOURCE_GAMEPAD), fn).withIndex()) {
            val at = down + 500 * i
            begin(edge(at))
            assertNull(keys.takeUp(edge(if (i == 3) at + 1 else at, 10, key, if (i == 0) 1 else 0)))
            assertNull(keys.takeUp(edge(at, 80))?.token)
        }
    }

    @Test fun replacementDownAndOutOfOrderEventsDoNotRestartATap() {
        begin()
        begin(edge(down + 10))
        assertNull(keys.takeUp(edge(down + 10, 25))?.token)
        assertNull(keys.takeUp(edge(duration = 50))?.token)
        begin(edge(down + 500))
        keys.observeDown(KeyEvent.changeTimeRepeat(edge(down + 500), down + 510, 0))
        assertNull(keys.takeUp(edge(down + 500, 70))?.token)
    }

    @Test fun editorOrDeviceResetDropsOwnershipOfTheAction() {
        begin()
        keys.reset()
        assertNull(requireNotNull(keys.takeUp(edge(duration = 75))).token)
    }

    @Test fun disconnectedKeyboardCanReregisterWithAnotherIdAndFunctionKey() {
        val spare = fn.copy(code = KeyEvent.KEYCODE_F8, scan = 66, profile = "other", external = true)
        for (id in listOf(5, 32)) {
            val picker = SwitchKeyPicker()
            picker.handle(edge(key = spare, device = id), spare)
            picker.handle(edge(duration = 20, key = spare, device = id), spare)
            assertEquals(spare, picker.selection)
            assertFalse(fn.matches(edge(key = spare, device = id)))
        }
    }

    @Test fun pickerNeedsOneCompletePairAndIgnoresDuplicateEdges() {
        val picker = SwitchKeyPicker()
        repeat(2) { picker.handle(edge(), fn) }
        assertFalse(picker.done)
        repeat(2) { picker.handle(edge(duration = 100), fn) }
        assertEquals(fn, picker.selection)
        picker.cancel()
        assertNull(picker.selection)
        picker.handle(edge(duration = 100), fn)
        assertNull(picker.selection)
    }

    @Test fun pickerRejectsChangedProfileAndUnresolvedInput() {
        val picker = SwitchKeyPicker()
        picker.handle(edge(), fn)
        picker.handle(edge(duration = 10), fn.copy(fingerprint = "b".repeat(64)))
        assertNull(picker.selection)
        val blocked = SwitchKeyPicker()
        blocked.handle(edge(), null)
        assertTrue(blocked.done)
        assertNull(blocked.selection)
    }

    @Test fun reservedAndMappedCodesCannotBecomeTheDedicatedKey() {
        for (code in listOf(KeyEvent.KEYCODE_UNKNOWN, KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_ALT_LEFT,
            KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_FUNCTION, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_A,
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_F11, KeyEvent.KEYCODE_F12,
            KeyEvent.KEYCODE_LANGUAGE_SWITCH, 322, 404)) assertFalse(fn.copy(code = code).valid())
    }

    @Test fun softwareVirtualFallbackAndUntrustedEdgesAreRejected() {
        for (flags in listOf(KeyEvent.FLAG_SOFT_KEYBOARD, KeyEvent.FLAG_VIRTUAL_HARD_KEY, KeyEvent.FLAG_FALLBACK)) {
            assertFalse(SwitchKey.physical(edge(flags = flags or KeyEvent.FLAG_FROM_SYSTEM)))
        }
        assertFalse(SwitchKey.physical(edge(device = -1)))
        assertFalse(SwitchKey.physical(edge(flags = 0)))
        assertFalse(SwitchKey.physical(edge(key = fn.copy(scan = 0))))
        assertFalse(SwitchKey.physical(edge(key = fn.copy(source = InputDevice.SOURCE_MOUSE))))
    }
}
