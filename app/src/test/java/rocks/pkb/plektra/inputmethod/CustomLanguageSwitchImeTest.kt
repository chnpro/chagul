package rocks.pkb.plektra.inputmethod

import android.Manifest
import android.content.Intent
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.text.InputType
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.descendants
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSpeechRecognizer
import rocks.pkb.plektra.CustomLanguageSwitchSettings
import rocks.pkb.plektra.R
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.SoftwareKeyboardModeActions
import rocks.pkb.plektra.core.AutoSpaceTracker
import rocks.pkb.plektra.core.DeferredPunctuationSpaceTracker
import rocks.pkb.plektra.core.InputContextState
import rocks.pkb.plektra.core.ModifierStateController
import rocks.pkb.plektra.core.NavModeController
import rocks.pkb.plektra.data.layout.LayoutMappingRepository
import rocks.pkb.plektra.inputmethod.statusbar.button.LanguageButtonFactory
import rocks.pkb.plektra.inputmethod.subtype.ActiveStyles
import rocks.pkb.plektra.inputmethod.subtype.InputStylePairResolver
import rocks.pkb.plektra.inputmethod.subtype.StylePair

/** The real service and composing editor, with synthetic hardware identity and Android selection.
 * This cannot verify OEM dispatch, remote InputConnection timing or actual system callbacks. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], shadows = [DirectBootImeLifecycleTest.SubtypeShadow::class])
class CustomLanguageSwitchImeTest : HangulTapFixture() {
    private val store = CustomLanguageSwitchSettings
    private val fn = SwitchKey(403, 251, 257, "titan2elite_qwerty", false, "f".repeat(64))
    private val imm get() = app.getSystemService(InputMethodManager::class.java)
    private val bar get() = field("candidatesBarController").get(service) as CandidatesBarController
    private val modifiers get() = field("modifierStateController").get(service) as ModifierStateController
    private lateinit var korean: InputMethodSubtype
    private lateinit var english: InputMethodSubtype
    private lateinit var third: InputMethodSubtype
    private lateinit var catalog: ActiveStyles
    private val requests = mutableListOf<InputMethodSubtype>()
    private var respond = true
    private var fail = false
    private var keyboard = fn
    private var selectionReadable = true
    private var selectionReads = 0

    @Before fun connectPlatform() {
        SettingsManager.setKeyboardLayoutAutoByLocale(app, true)
        SettingsManager.setToastOnLayoutSwitchEnabled(app, false)
        SettingsManager.setCustomInputStyles(app, "ko_KR:$layout")
        korean = requireNotNull(imm.currentInputMethodSubtype)
        english = InputMethodSubtype.InputMethodSubtypeBuilder()
            .setSubtypeLocale("en_US").setSubtypeMode("keyboard").build()
        third = InputMethodSubtype.InputMethodSubtypeBuilder()
            .setSubtypeLocale("de_DE").setSubtypeMode("keyboard").build()
        val list = listOf(korean, third, english)
        DirectBootImeLifecycleTest.SubtypeShadow.enabled = list
        shadowOf(imm).setInputMethodInfoList(listOf(
            InputMethodInfo(app.packageName, service.javaClass.name, "Plektra", null)))
        catalog = InputStylePairResolver(app).resolve("self", list)
        val platform = object : LanguageSwitchPlatform {
            override fun identify(event: KeyEvent) = keyboard.takeIf { SwitchKey.physical(event) && it.matches(event) }
            override fun active() = catalog
            override fun current(): InputMethodSubtype? {
                selectionReads++
                return if (selectionReadable) imm.currentInputMethodSubtype else null
            }
            override fun select(imeId: String, target: InputMethodSubtype) {
                assertEquals("self", imeId)
                requests += target
                if (fail) throw IllegalStateException("simulated failure")
                if (respond) shadowOf(imm).setCurrentInputMethodSubtype(target)
            }
        }
        val session = LanguageSwitchSession(service, Handler(Looper.getMainLooper()), platform)
        field("languageSwitch").set(service, session)
        store.setPair(app, StylePair(catalog.identify(korean), catalog.identify(english)))
        assertTrue(store.register(app, fn))
        store.setEnabled(app, true)
        session.reload()
        assertTrue(store.read(app).enabled)
    }

    private fun fnDown(device: Int = 0, key: SwitchKey = fn): KeyEvent {
        time += 120
        return hardwareEdge(key.code, time, device = device, scan = key.scan, flags = 12)
            .also { service.onKeyDown(it.keyCode, it) }
    }

    private fun release(event: KeyEvent, duration: Long = 45) = up(event, duration, 12)
    private fun tap() = release(fnDown())

    @Test fun iconWriteDuringFnPressPreservesCompositionAndExactlyOneSwitch() {
        keys("rksk")
        val down = fnDown()
        val connection = service.currentInputConnection
        val binding = store.read(app)
        assertTrue(SettingsManager.getPreferences(app).edit()
            .putString(SettingsManager.KEY_APP_ICON_VARIANT, "open_blue").commit())
        assertSame(connection, service.currentInputConnection)
        assertEquals(binding, store.read(app))
        assertEquals(korean, imm.currentInputMethodSubtype)
        assertTrue(requests.isEmpty())
        editor.expect("가나", "나")
        release(down)
        assertEquals(listOf(english), requests)
        editor.expect("가나")
    }

    @Test fun launcherPreferencesDoNotClearTapPairOrModifier() {
        val prefs = SettingsManager.getPreferences(app)
        val connection = service.currentInputConnection
        keys("r")
        prefs.edit().putString(SettingsManager.KEY_APP_ICON_VARIANT, "closed_blue").commit()
        keys("r")
        editor.expect("ㄲ", "ㄲ")
        modifiers.shiftOneShot = true
        prefs.edit().putString(SettingsManager.KEY_APP_ICON_VARIANT, "kr").commit()
        assertTrue(modifiers.shiftOneShot)
        assertSame(connection, service.currentInputConnection)
        assertEquals(korean, imm.currentInputMethodSubtype)
        assertTrue(requests.isEmpty())
        editor.expect("ㄲ", "ㄲ")
    }

    @Test fun displayChangeDuringFnDownPreservesEditorUntilTheSingleRequestedSwitch() {
        keys("rksk")
        val pending = fnDown()
        val connection = service.currentInputConnection
        val registration = store.read(app)
        SettingsManager.setAppLanguageTag(app, "ko")
        assertEquals("앱 표시 언어", service.imeStrings.getString(R.string.app_language_title))
        assertSame(connection, service.currentInputConnection)
        assertEquals(registration, store.read(app))
        assertEquals(korean, imm.currentInputMethodSubtype)
        assertTrue(requests.isEmpty())
        editor.expect("가나", "나")
        release(pending)
        assertEquals(listOf(english), requests)
        editor.expect("가나")
    }

    @Test fun uiLanguageDoesNotInterruptDoubleTapOrResetModifiersAndDictionaries() {
        val originalLocales = service.resources.configuration.locales
        val suggestions = field("suggestionController").get(service)
        val repository = suggestions.javaClass.getDeclaredField("dictionaryRepository").apply { isAccessible = true }
        val dictionary = repository.get(suggestions)
        keys("r")
        SettingsManager.setAppLanguageTag(app, "en")
        keys("r")
        editor.expect("ㄲ", "ㄲ")
        modifiers.shiftOneShot = true
        SettingsManager.setAppLanguageTag(app, "ko")
        assertTrue(modifiers.shiftOneShot)
        editor.expect("ㄲ", "ㄲ")
        assertEquals(originalLocales, service.resources.configuration.locales)
        assertEquals(korean, imm.currentInputMethodSubtype)
        assertEquals(layout, LayoutMappingRepository.bundledLayoutName)
        assertSame(dictionary, repository.get(suggestions))
        assertTrue(requests.isEmpty())
    }

    @Test fun mountedLanguageButtonAndModeMessageFollowUiWithoutSwitchingLayout() {
        showKeyboard()
        val button = bar.getInputView().descendants.filterIsInstance<TextView>().first { it.text.toString() == "KO" }
        val connection = service.currentInputConnection
        val keyboardView = bar.letterView()
        keys("rk")
        SettingsManager.setAppLanguageTag(app, "ko")
        assertEquals("입력 언어 전환", button.contentDescription.toString())
        assertTrue(ViewCompat.getStateDescription(button).toString().startsWith("입력 언어 "))
        assertEquals("화면 키보드로 전환했습니다",
            SoftwareKeyboardModeActions.labelFor(service, SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL))
        surface("KO", layout)
        editor.expect("가", "가")
        SettingsManager.setAppLanguageTag(app, "en")
        assertEquals("Switch language", button.contentDescription.toString())
        SettingsManager.setAppLanguageTag(app, null)
        assertSame(service.resources, service.imeStrings)
        assertSame(connection, service.currentInputConnection)
        assertSame(keyboardView, bar.letterView())
        editor.expect("가", "가")
        assertTrue(requests.isEmpty())
    }

    @Test fun fnMixedShortcutUsesItsOwnSpacingAfterLanguageChange() {
        SettingsManager.setPrefixlessEnabled(app, true)
        assertTrue(SettingsManager.editSnippet(app, emptyMap(), null, "ㄴEmail", "mixed", true, false))
        keys("s")
        tap()
        assertEquals(listOf(english), requests)
        keys("email")
        press(KeyEvent.KEYCODE_SPACE)
        editor.expect("mixed")
    }

    @Test fun fnCarriesOnlyVerifiedDirectInputIntoAnEnglishSnippet() {
        SettingsManager.setPrefixlessEnabled(app, true)
        assertTrue(SettingsManager.editSnippet(app, emptyMap(), null, "ㄴEmail", "mixed", true))
        keys("s")
        tap()
        editor.expect("ㄴ")
        assertEquals(listOf(english), requests)
        keys("email")
        press(KeyEvent.KEYCODE_SPACE)
        editor.expect("mixed ")
    }

    @Test fun ctrlSpaceChangesStyleWithoutExpandingTheFirstPartOfAMixedKey() {
        SettingsManager.setPrefixlessEnabled(app, true)
        assertTrue(SettingsManager.editSnippet(app, emptyMap(), null, "ㄴ", "short", true))
        assertTrue(SettingsManager.editSnippet(app, SettingsManager.getSnippets(app), null, "ㄴemail", "long", true))
        SettingsManager.setCtrlSpaceLayoutSwitchEnabled(app, true)
        keys("s")
        press(KeyEvent.KEYCODE_SPACE, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        editor.expect("ㄴ")
        switchTo(third)
        keys("email")
        press(KeyEvent.KEYCODE_SPACE)
        editor.expect("long ")
    }

    @Test fun measuredKeyDoesNotFinishOnDownAndOnlyChangesLanguageOnce() {
        keys("rksk")
        val event = fnDown()
        editor.expect("가나", "나")
        service.onKeyDown(event.keyCode, event)
        assertTrue(requests.isEmpty())
        repeat(2) { release(event, 93) }
        editor.expect("가나")
        assertEquals(listOf(english), requests)
        assertEquals("qwerty", LayoutMappingRepository.bundledLayoutName)
        tap()
        assertEquals(listOf(english, korean), requests)
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("가")
        assertEquals(1, editor.ordinaryDeletes)
    }

    @Test fun heldKeyAndCanceledTapLeaveCompositionOpen() {
        keys("rk")
        release(fnDown(), 300)
        editor.expect("가", "가")
        val held = fnDown()
        service.onKeyLongPress(fn.code, held)
        release(held)
        up(fnDown(), 40, KeyEvent.FLAG_CANCELED or 12)
        editor.expect("가", "가")
        assertTrue(requests.isEmpty())
    }

    @Test fun firstTapCannotSurviveALanguageRoundTrip() {
        keys("r")
        tap()
        tap()
        keys("r")
        editor.expect("ㄱㄱ", "ㄱ")
    }

    @Test fun switchDuringHeldSecondTapDoesNotStealItsPreviewOrLongPress() {
        keys("dkq")
        val second = down(q)
        editor.expect("아ㅃ", "아ㅃ")
        release(fnDown())
        assertTrue(requests.isEmpty())
        editor.expect("아ㅃ", "아ㅃ")
        up(second, 195)
        tap()
        editor.expect("아ㅃ")
        shadowOf(Looper.getMainLooper()).idleFor(600, TimeUnit.MILLISECONDS)
        editor.expect("아ㅃ")
    }

    @Test fun oldStyleTimerAndWordHistoryCannotReopenAfterSwitch() {
        keys("gkrry")
        tap()
        tap()
        shadowOf(Looper.getMainLooper()).idleFor(600, TimeUnit.MILLISECONDS)
        editor.expect("하꾜")
        keys("sk")
        repeat(2) { press(KeyEvent.KEYCODE_DEL) }
        editor.expect("하꾜")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("하")
    }

    @Test fun heldOtherKeyCancelsAndDoesNotSuppressTheLetter() {
        val key = fnDown()
        keys("r")
        release(key, 180)
        assertTrue(requests.isEmpty())
        editor.expect("ㄱ", "ㄱ")
    }

    @Test fun inactiveOrReplacedBindingCannotConsumeAnOldAction() {
        store.setEnabled(app, false)
        tap()
        store.setEnabled(app, true)
        val old = fnDown()
        store.register(app, null)
        release(old)
        tap()
        keyboard = fn.copy(code = KeyEvent.KEYCODE_F7, scan = 65, profile = "other", external = true)
        assertTrue(store.register(app, keyboard))
        store.setEnabled(app, true)
        tap()
        assertTrue(requests.isEmpty())
        release(fnDown(9, keyboard))
        assertEquals(listOf(english), requests)
    }

    @Test fun sameCodesOnDifferentKeyboardOrConnectionCannotCompleteATap() {
        keyboard = fn.copy(fingerprint = "e".repeat(64))
        tap()
        keyboard = fn
        val key = fnDown()
        field("mStartedInputConnection").set(service, HangulTestEditor())
        field("mInputConnection").set(service, HangulTestEditor())
        release(key)
        start()
        val restarted = fnDown()
        start(editor, restarting = true)
        release(restarted)
        val replaced = fnDown()
        start()
        release(replaced)
        editor.expect("")
        assertTrue(requests.isEmpty())
    }

    @Test fun changedCursorOrPreferenceInvalidatesTap() {
        val first = fnDown()
        service.onUpdateSelection(0, 0, 1, 1, -1, -1)
        release(first)
        val second = fnDown()
        SettingsManager.setLongPressThreshold(app, 600L)
        release(second)
        assertTrue(requests.isEmpty())
    }

    @Test fun manualModifiersAndNavHavePriorityButUserCapsLockSurvives() {
        modifiers.ctrlOneShot = true
        assertFalse(service.permitsSwitchKey(fn.code))
        modifiers.ctrlOneShot = false
        modifiers.altOneShot = true
        assertFalse(service.permitsSwitchKey(fn.code))
        modifiers.altOneShot = false
        modifiers.shiftOneShot = true
        assertFalse(service.permitsSwitchKey(fn.code))
        modifiers.shiftOneShot = false
        modifiers.ctrlPhysicallyPressed = true
        assertFalse(service.permitsSwitchKey(fn.code))
        modifiers.ctrlPhysicallyPressed = false
        modifiers.altLatchActive = true
        assertFalse(service.permitsSwitchKey(fn.code))
        modifiers.altLatchActive = false
        SettingsManager.setNavModeEnabled(app, true)
        val nav = field("navModeController").get(service) as NavModeController
        nav.enterNavMode()
        assertFalse(service.permitsSwitchKey(fn.code))
        nav.exitNavMode()
        modifiers.capsLockEnabled = true
        tap()
        assertEquals(listOf(english), requests)
        assertTrue(modifiers.capsLockEnabled)
    }

    @Test fun ctrlTapBAndPStillInvokeBothBuiltInCommandsWithTheSwitchEnabled() {
        SettingsManager.setCtrlTapLatches(app, false)
        SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL)
        SettingsManager.setSoftwareKeyboardModeToggleToastsEnabled(app, false)
        start()
        press(KeyEvent.KEYCODE_CTRL_LEFT)
        assertTrue(modifiers.ctrlOneShot)
        press(KeyEvent.KEYCODE_B)
        assertEquals(SettingsManager.SoftwareKeyboardMode.FORCE_HARDWARE,
            SettingsManager.resolveEffectiveSoftwareKeyboardMode(app))
        val previous = SettingsManager.getStatusBarPresentationMode(app)
        press(KeyEvent.KEYCODE_CTRL_LEFT)
        press(KeyEvent.KEYCODE_P)
        assertNotEquals(previous, SettingsManager.getStatusBarPresentationMode(app))
        assertTrue(requests.isEmpty())
        editor.expect("")
    }

    @Test fun replacingTheEditorCancelsTheOldTimeoutAndCannotEditNewText() {
        respond = false
        tap()
        start()
        keys("r")
        shadowOf(imm).setCurrentInputMethodSubtype(english)
        shadowOf(Looper.getMainLooper()).idleFor(1100, TimeUnit.MILLISECONDS)
        editor.expect("ㄱ", "ㄱ")
        assertEquals(listOf(english), requests)
    }

    @Test fun newNavMappingOrMappedLayoutKeyPreventsTakingTheDedicatedKey() {
        catalog = catalog.copy(mappedKeys = catalog.mappedKeys + fn.code)
        tap()
        assertTrue(requests.isEmpty())
        catalog = catalog.copy(mappedKeys = emptySet())
        @Suppress("UNCHECKED_CAST")
        val map = field("ctrlKeyMap").get(service) as MutableMap<Int, rocks.pkb.plektra.data.mappings.KeyMappingLoader.CtrlMapping>
        map[fn.code] = rocks.pkb.plektra.data.mappings.KeyMappingLoader.CtrlMapping("action", "copy")
        assertFalse(service.permitsSwitchKey(fn.code))
    }

    @Test fun otherSelectionDuringRequestWinsOverTheRequestedTarget() {
        respond = false
        tap()
        val saved = SettingsManager.getKeyboardLayout(app)
        switchTo(third)
        assertEquals("qwertz", LayoutMappingRepository.bundledLayoutName)
        assertEquals(saved, SettingsManager.getKeyboardLayout(app))
        assertEquals(listOf(english), requests)
    }

    @Test fun ctrlSpaceStillCyclesThroughThirdStyleAndCustomTapReturnsToFirst() {
        SettingsManager.setCtrlSpaceLayoutSwitchEnabled(app, true)
        press(KeyEvent.KEYCODE_SPACE, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        assertEquals(third, imm.currentInputMethodSubtype)
        assertTrue(requests.isEmpty())
        switchTo(third)
        tap()
        assertEquals(listOf(korean), requests)
    }

    @Test fun missingSecondStyleDoesNotFallbackToCycling() {
        val event = fnDown()
        catalog = catalog.copy(styles = catalog.styles.filterValues { it != english })
        release(event)
        tap()
        assertTrue(requests.isEmpty())
        assertEquals(korean, imm.currentInputMethodSubtype)
    }

    @Test fun regularButtonSystemFnAndShortcutUseConfirmedStylesWithoutWritingTheGlobalLayout() {
        DirectBootImeLifecycleTest.SubtypeShadow.enabled = listOf(korean, english)
        SettingsManager.setKeyboardLayoutAutoByLocale(app, false)
        SettingsManager.setKeyboardLayout(app, layout)
        SettingsManager.setCtrlSpaceLayoutSwitchEnabled(app, true)
        SettingsManager.setAltEnterLayoutSwitchEnabled(app, true)
        SettingsManager.setAltShiftLayoutSwitchEnabled(app, true)
        SettingsManager.setAltSpacePreviousLanguageEnabled(app, true)
        assertTrue(OrdinaryChoice.save(app, OrdinaryChoice.Follow))
        showKeyboard()
        fun verify(en: Boolean) {
            assertEquals(if (en) english else korean, imm.currentInputMethodSubtype)
            if (en) surface("EN", "qwerty") else surface("KO", layout)
            assertEquals(layout, SettingsManager.getKeyboardLayout(app))
            assertFalse(SettingsManager.isKeyboardLayoutAutoByLocale(app))
            assertEquals(OrdinaryChoice.Follow, OrdinaryChoice.read(app))
        }
        requireNotNull(bar.onLanguageSwitchRequested).invoke()
        verify(true)
        keys("rk")
        editor.expect("rk")
        switchTo(korean)
        verify(false)
        // KeyEvent timestamps in the hardware fixture do not advance the button's Handler.
        shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
        tap()
        assertEquals(listOf(english), requests)
        verify(true)
        press(KeyEvent.KEYCODE_SPACE, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        verify(false)
        press(KeyEvent.KEYCODE_ENTER, KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON)
        verify(true)
        press(KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON)
        verify(false)
        shadowOf(Looper.getMainLooper()).idleFor(350, TimeUnit.MILLISECONDS)
        press(KeyEvent.KEYCODE_SPACE, KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON)
        verify(true)
        switchTo(korean)
        keys("rk")
        editor.expect("rk가", "가")
    }

    @Test fun fnAt299msAfterLanguageButtonIsStillProtected() = checkButtonGuard(299L, false)

    @Test fun fnAt300msAfterLanguageButtonSwitchesExactlyOnce() = checkButtonGuard(300L, true)

    private fun checkButtonGuard(elapsed: Long, allow: Boolean) {
        DirectBootImeLifecycleTest.SubtypeShadow.enabled = listOf(korean, english)
        SettingsManager.setKeyboardLayoutAutoByLocale(app, false)
        SettingsManager.setKeyboardLayout(app, layout)
        assertTrue(OrdinaryChoice.save(app, OrdinaryChoice.Follow))
        showKeyboard()
        requireNotNull(bar.onLanguageSwitchRequested).invoke()
        surface("EN", "qwerty")
        assertEquals(english, imm.currentInputMethodSubtype)
        val start = SystemClock.uptimeMillis()
        shadowOf(Looper.getMainLooper()).idleFor(elapsed, TimeUnit.MILLISECONDS)
        assertEquals(elapsed, SystemClock.uptimeMillis() - start)
        release(fnDown(), duration = 45)
        val selected = if (allow) korean else english
        assertEquals(if (allow) listOf(korean) else emptyList(), requests)
        assertEquals(selected, imm.currentInputMethodSubtype)
        notifyOnly(selected)
        notifyOnly(selected)
        if (allow) surface("KO", layout) else surface("EN", "qwerty")
        keys("rk")
        bar.letterView().touchKey("r")
        bar.letterView().touchKey("k")
        if (allow) editor.expect("가가", "가") else editor.expect("rkrk")
        assertEquals(if (allow) 1 else 0, requests.size)
        assertEquals(layout, SettingsManager.getKeyboardLayout(app))
        assertFalse(SettingsManager.isKeyboardLayoutAutoByLocale(app))
        assertEquals(OrdinaryChoice.Follow, OrdinaryChoice.read(app))
    }

    private fun activeExtras(): List<String> {
        val controller = field("suggestionController").get(service)
        val method = controller.javaClass.getDeclaredMethod("activeExtraLocales").apply { isAccessible = true }
        return (method.invoke(controller) as List<*>).map { (it as java.util.Locale).toLanguageTag() }
    }

    @Test fun fixedLettersDoNotSelectDictionariesBeforeLanguageConfirmation() {
        SettingsManager.setExperimentalSuggestionsEnabled(app, true)
        SettingsManager.setKeyboardLayoutAutoByLocale(app, false)
        SettingsManager.setKeyboardLayout(app, "azerty")
        SettingsManager.setAdditionalSuggestionLocalesForInputStyle(app, "ko", layout, listOf("de-DE"))
        SettingsManager.setAdditionalSuggestionLocalesForInputStyle(app, "ko", "qwerty", listOf("fr-FR"))
        SettingsManager.setAdditionalSuggestionLocalesForInputStyle(app, "en_US", "qwerty", listOf("it-IT"))
        val pin = OrdinaryChoice.Fixed("qwerty", true)
        assertTrue(OrdinaryChoice.save(app, pin))
        showKeyboard()
        assertEquals(listOf("de-DE"), activeExtras())
        respond = false
        tap()
        assertEquals(listOf(english), requests)
        notifyOnly(english)
        assertEquals(listOf("de-DE"), activeExtras())
        switchTo(english)
        notifyOnly(korean)
        shadowOf(Looper.getMainLooper()).idleFor(1100, TimeUnit.MILLISECONDS)
        surface("EN", "qwerty")
        assertEquals(listOf("it-IT"), activeExtras())
        start()
        assertEquals(listOf("it-IT"), activeExtras())
        assertEquals(pin, OrdinaryChoice.read(app))
        assertEquals("azerty", SettingsManager.getKeyboardLayout(app))
    }

    @Test fun silentButtonRequestDoesNotPublishItsTargetAndCannotOutliveAnEditor() {
        assertTrue(OrdinaryChoice.save(app, OrdinaryChoice.Follow))
        showKeyboard()
        service.onCycleRequested(korean, english, false)
        shadowOf(Looper.getMainLooper()).idleFor(1100, TimeUnit.MILLISECONDS)
        surface("KO", layout)
        service.onCycleRequested(korean, english, false)
        start()
        selectedOnly(english)
        shadowOf(Looper.getMainLooper()).idleFor(1100, TimeUnit.MILLISECONDS)
        assertEquals(layout, LayoutMappingRepository.bundledLayoutName)
        notifyOnly(english)
        assertEquals("qwerty", LayoutMappingRepository.bundledLayoutName)
        assertEquals(OrdinaryChoice.Follow, OrdinaryChoice.read(app))
    }

    @Test fun pinSurvivesFailedRequestCancelledTapAndLateCallback() {
        val pin = OrdinaryChoice.Fixed("qwerty", true)
        assertTrue(OrdinaryChoice.save(app, pin))
        showKeyboard()
        fail = true
        tap()
        surface("KO", "qwerty")
        fail = false
        respond = false
        val held = fnDown()
        release(held, 1500)
        assertEquals(1, requests.size)
        tap()
        notifyOnly(english)
        surface("KO", "qwerty")
        selectedOnly(english)
        bar.letterView().touchKey("r")
        surface("EN", "qwerty")
        switchTo(korean)
        notifyOnly(english)
        shadowOf(Looper.getMainLooper()).idleFor(1100, TimeUnit.MILLISECONDS)
        surface("KO", "qwerty")
        keys("k")
        editor.expect("rk")
        assertEquals(pin, OrdinaryChoice.read(app))
    }

    @Test fun failedSwitchDoesNotChangeTheSavedLayoutOrFinishComposition() {
        val initial = SettingsManager.getKeyboardLayout(app)
        keys("rk")
        fail = true
        tap()
        assertEquals(initial, SettingsManager.getKeyboardLayout(app))
        editor.expect("가", "가")
        assertEquals(layout, LayoutMappingRepository.bundledLayoutName)
        fail = false
        tap()
        editor.expect("가")
    }

    @Test fun confirmationByCallbackIsIdempotentAndStaleCallbacksCannotRevertNewTyping() {
        SettingsManager.setKeyboardLayout(app, layout)
        respond = false
        tap()
        tap()
        assertEquals(listOf(english), requests)
        assertEquals(layout, LayoutMappingRepository.bundledLayoutName)
        switchTo(english)
        assertEquals("qwerty", LayoutMappingRepository.bundledLayoutName)
        assertEquals(layout, SettingsManager.getKeyboardLayout(app))
        tap()
        switchTo(korean)
        keys("r")
        switchTo(korean)
        service.javaClass.getDeclaredMethod("onCurrentInputMethodSubtypeChanged", InputMethodSubtype::class.java)
            .apply { isAccessible = true }.invoke(service, english)
        editor.expect("ㄱ", "ㄱ")
        assertEquals(layout, LayoutMappingRepository.bundledLayoutName)
    }

    @Test fun timeoutDoesNotRetryAndNextPhysicalKeyReconcilesConfirmedSelection() {
        respond = false
        tap()
        shadowOf(Looper.getMainLooper()).idleFor(1100, TimeUnit.MILLISECONDS)
        assertEquals(listOf(english), requests)
        assertEquals(korean, imm.currentInputMethodSubtype)
        tap()
        shadowOf(imm).setCurrentInputMethodSubtype(english)
        keys("r")
        editor.expect("r")
        assertEquals("qwerty", LayoutMappingRepository.bundledLayoutName)
    }

    @Test fun manualScreenLayoutAndAutoMappingSettingArePreserved() {
        SettingsManager.setKeyboardLayoutAutoByLocale(app, false)
        SettingsManager.setKeyboardLayout(app, "qwerty")
        switchTo(korean)
        tap()
        tap()
        assertEquals(layout, LayoutMappingRepository.bundledLayoutName)
        assertFalse(SettingsManager.isKeyboardLayoutAutoByLocale(app))
        assertEquals("qwerty", SettingsManager.getKeyboardLayout(app))
        assertEquals("qwerty", rocks.pkb.plektra.inputmethod.subtype.AdditionalSubtypeUtils.resolveActiveLayout(
            app.assets, app, imm.currentInputMethodSubtype))
    }

    @Test fun keyboardAndLanguageLabelChangeOnlyOnAndroidConfirmation() {
        SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL)
        start()
        service.setInputView(service.onCreateInputView())
        service.onWindowShown()
        val button = TextView(app)
        val factory = LanguageButtonFactory()
        fun checkSelection(code: String, expected: String) {
            factory.refreshLanguageText(service, button)
            assertEquals(code, button.text.toString())
            assertEquals(expected, bar.letterView().layoutName)
        }
        respond = false
        keys("r")
        bar.letterView().touchKey("k")
        tap()
        checkSelection("KO", layout)
        editor.expect("가", "가")
        switchTo(english)
        checkSelection("EN", "qwerty")
        editor.expect("가")
    }

    @Test fun confirmedSwitchClearsBothSmartSpaceTrackers() {
        SettingsManager.setSpaceAfterPunctuation(app, "!")
        AutoSpaceTracker.markAutoSpace()
        DeferredPunctuationSpaceTracker.onTextCommitted(app, "!")
        assertTrue(DeferredPunctuationSpaceTracker.isPending())
        tap()
        assertFalse(AutoSpaceTracker.isPending())
        assertFalse(DeferredPunctuationSpaceTracker.isPending())
    }

    @Test fun lateSpeechResultCannotEditAfterLanguageRoundTrip() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val fake = ResolveInfo().apply {
            serviceInfo = ServiceInfo().apply {
                applicationInfo = app.applicationInfo
                packageName = app.packageName
                name = "MockRecognitionService"
            }
        }
        shadowOf(app.packageManager).addResolveInfoForIntent(Intent(RecognitionService.SERVICE_INTERFACE), fake)
        val consent = rocks.pkb.plektra.inputmethod.speech.SpeechConsent
        consent.confirm(app, consent.current(app))
        bar.onSpeechRecognitionRequested!!.invoke()
        shadowOf(Looper.getMainLooper()).idle()
        val recognizer = shadowOf(requireNotNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer()))
        recognizer.triggerOnReadyForSpeech(Bundle())
        tap()
        tap()
        recognizer.triggerOnResults(Bundle().apply {
            putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("late"))
        })
        assertEquals(listOf(english, korean), requests)
        editor.expect("")
        assertFalse(field("isSpeechRecognitionActive").getBoolean(service))
    }

    @Test fun protectedAndNonTextEditorsCannotSwitch() {
        for (type in listOf(InputType.TYPE_NULL, InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)) {
            start(type = type)
            assertFalse(service.permitsSwitchKey(fn.code))
        }
        start(action = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        tap()
        start(options = InputContextState.LITERAL_ENTRY_IME_OPTION)
        tap()
        SettingsManager.setRawModeApp(app, "plektra.hangul.test", true)
        start()
        tap()
        assertTrue(requests.isEmpty())
        assertFalse((field("inputContextState").get(service) as InputContextState).permitsLanguageSwitch(false))
    }

    private fun showKeyboard(
        mode: SettingsManager.StatusBarPresentationMode = SettingsManager.StatusBarPresentationMode.FULL_STATUS_BAR
    ) {
        SettingsManager.setStatusBarSlotLeft(app, "language")
        SettingsManager.setStatusBarSlotsLeft(app, listOf("language"))
        SettingsManager.setStatusBarPresentationMode(app, mode)
        SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL)
        start()
        service.setInputView(service.onCreateInputView())
        service.onWindowShown()
    }

    // Inspect the mounted button without manually refreshing the language label.
    private fun surface(code: String, physical: String, screen: String = physical) {
        assertEquals(physical, LayoutMappingRepository.bundledLayoutName)
        val view = bar.letterView()
        assertEquals(screen, view.layoutName)
        val compact = code == "KO" && physical == layout && screen == layout
        assertEquals(if (compact) "KO" else view.spacebarLabel, view.visualSpacebarLabel)
        val labels = bar.getInputView().descendants.filterIsInstance<TextView>()
            .map { it.text.toString() }.filter { it in setOf("KO", "EN", "DE") }.toSet()
        assertEquals(setOf(code), labels)
    }

    private fun notifyOnly(subtype: InputMethodSubtype) {
        service.javaClass.getDeclaredMethod("onCurrentInputMethodSubtypeChanged", InputMethodSubtype::class.java)
            .apply { isAccessible = true }.invoke(service, subtype)
    }

    private fun selectedOnly(subtype: InputMethodSubtype) {
        shadowOf(imm).setCurrentInputMethodSubtype(subtype)
    }

    private fun delayedTouchRoundTrip(mode: SettingsManager.StatusBarPresentationMode) {
        showKeyboard(mode)
        respond = false
        for (shape in SettingsManager.SoftwareKeyboardLayoutStyle.entries) {
            SettingsManager.setSoftwareKeyboardLayoutStyle(app, shape)
            start()
            service.onWindowShown()
            assertEquals(mode == SettingsManager.StatusBarPresentationMode.SLIM, bar.isSlimModeActive())
            assertEquals(shape.name, bar.letterView().layoutStyle.name)
            keys("rksk")
            tap()
            editor.expect("가나", "나")
            assertEquals("KO", bar.letterView().visualSpacebarLabel)
            selectedOnly(english)
            bar.letterView().touchKey("r")
            editor.expect("가나r")
            surface("EN", "qwerty")
            notifyOnly(english)
            keys("x")
            tap()
            selectedOnly(korean)
            bar.letterView().touchKey("r")
            surface("KO", layout)
            notifyOnly(korean)
            keys("k")
            bar.letterView().touchKey("s")
            keys("k")
            editor.expect("가나rx가나", "나")
        }
        assertEquals(List(4) { listOf(english, korean) }.flatten(), requests)
    }

    @Test fun fullBarRechecksBothDirectionsBeforeTouchAcrossFourShapes() =
        delayedTouchRoundTrip(SettingsManager.StatusBarPresentationMode.FULL_STATUS_BAR)

    @Test fun slimBarRechecksBothDirectionsBeforeTouchAcrossFourShapes() =
        delayedTouchRoundTrip(SettingsManager.StatusBarPresentationMode.SLIM)

    @Test fun touchWhileSelectionStillKoreanUsesKoreanAndNormalTypingDoesNotPoll() {
        showKeyboard()
        val before = selectionReads
        keys("r")
        bar.letterView().touchKey("k")
        assertEquals(before, selectionReads)
        respond = false
        tap()
        bar.letterView().touchKey("s")
        keys("k")
        editor.expect("가나", "나")
        switchTo(english)
        val after = selectionReads
        bar.letterView().touchKey("r")
        keys("x")
        editor.expect("가나rx")
        assertEquals(after, selectionReads)
    }

    @Test fun manualScreenLayoutSurvivesTouchConfirmationAndReturn() {
        SettingsManager.setKeyboardLayoutAutoByLocale(app, false)
        SettingsManager.setKeyboardLayout(app, "qwerty")
        showKeyboard()
        switchTo(korean)
        respond = false
        keys("rk")
        tap()
        selectedOnly(english)
        bar.letterView().touchKey("r")
        editor.expect("가r")
        surface("EN", "qwerty")
        tap()
        selectedOnly(korean)
        bar.letterView().touchKey("r")
        editor.expect("가rr")
        surface("KO", layout, "qwerty")
        assertFalse(SettingsManager.isKeyboardLayoutAutoByLocale(app))
        assertEquals("qwerty", SettingsManager.getKeyboardLayout(app))
    }

    @Test fun oldLetterAndAlternateCallbacksCannotEditAfterChangingLanguage() {
        showKeyboard()
        val old = requireNotNull(bar.letterView().listener)
        keys("rk")
        tap()
        old.onText("ㄱ")
        old.onBackspace()
        assertTrue(old.onKeyStroke(KeyEvent.KEYCODE_R, "ㄱ"))
        editor.expect("가")
        bar.letterView().touchKey("r")
        editor.expect("가r")
    }

    private fun pointerOn(key: String): (Int) -> Unit {
        val view = bar.letterView()
        val rect = requireNotNull(view.accessibilitySnapshotForResourceName("plektra_key_$key")).bounds
        val down = SystemClock.uptimeMillis()
        return { action ->
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                rect.exactCenterX(), rect.exactCenterY(), 0)
            try { assertTrue(view.dispatchTouchEvent(event)) } finally { event.recycle() }
        }
    }

    private fun touchAcrossSelection(key: String, wait: Long) {
        showKeyboard()
        respond = false
        keys("rk")
        tap()
        val send = pointerOn(key)
        send(MotionEvent.ACTION_DOWN)
        selectedOnly(english)
        shadowOf(Looper.getMainLooper()).idleFor(wait, TimeUnit.MILLISECONDS)
        send(MotionEvent.ACTION_UP)
        editor.expect("가")
        surface("EN", "qwerty")
        bar.letterView().touchKey("r")
        editor.expect("가r")
    }

    @Test fun touchAlreadyDownOnOldMapIsDiscardedOnce() = touchAcrossSelection("r", 25)
    @Test fun oldBackspaceHoldCannotDeleteOrRepeatOnNewMap() = touchAcrossSelection("backspace", 650)

    @Test fun ctrlSpaceSupersedesPendingFnAndLateEnglishCannotReplaceGerman() {
        showKeyboard()
        SettingsManager.setCtrlSpaceLayoutSwitchEnabled(app, true)
        respond = false
        keys("rksk")
        tap()
        press(KeyEvent.KEYCODE_SPACE, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        assertEquals(third, imm.currentInputMethodSubtype)
        notifyOnly(third)
        notifyOnly(english)
        surface("DE", "qwertz")
        keys("y")
        editor.expect("가나z")
        assertEquals(listOf(english), requests)
    }

    @Test fun ctrlSpaceWithFeatureOffStillCyclesAndUsesActualSelection() {
        store.setEnabled(app, false)
        showKeyboard()
        SettingsManager.setCtrlSpaceLayoutSwitchEnabled(app, true)
        press(KeyEvent.KEYCODE_SPACE, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        notifyOnly(third)
        notifyOnly(english)
        assertEquals(third, imm.currentInputMethodSubtype)
        surface("DE", "qwertz")
        keys("y")
        editor.expect("z")
        assertTrue(requests.isEmpty())
    }

    @Test fun newSystemChoiceAfterPairWinsEvenWithReverseNotificationOrder() {
        showKeyboard()
        tap()
        switchTo(third)
        notifyOnly(korean)
        notifyOnly(english)
        surface("DE", "qwertz")
        keys("y")
        editor.expect("z")
        switchTo(korean)
        keys("rk")
        notifyOnly(korean)
        editor.expect("z가", "가")
        surface("KO", layout)
        assertEquals(listOf(english), requests)
    }

    @Test fun callbackAheadOfSystemReadIsConfirmedWithoutRequestingAgain() {
        showKeyboard()
        respond = false
        keys("rk")
        tap()
        notifyOnly(english)
        editor.expect("가", "가")
        surface("KO", layout)
        selectedOnly(english)
        shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
        surface("EN", "qwerty")
        editor.expect("가")
        assertEquals(listOf(english), requests)
    }

    @Test fun temporaryLookupFailureDoesNotPublishUnverifiedChoice() {
        showKeyboard()
        keys("rk")
        selectionReadable = false
        notifyOnly(english)
        editor.expect("가", "가")
        surface("KO", layout)
        selectedOnly(english)
        selectionReadable = true
        shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
        surface("EN", "qwerty")
        editor.expect("가")
        assertTrue(requests.isEmpty())
    }

    @Test fun failedPairAndLateCallbackDoNotOverwriteANewerUserChoice() {
        showKeyboard()
        fail = true
        tap()
        switchTo(third)
        notifyOnly(english)
        shadowOf(Looper.getMainLooper()).idleFor(1200, TimeUnit.MILLISECONDS)
        surface("DE", "qwertz")
        assertEquals(listOf(english), requests)
    }

    @Test fun replacingEditorInvalidatesDeferredCallbackCheck() {
        showKeyboard()
        respond = false
        tap()
        notifyOnly(english)
        service.onFinishInput()
        start()
        keys("r")
        selectedOnly(english)
        shadowOf(Looper.getMainLooper()).idleFor(1200, TimeUnit.MILLISECONDS)
        editor.expect("ㄱ", "ㄱ")
        assertEquals(listOf(english), requests)
    }

    @Test fun rapidRoundTripsIgnoreEarlierNotificationsWithoutClosingNewWord() {
        showKeyboard()
        repeat(3) {
            tap()
            surface("EN", "qwerty")
            tap()
            surface("KO", layout)
        }
        keys("rk")
        notifyOnly(english)
        notifyOnly(korean)
        editor.expect("가", "가")
        assertEquals(6, requests.size)
    }

    private fun withLogicalModifier(enable: () -> Unit, active: () -> Boolean) {
        keys("rk")
        enable()
        val event = fnDown()
        editor.expect("가", "가")
        assertTrue(active())
        service.onKeyDown(fn.code, event)
        release(event)
        release(event)
        editor.expect("가", "가")
        assertTrue(active())
        assertTrue(requests.isEmpty())
    }

    @Test fun ctrlOneShotSurvivesRejectedFn() =
        withLogicalModifier({ modifiers.ctrlOneShot = true }, { modifiers.ctrlOneShot })

    @Test fun altOneShotSurvivesRejectedFn() =
        withLogicalModifier({ modifiers.altOneShot = true }, { modifiers.altOneShot })

    @Test fun shiftOneShotSurvivesRejectedFn() =
        withLogicalModifier({ modifiers.shiftOneShot = true }, { modifiers.shiftOneShot })

    @Test fun ctrlLockSurvivesRejectedFn() =
        withLogicalModifier({ modifiers.ctrlLatchActive = true }, { modifiers.ctrlLatchActive })

    @Test fun altLockSurvivesRejectedFn() =
        withLogicalModifier({ modifiers.altLatchActive = true }, { modifiers.altLatchActive })

    @Test fun lockedShiftLayerSurvivesRejectedFn() =
        withLogicalModifier({ field("shiftLayerLatched").setBoolean(service, true) },
            { field("shiftLayerLatched").getBoolean(service) })

    private fun heldChord(code: Int, held: () -> Boolean) {
        val modifier = down(code, device = 0)
        assertTrue(held())
        tap()
        assertTrue(held())
        up(modifier, 250)
        assertFalse(held())
        assertTrue(requests.isEmpty())
    }

    @Test fun realShiftChordReleasesOnlyOnShiftUp() =
        heldChord(KeyEvent.KEYCODE_SHIFT_LEFT) { modifiers.shiftPhysicallyPressed }

    @Test fun realCtrlChordReleasesOnlyOnCtrlUp() =
        heldChord(KeyEvent.KEYCODE_CTRL_LEFT) { modifiers.ctrlPhysicallyPressed }

    @Test fun realAltChordReleasesOnlyOnAltUp() =
        heldChord(KeyEvent.KEYCODE_ALT_LEFT) { modifiers.altPhysicallyPressed }

    @Test fun fnIsNotShieldedWhenOffUnregisteredOrFromDifferentKeyboard() {
        fun originalPath() {
            start()
            keys("rk")
            modifiers.ctrlOneShot = true
            tap()
            editor.expect("가")
            assertFalse(modifiers.ctrlOneShot)
        }
        store.setEnabled(app, false)
        originalPath()
        store.setEnabled(app, true)
        keyboard = fn.copy(fingerprint = "e".repeat(64))
        originalPath()
        keyboard = fn
        assertTrue(store.register(app, null))
        originalPath()
        assertTrue(requests.isEmpty())
    }

    @Test fun mixedDeletionStillReopensEachSyllableWithSwitchEnabled() {
        showKeyboard()
        keys("rk")
        bar.letterView().touchKey("s")
        keys("k")
        editor.expect("가나", "나")
        for (expected in listOf("가ㄴ", "가", "ㄱ", "")) {
            bar.letterView().touchKey("backspace")
            editor.expect(expected, expected.takeLast(1))
        }
        assertTrue(requests.isEmpty())
    }

    @Test fun kakaoShiftEnterRemainsANewlineWithSwitchEnabled() {
        start(type = 0x22c001, action = 0x1a000004)
        val info = requireNotNull(service.currentInputEditorInfo)
        info.packageName = "com.kakao.talk"
        service.onStartInput(info, false)
        keys("rk")
        press(KeyEvent.KEYCODE_ENTER, KeyEvent.META_SHIFT_ON)
        editor.expect("가\n")
        assertTrue(editor.actions.isEmpty())
        assertTrue(requests.isEmpty())
    }

    @Test fun smartAltOpeningQuoteStillReleasesAltAfterSwitch() {
        SettingsManager.setSmartAltOffAfterOpening(app, true)
        tap()
        val manager = field("alternateCharacterManager").get(service) as AlternateCharacterManager
        manager.addAltKeyMapping(KeyEvent.KEYCODE_K, "\"")
        modifiers.altLatchActive = true
        press(KeyEvent.KEYCODE_K)
        editor.expect("\"")
        assertFalse(modifiers.altLatchActive)
        assertEquals(listOf(english), requests)
    }

    @Test fun trackpadMotionCancelsTapWithoutFinishingKorean() {
        keys("rk")
        val event = fnDown()
        val motion = service.javaClass.getDeclaredMethod("processNativeTrackpadMotion",
            MotionEvent::class.java, String::class.java).apply { isAccessible = true }
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val e = MotionEvent.obtain(time, time + 10L, action, 900f, 800f, 0)
            e.source = InputDevice.SOURCE_TOUCHPAD
            try { assertEquals(true, motion.invoke(service, e, "test")) } finally { e.recycle() }
        }
        release(event)
        editor.expect("가", "가")
        assertTrue(requests.isEmpty())
    }

    @Test fun staleEnglishListenerCannotTypeOrStartAShortcutAfterSwitch() {
        showKeyboard()
        tap()
        val old = requireNotNull(bar.letterView().listener)
        tap()
        old.onText("r")
        old.onModifierKeyDown(KeyEvent.KEYCODE_CTRL_LEFT)
        old.onModifierKeyUp(KeyEvent.KEYCODE_CTRL_LEFT)
        old.onLanguageSwitch()
        editor.expect("")
        assertFalse(modifiers.ctrlOneShot)
        assertEquals(korean, imm.currentInputMethodSubtype)
        bar.letterView().touchKey("r")
        editor.expect("ㄱ", "ㄱ")
    }

    @Test fun englishTouchHeldAcrossEditorChangeCannotReachNewField() {
        showKeyboard()
        tap()
        val send = pointerOn("backspace")
        keys("x")
        val old = editor
        send(MotionEvent.ACTION_DOWN)
        service.onFinishInput()
        start(HangulTestEditor("new"))
        service.onWindowShown()
        shadowOf(Looper.getMainLooper()).idleFor(650, TimeUnit.MILLISECONDS)
        send(MotionEvent.ACTION_UP)
        old.expect("x")
        editor.expect("new")
        bar.letterView().touchKey("r")
        editor.expect("newr")
    }

    @Test fun ctrlTapThenFnThenBStillTogglesKeyboardExactlyOnce() {
        SettingsManager.setCtrlTapLatches(app, false)
        SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL)
        SettingsManager.setSoftwareKeyboardModeToggleToastsEnabled(app, false)
        start()
        press(KeyEvent.KEYCODE_CTRL_LEFT)
        assertTrue(modifiers.ctrlOneShot)
        tap()
        assertTrue(modifiers.ctrlOneShot)
        press(KeyEvent.KEYCODE_B)
        assertEquals(SettingsManager.SoftwareKeyboardMode.FORCE_HARDWARE,
            SettingsManager.resolveEffectiveSoftwareKeyboardMode(app))
        assertFalse(modifiers.ctrlOneShot)
        assertTrue(requests.isEmpty())
        editor.expect("")
    }

    @Test fun logicalBlockCannotTurnIntoSwitchIfClearedDuringPress() {
        keys("rk")
        modifiers.altOneShot = true
        val key = fnDown()
        modifiers.altOneShot = false
        release(key)
        editor.expect("가", "가")
        assertTrue(requests.isEmpty())
        tap()
        assertEquals(listOf(english), requests)
    }

    @Test fun deferredNotificationCannotMaskADifferentConfirmedSystemSelection() {
        showKeyboard()
        tap()
        notifyOnly(korean)
        selectedOnly(third)
        shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
        surface("DE", "qwertz")
        keys("y")
        editor.expect("z")
        assertEquals(listOf(english), requests)
    }

    private fun startSnippetField() {
        start(options = InputContextState.LITERAL_ENTRY_IME_OPTION + "," + InputContextState.SNIPPET_IME_OPTION)
        val info = requireNotNull(service.currentInputEditorInfo)
        info.packageName = app.packageName
        service.onStartInput(info, true)
    }

    @Test fun ownSnippetFieldAllowsFnWithoutEnablingSmartFeatures() {
        SettingsManager.setPrefixlessEnabled(app, true)
        assertTrue(SettingsManager.editSnippet(app, emptyMap(), null, "가", "unexpected", true))
        startSnippetField()
        keys("rk")
        tap()
        assertEquals(listOf(english), requests)
        press(KeyEvent.KEYCODE_SPACE)
        editor.expect("가 ")
        val state = field("inputContextState").get(service) as InputContextState
        assertTrue(state.shouldDisableSmartFeatures && state.shouldDisablePersonalizedLearning)
        assertFalse(state.permitsLanguageSwitch(false))
    }

    @Test fun ownSnippetFieldStillSupportsCtrlSpace() {
        SettingsManager.setCtrlSpaceLayoutSwitchEnabled(app, true)
        startSnippetField()
        keys("rk")
        press(KeyEvent.KEYCODE_SPACE, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        assertEquals(third, imm.currentInputMethodSubtype)
        editor.expect("가")
    }

    @Test fun snippetExceptionRequiresLivePackageAndBothMarkers() {
        startSnippetField()
        val info = requireNotNull(service.currentInputEditorInfo)
        info.packageName = "external"
        tap()
        info.packageName = app.packageName
        info.privateImeOptions = InputContextState.LITERAL_ENTRY_IME_OPTION
        tap()
        info.privateImeOptions = InputContextState.SNIPPET_IME_OPTION
        tap()
        assertTrue(requests.isEmpty())
    }

    private fun mixedKeyBeforeExistingWord(fnSwitch: Boolean) {
        SettingsManager.setPrefixlessEnabled(app, true)
        assertTrue(SettingsManager.editSnippet(app, emptyMap(), null, "ㄴemail", "mixed", true))
        SettingsManager.setCtrlSpaceLayoutSwitchEnabled(app, true)
        start(HangulTestEditor("문장").apply { setSelection(0, 0) })
        keys("s")
        if (fnSwitch) tap() else {
            press(KeyEvent.KEYCODE_SPACE, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
            switchTo(third)
        }
        keys("email")
        press(KeyEvent.KEYCODE_SPACE)
        editor.expect("mixed 문장")
        assertEquals(6, editor.caret)
    }

    @Test fun fnPreservesInsertionBeforeWord() = mixedKeyBeforeExistingWord(true)
    @Test fun ctrlSpacePreservesInsertionBeforeWord() = mixedKeyBeforeExistingWord(false)
}
