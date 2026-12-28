package rocks.pkb.plektra

import android.content.Context
import android.content.res.Configuration
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import java.io.File
import java.util.Locale
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.core.InputContextState
import rocks.pkb.plektra.core.suggestions.UserDictionaryStore
import rocks.pkb.plektra.inputmethod.DebugCaptureStore
import rocks.pkb.plektra.inputmethod.speech.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PrivacyPolicyTest {
    private val app: Context get() = RuntimeEnvironment.getApplication()

    @Before fun reset() {
        SettingsManager.getPreferences(app).edit().clear().commit()
        Privacy.local(app).edit().clear().commit()
    }

    @After fun release() {
        EditorSession.active = null
        DebugCaptureStore.clearAll()
    }

    @Test fun firstInstallAndUnconfirmedPreferencesKeepManualWords() {
        assertFalse(SettingsManager.getClipboardHistoryEnabled(app))
        assertTrue(SettingsManager.getSuggestionsEnabled(app))
        assertTrue(SettingsManager.isExperimentalSuggestionsEnabled(app))
        assertFalse(SettingsManager.getSuggestionsPersonalizationEnabled(app))
        assertFalse(rocks.pkb.plektra.core.suggestions.SuggestionSettings().personalizationEnabled)
        assertEquals(0, SettingsManager.getSuggestionsAutoLearnThreshold(app))
        assertFalse(SettingsManager.isSuggestionDebugLoggingEnabled(app))
        assertEquals(1440L, SettingsManager.getClipboardRetentionTime(app))
        assertEquals(0L, SettingsManager.getSensitiveClipboardRetentionTime(app))
        SettingsManager.getPreferences(app).edit().putBoolean(Privacy.HISTORY, true)
            .putBoolean(SettingsManager.KEY_SUGGESTIONS_PERSONALIZATION_ENABLED, true)
            .putInt(SettingsManager.KEY_SUGGESTIONS_AUTO_LEARN_THRESHOLD, 3).commit()
        assertFalse(SettingsManager.getClipboardHistoryEnabled(app))
        assertFalse(SettingsManager.getSuggestionsPersonalizationEnabled(app))
        assertEquals(0, SettingsManager.getSuggestionsAutoLearnThreshold(app))
        val dictionary = UserDictionaryStore()
        dictionary.addWord(app, "Manualword")
        assertTrue(dictionary.getSnapshot().any { it.word == "Manualword" && !it.autoLearned })
    }

    @Test fun preexistingHistoryWithoutMaterializedDefaultsKeepsItsTimers() {
        app.getDatabasePath("plektra_clipboard.db").apply { parentFile!!.mkdirs(); createNewFile() }
        assertEquals(0L, SettingsManager.getClipboardRetentionTime(app))
        assertEquals(30L, SettingsManager.getSensitiveClipboardRetentionTime(app))
        SettingsManager.setClipboardHistoryEnabled(app, false)
        SettingsManager.setClipboardHistoryEnabled(app, true)
        assertEquals(0L, SettingsManager.getClipboardRetentionTime(app))
    }

    @Test fun classifyClassAndVariationTogetherAndComposeRestrictions() {
        fun state(type: Int, flags: Int = 0, options: String? = null) =
            InputContextState.fromEditorInfo(EditorInfo().apply {
                inputType = type
                imeOptions = flags
                privateImeOptions = options
            })
        val text = InputType.TYPE_CLASS_TEXT
        val noLearn = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_URI)) {
            val restricted = state(text or variation, noLearn)
            assertTrue(restricted.shouldDisableSuggestions && restricted.shouldDisablePersonalizedLearning)
        }
        assertTrue(state(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD).isPasswordField)
        assertFalse(state(text or InputType.TYPE_TEXT_VARIATION_URI).isPasswordField)
        assertFalse(state(text, noLearn).shouldDisableSuggestions)
        assertTrue(state(text, noLearn).shouldDisablePersonalizedLearning)
        assertTrue(state(text, options = "other,incognito=true").shouldDisablePersonalizedLearning)
        assertFalse(state(text, options = "incognito=false").shouldDisablePersonalizedLearning)
    }

    @Test fun recentsRequireASuccessfulCommitInTheSameUnrestrictedSession() {
        val connection = mock(InputConnection::class.java)
        var allowed = true
        fun session() = EditorSession(connection, { true }, { allowed })
        var saved = 0
        EditorSession.active = session()
        assertFalse(EditorSession.commit(connection, { false }) { saved++ })
        allowed = false
        assertTrue(EditorSession.commit(connection, { true }) { saved++ })
        allowed = true
        assertTrue(EditorSession.commit(connection, { EditorSession.active = session(); true }) { saved++ })
        assertFalse(EditorSession.commit(mock(InputConnection::class.java), { error("stale") }) { saved++ })
        assertEquals(0, saved)
        assertTrue(EditorSession.commit(connection, { true }) { saved++ })
        assertEquals(1, saved)
    }

    @Test fun diagnosticOptInRedactsWordsAndCannotClearRecoveryData() {
        var ordinary = true
        EditorSession.active = EditorSession(mock(InputConnection::class.java), { true }, { ordinary })
        val trigger = DebugCaptureStore.AutoCorrectionTrigger.SPACE
        fun event() = DebugCaptureStore.recordAutoCorrectionCommit("sampleA", "sampleB", trigger)
        event()
        assertTrue(DebugCaptureStore.autoCorrectionsSnapshot().isEmpty())
        DebugCaptureStore.begin()
        event()
        ordinary = false
        event()
        DebugCaptureStore.end()
        ordinary = true
        event()
        assertEquals("", DebugCaptureStore.autoCorrectionsSnapshot().single().before)
        assertFalse(DebugCaptureStore.autoCorrectionsSnapshot().toString().contains("sample"))
        fun sample(path: String) = File(app.cacheDir, path).apply { parentFile!!.mkdirs(); writeText("sample") }
        val report = sample("debug-reports/plektra-keyboard-debug-1.txt")
        val unrelated = sample("debug-reports/keep.txt")
        val recovery = sample("restore_fake/rollback/preferences.json")
        val recording = sample("plektra-dictation-1.pcm")
        val unrelatedAudio = sample("keep.pcm")
        clearDebugReports(app.cacheDir)
        assertTrue(recording.exists())
        clearInterruptedDictation(app.cacheDir)
        assertFalse(recording.exists())
        assertTrue(unrelatedAudio.exists())
        assertFalse(report.exists())
        assertTrue(unrelated.exists() && recovery.exists())
    }

    @Test fun providerProtocolAndModelChangesRequireNewConfirmation() {
        assertEquals(SpeechProvider.SYSTEM, SpeechSettings.provider(app))
        val system = SpeechConsent.current(app)
        assertFalse(SpeechConsent.confirmed(app, system))
        SpeechConsent.confirm(app, system)
        assertTrue(SpeechConsent.confirmed(app, system))
        for (provider in listOf(SpeechProvider.FUTO, SpeechProvider.OPENROUTER, SpeechProvider.OPENAI)) {
            SpeechSettings.setProvider(app, provider)
            val scope = SpeechConsent.current(app)
            assertFalse(SpeechConsent.confirmed(app, scope))
            SpeechConsent.confirm(app, scope)
            assertEquals(!provider.isCloud, SpeechConsent.confirmed(app, scope))
            assertEquals(!provider.isCloud, SpeechConsent.hasConfirmation(app))
            SpeechConsent.confirm(app, scope, SyntheticAccess)
            assertTrue(SpeechConsent.confirmed(app, scope, SyntheticAccess))
            assertEquals(!provider.isCloud, SpeechConsent.confirmed(app, scope))
        }
        val batch = SpeechModel("synthetic", "Test")
        val live = batch.copy(protocol = SpeechProtocol.LIVE_TRANSCRIPTION)
        assertNotEquals(SpeechConsent.scope(SpeechProvider.OPENAI, batch), SpeechConsent.scope(SpeechProvider.OPENAI, live))
        SpeechSettings.setModel(app, SpeechProvider.OPENAI, batch)
        assertFalse(SpeechConsent.confirmed(app, SpeechConsent.current(app), SyntheticAccess))
        assertFalse(SpeechConsent.confirmed(app, SpeechConsent.current(app)))
    }

    @Test fun bothLanguagesWarnBeforeWritingAndPrivacyRowsAreSearchable() {
        for ((language, terms) in mapOf("en" to listOf("Full", "partial", "overwrite", "Cancel"),
            "ko" to listOf("전체", "부분", "덮어", "취소"))) {
            val local = app.createConfigurationContext(Configuration(app.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(language))
            })
            val text = local.getString(R.string.restore_overwrite)
            terms.forEach { assertTrue(it, text.contains(it, ignoreCase = true)) }
            assertTrue(local.getString(R.string.restore_inventory, 17, 23).contains("23"))
            assertTrue(local.getString(R.string.zip_notice).contains("ZIP"))
            for (id in listOf(SettingLinkIds.ADVANCED_HISTORY, SettingLinkIds.ADVANCED_RECENTS)) {
                val entry = requireNotNull(SettingLinkRegistry.byId(id))
                assertTrue(SettingLinkRegistry.search(local, local.getString(entry.titleRes)).any { it.id == id })
            }
        }
    }
}
