package rocks.pkb.plektra

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.backup.PreferenceValue
import rocks.pkb.plektra.backup.PreferencesBackupHelper
import rocks.pkb.plektra.core.InputContextState
import rocks.pkb.plektra.inputmethod.DirectBootKeyboardConfig
import rocks.pkb.plektra.inputmethod.HangulInputPolicy
import rocks.pkb.plektra.inputmethod.expansion.TextExpansionEngine
import rocks.pkb.plektra.inputmethod.expansion.permitsPrefixlessSnippets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PrefixlessSnippetSettingsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val prefs get() = SettingsManager.getPreferences(app)
    private val entries get() = SettingsManager.getSnippets(app)
    private val allowed get() = SettingsManager.prefixlessAllowed(app)
    private val listKey = SettingsManager.KEY_SNIPPETS
    private val global = SettingsManager.KEY_PREFIXLESS_ENABLED
    private val permissions = SettingsManager.KEY_PREFIXLESS_ALLOWED

    @Before fun reset() { prefs.edit().clear().commit() }

    private val spacing = SettingsManager.KEY_PREFIXLESS_NO_SPACE
    private val exceptions get() = SettingsManager.prefixlessNoSpace(app)

    @Test fun missingSpacingDefaultsToOnWithoutMigratingOldOrNewEntries() {
        prefs.edit().putString(listKey, """{"old":"Legacy"}""").commit()
        assertTrue(SettingsManager.snippetOptions(app, "old").addSpace)
        assertTrue(SettingsManager.snippetOptions(app, null).addSpace)
        assertFalse(prefs.contains(spacing))
        assertTrue(SettingsManager.editSnippet(app, entries, null, "new", "New", true))
        assertTrue(exceptions.isEmpty())
        assertFalse(SettingsManager.getPrefixlessEnabled(app))
        assertEquals(setOf("new"), allowed)
    }

    @Test fun spacingOnlyEditPreservesOriginalJsonAndIndependentPermissions() {
        val raw = """{ "addr" : "  A\n  " }"""
        prefs.edit().putString(listKey, raw).putStringSet(permissions, setOf("addr")).commit()
        for (space in listOf(false, true)) {
            assertTrue(SettingsManager.editSnippet(app, entries, "addr", "ADDR", "  A\n  ", true, space))
            assertEquals(raw, prefs.getString(listKey, null))
            assertEquals(space, "addr" !in exceptions)
            assertEquals(setOf("addr"), allowed)
        }
    }

    @Test fun disablingThenEnablingPermissionRemembersTheHiddenSwitch() {
        assertTrue(SettingsManager.editSnippet(app, entries, null, "A", "value", true, false))
        for (allow in listOf(false, true)) {
            assertTrue(SettingsManager.editSnippet(app, entries, "a", "A", "value", allow))
            assertEquals(allow, "a" in allowed)
            assertEquals(setOf("a"), exceptions)
        }
    }

    @Test fun foldedRenameMovesSpacingAndCollisionCannotModifyEitherItem() {
        assertTrue(SettingsManager.editSnippet(app, entries, null, "A", "1", true, false))
        assertTrue(SettingsManager.editSnippet(app, entries, null, "B", "2", true))
        assertFalse(SettingsManager.editSnippet(app, entries, "a", "B", "3", true, true))
        assertEquals(setOf("a"), exceptions)
        assertEquals(mapOf("a" to "1", "b" to "2"), entries)
        assertTrue(SettingsManager.editSnippet(app, entries, "a", "ㄴEmail", "3", true))
        assertEquals(setOf("ㄴemail"), exceptions)
        assertEquals(setOf("ㄴemail", "b"), allowed)
    }

    @Test fun deleteThenRecreateCannotInheritSpacing() {
        assertTrue(SettingsManager.editSnippet(app, entries, null, "A", "first", true, false))
        assertTrue(SettingsManager.editSnippet(app, entries, "a", null))
        assertTrue(exceptions.isEmpty())
        assertTrue(SettingsManager.editSnippet(app, entries, null, "a", "second", true))
        assertTrue(SettingsManager.snippetOptions(app, "a").addSpace)
    }

    @Test fun bulkReplacementKeepsOnlyUnchangedExceptions() {
        for (key in listOf("a", "b", "c")) {
            assertTrue(SettingsManager.editSnippet(app, entries, null, key, key, true, false))
        }
        SettingsManager.saveSnippets(app, mapOf("A" to "a", "b" to "changed", "d" to "d"))
        assertEquals(setOf("a"), exceptions)
        assertEquals(setOf("a"), allowed)
    }

    @Test fun staleDialogCannotOverwriteSpacingOnlyChangeOrIdenticalRestore() {
        assertTrue(SettingsManager.editSnippet(app, entries, null, "a", "A", true))
        val before = SettingsManager.snippetOptions(app, "a")
        assertTrue(SettingsManager.editSnippet(app, entries, "a", "a", "A", true, false))
        assertFalse(SettingsManager.editSnippet(app, entries, "a", "a", "A", true, true, before))
        val opened = SettingsManager.snippetOptions(app, "a")
        restore(prefs.all.mapValues { requireNotNull(it.value) })
        assertFalse(SettingsManager.editSnippet(app, entries, "a", "a", "A", true, true, opened))
        assertEquals(setOf("a"), exceptions)
    }

    @Test fun damagedSpacingDoesNotDestroySnippetsOrGrantExceptions() {
        prefs.edit().putString(listKey, """{"a":"A"}""").putString(spacing, "a").commit()
        assertTrue(exceptions.isEmpty())
        assertFalse(SettingsManager.editSnippet(app, entries, "a", null))
        SettingsManager.saveSnippets(app, emptyMap())
        assertEquals(mapOf("a" to "A"), entries)
        assertEquals("a", prefs.getString(spacing, null))
    }

    @Test fun fileBackupRoundTripsSpacingEvenForDisabledItems() {
        assertTrue(SettingsManager.editSnippet(app, entries, null, "ㄱㅅ", "  A\n B ", false, false))
        // Flush pending preference writes before the exporter enumerates XML files.
        assertTrue(prefs.edit().putBoolean(global, true).commit())
        val dir = java.io.File(app.cacheDir, "spacing-backup").apply { mkdirs() }
        assertTrue("prefs/plektra_prefs.json" in PreferencesBackupHelper.dumpSharedPreferences(app, dir))
        val archive = PreferencesBackupHelper.readPreferencesFromBackup(dir)
        assertEquals(setOf("ㄱㅅ"), archive.getValue("plektra_prefs").getValue(spacing).value)
        prefs.edit().clear().commit()
        PreferencesBackupHelper.restorePreferences(app, archive)
        assertEquals("  A\n B ", entries["ㄱㅅ"])
        assertTrue(allowed.isEmpty())
        assertEquals(setOf("ㄱㅅ"), exceptions)
    }

    @Test fun oldBackupsResetSpacingEvenForReusedShortcuts() {
        for (w10 in listOf(true, false)) {
            prefs.edit().putStringSet(spacing, setOf("a")).commit()
            val data = mutableMapOf<String, Any>(listKey to """{"a":"restored"}""")
            if (w10) {
                data[permissions] = setOf("a")
                data[global] = true
            }
            restore(data)
            assertTrue(exceptions.isEmpty())
            assertEquals(w10, "a" in allowed)
            assertEquals(w10, SettingsManager.getPrefixlessEnabled(app))
        }
    }

    @Test fun missingOrExcludedListCannotResetOrImportLocalSpacing() {
        assertTrue(SettingsManager.editSnippet(app, entries, null, "a", "A", false, false))
        restore(mapOf(spacing to emptySet<String>()))
        assertEquals(setOf("a"), exceptions)
        val incoming = mapOf(listKey to """{"b":"B"}""", spacing to setOf("b"))
            .mapValues { requireNotNull(PreferenceValue.fromAny(it.value)) }
        PreferencesBackupHelper.restorePreferences(app, mapOf("plektra_prefs" to incoming),
            excludedKeys = setOf("plektra_prefs:$listKey"))
        assertEquals(mapOf("a" to "A"), entries)
        assertEquals(setOf("a"), exceptions)
    }

    @Test fun restoringHiddenSpacingDoesNotCreatePermission() {
        restore(mapOf(listKey to """{"a":"A"}""", spacing to setOf("a")))
        assertEquals(setOf("a"), exceptions)
        assertTrue(allowed.isEmpty())
        assertFalse(SettingsManager.getPrefixlessEnabled(app))
        assertTrue(SettingsManager.editSnippet(app, entries, "a", "a", "A", true))
        assertFalse(SettingsManager.snippetOptions(app, "a").addSpace)
    }

    @Test fun spacingCannotBeExcludedWhileReplacingTheList() {
        assertTrue(SettingsManager.editSnippet(app, entries, null, "a", "A", true, false))
        val incoming = mapOf(listKey to requireNotNull(PreferenceValue.fromAny("""{"a":"B"}""")))
        assertTrue(runCatching {
            PreferencesBackupHelper.restorePreferences(app, mapOf("plektra_prefs" to incoming),
                excludedKeys = setOf("plektra_prefs:$spacing"))
        }.isFailure)
        assertEquals(mapOf("a" to "A"), entries)
        assertEquals(setOf("a"), exceptions)
        assertEquals(setOf("a"), allowed)
    }

    @Test fun invalidSpacingFailsBeforeRestoreEvenWithoutPermissions() {
        assertTrue(SettingsManager.editSnippet(app, entries, null, "a", "A", true, false))
        for (invalid in listOf("b", setOf("B"), setOf("absent"))) {
            assertTrue(runCatching { restore(mapOf(listKey to """{"b":"B"}""", spacing to invalid)) }.isFailure)
            assertEquals(mapOf("a" to "A"), entries)
            assertEquals(setOf("a"), exceptions)
        }
    }

    @Test fun backupFileCannotCoerceAStringToASpacingSet() {
        val dir = java.io.File(app.cacheDir, "bad-spacing").apply { mkdirs() }
        val data = org.json.JSONObject()
            .put(listKey, requireNotNull(PreferenceValue.fromAny("""{"a":"A"}""")).toJson())
            .put(spacing, requireNotNull(PreferenceValue.fromAny("a")).toJson())
        java.io.File(dir, "plektra_prefs.json").writeText(org.json.JSONObject().put("entries", data).toString())
        assertTrue(runCatching { PreferencesBackupHelper.readPreferencesFromBackup(dir) }.isFailure)
    }

    @Test fun debugExportOmitsSpacingKeyAndPrivateShortcut() {
        prefs.edit().putStringSet(spacing, setOf("privateSpacingToken")).putBoolean("spacing_control", true)
            .putBoolean("suggestions_enabled", true)
            .putBoolean("experimental_suggestions_enabled", false)
            .putBoolean("auto_capitalize", true).commit()
        assertTrue(SettingsManager.privateReplacementPreference(spacing))
        assertFalse(DirectBootKeyboardConfig.isSnapshotKey(spacing))
        val method = Class.forName("rocks.pkb.plektra.MainActivityKt").declaredMethods
            .single { it.name == "buildKeyboardDebugReport" }.apply { isAccessible = true }
        val report = method.invoke(null, app, null, emptyList<Any>(), false, false) as String
        val dump = report.substringAfter("[settings_snapshot]\n").substringBefore("\nresolved_mid_word_quote")
        assertEquals("suggestions_enabled=true\nexperimental_suggestions_enabled=false\nauto_capitalize=true", dump)
        assertTrue(report.contains("Chagul 챠글 Keyboard Debug Export"))
        assertTrue(report.contains("android_sdk=33"))
        assertFalse(report.contains("spacing_control"))
        assertFalse(report.contains(spacing))
        assertFalse(report.contains("privateSpacingToken"))
    }

    @Test fun globalAndItemAreOffEvenForExistingShortcuts() {
        prefs.edit().putString(listKey, """{"old":"OLD"}""").commit()
        assertFalse(SettingsManager.getPrefixlessEnabled(app))
        assertTrue(SettingsManager.editSnippet(app, entries, null, "New", "NEW"))
        assertEquals(setOf("old", "new"), entries.keys)
        assertTrue(allowed.isEmpty())
        SettingsManager.setPrefixlessEnabled(app, true)
        assertFalse(SettingsManager.getSnippetsEnabled(app))
        assertTrue(allowed.isEmpty())
        SettingsManager.setSnippetsEnabled(app, true)
        SettingsManager.setPrefixlessEnabled(app, false)
        assertTrue(SettingsManager.getSnippetsEnabled(app))
    }

    @Test fun onlyAsciiCaseFoldsAndAllHangulSpellingsRoundTrip() {
        val forms = listOf("ㄱ", "ᄀ", "ㄱㅏ", "가", "가", "ㄱㅅ", "ㄳ", "ㄱㄱ", "ㄲ", "가ㄱ", "각", "확인", "ㄴEmail_42")
        forms.forEachIndexed { i, form ->
            assertTrue(SettingsManager.editSnippet(app, entries, null, form, "  Line$i\n한글  ", true))
        }
        assertEquals(forms.size, entries.size)
        assertEquals("  Line12\n한글  ", entries["ㄴemail_42"])
        assertEquals(entries.keys, allowed)
    }

    @Test fun validationRejectsWhitespaceControlsFillersAndCompatibilityLookalikes() {
        for (invalid in listOf("", " a", "a ", "a b", "a\nb", "\t", "\u0000", "\u200D", "\u3164",
            "\u115F", "\u1160", "\u212A", "Ａ", "１２", "🙂", "-", "a".repeat(41))) {
            assertFalse(TextExpansionEngine.isValidSnippetShortcut(invalid))
            assertFalse(SettingsManager.editSnippet(app, entries, null, invalid, "value"))
        }
        assertTrue(entries.isEmpty())
    }

    @Test fun singleAndFortyCharacterShortcutsDoNotWidenColonCodes() {
        val engine = TextExpansionEngine()
        for (shortcut in listOf("a", "1", "_", "가", "ㄱㅅ", "ㄴEmail_1", "한".repeat(40))) {
            assertTrue(TextExpansionEngine.isValidSnippetShortcut(shortcut))
            assertNotNull(engine.snippetQuery("!$shortcut", '!'))
        }
        assertNull(engine.shortcodeQuery(":한글:"))
        assertNull(engine.shortcodeQuery(":aㄴ:"))
        assertNotNull(engine.shortcodeQuery(":ok_2:"))
    }

    @Test fun duplicatesAndStaleEditorsCannotOverwriteOtherItems() {
        val stale = entries
        for (key in listOf("a", "ad", "addr")) {
            assertTrue(SettingsManager.editSnippet(app, entries, null, key, key))
        }
        assertFalse(SettingsManager.editSnippet(app, entries, null, "ADDR", "overwrite"))
        assertFalse(SettingsManager.editSnippet(app, entries, "a", "Addr", "overwrite"))
        assertFalse(SettingsManager.editSnippet(app, stale, null, "other", "stale"))
        assertEquals("addr", entries["addr"])
        assertTrue(SettingsManager.editSnippet(app, entries, "addr", "ADDR", "Updated", true))
        assertEquals("Updated", entries["addr"])
    }

    @Test fun renameAndDeleteRemoveConsentAndPermissionOnlyEditPreservesJson() {
        val original = """{ "addr" : "A" }"""
        prefs.edit().putString(listKey, original).commit()
        assertTrue(SettingsManager.editSnippet(app, entries, "addr", "addr", "A", true))
        assertEquals(original, prefs.getString(listKey, null))
        assertTrue(SettingsManager.editSnippet(app, entries, "addr", "주소", "A", true))
        assertEquals(setOf("주소"), allowed)
        assertTrue(SettingsManager.editSnippet(app, entries, "주소", null))
        assertTrue(allowed.isEmpty())
        assertTrue(entries.isEmpty())
    }

    @Test fun clipboardTemplateCannotBeOptedIn() {
        assertTrue(SettingsManager.editSnippet(app, entries, null, "c", "copy {clipboard}", true))
        assertEquals("copy {clipboard}", entries["c"])
        assertTrue(allowed.isEmpty())
    }

    @Test fun invalidStoreIsNeverOverwrittenByAnAddOrRestore() {
        for (raw in listOf("{", "{} trailing", """{"a":"ok","A":"collision"}""",
            """{"a":"one","a":"two"}""", """{"bad key":"x"}""", """{"a":37}""")) {
            prefs.edit().putString(listKey, raw).commit()
            assertFalse(SettingsManager.editSnippet(app, entries, null, "b", "new"))
            assertEquals(raw, prefs.getString(listKey, null))
            assertTrue(runCatching { restore(mapOf(listKey to raw)) }.isFailure)
        }
    }

    private fun restore(data: Map<String, Any>) {
        PreferencesBackupHelper.restorePreferences(app, mapOf("plektra_prefs" to
            data.mapValues { requireNotNull(PreferenceValue.fromAny(it.value)) }))
    }

    @Test fun currentBackupRestoresExactTextAndConsentTogether() {
        val text = "  KR\nTwo  "
        assertTrue(SettingsManager.editSnippet(app, entries, null, "ㄴEmail", text, true))
        SettingsManager.setPrefixlessEnabled(app, true)
        val backup = prefs.all.mapValues { requireNotNull(it.value) }
        prefs.edit().clear().commit()
        restore(backup)
        assertEquals(text, entries["ㄴemail"])
        assertTrue(SettingsManager.getPrefixlessEnabled(app))
        assertEquals(setOf("ㄴemail"), allowed)
    }

    @Test fun oldBackupReusingAKeyCannotInheritNewPermissions() {
        assertTrue(SettingsManager.editSnippet(app, entries, null, "addr", "current", true))
        SettingsManager.setPrefixlessEnabled(app, true)
        restore(mapOf(listKey to """{"addr":"old"}"""))
        assertEquals("old", entries["addr"])
        assertFalse(SettingsManager.getPrefixlessEnabled(app))
        assertTrue(allowed.isEmpty())
    }

    @Test fun mismatchedBackupPermissionFailsBeforePublishing() {
        assertTrue(SettingsManager.editSnippet(app, entries, null, "x", "saved"))
        assertTrue(runCatching {
            restore(mapOf(listKey to """{"a":"other"}""", permissions to setOf("x"), global to true))
        }.isFailure)
        assertEquals(mapOf("x" to "saved"), entries)
        assertFalse(SettingsManager.getPrefixlessEnabled(app))
    }

    @Test fun textAndPermissionKeysStayOutOfDiagnosticsAndDirectBoot() {
        for (key in listOf(listKey, permissions, "auto_correct_custom_ko", "auto_correct_custom_en")) {
            assertTrue(SettingsManager.privateReplacementPreference(key))
            assertFalse(DirectBootKeyboardConfig.isSnapshotKey(key))
        }
        assertFalse(SettingsManager.privateReplacementPreference("keyboard_layout"))
        assertFalse(DirectBootKeyboardConfig.isSnapshotKey(global))
        assertEquals(false, DirectBootKeyboardConfig.LOCKED_FEATURE_OVERRIDES[global])
    }

    private fun field(variation: Int = 0, options: String? = null, pkg: String = app.packageName,
                      raw: Boolean = false, flags: Int = 0) =
        InputContextState.fromEditorInfo(EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or variation
            packageName = pkg
            privateImeOptions = options
            imeOptions = flags
        }, raw)

    @Test fun onlyOwnSnippetEditorsComposeUnderLiteralPolicy() {
        val literal = InputContextState.LITERAL_ENTRY_IME_OPTION
        val options = "$literal,${InputContextState.SNIPPET_IME_OPTION}"
        val editor = field(options = options)
        assertTrue(HangulInputPolicy.supportsEditor(editor))
        assertTrue(editor.shouldDisableAutoCorrect && editor.shouldDisableAutoCapitalize)
        assertTrue(editor.shouldDisableSuggestions && editor.shouldDisablePersonalizedLearning)
        assertFalse(editor.permitsPrefixlessSnippets())
        assertFalse(HangulInputPolicy.supportsEditor(field(options = literal)))
        assertFalse(HangulInputPolicy.supportsEditor(field(options = options, pkg = "other")))
        assertFalse(HangulInputPolicy.supportsEditor(field(options = options, raw = true)))
        assertFalse(HangulInputPolicy.supportsEditor(field(InputType.TYPE_TEXT_VARIATION_PASSWORD, options)))
    }

    @Test fun internalSearchOptOutLeavesNormalCompositionAvailable() {
        val search = field(options = InputContextState.SEARCH_IME_OPTION)
        assertTrue(HangulInputPolicy.supportsEditor(search))
        assertFalse(search.permitsPrefixlessSnippets())
        assertFalse(field(flags = EditorInfo.IME_ACTION_SEARCH).permitsPrefixlessSnippets())
        assertTrue(field(flags = EditorInfo.IME_ACTION_SEARCH, pkg = "other").permitsPrefixlessSnippets())
    }

    @Test fun privateRestrictedAndNonTextFieldsDoNotQualify() {
        assertTrue(field().permitsPrefixlessSnippets())
        assertFalse(field(raw = true).permitsPrefixlessSnippets())
        assertFalse(field(flags = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING).permitsPrefixlessSnippets())
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_URI, InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_FILTER)) assertFalse(field(variation).permitsPrefixlessSnippets())
        for (type in listOf(InputType.TYPE_NULL, InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE,
            InputType.TYPE_CLASS_DATETIME, InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)) {
            assertFalse(InputContextState.fromEditorInfo(EditorInfo().apply { inputType = type }).permitsPrefixlessSnippets())
        }
    }
}
