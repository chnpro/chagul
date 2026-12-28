package rocks.pkb.plektra

import android.content.Context
import android.provider.Settings
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowInputMethodManager
import rocks.pkb.plektra.core.suggestions.AndroidDictionaryRepository
import rocks.pkb.plektra.inputmethod.AutoCorrector
import rocks.pkb.plektra.inputmethod.OrdinaryChoice

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [33],
    qualifiers = "en-rUS-w411dp-h2400dp",
    shadows = [AutoCorrectSettingsScreenUiTest.SettingsImeShadow::class]
)
class AutoCorrectSettingsScreenUiTest {

    @Implements(InputMethodManager::class)
    class SettingsImeShadow : ShadowInputMethodManager() {
        companion object {
            var enabledImeInfos: List<InputMethodInfo> = emptyList()
            var enabledSubtypes: List<InputMethodSubtype> = emptyList()
        }

        @Implementation
        public override fun getEnabledInputMethodList(): List<InputMethodInfo> = enabledImeInfos

        @Implementation
        protected fun getEnabledInputMethodSubtypeList(
            info: InputMethodInfo?,
            allowsImplicitlySelectedSubtypes: Boolean
        ): List<InputMethodSubtype> = enabledSubtypes
    }

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var imm: InputMethodManager
    private lateinit var germanSubtype: InputMethodSubtype
    private lateinit var englishSubtype: InputMethodSubtype

    @Before
    fun setUp() {
        SettingsManager.getPreferences(context).edit().clear().commit()
        SettingsManager.setKeyboardLayoutAutoByLocale(context, false)
        SettingsManager.setKeyboardLayout(context, "qwertz")
        AutoCorrector.loadCorrections(context.assets, context)

        Settings.Secure.putString(
            context.contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD,
            ImeIdentity.imeId
        )

        imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        germanSubtype = InputMethodSubtype.InputMethodSubtypeBuilder()
            .setSubtypeLocale("de_DE")
            .setSubtypeMode("keyboard")
            .setSubtypeExtraValue("KeyboardLayoutSet=qwertz")
            .build()
        englishSubtype = InputMethodSubtype.InputMethodSubtypeBuilder()
            .setSubtypeLocale("en_US")
            .setSubtypeMode("keyboard")
            .setSubtypeExtraValue("KeyboardLayoutSet=qwerty")
            .build()
        val plektraInfo = InputMethodInfo(
            ImeIdentity.packageName,
            ImeIdentity.serviceClassName,
            "Plektra",
            null
        )
        SettingsImeShadow.enabledImeInfos = listOf(plektraInfo)
        shadowOf(imm).setInputMethodInfoList(listOf(plektraInfo))
        SettingsImeShadow.enabledSubtypes = listOf(germanSubtype)
        shadowOf(imm).setCurrentInputMethodSubtype(germanSubtype)
    }

    @After
    fun tearDown() {
        SettingsImeShadow.enabledImeInfos = emptyList()
        SettingsImeShadow.enabledSubtypes = emptyList()
        SettingsManager.getPreferences(context).edit().clear().commit()
    }

    private fun switchRowWithText(text: String): SemanticsMatcher =
        SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
            .and(hasText(text, substring = true))

    private fun languageSwitch(languageLabel: String): SemanticsMatcher =
        SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
            .and(hasContentDescription(languageLabel))

    @Test
    fun unsetListShowsEffectiveActiveLanguagesAndTogglingPreservesThem() {
        assertFalse(SettingsManager.hasExplicitAutoCorrectEnabledLanguages(context))

        compose.setContent { AutoCorrectSettingsScreen(onBack = {}) }
        compose.waitForIdle()

        val followRow = compose.onNode(
            switchRowWithText(context.getString(R.string.auto_correct_follow_active_languages_title))
        )
        val englishSwitch = compose.onNode(languageSwitch("English"))
        val germanSwitch = compose.onNode(languageSwitch("Deutsch"))
        val spanishSwitch = compose.onNode(languageSwitch("Español"))
        val plektraSwitch = compose.onNode(
            languageSwitch(context.getString(R.string.auto_correct_ricette_plektra_name))
        )

        // Automatic mode: active German + Ricette Plektra are shown as active, NOT English system locale.
        followRow.performScrollTo().assertIsOn()
        germanSwitch.performScrollTo().assertIsOn()
        plektraSwitch.performScrollTo().assertIsOn()
        englishSwitch.performScrollTo().assertIsOff()
        spanishSwitch.performScrollTo().assertIsOff()

        // Tapping another language starts from the effective languages and adds the tapped entry.
        spanishSwitch.performScrollTo().performClick()
        compose.waitForIdle()

        assertTrue(SettingsManager.hasExplicitAutoCorrectEnabledLanguages(context))
        assertEquals(
            setOf("de", "x-plektra", "es"),
            SettingsManager.getAutoCorrectEnabledLanguages(context)
        )
        followRow.performScrollTo().assertIsOff()
        germanSwitch.performScrollTo().assertIsOn()
        plektraSwitch.performScrollTo().assertIsOn()
        spanishSwitch.performScrollTo().assertIsOn()
        englishSwitch.performScrollTo().assertIsOff()

        // Turning "Follow" back ON clears the explicit list.
        followRow.performScrollTo().performClick()
        compose.waitForIdle()

        assertFalse(SettingsManager.hasExplicitAutoCorrectEnabledLanguages(context))
        followRow.assertIsOn()
        germanSwitch.performScrollTo().assertIsOn()
        plektraSwitch.performScrollTo().assertIsOn()
        spanishSwitch.performScrollTo().assertIsOff()

        // Turning "Follow" OFF pins the currently effective languages (de + x-plektra), NOT English system locale.
        followRow.performScrollTo().performClick()
        compose.waitForIdle()

        assertTrue(SettingsManager.hasExplicitAutoCorrectEnabledLanguages(context))
        assertEquals(
            setOf("de", "x-plektra"),
            SettingsManager.getAutoCorrectEnabledLanguages(context)
        )
        followRow.assertIsOff()
        germanSwitch.performScrollTo().assertIsOn()
        plektraSwitch.performScrollTo().assertIsOn()
        englishSwitch.performScrollTo().assertIsOff()
    }

