package rocks.pkb.plektra.inputmethod

import android.hardware.input.InputManager
import android.os.Looper
import android.view.KeyEvent
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.update.UpdateCheckWorker

abstract class HangulTapFixture : HangulInputFixture() {
    protected val r = KeyEvent.KEYCODE_R
    protected val q = KeyEvent.KEYCODE_Q

    @Before fun enableTaps() {
        SettingsManager.setHangulDoubleTapEnabled(app, true)
    }

    protected fun down(key: Int, delay: Long = 120, device: Int = 5, scan: Int = 0, meta: Int = 0): KeyEvent {
        time += delay
        val event = hardwareEdge(key, time, device = device, scan = scan, meta = meta)
        service.onKeyDown(key, event)
        return event
    }

    protected fun up(event: KeyEvent, duration: Long = 25L, flags: Int = 0) {
        service.onKeyUp(event.keyCode, hardwareEdge(event.keyCode, event.downTime, event.downTime + duration,
            KeyEvent.ACTION_UP, device = event.deviceId, scan = event.scanCode, flags = flags, meta = event.metaState))
    }

    protected fun keys(sequence: String, interval: Long = 120) {
        for (letter in sequence) {
            val key = KeyEvent.KEYCODE_A + (letter.lowercaseChar() - 'a')
            up(down(key, interval, meta = if (letter.isUpperCase()) KeyEvent.META_SHIFT_ON else 0))
        }
    }

