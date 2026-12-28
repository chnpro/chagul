package rocks.pkb.plektra.inputmethod

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.core.ModifierStateController
import rocks.pkb.plektra.inputmethod.aospkeyboard.AospKeyboardView

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HangulMessengerEnterTest : HangulInputFixture() {
    private companion object {
        const val KAKAO = "com.kakao.talk"
        const val SIGNAL = "org.thoughtcrime.securesms"
        // Numeric EditorInfo profiles observed on Titan 2 Elite, with actionId = 0.
        const val CHAT_TEXT = 0x22c001
        const val SEND = 0x1a000004
        const val NO_ENTER_ACTION = 0x5a000005
    }

    private class ChatEditor : HangulTestEditor() {
        val enterEvents = mutableListOf<Pair<Int, Int>>()
        var newlines = 0
        var reject = false

        override fun performEditorAction(actionCode: Int): Boolean {
            assertEquals(-1, spanStart)
            super.performEditorAction(actionCode)
            return !reject
        }

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode != KeyEvent.KEYCODE_ENTER) return super.sendKeyEvent(event)
            assertEquals(-1, spanStart)
            enterEvents += event.action to event.metaState
            // Do not assume that the app treats an Enter key as a literal newline.
            return true
        }

        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
            if (text?.toString() == "\n") {
                assertEquals(-1, spanStart)
                newlines++
                if (reject) return false
            }
            return super.commitText(text, newCursorPosition)
        }

        fun expectOnlyNewline() {
            assertEquals(emptyList<Int>(), actions)
            expect("가\n")
            assertEquals(1, newlines)
            assertTrue(enterEvents.isEmpty())
        }
    }

    private lateinit var screen: AospKeyboardView

    @Before
    fun showKeyboard() {
        SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL)
        service.setInputView(service.onCreateInputView())
    }

    private fun chat(pkg: String = KAKAO, options: Int = SEND, inputType: Int = CHAT_TEXT): ChatEditor {
        val target = ChatEditor()
        start(target, inputType, options)
        val info = requireNotNull(service.currentInputEditorInfo)
        info.packageName = pkg
        service.onStartInput(info, false)
        service.onWindowShown()
        screen = (field("candidatesBarController").get(service) as CandidatesBarController).letterView()
        type("rk")
        target.expect("가", "가")
        return target
    }

    private fun overrideKakao(strategy: String) {
        SettingsManager.setAppEnterBehaviorOverrides(app, listOf(
            SettingsManager.AppEnterBehaviorOverride(
                KAKAO, SettingsManager.ENTER_BEHAVIOR_ENTER_SEND_SHIFT_NEWLINE, strategy
            )
        ))
    }

    @Test
    fun kakaoShiftEnterWithAdvertisedSend() {
        val target = chat()
        press(KeyEvent.KEYCODE_ENTER, KeyEvent.META_SHIFT_ON)
        target.expectOnlyNewline()
    }

    @Test
    fun kakaoDefaultAcceptsHeldShiftAndOneShotFromEitherKeyboard() {
        for (touch in listOf(false, true)) {
            val held = chat()
            press(KeyEvent.KEYCODE_SHIFT_LEFT) {
                if (touch) screen.touchKey("enter") else press(KeyEvent.KEYCODE_ENTER, KeyEvent.META_SHIFT_ON)
            }
            held.expectOnlyNewline()

            val oneShot = chat()
            if (touch) press(KeyEvent.KEYCODE_SHIFT_LEFT) else screen.touchKey("shift")
            if (touch) screen.touchKey("enter") else press(KeyEvent.KEYCODE_ENTER)
            oneShot.expectOnlyNewline()
            type("sk")
            if (touch) screen.touchKey("enter") else press(KeyEvent.KEYCODE_ENTER)
            oneShot.expect("가\n나")
            assertEquals(listOf(EditorInfo.IME_ACTION_SEND), oneShot.actions)
            assertTrue(oneShot.enterEvents.isEmpty())
        }
    }

    @Test
    fun automaticShiftAndRepeatedEnterPerformTheAdvertisedActionOnce() {
        val target = chat()
        val modifiers = field("modifierStateController").get(service) as ModifierStateController
        assertTrue(modifiers.requestShiftOneShotFromAutoCap())
        press(KeyEvent.KEYCODE_ENTER) {
            val repeat = KeyEvent(time, time + 500L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 1)
            assertTrue(service.onKeyDown(repeat.keyCode, repeat))
        }
        target.expect("가")
        assertEquals(listOf(EditorInfo.IME_ACTION_SEND), target.actions)
        assertTrue(target.enterEvents.isEmpty())
    }

    @Test
    fun rejectedNewlineNeverFallsThroughToSendAndRejectedSendNeverRetries() {
        val target = chat()
        target.reject = true
        screen.touchKey("shift")
        screen.touchKey("enter")
        target.expect("가")
        assertEquals(1, target.newlines)
        assertTrue(target.actions.isEmpty())
        assertTrue(target.enterEvents.isEmpty())
        screen.touchKey("enter")
        assertEquals(listOf(EditorInfo.IME_ACTION_SEND), target.actions)
        assertEquals(1, target.newlines)
        assertTrue(target.enterEvents.isEmpty())
    }

    @Test
    fun kakaoSearchCustomActionAndSingleLineKeepTheirEditorActions() {
        val search = chat(options = EditorInfo.IME_ACTION_SEARCH)
        press(KeyEvent.KEYCODE_ENTER, KeyEvent.META_SHIFT_ON)
        assertEquals(listOf(EditorInfo.IME_ACTION_SEARCH), search.actions)
        val custom = chat()
        requireNotNull(service.currentInputEditorInfo).apply {
            actionLabel = "Custom"
            actionId = 42
        }
        press(KeyEvent.KEYCODE_ENTER, KeyEvent.META_SHIFT_ON)
        assertEquals(listOf(42), custom.actions)
        val single = chat(inputType = InputType.TYPE_CLASS_TEXT)
        press(KeyEvent.KEYCODE_ENTER, KeyEvent.META_SHIFT_ON)
        assertEquals(listOf(EditorInfo.IME_ACTION_SEND), single.actions)
    }

    @Test
    fun appDefaultAndDisabledRulesLeaveTheAdvertisedEditorActionAlone() {
        fun verifyNativeAction() {
            val target = chat()
            press(KeyEvent.KEYCODE_ENTER, KeyEvent.META_SHIFT_ON)
            target.expect("가")
            assertEquals(listOf(EditorInfo.IME_ACTION_SEND), target.actions)
        }
        SettingsManager.setAppEnterBehaviorPreset(app, SettingsManager.ENTER_BEHAVIOR_PRESET_APP_DEFAULT)
        verifyNativeAction()
        SettingsManager.setAppEnterBehaviorPreset(app, SettingsManager.ENTER_BEHAVIOR_PRESET_ENTER_SEND_SHIFT_NEWLINE)
        SettingsManager.setAppEnterBehaviorOverride(app, KAKAO, SettingsManager.ENTER_BEHAVIOR_APP_DEFAULT)
        verifyNativeAction()
        overrideKakao(SettingsManager.ENTER_SEND_STRATEGY_EDITOR_ACTION)
        SettingsManager.setAppEnterBehaviorEnabled(app, false)
        verifyNativeAction()
    }

    @Test
    fun explicitRuleSplitsShiftAndSendAcrossPhysicalAndSoftwareKeys() {
        SettingsManager.setAppEnterBehaviorPreset(app, SettingsManager.ENTER_BEHAVIOR_PRESET_APP_DEFAULT)
        overrideKakao(SettingsManager.ENTER_SEND_STRATEGY_EDITOR_ACTION)
        for (touch in listOf(false, true)) {
            val target = chat()
            if (touch) press(KeyEvent.KEYCODE_SHIFT_LEFT) else screen.touchKey("shift")
            if (touch) screen.touchKey("enter") else press(KeyEvent.KEYCODE_ENTER)
            target.expectOnlyNewline()
            type("sk")
            if (touch) screen.touchKey("enter") else press(KeyEvent.KEYCODE_ENTER)
            target.expect("가\n나")
            assertEquals(listOf(EditorInfo.IME_ACTION_SEND), target.actions)
            assertTrue(target.enterEvents.isEmpty())
        }
    }

    @Test
    fun explicitPlainEnterSendsOneUnmodifiedPairAndHeldShiftCommitsText() {
        overrideKakao(SettingsManager.ENTER_SEND_STRATEGY_PLAIN_ENTER)
        for (options in listOf(SEND, NO_ENTER_ACTION)) {
            val target = chat(options = options)
            press(KeyEvent.KEYCODE_SHIFT_LEFT) { screen.touchKey("enter") }
            target.expectOnlyNewline()
            press(KeyEvent.KEYCODE_ENTER)
            target.expect("가\n")
            assertTrue(target.actions.isEmpty())
            assertEquals(listOf(KeyEvent.ACTION_DOWN to 0, KeyEvent.ACTION_UP to 0), target.enterEvents)
        }
    }

    @Test
    fun repeatedPhysicalEnterAfterOneShotNewlineCannotDispatchSend() {
        overrideKakao(SettingsManager.ENTER_SEND_STRATEGY_EDITOR_ACTION)
        val target = chat()
        screen.touchKey("shift")
        press(KeyEvent.KEYCODE_ENTER) {
            val repeat = KeyEvent(time, time + 500L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 1)
            assertTrue(service.onKeyDown(repeat.keyCode, repeat))
        }
        target.expectOnlyNewline()
    }

    @Test
    fun disabledActionLeavesNativeEnterAndShiftMetadataToKakao() {
        for (touch in listOf(false, true)) {
            val target = chat(options = NO_ENTER_ACTION)
            if (touch) screen.touchKey("enter") else press(KeyEvent.KEYCODE_ENTER)
            target.expect("가")
            assertTrue(target.actions.isEmpty())
            assertEquals(1, target.enterEvents.count { it.first == KeyEvent.ACTION_DOWN && it.second == 0 })
            val shifted = chat(options = NO_ENTER_ACTION)
            if (touch) {
                screen.touchKey("shift")
                screen.touchKey("enter")
            } else {
                press(KeyEvent.KEYCODE_ENTER, KeyEvent.META_SHIFT_ON)
            }
            shifted.expect("가")
            assertTrue(shifted.actions.isEmpty())
            assertEquals(1, shifted.enterEvents.count {
                it.first == KeyEvent.ACTION_DOWN && it.second and KeyEvent.META_SHIFT_ON != 0
            })
        }
    }

    @Test
    fun signalKeepsDefaultShiftNewlineAndMemoKeepsNativeEnter() {
        val signal = chat(SIGNAL, EditorInfo.IME_ACTION_SEND)
        press(KeyEvent.KEYCODE_SHIFT_LEFT) {
            press(KeyEvent.KEYCODE_ENTER, KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON)
        }
        signal.expectOnlyNewline()
        screen.touchKey("enter")
        assertEquals(listOf(EditorInfo.IME_ACTION_SEND), signal.actions)
        val memo = chat("test.memo", EditorInfo.IME_ACTION_NONE,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        screen.touchKey("enter")
        memo.expectOnlyNewline()
    }

    @Test fun rejectedSingleLineActionNeverFallsThroughAndFreshPressStillWorks() {
        val target = chat("test.search", EditorInfo.IME_ACTION_SEARCH, InputType.TYPE_CLASS_TEXT)
        target.reject = true
        repeat(2) {
            press(KeyEvent.KEYCODE_ENTER) {
                val duplicate = KeyEvent(time, time + 1, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 0)
                assertTrue(service.onKeyDown(duplicate.keyCode, duplicate))
                val held = KeyEvent(time, time + 3, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 1)
                assertTrue(service.onKeyDown(held.keyCode, held))
            }
        }
        target.expect("가")
        assertEquals(listOf(EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_SEARCH), target.actions)
        assertTrue(target.enterEvents.isEmpty())
        assertEquals(0, target.newlines)
    }

    @Test fun oldEnterReleaseAndRepeatCannotSendToNewField() {
        val old = chat()
        val key = KeyEvent.KEYCODE_ENTER
        time += 100
        val down = KeyEvent(time, time, KeyEvent.ACTION_DOWN, key, 0)
        service.onKeyDown(key, down)
        val fresh = chat()
        assertTrue(service.onKeyDown(key, KeyEvent(down.downTime, time + 10, KeyEvent.ACTION_DOWN, key, 1)))
        assertTrue(service.onKeyUp(key, KeyEvent.changeAction(down, KeyEvent.ACTION_UP)))
        assertEquals(listOf(EditorInfo.IME_ACTION_SEND), old.actions)
        assertTrue(fresh.actions.isEmpty())
        fresh.expect("가", "가")
        press(key)
        assertEquals(listOf(EditorInfo.IME_ACTION_SEND), fresh.actions)
    }

    @Test fun explicitNewlineModeRetainsOrdinaryRepeats() {
        SettingsManager.setAppEnterBehaviorOverride(app, "test.note", SettingsManager.ENTER_BEHAVIOR_ENTER_NEWLINE)
        val target = chat("test.note", EditorInfo.IME_ACTION_NONE)
        press(KeyEvent.KEYCODE_ENTER) {
            val repeat = KeyEvent(time, time + 5, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 1)
            assertTrue(service.onKeyDown(repeat.keyCode, repeat))
        }
        target.expect("가\n\n")
        assertEquals(2, target.newlines)
        assertTrue(target.actions.isEmpty())
    }
}