    @Test
    fun automaticModeIncludesLanguagesAndCustomRuleSetsWithUserDefinedEntries() {
        SettingsManager.saveCustomAutoCorrections(context, "it", mapOf("grz" to "grazie"), editedTrigger = "grz")
        SettingsManager.saveCustomAutoCorrections(
            context,
            "work",
            mapOf("brb" to "be right back"),
            languageName = "Work"
        )
        AutoCorrector.loadCorrections(context.assets, context)

        compose.setContent { AutoCorrectSettingsScreen(onBack = {}) }
        compose.waitForIdle()

        val followRow = compose.onNode(
            switchRowWithText(context.getString(R.string.auto_correct_follow_active_languages_title))
        )
        val germanSwitch = compose.onNode(languageSwitch("Deutsch"))
        val italianSwitch = compose.onNode(languageSwitch("Italiano"))
        val spanishSwitch = compose.onNode(languageSwitch("Español"))
        val workSwitch = compose.onNode(languageSwitch("Work"))
        val plektraSwitch = compose.onNode(
            languageSwitch(context.getString(R.string.auto_correct_ricette_plektra_name))
        )

        // Automatic mode: active German + Ricette Plektra + Italian (custom entry grz) + Work custom set are ON.
        followRow.performScrollTo().assertIsOn()
        germanSwitch.performScrollTo().assertIsOn()
        plektraSwitch.performScrollTo().assertIsOn()
        italianSwitch.performScrollTo().assertIsOn()
        workSwitch.performScrollTo().assertIsOn()
        spanishSwitch.performScrollTo().assertIsOff()

        // Tapping another language preserves Italian & Work so custom rules stay active.
        spanishSwitch.performScrollTo().performClick()
        compose.waitForIdle()

        assertEquals(
            setOf("de", "x-plektra", "it", "work", "es"),
            SettingsManager.getAutoCorrectEnabledLanguages(context)
        )
        val grzReplacement = AutoCorrector.processText("grz ", locale = "de", context = context)
        val brbReplacement = AutoCorrector.processText("brb ", locale = "de", context = context)
        assertNotNull(grzReplacement)
        assertEquals("grazie", grzReplacement!!.second)
        assertNotNull(brbReplacement)
        assertEquals("be right back", brbReplacement!!.second)

        // Turning Follow back ON and OFF pins the same effective set without dropping Italian/Work.
        followRow.performScrollTo().performClick()
        compose.waitForIdle()
        followRow.performScrollTo().performClick()
        compose.waitForIdle()

        assertEquals(
            setOf("de", "x-plektra", "it", "work"),
            SettingsManager.getAutoCorrectEnabledLanguages(context)
        )
    }

