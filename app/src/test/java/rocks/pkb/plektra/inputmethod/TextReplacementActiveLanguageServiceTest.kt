package rocks.pkb.plektra.inputmethod

import android.content.Context
import android.os.Binder
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import rocks.pkb.plektra.AutoCorrectionSubstitutionStore
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.core.AutoSpaceTracker
import rocks.pkb.plektra.core.InputContextState
import rocks.pkb.plektra.core.suggestions.DictionaryRepository
import rocks.pkb.plektra.core.suggestions.SuggestionController
import java.lang.reflect.Proxy

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TextReplacementActiveLanguageServiceTest {

    private lateinit var context: Context
    private lateinit var serviceController: ServiceController<PhysicalKeyboardInputMethodService>
    private lateinit var service: PhysicalKeyboardInputMethodService
    private lateinit var imm: InputMethodManager
    private lateinit var editor: BufferInputConnection
    private lateinit var inputConnection: InputConnection
    private var eventTime = 1_000L

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        SettingsManager.getPreferences(context).edit().clear().commit()
        DeviceSpecific.clearTestOverrides()
        AutoSpaceTracker.clear()
        AutoCorrector.acceptLastCorrection()
        AutoCorrector.clearRejectedWords()

        SettingsManager.setAutoCapitalizeFirstLetter(context, false)
        SettingsManager.setAutoCapitalizeAfterPeriod(context, false)
        SettingsManager.setAutoCorrectEnabled(context, true)
        SettingsManager.setKeyboardLayoutAutoByLocale(context, false)
        SettingsManager.setKeyboardLayout(context, "qwertz")
        SettingsManager.setKeyboardLayoutList(context, listOf("qwertz"))
        SettingsManager.setToastOnLayoutSwitchEnabled(context, false)

        imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val shadowImm = shadowOf(imm)
        shadowImm.setInputMethodInfoList(
            listOf(
                InputMethodInfo(
                    context.packageName,
                    PhysicalKeyboardInputMethodService::class.java.name,
                    "Plektra",
                    null
                )
            )
        )
        val germanSubtype = subtype("de_DE", "qwertz")
        shadowImm.setCurrentInputMethodSubtype(germanSubtype)

        serviceController = Robolectric.buildService(PhysicalKeyboardInputMethodService::class.java).create()
        service = serviceController.get()
        service.window.window?.let { window ->
            window.attributes = window.attributes.apply { token = Binder() }
        }

        editor = BufferInputConnection()
        inputConnection = editor.asProxy()
        val editorInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            packageName = "rocks.pkb.plektra.test"
        }
        setField("mInputConnection", inputConnection)
        setField("mStartedInputConnection", inputConnection)
        setField("mInputEditorInfo", editorInfo)
        setField("isInputViewActive", true)
        setField("inputContextState", InputContextState.fromEditorInfo(editorInfo))
    }

    @After
    fun tearDown() {
        try {
            if (::serviceController.isInitialized) {
                serviceController.destroy()
            }
        } finally {
            DeviceSpecific.clearTestOverrides()
            AutoSpaceTracker.clear()
            AutoCorrector.acceptLastCorrection()
            AutoCorrector.clearRejectedWords()
        }
    }

    @Test
    fun hardwareKeysGermanActive_imPlusSpaceStaysImWithDefaultEnglishSystemLocale() {
        AutoCorrector.loadCorrections(context.assets, context)

        pressHardwareKey(KeyEvent.KEYCODE_I)
        pressHardwareKey(KeyEvent.KEYCODE_M)
        pressHardwareKey(KeyEvent.KEYCODE_SPACE)

        assertEquals("im ", editor.text)
    }

    @Test
    fun hardwareKeysGermanActive_imPlusSpaceStaysImEvenWhenEnglishEnabledInSettings() {
        SettingsManager.setAutoCorrectEnabledLanguages(context, setOf("de", "en", "x-plektra"))
        AutoCorrector.loadCorrections(context.assets, context)

        val suggestionController = getField<SuggestionController>(service, "suggestionController")
        val primaryRepository = getField<DictionaryRepository>(suggestionController, "dictionaryRepository")
        runBlocking {
            getField<Job?>(suggestionController, "currentLoadJob")?.join()
            primaryRepository.loadIfNeeded()
        }
        assertTrue(primaryRepository.isReady)

        pressHardwareKey(KeyEvent.KEYCODE_I)
        pressHardwareKey(KeyEvent.KEYCODE_M)
        pressHardwareKey(KeyEvent.KEYCODE_SPACE)

        assertEquals("im ", editor.text)
        assertFalse(primaryRepository.hasBaseVocabulary)

        // A foreign contraction requires a conclusive miss. Keep the original expectation
        // and supply a verified base only AFTER checking the no-dictionary boundary.
        val installed = rocks.pkb.plektra.installTestDictionary(context, "de", "im")
        try {
            suggestionController.reloadDictionaries()
            val loaded = awaitRepository(suggestionController)
            assertTrue(loaded.hasBaseVocabulary)
            assertTrue(loaded.getExactWordFrequency("im") > 0)
            assertEquals(0, loaded.getExactWordFrequency("dont"))
            assertEquals("im ", editor.text)

            pressHardwareKey(KeyEvent.KEYCODE_D)
            pressHardwareKey(KeyEvent.KEYCODE_O)
            pressHardwareKey(KeyEvent.KEYCODE_N)
            pressHardwareKey(KeyEvent.KEYCODE_T)
            pressHardwareKey(KeyEvent.KEYCODE_SPACE)

            assertEquals("im don't ", editor.text)
        } finally {
            installed.delete()
        }
    }

    @Test
    fun hardwareKeysEnglishActive_imPlusSpaceStillReplacesWithImContraction() {
        val englishSubtype = subtype("en_US", "qwerty")
        shadowOf(imm).setCurrentInputMethodSubtype(englishSubtype)
        invokeSubtypeChanged(englishSubtype)
        SettingsManager.setAutoCorrectEnabledLanguages(context, setOf("en", "x-plektra"))
        AutoCorrector.loadCorrections(context.assets, context)

        pressHardwareKey(KeyEvent.KEYCODE_I)
        pressHardwareKey(KeyEvent.KEYCODE_M)
        pressHardwareKey(KeyEvent.KEYCODE_SPACE)

        assertEquals("I'm ", editor.text)
    }

    @Test
    fun hardwareKeysGermanActive_userDefinedSubstitutionStillApplies() {
        assertFalse(SettingsManager.hasExplicitAutoCorrectEnabledLanguages(context))

        AutoCorrectionSubstitutionStore.addCustomSubstitution(
            context = context,
            languageCode = "de",
            trigger = "mfg",
            replacement = "Mit freundlichen Grüßen"
        )

        assertFalse(SettingsManager.hasExplicitAutoCorrectEnabledLanguages(context))

        pressHardwareKey(KeyEvent.KEYCODE_M)
        pressHardwareKey(KeyEvent.KEYCODE_F)
        pressHardwareKey(KeyEvent.KEYCODE_G)
        pressHardwareKey(KeyEvent.KEYCODE_SPACE)

        assertEquals("Mit freundlichen Grüßen ", editor.text)

        // A saved edit must survive a language switch without pinning the active languages.
        assertTrue(AutoCorrectionSubstitutionStore.addCustomSubstitution(context, "it", "perche", "local"))
        assertFalse(SettingsManager.hasExplicitAutoCorrectEnabledLanguages(context))
        val italianSubtype = subtype("it_IT", "qwerty")
        shadowOf(imm).setCurrentInputMethodSubtype(italianSubtype)
        invokeSubtypeChanged(italianSubtype)

        pressHardwareKey(KeyEvent.KEYCODE_P)
        pressHardwareKey(KeyEvent.KEYCODE_E)
        pressHardwareKey(KeyEvent.KEYCODE_R)
        pressHardwareKey(KeyEvent.KEYCODE_C)
        pressHardwareKey(KeyEvent.KEYCODE_H)
        pressHardwareKey(KeyEvent.KEYCODE_E)
        pressHardwareKey(KeyEvent.KEYCODE_SPACE)

        assertEquals("Mit freundlichen Grüßen local ", editor.text)
    }

    @Test
    fun hardwareKeysGermanAndEnglishWithRealLoadedGermanDictionary_protectsImAndAllowsEnglishContraction() {
        SettingsManager.setAutoCorrectEnabledLanguages(context, setOf("de", "en", "x-plektra"))
        SettingsManager.setAdditionalSuggestionLocalesForInputStyle(context, "de_DE", "qwertz", listOf("en"))
        AutoCorrector.loadCorrections(context.assets, context)

        val suggestionController = getField<SuggestionController>(service, "suggestionController")
        val primaryRepository = getField<DictionaryRepository>(suggestionController, "dictionaryRepository")
        runBlocking {
            getField<Job?>(suggestionController, "currentLoadJob")?.join()
            primaryRepository.loadIfNeeded()
        }
        assertTrue("Real German dictionary must be loaded", primaryRepository.isReady)
        assertTrue(
            "Real German dictionary must contain exact word 'im'",
            primaryRepository.getExactWordFrequency("im") > 0
        )
        assertEquals(
            "Real German dictionary must not contain exact word 'dont'",
            0,
            primaryRepository.getExactWordFrequency("dont")
        )

        pressHardwareKey(KeyEvent.KEYCODE_I)
        pressHardwareKey(KeyEvent.KEYCODE_M)
        pressHardwareKey(KeyEvent.KEYCODE_SPACE)

        assertEquals("im ", editor.text)

        pressHardwareKey(KeyEvent.KEYCODE_D)
        pressHardwareKey(KeyEvent.KEYCODE_O)
        pressHardwareKey(KeyEvent.KEYCODE_N)
        pressHardwareKey(KeyEvent.KEYCODE_T)
        pressHardwareKey(KeyEvent.KEYCODE_SPACE)

        assertEquals("im don't ", editor.text)
    }

    @Test
    fun installedGermanWordIsProtectedAndSwitchingEnglishAndBackUpdatesTheScope() {
        val controller = getField<SuggestionController>(service, "suggestionController")
        val installed = rocks.pkb.plektra.installTestDictionary(context, "de", "im")
        fun loadGerman() {
            runBlocking { getField<Job?>(controller, "currentLoadJob")?.join() }
            val repo = getField<DictionaryRepository>(controller, "dictionaryRepository")
            runBlocking { repo.loadIfNeeded() }
            assertTrue(repo.getExactWordFrequency("im") > 0)
            assertEquals(0, repo.getExactWordFrequency("dont"))
        }
        fun typeIm() {
            pressHardwareKey(KeyEvent.KEYCODE_I)
            pressHardwareKey(KeyEvent.KEYCODE_M)
            pressHardwareKey(KeyEvent.KEYCODE_SPACE)
        }
        fun switch(language: String, layout: String) {
            val next = subtype(language, layout)
            shadowOf(imm).setCurrentInputMethodSubtype(next)
            invokeSubtypeChanged(next)
        }
        try {
            SettingsManager.setAutoCorrectEnabledLanguages(context, setOf("de", "en", "x-plektra"))
            AutoCorrector.loadCorrections(context.assets, context)
            controller.reloadDictionaries()
            loadGerman()
            typeIm()
            assertEquals("im ", editor.text)
            for (key in listOf(KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_O, KeyEvent.KEYCODE_N, KeyEvent.KEYCODE_T, KeyEvent.KEYCODE_SPACE)) {
                pressHardwareKey(key)
            }
            assertEquals("im don't ", editor.text)
            switch("en_US", "qwerty")
            typeIm()
            assertEquals("im don't I'm ", editor.text)
            switch("de_DE", "qwertz")
            typeIm()
            assertEquals("im don't I'm im ", editor.text)
            loadGerman()
        } finally {
            installed.delete()
        }
    }

    private fun enableMixedRules(expectedDont: String = "don't"): SuggestionController {
        val languages = setOf("de", "en", "it", "x-plektra")
        SettingsManager.setAutoCorrectEnabledLanguages(context, languages)
        AutoCorrector.loadCorrections(context.assets, context)
        assertEquals(languages, SettingsManager.getAutoCorrectEnabledLanguages(context))
        assertEquals("qwertz", SettingsManager.getKeyboardLayout(context))
        assertEquals("de_DE", imm.currentInputMethodSubtype?.locale)
        assertEquals("I'm", AutoCorrector.getCorrection("im", "en", context))
        assertEquals(expectedDont, AutoCorrector.getCorrection("dont", "en", context))
        return getField(service, "suggestionController")
    }

    private fun awaitRepository(controller: SuggestionController): DictionaryRepository {
        val repo = getField<DictionaryRepository>(controller, "dictionaryRepository")
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            getField<Job?>(controller, "currentLoadJob")?.join()
            repo.loadIfNeeded()
        }
        assertTrue(repo.isReady)
        return repo
    }

    private fun keys(word: String) {
        for (c in word) pressHardwareKey(KeyEvent.KEYCODE_A + (c - 'a'))
    }

    private class CountingEditor : HangulTestEditor() {
        var deletes = 0
        var spaces = 0
        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            deletes++
            return super.deleteSurroundingText(beforeLength, afterLength)
        }
        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
            spaces += text?.count { it == ' ' } ?: 0
            return super.commitText(text, newCursorPosition)
        }
        fun checkState(expected: String, expectedDeletes: Int) {
            expect(expected)
            assertEquals(expected.length, caret)
            assertEquals(caret, android.text.Selection.getSelectionStart(buffer))
            assertEquals(expected.count { it == ' ' }, spaces)
            assertEquals(expectedDeletes, deletes)
        }
    }

    private fun bindField() = CountingEditor().also {
        setField("mInputConnection", it)
        setField("mStartedInputConnection", it)
        val info = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            packageName = context.packageName
            initialSelStart = 0
            initialSelEnd = 0
        }
        setField("mInputEditorInfo", info)
        service.onStartInput(info, false)
    }

    @Test
    fun unavailableBaseProtectsTwoForeignRulesAcrossFieldsAndSubtypeChanges() {
        val controller = enableMixedRules()
        val first = bindField()
        val repo = awaitRepository(controller)
        assertFalse(repo.hasBaseVocabulary)
        assertEquals("de", getField<java.util.Locale>(controller, "currentLocale").language)
        assertEquals(0, repo.getExactWordFrequency("im"))
        assertEquals(0, repo.getExactWordFrequency("dont"))
        fun enter(word: String) {
            keys(word)
            pressHardwareKey(KeyEvent.KEYCODE_SPACE)
        }
        fun switch(code: String, layout: String) {
            val next = subtype(code, layout)
            shadowOf(imm).setCurrentInputMethodSubtype(next)
            invokeSubtypeChanged(next)
        }
        enter("im")
        first.checkState("im ", 0)
        enter("dont")
        first.checkState("im dont ", 0)
        service.onFinishInput()
        val second = bindField()
        switch("en_US", "qwerty")
        enter("im")
        second.checkState("I'm ", 1)
        switch("de_DE", "qwertz")
        enter("didnt")
        shadowOf(android.os.Looper.getMainLooper()).idle()
        second.checkState("I'm didnt ", 1)
        first.checkState("im dont ", 0)
    }

    @Test
    fun damagedAndEmptyBasesDoNotTurnPersonalWordsIntoCompleteVocabulary() {
        val controller = enableMixedRules()
        val file = rocks.pkb.plektra.installTestDictionary(context, "de", "test")
        try {
            for (bad in listOf("{", """{"normalizedIndex":{},"prefixCache":{}}""")) {
                file.writeText(bad)
                controller.reloadDictionaries()
                val repo = awaitRepository(controller)
                assertFalse(repo.hasBaseVocabulary)
                repo.addUserEntryQuick("im")
                assertTrue(repo.getExactWordFrequency("im") > 0)
                assertEquals(0, repo.getExactWordFrequency("dont"))
                val before = editor.text
                for (word in listOf("im", "dont")) {
                    keys(word)
                    pressHardwareKey(KeyEvent.KEYCODE_SPACE)
                }
                assertEquals(before + "im dont ", editor.text)
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun missingVocabularyPreservesEditedRulesShortcutsAndExplicitSelection() {
        SettingsManager.saveCustomAutoCorrections(context, "en", mapOf(
            "im" to "I'm", "dont" to "do-not", "abc" to "local"
        ))
        val controller = enableMixedRules(expectedDont = "do-not")
        assertFalse(awaitRepository(controller).hasBaseVocabulary)
        for (word in listOf("im", "dont", "abc", "ppp")) {
            keys(word)
            pressHardwareKey(KeyEvent.KEYCODE_SPACE)
        }
        assertEquals("im do-not local % ", editor.text)
        val manual = HangulTestEditor("im")
        assertTrue(rocks.pkb.plektra.inputmethod.suggestions.SuggestionButtonHandler.commitSuggestion(
            context, manual, "I'm", shouldDisableAutoCapitalize = true, autoSpaceAfterSuggestion = true
        ))
        manual.expect("I'm ")
        assertEquals(4, manual.caret)
    }

    @Test
    fun legacyBoundaryChecksForeignPhrasesAndIgnoresStaleReadyLanguage() {
        enableMixedRules()
        val manager = rocks.pkb.plektra.core.AutoCorrectionManager(context)
        fun boundary(word: String, vocabulary: String?, expected: String?) {
            val input = HangulTestEditor(word)
            val handled = manager.handleBoundaryKey(
                KeyEvent.KEYCODE_SPACE, null, input, true, true, {},
                baseVocabularyLanguage = vocabulary, isKnownWord = { it == "im" }
            )
            assertEquals(expected != null, handled)
            input.expect(expected ?: word)
            assertEquals(input.text.length, input.caret)
        }
        rocks.pkb.plektra.syntheticDefaults("en", mapOf("za te" to "za'té"))
        boundary("za te", null, null)
        boundary("dont", "fr", null)
        boundary("im", "de", null)
        boundary("dont", "de", "don't ")
        boundary("za te", "de", "za'té ")
    }


    @Test
    fun missingBuiltInSoundsKeepOrdinaryHardwareTypingAndSavedMode() {
        val player = getField<TypingSoundPlayer>(service, "typingSoundPlayer")
        var expected = ""
        for (mode in listOf(SettingsManager.TYPING_SOUND_MODE_CLICK, SettingsManager.TYPING_SOUND_MODE_TYPEWRITER)) {
            assertEquals(0, context.resources.getIdentifier("typing_${mode}_normal_1", "raw", context.packageName))
            SettingsManager.setTypingSoundMode(context, mode)
            player.reload()
            assertEquals(mode, getField<String>(player, "activeMode"))
            assertTrue(getField<Map<*, List<Int>>>(player, "soundIdsByGroup").values.all { it.isEmpty() })
            pressHardwareKey(KeyEvent.KEYCODE_B)
            pressHardwareKey(KeyEvent.KEYCODE_A)
            pressHardwareKey(KeyEvent.KEYCODE_SPACE)
            expected += "ba "
            assertEquals(expected, editor.text)
            assertEquals(mode, SettingsManager.getTypingSoundMode(context))
        }
    }

    @Test
    fun aZeroFrequencyHitStillProtectsTheWordButNotAMiss() {
        val controller = enableMixedRules()
        val file = rocks.pkb.plektra.installTestDictionary(context, "de", "im")
        try {
            file.writeText(file.readText().replace("250", "0"))
            file.inputStream().use(rocks.pkb.plektra.dictionaries.DictionaryRepositoryManager::validateDictionaryStream)
            controller.reloadDictionaries()
            val repo = awaitRepository(controller)
            assertTrue(repo.isKnownWord("im"))
            assertTrue(controller.isKnownWordForReplacement("im"))
            assertFalse(controller.isKnownWordForReplacement("dont"))
            assertEquals(0, repo.getExactWordFrequency("im"))
            assertEquals(0, repo.getExactWordFrequency("dont"))
            for (word in listOf("im", "dont")) {
                keys(word)
                pressHardwareKey(KeyEvent.KEYCODE_SPACE)
            }
            assertEquals("im don't ", editor.text)
        } finally {
            file.delete()
        }
    }

    @Test
    fun anUnreachableBaseEntryCannotEstablishAMiss() {
        val controller = enableMixedRules()
        val file = rocks.pkb.plektra.installTestDictionary(context, "de", "im")
        try {
            file.writeText(file.readText().replace("\"im\":", "\"wrong\":"))
            controller.reloadDictionaries()
            val repo = awaitRepository(controller)
            assertEquals(0, repo.getExactWordFrequency("im"))
            keys("im")
            pressHardwareKey(KeyEvent.KEYCODE_SPACE)
            assertEquals("im ", editor.text)
            assertFalse(repo.hasBaseVocabulary)
        } finally {
            file.delete()
        }
    }

    private fun subtype(locale: String, layout: String): InputMethodSubtype =
        InputMethodSubtype.InputMethodSubtypeBuilder()
            .setSubtypeLocale(locale)
            .setSubtypeMode("keyboard")
            .setSubtypeExtraValue("KeyboardLayoutSet=$layout")
            .build()

    private fun pressHardwareKey(keyCode: Int) {
        val downTime = eventTime
        val down = KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, keyCode, 0)
        val up = KeyEvent(downTime, downTime + 20L, KeyEvent.ACTION_UP, keyCode, 0)
        eventTime += 60L
        service.onKeyDown(keyCode, down)
        service.onKeyUp(keyCode, up)
    }

    private fun invokeSubtypeChanged(newSubtype: InputMethodSubtype) {
        val method = PhysicalKeyboardInputMethodService::class.java.getDeclaredMethod(
            "onCurrentInputMethodSubtypeChanged",
            InputMethodSubtype::class.java
        )
        method.isAccessible = true
        method.invoke(service, newSubtype)
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> getField(target: Any, name: String): T {
        var cls: Class<*>? = target.javaClass
        while (cls != null) {
            try {
                return cls.getDeclaredField(name).apply { isAccessible = true }.get(target) as T
            } catch (_: NoSuchFieldException) {
                cls = cls.superclass
            }
        }
        error("Field not found: $name on ${target.javaClass.name}")
    }

    private fun setField(name: String, value: Any?) {
        var cls: Class<*>? = service.javaClass
        while (cls != null) {
            try {
                cls.getDeclaredField(name).apply { isAccessible = true }.set(service, value)
                return
            } catch (_: NoSuchFieldException) {
                cls = cls.superclass
            }
        }
        error("Field not found: $name")
    }

    private class BufferInputConnection {
        private val buffer = StringBuilder()

        val text: String
            get() = buffer.toString()

        fun asProxy(): InputConnection {
            return Proxy.newProxyInstance(
                InputConnection::class.java.classLoader,
                arrayOf(InputConnection::class.java)
            ) { _, method, args ->
                when (method.name) {
                    "commitText" -> {
                        val committed = args?.getOrNull(0)?.toString().orEmpty()
                        buffer.append(committed)
                        true
                    }
                    "deleteSurroundingText" -> {
                        val before = (args?.getOrNull(0) as? Int) ?: 0
                        if (before > 0 && buffer.isNotEmpty()) {
                            val start = (buffer.length - before).coerceAtLeast(0)
                            buffer.delete(start, buffer.length)
                        }
                        true
                    }
                    "getTextBeforeCursor" -> {
                        val count = (args?.getOrNull(0) as? Int) ?: buffer.length
                        buffer.takeLast(count)
                    }
                    "getTextAfterCursor" -> ""
                    "getExtractedText" -> ExtractedText().apply {
                        text = buffer.toString()
                        startOffset = 0
                        selectionStart = buffer.length
                        selectionEnd = buffer.length
                    }
                    "sendKeyEvent" -> {
                        val event = args?.getOrNull(0) as? KeyEvent
                        if (event?.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_SPACE) {
                            buffer.append(' ')
                        }
                        true
                    }
                    "beginBatchEdit", "endBatchEdit", "finishComposingText" -> true
                    else -> when (method.returnType) {
                        Boolean::class.javaPrimitiveType -> false
                        Int::class.javaPrimitiveType -> 0
                        else -> null
                    }
                }
            } as InputConnection
        }
    }
}
