package rocks.pkb.plektra.inputmethod

import android.os.Binder
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import rocks.pkb.plektra.AltModifierBinding
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.core.AutoSpaceTracker
import rocks.pkb.plektra.core.DeferredPunctuationSpaceTracker
import rocks.pkb.plektra.core.InputContextState
import rocks.pkb.plektra.core.ModifierStateController
import rocks.pkb.plektra.core.suggestions.SuggestionResult
import rocks.pkb.plektra.core.suggestions.SuggestionSource
import rocks.pkb.plektra.data.layout.LayoutFileStore
import rocks.pkb.plektra.data.layout.LayoutMappingRepository
import rocks.pkb.plektra.inputmethod.subtype.AdditionalSubtypeUtils

/** Both input sources exercise the same Titan service, subtype and real composing editor. */
abstract class HangulInputFixture {
    protected val app get() = RuntimeEnvironment.getApplication()
    private val imm get() = app.getSystemService(InputMethodManager::class.java)
    protected val layout = LayoutFileStore.DUBEOLSIK
    protected lateinit var controller: ServiceController<PhysicalKeyboardInputMethodService>
    protected lateinit var service: PhysicalKeyboardInputMethodService
    internal lateinit var editor: HangulTestEditor
    protected var time = 10_000L

    @Before
    fun setUp() {
        DeviceSpecific.clearTestOverrides()
        SettingsManager.getPreferences(app).edit().clear().commit()
        SettingsManager.setPhysicalKeyboardProfileOverride(app, "titan2elite_qwerty")
        SettingsManager.setAltModifierBinding(app, AltModifierBinding.DeviceSym)
        SettingsManager.setAutoCapitalizeFirstLetter(app, false)
        SettingsManager.setAutoCapitalizeAfterPeriod(app, false)
        SettingsManager.setAutoCorrectEnabled(app, false)
        SettingsManager.setAutoShowKeyboard(app, false)
        SettingsManager.setHardwareKeypadAutoOpen(app, false)
        SettingsManager.setExperimentalSuggestionsEnabled(app, false)
        SettingsManager.setBounceKeysEnabled(app, false)
        SettingsManager.setOverlappingKeysEnabled(app, false)
        SettingsManager.setShiftTapLatches(app, false)
        SettingsManager.setNavModeCtrlHoldEnabled(app, false)
        SettingsManager.setLongPressModifier(app, "alt")
        SettingsManager.setLongPressThreshold(app, 500L)
        DeferredPunctuationSpaceTracker.startField(null)
        AutoSpaceTracker.clear()
        shadowOf(imm).setCurrentInputMethodSubtype(style("ko_KR", layout))
        createService()
    }

    protected fun createService() {
        controller = Robolectric.buildService(PhysicalKeyboardInputMethodService::class.java).create()
        service = controller.get()
        service.window.window!!.attributes = service.window.window!!.attributes.apply { token = Binder() }
        start()
    }

    @After
    fun tearDown() {
        try {
            if (::controller.isInitialized) {
                service.onFinishInput()
                service.onUnbindInput()
                controller.destroy()
            }
        } finally {
            DeferredPunctuationSpaceTracker.startField(null)
            AutoSpaceTracker.clear()
            AutoCorrector.acceptLastCorrection()
            AutoCorrector.clearRejectedWords()
            DebugCaptureStore.clearAll()
            DeviceSpecific.clearTestOverrides()
            // The debug-key state is written outside a Compose frame. Flush the test's
            // changes before Robolectric replaces this service's main looper.
            Snapshot.sendApplyNotifications()
        }
    }

    protected fun style(locale: String, id: String) =
        AdditionalSubtypeUtils.createAdditionalSubtypesArray("$locale:$id", app.assets, app).single()

    // English QWERTY is a built-in subtype, excluded by the additional-subtypes factory.
    protected fun englishQwerty() = InputMethodSubtype.InputMethodSubtypeBuilder()
        .setSubtypeLocale("en_US")
        .setSubtypeMode("keyboard")
        .setSubtypeExtraValue("KeyboardLayoutSet=qwerty")
        .build()

