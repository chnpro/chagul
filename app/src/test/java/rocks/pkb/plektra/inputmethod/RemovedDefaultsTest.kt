package rocks.pkb.plektra.inputmethod

import android.net.Uri
import android.os.UserManager
import android.view.KeyEvent
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import rocks.pkb.plektra.AutoCorrectionSubstitutionStore
import rocks.pkb.plektra.CorrectionEdits
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.backup.*
import rocks.pkb.plektra.data.layout.*
import rocks.pkb.plektra.inputmethod.subtype.AdditionalSubtypeUtils
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RemovedDefaultsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val prefs get() = SettingsManager.getPreferences(app)
    private val users get() = shadowOf(app.getSystemService(UserManager::class.java))
    private val id = "armenian_phonetic"
    private val saved = """{"zzone":"local","zz two":"phrase","!zz":"symbol"}"""

    @Before fun reset() {
        users.setUserUnlocked(true)
        DirectBootStorage.resetForTesting()
        prefs.edit().clear().commit()
        reload()
    }

    @After fun finish() {
        users.setUserUnlocked(true)
        DirectBootStorage.resetForTesting()
        DirectBootKeyboardConfig.awaitPendingRefresh()
        AutoCorrector.loadCorrections(app.assets)
    }

    private fun reload() = AutoCorrector.loadCorrections(app.assets, app)
    private fun replace(word: String, tag: String) = AutoCorrector.processText(
        "$word ", tag, app, isKnownWord = { false }, activeLanguages = setOf("it", "fr", tag),
        baseVocabularyLanguage = tag
    )?.second

    @Test fun noPackagedTablesAndNoImplicitEnglishAfterExplicitSelection() {
        val names = app.assets.list("common/autocorrect").orEmpty().toSet()
        for (code in listOf("it", "fr")) {
            assertFalse("auto_corrections_$code.json" in names)
            assertFalse(AutoCorrector.hasBundledDefaults(code))
            assertEquals(code == "it", code in AutoCorrector.getAllAvailableLanguages())
            assertFalse(code in AutoCorrector.getCustomLanguages())
        }
        assertNull(replace("perche", "it-IT"))
        assertNull(replace("ca", "fr_CA"))
        assertEquals("don't", replace("dont", "en"))
        val selected = setOf("it_IT", "fr-CA")
        SettingsManager.setAutoCorrectEnabledLanguages(app, selected)
        reload()
        assertNull(replace("dont", "en"))
        assertTrue(SettingsManager.hasExplicitAutoCorrectEnabledLanguages(app))
        assertEquals(selected, SettingsManager.getAutoCorrectEnabledLanguages(app))
        SettingsManager.setAutoCorrectEnabledLanguages(app, selected + "en")
        assertEquals("don't", replace("dont", "en"))
    }

    @Test fun oldWordsSymbolsAndSequencesStayLocalUntilEditedIndividually() {
        for ((code, tag) in listOf("fr" to "fr_CA", "it" to "it-IT")) {
            prefs.edit().clear().putString("auto_correct_custom_$code", saved).commit()
            for (enabled in listOf(null, setOf(tag), setOf(code, "en"))) {
                if (enabled != null) SettingsManager.setAutoCorrectEnabledLanguages(app, enabled)
                reload()
                assertFalse(AutoCorrector.hasUserDefinedCustomCorrections(app, code))
                for ((key, value) in SettingsManager.getCustomAutoCorrections(app, code)) {
                    assertEquals(if (code == "it") value else null, replace(key, tag))
                    for (foreign in listOf("ko", "en", "zh-Hant-TW", "ja_JP", "en-IT", "ko-FR")) {
                        assertNull(foreign, replace(key, foreign))
                    }
                }
                assertEquals(saved, prefs.getString("auto_correct_custom_$code", null))
            }
            if (code == "fr") {
                assertFalse(AutoCorrectionSubstitutionStore.addCustomSubstitution(app, code, "zzone", "local"))
                assertEquals(saved, prefs.getString("auto_correct_custom_fr", null))
                continue
            }
            assertTrue(AutoCorrectionSubstitutionStore.addCustomSubstitution(app, code, "zzone", "local"))
            assertEquals("local", replace("zzone", "ko"))
            assertNull(replace("zz two", "ko"))
            assertTrue(AutoCorrectionSubstitutionStore.addCustomSubstitution(app, code, "zz two", "mine"))
            reload()
            assertEquals("local", replace("zzone", "en"))
            assertEquals("mine", replace("zz two", "ko"))
            assertNull(replace("!zz", "ko"))
            assertTrue(AutoCorrector.hasUserDefinedCustomCorrections(app, code))
            prefs.edit().putString("auto_correct_custom_$code", saved.replace("local", "other")).commit()
            assertNull(replace("zzone", "ko"))
            reload()
            assertEquals("other", replace("zzone", code))
            assertNull(replace("zzone", "en"))
        }
    }

    private fun roundTrip() = runBlocking {
        val uri = Uri.fromFile(File.createTempFile("rules", ".zip", app.cacheDir))
        assertTrue(BackupManager.createBackup(app, uri) is BackupResult.Success)
        prefs.edit().clear().commit()
        LayoutFileStore.getLayoutFile(app, id).takeIf { it.exists() }?.let { assertTrue(it.delete()) }
        val result = RestoreManager.restore(app, uri) as RestoreResult.Success
        assertTrue(result.preferencesSummary.skippedKeys.isEmpty())
        reload()
    }

    @Test fun missingLayoutKeepsIdAndFallbackAfterManualRestore() {
        prefs.edit().putString("keyboard_layout", id).putString("custom_input_styles", "hy:$id")
            .putString("auto_correct_custom_fr", saved).commit()
        roundTrip()
        assertEquals(saved, prefs.getString("auto_correct_custom_fr", null))
        assertNull(replace("zzone", "ko"))
        assertNull(replace("zzone", "fr"))
        assertEquals(id, SettingsManager.getKeyboardLayout(app))
        assertEquals("hy:$id", prefs.getString("custom_input_styles", null))
        assertFalse(id in JsonLayoutLoader.getAvailableLayouts(app.assets, app))
        assertTrue(AdditionalSubtypeUtils.createAdditionalSubtypesArray("hy:$id", app.assets, app).isEmpty())
        assertNull(JsonLayoutLoader.loadLayout(app.assets, id, app))
        assertEquals("q", LayoutMappingRepository.loadLayout(app.assets, id, app)[KeyEvent.KEYCODE_Q]?.lowercase)
        assertNull(LayoutMappingRepository.bundledLayoutName)
        assertEquals(id, SettingsManager.getKeyboardLayout(app))
    }

    @Test fun sameIdImportAndEditedRuleSurviveManualRestoreAndStorageRestart() {
        val json = """{"name":"Mine","mappings":{"KEYCODE_Q":{"lowercase":"ä","uppercase":"Ä"}}}"""
        assertTrue(LayoutFileStore.saveLayoutFromJson(app, id, json) is LayoutFileStore.LayoutImportResult.Success)
        val file = LayoutFileStore.getLayoutFile(app, id)
        val bytes = file.readBytes()
        prefs.edit().putString("keyboard_layout", id).putString("custom_input_styles", "hy:$id")
            .putString("auto_correct_custom_it", saved).commit()
        assertTrue(AutoCorrectionSubstitutionStore.addCustomSubstitution(app, "it", "zzone", "mine"))
        val raw = prefs.getString("auto_correct_custom_it", null)
        roundTrip()
        assertArrayEquals(bytes, file.readBytes())
        assertEquals(raw, prefs.getString("auto_correct_custom_it", null))
        assertEquals("mine", replace("zzone", "ko"))
        assertNull(replace("!zz", "ko"))
        assertEquals("symbol", replace("!zz", "it"))
        assertTrue(id in JsonLayoutLoader.getAvailableLayouts(app.assets, app))
        assertFalse(id in JsonLayoutLoader.getAvailableLayouts(app.assets))
        assertEquals(1, AdditionalSubtypeUtils.createAdditionalSubtypesArray("hy:$id", app.assets, app).size)
        DirectBootKeyboardConfig.awaitPendingRefresh()
        val config = DirectBootKeyboardConfig(app)
        assertTrue(config.refresh(prefs, app.filesDir))
        assertFalse(config.read().containsKey(CorrectionEdits.PREFIX + "it"))
        for (unlocked in listOf(false, true)) {
            users.setUserUnlocked(unlocked)
            DirectBootStorage.resetForTesting()
            val mappings = LayoutMappingRepository.loadLayout(app.assets, id, app)
            assertEquals("ä", mappings[KeyEvent.KEYCODE_Q]?.lowercase)
            assertNull(LayoutMappingRepository.bundledLayoutName)
        }
        assertEquals(id, SettingsManager.getKeyboardLayout(app))
        assertArrayEquals(bytes, file.readBytes())
    }
}
