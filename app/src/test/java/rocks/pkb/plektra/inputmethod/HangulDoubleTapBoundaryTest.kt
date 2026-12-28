package rocks.pkb.plektra.inputmethod

import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnectionWrapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.core.InputContextState
import rocks.pkb.plektra.core.NavModeController
import rocks.pkb.plektra.data.layout.LayoutFileStore
import rocks.pkb.plektra.data.layout.LayoutMappingRepository
import rocks.pkb.plektra.inputmethod.aospkeyboard.TouchTraceHub

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HangulDoubleTapBoundaryTest : HangulTapFixture() {
    private val bar get() = field("candidatesBarController").get(service) as CandidatesBarController

    private fun showScreen() {
        SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL)
        start()
        service.setInputView(service.onCreateInputView())
        service.onWindowShown()
    }

    @Test fun screenAndHardwareNeverPairButStillComposeAndDeleteTogether() {
        showScreen()
        val screen = bar.letterView()
        screen.touchKey("r")
        screen.touchKey("r")
        keys("r")
        screen.touchKey("r")
        editor.expect("ㄱㄱㄱㄱ", "ㄱ")
        keys("rr")
        screen.touchKey("k")
        editor.expect("ㄱㄱㄱㄱ까", "까")
        screen.touchKey("backspace")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("ㄱㄱㄱㄱ", "ㄱ")
    }

    @Test fun screenShiftIsConsumedOnceAndAHardwareTapBreaksTheShiftSequence() {
        showScreen()
        val screen = bar.letterView()
        keys("r")
        screen.touchKey("shift")
        keys("rr")
        editor.expect("ㄱㄲㄱ", "ㄱ")
        screen.touchKey("k")
        editor.expect("ㄱㄲ가", "가")
    }

    @Test fun hardwareShiftAndModifierChordsCannotStartAPair() {
        press(KeyEvent.KEYCODE_SHIFT_LEFT)
        keys("rr")
        editor.expect("ㄲㄱ", "ㄱ")
        for (mask in listOf(KeyEvent.META_SHIFT_ON, KeyEvent.META_ALT_ON, KeyEvent.META_CTRL_ON,
            KeyEvent.META_META_ON, KeyEvent.META_FUNCTION_ON, KeyEvent.META_SYM_ON, KeyEvent.META_CAPS_LOCK_ON)) {
            assertNull(HangulInputPolicy.doubleTapOutput(r, hardwareEdge(r, 1000, meta = mask), "ㄱ"))
        }
    }

    @Test fun syntheticAndVirtualEventsCannotStandInForHardware() {
        for (event in listOf(hardwareEdge(r, 1000, flags = KeyEvent.FLAG_SOFT_KEYBOARD),
            hardwareEdge(r, 1000, flags = KeyEvent.FLAG_FALLBACK),
            hardwareEdge(r, 1000, device = -1))) {
            assertNull(HangulInputPolicy.doubleTapOutput(r, event, "ㄱ"))
        }
        keys("r")
        service.dispatchClicksAccessibilityKeyEvent(hardwareEdge(r, time + 40))
        service.dispatchClicksAccessibilityKeyEvent(hardwareEdge(r, time + 40, time + 60, KeyEvent.ACTION_UP))
        keys("r")
        editor.expect("ㄱㄱㄱ", "ㄱ")
    }

    @Test fun restartingTheSameConnectionAndSwitchingFieldsBothDiscardTheCandidate() {
        keys("r")
        start(editor, restarting = true)
        keys("r")
        editor.expect("ㄱㄱ", "ㄱ")
        val previous = editor
        start()
        keys("r")
        editor.expect("ㄱ", "ㄱ")
        assertEquals("ㄱㄱ", previous.text)
    }

    @Test fun switchingStylesAndReturningToKoreanStartsFresh() {
        keys("r")
        switchTo(englishQwerty())
        keys("rr")
        editor.expect("ㄱrr")
        switchTo(style("ko_KR", layout))
        keys("r")
        switchTo(englishQwerty())
        switchTo(style("ko_KR", layout))
        keys("r")
        editor.expect("ㄱrrㄱㄱ", "ㄱ")
    }

    @Test fun sameIdCustomMapCannotOptIntoTheBundledFeature() {
        val json = """{"mappings":{"KEYCODE_R":{"lowercase":"ㄱ","uppercase":"ㄲ"},
            "KEYCODE_K":{"lowercase":"ㅏ","uppercase":"ㅏ"}}}"""
        assertTrue(LayoutFileStore.saveLayoutFromJson(app, layout, json) is LayoutFileStore.LayoutImportResult.Success)
        try {
            switchTo(style("ko", layout))
            assertNull(LayoutMappingRepository.bundledLayoutName)
            keys("rrk")
            editor.expect("ㄱㄱㅏ")
        } finally {
            LayoutFileStore.deleteLayout(app, layout)
        }
    }

    @Test fun spaceEnterDeleteAndPasteEndTheTapSequence() {
        keys("r")
        press(KeyEvent.KEYCODE_SPACE)
        keys("r")
        editor.expect("ㄱ ㄱ", "ㄱ")
        start(type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        keys("r")
        press(KeyEvent.KEYCODE_ENTER)
        keys("r")
        editor.expect("ㄱ\nㄱ", "ㄱ")
        press(KeyEvent.KEYCODE_DEL)
        keys("r")
        editor.expect("ㄱ\nㄱ", "ㄱ")
        press(KeyEvent.KEYCODE_V, KeyEvent.META_CTRL_ON)
        keys("r")
        editor.expect("ㄱ\nㄱpasteㄱ", "ㄱ")
    }

    @Test fun enterActionDoesNotReuseTheTapEvenWithoutACaretChange() {
        start(action = EditorInfo.IME_ACTION_SEND)
        keys("r")
        press(KeyEvent.KEYCODE_ENTER)
        keys("r")
        assertEquals(listOf(EditorInfo.IME_ACTION_SEND), editor.actions)
        editor.expect("ㄱㄱ", "ㄱ")
    }

    @Test fun undoAndRedoBreakTheSequenceEvenIfTheAppDoesNothing() {
        val taps = field("hangulTaps").get(service) as HangulDoubleTapController
        val commands = mutableListOf<Pair<Int, Int>>()
        start(object : HangulTestEditor() {
            override fun sendKeyEvent(event: KeyEvent): Boolean {
                if (!event.isCtrlPressed || event.keyCode !in listOf(KeyEvent.KEYCODE_Z, KeyEvent.KEYCODE_Y)) {
                    return super.sendKeyEvent(event)
                }
                assertEquals(-1, spanStart)
                assertEquals(-1, spanEnd)
                commands += event.keyCode to event.action
                return true // Consume the shortcut without editing the document.
            }
        })
        keys("r")
        assertTrue(taps.tracking)
        bar.onUndoRequested!!.invoke()
        assertFalse(taps.tracking)
        editor.expect("ㄱ")
        keys("r")
        assertTrue(taps.tracking)
        bar.onRedoRequested!!.invoke()
        assertFalse(taps.tracking)
        editor.expect("ㄱㄱ")
        assertEquals(listOf(
            KeyEvent.KEYCODE_Z to KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_Z to KeyEvent.ACTION_UP,
            KeyEvent.KEYCODE_Y to KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_Y to KeyEvent.ACTION_UP
        ), commands)
        keys("r")
        editor.expect("ㄱㄱㄱ", "ㄱ")
        assertEquals(3, editor.caret)
    }

    @Test fun matchedSelectionReportsAreNotEditsButActualMovementIs() {
        keys("r")
        service.onUpdateSelection(0, 0, 1, 1, 0, 1)
        keys("r")
        editor.expect("ㄲ", "ㄲ")
        start()
        keys("r")
        editor.setSelection(0, 0)
        service.onUpdateSelection(1, 1, 0, 0, -1, -1)
        editor.setSelection(1, 1)
        keys("r")
        editor.expect("ㄱㄱ", "ㄱ")
    }

    @Test fun settingChangesDropOnlyThePendingTap() {
        keys("dkr")
        SettingsManager.setHangulDoubleTapIntervalMs(app, 300)
        keys("rk")
        editor.expect("악가", "가")
        keys("r")
        SettingsManager.setHangulDoubleTapEnabled(app, false)
        SettingsManager.setHangulDoubleTapEnabled(app, true)
        keys("rk")
        editor.expect("악각가", "가")
    }

    @Test fun navEntryAndExitDropThePendingTap() {
        SettingsManager.setNavModeEnabled(app, true)
        val nav = field("navModeController").get(service) as NavModeController
        keys("r")
        nav.enterNavMode()
        assertTrue(nav.isNavModeActive())
        nav.exitNavMode()
        keys("r")
        editor.expect("ㄱㄱ", "ㄱ")
    }

    @Test fun cancelledTrackpadMotionBreaksOnlyThePair() {
        keys("dkr")
        val handler = service.javaClass.getDeclaredMethod("processNativeTrackpadMotion",
            MotionEvent::class.java, String::class.java).apply { isAccessible = true }
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL)) {
            val motion = MotionEvent.obtain(time, time, action, 900f, 800f, 0)
            try {
                handler.invoke(service, motion, "test")
            } finally {
                motion.recycle()
            }
        }
        keys("rk")
        editor.expect("악가", "가")
    }

    @Test fun internalRebindBreaksOnlyThePairWhileRealHideEndsTheWord() {
        showScreen()
        keys("dkr")
        val visibility = field("keyboardVisibilityController").get(service) as KeyboardVisibilityController
        SettingsManager.setExperimentalCandidatesViewEnabled(app, true)
        SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_HARDWARE)
        visibility.onKeyboardSurfaceChanged(ensureInputViewShown = false)
        assertTrue(visibility.isRebindingCurrentEditor())
        service.onFinishInputView(false)
        service.onWindowHidden()
        keys("rk")
        editor.expect("악가", "가")
        SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL)
        service.onWindowShown()
        keys("r")
        service.onWindowHidden()
        editor.expect("악각")
        service.onWindowShown()
        keys("r")
        editor.expect("악각ㄱ", "ㄱ")
    }

    @Test fun passwordRawLiteralAndTrainingFieldsDoNotConvert() {
        SettingsManager.setRawModeApp(app, "plektra.hangul.test", true)
        start()
        keys("rrk")
        editor.expect("ㄱㄱㅏ")
        SettingsManager.setRawModeApp(app, "plektra.hangul.test", false)
        start(options = InputContextState.LITERAL_ENTRY_IME_OPTION)
        keys("rrk")
        editor.expect("ㄱㄱㅏ")
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)) {
            start(type = InputType.TYPE_CLASS_TEXT or variation)
            keys("rrk")
            editor.expect("ㄱㄱㅏ")
        }
        start()
        TouchTraceHub.editorAllowsTrace = true
        try {
            keys("rrk")
            editor.expect("ㄱㄱㅏ")
        } finally {
            TouchTraceHub.editorAllowsTrace = false
        }
    }

    @Test fun editorFailureCannotFallThroughToASecondOrdinaryCommit() {
        val target = editor
        val remote = object : InputConnectionWrapper(target, false) {
            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                super.setComposingText(text, newCursorPosition)
                return text != "ㄲ"
            }
        }
        start(target, connection = remote)
        keys("rr")
        target.expect("ㄲ")
        assertEquals(0, target.ordinaryDeletes)
    }

    @Test fun neitherRawKeysNorConvertedTextReachDiagnostics() {
        var edges = 0
        val listener: (KeyboardEventTracker.KeyEventInfo) -> Unit = { edges++ }
        KeyboardEventTracker.addListener(listener)
        DebugCaptureStore.begin()
        try {
            SettingsManager.setSuggestionsPersonalizationEnabled(app, true)
            keys("dkqqk")
            press(KeyEvent.KEYCODE_SPACE)
            editor.expect("아빠 ")
            assertEquals(0, edges)
            assertFalse(DebugCaptureStore.autoCorrectionsSnapshot().any { it.before.contains("아빠") })
            val settings = service.javaClass.getDeclaredMethod("getSuggestionSettings")
                .apply { isAccessible = true }.invoke(service) as rocks.pkb.plektra.core.suggestions.SuggestionSettings
            assertFalse(settings.personalizationEnabled)
        } finally {
            KeyboardEventTracker.removeListener(listener)
        }
    }
}
