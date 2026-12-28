package rocks.pkb.plektra.inputmethod

import android.view.InputDevice
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import rocks.pkb.plektra.inputmethod.HangulDoubleTapController.Release

internal fun hardwareEdge(
    code: Int,
    down: Long,
    at: Long = down,
    action: Int = KeyEvent.ACTION_DOWN,
    repeat: Int = 0,
    device: Int = 5,
    scan: Int = 0,
    flags: Int = 0,
    meta: Int = 0
) = KeyEvent(down, at, action, code, repeat, meta, device, scan, flags, InputDevice.SOURCE_KEYBOARD)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HangulDoubleTapControllerTest {
    private val taps = HangulDoubleTapController()
    private val key = KeyEvent.KEYCODE_R
    private val token = Any()

    private fun first(down: Long = 1000L, up: Long = 1030L, flags: Int = 0) {
        taps.start(key, hardwareEdge(key, down), token, second = false)
        taps.onUp(key, hardwareEdge(key, down, up, KeyEvent.ACTION_UP, flags = flags), 300)
    }

    private fun take(at: Long) = taps.take(key, hardwareEdge(key, at), 200)

    @Test fun intervalIncludesItsUpperBound() {
        for (at in listOf(1199L, 1200L)) {
            first()
            assertSame(token, take(at))
        }
    }

    @Test fun intervalRunsFromDownEvenAfterALateRelease() {
        first(up = 1190)
        assertNull(take(1201))
    }

    @Test fun acceptsAnUpSharingEitherDownTimestamp() {
        first(up = 1000)
        assertSame(token, take(1001))
        first(up = 1200)
        assertSame(token, take(1200))
    }

    @Test fun rejectsZeroAndReversedTime() {
        for (at in listOf(999L, 1000L)) {
            first(up = 1000)
            assertNull(take(at))
        }
        first(down = 0, up = 20)
        assertNull(take(100))
        first(up = 999)
        assertNull(take(1100))
    }

    @Test fun secondDownCannotPrecedeTheRelease() {
        first(up = 1150)
        assertNull(take(1100))
        first()
        assertNull(taps.take(key, hardwareEdge(key, 900, 1100), 200))
    }

    @Test fun missingReleaseCannotArmTheNextPress() {
        taps.start(key, hardwareEdge(key, 1000), token, second = false)
        assertNull(take(1100))
        taps.onUp(key, hardwareEdge(key, 1000, 1110, KeyEvent.ACTION_UP), 300)
        assertNull(take(1150))
    }

    @Test fun cancelledUpAndLongFirstHoldAreNotTaps() {
        first(flags = KeyEvent.FLAG_CANCELED)
        assertNull(take(1100))
        first(up = 1300)
        assertNull(taps.take(key, hardwareEdge(key, 1310), 400))
    }

    @Test fun repeatCancelledAndLongDownsCannotCompleteAPair() {
        for (event in listOf(hardwareEdge(key, 1100, repeat = 1),
            hardwareEdge(key, 1100, flags = KeyEvent.FLAG_CANCELED),
            hardwareEdge(key, 1100, flags = KeyEvent.FLAG_LONG_PRESS),
            hardwareEdge(key, 1000, 1100))) {
            first()
            assertNull(taps.take(key, event, 200))
        }
    }

    @Test fun deviceAndScanCodeArePartOfIdentity() {
        first()
        assertNull(taps.take(key, hardwareEdge(key, 1100, device = 6), 200))
        first()
        assertNull(taps.take(key, hardwareEdge(key, 1100, scan = 19), 200))
    }

    @Test fun aDifferentKeyConsumesTheOpportunity() {
        first()
        assertNull(taps.take(KeyEvent.KEYCODE_Q, hardwareEdge(KeyEvent.KEYCODE_Q, 1080), 200))
        assertNull(take(1100))
    }

    @Test fun secondReleaseCannotArmAThirdPress() {
        first()
        assertSame(token, take(1100))
        taps.start(key, hardwareEdge(key, 1100), token, second = true)
        assertEquals(Release.COMPLETE, taps.onUp(key, hardwareEdge(key, 1100, 1120, KeyEvent.ACTION_UP), 300))
        assertNull(take(1150))
    }

    @Test fun oldUpCannotCancelAnotherHold() {
        taps.start(key, hardwareEdge(key, 1100), token, second = true)
        assertEquals(Release.STALE, taps.onUp(key, hardwareEdge(key, 1000, 1110, KeyEvent.ACTION_UP), 300))
        assertEquals(Release.CANCEL, taps.onUp(key,
            hardwareEdge(key, 1100, 1130, KeyEvent.ACTION_UP, flags = KeyEvent.FLAG_CANCELED), 300))
    }

    @Test fun resetDropsBothStagesOfAPress() {
        first()
        taps.reset()
        assertNull(take(1100))
        taps.start(key, hardwareEdge(key, 1200), token, second = true)
        taps.reset()
        assertEquals(Release.NONE, taps.onUp(key, hardwareEdge(key, 1200, 1220, KeyEvent.ACTION_UP), 300))
    }

    @Test fun interruptedFirstTapCannotArmEvenAfterItsKeyUp() {
        taps.start(key, hardwareEdge(key, 1000), token, second = false)
        taps.interrupt()
        taps.onUp(key, hardwareEdge(key, 1000, 1050, KeyEvent.ACTION_UP), 300)
        assertNull(take(1100))
    }
}
