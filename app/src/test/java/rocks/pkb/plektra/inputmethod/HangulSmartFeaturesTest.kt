package rocks.pkb.plektra.inputmethod

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class HangulSmartFeaturesTest : HangulInputFixture() {
    private val bar get() = field("candidatesBarController").get(service) as CandidatesBarController
    private lateinit var screen: AospKeyboardView
    private val multiline = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE

    @Before
    fun showKeyboard() {
        SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL)
        SettingsManager.setAutoCapitalizeFirstLetter(app, true)
        SettingsManager.setAutoCapitalizeAfterPeriod(app, true)
        SettingsManager.setDoubleSpaceToPeriod(app, true)
        service.setInputView(service.onCreateInputView())
        focus()
    }

    private fun focus(
        target: HangulTestEditor = HangulTestEditor(),
        action: Int = EditorInfo.IME_ACTION_NONE,
        type: Int = multiline
    ) {
        start(target, type, action)
        service.onWindowShown()
        screen = bar.letterView()
    }

    private fun enter(touch: Boolean) {
        if (touch) screen.touchKey("enter") else press(KeyEvent.KEYCODE_ENTER)
    }

    @Test
    fun automaticShiftNeverSelectsDoubleConsonantsButManualShiftStillDoes() {
        for (flag in listOf(InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS, InputType.TYPE_TEXT_FLAG_CAP_WORDS,
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)) {
            focus(type = multiline or flag)
            assertFalse(screen.shifted)
            screen.touchKey("r")
            type("k")
            press(KeyEvent.KEYCODE_SPACE)
            screen.touchKey("space")
            editor.expect("가. ")
            type("rk")
            screen.touchKey("enter")
            screen.touchKey("shift")
            type("rk")
            editor.expect("가. 가\n까", "까")
        }
        switchTo(englishQwerty())
        focus(type = multiline or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS)
        type("r")
        editor.expect("R")
        assertTrue(SettingsManager.getAutoCapitalizeAfterPeriod(app))
    }

    @Test
    fun deletingAnInterveningJamoDoesNotTurnTwoSeparateSpacesIntoAPeriod() {
        type("rksk")
        screen.touchKey("space")
        type("r")
        screen.touchKey("backspace")
        press(KeyEvent.KEYCODE_SPACE)
        editor.expect("가나  ")
        repeat(3) { screen.touchKey("backspace") }
        editor.expect("가")
        SettingsManager.setDoubleSpaceToPeriod(app, false)
        focus()
        type("rk")
        press(KeyEvent.KEYCODE_SPACE)
        screen.touchKey("space")
        editor.expect("가  ")
    }

    @Test
    fun deferredSpaceAndSmartAltFinishTheWordOnlyOnce() {
        SettingsManager.setSpaceAfterPunctuation(app, ".,")
        SettingsManager.setSmartAltOffAfterOpening(app, true)
        type("rksk")
        screen.touchKey("period")
        editor.expect("가나.")
        screen.touchKey("r")
        type("k")
        editor.expect("가나. 가", "가")
        val alt = field("alternateCharacterManager").get(service) as AlternateCharacterManager
        alt.addAltKeyMapping(KeyEvent.KEYCODE_J, ",")
        alt.addAltKeyMapping(KeyEvent.KEYCODE_K, "\"")
        press(KeyEvent.KEYCODE_J, KeyEvent.META_ALT_ON)
        val modifiers = field("modifierStateController").get(service) as ModifierStateController
        modifiers.altLatchActive = true
        press(KeyEvent.KEYCODE_K)
        assertFalse(modifiers.altLatchActive)
        type("sk")
        editor.expect("가나. 가, \"나", "나")
        repeat(3) { screen.touchKey("backspace") }
        editor.expect("가나. 가, ")
    }

    private class CommandEditor(private val acceptAction: Boolean = true) : HangulTestEditor() {
        val shortcuts = mutableListOf<Int>()
        var enterEvents = 0

        override fun performEditorAction(actionCode: Int): Boolean {
            assertEquals(-1, spanStart)
            super.performEditorAction(actionCode)
            return acceptAction
        }

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.isCtrlPressed && event.keyCode in listOf(KeyEvent.KEYCODE_Z, KeyEvent.KEYCODE_Y)) {
                assertEquals(-1, spanStart)
                if (event.action == KeyEvent.ACTION_DOWN) shortcuts += event.keyCode
                return true
            }
            if (event.keyCode == KeyEvent.KEYCODE_ENTER) {
                enterEvents++
                assertEquals(-1, spanStart)
            }
            return super.sendKeyEvent(event)
        }
    }

    @Test
    fun undoAndRedoEndJamoHistoryBeforeDispatchEvenWhenTheEditorDoesNothing() {
        val target = CommandEditor()
        focus(target)
        type("rksk")
        bar.onUndoRequested!!.invoke()
        editor.expect("가나")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("가")
        screen.touchKey("s")
        type("k")
        bar.onRedoRequested!!.invoke()
        editor.expect("가나")
        assertEquals(listOf(KeyEvent.KEYCODE_Z, KeyEvent.KEYCODE_Y), target.shortcuts)
    }

    @Test
    fun bothEnterKeysFinishBeforeEachAdvertisedActionWithoutReopeningThePreviousWord() {
        for (touch in listOf(false, true)) {
            for (action in listOf(EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_SEND,
                EditorInfo.IME_ACTION_DONE, EditorInfo.IME_ACTION_NEXT, EditorInfo.IME_ACTION_GO,
                EditorInfo.IME_ACTION_PREVIOUS, 42)) {
                focus(CommandEditor(), if (action == 42) EditorInfo.IME_ACTION_NONE else action)
                if (action == 42) requireNotNull(service.currentInputEditorInfo).apply {
                    actionLabel = "Custom"
                    actionId = action
                }
                type("rks")
                screen.touchKey("k")
                enter(touch)
                assertEquals(listOf(action), editor.actions)
                editor.expect("가나")
                press(KeyEvent.KEYCODE_DEL)
                editor.expect("가")
                assertEquals(1, editor.ordinaryDeletes)
            }
        }
    }

    @Test
    fun nativeEnterAndDisabledActionsDoNotAcquireAnImplicitSend() {
        for (pkg in listOf("com.kakao.talk", "org.thoughtcrime.securesms")) {
            for (touch in listOf(false, true)) {
                focus(CommandEditor(), EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION)
                requireNotNull(service.currentInputEditorInfo).packageName = pkg
                type("gksrmf")
                enter(touch)
                editor.expect("한글\n")
                assertTrue(editor.actions.isEmpty())
            }
        }
    }

    @Test
    fun storedPresetAndNativeOverrideTakePriorityOverTheMessengerList() {
        val pkg = "org.thoughtcrime.securesms"
        fun enterInChat(touch: Boolean) {
            focus(CommandEditor())
            requireNotNull(service.currentInputEditorInfo).packageName = pkg
            type("rk")
            enter(touch)
        }
        enterInChat(true)
        editor.expect("가\n")
        assertTrue(editor.actions.isEmpty())
        SettingsManager.setAppEnterBehaviorPreset(app, SettingsManager.ENTER_BEHAVIOR_PRESET_ENTER_SEND_SHIFT_NEWLINE)
        enterInChat(false)
        editor.expect("가")
        assertEquals(listOf(EditorInfo.IME_ACTION_SEND), editor.actions)
        SettingsManager.setAppEnterBehaviorOverride(app, pkg, SettingsManager.ENTER_BEHAVIOR_APP_DEFAULT)
        enterInChat(true)
        editor.expect("가\n")
        assertTrue(editor.actions.isEmpty())
    }

    @Test
    fun explicitAppBehaviorAndManualShiftWorkAcrossBothSources() {
        val pkg = "plektra.hangul.test"
        SettingsManager.setAppEnterBehaviorOverride(app, pkg, SettingsManager.ENTER_BEHAVIOR_ENTER_SEND_SHIFT_NEWLINE)
        for (touch in listOf(false, true)) {
            focus(CommandEditor(), EditorInfo.IME_ACTION_SEND)
            type("rk")
            if (touch) press(KeyEvent.KEYCODE_SHIFT_LEFT) else screen.touchKey("shift")
            enter(touch)
            editor.expect("가\n")
            assertTrue(editor.actions.isEmpty())
            type("sk")
            enter(touch)
            editor.expect("가\n나")
            assertEquals(listOf(EditorInfo.IME_ACTION_SEND), editor.actions)
        }
        SettingsManager.setAppEnterBehaviorOverride(app, pkg, SettingsManager.ENTER_BEHAVIOR_ENTER_NEWLINE)
        focus(action = EditorInfo.IME_ACTION_SEND)
        type("rk")
        enter(true)
        editor.expect("가\n")
        assertTrue(editor.actions.isEmpty())
    }

    @Test
    fun rejectedActionFallsBackOnceAndExplicitSendNeverRetries() {
        for (touch in listOf(false, true)) {
            SettingsManager.setAppEnterBehaviorEnabled(app, false)
            focus(CommandEditor(false), EditorInfo.IME_ACTION_SEARCH)
            type("rk")
            enter(touch)
            // A false reply cannot prove the editor ignored the action. Never resend.
            editor.expect("가")
            assertEquals(0, (editor as CommandEditor).enterEvents)
            assertEquals(listOf(EditorInfo.IME_ACTION_SEARCH), editor.actions)
            SettingsManager.setAppEnterBehaviorEnabled(app, true)
            SettingsManager.setAppEnterBehaviorOverride(app, "plektra.hangul.test",
                SettingsManager.ENTER_BEHAVIOR_ENTER_SEND_SHIFT_NEWLINE)
            focus(CommandEditor(false), EditorInfo.IME_ACTION_SEND)
            type("rk")
            enter(touch)
            editor.expect("가")
            assertEquals(0, (editor as CommandEditor).enterEvents)
            assertEquals(listOf(EditorInfo.IME_ACTION_SEND), editor.actions)
        }
    }

    @Test
    fun enabledAltEnterEndsCompositionAndNeverRunsTheEditorAction() {
        SettingsManager.setAltEnterLayoutSwitchEnabled(app, true)
        SettingsManager.setToastOnLayoutSwitchEnabled(app, false)
        for (touch in listOf(false, true)) {
            switchTo(style("ko_KR", layout))
            focus(action = EditorInfo.IME_ACTION_SEARCH)
            type("rk")
            if (touch) press(KeyEvent.KEYCODE_ALT_LEFT) { enter(true) }
            else press(KeyEvent.KEYCODE_ENTER, KeyEvent.META_ALT_ON)
            editor.expect("가")
            assertTrue(editor.actions.isEmpty())
        }
    }

    @Test
    fun detachedEnterCannotSendFromTheNewField() {
        val old = requireNotNull(screen.listener)
        focus(action = EditorInfo.IME_ACTION_SEND)
        type("rk")
        old.onEnter()
        editor.expect("가", "가")
        assertTrue(editor.actions.isEmpty())
    }
}
