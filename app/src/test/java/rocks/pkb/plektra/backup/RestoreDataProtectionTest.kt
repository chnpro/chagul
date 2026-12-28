package rocks.pkb.plektra.backup

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.net.Uri
import android.os.Looper
import android.view.KeyEvent
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import rocks.pkb.plektra.*
import rocks.pkb.plektra.core.suggestions.*
import rocks.pkb.plektra.data.layout.LayoutMappingRepository
import rocks.pkb.plektra.data.mappings.KeyMappingLoader
import rocks.pkb.plektra.inputmethod.*
import rocks.pkb.plektra.inputmethod.subtype.StyleId
import rocks.pkb.plektra.inputmethod.subtype.StylePair
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RestoreDataProtectionTest {
    private val app: Context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = SettingsManager.getPreferences(app)
    private val current = "prefs/plektra_prefs.json"
    private val legacy = "prefs/pastiera_prefs.json"
    private val listKey = SettingsManager.KEY_SNIPPETS
    private val enabled = SettingsManager.KEY_PREFIXLESS_ENABLED
    private val allowed = SettingsManager.KEY_PREFIXLESS_ALLOWED
    private val spacing = SettingsManager.KEY_PREFIXLESS_NO_SPACE
    private val words = "user_dictionary_entries"
    private val store = CustomLanguageSwitchSettings
    private val pair = StylePair(StyleId("ko", "korean_dubeolsik", true, true, -39437152),
        StyleId("en-US", "qwerty", false, true, 605687881))
    private val key = SwitchKey(403, 251, 257, "titan2elite_qwerty", false, "a".repeat(64))

    @Before fun prepare() {
        prefs.edit().clear().commit()
        DebugCaptureStore.clearAll()
    }

    @After fun cleanup() {
        rocks.pkb.plektra.EditorSession.active = null
        DirectBootKeyboardConfig.faultInjector = null
        UnknownWordLearningStorage.flushForTests()
        DebugCaptureStore.clearAll()
        store.register(app, null)
        prefs.edit().clear().commit()
    }

    private fun archive(vararg files: Pair<String, String>): Uri {
        val file = File.createTempFile("synthetic-", ".zip", app.cacheDir)
        ZipOutputStream(file.outputStream()).use { zip ->
            for ((name, body) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray())
                zip.closeEntry()
            }
        }
        return Uri.fromFile(file)
    }

    private fun settings(vararg entries: Pair<String, Any>): String {
        val values = JSONObject()
        entries.forEach { (k, v) -> values.put(k, requireNotNull(PreferenceValue.fromAny(v)).toJson()) }
        return JSONObject().put("entries", values).toString()
    }

    private fun restore(vararg files: Pair<String, String>) = runBlocking {
        RestoreManager.restore(app, archive(*files))
    }

    private fun configureSwitch() {
        store.setPair(app, pair)
        assertTrue(store.register(app, key))
        store.setEnabled(app, true)
        assertTrue(store.read(app).enabled)
    }

    @Test fun legacyPositiveSettingsArePortableValuesOnlyAndInspectionIsReadOnly() {
        Privacy.local(app).edit().clear().commit()
        val uri = archive(legacy to settings(Privacy.HISTORY to true,
            SettingsManager.KEY_SUGGESTIONS_PERSONALIZATION_ENABLED to true,
            SettingsManager.KEY_SUGGESTIONS_AUTO_LEARN_THRESHOLD to 3,
            "clipboard_retention_time" to 0L, "speech_provider" to "OPENAI"))
        val before = prefs.all
        val inspection = runBlocking { RestoreManager.inspect(app, uri) } as RestoreInspectionResult.Success
        assertEquals(5, inspection.preferenceCount)
        assertEquals(listOf(rocks.pkb.plektra.R.string.settings_title), inspection.groupLabels)
        assertEquals(before, prefs.all)
        for (full in listOf(false, true)) {
            val result = runBlocking { RestoreManager.restore(app, uri, fullSettingsRestore = full, inspection = inspection) }
            assertTrue(result is RestoreResult.Success)
            assertFalse(Privacy.restoring)
            assertFalse(SettingsManager.getClipboardHistoryEnabled(app))
            assertFalse(SettingsManager.getSuggestionsPersonalizationEnabled(app))
            assertEquals(0, SettingsManager.getSuggestionsAutoLearnThreshold(app))
            val voice = rocks.pkb.plektra.inputmethod.speech.SpeechConsent
            assertFalse(voice.confirmed(app, voice.current(app)))
            assertFalse(BackupPreferenceContract.shouldExportPreferenceFile(Privacy.LOCAL))
        }
        SettingsManager.setClipboardHistoryEnabled(app, false)
        SettingsManager.setClipboardRetentionTime(app, 10080)
        SettingsManager.setSuggestionsPersonalizationEnabled(app, false)
        SettingsManager.setSuggestionsAutoLearnThreshold(app, 0)
        assertTrue(runBlocking { RestoreManager.restore(app, uri, inspection = inspection) } is RestoreResult.Success)
        assertFalse(prefs.getBoolean(Privacy.HISTORY, true))
        assertFalse(prefs.getBoolean(SettingsManager.KEY_SUGGESTIONS_PERSONALIZATION_ENABLED, true))
        assertEquals(0, prefs.getInt(SettingsManager.KEY_SUGGESTIONS_AUTO_LEARN_THRESHOLD, -1))
        assertEquals(10080L, SettingsManager.getClipboardRetentionTime(app))
    }

    @Test fun failedPrivacyRestoreRestoresEffectiveSettingsAndNeverOpensTheBarrierDuringPublication() {
        SettingsManager.setClipboardHistoryEnabled(app, true)
        SettingsManager.setSuggestionsPersonalizationEnabled(app, true)
        SettingsManager.setSuggestionsAutoLearnThreshold(app, 5)
        val before = prefs.all
        val selections = Privacy.local(app).all
        DirectBootKeyboardConfig.awaitPendingRefresh()
        var injected = false
        DirectBootKeyboardConfig.faultInjector = {
            if (it == "capture" && !injected) {
                assertTrue(Privacy.restoring)
                injected = true
                throw java.io.IOException("synthetic publication failure")
            }
        }
        try {
            val result = restore(current to settings(Privacy.HISTORY to false,
                SettingsManager.KEY_SUGGESTIONS_PERSONALIZATION_ENABLED to false,
                SettingsManager.KEY_SUGGESTIONS_AUTO_LEARN_THRESHOLD to 0))
            assertTrue(injected && result is RestoreResult.Failure)
            assertFalse(Privacy.restoring)
            assertEquals(before, prefs.all)
            assertEquals(selections, Privacy.local(app).all)
            assertTrue(SettingsManager.getClipboardHistoryEnabled(app))
            assertTrue(SettingsManager.getSuggestionsPersonalizationEnabled(app))
            assertEquals(5, SettingsManager.getSuggestionsAutoLearnThreshold(app))
        } finally {
            DirectBootKeyboardConfig.faultInjector = null
        }
    }

    @Test fun samePreSwitchPayloadNeedsExplicitFullScopeToUnregister() {
        configureSwitch()
        seedSnippet()
        val uri = archive(legacy to settings("long_press_threshold" to 400L))
        assertTrue(runBlocking { RestoreManager.restore(app, uri) } is RestoreResult.Success)
        assertEquals(LanguageSwitchConfig(pair, key, true), store.read(app))
        val before = prefs.all
        assertTrue(runBlocking { RestoreManager.restore(app, uri, fullSettingsRestore = true) } is RestoreResult.Success)
        assertEquals(LanguageSwitchConfig(pair), store.read(app))
        assertFalse(File(app.noBackupFilesDir, "language-switch-key.json").exists())
        assertFalse(prefs.contains(SettingsManager.KEY_LANGUAGE_SWITCH_REGISTRATION))
        assertFalse(prefs.getBoolean(SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED, true))
        assertEquals(setOf("abc"), SettingsManager.prefixlessAllowed(app))
        // Even replaying the old registration and ON bit cannot bring this binding back.
        prefs.edit().putString(SettingsManager.KEY_LANGUAGE_SWITCH_REGISTRATION,
            before[SettingsManager.KEY_LANGUAGE_SWITCH_REGISTRATION] as String)
            .putBoolean(SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED, true).commit()
        assertFalse(store.read(app).enabled)
    }

    @Test fun matchingLegacyBindingUpgradesOnceAndKeepsLocalChoice() {
        configureSwitch()
        val file = File(app.noBackupFilesDir, "language-switch-key.json")
        val local = JSONObject(file.readText()).put("version", 1)
        local.remove("enabledFor")
        file.writeText(local.toString())
        val before = prefs.all
        assertEquals(LanguageSwitchConfig(pair), store.read(app))
        store.upgradeLocalBinding(app)
        assertFalse(file.exists())
        assertEquals(before - SettingsManager.KEY_LANGUAGE_SWITCH_REGISTRATION +
            (SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED to false), prefs.all)
        assertEquals(LanguageSwitchConfig(pair), store.read(app))
        store.setEnabled(app, true)
        assertFalse(store.read(app).enabled)
        assertTrue(store.register(app, key))
        assertFalse(store.read(app).enabled)
        store.setEnabled(app, true)
        val registered = prefs.all
        val upgraded = file.readText()
        assertEquals(2, JSONObject(upgraded).getInt("version"))
        assertNotEquals(before[SettingsManager.KEY_LANGUAGE_SWITCH_REGISTRATION],
            registered[SettingsManager.KEY_LANGUAGE_SWITCH_REGISTRATION])
        store.upgradeLocalBinding(app)
        assertEquals(upgraded, file.readText())
        assertEquals(registered, prefs.all)
        assertEquals(LanguageSwitchConfig(pair, key, true), store.read(app))
        val changed = JSONObject(prefs.getString(SettingsManager.KEY_LANGUAGE_SWITCH_PAIR, null)!!)
        changed.getJSONObject("second").put("id", 42)
        prefs.edit().putString(SettingsManager.KEY_LANGUAGE_SWITCH_PAIR, changed.toString()).commit()
        assertFalse(store.read(app).enabled)
    }

    @Test fun invalidPairOrBarProfileCannotReplaceExistingSettings() {
        configureSwitch()
        val before = prefs.all
        for (entry in listOf(SettingsManager.KEY_LANGUAGE_SWITCH_PAIR to """{"version":1,"first":true}""",
                "keyboard_bar_arrangement" to "invalid", "keyboard_bar_slim_actions" to "true")) {
            assertTrue(restore(current to settings(entry)) is RestoreResult.Failure)
            assertEquals(before, prefs.all)
            assertTrue(store.read(app).enabled)
        }
    }

    @Test fun queuedLearningCallbackCannotRepopulateReplacedDictionary() {
        val pending = mutableListOf<Runnable>()
        var invoked = false
        val learner = UnknownWordLearner({ UnknownWordStore.shared(app) },
            java.util.concurrent.Executor { it.run() }, { pending.add(it) }) {
            invoked = true
            true
        }
        learner.hold("en", "syntheticword", false)
        learner.confirm("syntheticword ", 1)
        assertEquals(1, pending.size)
        assertTrue(restore(current to settings(words to "[]")) is RestoreResult.Success)
        pending.single().run()
        assertFalse(invoked)
    }

    @Test fun identicalSnippetImportInvalidatesInputAndStaleEditorCannotOverwriteAnotherBody() {
        seedSnippet()
        val shown = SettingsManager.getSnippets(app)
        val rev = SettingsManager.snippetRestoreRevision
        assertTrue(restore(current to settings("long_press_threshold" to 400L)) is RestoreResult.Success)
        assertEquals(rev, SettingsManager.snippetRestoreRevision)
        val json = JSONObject(shown).toString()
        assertTrue(restore(current to settings(listKey to json, enabled to true,
            allowed to setOf("abc"), spacing to setOf("abc"))) is RestoreResult.Success)
        assertTrue(SettingsManager.snippetRestoreRevision > rev)
        assertTrue(restore(current to settings(listKey to """{"abc":"Imported"}""")) is RestoreResult.Success)
        assertFalse(SettingsManager.editSnippet(app, shown, "abc", "abc", "Stale", true, false))
        assertEquals("Imported", SettingsManager.getSnippets(app)["abc"])
    }

    @Test fun fileOnlyRestoreRefreshesLiveNavAndDefersLayoutUntilCompositionEnds() {
        fun layout(lower: String) = """{"name":"w12_synthetic","mappings":{"KEYCODE_A":{"lowercase":"$lower","uppercase":"${lower.uppercase()}"}}}"""
        val path = "keyboard_layouts/w12_synthetic.json"
        File(app.filesDir, path).apply { parentFile!!.mkdirs(); writeText(layout("x")) }
        SettingsManager.setKeyboardLayoutAutoByLocale(app, false)
        SettingsManager.setKeyboardLayout(app, "w12_synthetic")
        val controller = Robolectric.buildService(PhysicalKeyboardInputMethodService::class.java).create()
        try {
            val service = controller.get()
            fun field(name: String) = service.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(service)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals('x', LayoutMappingRepository.getCharacter(KeyEvent.KEYCODE_A, false))
            val session = field("hangul") as HangulEditorSession
            val connection = HangulTestEditor()
            assertTrue(session.input(connection, 'ㄱ'))
            val nav = """{"mappings":{"KEYCODE_A":{"type":"action","action":"copy"}}}"""
            assertTrue(restore("files/$path" to layout("z"), "files/ctrl_key_mappings.json" to nav)
                is RestoreResult.Success)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(KeyMappingLoader.CtrlMapping("action", "copy"),
                (field("ctrlKeyMap") as Map<*, *>)[KeyEvent.KEYCODE_A])
            assertTrue(session.active)
            connection.expect("ㄱ", "ㄱ")
            assertEquals('x', LayoutMappingRepository.getCharacter(KeyEvent.KEYCODE_A, false))
            session.finish(connection)
            service.javaClass.getDeclaredMethod("applyRestoredLayoutIfIdle").apply { isAccessible = true }.invoke(service)
            assertEquals('z', LayoutMappingRepository.getCharacter(KeyEvent.KEYCODE_A, false))
            connection.expect("ㄱ")
        } finally {
            controller.destroy()
        }
    }

    @Test fun malformedMappingsDoNotReachFilesOrLiveConsumers() {
        val nav = File(app.filesDir, "ctrl_key_mappings.json").apply { writeText("""{"mappings":{}}""") }
        val before = nav.readText()
        for (entry in listOf("files/ctrl_key_mappings.json" to """{"mappings":{"KEYCODE_A":{"type":"action","action":9}}}""",
                "files/variations.json" to """{"variations":{"a":[false]}}""",
                "files/locale_layout_mapping.json" to """{"en":false}""")) {
            assertTrue(restore(entry, current to settings(words to "[]")) is RestoreResult.Failure)
            assertFalse(prefs.contains(words))
            assertEquals(before, nav.readText())
        }
    }

    @Test fun notificationFailureAfterPublicationIsReportedWithoutUndoingTheCommit() {
        val wrapper = object : android.content.ContextWrapper(app) {
            override fun sendBroadcast(intent: android.content.Intent) {
                throw SecurityException("synthetic")
            }
        }
        val uri = archive(current to settings(words to """["Published"]"""))
        val result = runBlocking { RestoreManager.restore(wrapper, uri) } as RestoreResult.Success
        assertTrue(result.refreshIncomplete)
        assertEquals("Published", UserDictionaryStore().getSnapshot().single().word)
    }

    @Test fun diagnosticKeyEventsCannotReconstructTextOrHardwareBinding() {
        val raw = KeyboardEventTracker.KeyEventInfo(KeyEvent.KEYCODE_A, "KEYCODE_A", "ime_service",
            "KEY_DOWN", 321, 543, 257, 0, 0, 0, 97, 97, 97, false, false, false,
            resolvedLayout = "private", outputKeyCode = KeyEvent.KEYCODE_A, outputKeyCodeName = "KEYCODE_A")
        val safe = raw.forReport()
        assertEquals(KeyEvent.KEYCODE_UNKNOWN, safe.keyCode)
        assertEquals(KeyEvent.KEYCODE_UNKNOWN, safe.rawKeyCode)
        assertEquals(0, safe.deviceId)
        assertEquals(0, safe.scanCode)
        assertEquals(0, safe.unicodeChar)
        assertEquals(0, safe.rawUnicodeChar)
        assertEquals(0, safe.effectiveUnicodeChar)
        assertNull(safe.resolvedLayout)
        assertNull(safe.outputKeyCode)
        assertNull(safe.outputKeyCodeName)
    }

    @Test fun inspectionAsksOnlyForSettingsWithoutAPairAndNeverMutatesThem() {
        configureSwitch()
        val encoded = prefs.getString(SettingsManager.KEY_LANGUAGE_SWITCH_PAIR, null)!!
        fun needsChoice(vararg files: Pair<String, String>): Boolean {
            val result = runBlocking { RestoreManager.inspect(app, archive(*files)) }
            return (result as RestoreInspectionResult.Success).needsSwitchScope
        }
        assertTrue(needsChoice(legacy to settings("long_press_threshold" to 400L)))
        assertTrue(needsChoice(current to settings(words to "[]")))
        assertFalse(needsChoice(current to settings(SettingsManager.KEY_LANGUAGE_SWITCH_PAIR to encoded)))
        val file = "files/variations.json" to """{"emailVariations":["mail"]}"""
        assertFalse(needsChoice(file))
        assertFalse(needsChoice(file, current to settings()))
        assertTrue(runBlocking { RestoreManager.restore(app, archive(file), fullSettingsRestore = true) }
            is RestoreResult.Success)
        assertEquals(LanguageSwitchConfig(pair, key, true), store.read(app))
    }

    @Test fun adaptingForAnotherDeviceStillRequiresReregistrationAndKeepsDeviceProfile() {
        configureSwitch()
        val profile = "physical_keyboard_profile_override"
        prefs.edit().putString(profile, "auto").commit()
        val uri = archive(current to settings(profile to "other",
            SettingsManager.KEY_LANGUAGE_SWITCH_PAIR to prefs.getString(SettingsManager.KEY_LANGUAGE_SWITCH_PAIR, null)!!))
        assertTrue(runBlocking { RestoreManager.restore(app, uri, RestoreManager.ImportMode.ADAPT_TO_CURRENT_DEVICE) }
            is RestoreResult.Success)
        assertEquals("auto", prefs.getString(profile, null))
        assertEquals(LanguageSwitchConfig(pair), store.read(app))
    }

    @Test fun explicitNavNoneSurvivesNextInitializationWithoutResurrectingDefaults() {
        val raw = """{"mappings":{"KEYCODE_N":{"type":"none"}}}"""
        assertTrue(restore("files/ctrl_key_mappings.json" to raw) is RestoreResult.Success)
        SettingsManager.initializeNavModeMappingsFile(app)
        assertEquals(raw, SettingsManager.getNavModeMappingsFile(app).readText())
        assertFalse(KeyMappingLoader.loadCtrlKeyMappings(app.assets, app).containsKey(KeyEvent.KEYCODE_N))
    }

    @Test fun restoredReplacementsRetainCaseWhitespaceAndMetadata() {
        val value = JSONObject().put("__name", "Synthetic").put("Alpha", "  First\nSecond  ").toString()
        assertTrue(restore(current to settings("auto_correct_custom_en" to value)) is RestoreResult.Success)
        assertEquals(mapOf("Alpha" to "  First\nSecond  "), SettingsManager.getCustomAutoCorrections(app, "en"))
    }

    @Test fun oldAllowedListDefaultsToSpaceWithoutInheritingLocalException() {
        seedSnippet()
        assertTrue(restore(current to settings(listKey to """{"abc":"Other"}""",
            allowed to setOf("abc"), enabled to true)) is RestoreResult.Success)
        assertTrue(SettingsManager.snippetOptions(app, "abc").allow)
        assertTrue(SettingsManager.snippetOptions(app, "abc").addSpace)
    }

    @Test fun absentSwitchAndEmptyPreferencesDoNotTouchExistingOptionsDuringFileRestore() {
        seedSnippet()
        configureSwitch()
        assertTrue(restore(current to settings(), "files/user_defaults.json" to "[]") is RestoreResult.Success)
        assertEquals(setOf("abc"), SettingsManager.prefixlessAllowed(app))
        assertEquals(setOf("abc"), SettingsManager.prefixlessNoSpace(app))
        assertTrue(SettingsManager.getPrefixlessEnabled(app))
        assertEquals(LanguageSwitchConfig(pair, key, true), store.read(app))
    }

    @Test fun directBootSchemaAndDisabledNetworkFeaturesStayFixed() {
        val schema = DirectBootKeyboardConfig::class.java.getDeclaredField("SNAPSHOT_SCHEMA")
            .apply { isAccessible = true }.get(null) as Map<*, *>
        assertEquals(rocks.pkb.plektra.publicBootKeys, schema.keys)
        assertFalse(DirectBootKeyboardConfig.isSnapshotKey("clicks_meta_button_mode"))
        assertFalse(DirectBootKeyboardConfig.isSnapshotKey("clipboard_history_enabled"))
        assertFalse(DirectBootKeyboardConfig.isSnapshotKey("privacy_local"))
        assertEquals(11, DirectBootKeyboardConfig.LOCKED_FEATURE_OVERRIDES.size)
        assertTrue(DirectBootKeyboardConfig.LOCKED_FEATURE_OVERRIDES.values.all { it == false })
        assertFalse(BuildConfig.ENABLE_GITHUB_UPDATE_CHECKS)
        assertTrue(BuildConfig.TYPING_TRAINING_UPLOAD_URL.isEmpty())
    }

    @Test fun changedDocumentCannotTurnAPartialChoiceIntoPairReplacement() {
        configureSwitch()
        val partial = archive(current to settings("long_press_threshold" to 400L))
        val inspection = runBlocking { RestoreManager.inspect(app, partial) } as RestoreInspectionResult.Success
        val pairKey = SettingsManager.KEY_LANGUAGE_SWITCH_PAIR
        val changed = archive(current to settings(pairKey to prefs.getString(pairKey, null)!!))
        File(changed.path!!).copyTo(File(partial.path!!), overwrite = true)
        assertTrue(runBlocking { RestoreManager.restore(app, partial, inspection = inspection) }
            is RestoreResult.Failure)
        assertTrue(store.read(app).enabled)
    }

    @Test fun lockedEntryPointsRejectBeforeOpeningAnyDocument() {
        val users = shadowOf(app.getSystemService(android.os.UserManager::class.java))
        val locked = object : android.content.ContextWrapper(app) {
            override fun getCacheDir(): File = error("Credential storage accessed while locked")
        }
        try {
            users.setUserUnlocked(false)
            assertTrue(runBlocking { RestoreManager.inspect(locked, Uri.EMPTY) } is RestoreInspectionResult.Failure)
            assertTrue(runBlocking { RestoreManager.restore(locked, Uri.EMPTY) } is RestoreResult.Failure)
            assertTrue(runBlocking { BackupManager.createBackup(locked, Uri.EMPTY) } is BackupResult.Failure)
        } finally {
            users.setUserUnlocked(true)
        }
    }

    @Test fun failedPublicationDoesNotNotifyOrLeaveAnImportedMappingOrMigrationMarker() {
        val original = """{"mappings":{"KEYCODE_N":{"type":"none"}}}"""
        val nav = SettingsManager.getNavModeMappingsFile(app).apply { writeText(original) }
        val before = prefs.all
        val sent = mutableListOf<String?>()
        val context = object : android.content.ContextWrapper(app) {
            override fun sendBroadcast(intent: android.content.Intent) { sent.add(intent.action) }
        }
        val uri = archive("files/ctrl_key_mappings.json" to """{"mappings":{}}""")
        DirectBootKeyboardConfig.awaitPendingRefresh()
        var failOnce = true
        DirectBootKeyboardConfig.faultInjector = { stage ->
            if (stage == "capture" && failOnce) {
                failOnce = false
                throw java.io.IOException("synthetic")
            }
        }
        try {
            assertTrue(runBlocking { RestoreManager.restore(context, uri) } is RestoreResult.Failure)
            assertFalse(failOnce)
            assertEquals(before, prefs.all)
            assertEquals(original, nav.readText())
            assertTrue(sent.isEmpty())
        } finally {
            DirectBootKeyboardConfig.faultInjector = null
        }
    }

    private fun seedSnippet() {
        assertTrue(SettingsManager.editSnippet(app, emptyMap(), null, "ABC", "Local", true, false))
        SettingsManager.setPrefixlessEnabled(app, true)
    }

    @Test fun unrelatedPreferencesPreserveSwitchAndAllSnippetOptions() {
        configureSwitch()
        seedSnippet()
        assertTrue(restore(current to settings(SettingsManager.KEY_HANGUL_DOUBLE_TAP_INTERVAL to 105L))
            is RestoreResult.Success)
        assertEquals(110L, SettingsManager.getHangulDoubleTapIntervalMs(app))
        assertFalse(SettingsManager.getHangulDoubleTapEnabled(app))
        assertEquals(LanguageSwitchConfig(pair, key, true), store.read(app))
        assertEquals(setOf("abc"), SettingsManager.prefixlessAllowed(app))
        assertEquals(setOf("abc"), SettingsManager.prefixlessNoSpace(app))
        assertTrue(SettingsManager.getPrefixlessEnabled(app))
    }

    @Test fun explicitEmptyListResetsOptionsButMissingListDoesNot() {
        seedSnippet()
        assertTrue(restore(current to settings(enabled to false)) is RestoreResult.Success)
        assertFalse(SettingsManager.getPrefixlessEnabled(app))
        assertEquals(setOf("abc"), SettingsManager.prefixlessAllowed(app))
        assertTrue(restore(current to settings(listKey to "{}")) is RestoreResult.Success)
        assertTrue(SettingsManager.getSnippets(app).isEmpty())
        assertTrue(SettingsManager.prefixlessAllowed(app).isEmpty())
        assertTrue(SettingsManager.prefixlessNoSpace(app).isEmpty())
    }

    @Test fun olderListWithReusedKeyDoesNotInheritLocalOptions() {
        seedSnippet()
        assertTrue(restore(legacy to settings(listKey to """{"Abc":"Other"}""")) is RestoreResult.Success)
        assertEquals("Other", SettingsManager.getSnippets(app)["abc"])
        assertFalse(SettingsManager.getPrefixlessEnabled(app))
        assertFalse(SettingsManager.snippetOptions(app, "abc").allow)
        assertTrue(SettingsManager.snippetOptions(app, "abc").addSpace)
    }

    @Test fun mixedOwnersCannotAttachConsentOrSpacingInEitherZipOrder() {
        seedSnippet()
        val old = legacy to settings(listKey to """{"abc":"One"}""", enabled to true,
            allowed to setOf("abc"), spacing to setOf("abc"))
        val newer = current to settings(listKey to """{"ABC":"Two"}""")
        val before = prefs.all
        for (files in listOf(arrayOf(old, newer), arrayOf(newer, old))) {
            assertTrue(restore(*files) is RestoreResult.Failure)
            assertEquals(before, prefs.all)
        }
    }

    @Test fun currentListPreservesDistinctUnicodeAndIndependentOptions() {
        val json = """{"가":"one","가":"two","ABC":"  three  "}"""
        assertTrue(restore(current to settings(listKey to json, enabled to true,
            allowed to setOf("가", "abc"), spacing to setOf("가"))) is RestoreResult.Success)
        assertEquals("  three  ", SettingsManager.getSnippets(app)["abc"])
        assertEquals(setOf("가", "abc"), SettingsManager.prefixlessAllowed(app))
        assertEquals(setOf("가"), SettingsManager.prefixlessNoSpace(app))
    }

    @Test fun validPairRequiresRegistrationAndSeparateOptInEvenOnSameDevice() {
        configureSwitch()
        val encoded = prefs.getString(SettingsManager.KEY_LANGUAGE_SWITCH_PAIR, null)!!
        assertTrue(restore(current to settings(SettingsManager.KEY_LANGUAGE_SWITCH_PAIR to encoded,
            SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED to true)) is RestoreResult.Success)
        assertEquals(LanguageSwitchConfig(pair), store.read(app))
        store.setEnabled(app, true)
        assertFalse(store.read(app).enabled)
        assertTrue(store.register(app, key))
        assertFalse(store.read(app).enabled)
        store.setEnabled(app, true)
        assertTrue(store.read(app).enabled)
    }

    @Test fun restoredOnBitCannotArmAKeyThatWasRegisteredButNeverEnabled() {
        store.setPair(app, pair)
        assertTrue(store.register(app, key))
        prefs.edit().putBoolean(SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED, true).commit()
        assertFalse(store.read(app).enabled)
        store.setEnabled(app, true)
        assertTrue(store.read(app).enabled)
        store.setEnabled(app, false)
        prefs.edit().putBoolean(SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED, true).commit()
        assertFalse(store.read(app).enabled)
    }

    @Test fun systemCopyMissingLocalFileCannotEnableSwitch() {
        configureSwitch()
        assertTrue(File(app.noBackupFilesDir, "language-switch-key.json").delete())
        assertEquals(LanguageSwitchConfig(pair), store.read(app))
    }

    @Test fun oldDictionaryCannotReturnOnDeferredUseOrNextWrite() {
        val store = UserDictionaryStore()
        store.addWord(app, "SyntheticOld", autoLearned = true)
        val later = { store.markUsed(app, "SyntheticOld") }
        assertTrue(restore(current to settings(words to """[{"w":"NewWord","f":2,"u":3,"a":true}]"""))
            is RestoreResult.Success)
        assertEquals(listOf("NewWord"), store.getSnapshot().map { it.word })
        later()
        UserDictionaryStore().addWord(app, "Added", autoLearned = true)
        assertEquals(setOf("NewWord", "Added"), store.loadUserEntries(app).map { it.word }.toSet())
        assertFalse(prefs.getString(words, "")!!.contains("SyntheticOld"))
    }

    @Test fun oldStringArrayCanBeReadAndExtendedWithoutLoss() {
        assertTrue(restore(legacy to settings(words to """["OldStyle"]""")) is RestoreResult.Success)
        val store = UserDictionaryStore()
        assertEquals("OldStyle", store.loadUserEntries(app).single().word)
        store.addWord(app, "More", autoLearned = true)
        assertEquals(2, store.loadUserEntries(app).size)
    }

    @Test fun malformedPrivateGroupsFailBeforeOtherPreferencesOrFilesChange() {
        seedSnippet()
        prefs.edit().putString(words, """[{"w":"Keep"}]""").putString("auto_correct_custom_en", "{}").commit()
        val before = prefs.all
        val file = File(app.filesDir, "user_defaults.json").apply { writeText("[]") }
        val bad = listOf(
            words to """[{"w":"secret","a":1}]""", words to """[{"w":1}]""",
            words to """[{"w":"A"},{"w":"a"}]""", words to """[{"w":"A","u":"1"}]""",
            words to """[{"w":"A","f":1.5}]""", words to """["x",{}]""",
            "user_dictionary_blocked_words" to """[false]""",
            "auto_correct_custom_en" to """{"k":1}""", "auto_correct_custom_en" to """{"k":"a","k":"b"}""",
            "auto_correct_custom_en" to """{"k":"secret"} trailing""",
            "auto_correct_custom_en" to """{"key":"A","Key":"B"}""",
            "auto_correct_custom_en" to 123, listKey to """{"a":"A","A":"B"}"""
        )
        for (entry in bad) {
            val uri = archive(current to settings(entry, "keyboard_layout" to "changed"),
                "files/user_defaults.json" to """[{"w":"Other"}]""")
            assertTrue(runBlocking { RestoreManager.inspect(app, uri) } is RestoreInspectionResult.Failure)
            val failure = runBlocking { RestoreManager.restore(app, uri) } as RestoreResult.Failure
            assertFalse(failure.reason.contains("secret"))
            assertEquals(before, prefs.all)
            assertEquals("[]", file.readText())
        }
    }

    @Test fun malformedDefaultDictionaryIsNeverPublished() {
        val file = File(app.filesDir, "user_defaults.json").apply { writeText("[]") }
        for (bad in listOf("{}", """[{"w":false}]""", """[{"w":"x","f":"bad"}]""")) {
            assertTrue(restore("files/user_defaults.json" to bad) is RestoreResult.Failure)
            assertEquals("[]", file.readText())
        }
    }

    @Test fun duplicateCanonicalEntriesCannotSilentlyReplaceData() {
        val data = settings(words to "[]")
        assertTrue(restore(current to data, "./$current" to data) is RestoreResult.Failure)
        assertTrue(restore(current to """{"entries":{},"entries":{"user_dictionary_entries":{"type":"string","value":"[]"}}}""")
            is RestoreResult.Failure)
    }

    @Test fun failedPublicationRestoresOriginalDictionaryAndRegistration() {
        configureSwitch()
        val dictionary = UserDictionaryStore()
        dictionary.addWord(app, "Original", autoLearned = true)
        val before = prefs.all
        DirectBootKeyboardConfig.awaitPendingRefresh()
        var first = true
        DirectBootKeyboardConfig.faultInjector = {
            if (it == "capture" && first) {
                first = false
                throw java.io.IOException("synthetic")
            }
        }
        try {
            assertTrue(restore(current to settings(words to "[]", SettingsManager.KEY_LANGUAGE_SWITCH_PAIR to
                prefs.getString(SettingsManager.KEY_LANGUAGE_SWITCH_PAIR, null)!!)) is RestoreResult.Failure)
            assertFalse(first)
            assertEquals(before, prefs.all)
            assertTrue(store.read(app).enabled)
            assertEquals("Original", dictionary.getSnapshot().single().word)
        } finally {
            DirectBootKeyboardConfig.faultInjector = null
        }
    }

    @Test fun barArrangementAndEverySlimFlagRoundTripInApplicationZip() {
        val profile = KeyboardBarProfile(false, true, false, true, false)
        KeyboardBarConfiguration.setArrangement(app, KeyboardBarArrangement.ACTIONS_FIRST)
        KeyboardBarConfiguration.setSlimProfile(app, profile)
        prefs.edit().putBoolean("auto_capitalize_first_letter", true).commit()
        val uri = Uri.fromFile(File.createTempFile("bar-", ".zip", app.cacheDir))
        assertTrue(runBlocking { BackupManager.createBackup(app, uri) } is BackupResult.Success)
        prefs.edit().clear().commit()
        val result = runBlocking { RestoreManager.restore(app, uri) } as RestoreResult.Success
        assertEquals(6, result.preferencesSummary.appliedKeys.count {
            it.startsWith("plektra_prefs:keyboard_bar_slim_") || it == "plektra_prefs:keyboard_bar_arrangement"
        })
        val config = KeyboardBarConfiguration.read(app)
        assertEquals(profile, config.slimProfile)
        assertEquals(KeyboardBarArrangement.ACTIONS_FIRST, config.arrangement)
    }

    @Test fun debugReportAndDiagnosticBuffersContainNoPrivatePayload() {
        configureSwitch()
        seedSnippet()
        val token = prefs.getString(SettingsManager.KEY_LANGUAGE_SWITCH_REGISTRATION, null)!!
        prefs.edit().putString(words, "dictPrivate").putString("user_dictionary_blocked_words", "blockedPrivate")
            .putString("launcher_shortcuts", "launchPrivate").putString("auto_correct_custom_en", "mapPrivate")
            .putString("api_key", "credentialPrivate").commit()
        rocks.pkb.plektra.EditorSession.active = rocks.pkb.plektra.EditorSession(
            org.mockito.Mockito.mock(android.view.inputmethod.InputConnection::class.java), { true }, { true })
        DebugCaptureStore.begin()
        DebugCaptureStore.recordAutoCorrectionCommit("inputPrivate", "outputPrivate", DebugCaptureStore.AutoCorrectionTrigger.SPACE)
        DebugCaptureStore.recordSuggestionsUpdated(listOf(SuggestionResult("candidatePrivate", 0, 1.0, SuggestionSource.USER)))
        assertEquals(1, DebugCaptureStore.autoCorrectionsSnapshot().size)
        assertEquals(1, DebugCaptureStore.suggestionsSnapshot().size)
        val method = Class.forName("rocks.pkb.plektra.MainActivityKt").declaredMethods
            .single { it.name == "buildKeyboardDebugReport" }.apply { isAccessible = true }
        val report = method.invoke(null, app, null, emptyList<Any>(), true, true) as String
        val all = report + DebugCaptureStore.autoCorrectionsSnapshot() + DebugCaptureStore.suggestionsSnapshot()
        for (secret in listOf(token, "dictPrivate", "blockedPrivate", "launchPrivate", "mapPrivate",
            "credentialPrivate", "inputPrivate", "outputPrivate", "candidatePrivate", "snippets_v1")) {
            assertFalse(all.contains(secret))
        }
    }

    @Test fun directBootStillProjectsOnlyExistingBarKeysAndNoPrivateSettings() {
        configureSwitch()
        seedSnippet()
        KeyboardBarConfiguration.setArrangement(app, KeyboardBarArrangement.SHARED)
        val snapshot = DirectBootKeyboardConfig(app)
        assertTrue(snapshot.refresh(prefs, app.filesDir))
        assertEquals("SHARED", snapshot.read()["keyboard_bar_arrangement"])
        assertFalse(snapshot.read().keys.any { it.startsWith("snippets_") || it.startsWith("custom_language_switch") })
        assertFalse(DirectBootKeyboardConfig.isSnapshotKey(words))
        assertFalse(DirectBootKeyboardConfig.isSnapshotKey(SettingsManager.KEY_HANGUL_DOUBLE_TAP))
    }

    private val threshold = "long_press_threshold"
    private val defaults = "files/user_defaults.json"

    private fun manifest(vararg paths: String) =
        BackupMetadata(1, "synthetic", "test", paths.toList()).toJsonString()

    private fun assertRejected(uri: Uri) {
        val before = prefs.all
        assertTrue(runBlocking { RestoreManager.inspect(app, uri) } is RestoreInspectionResult.Failure)
        assertTrue(runBlocking { RestoreManager.restore(app, uri) } is RestoreResult.Failure)
        assertEquals(before, prefs.all)
    }

    @Test fun completeInventoryAndLegacyPartialBothImportOnlySelectedData() {
        configureSwitch()
        val value = settings(threshold to 400L)
        assertTrue(restore("backup_meta.json" to manifest(current), current to value) is RestoreResult.Success)
        assertEquals(400L, prefs.getLong(threshold, 0))
        assertTrue(restore(legacy to settings(threshold to 500L)) is RestoreResult.Success)
        assertEquals(500L, prefs.getLong(threshold, 0))
        assertEquals(LanguageSwitchConfig(pair, key, true), store.read(app))
    }

    @Test fun missingDeclaredComponentAndInvalidInventoriesFailBeforeWriting() {
        prefs.edit().putLong(threshold, 900L).commit()
        for (body in listOf(manifest(current, defaults), manifest(current, current), manifest(defaults),
            """{"components":"invalid"}""", """{"components":[false]}""")) {
            assertRejected(archive("backup_meta.json" to body, current to settings(threshold to 400L)))
        }
    }

    @Test fun truncationBetweenCompleteMembersIsNotALegacyPartialBackup() {
        val uri = archive(current to settings(threshold to 500L), defaults to "[]")
        val file = File(uri.path!!)
        val data = file.readBytes()
        val end = data.toString(Charsets.ISO_8859_1).indexOf("PK\u0003\u0004", 4)
        assertTrue(end > 0)
        file.writeBytes(data.copyOf(end))
        assertRejected(uri)
    }

    @Test fun centralDirectoryMustAgreeWithLocalHeaderAndPayload() {
        for (offset in listOf(16, 42, 46)) { // CRC, local header offset and first filename byte
            val uri = archive(current to settings(threshold to 400L))
            val file = File(uri.path!!)
            val data = file.readBytes()
            val central = data.toString(Charsets.ISO_8859_1).indexOf("PK\u0001\u0002")
            assertTrue(central > 0)
            data[central + offset] = (data[central + offset].toInt() xor 1).toByte()
            file.writeBytes(data)
            assertRejected(uri)
        }
    }

    @Test fun documentSwapWithSameInventoryAndScopeIsRejected() {
        val uri = archive(current to settings(threshold to 400L))
        val inspection = runBlocking { RestoreManager.inspect(app, uri) } as RestoreInspectionResult.Success
        val before = prefs.all
        val replacement = archive(current to settings(threshold to 800L))
        File(replacement.path!!).copyTo(File(uri.path!!), overwrite = true)
        assertTrue(runBlocking { RestoreManager.restore(app, uri, inspection = inspection) } is RestoreResult.Failure)
        assertEquals(before, prefs.all)
    }

    @Test fun aliasRootStillReportsMigratedLayoutAsAnAppRelativePath() {
        val root = app.filesDir.canonicalFile
        val alias = File(app.cacheDir, "alias")
        Files.createSymbolicLink(alias.toPath(), root.toPath())
        val context = object : ContextWrapper(app) { override fun getFilesDir() = alias }
        fun layout(c: String) = """{"name":"alias_test","mappings":{"KEYCODE_A":{"lowercase":"$c","uppercase":"${c.uppercase()}"}}}"""
        val path = "keyboard_layouts/alias_test.json"
        File(root, path).apply { parentFile!!.mkdirs(); writeText(layout("x")) }
        val migrated = rocks.pkb.plektra.data.layout.LayoutFileStore.getLayoutFile(context, "alias_test")
        val uri = archive("files/$path" to layout("z"))
        val result = runBlocking { RestoreManager.restore(context, uri) } as RestoreResult.Success
        assertEquals(listOf("keyboard_layouts/${migrated.name}"), result.fileSummary.restoredFiles)
        assertEquals("z", JSONObject(migrated.readText()).getJSONObject("mappings")
            .getJSONObject("KEYCODE_A").getString("lowercase"))
    }

    @Test fun twoFileRestoresDuringCompositionApplyOnlyTheLatestLayoutAtTheBoundary() {
        fun layout(c: String) = """{"name":"queued","mappings":{"KEYCODE_A":{"lowercase":"$c","uppercase":"${c.uppercase()}"}}}"""
        val path = "keyboard_layouts/queued.json"
        File(app.filesDir, path).apply { parentFile!!.mkdirs(); writeText(layout("x")) }
        SettingsManager.setKeyboardLayoutAutoByLocale(app, false)
        SettingsManager.setKeyboardLayout(app, "queued")
        val controller = Robolectric.buildService(PhysicalKeyboardInputMethodService::class.java).create()
        try {
            val ime = controller.get()
            shadowOf(Looper.getMainLooper()).idle()
            val session = ime.javaClass.getDeclaredField("hangul")
                .apply { isAccessible = true }.get(ime) as HangulEditorSession
            val connection = HangulTestEditor()
            assertTrue(session.input(connection, 'ㄱ'))
            for (c in listOf("y", "z")) {
                assertTrue(restore("files/$path" to layout(c)) is RestoreResult.Success)
                shadowOf(Looper.getMainLooper()).idle()
                assertEquals('x', LayoutMappingRepository.getCharacter(KeyEvent.KEYCODE_A, false))
                connection.expect("ㄱ", "ㄱ")
            }
            session.finish(connection)
            ime.javaClass.getDeclaredMethod("applyRestoredLayoutIfIdle").apply { isAccessible = true }.invoke(ime)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals('z', LayoutMappingRepository.getCharacter(KeyEvent.KEYCODE_A, false))
            connection.expect("ㄱ")
        } finally {
            controller.destroy()
        }
    }

    @Test fun staleNavEditorCannotResaveItsPreImportMap() {
        val stale = (KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z).plus(listOf(KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_GRAVE))
            .associateWith { KeyMappingLoader.CtrlMapping("none", "") }
        val nav = """{"mappings":{"KEYCODE_A":{"type":"action","action":"copy"}}}"""
        assertTrue(restore("files/ctrl_key_mappings.json" to nav) is RestoreResult.Success)
        val latest = saveEditedNavMapping(app, stale, KeyEvent.KEYCODE_B, KeyMappingLoader.CtrlMapping("action", "paste"))
        assertEquals(KeyMappingLoader.CtrlMapping("action", "copy"), latest[KeyEvent.KEYCODE_A])
        assertEquals(nav, SettingsManager.getNavModeMappingsFile(app).readText())
        val changed = saveEditedNavMapping(app, latest, KeyEvent.KEYCODE_B, KeyMappingLoader.CtrlMapping("action", "paste"))
        assertEquals(latest[KeyEvent.KEYCODE_A], changed[KeyEvent.KEYCODE_A])
        assertEquals(KeyMappingLoader.CtrlMapping("action", "paste"), changed[KeyEvent.KEYCODE_B])
    }

    @Test fun sameUuidReplayAndLegacyOffBothRequireNewPhysicalRegistration() {
        for (on in listOf(false, true)) {
            configureSwitch()
            val file = File(app.noBackupFilesDir, "language-switch-key.json")
            val old = JSONObject(file.readText()).put("version", 1).apply { remove("enabledFor") }
            file.writeText(old.toString())
            prefs.edit().putBoolean(SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED, on).putLong(threshold, 580L).commit()
            store.setEnabled(app, true)
            assertEquals(LanguageSwitchConfig(pair), store.read(app))
            store.upgradeLocalBinding(app)
            assertFalse(file.exists())
            assertFalse(prefs.contains(SettingsManager.KEY_LANGUAGE_SWITCH_REGISTRATION))
            assertFalse(prefs.getBoolean(SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED, true))
            prefs.edit().putString(SettingsManager.KEY_LANGUAGE_SWITCH_REGISTRATION, old.getString("registration"))
                .putBoolean(SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED, true).commit()
            assertEquals(LanguageSwitchConfig(pair), store.read(app))
            assertTrue(store.register(app, key))
            assertFalse(store.read(app).enabled)
            store.setEnabled(app, true)
            val confirmed = file.readText()
            repeat(3) { store.upgradeLocalBinding(app) }
            assertEquals(confirmed, file.readText())
            assertEquals(LanguageSwitchConfig(pair, key, true), store.read(app))
            assertEquals(580L, prefs.getLong(threshold, 0))
        }
    }

    @Test fun failedFileRecoveryStillRollsBackPrefsAndInvalidatesDelayedLearning() {
        checkRecovery(failFiles = true, failPrefs = false)
    }

    @Test fun failedPreferenceRecoveryStillRestoresFilesAndProtectsUnrelatedWrites() {
        checkRecovery(failFiles = false, failPrefs = true)
    }

    @Test fun failureAfterRealCommitRollsBackOnlyTargetedKeysAndFiles() {
        checkRecovery(failFiles = false, failPrefs = false)
    }

    @Test fun lostRecoveryCopyDoesNotCauseDeletionOfTheOnlyRemainingFile() {
        checkRecovery(failFiles = true, failPrefs = false, loseCopy = true)
    }

    private fun checkRecovery(failFiles: Boolean, failPrefs: Boolean, loseCopy: Boolean = false) {
        val file = File(app.filesDir, "user_defaults.json").apply { writeText("[]") }
        val secret = "synthetic-error-1337"
        prefs.edit().putLong(threshold, 700L).putString(words, "[]").commit()
        val revision = UserDictionaryStore.restoreRevision
        var commits = 0
        var applied = false
        val ctx = object : ContextWrapper(app) {
            override fun getFilesDir(): File {
                if (failFiles && !loseCopy && commits > 0) error(secret)
                return app.filesDir
            }
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                val original = app.getSharedPreferences(name, mode)
                if (name != "plektra_prefs") return original
                return object : SharedPreferences by original {
                    override fun edit(): SharedPreferences.Editor {
                        val delegate = original.edit()
                        return object : SharedPreferences.Editor by delegate {
                            override fun commit(): Boolean {
                                if (++commits == 1) {
                                    applied = delegate.commit() && file.readText().contains("New") &&
                                        original.getLong(threshold, 0) == 400L
                                    if (loseCopy) {
                                        val working = app.cacheDir.listFiles()!!.single { it.name.startsWith("restore_") }
                                        check(File(working, "rollback/user_defaults.json").delete())
                                    }
                                    original.edit().putString("outside", "concurrent").commit()
                                    error(secret)
                                }
                                return !failPrefs && delegate.commit()
                            }
                        }
                    }
                }
            }
        }
        val uri = archive(current to settings(threshold to 400L, words to """[{"w":"New"}]"""),
            defaults to """[{"w":"New"}]""")
        val result = runBlocking { RestoreManager.restore(ctx, uri) } as RestoreResult.Failure
        assertTrue(applied)
        assertEquals(2, commits)
        assertEquals(failFiles || failPrefs, result.recoveryIncomplete)
        assertEquals(failFiles, result.reason.contains("dictionary defaults"))
        assertEquals(failPrefs, result.reason.contains("settings"))
        assertFalse(result.reason.contains(secret))
        assertEquals(failFiles, file.readText().contains("New"))
        assertEquals(if (failPrefs) 400L else 700L, prefs.getLong(threshold, 0))
        assertEquals("concurrent", prefs.getString("outside", null))
        assertTrue(UserDictionaryStore.restoreRevision > revision)
        val retained = app.cacheDir.listFiles().orEmpty().filter { File(it, "rollback/preferences.json").exists() }
        assertEquals(if (result.recoveryIncomplete) 1 else 0, retained.size)
        if (retained.isNotEmpty()) {
            val copy = File(retained.single(), "rollback/user_defaults.json")
            if (loseCopy) assertFalse(copy.exists()) else assertEquals("[]", copy.readText())
        }
    }
}
