package rocks.pkb.plektra.inputmethod

import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.widget.TextView
import androidx.core.view.ViewCompat
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.core.suggestions.AndroidDictionaryRepository
import rocks.pkb.plektra.backup.PreferenceValue
import rocks.pkb.plektra.backup.PreferenceValueType
import rocks.pkb.plektra.backup.PreferencesBackupHelper
import rocks.pkb.plektra.core.InputContextState
import rocks.pkb.plektra.data.layout.LayoutFileStore
import rocks.pkb.plektra.data.layout.LayoutMapping
import rocks.pkb.plektra.data.layout.LayoutMappingRepository
import rocks.pkb.plektra.inputmethod.statusbar.button.LanguageButtonFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class OrdinaryLayoutImeTest : HangulInputFixture() {
    private val korean get() = style("ko", layout)
    private val english get() = base("en_US") // No KeyboardLayoutSet on the standard English subtype.
    private val bar get() = field("candidatesBarController").get(service) as CandidatesBarController
    private val screen get() = bar.letterView()
    private fun base(locale: String) = InputMethodSubtype.InputMethodSubtypeBuilder()
        .setSubtypeLocale(locale).setSubtypeMode("keyboard").build()

    private fun mount() {
        SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL)
        start()
        service.setInputView(service.onCreateInputView())
        service.onWindowShown()
    }

    private fun legacy(saved: String) {
        SettingsManager.setKeyboardLayoutAutoByLocale(app, false)
        SettingsManager.setKeyboardLayout(app, saved)
        assertNull(OrdinaryChoice.read(app))
    }

    private fun choose(choice: OrdinaryChoice) {
        assertTrue(OrdinaryChoice.save(app, choice))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(choice, OrdinaryChoice.read(app))
    }

    private fun both(subtype: InputMethodSubtype, choice: OrdinaryChoice, effective: String, result: String) {
        val saved = if (effective == layout) "qwerty" else layout
        legacy(saved)
        choose(choice)
        switchTo(subtype)
        mount()
        assertEquals(effective, LayoutMappingRepository.bundledLayoutName)
        assertEquals(effective, screen.bundledLayoutName)
        assertEquals(effective, screen.layoutName)
        assertTrue(" · " in screen.spacebarLabel)
        val expectedSpace = if (subtype == korean && effective == layout) "KO" else screen.spacebarLabel
        assertEquals(expectedSpace, screen.visualSpacebarLabel)
        val span = if (result == "가") "가" else ""
        type("rk")
        editor.expect(result, span)
        start()
        service.onWindowShown()
        screen.touchKey("r")
        screen.touchKey("k")
        editor.expect(result, span)
        assertEquals(saved, SettingsManager.getKeyboardLayout(app))
        assertFalse(SettingsManager.isKeyboardLayoutAutoByLocale(app))
        assertEquals(choice, OrdinaryChoice.read(app))
        val button = TextView(service)
        LanguageButtonFactory().refreshLanguageText(service, button)
        assertEquals(if (subtype == korean) "KO" else "EN", button.text.toString())
        val description = requireNotNull(service.ordinaryLayout).description(service)
        assertTrue(ViewCompat.getStateDescription(button).toString().contains(description))
    }

    @Test fun followEnglishIgnoresPreviousDubeolsik() = both(english, OrdinaryChoice.Follow, "qwerty", "rk")
    @Test fun followKoreanIgnoresPreviousQwerty() = both(korean, OrdinaryChoice.Follow, layout, "가")
    @Test fun englishFixedQwerty() = both(english, OrdinaryChoice.Fixed("qwerty", true), "qwerty", "rk")
    @Test fun englishFixedDubeolsikIsLiteral() = both(english, OrdinaryChoice.Fixed(layout, true), layout, "ㄱㅏ")
    @Test fun koreanFixedDubeolsikComposes() = both(korean, OrdinaryChoice.Fixed(layout, true), layout, "가")
    @Test fun koreanFixedQwertyIsLatin() = both(korean, OrdinaryChoice.Fixed("qwerty", true), "qwerty", "rk")

    @Test fun oldOffRetainsSplitUntilExplicitChoiceThenSwitchesTogether() {
        legacy("qwerty")
        mount()
        assertEquals(screen.spacebarLabel, screen.visualSpacebarLabel)
        type("rk")
        screen.touchKey("r")
        screen.touchKey("k")
        editor.expect("가rk")
        assertNull(OrdinaryChoice.read(app))
        choose(OrdinaryChoice.Follow)
        screen.touchKey("r")
        type("k")
        editor.expect("가rk가", "가")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("가rkㄱ", "ㄱ")
        screen.touchKey("backspace")
        editor.expect("가rk")
        type("r")
        screen.touchKey("k")
        editor.expect("가rk가", "가")
        choose(OrdinaryChoice.Fixed("qwerty", true))
        type("r")
        screen.touchKey("k")
        editor.expect("가rk가rk")
        assertFalse(SettingsManager.isKeyboardLayoutAutoByLocale(app))
    }

    @Test fun currentAndroidSelectionWinsOnReconnectAndServiceRecreation() {
        legacy(layout)
        choose(OrdinaryChoice.Follow)
        shadowOf(app.getSystemService(InputMethodManager::class.java)).setCurrentInputMethodSubtype(english)
        start()
        type("rk")
        editor.expect("rk")
        service.onFinishInput()
        service.onUnbindInput()
        controller.destroy()
        createService()
        type("rk")
        editor.expect("rk")
        assertEquals(layout, SettingsManager.getKeyboardLayout(app))
        assertEquals(OrdinaryChoice.Follow, OrdinaryChoice.read(app))
    }

    @Test fun sharedAzertyAndFixedQwertyUseDifferentFirstKeys() {
        switchTo(style("es_ES", "azerty"))
        mount()
        assertNull(OrdinaryChoice.read(app))
        assertEquals("azerty", screen.layoutName)
        type("q")
        screen.touchKey("a")
        editor.expect("aa")
        choose(OrdinaryChoice.Fixed("qwerty", true))
        assertEquals("qwerty", screen.layoutName)
        type("q")
        screen.touchKey("q")
        editor.expect("aaqq")
    }

    @Test fun existingAutoOnAndDirectPreferenceNotificationsCannotSplitTheStyle() {
        mount()
        SettingsManager.setKeyboardLayoutAutoByLocale(app, true)
        SettingsManager.setKeyboardLayout(app, layout)
        SettingsManager.setKeyboardLayout(app, "qwerty")
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(OrdinaryChoice.read(app))
        assertEquals(layout, LayoutMappingRepository.bundledLayoutName)
        assertEquals(layout, screen.bundledLayoutName)
        assertEquals("KO", screen.visualSpacebarLabel)
        type("r")
        screen.touchKey("k")
        editor.expect("가", "가")
    }

    @Test fun localeAloneAndUnknownSelectionNeverAcquireKoreanComposition() {
        choose(OrdinaryChoice.Follow)
        switchTo(base("ko_KR"))
        type("rk")
        editor.expect("ㄱㅏ")
        val unknown = OrdinaryLayout.resolve(app, null)
        assertNull(unknown.subtype)
        assertFalse(HangulInputPolicy.supportsStyle(unknown.subtype))
        assertEquals(OrdinaryChoice.Follow, OrdinaryChoice.read(app))
    }

    @Test fun customShadowAndDeletionCannotTurnAPinIntoBundledApproval() {
        assertTrue(LayoutFileStore.saveLayout(app, layout, mapOf(
            KeyEvent.KEYCODE_R to LayoutMapping("ㄱ", "ㄲ"),
            KeyEvent.KEYCODE_K to LayoutMapping("ㅏ", "ㅏ")
        )))
        val custom = OrdinaryChoice.Fixed(layout, false)
        try {
            choose(custom)
            mount()
            assertNull(LayoutMappingRepository.bundledLayoutName)
            assertNull(screen.bundledLayoutName)
            assertEquals(screen.spacebarLabel, screen.visualSpacebarLabel)
            type("r")
            screen.touchKey("k")
            editor.expect("ㄱㅏ")
            assertFalse(OrdinaryChoice.save(app, OrdinaryChoice.Fixed(layout, true)))
        } finally {
            LayoutFileStore.deleteLayout(app, layout)
        }
        start()
        assertTrue(service.ordinaryLayout!!.unavailable)
        service.onWindowShown()
        assertEquals(screen.spacebarLabel, screen.visualSpacebarLabel)
        assertFalse(OrdinaryChoice.save(app, custom))
        assertEquals(custom, OrdinaryChoice.read(app))
        choose(OrdinaryChoice.Follow)
        type("rk")
        editor.expect("가", "가")
    }

    @Test fun explicitChoiceNeverChangesPasswordRawOrLiteralHandling() {
        choose(OrdinaryChoice.Fixed("qwerty", true))
        start(type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        assertNull(service.ordinaryLayout)
        type("rk")
        editor.expect("ㄱㅏ")
        start(options = InputContextState.LITERAL_ENTRY_IME_OPTION)
        type("rk")
        editor.expect("ㄱㅏ")
        SettingsManager.setRawModeApp(app, "plektra.hangul.test", true)
        start()
        type("rk")
        editor.expect("ㄱㅏ")
        SettingsManager.setRawModeApp(app, "plektra.hangul.test", false)
        start()
        type("rk")
        editor.expect("rk")
    }

    @Test fun restoredChoiceAffectsBothMountedKeyboardsWithoutWritingGlobalLayout() {
        legacy(layout)
        switchTo(english)
        mount()
        PreferencesBackupHelper.restorePreferences(app, mapOf("plektra_prefs" to mapOf(
            OrdinaryChoice.KEY to PreferenceValue(PreferenceValueType.STRING, OrdinaryChoice.Follow.encode())
        )))
        shadowOf(Looper.getMainLooper()).idle()
        type("r")
        screen.touchKey("k")
        editor.expect("rk")
        assertEquals(layout, SettingsManager.getKeyboardLayout(app))
    }

    @Test fun legacyManualSuggestionsUseTheGlobalKeyUntilFollowIsConfirmed() {
        legacy("qwerty")
        SettingsManager.setExperimentalSuggestionsEnabled(app, true)
        SettingsManager.setAdditionalSuggestionLocalesForInputStyle(app, "de_DE", "qwerty", listOf("it-IT"))
        SettingsManager.setAdditionalSuggestionLocalesForInputStyle(app, "de_DE", "qwertz", listOf("en-US"))
        val german = InputMethodSubtype.InputMethodSubtypeBuilder().setSubtypeLocale("de_DE")
            .setSubtypeMode("keyboard").setSubtypeExtraValue("KeyboardLayoutSet=qwertz").build()
        switchTo(german)
        mount()
        val provider = service.javaClass.getDeclaredMethod("getAdditionalSuggestionLocalesForActiveInputStyle")
            .apply { isAccessible = true }
        fun extras() = (provider.invoke(service) as List<*>).map { (it as java.util.Locale).toLanguageTag() }
        assertEquals(listOf("it-IT"), extras())
        choose(OrdinaryChoice.Follow)
        assertEquals(listOf("en-US"), extras())
        choose(OrdinaryChoice.Fixed("qwerty", true))
        start()
        assertEquals(listOf("en-US"), extras())
        assertFalse(AndroidDictionaryRepository.hasDictionaryForLocale(app, "zz"))
        SettingsManager.setAdditionalSuggestionLocalesForInputStyle(app, "de_DE", "qwertz", listOf("zz-ZZ"))
        // This is the configured language, not proof that a dictionary can be loaded.
        assertEquals(listOf("zz-ZZ"), extras())
        SettingsManager.setExperimentalSuggestionsEnabled(app, false)
        assertTrue(extras().isEmpty())
        assertEquals("qwerty", SettingsManager.getKeyboardLayout(app))
    }

    @Test fun onlyThePaintedSpaceOnOrdinaryFullPagesCanUseKo() {
        choose(OrdinaryChoice.Follow)
        switchTo(korean)
        mount()
        val view = screen
        val owner = CandidatesBarController::class.java.getDeclaredField("inputStatusBar")
            .apply { isAccessible = true }.get(bar)
        val snapshot = StatusBarController.StatusSnapshot(
            capsLockEnabled = false, shiftPhysicallyPressed = false, shiftOneShot = false,
            ctrlLatchActive = false, ctrlPhysicallyPressed = false, ctrlOneShot = false,
            ctrlLatchFromNavMode = false, altLatchActive = false, altPhysicallyPressed = false,
            altOneShot = false, symPage = 0
        )
        val configure = StatusBarController::class.java.getDeclaredMethod("configureSoftwareKeyboard",
            view.javaClass, snapshot.javaClass, android.view.inputmethod.InputConnection::class.java, Map::class.java)
            .apply { isAccessible = true }
        fun configurePage(state: StatusBarController.StatusSnapshot) {
            configure.invoke(owner, view, state, service.currentInputConnection, null)
        }
        fun spoken() = requireNotNull(screen.accessibilitySnapshotForResourceName("plektra_key_space")).label
        for (tag in listOf("en", "ko")) {
            SettingsManager.setAppLanguageTag(app, tag)
            for (page in listOf(0, 1, 2, 5)) {
                configurePage(snapshot.copy(symPage = page))
                assertEquals("KO", view.visualSpacebarLabel)
                assertTrue(view.spacebarLabel.startsWith("KO · "))
                assertEquals(if (tag == "ko") "스페이스바" else "Space", spoken())
            }
        }
        view.isEnabled = false
        val disabled = requireNotNull(screen.accessibilitySnapshotForResourceName("plektra_key_space"))
        assertFalse(disabled.enabled)
        assertEquals("사용할 수 없음", disabled.stateDescription)
        view.isEnabled = true
        view.symPageLabels = mapOf(KeyEvent.KEYCODE_SPACE to "★")
        assertEquals("★", spoken())
        configurePage(snapshot.copy(softwareCtrlPreviewActive = true,
            softwareCtrlPreviewLabels = mapOf(KeyEvent.KEYCODE_SPACE to "Action")))
        assertEquals(view.spacebarLabel + " · Action", spoken())
        for (pad in listOf(SoftwareKeypad.NUMBER, SoftwareKeypad.PHONE)) {
            configurePage(snapshot.copy(softwareKeypad = pad))
            assertEquals("␣", view.visualSpacebarLabel)
        }
        for (page in listOf(3, 4)) {
            configurePage(snapshot.copy(symPage = page))
            assertEquals(view.spacebarLabel, view.visualSpacebarLabel)
        }
        configurePage(snapshot.copy(clipboardOverlay = true))
        assertEquals(view.spacebarLabel, view.visualSpacebarLabel)
        configurePage(snapshot)
        for (style in listOf(null, base("ko_KR"), english)) {
            val plane = OrdinaryLayout.resolve(app, style)
            view.applyLetterPlane(plane, plane.screen)
            assertEquals(view.spacebarLabel, view.visualSpacebarLabel)
        }
        view.applyLetterPlane(null, layout)
        assertEquals(view.spacebarLabel, view.visualSpacebarLabel)
    }
}
