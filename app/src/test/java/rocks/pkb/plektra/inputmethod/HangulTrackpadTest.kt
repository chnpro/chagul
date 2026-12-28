package rocks.pkb.plektra.inputmethod

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HangulTrackpadTest : HangulInputFixture() {
    // The offline SDKs stop below API 36. Exercise the actual motion handler after
    // its device/API gate, and check separately that the gate rejects this SDK.
    private fun motion(action: Int, x: Float = 900f, y: Float = 800f, gated: Boolean = false): Boolean {
        val method = if (gated) "handleNativeImeTrackpadMotion" else "processNativeTrackpadMotion"
        val offset = when (action) {
            MotionEvent.ACTION_DOWN -> 0L
            MotionEvent.ACTION_MOVE -> 80L
            else -> 100L
        }
        val event = MotionEvent.obtain(time, time + offset, action, x, y, 0)
        try {
            event.source = InputDevice.SOURCE_TOUCHPAD
            return service.javaClass.getDeclaredMethod(method, MotionEvent::class.java, String::class.java)
                .apply { isAccessible = true }.invoke(service, event, "test") as Boolean
        } finally {
            event.recycle()
        }
    }

    private fun startLeftSwipe() {
        assertTrue(motion(MotionEvent.ACTION_DOWN))
        assertTrue(motion(MotionEvent.ACTION_MOVE, x = 100f))
    }

    @Test
    fun eliteUsesItsOwnThresholdButNativeInputStillRequiresTheSupportedSdk() {
        DeviceSpecific.setBuildFingerprintForTests("Unihertz", "Unihertz", "Titan2",
            "titan2", "titan2", board = "g72")
        assertTrue(DeviceSpecific.isTitan2EliteDevice())
        assertTrue(DeviceSpecific.isTitan2Device())
        assertEquals(250f, SettingsManager.getTrackpadSuggestionSwipeThreshold(app), 0f)
        assertEquals(250f, SettingsManager.getTrackpadDeleteSwipeThreshold(app), 0f)
        assertFalse(SettingsManager.getTrackpadGesturesEnabled(app))
        SettingsManager.setTrackpadGesturesEnabled(app, true)
        type("rk")
        assertFalse(motion(MotionEvent.ACTION_DOWN, gated = true))
        editor.expect("가", "가")
    }

    @Test
    fun vendorDeleteKeysRespectProviderAndOnlyAnEnabledDeleteEndsTheWord() {
        for (code in listOf(322, 404)) {
            start(HangulTestEditor("앞 "))
            SettingsManager.setSwipeToDelete(app, false)
            SettingsManager.setSwipeToDeleteProvider(app, SettingsManager.SWIPE_TO_DELETE_PROVIDER_TITAN2_KEYCODE)
            type("rksk")
            press(code)
            editor.expect("앞 가나", "나")
            SettingsManager.setSwipeToDelete(app, true)
            SettingsManager.setSwipeToDeleteProvider(app, SettingsManager.SWIPE_TO_DELETE_PROVIDER_NATIVE_IME)
            press(code)
            repeat(2) { press(KeyEvent.KEYCODE_DEL) }
            editor.expect("앞 가", "가")
            SettingsManager.setSwipeToDeleteProvider(app, SettingsManager.SWIPE_TO_DELETE_PROVIDER_TITAN2_KEYCODE)
            press(code)
            editor.expect("앞 ")
            type("sk")
            repeat(3) { press(KeyEvent.KEYCODE_DEL) }
            editor.expect("앞")
            assertEquals(1, editor.ordinaryDeletes)
        }
    }

    @Test
    fun scrollTapRightDownCancelAndUnusableSuggestionPreserveTheSyllableAndModifier() {
        type("rhk")
        assertFalse(motion(MotionEvent.ACTION_SCROLL))
        assertTrue(motion(MotionEvent.ACTION_DOWN))
        assertTrue(motion(MotionEvent.ACTION_UP))
        for ((x, y) in listOf(1700f to 800f, 900f to 1600f)) {
            motion(MotionEvent.ACTION_DOWN)
            motion(MotionEvent.ACTION_MOVE, x, y)
            motion(MotionEvent.ACTION_UP)
        }
        SettingsManager.setSwipeToDelete(app, true)
        startLeftSwipe()
        motion(MotionEvent.ACTION_CANCEL)
        motion(MotionEvent.ACTION_UP)
        press(KeyEvent.KEYCODE_SHIFT_LEFT) {
            motion(MotionEvent.ACTION_DOWN)
            motion(MotionEvent.ACTION_MOVE, y = 100f)
            motion(MotionEvent.ACTION_UP)
        }
        editor.expect("과", "과")
        type("r")
        editor.expect("곾", "곾")
    }

    @Test
    fun completedNativeDeleteFinishesBeforeDeletingAndInvalidatesOutstandingHold() {
        SettingsManager.setSwipeToDelete(app, true)
        val target = object : HangulTestEditor("앞 ") {
            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                assertEquals(-1, spanStart)
                return super.deleteSurroundingText(beforeLength, afterLength)
            }
        }
        val remote = BatchedHangulConnection(target)
        start(target, connection = remote)
        type("rksk")
        press(KeyEvent.KEYCODE_R, hold = true) {
            startLeftSwipe()
            motion(MotionEvent.ACTION_UP)
        }
        editor.expect("앞 ")
        type("rk")
        service.onUpdateSelection(4, 4, 2, 2, -1, -1)
        type("s")
        editor.expect("앞 간", "간")
        assertEquals(0, remote.readsWithPendingEdits)
    }

    @Test
    fun lateMoveAndUpCannotDeleteInAnotherAppOrAfterRestartOnTheSameConnection() {
        SettingsManager.setSwipeToDelete(app, true)
        type("rk")
        startLeftSwipe()
        start(editor, restarting = true)
        type("sk")
        motion(MotionEvent.ACTION_MOVE, x = 50f)
        motion(MotionEvent.ACTION_UP)
        editor.expect("가나", "나")

        startLeftSwipe()
        service.onFinishInput()
        start(HangulTestEditor("새 "))
        type("rhk")
        motion(MotionEvent.ACTION_UP)
        editor.expect("새 과", "과")
        startLeftSwipe()
        motion(MotionEvent.ACTION_UP)
        editor.expect("새 ")
    }
}