    @Test
    fun automaticModeIgnoresAdditionalSuggestionLocalesWhenSuggestionsDisabled() {
        assertNull(OrdinaryChoice.read(context))
        assertFalse(SettingsManager.isKeyboardLayoutAutoByLocale(context))
        installTestDictionary(context, "en", "sample")
        assertTrue(AndroidDictionaryRepository.hasDictionaryForLocale(context, "en"))
        SettingsManager.setAdditionalSuggestionLocalesForInputStyle(
            context,
            "de_DE",
            "qwertz",
            listOf("en-US")
        )
        SettingsManager.setExperimentalSuggestionsEnabled(context, false)

        compose.setContent { AutoCorrectSettingsScreen(onBack = {}) }
        compose.waitForIdle()

        val followRow = compose.onNode(
            switchRowWithText(context.getString(R.string.auto_correct_follow_active_languages_title))
        )
        val englishSwitch = compose.onNode(languageSwitch("English"))
        val germanSwitch = compose.onNode(languageSwitch("Deutsch"))
        val plektraSwitch = compose.onNode(
            languageSwitch(context.getString(R.string.auto_correct_ricette_plektra_name))
        )

        // Suggestions disabled: stored additional suggestion locale 'en' must NOT be active.
        followRow.performScrollTo().assertIsOn()
        germanSwitch.performScrollTo().assertIsOn()
        plektraSwitch.performScrollTo().assertIsOn()
        englishSwitch.performScrollTo().assertIsOff()

        // Turning Follow OFF must NOT pin 'en'.
        followRow.performScrollTo().performClick()
        compose.waitForIdle()

        assertEquals(
            setOf("de", "x-plektra"),
            SettingsManager.getAutoCorrectEnabledLanguages(context)
        )
        englishSwitch.performScrollTo().assertIsOff()

        // Enabling suggestions activates 'en' for the matching global layout ('qwertz').
        followRow.performScrollTo().performClick()
        compose.waitForIdle()
        SettingsManager.setExperimentalSuggestionsEnabled(context, true)
        compose.waitForIdle()

        englishSwitch.performScrollTo().assertIsOn()

        // When global layout differs ('qwerty'), 'de_DE:qwertz' suggestion locales are not active.
        SettingsManager.setKeyboardLayout(context, "qwerty")
        compose.waitForIdle()

        englishSwitch.performScrollTo().assertIsOff()
    }

    @Test
    fun automaticModeIgnoresForeignCurrentImeSubtypeAndFallsBackToPlektraSubtypes() {
        Settings.Secure.putString(
            context.contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD,
            "com.google.android.inputmethod.latin/com.google.android.inputmethod.latin.LatinIME"
        )
        // Foreign keyboard is currently on English, while Plektra only has German enabled.
        shadowOf(imm).setCurrentInputMethodSubtype(englishSubtype)
        SettingsImeShadow.enabledSubtypes = listOf(germanSubtype)

        compose.setContent { AutoCorrectSettingsScreen(onBack = {}) }
        compose.waitForIdle()

        val followRow = compose.onNode(
            switchRowWithText(context.getString(R.string.auto_correct_follow_active_languages_title))
        )
        val englishSwitch = compose.onNode(languageSwitch("English"))
        val germanSwitch = compose.onNode(languageSwitch("Deutsch"))
        val plektraSwitch = compose.onNode(
            languageSwitch(context.getString(R.string.auto_correct_ricette_plektra_name))
        )

        followRow.performScrollTo().assertIsOn()
        germanSwitch.performScrollTo().assertIsOn()
        plektraSwitch.performScrollTo().assertIsOn()
        englishSwitch.performScrollTo().assertIsOff()

        followRow.performScrollTo().performClick()
        compose.waitForIdle()

        assertEquals(
            setOf("de", "x-plektra"),
            SettingsManager.getAutoCorrectEnabledLanguages(context)
        )
    }

    @Test
    fun additionalLanguagesFollowTheGermanStyleForAutoFollowAndAnExplicitLatinPin() {
        val pin = OrdinaryChoice.Fixed("qwerty", true)
        SettingsManager.setKeyboardLayout(context, "qwerty")
        SettingsManager.setAdditionalSuggestionLocalesForInputStyle(context, "de_DE", "qwertz", listOf("en-US"))
        SettingsManager.setAdditionalSuggestionLocalesForInputStyle(context, "de_DE", "qwerty", listOf("it-IT"))
        SettingsManager.setExperimentalSuggestionsEnabled(context, true)
        fun expect(extra: String) {
            assertEquals(setOf("de", "x-plektra", extra), resolveEffectiveAutoCorrectLanguages(context))
        }
        expect("it")
        SettingsManager.setKeyboardLayoutAutoByLocale(context, true)
        expect("en")
        SettingsManager.setKeyboardLayoutAutoByLocale(context, false)
        assertTrue(OrdinaryChoice.save(context, OrdinaryChoice.Follow))
        expect("en")
        assertTrue(OrdinaryChoice.save(context, pin))
        expect("en")
        SettingsManager.setExperimentalSuggestionsEnabled(context, false)
        assertEquals(setOf("de", "x-plektra"), resolveEffectiveAutoCorrectLanguages(context))
        assertEquals(pin, OrdinaryChoice.read(context))
        assertEquals(listOf("it-IT"),
            SettingsManager.getAdditionalSuggestionLocalesForInputStyle(context, "de_DE", "qwerty"))
    }
}
