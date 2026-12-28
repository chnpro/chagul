package rocks.pkb.plektra.inputmethod

import android.net.Uri
import android.os.UserManager
import android.view.inputmethod.InputMethodSubtype
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import rocks.pkb.plektra.*
import rocks.pkb.plektra.backup.*
import rocks.pkb.plektra.data.emoji.EmojiSearchRepository
import rocks.pkb.plektra.data.symbols.SymbolSearch
import rocks.pkb.plektra.dictionaries.DictionaryRepositoryManager
import rocks.pkb.plektra.inputmethod.subtype.AdditionalSubtypeUtils
import rocks.pkb.plektra.inputmethod.subtype.AdditionalSubtypeUtils.localeString
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "fr-rCA")
class PublicLanguageScopeTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val prefs get() = SettingsManager.getPreferences(app)
    private val users get() = shadowOf(app.getSystemService(UserManager::class.java))

    @Before fun setup() {
        users.setUserUnlocked(true)
        DirectBootStorage.resetForTesting()
        prefs.edit().clear().commit()
        AutoCorrector.loadCorrections(app.assets, app)
    }

    @After fun cleanup() {
        users.setUserUnlocked(true)
        DirectBootStorage.resetForTesting()
        DirectBootKeyboardConfig.awaitPendingRefresh()
        AutoCorrector.loadCorrections(app.assets)
    }

    @Test fun freshAndRestoredTagsDistinguishLanguageFromRegion() {
        AdditionalSubtypeUtils.autoAddSystemLocalesWithoutDictionary(app)
        assertTrue(loadCustomInputStyles(app).none { AppLocaleManager.isFrench(it.locale) })
        assertTrue(getAvailableInputStyleLocales(app).none(AppLocaleManager::isFrench))
        val item = DictionaryRepositoryManager.offlineCatalog(app).items.first { it.id == "en_base" }
        for (tag in listOf("fr", "fr-FR", "fr_CA", "fr-BE", "FR-ch", "fr-Latn-CA")) {
            assertTrue(AppLocaleManager.isFrench(tag))
            assertFalse(DictionaryRepositoryManager.offered(item.copy(languageTag = tag)))
            assertFalse(addCustomInputStyle(app, tag, "azerty", emptyList()))
            prefs.edit().putString(SettingsManager.KEY_APP_LANGUAGE_TAG, tag).commit()
            assertNull(SettingsManager.getAppLanguageTag(app))
            assertSame(app, AppLocaleManager.wrapContext(app))
            assertEquals(tag, prefs.getString(SettingsManager.KEY_APP_LANGUAGE_TAG, null))
            assertEquals("qwerty", AdditionalSubtypeUtils.getLayoutForLocale(app.assets, tag, app))
        }
        assertTrue(DictionaryRepositoryManager.offered(item.copy(languageTag = "en-FR")))
        assertTrue(addCustomInputStyle(app, "en_FR", "azerty", emptyList()))
        SettingsManager.setAppLanguageTag(app, "en-FR")
        assertEquals("en-FR", SettingsManager.getAppLanguageTag(app))
        assertTrue(loadCustomInputStyles(app).any { it.locale == "en_FR" && it.layout == "azerty" })
    }

    @Test fun staleSelectionDoesNotJoinTheCycleOrChangeSavedOrder() {
        fun style(tag: String, id: String) = InputMethodSubtype.InputMethodSubtypeBuilder()
            .setSubtypeLocale(tag).setSubtypeMode("keyboard").setSubtypeExtraValue("KeyboardLayoutSet=$id").build()
        val first = style("ko_KR", "korean_dubeolsik")
        val retired = style("fr_CA", "azerty")
        val second = style("en_FR", "azerty")
        val all = listOf(first, retired, second)
        val raw = "ko_KR:korean_dubeolsik;fr_CA:azerty;en_FR:azerty"
        SettingsManager.setCustomInputStyles(app, raw)
        assertEquals(listOf(first, second), SubtypeCycler.getCycleableSubtypes(app, app.assets, all))
        assertEquals(second, SubtypeCycler.cycleTarget(all, first))
        assertEquals(first, SubtypeCycler.cycleTarget(all, second, backwards = true))
        assertEquals("qwerty", SubtypeCycler.resolveSubtypeCycleLayout(app.assets, app, retired))
        assertEquals("azerty", SubtypeCycler.resolveSubtypeCycleLayout(app.assets, app, second))
        assertTrue(AdditionalSubtypeUtils.createAdditionalSubtypesArray("fr:azerty", app.assets, app).isEmpty())
        assertEquals(raw, SettingsManager.getCustomInputStyles(app))
        assertTrue(DirectBootKeyboardConfig(app).refresh(prefs, app.filesDir))
        for (unlocked in listOf(false, true)) {
            users.setUserUnlocked(unlocked)
            DirectBootStorage.resetForTesting()
            assertEquals("qwerty", AdditionalSubtypeUtils.resolveInputStyleLayout(app.assets, app, retired))
            assertEquals(listOf(first, second), SubtypeCycler.getCycleableSubtypes(app, app.assets, all))
        }
        assertEquals(raw, SettingsManager.getCustomInputStyles(app))
    }

    @Test fun markedRulesAndValidArchiveRemainReadableButInactive() = runBlocking {
        val languages = linkedSetOf("fr", "fr_CA")
        SettingsManager.setAutoCorrectEnabledLanguages(app, languages)
        SettingsManager.saveCustomAutoCorrections(app, "fr", mapOf("zz" to "éç"), editedTrigger = "zz")
        prefs.edit().putString("custom_input_styles", "fr-CA:azerty")
            .putString("auto_correct_custom_fr_CA", """{"zx":"word"}""")
            .putString("input_style_suggestion_locales", """{"ko:qwerty":["de","fr-CH","en-FR"]}""")
            .putString(SettingsManager.KEY_APP_LANGUAGE_TAG, "fr-CA").commit()
        val marker = CorrectionEdits.PREFIX + "fr"
        assertTrue(prefs.contains(marker))
        val old = prefs.all.toMap()
        val target = File.createTempFile("portable", ".zip", app.cacheDir)
        val uri = Uri.fromFile(target)
        assertTrue(BackupManager.createBackup(app, uri) is BackupResult.Success)
        val data = target.readBytes()
        prefs.edit().clear().commit()
        val restored = RestoreManager.restore(app, uri) as RestoreResult.Success
        assertTrue(restored.preferencesSummary.skippedKeys.isEmpty())
        assertArrayEquals(data, target.readBytes())
        for (key in listOf("auto_correct_custom_fr", "auto_correct_custom_fr_CA", marker,
                "custom_input_styles", "input_style_suggestion_locales", SettingsManager.KEY_APP_LANGUAGE_TAG)) {
            assertEquals(key, old[key], prefs.all[key])
        }
        assertEquals(listOf("de", "en-FR"), SettingsManager.getAdditionalSuggestionLocalesForInputStyle(app, "ko", "qwerty"))
        assertEquals("éç", SettingsManager.getCustomAutoCorrections(app, "fr")["zz"])
        assertEquals(languages, SettingsManager.getAutoCorrectEnabledLanguages(app))
        assertTrue(SettingsManager.hasExplicitAutoCorrectEnabledLanguages(app))
        repeat(2) {
            AutoCorrector.loadCorrections(app.assets, app)
            AutoCorrector.loadCustomCorrections("fr", """{"zz":"other"}""")
            assertFalse(AutoCorrector.hasUserDefinedCustomCorrections(app, "fr"))
            assertTrue(AutoCorrector.getAllAvailableLanguages().none(AppLocaleManager::isFrench))
            for (lang in listOf("en", "ko", "fr", "fr_CA", "zh", "ja")) {
                for (word in listOf("zz", "zx")) assertNull(AutoCorrector.processText("$word ", lang, app))
            }
            assertNull(AutoCorrector.processText("dont ", "en", app))
        }
        SettingsManager.setAutoCorrectEnabledLanguages(app, languages + "en")
        assertEquals("don't", AutoCorrector.processText("dont ", "en", app)?.second)
        assertNull(AutoCorrector.processText("zz ", "en", app))
    }

    @Test fun duplicateLegacyKeysAreRejectedBeforeAnyMutation() = runBlocking {
        val entries = JSONObject().put("auto_correct_custom_fr",
            requireNotNull(PreferenceValue.fromAny("""{"zz":"a","ZZ":"b"}""")).toJson())
        val zip = File.createTempFile("collision", ".zip", app.cacheDir)
        ZipOutputStream(zip.outputStream()).use {
            it.putNextEntry(ZipEntry("prefs/plektra_prefs.json"))
            it.write(JSONObject().put("entries", entries).toString().toByteArray())
            it.closeEntry()
        }
        prefs.edit().putString("auto_correct_custom_fr", """{"local":"éç"}""")
            .putString("custom_input_styles", "ko:korean_dubeolsik").commit()
        val before = prefs.all.toMap()
        val data = zip.readBytes()
        assertTrue(RestoreManager.restore(app, Uri.fromFile(zip)) is RestoreResult.Failure)
        assertEquals(before, prefs.all)
        assertArrayEquals(data, zip.readBytes())
    }

    @Test fun bothSearchIndexesUseEnglishOnAnUnsupportedDeviceLocale() = runBlocking {
        val chain = EmojiSearchRepository.getPreferredLocaleChain(app)
        assertTrue("en" in chain && chain.none(AppLocaleManager::isFrench))
        for (dir in listOf("emoji_search", "symbol_search")) {
            assertFalse("fr.tsv" in app.assets.list("common/$dir").orEmpty())
        }
        val emoji = EmojiSearchRepository.getSearchIndex(app)
        assertTrue(EmojiSearchRepository.search(emoji, "heart orange").any { it.entry.base == "🧡" })
        assertTrue(SymbolSearch.search(SymbolSearch.index(app), "degree", canDraw = { true }).any { it.symbol == "°" })
    }
}