    protected fun hold(event: KeyEvent) {
        shadowOf(Looper.getMainLooper()).idleFor(550, TimeUnit.MILLISECONDS)
        up(event, 560)
        time += 560
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HangulDoubleTapPhysicalInputTest : HangulTapFixture() {
    @Test fun deferredUpdateCleanupKeepsImeConnectionAndPendingTap() {
        start()
        val connection = service.currentInputConnection
        Mockito.mockStatic(WorkManager::class.java).use {
            keys("r")
            UpdateCheckWorker.schedule(app)
            keys("r")
            editor.expect("ㄲ", "ㄲ")
            shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
            assertTrue(connection != null && connection === service.currentInputConnection)
            keys("k")
            editor.expect("까", "까")
        }
    }

    private fun checkOutput(sequence: String, expected: String, interval: Long = 120) {
        start()
        keys(sequence, interval)
        editor.expect(expected, expected.takeLast(1))
    }

    @Test fun allSevenStandalonePairsAreOneLogicalJamo() {
        for ((key, shifted) in "reqtwop".zip("ㄲㄸㅃㅆㅉㅒㅖ")) {
            checkOutput("$key$key", shifted.toString())
            press(KeyEvent.KEYCODE_DEL)
            editor.expect("")
        }
    }

    @Test fun disabledRetainsEveryOrdinaryRepeatAndSyllableBoundary() {
        SettingsManager.setHangulDoubleTapEnabled(app, false)
        for ((key, plain) in "reqtwop".zip("ㄱㄷㅂㅅㅈㅐㅔ")) checkOutput("$key$key", "$plain$plain")
        checkOutput("dkrrk", "악가")
        checkOutput("gkrry", "학교")
        checkOutput("dkRk", "아까")
    }

    @Test fun firstAndSecondDownAreBothVisibleBeforeRelease() {
        val first = down(r)
        editor.expect("ㄱ", "ㄱ")
        up(first)
        val second = down(r)
        editor.expect("ㄲ", "ㄲ")
        up(second)
        editor.expect("ㄲ", "ㄲ")
    }

    @Test fun intervalCanChangeOnARunningService() {
        for (t in listOf(100L, 200L, 400L)) {
            SettingsManager.setHangulDoubleTapIntervalMs(app, t)
            checkOutput("rrk", "까", t - 1)
            checkOutput("rrk", "까", t)
            checkOutput("rrk", "ㄱ가", t + 1)
        }
    }

    @Test fun sevenSyllablesAndTheirSlowEquivalents() {
        for ((sequence, fast, slow) in listOf(
            Triple("rrk", "까", "ㄱ가"), Triple("eek", "따", "ㄷ다"), Triple("qqk", "빠", "ㅂ바"),
            Triple("ttk", "싸", "ㅅ사"), Triple("wwk", "짜", "ㅈ자"),
            Triple("doo", "얘", "애ㅐ"), Triple("dpp", "예", "에ㅔ")
        )) {
            checkOutput(sequence, fast)
            checkOutput(sequence, slow, 201)
        }
    }

    @Test fun tenseInitialCanReplaceWhatLookedLikeAFinal() {
        for ((sequence, fast, slow) in listOf(
            Triple("dhqqk", "오빠", "옵바"), Triple("dkqqk", "아빠", "압바"),
            Triple("rkwwk", "가짜", "갖자"), Triple("dleek", "이따", "읻다")
        )) {
            checkOutput(sequence, fast)
            checkOutput(sequence, slow, 201)
        }
    }

    @Test fun timingTakesPriorityEvenAcrossCommonWordBoundaries() {
        for ((sequence, fast, slow) in listOf(
            Triple("dkrrk", "아까", "악가"), Triple("gkrry", "하꾜", "학교"),
            Triple("rnrrk", "구까", "국가"), Triple("rkrrkr", "가깍", "각각"),
            Triple("dkttk", "아싸", "앗사")
        )) {
            checkOutput(sequence, fast)
            checkOutput(sequence, slow, 201)
        }
    }

    @Test fun consecutivePairsNeverCycleOrOverlap() {
        for ((sequence, expected) in listOf("rrr" to "ㄲㄱ", "rrrr" to "ㄲㄲ", "rrrrr" to "ㄲㄲㄱ",
            "ooo" to "ㅒㅐ", "oooo" to "ㅒㅒ", "zzz" to "ㅋㅋㅋ", "rkqtrhk" to "값과")) {
            checkOutput(sequence, expected)
        }
    }

    @Test fun shiftedAndRapidInputsGiveTheSameTextAndBackspaceHistory() {
        fun history(sequence: String): List<String> {
            start()
            keys(sequence)
            val states = mutableListOf(editor.text)
            while (editor.text.isNotEmpty() && states.size <= sequence.length) {
                press(KeyEvent.KEYCODE_DEL)
                states.add(editor.text)
            }
            editor.expect("")
            assertEquals(0, editor.ordinaryDeletes)
            return states
        }
        for ((plain, shifted) in listOf("rrkrrek" to "RkRek", "dhkttek" to "dhkTek",
            "dlttek" to "dlTek", "dkqqk" to "dkQk", "rkwwk" to "rkWk", "dleek" to "dlEk",
            "dhoo" to "dhO", "dnpp" to "dnP", "rkqttl" to "rkqTl", "ekfrrk" to "ekfRk",
            "dkroo" to "dkrO", "rkqtpp" to "rkqtP", "dkrrk" to "dkRk", "dpp" to "dP")) {
            assertEquals(plain, history(shifted), history(plain))
        }
    }

    @Test fun finalsAndInitialsHaveIndependentWindows() {
        checkOutput("rrkrrek", "깎다")
        checkOutput("rrkrrek", "ㄱ각ㄱ다", 201)
        start()
        keys("rrk")
        keys("rrek", 201)
        editor.expect("깍ㄱ다", "다")
        start()
        keys("rrk", 201)
        keys("rrek")
        editor.expect("ㄱ갂다", "다")
        checkOutput("dhkttek", "왔다")
        checkOutput("dlttek", "있다")
    }

    @Test fun compoundAndMovedVowelsAndClustersReplayFromBeforeTheFirstKey() {
        checkOutput("dhoo", "오ㅒ")
        checkOutput("dnpp", "우ㅖ")
        checkOutput("rkqttl", "갑씨")
        checkOutput("dkroo", "아걔")
        checkOutput("rkqtpp", "갑셰")
    }

    @Test fun undoStopsAtTheSpaceAndKeepsTheShiftDeletionSteps() {
        for ((sequence, expected) in listOf(
            "rrk" to listOf("까", "ㄲ", ""), "doo" to listOf("얘", "ㅇ", ""),
            "dltt" to listOf("있", "이", "ㅇ", ""), "dkrrk" to listOf("아까", "아ㄲ", "아", "ㅇ", ""),
            "rrkrrek" to listOf("깎다", "깎ㄷ", "깎", "까", "ㄲ", ""),
            "dhkttek" to listOf("왔다", "왔ㄷ", "왔", "와", "오", "ㅇ", ""),
            "dkqqk" to listOf("아빠", "아ㅃ", "아", "ㅇ", "")
        )) {
            start()
            keys("rk")
            press(KeyEvent.KEYCODE_SPACE)
            keys(sequence)
            expected.forEachIndexed { i, text ->
                if (i != 0) press(KeyEvent.KEYCODE_DEL)
                editor.expect("가 $text", text.takeLast(1))
            }
            press(KeyEvent.KEYCODE_DEL)
            editor.expect("가")
            press(KeyEvent.KEYCODE_DEL)
            editor.expect("")
        }
    }

    @Test fun shiftHoldOverridesOnlyTheSecondPress() {
        SettingsManager.setLongPressModifier(app, "shift")
        hold(down(r))
        editor.expect("ㄲ", "ㄲ")
        start()
        keys("r")
        hold(down(r))
        editor.expect("ㄱㄲ", "ㄲ")
        start()
        keys("dkq")
        val second = down(q)
        editor.expect("아ㅃ", "아ㅃ")
        hold(second)
        editor.expect("압ㅃ", "ㅃ")
    }

    @Test fun deviceSymHoldRestoresTheFirstKeyIncludingItsFinal() {
        for ((sequence, expected) in listOf("r" to "ㄱ3", "dkr" to "악3", "dkq" to "압0")) {
            start()
            keys(sequence)
            hold(down(if (sequence.endsWith("q")) q else r))
            editor.expect(expected)
        }
    }

    @Test fun symbolAndEmojiLayersCommitOnceAfterTheFirstJamo() {
        val manager = field("alternateCharacterManager").get(service) as AlternateCharacterManager
        for ((mode, mapping) in listOf("sym_symbols" to manager.getSymMappings2(),
            "sym_emoji" to manager.getSymMappings())) {
            start()
            SettingsManager.setLongPressModifier(app, mode)
            keys("r")
            hold(down(r))
            editor.expect("ㄱ" + mapping.getValue(r))
        }
    }

    @Test fun delayedMainLoopHonorsASecondHoldAtThresholdExactlyOnce() {
        keys("dkq")
        val second = down(q)
        up(second, duration = 500)
        editor.expect("압0")
        shadowOf(Looper.getMainLooper()).idleFor(600, TimeUnit.MILLISECONDS)
        editor.expect("압0")
    }

    @Test fun releasingJustBeforeThresholdKeepsTheDoubleTap() {
        keys("dkq")
        up(down(q), duration = 499)
        shadowOf(Looper.getMainLooper()).idleFor(600, TimeUnit.MILLISECONDS)
        editor.expect("아ㅃ", "ㅃ")
    }

    @Test fun aResolvedHoldCannotStartTheFollowingPair() {
        SettingsManager.setLongPressModifier(app, "shift")
        SettingsManager.setLongPressThreshold(app, 100L)
        val first = down(r)
        shadowOf(Looper.getMainLooper()).idleFor(110, TimeUnit.MILLISECONDS)
        up(first, 115)
        keys("r")
        editor.expect("ㄲㄱ", "ㄱ")
    }

    @Test fun cancelledSecondRestoresTheFirstEvenWhenAPrefixWouldHaveBeenPublished() {
        keys("dkq")
        val second = down(q)
        editor.expect("아ㅃ", "아ㅃ")
        up(second, flags = KeyEvent.FLAG_CANCELED)
        editor.expect("압", "압")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("아", "아")
    }

    @Test fun releaseFromAnEarlierSessionCannotDisarmANewHold() {
        val old = down(r)
        start(editor, restarting = true)
        val fresh = down(r)
        up(old, duration = 140)
        hold(fresh)
        editor.expect("ㄱ3")
    }

    @Test fun rolloverPublishesThePrefixBeforeTheNextSyllableAndProtectsItFromLateHold() {
        keys("dkq")
        val second = down(q)
        keys("k")
        hold(second)
        editor.expect("아빠", "빠")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("아ㅃ", "ㅃ")
    }

    @Test fun repeatAndMissingUpDoNotCountAsTaps() {
        val first = down(r)
        val repeated = hardwareEdge(r, first.downTime, first.downTime + 40, repeat = 1)
        assertTrue(service.onKeyDown(r, repeated))
        up(first, 55)
        keys("r")
        editor.expect("ㄱㄱ", "ㄱ")
        start()
        val held = down(r)
        down(r)
        editor.expect("ㄱ", "ㄱ")
        up(held, 140)
        keys("r")
        editor.expect("ㄱㄱ", "ㄱ")
        start()
        down(r)
        up(down(r))
        editor.expect("ㄱ", "ㄱ")
        keys("rr")
        editor.expect("ㄱㄲ", "ㄲ")
        start()
        keys("dkq")
        down(q)
        up(down(q))
        editor.expect("아ㅃ", "ㅃ")
        keys("k")
        editor.expect("아빠", "빠")
    }

    @Test fun deviceOrScanCodeChangesCannotMakeAPair() {
        up(down(r, scan = 19))
        up(down(r, scan = 19, device = 6))
        up(down(r, scan = 0, device = 6))
        editor.expect("ㄱㄱㄱ", "ㄱ")
    }

    @Test fun overlappingDevicesDoNotShareTheHoldTimer() {
        val first = down(r)
        val other = down(r, device = 6)
        up(first, 140)
        hold(other)
        editor.expect("ㄱ3")
    }

    @Test fun disconnectCancelsOnlyTheUnreleasedSecondPressAndItsTimer() {
        keys("dkq")
        val second = down(q)
        editor.expect("아ㅃ", "아ㅃ")
        val listener = field("inputDeviceListener").get(service) as InputManager.InputDeviceListener
        listener.onInputDeviceRemoved(second.deviceId)
        editor.expect("압", "압")
        shadowOf(Looper.getMainLooper()).idleFor(550, TimeUnit.MILLISECONDS)
        editor.expect("압", "압")
        up(down(q, device = 6))
        editor.expect("압ㅂ", "ㅂ")
    }

    @Test fun aHeldVowelThatMovedAFinalCannotArmAnotherTap() {
        SettingsManager.setLongPressModifier(app, "shift")
        SettingsManager.setLongPressThreshold(app, 100L)
        keys("dkr")
        up(down(KeyEvent.KEYCODE_O), duration = 110)
        editor.expect("아개", "개")
        keys("o")
        editor.expect("아개ㅐ", "ㅐ")
    }

    @Test fun bounceFilterWinsAndSuppressedTapsNeverCount() {
        SettingsManager.setBounceKeysEnabled(app, true)
        SettingsManager.setBounceKeysCharacterKeysEnabled(app, true)
        SettingsManager.setBounceKeysDelayMs(app, 100)
        keys("r")
        up(down(r, 70))
        editor.expect("ㄱ", "ㄱ")
        up(down(r, 100))
        editor.expect("ㄲ", "ㄲ")
        SettingsManager.setBounceKeysDelayMs(app, 250)
        start()
        up(down(r, 300))
        up(down(r, 150))
        editor.expect("ㄱ", "ㄱ")
        up(down(r, 150))
        editor.expect("ㄱㄱ", "ㄱ")
    }
}