    protected fun switchTo(subtype: InputMethodSubtype) {
        shadowOf(imm).setCurrentInputMethodSubtype(subtype)
        service.javaClass.getDeclaredMethod("onCurrentInputMethodSubtypeChanged", InputMethodSubtype::class.java)
            .apply { isAccessible = true }.invoke(service, subtype)
    }

    protected fun field(name: String): java.lang.reflect.Field {
        var cls: Class<*>? = service.javaClass
        while (cls != null) {
            try {
                return cls.getDeclaredField(name).apply { isAccessible = true }
            } catch (_: NoSuchFieldException) {
                cls = cls.superclass
            }
        }
        error(name)
    }

    internal fun start(
        target: HangulTestEditor = HangulTestEditor(),
        type: Int = InputType.TYPE_CLASS_TEXT,
        action: Int = EditorInfo.IME_ACTION_NONE,
        restarting: Boolean = false,
        options: String? = null,
        connection: InputConnection = target
    ) {
        editor = target
        val info = EditorInfo().apply {
            packageName = "plektra.hangul.test"
            inputType = type
            imeOptions = action
            initialSelStart = editor.caret
            initialSelEnd = editor.caret
            privateImeOptions = options
        }
        field("mStartedInputConnection").set(service, connection)
        field("mInputConnection").set(service, connection)
        field("mInputEditorInfo").set(service, info)
        service.onStartInput(info, restarting)
    }

    protected fun press(key: Int, meta: Int = 0, hold: Boolean = false, whileDown: () -> Unit = {}) {
        time += 200L
        val down = KeyEvent(time, time, KeyEvent.ACTION_DOWN, key, 0, meta)
        val handled = service.onKeyDown(key, down)
        // Unconsumed editing keys go to the app once, as they do on a device.
        if (!handled && (key in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 ||
                key == KeyEvent.KEYCODE_DEL || key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_SPACE)) {
            editor.sendKeyEvent(down)
        }
        whileDown()
        if (hold) shadowOf(Looper.getMainLooper()).idleFor(550L, TimeUnit.MILLISECONDS)
        service.onKeyUp(key, KeyEvent(time, time + if (hold) 560L else 30L, KeyEvent.ACTION_UP, key, 0, meta))
    }

    // Deliberate hardware-only command, independent of normal language changes.
    protected fun cycleHardwareToQwerty() {
        SettingsManager.setKeyboardLayoutList(app, listOf(layout, "qwerty"))
        SettingsManager.setKeyboardLayout(app, layout)
        service.javaClass.getDeclaredMethod("cycleLayoutFromShortcut").apply { isAccessible = true }.invoke(service)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("qwerty", SettingsManager.getKeyboardLayout(app))
        assertEquals("qwerty", LayoutMappingRepository.bundledLayoutName)
    }

