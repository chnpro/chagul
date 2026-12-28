package rocks.pkb.plektra.inputmethod

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnectionWrapper
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.backup.PreferenceValue
import rocks.pkb.plektra.backup.PreferencesBackupHelper
import rocks.pkb.plektra.core.InputContextState
import rocks.pkb.plektra.inputmethod.expansion.ExpansionPresentation

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PrefixlessSnippetImeTest : HangulTapFixture() {
    private val bar get() = field("candidatesBarController").get(service) as CandidatesBarController
    private val space = KeyEvent.KEYCODE_SPACE

    @Before fun enable() { SettingsManager.setPrefixlessEnabled(app, true) }

    private fun add(key: String, text: String, allow: Boolean = true) {
        assertTrue(SettingsManager.editSnippet(app, SettingsManager.getSnippets(app), null, key, text, allow))
    }

    private fun showKeyboard() {
        SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL)
        start()
        service.setInputView(service.onCreateInputView())
        service.onWindowShown()
    }

    private fun addWithoutSpace(key: String, text: String) {
        assertTrue(SettingsManager.editSnippet(app, SettingsManager.getSnippets(app), null, key, text, true, false))
    }

    @Test fun legacyAndUnreadableSpacingUseOriginalOnBehavior() {
        val prefs = SettingsManager.getPreferences(app)
        prefs.edit().putString(SettingsManager.KEY_SNIPPETS, """{"ㄱㅅ":"OK"}""")
            .putStringSet(SettingsManager.KEY_PREFIXLESS_ALLOWED, setOf("ㄱㅅ")).commit()
        type("rt")
        press(space)
        editor.expect("OK ")
        prefs.edit().putString(SettingsManager.KEY_PREFIXLESS_NO_SPACE, "ㄱㅅ").commit()
        type("rt")
        press(space)
        editor.expect("OK OK ")
    }

    @Test fun restoredLegacyListDropsCachedOffForTheSameShortcut() {
        addWithoutSpace("ㄱㅅ", "OK")
        type("rt")
        press(space)
        editor.expect("OK")
        val data = SettingsManager.getPreferences(app).all.filterKeys {
            it.startsWith("snippets_") && it != SettingsManager.KEY_PREFIXLESS_NO_SPACE
        }
        PreferencesBackupHelper.restorePreferences(app, mapOf("plektra_prefs" to
            data.mapValues { requireNotNull(PreferenceValue.fromAny(it.value)) }))
        start()
        type("rt")
        press(space)
        editor.expect("OK ")
    }

    @Test fun hardwareAndTouchUsePerItemSpacingForIdenticalMultilineResults() {
        val result = "  Hello\n한글  "
        add("ㄱㅅ", result)
        addWithoutSpace("ㅇㅎ", result)
        showKeyboard()
        type("rt")
        press(space)
        editor.expect(result + " ")
        for (key in listOf("d", "g", "space")) bar.letterView().touchKey(key)
        editor.expect(result + " " + result)
        type("rt")
        bar.letterView().touchKey("space")
        editor.expect(result + " " + result + result + " ")
        type("dg")
        press(space)
        editor.expect(result + " " + result + result + " " + result)
    }

    @Test fun physicalOffUsesFoldedKeyButKeepsRegisteredCaseAndTrailingSpace() {
        addWithoutSpace("AdDr", "  mIxEd ")
        switchTo(englishQwerty())
        type("ADDR")
        press(space)
        editor.expect("  mIxEd ")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("  mIxEd")
    }

    @Test fun spacingOnlyChangeDuringDownCancelsPendingAndRefreshesRules() {
        add("ㄱㅅ", "value")
        type("rt")
        val event = down(space)
        assertTrue(SettingsManager.editSnippet(app, SettingsManager.getSnippets(app), "ㄱㅅ", "ㄱㅅ", "value", true, false))
        up(event)
        editor.expect("ㄱㅅ ")
        type("rt")
        press(space)
        editor.expect("ㄱㅅ value")
    }

    @Test fun restoringIdenticalSpacingCannotFinishAnOldPress() {
        addWithoutSpace("ㄱㅅ", "value")
        type("rt")
        val event = down(space)
        val data = SettingsManager.getPreferences(app).all.filterKeys { it.startsWith("snippets_") }
        PreferencesBackupHelper.restorePreferences(app, mapOf("plektra_prefs" to
            data.mapValues { requireNotNull(PreferenceValue.fromAny(it.value)) }))
        up(event)
        editor.expect("ㄱㅅ ")
        type("rt")
        press(space)
        editor.expect("ㄱㅅ value")
    }

    @Test fun prefixActivationIgnoresOffForSpaceTabAndEnter() {
        addWithoutSpace("addr", "Prefix")
        SettingsManager.setSnippetsEnabled(app, true)
        SettingsManager.setSnippetsPresentation(app, ExpansionPresentation.OFF)
        SettingsManager.setSnippetsActivationPolicy(app,
            SettingsManager.getSnippetsActivationPolicy(app).copy(acceptWithEnter = true))
        switchTo(englishQwerty())
        for (key in listOf(space, KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_ENTER)) {
            start(HangulTestEditor("!addr"))
            press(key)
            editor.expect(if (key == space) "Prefix " else "Prefix")
        }
    }

    @Test fun offUsesTheVisibleDoubleTapAndPreservesTheOtherRule() {
        addWithoutSpace("ㄲ", "fast")
        add("ㄱㄱ", "slow")
        keys("rr", 450)
        press(space)
        keys("rr", 120)
        press(space)
        editor.expect("slow fast")
    }

    @Test fun offWinsAnExactCollisionButOrdinaryCorrectionStillUndoes() {
        addWithoutSpace("addr", "next")
        SettingsManager.saveCustomAutoCorrections(app, "en", mapOf("addr" to "legacy"))
        SettingsManager.setExperimentalSuggestionsEnabled(app, true)
        SettingsManager.setAutoReplaceOnSpaceEnter(app, true)
        SettingsManager.setAutoCorrectEnabled(app, true)
        SettingsManager.setAutoCorrectEnabledLanguages(app, setOf("en", "x-plektra"))
        switchTo(englishQwerty())
        AutoCorrector.loadCorrections(app.assets, app)
        type("addr")
        press(space)
        editor.expect("next")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("nex")
        start()
        type("im")
        press(space)
        editor.expect("I'm ")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("im")
    }

    @Test fun offTriggerDoesNotCountTowardDoubleSpaceButNormalWordsStillDo() {
        addWithoutSpace("addr", "value ")
        SettingsManager.setDoubleSpaceToPeriod(app, true)
        switchTo(englishQwerty())
        type("addr")
        press(space)
        press(space)
        editor.expect("value  ")
        start()
        type("word")
        press(space)
        press(space)
        editor.expect("word. ")
    }

    @Test fun bothOptInsAreRequiredEvenWithAnExactMatch() {
        add("ㄱㅅ", "first", false)
        add("ㅇㅎ", "second")
        type("rt")
        press(space)
        SettingsManager.setPrefixlessEnabled(app, false)
        type("dg")
        press(space)
        editor.expect("ㄱㅅ ㅇㅎ ")
    }

    @Test fun physicalJamoAndSyllablesFinishBeforeReplacementAndBackspaceIsOrdinary() {
        add("ㄱㅅ", "감사합니다")
        add("확인", "확인했습니다.")
        type("rt")
        press(space) { editor.expect("ㄱㅅ ") }
        type("ghkrdls")
        press(space)
        editor.expect("감사합니다 확인했습니다. ")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("감사합니다 확인했습니다.")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("감사합니다 확인했습니다")
    }

    @Test fun touchAndMixedInputUseTheOriginalEditor() {
        add("ㄱㅅ", "one")
        add("ㅇㅎ", "two")
        showKeyboard()
        val screen = bar.letterView()
        screen.touchKey("r")
        screen.touchKey("t")
        screen.touchKey("space")
        type("d")
        screen.touchKey("g")
        press(space)
        editor.expect("one two ")
    }

    @Test fun englishTouchAndDeletionCanContinueAProvenWord() {
        add("addr", "Ok")
        switchTo(englishQwerty())
        showKeyboard()
        val screen = bar.letterView()
        for (key in listOf("a", "d", "x", "backspace", "d", "r", "space")) screen.touchKey(key)
        editor.expect("Ok ")
    }

    @Test fun doubleTapUsesVisibleConsonantAndNotHardwareHistory() {
        add("ㄲ", "fast")
        add("ㄱㄱ", "slow")
        keys("rr", 120)
        press(space)
        keys("rr", 450)
        press(space)
        editor.expect("fast slow ")
    }

    @Test fun physicalDigitsCanCompleteAHangulShortcut() {
        add("ㄴ12", "mixed")
        keys("s")
        press(KeyEvent.KEYCODE_1)
        press(KeyEvent.KEYCODE_2)
        press(space)
        editor.expect("mixed ")
    }

    @Test fun jamoDeletionNeedsAFreshDirectInputBeforeExpanding() {
        add("가", "one")
        add("감", "two")
        type("rks")
        press(KeyEvent.KEYCODE_DEL)
        press(space)
        editor.expect("가 ")
        type("rks")
        press(KeyEvent.KEYCODE_DEL)
        type("a")
        press(space)
        editor.expect("가 two ")
    }

    @Test fun syntheticSpaceDoesNotCountAsANormalPress() {
        add("ㄱ", "expanded")
        keys("r")
        val event = hardwareEdge(space, time + 30, flags = KeyEvent.FLAG_SOFT_KEYBOARD)
        if (!service.onKeyDown(space, event)) editor.sendKeyEvent(event)
        service.onKeyUp(space, KeyEvent.changeAction(event, KeyEvent.ACTION_UP))
        assertFalse(editor.text.contains("expanded"))
    }

    @Test fun unsettledLetterHoldAndLongSpaceNeverExpand() {
        add("ㄱ", "expanded")
        val letter = down(r)
        press(space)
        up(letter)
        assertFalse(editor.text.contains("expanded"))
        start()
        keys("r")
        press(space, hold = true)
        editor.expect("ㄱ ")
    }

    @Test fun touchSpaceHoldAndSwipeAreNotNormalTaps() {
        add("ㄱ", "expanded")
        showKeyboard()
        val screen = bar.letterView()
        screen.touchKey("r")
        screen.listener!!.onCursorMove(-1)
        screen.listener!!.onCursorMove(1)
        assertFalse(editor.text.contains("expanded"))
        screen.touchKey("space", 750L)
        assertFalse(editor.text.contains("expanded"))
    }

    @Test fun modifiersTabAndPunctuationDoNotRunPrefixlessRules() {
        add("ㄱ", "expanded")
        for ((key, meta) in listOf(space to KeyEvent.META_SHIFT_ON, space to KeyEvent.META_ALT_ON,
            space to KeyEvent.META_CTRL_ON, space to KeyEvent.META_META_ON,
            KeyEvent.KEYCODE_TAB to 0, KeyEvent.KEYCODE_PERIOD to 0)) {
            start()
            type("r")
            press(key, meta)
            assertFalse(editor.text.contains("expanded"))
        }
    }

    @Test fun enterActionsAndShiftEnterStayWithTheEditor() {
        add("ㄱ", "expanded")
        SettingsManager.setAppEnterBehaviorOverride(app, "plektra.hangul.test",
            SettingsManager.ENTER_BEHAVIOR_ENTER_SEND_SHIFT_NEWLINE)
        start(type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE, action = EditorInfo.IME_ACTION_SEND)
        type("r")
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals(listOf(EditorInfo.IME_ACTION_SEND), editor.actions)
        editor.expect("ㄱ")
        press(KeyEvent.KEYCODE_ENTER, KeyEvent.META_SHIFT_ON)
        editor.expect("ㄱ\n")
    }

    @Test fun englishAutoCapitalizationNeverRecasesTheRegisteredOutput() {
        add("addr", "  lower\nMiX  ")
        SettingsManager.setAutoCapitalizeFirstLetter(app, true)
        switchTo(englishQwerty())
        start(type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        type("addr")
        press(space)
        editor.expect("  lower\nMiX   ")
    }

    @Test fun missLeavesTheExistingEnglishReplacementAndUndoAlone() {
        add("addr", "unused")
        SettingsManager.setExperimentalSuggestionsEnabled(app, true)
        SettingsManager.setAutoReplaceOnSpaceEnter(app, true)
        SettingsManager.setAutoCorrectEnabled(app, true)
        SettingsManager.setAutoCorrectEnabledLanguages(app, setOf("en", "x-plektra"))
        switchTo(englishQwerty())
        AutoCorrector.loadCorrections(app.assets, app)
        type("im")
        press(space)
        editor.expect("I'm ")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("im")
    }

    @Test fun explicitRuleWinsOverLegacyReplacementAndCannotChain() {
        add("addr", "next")
        add("next", "chain")
        SettingsManager.saveCustomAutoCorrections(app, "en", mapOf("addr" to "legacy"))
        SettingsManager.setAutoCorrectEnabledLanguages(app, setOf("en"))
        SettingsManager.setAutoCorrectEnabled(app, true)
        switchTo(englishQwerty())
        AutoCorrector.loadCorrections(app.assets, app)
        DebugCaptureStore.begin()
        type("addr")
        press(space)
        editor.expect("next ")
        assertTrue(DebugCaptureStore.autoCorrectionsSnapshot().isEmpty())
        press(KeyEvent.KEYCODE_DEL)
        press(space)
        editor.expect("next ")
    }

    @Test fun refusedUnownedExactMatchDoesNotFallThroughToLegacyCorrection() {
        add("addr", "new")
        SettingsManager.saveCustomAutoCorrections(app, "en", mapOf("addr" to "legacy"))
        SettingsManager.setAutoCorrectEnabledLanguages(app, setOf("en"))
        SettingsManager.setAutoCorrectEnabled(app, true)
        switchTo(englishQwerty())
        AutoCorrector.loadCorrections(app.assets, app)
        editor.commitText("addr", 1)
        press(space)
        editor.expect("addr ")
    }

    @Test fun existingPrefixHasIndependentSpaceTabAndEnterActivation() {
        add("addr", "Prefix", false)
        SettingsManager.setSnippetsEnabled(app, true)
        SettingsManager.setSnippetsPresentation(app, ExpansionPresentation.OFF)
        SettingsManager.setSnippetsActivationPolicy(app,
            SettingsManager.getSnippetsActivationPolicy(app).copy(acceptWithEnter = true))
        switchTo(englishQwerty())
        for (key in listOf(space, KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_ENTER)) {
            start(HangulTestEditor("!addr"))
            press(key)
            assertTrue(editor.text.startsWith("Prefix"))
            if (key == space) editor.expect("Prefix ")
        }
    }

    @Test fun restartAndRestoreInvalidateEvenIdenticalWords() {
        add("ㄱㅅ", "unexpected")
        type("rt")
        start(editor, restarting = true)
        press(space)
        editor.expect("ㄱㅅ ")
        type("rt")
        val data = SettingsManager.getPreferences(app).all.filterKeys { it.startsWith("snippets_") }
        PreferencesBackupHelper.restorePreferences(app, mapOf("plektra_prefs" to
            data.mapValues { requireNotNull(PreferenceValue.fromAny(it.value)) }))
        press(space)
        editor.expect("ㄱㅅ ㄱㅅ ")
    }

    @Test fun permissionChangesDropTheOldCacheAndCurrentInput() {
        add("ㄱ", "enabled")
        type("r")
        press(space)
        type("r")
        assertTrue(SettingsManager.editSnippet(app, SettingsManager.getSnippets(app), "ㄱ", "ㄱ", "new", true))
        press(space)
        type("r")
        press(space)
        editor.expect("enabled ㄱ new ")
    }

    @Test fun failedFinishDoesNotRewriteOrDuplicateTheWord() {
        add("ㄱ", "unexpected")
        val target = HangulTestEditor()
        start(target, connection = object : InputConnectionWrapper(target, false) {
            override fun finishComposingText(): Boolean {
                super.finishComposingText()
                return false
            }
        })
        type("r")
        press(space)
        editor.expect("ㄱ ")
    }

    @Test fun snippetEditorComposesButDoesNotCorrectOrExpandItsOwnData() {
        add("가", "unexpected")
        SettingsManager.setDoubleSpaceToPeriod(app, true)
        SettingsManager.setSnippetsEnabled(app, true)
        start(options = InputContextState.LITERAL_ENTRY_IME_OPTION + "," + InputContextState.SNIPPET_IME_OPTION)
        val info = requireNotNull(service.currentInputEditorInfo)
        info.packageName = app.packageName
        service.onStartInput(info, true)
        type("rk")
        editor.expect("가", "가")
        press(space)
        press(space)
        editor.expect("가  ")
        editor.commitText("!가", 1)
        press(space)
        editor.expect("가  !가 ")
    }

    @Test fun ctrlPasteAndScreenUndoRedoNeverGrantOwnership() {
        add("paste", "unexpected")
        val target = object : HangulTestEditor() {
            override fun sendKeyEvent(event: KeyEvent): Boolean {
                if (event.isCtrlPressed && event.keyCode in listOf(KeyEvent.KEYCODE_Z, KeyEvent.KEYCODE_Y)) {
                    if (event.action == KeyEvent.ACTION_DOWN) commitText("paste", 1)
                    return true
                }
                return super.sendKeyEvent(event)
            }
        }
        start(target)
        press(KeyEvent.KEYCODE_V, KeyEvent.META_CTRL_ON)
        press(space)
        bar.onUndoRequested!!.invoke()
        press(space)
        bar.onRedoRequested!!.invoke()
        press(space)
        editor.expect("paste paste paste ")
    }
}
