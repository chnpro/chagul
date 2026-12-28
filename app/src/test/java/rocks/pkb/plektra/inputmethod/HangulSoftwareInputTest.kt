package rocks.pkb.plektra.inputmethod

import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import androidx.core.view.descendants
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.core.InputContextState
import rocks.pkb.plektra.core.ModifierStateController
import rocks.pkb.plektra.core.suggestions.SuggestionSettings
import rocks.pkb.plektra.core.suggestions.containsHangul
import rocks.pkb.plektra.data.layout.LayoutFileStore
import rocks.pkb.plektra.data.layout.LayoutMapping
import rocks.pkb.plektra.data.layout.LayoutMappingRepository
import rocks.pkb.plektra.inputmethod.aospkeyboard.AospKeyboardView
import rocks.pkb.plektra.inputmethod.aospkeyboard.TouchTraceHub

/** Use the service's actual listener and editor boundary, including its Shift rerenders. */
internal fun CandidatesBarController.letterView(): AospKeyboardView {
    val view = getInputView().descendants.filterIsInstance<AospKeyboardView>().single()
    val height = view.preferredKeyboardHeightPx()
    view.measure(
        View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
    )
    view.layout(0, 0, 1000, height)
    return view
}

internal fun AospKeyboardView.touchKey(name: String, holdMs: Long = 0) {
    val bounds = requireNotNull(accessibilitySnapshotForResourceName("plektra_key_$name")) { name }.bounds
    val down = SystemClock.uptimeMillis()
    fun dispatch(action: Int) {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
            bounds.exactCenterX(), bounds.exactCenterY(), 0)
        try {
            assertTrue(dispatchTouchEvent(event))
        } finally {
            event.recycle()
        }
    }
    dispatch(MotionEvent.ACTION_DOWN)
    if (holdMs > 0) shadowOf(Looper.getMainLooper()).idleFor(holdMs, TimeUnit.MILLISECONDS)
    dispatch(MotionEvent.ACTION_UP)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HangulSoftwareInputTest : HangulInputFixture() {
    private val bar get() = field("candidatesBarController").get(service) as CandidatesBarController
    private val modifiers get() = field("modifierStateController").get(service) as ModifierStateController
    private lateinit var screen: AospKeyboardView

    @Before
    fun showKeyboard() {
        SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL)
        SettingsManager.setSoftwareKeyboardNumberRowEnabled(app, true)
        SettingsManager.setSoftwareKeyboardLongPressLayerPopupEnabled(app, false)
        SettingsManager.setSoftwareKeyboardLeftModifierKey(app, SettingsManager.SoftwareKeyboardModifierKey.CTRL)
        SettingsManager.setSoftwareKeyboardRightModifierKey(app, SettingsManager.SoftwareKeyboardModifierKey.ALT)
        SettingsManager.setCtrlTapLatches(app, false)
        SettingsManager.setAltTapLatches(app, false)
        start()
        service.setInputView(service.onCreateInputView())
        show()
    }

    private fun show() {
        service.onWindowShown()
        screen = bar.letterView()
    }

    private fun touch(keys: String) {
        for (letter in keys) {
            if (letter.isUpperCase()) screen.touchKey("shift")
            screen.touchKey(letter.lowercase())
        }
    }

    // Each stage is the active jamo or syllable after one more touch.
    private fun checkTouchHistory(keys: String, stages: String) {
        assertEquals(keys.length, stages.length)
        for (i in keys.indices) {
            screen.touchKey(keys[i].toString())
            val syllable = stages[i].toString()
            editor.expect(syllable, syllable)
            assertEquals(1, editor.caret)
        }
        for (i in stages.indices.reversed()) {
            screen.touchKey("backspace")
            val previous = stages.getOrNull(i - 1)?.toString().orEmpty()
            editor.expect(previous, previous)
            assertEquals(previous.length, editor.caret)
        }
        assertEquals(0, editor.ordinaryDeletes)
    }

    @Test
    fun allCompoundVowelsComposeAndUndoEachTouchAloneAndInSyllables() {
        for ((keys, vowel, syllable) in listOf(
            Triple("hk", "ㅗㅘ", "ㅇ오와"), Triple("ho", "ㅗㅙ", "ㅇ오왜"),
            Triple("hl", "ㅗㅚ", "ㅇ오외"), Triple("nj", "ㅜㅝ", "ㅇ우워"),
            Triple("np", "ㅜㅞ", "ㅇ우웨"), Triple("nl", "ㅜㅟ", "ㅇ우위"),
            Triple("ml", "ㅡㅢ", "ㅇ으의")
        )) {
            checkTouchHistory(keys, vowel)
            checkTouchHistory("d$keys", syllable)
            touch("d" + keys.take(1))
            type(keys.takeLast(1))
            editor.expect(syllable.takeLast(1), syllable.takeLast(1))
            screen.touchKey("backspace")
            editor.expect(syllable[1].toString(), syllable[1].toString())
            press(KeyEvent.KEYCODE_DEL)
            editor.expect("ㅇ", "ㅇ")
            screen.touchKey("backspace")
            editor.expect("")
        }
        assertEquals(0, editor.ordinaryDeletes)
    }

    @Test
    fun allFinalClustersUndoByTouchAndSplitAcrossTouchAndHardware() {
        for ((keys, stages, split) in listOf(
            Triple("sjrt", "ㄴ너넉넋", "넉사"), Triple("dksw", "ㅇ아안앉", "안자"),
            Triple("dksg", "ㅇ아안않", "안하"), Triple("ekfr", "ㄷ다달닭", "달가"),
            Triple("tkfa", "ㅅ사살삶", "살마"), Triple("qkfq", "ㅂ바발밟", "발바"),
            Triple("rhft", "ㄱ고골곬", "골사"), Triple("gkfx", "ㅎ하할핥", "할타"),
            Triple("dmfv", "ㅇ으을읊", "을파"), Triple("tlfg", "ㅅ시실싫", "실하"),
            Triple("rkqt", "ㄱ가갑값", "갑사")
        )) {
            start()
            show()
            checkTouchHistory(keys, stages)
            touch(keys + "k")
            editor.expect(split, split.takeLast(1))
            assertEquals(2, editor.caret)

            start()
            show()
            touch(keys.dropLast(1))
            type(keys.takeLast(1))
            editor.expect(stages.takeLast(1), stages.takeLast(1))
            touch("k")
            editor.expect(split, split.takeLast(1))
            assertEquals(2, editor.caret)
            press(KeyEvent.KEYCODE_DEL)
            val moved = requireNotNull(screen.accessibilitySnapshotForResourceName("plektra_key_${keys.last()}")).label
            editor.expect(split.take(1) + moved, moved)
            screen.touchKey("backspace")
            editor.expect(split.take(1), split.take(1))
            assertEquals(1, editor.caret)
            for (stage in stages.take(2).reversed()) {
                screen.touchKey("backspace")
                editor.expect(stage.toString(), stage.toString())
            }
            press(KeyEvent.KEYCODE_DEL)
            editor.expect("")
            assertEquals(0, editor.ordinaryDeletes)
        }
    }

    @Test
    fun touchComposesSyllablesClustersMovingFinalsAndIndependentRepeats() {
        for ((keys, expected) in listOf(
            "rk" to "가", "gksrmf" to "한글", "dkssudgktpdy" to "안녕하세요",
            "gkrry" to "학교", "rnrrk" to "국가", "dkrrk" to "악가", "dkRk" to "아까",
            "rhk" to "과", "ekfr" to "닭", "ekfrk" to "달가", "rkqtl" to "갑시",
            "zzz" to "ㅋㅋㅋ", "bb" to "ㅠㅠ", "rrk" to "ㄱ가"
        )) {
            start()
            show()
            touch(keys)
            editor.expect(expected, expected.takeLast(1))
        }
    }

    @Test
    fun oneShotResetsTheDisplayedLayerImmediatelyEvenOnAnUnchangedLetter() {
        for ((keys, expected) in listOf("Qk" to "빠", "Wk" to "짜", "Ek" to "따",
            "Rk" to "까", "Tk" to "싸", "dO" to "얘", "dP" to "예", "Dk" to "아")) {
            start()
            show()
            touch(keys)
            editor.expect(expected, expected)
            assertFalse(modifiers.shiftOneShot)
            assertFalse(screen.shifted)
            assertEquals("ㄱ", screen.accessibilitySnapshotForResourceName("plektra_key_r")?.label)
        }
    }

    @Test
    fun hardwareCanConsumeScreenShiftBeforeTheNextTouch() {
        screen.touchKey("shift")
        assertTrue(screen.shifted)
        type("r")
        editor.expect("ㄲ", "ㄲ")
        assertFalse(screen.shifted)
        touch("kr")
        editor.expect("깍", "깍")
    }

    private fun assertShiftLayer(shifted: Boolean) {
        assertEquals(shifted, screen.shifted)
        assertEquals(if (shifted) "ㄲ" else "ㄱ",
            screen.accessibilitySnapshotForResourceName("plektra_key_r")?.label)
    }

    private fun checkCrossDeviceShift(shiftOnScreen: Boolean) {
        val keys = "qwertyuiopasdfghjklzxcvbnm"
        val shifted = "ㅃㅉㄸㄲㅆㅛㅕㅑㅒㅖㅁㄴㅇㄹㅎㅗㅓㅏㅣㅋㅌㅊㅍㅠㅜㅡ"
        assertEquals(keys.length, shifted.length)
        for (i in keys.indices) {
            val key = keys[i].toString()
            val expected = shifted[i].toString()
            if (shiftOnScreen) screen.touchKey("shift") else press(KeyEvent.KEYCODE_SHIFT_LEFT)
            assertTrue("Shift before $key, shiftOnScreen=$shiftOnScreen", modifiers.shiftOneShot)
            assertShiftLayer(true)
            assertEquals(expected, screen.accessibilitySnapshotForResourceName("plektra_key_$key")?.label)
            if (shiftOnScreen) type(key) else touch(key)
            editor.expect(expected, expected)
            assertFalse(modifiers.shiftOneShot)
            assertFalse(modifiers.shiftPhysicallyPressed)
            assertFalse(modifiers.capsLockEnabled)
            assertShiftLayer(false)
            screen.touchKey("backspace")
            editor.expect("")
        }
    }

    @Test
    fun hardwareOneShotIsConsumedByEveryScreenLetter() {
        checkCrossDeviceShift(shiftOnScreen = false)
    }

    @Test
    fun screenOneShotIsConsumedByEveryHardwareLetter() {
        checkCrossDeviceShift(shiftOnScreen = true)
    }

    @Test
    fun interveningTouchesBreakHardwareShiftDoubleTaps() {
        // Physical taps are 200 ms apart, inside the 500 ms variation-layer window.
        touch("d")
        press(KeyEvent.KEYCODE_SHIFT_LEFT)
        touch("o")
        editor.expect("얘", "얘")
        press(KeyEvent.KEYCODE_SHIFT_LEFT)
        touch("d")
        editor.expect("얭", "얭")
        press(KeyEvent.KEYCODE_SHIFT_LEFT)
        touch("p")
        editor.expect("얘예", "예")
        assertFalse(modifiers.capsLockEnabled)
        assertShiftLayer(false)
    }

    @Test
    fun manualQwertyScreenConsumesHardwareShiftWithoutChangingPhysicalDubeolsik() {
        SettingsManager.setKeyboardLayoutAutoByLocale(app, false)
        SettingsManager.setKeyboardLayout(app, "qwerty")
        switchTo(style("ko", layout))
        assertEquals("qwerty", screen.layoutName)
        assertEquals(layout, LayoutMappingRepository.bundledLayoutName)
        type("rk")
        press(KeyEvent.KEYCODE_SHIFT_LEFT)
        touch("r")
        editor.expect("가R")
        assertFalse(modifiers.shiftOneShot)
        assertFalse(screen.shifted)
        screen.touchKey("shift")
        type("rk")
        editor.expect("가R까", "까")
        assertFalse(modifiers.shiftOneShot)
        assertFalse(screen.shifted)
        touch("r")
        editor.expect("가R까r")
    }

    @Test
    fun heldHardwareShiftKeepsTheScreenLayerUntilReleaseDuringComposition() {
        touch("d")
        press(KeyEvent.KEYCODE_SHIFT_LEFT, hold = true) {
            editor.expect("ㅇ", "ㅇ")
            assertTrue(modifiers.shiftPhysicallyPressed)
            assertShiftLayer(true)
            touch("o")
            editor.expect("얘", "얘")
            assertFalse(modifiers.shiftOneShot)
            assertTrue(modifiers.shiftPhysicallyPressed)
            assertShiftLayer(true)
            touch("r")
            editor.expect("얚", "얚")
        }
        assertFalse(modifiers.shiftPhysicallyPressed)
        assertFalse(modifiers.shiftOneShot)
        assertShiftLayer(false)
        touch("k")
        editor.expect("얘까", "까")
    }

    @Test
    fun mixedDeletesStopReopeningSyllablesAtTheDeletedSpace() {
        type("sjsms")
        screen.touchKey("space")
        touch("anj")
        type("go")
        editor.expect("너는 뭐해", "해")
        for ((i, step) in listOf("너는 뭐ㅎ", "너는 뭐", "너는 무", "너는 ㅁ", "너는 ", "너는", "너", "").withIndex()) {
            if (i % 2 == 0) screen.touchKey("backspace") else press(KeyEvent.KEYCODE_DEL)
            editor.expect(step, if (i < 4) step.takeLast(1) else "")
            assertEquals(step.length, editor.caret)
        }
        assertEquals(3, editor.ordinaryDeletes)
    }

    private enum class Source { PHYSICAL, SCREEN, MIXED }

    private fun checkBatchedDeletion(source: Source) {
        fun useScreen(i: Int) = source == Source.SCREEN || (source == Source.MIXED && i % 2 == 1)
        for ((keys, stages, ordinary) in listOf(
            Triple("rksk", listOf("가나", "가ㄴ", "가", "ㄱ", ""), 0),
            Triple("ekfrk", listOf("달가", "달ㄱ", "달", "다", "ㄷ", ""), 0),
            Triple("sjsms anjgo", listOf("너는 뭐해", "너는 뭐ㅎ", "너는 뭐", "너는 무", "너는 ㅁ", "너는 ", "너는", "너", ""), 3)
        )) {
            val target = HangulTestEditor()
            val remote = BatchedHangulConnection(target)
            start(target, connection = remote)
            show()
            for ((i, key) in keys.withIndex()) {
                val onScreen = if (keys == "ekfrk" && source == Source.MIXED) i == 4 else useScreen(i)
                when {
                    onScreen -> screen.touchKey(if (key == ' ') "space" else key.toString())
                    key == ' ' -> press(KeyEvent.KEYCODE_SPACE)
                    else -> type(key.toString())
                }
            }
            editor.expect(stages.first(), stages.first().takeLast(1))
            service.onUpdateSelection(0, 0, editor.caret, editor.caret, editor.spanStart, editor.spanEnd)
            for ((i, expected) in stages.drop(1).withIndex()) {
                val old = editor.caret
                if (useScreen(i)) screen.touchKey("backspace") else press(KeyEvent.KEYCODE_DEL)
                val stillComposing = i < stages.size - ordinary - 2
                editor.expect(expected, if (stillComposing) expected.takeLast(1) else "")
                assertEquals(expected.length, editor.caret)
                service.onUpdateSelection(old, old, editor.caret, editor.caret, editor.spanStart, editor.spanEnd)
            }
            assertEquals(ordinary, editor.ordinaryDeletes)
            assertEquals(0, remote.readsWithPendingEdits)
        }
    }

    @Test fun physicalBackspaceAcrossBatchedSyllables() = checkBatchedDeletion(Source.PHYSICAL)

    @Test fun screenBackspaceAcrossBatchedSyllables() = checkBatchedDeletion(Source.SCREEN)

    @Test fun mixedBackspaceAcrossBatchedSyllables() = checkBatchedDeletion(Source.MIXED)

    private fun lockHardwareShift() {
        SettingsManager.setStaticVariationBarLayerStickyEnabled(app, true)
        repeat(2) { press(KeyEvent.KEYCODE_SHIFT_LEFT) }
        assertTrue(modifiers.capsLockEnabled)
        assertTrue(screen.shiftLocked)
    }

    @Test
    fun touchUnlocksBothHardwareLayersForAllShiftedDubeolsikKeys() {
        lockHardwareShift()
        type("r")
        touch("k")
        editor.expect("까", "까")
        screen.touchKey("shift")
        assertFalse(modifiers.capsLockEnabled)
        assertFalse(modifiers.shiftOneShot)
        assertShiftLayer(false)
        for ((key, label) in "qwertop".zip("ㅂㅈㄷㄱㅅㅐㅔ")) {
            screen.touchKey("space")
            type(key.toString())
            assertEquals(label, editor.text.last())
            assertShiftLayer(false)
        }
    }

    @Test
    fun englishLockAndUnlockWorkInBothDirections() {
        switchTo(englishQwerty())
        lockHardwareShift()
        touch("r")
        type("r")
        screen.touchKey("shift")
        touch("r")
        type("r")
        editor.expect("RRrr")
        repeat(2) { screen.touchKey("shift") }
        type("r")
        press(KeyEvent.KEYCODE_SHIFT_LEFT)
        type("r")
        touch("r")
        editor.expect("RRrrRrr")
    }

    @Test
    fun manualLatinScreenUnlocksPhysicalDubeolsik() {
        SettingsManager.setKeyboardLayoutAutoByLocale(app, false)
        SettingsManager.setKeyboardLayout(app, "qwerty")
        switchTo(style("ko", layout))
        lockHardwareShift()
        touch("r")
        screen.touchKey("shift")
        touch("r")
        type("rk")
        editor.expect("Rr가", "가")
    }

    @Test
    fun tappingScreenShiftDoesNotReleaseAHeldPhysicalKey() {
        press(KeyEvent.KEYCODE_SHIFT_LEFT, hold = true) {
            screen.touchKey("shift")
            assertTrue(modifiers.shiftPhysicallyPressed)
            touch("r")
            assertShiftLayer(true)
        }
        touch("k")
        assertShiftLayer(false)
        editor.expect("까", "까")
    }

    @Test
    fun lockedScreenShiftSurvivesAlternatingHardwareAndTouch() {
        repeat(2) { screen.touchKey("shift") }
        type("r")
        touch("k")
        editor.expect("까", "까")
        touch("t")
        type("k")
        editor.expect("까싸", "싸")
        assertTrue(modifiers.capsLockEnabled)
        assertTrue(screen.shiftLocked)
        assertShiftLayer(true)
        screen.touchKey("shift")
        assertFalse(modifiers.capsLockEnabled)
        assertShiftLayer(false)
    }

    @Test
    fun hardwareQwertyShiftContinuesScreenHangulAndReturnsToLatin() {
        cycleHardwareToQwerty()
        assertEquals("qwerty", LayoutMappingRepository.bundledLayoutName)
        assertEquals(layout, screen.bundledLayoutName)
        touch("d")
        press(KeyEvent.KEYCODE_SHIFT_LEFT)
        editor.expect("ㅇ", "ㅇ")
        assertShiftLayer(true)
        touch("p")
        editor.expect("예", "예")
        assertFalse(modifiers.shiftOneShot)
        assertShiftLayer(false)
        screen.touchKey("shift")
        type("r")
        editor.expect("예R")
        assertFalse(modifiers.shiftOneShot)
        assertShiftLayer(false)
        touch("rk")
        editor.expect("예R가", "가")
    }

    @Test
    fun doubleShiftLocksAndAccessibilityClicksUseTheSameLayerAndSession() {
        repeat(2) { assertTrue(screen.performAccessibilityClickForResourceName("plektra_key_shift")) }
        assertTrue(screen.shiftLocked)
        for (key in "rkrk") assertTrue(screen.performAccessibilityClickForResourceName("plektra_key_$key"))
        editor.expect("까까", "까")
        assertTrue(screen.performAccessibilityClickForResourceName("plektra_key_backspace"))
        editor.expect("까ㄲ", "ㄲ")
        assertTrue(modifiers.capsLockEnabled)
    }

    @Test
    fun hardwareAndTouchContinueBothWaysAndUndoOnlyTheirLastStep() {
        type("gk")
        touch("s")
        editor.expect("한", "한")
        screen.touchKey("space")
        touch("rk")
        type("s")
        editor.expect("한 간", "간")
        screen.touchKey("backspace")
        editor.expect("한 가", "가")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("한 ㄱ", "ㄱ")
        assertEquals(0, editor.ordinaryDeletes)
    }

    @Test
    fun hardwareSyllableCanBeDeletedOrSplitByTouchWithoutReplacingItsPrefix() {
        type("gks")
        screen.touchKey("backspace")
        editor.expect("하", "하")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("ㅎ", "ㅎ")
        screen.touchKey("backspace")
        type("ekfr")
        touch("k")
        editor.expect("달가", "가")
        screen.touchKey("backspace")
        editor.expect("달ㄱ", "ㄱ")
        screen.touchKey("backspace")
        editor.expect("달", "달")
        screen.touchKey("backspace")
        editor.expect("다", "다")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("ㄷ", "ㄷ")
        screen.touchKey("backspace")
        editor.expect("")
        assertEquals(0, editor.ordinaryDeletes)
        screen.touchKey("backspace")
        editor.expect("")
        assertEquals(1, editor.ordinaryDeletes)
    }

    @Test
    fun heldDeleteRepeatsThroughTheSameSessionAndStopsOnRelease() {
        touch("ekfr")
        screen.touchKey("backspace", screen.longPressTimeoutMs + 60L)
        editor.expect("다", "다")
        shadowOf(Looper.getMainLooper()).idleFor(120L, TimeUnit.MILLISECONDS)
        editor.expect("다", "다")
        assertEquals(0, editor.ordinaryDeletes)
    }

    @Test
    fun popupShiftComposesAndPopupAltCommitsOnlyTheSelectedDigit() {
        SettingsManager.setLongPressModifier(app, "shift")
        touch("d")
        screen.touchKey("o", screen.longPressTimeoutMs + 10L)
        editor.expect("얘", "얘")
        SettingsManager.setLongPressModifier(app, "alt")
        screen.touchKey("r", screen.longPressTimeoutMs + 10L)
        editor.expect("얘3")
    }

    @Test
    fun aLiteralAlternateThatLooksLikeAJamoIsStillABoundary() {
        touch("rk")
        SettingsManager.setLongPressModifier(app, "sym_symbols")
        screen.longPressAlternatesProvider = { listOf("ㄴ") }
        screen.touchKey("s", screen.longPressTimeoutMs + 10L)
        editor.expect("가ㄴ")
    }

    @Test
    fun aPhysicalHoldCannotReplaceAJoinFromTheScreenEvenForTheSameKey() {
        SettingsManager.setLongPressModifier(app, "shift")
        press(KeyEvent.KEYCODE_R, hold = true) { touch("r") }
        editor.expect("ㄱㄱ", "ㄱ")
        touch("k")
        editor.expect("ㄱ가", "가")
    }

    @Test
    fun numberRowPunctuationSpaceAndEnterFinishOnceBeforeTheEdit() {
        start(type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        show()
        touch("rk1")
        editor.expect("가1")
        touch("gks")
        screen.touchKey("space")
        editor.expect("가1한 ")
        touch("rmf")
        screen.touchKey("period")
        editor.expect("가1한 글.")
        screen.touchKey("enter")
        touch("rk")
        screen.touchKey("enter")
        editor.expect("가1한 글.\n가\n")
    }

    @Test
    fun symbolPageCommitsItsOwnOutputAndRestoresTheLetters() {
        SettingsManager.setSymAutoCloseOnTouch(app, false)
        touch("rk")
        bar.onSymbolsPageRequested!!.invoke()
        assertTrue(screen.symPageActive)
        val symbol = screen.symPageLabels.getValue(KeyEvent.KEYCODE_R)
        screen.touchKey("r")
        editor.expect("가$symbol")
        bar.onSymCloseRequested!!.invoke()
        touch("sk")
        editor.expect("가${symbol}나", "나")
    }

    // Screen Ctrl+V requests a menu action. Physical Ctrl+V still uses sendKeyEvent.
    private class PasteEditor(initial: String = "") : HangulTestEditor(initial) {
        override fun performContextMenuAction(id: Int): Boolean {
            val handled = super.performContextMenuAction(id)
            if (id != android.R.id.paste) return handled
            assertEquals(-1, spanStart)
            assertEquals(-1, spanEnd)
            return commitText("paste", 1)
        }
    }

    @Test
    fun deletingPasteOrEnterDoesNotRestoreWordHistory() {
        start(PasteEditor(), type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        show()
        type("rksk")
        screen.touchKey("ctrl")
        touch("v")
        editor.expect("가나paste")
        repeat(6) { press(KeyEvent.KEYCODE_DEL) }
        editor.expect("가")
        touch("gksrmf")
        screen.touchKey("enter")
        editor.expect("가한글\n")
        repeat(2) { screen.touchKey("backspace") }
        editor.expect("가한")
    }

    @Test
    fun languageAndCaretChangesEndHistoryEvenAfterReturningToTheSamePosition() {
        touch("rksk")
        switchTo(englishQwerty())
        switchTo(style("ko", layout))
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("가")
        type("gksrmf")
        editor.setSelection(0, 0)
        service.onUpdateSelection(3, 3, 0, 0, 2, 3)
        editor.setSelection(3, 3)
        service.onUpdateSelection(0, 0, 3, 3, -1, -1)
        screen.touchKey("backspace")
        editor.expect("가한")
        touch("rksk")
        editor.setSelection(1, 4)
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("가")
    }

    @Test
    fun shiftedStepsStayAtomicWhenThePreviousSyllableBecomesActiveAgain() {
        touch("R")
        type("O")
        touch("sk")
        editor.expect("꺠나", "나")
        press(KeyEvent.KEYCODE_DEL)
        screen.touchKey("backspace")
        editor.expect("꺠", "꺠")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("ㄲ", "ㄲ")
        screen.touchKey("backspace")
        editor.expect("")
    }

    @Test
    fun screenModifierReleaseCannotEndARealCtrlOrAltHold() {
        SettingsManager.setNavModeCtrlHoldEnabled(app, true)
        touch("rk")
        press(KeyEvent.KEYCODE_CTRL_LEFT, hold = true) {
            screen.touchKey("ctrl")
            assertTrue(modifiers.ctrlPhysicallyPressed)
            touch("c")
            assertFalse(modifiers.ctrlOneShot)
            press(KeyEvent.KEYCODE_A)
        }
        editor.expect("가")
        assertEquals(listOf(android.R.id.copy, android.R.id.selectAll), editor.menuActions)
        assertFalse(modifiers.ctrlPhysicallyPressed)
        press(KeyEvent.KEYCODE_ALT_LEFT, hold = true) {
            screen.touchKey("alt")
            assertTrue(modifiers.altPhysicallyPressed)
            touch("r")
            press(KeyEvent.KEYCODE_P)
        }
        assertFalse(modifiers.altPhysicallyPressed)
        type("s")
        touch("k")
        editor.expect("가3@나", "나")
    }

    @Test
    fun heldTouchPreviewDoesNotArmTheNextHardwareKey() {
        touch("rhk")
        screen.touchKey("ctrl", 400L)
        assertFalse(modifiers.ctrlOneShot)
        screen.touchKey("alt", 400L)
        assertFalse(modifiers.altOneShot)
        type("s")
        editor.expect("관", "관")
    }

    @Test
    fun heldShiftStillAppliesAfterTouchConsumesOneShotAndHardwareOmitsMeta() {
        press(KeyEvent.KEYCODE_SHIFT_LEFT, hold = true) {
            touch("r")
            assertFalse(modifiers.shiftOneShot)
            type("kr")
        }
        touch("k")
        type("rk")
        editor.expect("까까가", "가")
    }

    @Test
    fun screenCursorGestureEndsReopenedWordAndLateModifiedTapCannotReachNewField() {
        touch("rksk")
        repeat(2) { press(KeyEvent.KEYCODE_DEL) }
        editor.expect("가", "가")
        val old = requireNotNull(screen.listener)
        old.onCursorMove(-1)
        assertEquals(0, editor.caret)
        old.onCursorMove(1)
        assertEquals(1, editor.caret)
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("")
        assertEquals(1, editor.ordinaryDeletes)

        start()
        show()
        type("rk")
        screen.touchKey("ctrl")
        assertTrue(old.onKeyStroke(KeyEvent.KEYCODE_V, "ㅍ"))
        assertTrue(editor.menuActions.isEmpty())
        assertTrue(modifiers.ctrlOneShot)
        touch("c")
        assertEquals(listOf(android.R.id.copy), editor.menuActions)
        editor.expect("가")
    }

    @Test
    fun shortcutsKeepPhysicalPositionsAndNeverBecomeJamo() {
        start(PasteEditor())
        show()
        touch("rk")
        editor.expect("가", "가")
        screen.touchKey("ctrl")
        assertTrue(modifiers.ctrlOneShot)
        touch("v")
        editor.expect("가paste")
        assertEquals(6, editor.caret)
        assertEquals(listOf(android.R.id.paste), editor.menuActions)
        assertFalse(modifiers.ctrlOneShot)
        touch("sk")
        editor.expect("가paste나", "나")
        screen.touchKey("alt")
        touch("r")
        editor.expect("가paste나3")
        assertFalse(modifiers.altOneShot)
        assertEquals(listOf(android.R.id.paste), editor.menuActions)
    }

    @Test
    fun screenPasteReplacesOnlyTheSelectionAndRestartsAtTheInsertedText() {
        start(PasteEditor("앞선택뒤"))
        show()
        editor.setSelection(1, 3)
        service.onUpdateSelection(4, 4, 1, 3, -1, -1)
        screen.touchKey("ctrl")
        touch("v")
        editor.expect("앞paste뒤")
        assertEquals(listOf(android.R.id.paste), editor.menuActions)
        assertEquals(6, editor.caret)
        assertFalse(modifiers.ctrlOneShot)
        touch("sk")
        editor.expect("앞paste나뒤", "나")
        assertEquals(7, editor.caret)
    }

    @Test
    fun switchingLanguageOrKoreanStyleEndsTheSpanAndRestoresLiteralKeys() {
        touch("rk")
        switchTo(style("ko", "qwerty"))
        touch("rk")
        editor.expect("가rk")
        switchTo(englishQwerty())
        touch("rk")
        editor.expect("가rkrk")
        switchTo(style("en_US", layout))
        touch("rk")
        editor.expect("가rkrkㄱㅏ")
        switchTo(style("ko", layout))
        touch("rk")
        editor.expect("가rkrkㄱㅏ가", "가")
    }

    @Test
    fun manualQwertyScreenDoesNotInheritThePhysicalDubeolsikProfile() {
        SettingsManager.setKeyboardLayoutAutoByLocale(app, false)
        SettingsManager.setKeyboardLayout(app, "qwerty")
        switchTo(style("ko", layout))
        assertEquals("qwerty", screen.layoutName)
        type("rk")
        editor.expect("가", "가")
        touch("rk")
        editor.expect("가rk")
        assertEquals(layout, LayoutMappingRepository.bundledLayoutName)
    }

    @Test
    fun screenCanComposeWithPhysicalQwertyAndIgnoresItsAutomaticCapsLock() {
        cycleHardwareToQwerty()
        assertEquals("qwerty", LayoutMappingRepository.bundledLayoutName)
        assertEquals(layout, screen.bundledLayoutName)
        start(type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS)
        // A new editor resolves the current style again. Request the mixed plane explicitly.
        cycleHardwareToQwerty()
        show()
        assertTrue(modifiers.capsLockAutomatic)
        assertFalse(screen.shifted)
        touch("rk")
        editor.expect("가", "가")
        screen.touchKey("enter")
        editor.expect("가\n")
        assertTrue(modifiers.capsLockAutomatic)
        touch("Rk")
        editor.expect("가\n까", "까")
        start()
        cycleHardwareToQwerty()
        show()
        touch("rks")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("가", "가")
        type("s")
        editor.expect("가s")
    }

    @Test
    fun sameIdCustomScreenAndPhysicalMapBothReloadOnReconnection() {
        assertTrue(LayoutFileStore.saveLayout(app, layout, mapOf(
            KeyEvent.KEYCODE_R to LayoutMapping("ㄱ", "ㄲ"),
            KeyEvent.KEYCODE_K to LayoutMapping("ㅏ", "ㅏ"),
            KeyEvent.KEYCODE_S to LayoutMapping("ㅁ", "ㅁ")
        )))
        try {
            start()
            show()
            assertNull(LayoutMappingRepository.bundledLayoutName)
            assertNull(screen.bundledLayoutName)
            assertEquals("ㅁ", screen.accessibilitySnapshotForResourceName("plektra_key_s")?.label)
            type("rk")
            editor.expect("ㄱㅏ")
            touch("srk")
            editor.expect("ㄱㅏㅁㄱㅏ")
        } finally {
            LayoutFileStore.deleteLayout(app, layout)
        }
    }

    @Test
    fun invalidOverrideFallsBackToTheBundledSourceThatActuallyParsed() {
        val file = LayoutFileStore.getLayoutFile(app, layout)
        try {
            file.writeText("{}")
            start()
            show()
            assertEquals(layout, screen.bundledLayoutName)
            touch("rk")
            editor.expect("가", "가")
        } finally {
            LayoutFileStore.deleteLayout(app, layout)
        }
    }

    @Test
    fun cursorAndSelectionChangesEndOnlyTheOldSpan() {
        touch("gksrmf")
        editor.setSelection(0, 0)
        service.onUpdateSelection(2, 2, 0, 0, 1, 2)
        type("rk")
        editor.expect("가한글", "가")
        editor.setSelection(1, 3)
        service.onUpdateSelection(1, 1, 1, 3, 0, 1)
        screen.touchKey("backspace")
        editor.expect("가")
        assertEquals(1, editor.ordinaryDeletes)
        touch("sk")
        editor.expect("가나", "나")
    }

    @Test
    fun restartAndNewEditorRejectLateTouchesFromTheOldView() {
        touch("r")
        val old = requireNotNull(screen.listener)
        start(editor, restarting = true)
        service.onStartInputView(service.currentInputEditorInfo, true)
        old.onBackspace()
        touch("k")
        editor.expect("ㄱㅏ", "ㅏ")
        old.onCursorMove(-1)
        editor.expect("ㄱㅏ", "ㅏ")
        val first = editor
        service.onFinishInput()
        start()
        show()
        type("gk")
        assertTrue(old.onKeyStroke(KeyEvent.KEYCODE_S, "ㄴ"))
        first.expect("ㄱㅏ")
        editor.expect("하", "하")
    }

    @Test
    fun surfaceRebindKeepsTheSyllableButARealWindowHideFinishesIt() {
        touch("gk")
        val visibility = field("keyboardVisibilityController").get(service) as KeyboardVisibilityController
        SettingsManager.setExperimentalCandidatesViewEnabled(app, true)
        SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_HARDWARE)
        visibility.onKeyboardSurfaceChanged(ensureInputViewShown = false)
        assertTrue(visibility.isRebindingCurrentEditor())
        service.onFinishInputView(false)
        service.onWindowHidden()
        editor.expect("하", "하")
        type("s")
        editor.expect("한", "한")
        SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL)
        show()
        service.onWindowHidden()
        editor.expect("한")
        show()
        touch("k")
        editor.expect("한ㅏ", "ㅏ")
    }

    @Test
    fun passwordRawLiteralAndTrainingDoNotStartComposition() {
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) {
            start(type = InputType.TYPE_CLASS_TEXT or variation)
            show()
            touch("rk")
            editor.expect("ㄱㅏ")
            assertFalse(TouchTraceHub.editorAllowsTrace)
        }
        SettingsManager.setRawModeApp(app, "plektra.hangul.test", true)
        start()
        show()
        touch("rk")
        editor.expect("ㄱㅏ")
        SettingsManager.setRawModeApp(app, "plektra.hangul.test", false)
        start(options = InputContextState.LITERAL_ENTRY_IME_OPTION)
        show()
        touch("rk")
        editor.expect("ㄱㅏ")
        start()
        show()
        TouchTraceHub.editorAllowsTrace = true
        try {
            touch("rk")
            editor.expect("ㄱㅏ")
        } finally {
            TouchTraceHub.editorAllowsTrace = false
        }
    }

    @Test
    fun rejectedWriteAfterMutationIsNotRetriedAndHardwareSharesTheFallback() {
        var writes = 0
        start(object : HangulTestEditor() {
            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                writes++
                super.setComposingText(text, newCursorPosition)
                return false
            }
        })
        show()
        touch("rk")
        type("s")
        editor.expect("ㄱㅏㄴ")
        assertEquals(1, writes)
    }

    @Test
    fun touchAndBoundaryDoNotSubmitKoreanTextToDiagnosticsOrPersonalization() {
        SettingsManager.setSuggestionsPersonalizationEnabled(app, true)
        cycleHardwareToQwerty()
        DebugCaptureStore.begin()
        touch("gksrmf")
        screen.touchKey("space")
        editor.expect("한글 ")
        assertFalse(DebugCaptureStore.autoCorrectionsSnapshot().any {
            it.before.containsHangul() || it.after?.containsHangul() == true
        })
        assertFalse(DebugCaptureStore.suggestionsSnapshot().any { snapshot ->
            snapshot.entries.any { it.candidate.containsHangul() }
        })
        val settings = service.javaClass.getDeclaredMethod("getSuggestionSettings")
            .apply { isAccessible = true }.invoke(service) as SuggestionSettings
        assertFalse(settings.personalizationEnabled)
    }
}