    protected fun type(keys: String) {
        keys.forEach { key ->
            press(KeyEvent.KEYCODE_A + (key.lowercaseChar() - 'a'), if (key.isUpperCase()) KeyEvent.META_SHIFT_ON else 0)
        }
    }

}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HangulPhysicalInputTest : HangulInputFixture() {
    @Test
    fun enabledSuggestionsWithoutAKoreanBaseDictionaryDoNotBlockMixedInputOrPaste() {
        assertFalse(app.assets.list("common/dictionaries_serialized").orEmpty().contains("ko_base.dict"))
        SettingsManager.setExperimentalSuggestionsEnabled(app, true)
        assertFalse(SettingsManager.getClipboardHistoryEnabled(app))
        assertFalse(SettingsManager.getSuggestionsPersonalizationEnabled(app))
        press(KeyEvent.KEYCODE_V, KeyEvent.META_CTRL_ON)
        type("gksrmf")
        editor.expect("paste한글", "글")
        press(KeyEvent.KEYCODE_SPACE)
        editor.expect("paste한글 ")
    }

    @Test
    fun mixedRulesKeepKoreanCompositionAcrossAnEnglishContractionAndNewField() {
        SettingsManager.setAutoCorrectEnabled(app, true)
        SettingsManager.setAutoCorrectEnabledLanguages(app, setOf("en", "de", "x-plektra"))
        AutoCorrector.loadCorrections(app.assets, app)
        type("rk")
        editor.expect("가", "가")
        press(KeyEvent.KEYCODE_SPACE)
        switchTo(englishQwerty())
        type("im")
        press(KeyEvent.KEYCODE_SPACE)
        editor.expect("가 I'm ")
        assertEquals(6, editor.caret)
        val previous = editor
        start()
        type("im")
        press(KeyEvent.KEYCODE_SPACE)
        editor.expect("I'm ")
        switchTo(style("ko_KR", layout))
        type("rk")
        editor.expect("I'm 가", "가")
        press(KeyEvent.KEYCODE_SPACE)
        editor.expect("I'm 가 ")
        assertEquals(6, editor.caret)
        previous.expect("가 I'm ")
    }


    @Test
    fun physicalDubeolsikKeepsTheFinalSpanAndEveryCommittedPrefix() {
        for ((keys, expected) in listOf(
            "rk" to "가", "gksrmf" to "한글", "dkssudgktpdy" to "안녕하세요",
            "gkrry" to "학교", "rnrrk" to "국가", "dkrrk" to "악가", "dkRk" to "아까",
            "rhk" to "과", "ekfr" to "닭", "ekfrk" to "달가", "rkqtl" to "갑시",
            "gksk" to "하나", "zzz" to "ㅋㅋㅋ", "bb" to "ㅠㅠ", "rrk" to "ㄱ가"
        )) {
            start()
            type(keys)
            editor.expect(expected, expected.takeLast(1))
        }
    }

    @Test
    fun shiftSelectsAllSevenAlternatesWithoutConvertingRepeats() {
        for ((keys, expected) in listOf(
            "Rk" to "까", "Ek" to "따", "Qk" to "빠", "Tk" to "싸", "Wk" to "짜",
            "dO" to "얘", "dP" to "예"
        )) {
            start()
            type(keys)
            editor.expect(expected, expected)
        }
    }

    @Test
    fun oneShotShiftBetweenJamoIsConsumedOnceAndCapsLockStaysOn() {
        type("d")
        press(KeyEvent.KEYCODE_SHIFT_LEFT)
        type("or")
        editor.expect("얙", "얙")
        val modifiers = field("modifierStateController").get(service) as ModifierStateController
        assertFalse(modifiers.shiftOneShot)
        modifiers.capsLockEnabled = true
        type("rk")
        editor.expect("얙까", "까")
        assertTrue(modifiers.capsLockEnabled)
    }

    @Test
    fun backspaceStopsAtThePrefixAndNextDeleteReachesTheAppOnce() {
        start(HangulTestEditor("앞"))
        type("ekfrk")
        for (step in listOf("달ㄱ", "달", "다", "ㄷ", "")) {
            press(KeyEvent.KEYCODE_DEL)
            editor.expect("앞$step", step.takeLast(1))
        }
        assertEquals(0, editor.ordinaryDeletes)
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("")
        assertEquals(1, editor.ordinaryDeletes)
    }

    @Test
    fun spaceAndMultilineEnterEachRunTheExistingBoundaryOnce() {
        start(type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        type("gks")
        press(KeyEvent.KEYCODE_SPACE)
        editor.expect("한 ")
        type("rmf")
        press(KeyEvent.KEYCODE_ENTER)
        editor.expect("한 글\n")
        assertTrue(editor.actions.isEmpty())
    }

    @Test
    fun actionEnterFinishesWithoutAddingANewline() {
        start(action = EditorInfo.IME_ACTION_SEARCH)
        type("rk")
        press(KeyEvent.KEYCODE_ENTER)
        editor.expect("가")
        assertEquals(listOf(EditorInfo.IME_ACTION_SEARCH), editor.actions)
    }

    @Test
    fun normalNumberKeyAndWindowHideBothEndComposition() {
        type("gks")
        press(KeyEvent.KEYCODE_1)
        editor.expect("한1")
        type("r")
        service.onWindowHidden()
        editor.expect("한1ㄱ")
        type("k")
        editor.expect("한1ㄱㅏ", "ㅏ")
    }

    @Test
    fun titanAltNumberAndSymbolFollowTheFinishedSyllable() {
        type("rk")
        press(KeyEvent.KEYCODE_R, KeyEvent.META_ALT_ON)
        editor.expect("가3")
        type("sk")
        press(KeyEvent.KEYCODE_P, KeyEvent.META_ALT_ON)
        editor.expect("가3나@")
    }

    @Test
    fun nativeCtrlPasteAndArrowFinishBeforeDispatch() {
        type("rk")
        press(KeyEvent.KEYCODE_V, KeyEvent.META_CTRL_ON)
        editor.expect("가paste")
        type("sk")
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        editor.expect("가paste나")
    }

    @Test
    fun configuredShiftDeleteKeepsItsForwardDirection() {
        SettingsManager.setShiftBackspaceDelete(app, true)
        editor.commitText("!", 1)
        editor.setSelection(0, 0)
        type("rk")
        press(KeyEvent.KEYCODE_DEL, KeyEvent.META_SHIFT_ON)
        editor.expect("가")
    }

    @Test
    fun selectionCallbacksMayCoalesceAndTheUserMayThenSelectTheSyllable() {
        editor.commitText("abc", 1)
        editor.setSelection(0, 3)
        type("gk")
        service.onUpdateSelection(0, 3, 1, 1, 0, 1)
        type("sr")
        service.onUpdateSelection(1, 1, 1, 1, 0, 1)
        type("mf")
        editor.expect("한글", "글")
        editor.setSelection(0, 1)
        service.onUpdateSelection(2, 2, 0, 1, 1, 2)
        editor.expect("한글")
        type("rk")
        editor.expect("가글", "가")
    }

    @Test
    fun restartAndFinishSeparateSessionsEvenIfConnectionIsReused() {
        type("r")
        start(editor, restarting = true)
        type("k")
        editor.expect("ㄱㅏ", "ㅏ")
        service.onFinishInput()
        editor.expect("ㄱㅏ")
        start()
        type("k")
        editor.expect("ㅏ", "ㅏ")
    }

    @Test
    fun softwareTextIsABoundaryAndDoesNotJoinTheHardwareSyllable() {
        type("r")
        val bar = field("candidatesBarController").get(service) as CandidatesBarController
        val snapshot = StatusBarController.StatusSnapshot(
            capsLockEnabled = false, shiftPhysicallyPressed = false, shiftOneShot = false,
            ctrlLatchActive = false, ctrlPhysicallyPressed = false, ctrlOneShot = false,
            ctrlLatchFromNavMode = false, altLatchActive = false, altPhysicallyPressed = false,
            altOneShot = false, symPage = 0, activeKeyboardLayoutName = layout
        )
        assertTrue(bar.onSoftwareKeyboardTextInput!!.invoke("ㅏ", editor, snapshot))
        editor.expect("ㄱㅏ")
        type("s")
        editor.expect("ㄱㅏㄴ", "ㄴ")
    }

    @Test
    fun koreanQwertyAndOtherLanguagesUsingTheSameLayoutKeepTheirOutput() {
        type("rk")
        switchTo(style("ko", "qwerty"))
        type("rk")
        editor.expect("가rk")
        switchTo(style("en_US", layout))
        type("rk")
        editor.expect("가rkㄱㅏ")
        switchTo(style("ko-KR", layout))
        type("rk")
        editor.expect("가rkㄱㅏ가", "가")
    }

    @Test
    fun switchingThePhysicalLayoutAloneFinishesEvenWithTheKoreanSubtype() {
        type("gks")
        cycleHardwareToQwerty()
        type("rk")
        editor.expect("한rk")
    }

    @Test
    fun customOverrideWithSameIdAndSameJamoDoesNotComposeAndMultiTapStillCycles() {
        val json = """{"mappings":{
            "KEYCODE_R":{"lowercase":"ㄱ","uppercase":"ㄲ"},
            "KEYCODE_K":{"lowercase":"ㅏ","uppercase":"ㅏ"},
            "KEYCODE_A":{"lowercase":"a","uppercase":"A","multiTapEnabled":true,
                "taps":[{"lowercase":"a","uppercase":"A"},{"lowercase":"b","uppercase":"B"}]}
        }}"""
        type("rk")
        assertTrue(LayoutFileStore.saveLayoutFromJson(app, layout, json) is LayoutFileStore.LayoutImportResult.Success)
        try {
            switchTo(style("ko", layout))
            assertNull(LayoutMappingRepository.bundledLayoutName)
            type("rk")
            editor.expect("가ㄱㅏ")
            type("aa")
            editor.expect("가ㄱㅏb")
        } finally {
            LayoutFileStore.deleteLayout(app, layout)
        }
    }

    @Test
    fun rawAndLiteralEntryRetainDirectJamoAndPasswordsNeverStartComposition() {
        SettingsManager.setRawModeApp(app, "plektra.hangul.test", true)
        start()
        type("rk")
        editor.expect("ㄱㅏ")
        SettingsManager.setRawModeApp(app, "plektra.hangul.test", false)
        start(options = InputContextState.LITERAL_ENTRY_IME_OPTION)
        type("rk")
        editor.expect("ㄱㅏ")
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) {
            start(type = InputType.TYPE_CLASS_TEXT or variation)
            type("rk")
            editor.expect("ㄱㅏ")
        }
    }

    @Test
    fun numericEditorsKeepTheTitanNumberLayer() {
        for (type in listOf(InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)) {
            start(type = type)
            press(KeyEvent.KEYCODE_R)
            editor.expect("3")
        }
    }

    @Test
    fun bounceSuppressionRunsBeforeAnyCompositionEdit() {
        SettingsManager.setBounceKeysEnabled(app, true)
        SettingsManager.setBounceKeysCharacterKeysEnabled(app, true)
        SettingsManager.setBounceKeysDelayMs(app, 100L)
        type("r")
        val code = KeyEvent.KEYCODE_R
        service.onKeyDown(code, KeyEvent(time + 40, time + 40, KeyEvent.ACTION_DOWN, code, 0))
        service.onKeyUp(code, KeyEvent(time + 40, time + 60, KeyEvent.ACTION_UP, code, 0))
        type("k")
        editor.expect("가", "가")
    }

    @Test
    fun compositionAndBoundaryDoNotSubmitTheWordToDiagnosticsOrLearning() {
        DebugCaptureStore.begin()
        SettingsManager.setSuggestionsPersonalizationEnabled(app, true)
        type("gksrmf")
        press(KeyEvent.KEYCODE_SPACE)
        editor.expect("한글 ")
        assertFalse(DebugCaptureStore.autoCorrectionsSnapshot().any { it.before.contains("한글") })
        val settings = service.javaClass.getDeclaredMethod("getSuggestionSettings")
            .apply { isAccessible = true }.invoke(service) as rocks.pkb.plektra.core.suggestions.SuggestionSettings
        assertFalse(settings.personalizationEnabled)
    }

    @Test
    fun shiftLongPressReinterpretsAJamoAndAltLongPressRestoresThePreviousStep() {
        SettingsManager.setLongPressModifier(app, "shift")
        press(KeyEvent.KEYCODE_R, hold = true)
        type("k")
        editor.expect("까", "까")
        SettingsManager.setLongPressModifier(app, "alt")
        press(KeyEvent.KEYCODE_R, hold = true)
        editor.expect("까3")
    }

    @Test
    fun fnAndSyntheticSoftKeyboardEventsDoNotEnterTheComposer() {
        type("r")
        press(KeyEvent.KEYCODE_K, KeyEvent.META_FUNCTION_ON)
        assertEquals(-1, editor.spanStart)
        assertTrue(editor.text.startsWith("ㄱ"))
        val soft = KeyEvent(time, time, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_R, 0,
            0, -1, 0, KeyEvent.FLAG_SOFT_KEYBOARD)
        service.onKeyDown(soft.keyCode, soft)
        service.onKeyUp(soft.keyCode, KeyEvent.changeAction(soft, KeyEvent.ACTION_UP))
        assertEquals(-1, editor.spanStart)
    }

    @Test
    fun shiftHoldReplacesTheFirstJamoOnly() {
        SettingsManager.setLongPressModifier(app, "shift")
        press(KeyEvent.KEYCODE_R, hold = true)
        editor.expect("ㄲ", "ㄲ")
        type("k")
        editor.expect("까", "까")
    }

    @Test
    fun altHoldRestoresTheSyllableBeforeTheFinalAndAddsOneDigit() {
        type("rk")
        press(KeyEvent.KEYCODE_R, hold = true)
        editor.expect("가3")
    }

    @Test
    fun englishShiftHoldStillReplacesALetter() {
        switchTo(englishQwerty())
        SettingsManager.setLongPressModifier(app, "shift")
        press(KeyEvent.KEYCODE_R, hold = true)
        editor.expect("R")
    }

    @Test
    fun switchingFromCandidatesWhileHeldKeepsOnlyTheSameEditor() {
        SettingsManager.setLongPressModifier(app, "shift")
        val visibility = field("keyboardVisibilityController").get(service) as KeyboardVisibilityController
        visibility.onImeWindowVisibilityChanged(true)
        SettingsManager.setExperimentalCandidatesViewEnabled(app, true)
        press(KeyEvent.KEYCODE_R, hold = true) {
            visibility.onKeyboardSurfaceChanged(ensureInputViewShown = true)
            service.onFinishCandidatesView(false)
            service.onWindowHidden()
            editor.expect("ㄱ", "ㄱ")
        }
        editor.expect("ㄲ", "ㄲ")
    }

    @Test
    fun realWindowHideCancelsAHeldKey() {
        press(KeyEvent.KEYCODE_R, hold = true) { service.onWindowHidden() }
        editor.expect("ㄱ")
    }

    @Test
    fun restartAndEditorChangeCancelAHeldKeyEvenWithReusedConnection() {
        press(KeyEvent.KEYCODE_R, hold = true) { start(editor, restarting = true) }
        editor.expect("ㄱ")
        val first = editor
        press(KeyEvent.KEYCODE_R, hold = true) {
            service.onFinishInput()
            start()
            type("s")
        }
        first.expect("ㄱㄱ")
        editor.expect("ㄴ", "ㄴ")
    }

    @Test
    fun unbindDuringHoldCancelsTheTimerAndEndsTheOldSpan() {
        val original = editor
        press(KeyEvent.KEYCODE_R, hold = true) {
            service.onUnbindInput()
            start()
        }
        original.expect("ㄱ")
        editor.expect("")
    }

    @Test
    fun releasingBeforeThresholdCancelsThePress() {
        press(KeyEvent.KEYCODE_R)
        shadowOf(Looper.getMainLooper()).idleFor(550L, TimeUnit.MILLISECONDS)
        editor.expect("ㄱ", "ㄱ")
    }

    @Test
    fun heldVowelMovingACompoundFinalCannotRewriteThePrefix() {
        type("ekfr")
        press(KeyEvent.KEYCODE_K, hold = true)
        editor.expect("달가", "가")
    }

    @Test
    fun selectedRangeDeleteIsHandledOnceByTheEditorAfterComposition() {
        editor.commitText("abc", 1)
        type("rk")
        editor.setSelection(0, 2)
        service.onUpdateSelection(4, 4, 0, 2, 3, 4)
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("c가")
        assertEquals(0, editor.caret)
        assertEquals(1, editor.ordinaryDeletes)
        type("sk")
        editor.expect("나c가", "나")
    }

    @Test
    fun pasteThenComposeAndUndoAnEnglishReplacement() {
        press(KeyEvent.KEYCODE_V, KeyEvent.META_CTRL_ON)
        type("rk")
        editor.expect("paste가", "가")
        press(KeyEvent.KEYCODE_SPACE)
        SettingsManager.setExperimentalSuggestionsEnabled(app, true)
        SettingsManager.setAutoReplaceOnSpaceEnter(app, true)
        SettingsManager.setAutoCorrectEnabled(app, true)
        SettingsManager.setAutoCorrectEnabledLanguages(app, setOf("en", "x-plektra"))
        switchTo(englishQwerty())
        AutoCorrector.loadCorrections(app.assets, app)
        type("im")
        press(KeyEvent.KEYCODE_SPACE)
        editor.expect("paste가 I'm ")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("paste가 im")
    }

    @Test
    fun typingKoreanAfterCorrectionDoesNotUndoTheEnglishPrefix() {
        SettingsManager.setExperimentalSuggestionsEnabled(app, true)
        SettingsManager.setAutoReplaceOnSpaceEnter(app, true)
        SettingsManager.setAutoCorrectEnabled(app, true)
        SettingsManager.setAutoCorrectEnabledLanguages(app, setOf("en", "x-plektra"))
        switchTo(englishQwerty())
        AutoCorrector.loadCorrections(app.assets, app)
        type("im")
        press(KeyEvent.KEYCODE_SPACE)
        editor.expect("I'm ")
        switchTo(style("ko_KR", layout))
        type("rk")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("I'm ㄱ", "ㄱ")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("I'm ")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("I'm")
    }

    @Test
    fun replacementWithSuggestionUndoDisabledKeepsOrdinaryBackspace() {
        SettingsManager.setAutoCorrectEnabled(app, true)
        SettingsManager.setAutoCorrectEnabledLanguages(app, setOf("en", "x-plektra"))
        switchTo(englishQwerty())
        AutoCorrector.loadCorrections(app.assets, app)
        type("im")
        press(KeyEvent.KEYCODE_SPACE)
        editor.expect("I'm ")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("I'm")
    }

    @Test
    fun addressFieldsAndDateKeepTheirExistingInputPaths() {
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_URI, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)) {
            start(type = InputType.TYPE_CLASS_TEXT or variation)
            type("rk")
            editor.expect("가", "가")
        }
        start(type = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE)
        press(KeyEvent.KEYCODE_1)
        editor.expect("1")
        type("rk")
        assertEquals(-1, editor.spanStart)
    }

    @Test
    fun normalFieldAfterPasswordRestoresSmartAltAndDeferredSpaceAcrossRecreation() {
        SettingsManager.setSpaceAfterPunctuation(app, ",")
        SettingsManager.setSmartAltOffAfterOpening(app, true)
        repeat(2) { pass ->
            if (pass == 1) {
                controller.destroy()
                createService()
            }
            start(type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
            type("rk")
            assertTrue(editor.text == "ㄱㅏ" && editor.spanStart == -1)
            start()
            type("rk")
            editor.expect("가", "가")
            switchTo(englishQwerty())
            val manager = field("alternateCharacterManager").get(service) as AlternateCharacterManager
            manager.addAltKeyMapping(KeyEvent.KEYCODE_J, ",")
            manager.addAltKeyMapping(KeyEvent.KEYCODE_K, "\"")
            val modifiers = field("modifierStateController").get(service) as ModifierStateController
            press(KeyEvent.KEYCODE_J, KeyEvent.META_ALT_ON)
            editor.expect("가,")
            modifiers.altLatchActive = true
            press(KeyEvent.KEYCODE_K)
            editor.expect("가, \"")
            assertFalse(modifiers.altLatchActive)
            assertTrue(SettingsManager.getSmartAltOffAfterOpening(app))
            assertEquals(",", SettingsManager.getSpaceAfterPunctuation(app))
            switchTo(style("ko_KR", layout))
        }
    }

    @Test
    fun sensitiveFieldsDoNotReportHardwareOrShortcutKeysAndNormalDiagnosticsResume() {
        DebugCaptureStore.begin()
        switchTo(englishQwerty())
        SettingsManager.setSymEditShortcutsEnabled(app, true)
        val state = mutableStateOf<KeyboardEventTracker.KeyEventInfo?>(null)
        var edges = 0
        val listener: (KeyboardEventTracker.KeyEventInfo) -> Unit = { edges++ }
        KeyboardEventTracker.registerState(state)
        KeyboardEventTracker.addListener(listener)
        try {
            for (type in listOf(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)) {
                start(type = type)
                press(KeyEvent.KEYCODE_V, KeyEvent.META_CTRL_ON)
                assertTrue(state.value == null)
                press(KeyEvent.KEYCODE_A, KeyEvent.META_SYM_ON)
                assertEquals(1, editor.menuActions.count { it == android.R.id.selectAll })
                assertTrue(state.value == null)
                assertEquals(0, edges)
            }
            start(action = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
            press(KeyEvent.KEYCODE_V, KeyEvent.META_CTRL_ON)
            assertTrue(editor.text == "paste")
            switchTo(style("ko_KR", layout))
            start()
            type("rk")
            editor.expect("가", "가")
            switchTo(englishQwerty())
            assertTrue(state.value == null)
            assertEquals(0, edges)
            start()
            type("r")
            assertTrue(state.value != null)
            assertEquals(KeyEvent.KEYCODE_UNKNOWN, state.value!!.keyCode)
            assertEquals(0, state.value!!.rawUnicodeChar)
            assertEquals(2, edges)
        } finally {
            KeyboardEventTracker.removeListener(listener)
            KeyboardEventTracker.unregisterState()
        }
    }

    @Test
    fun diagnosticsFilterDecomposedCompatibilityExtendedAndHalfwidthJamo() {
        DebugCaptureStore.begin()
        val trigger = DebugCaptureStore.AutoCorrectionTrigger.SPACE
        try {
            for (sample in listOf("가", "ㄱ", "가", "ㆎ", "ꥠ", "ힰ", "ﾡ")) {
                DebugCaptureStore.recordAutoCorrectionAttempt("x$sample", trigger)
                DebugCaptureStore.recordAutoCorrectionCommit("x", "y$sample", trigger)
                DebugCaptureStore.recordSuggestionsUpdated(listOf(SuggestionResult(sample, 0, 1.0, SuggestionSource.MAIN)))
            }
            assertTrue(DebugCaptureStore.autoCorrectionsSnapshot().isEmpty())
            assertTrue(DebugCaptureStore.suggestionsSnapshot().isEmpty())
            DebugCaptureStore.recordAutoCorrectionCommit("teh", "the", trigger)
            assertEquals(1, DebugCaptureStore.autoCorrectionsSnapshot().size)
        } finally {
            DebugCaptureStore.clearAll()
        }
    }

    @Test
    fun speechEditsDoNotLogPreviousCharacterPartialOrFinalText() {
        val speech = SpeechRecognitionManager(app, { editor }, shouldDisableAutoCapitalize = { true })
        val marker = "틔"
        val partial = "syntheticPartial"
        val final = "syntheticFinal"
        editor.commitText(marker, 1)
        val logStart = org.robolectric.shadows.ShadowLog.getLogs().size
        try {
            for ((method, sample) in listOf("updatePartialSpeechText" to partial, "replacePartialWithFinalText" to final)) {
                speech.javaClass.getDeclaredMethod(method, String::class.java).apply { isAccessible = true }
                    .invoke(speech, sample)
                shadowOf(Looper.getMainLooper()).idle()
            }
            assertTrue(editor.text == "$marker $final ")
            assertFalse(org.robolectric.shadows.ShadowLog.getLogs().drop(logStart).any { item ->
                listOf(marker, partial, final).any { item.msg.orEmpty().contains(it) }
            })
        } finally {
            speech.destroy()
        }
    }
}
