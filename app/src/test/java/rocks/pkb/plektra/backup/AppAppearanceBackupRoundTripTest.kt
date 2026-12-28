package rocks.pkb.plektra.backup

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.ui.theme.AppAppearancePreferences
import rocks.pkb.plektra.ui.theme.AppDarkSurfaceStyle
import rocks.pkb.plektra.ui.theme.AppSettingsStyle
import rocks.pkb.plektra.ui.theme.AppThemeMode
import rocks.pkb.plektra.ui.theme.KoreanDescriptionSize
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AppAppearanceBackupRoundTripTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun resetPrefs() {
        SettingsManager.getPreferences(context).edit().clear().commit()
    }

    @Test
    fun appAppearancePreferencesSurviveFullBackupAndRestoreRoundTrip() = runBlocking {
        val expected = AppAppearancePreferences(
            themeMode = AppThemeMode.DARK,
            darkSurfaceStyle = AppDarkSurfaceStyle.OLED,
            dynamicColor = false,
            settingsStyle = AppSettingsStyle.MATERIAL,
            koreanDescriptionSize = KoreanDescriptionSize.LARGE
        )
        SettingsManager.setAppAppearancePreferences(context, expected)

        val backupZip = File.createTempFile("app_appearance_roundtrip_", ".zip", context.cacheDir)
        try {
            val backupResult = BackupManager.createBackup(context, Uri.fromFile(backupZip))
            assertTrue("Backup failed: $backupResult", backupResult is BackupResult.Success)

            val exportedEntries = readPlektraPrefsEntries(backupZip)
            assertEquals("dark", exportedEntries.getJSONObject(SettingsManager.KEY_APP_THEME_MODE).getString("value"))
            assertEquals("oled", exportedEntries.getJSONObject(SettingsManager.KEY_APP_DARK_SURFACE_STYLE).getString("value"))
            assertFalse(exportedEntries.getJSONObject(SettingsManager.KEY_APP_DYNAMIC_COLOR).getBoolean("value"))
            assertEquals("material", exportedEntries.getJSONObject(SettingsManager.KEY_APP_SETTINGS_STYLE).getString("value"))

            assertEquals("large", exportedEntries.getJSONObject(SettingsManager.KEY_APP_KOREAN_DESCRIPTION_SIZE).getString("value"))

            // Wipe preferences and confirm defaults are active before restore
            SettingsManager.getPreferences(context).edit().clear().commit()
            assertEquals(AppAppearancePreferences(), SettingsManager.getAppAppearancePreferences(context))

            val restoreResult = RestoreManager.restore(
                context = context,
                sourceUri = Uri.fromFile(backupZip),
                importMode = RestoreManager.ImportMode.UNCHANGED
            )
            val success = restoreResult as RestoreResult.Success
            assertTrue("Unexpected skipped keys: ${success.preferencesSummary.skippedKeys}", success.preferencesSummary.skippedKeys.isEmpty())
            assertEquals(expected, SettingsManager.getAppAppearancePreferences(context))

            // Also verify ADAPT_TO_CURRENT_DEVICE retains appearance preferences
            SettingsManager.getPreferences(context).edit().clear().commit()
            val adaptedRestore = RestoreManager.restore(
                context = context,
                sourceUri = Uri.fromFile(backupZip),
                importMode = RestoreManager.ImportMode.ADAPT_TO_CURRENT_DEVICE
            ) as RestoreResult.Success
            assertTrue(adaptedRestore.preferencesSummary.skippedKeys.isEmpty())
            assertEquals(expected, SettingsManager.getAppAppearancePreferences(context))
        } finally {
            backupZip.delete()
        }
    }

    @Test
    fun descriptionSizeFollowsTheAppearanceStringAndPartialRestoreContract() {
        val key = SettingsManager.KEY_APP_KOREAN_DESCRIPTION_SIZE
        assertEquals(PreferenceValueType.STRING, BackupPreferenceContract.expectedExportType("plektra_prefs", key))
        fun size() = SettingsManager.getAppAppearancePreferences(context).koreanDescriptionSize
        fun restore(values: Map<String, PreferenceValue>, excluded: Set<String> = emptySet()) =
            PreferencesBackupHelper.restorePreferences(context, mapOf("plektra_prefs" to values), excluded)
        fun string(value: String) = PreferenceValue(PreferenceValueType.STRING, value)

        SettingsManager.setKoreanDescriptionSize(context, KoreanDescriptionSize.LARGE)
        PreferencesBackupHelper.restorePreferences(
            context,
            mapOf("plektra_prefs" to mapOf(SettingsManager.KEY_APP_THEME_MODE to string("dark"))),
            resetMissingSwitch = true,
            resetMissingChoice = true
        )
        assertEquals(KoreanDescriptionSize.LARGE, size())
        restore(mapOf(key to string("small")), setOf("plektra_prefs:$key"))
        assertEquals(KoreanDescriptionSize.LARGE, size())
        restore(mapOf(key to string("small")))
        assertEquals(KoreanDescriptionSize.SMALL, size())
        restore(mapOf(key to PreferenceValue(PreferenceValueType.INT, 12)))
        assertEquals("12", SettingsManager.getPreferences(context).getString(key, null))
        assertEquals(KoreanDescriptionSize.DEFAULT, size())
        restore(mapOf(key to string("unknown")))
        assertEquals(KoreanDescriptionSize.DEFAULT, size())
        assertEquals("unknown", SettingsManager.getPreferences(context).getString(key, null))
        SettingsManager.getPreferences(context).edit().clear().commit()
        assertEquals(KoreanDescriptionSize.DEFAULT, size())
        assertFalse(SettingsManager.getPreferences(context).contains(key))
    }

    @Test
    fun legacyBackupWithoutAppearanceKeysKeepsExistingDefaults() {
        val summary = PreferencesBackupHelper.restorePreferences(
            context = context,
            backedUpPrefs = mapOf(
                "plektra_prefs" to mapOf(
                    "app_language_tag" to PreferenceValue(PreferenceValueType.STRING, "de")
                )
            )
        )
        assertTrue(summary.skippedKeys.isEmpty())
        assertEquals(AppAppearancePreferences(), SettingsManager.getAppAppearancePreferences(context))
    }

    @Test
    fun unknownRestoredAppearanceValuesFallBackSafely() {
        val summary = PreferencesBackupHelper.restorePreferences(
            context = context,
            backedUpPrefs = mapOf(
                "plektra_prefs" to mapOf(
                    SettingsManager.KEY_APP_THEME_MODE to PreferenceValue(PreferenceValueType.STRING, "sepia"),
                    SettingsManager.KEY_APP_DARK_SURFACE_STYLE to PreferenceValue(PreferenceValueType.STRING, "neon"),
                    SettingsManager.KEY_APP_DYNAMIC_COLOR to PreferenceValue(PreferenceValueType.BOOLEAN, true),
                    SettingsManager.KEY_APP_SETTINGS_STYLE to PreferenceValue(PreferenceValueType.STRING, "glass")
                )
            )
        )
        assertTrue(summary.skippedKeys.isEmpty())
        assertEquals(AppThemeMode.SYSTEM, SettingsManager.getAppThemeMode(context))
        assertEquals(AppDarkSurfaceStyle.STANDARD, SettingsManager.getAppDarkSurfaceStyle(context))
        assertTrue(SettingsManager.getAppDynamicColorEnabled(context))
        assertEquals(AppSettingsStyle.COMPACT_DIVIDERS, SettingsManager.getAppSettingsStyle(context))
    }

    @Test
    fun koreanTagRoundTripsAndAnAbsentTagDoesNotResetTheTarget() = runBlocking {
        val key = SettingsManager.KEY_APP_LANGUAGE_TAG
        for (source in listOf("ko", null)) {
            val zip = File.createTempFile("language_", ".zip", context.cacheDir)
            try {
                val uri = Uri.fromFile(zip)
                SettingsManager.setAppLanguageTag(context, source)
                // A system-default backup can still carry other settings.
                SettingsManager.getPreferences(context).edit().putBoolean("auto_correct_enabled", false).commit()
                assertTrue(BackupManager.createBackup(context, uri) is BackupResult.Success)
                val entries = readPlektraPrefsEntries(zip)
                assertEquals(source != null, entries.has(key))
                if (source != null) assertEquals(source, entries.getJSONObject(key).getString("value"))
                for (mode in RestoreManager.ImportMode.entries) {
                    SettingsManager.setAppLanguageTag(context, "de-DE")
                    val result = RestoreManager.restore(context, uri, mode, fullSettingsRestore = true)
                    assertTrue("Restore failed for $source / $mode: $result", result is RestoreResult.Success)
                    assertEquals(source ?: "de-DE", SettingsManager.getAppLanguageTag(context))
                }
            } finally {
                zip.delete()
            }
        }
    }

    @Test
    fun invalidLanguageDoesNotOverwriteSelectionOrBlockValidPartialRestore() {
        val key = SettingsManager.KEY_APP_LANGUAGE_TAG
        SettingsManager.setAppLanguageTag(context, "ko-KR")
        val bad = listOf("ko--KR", "en_", "  ", "zz", "x-private").map {
            PreferenceValue(PreferenceValueType.STRING, it)
        } + PreferenceValue(PreferenceValueType.INT, 7)
        for (value in bad) {
            val summary = PreferencesBackupHelper.restorePreferences(context, mapOf(
                "pastiera_prefs" to mapOf(key to value,
                    "auto_correct_enabled" to PreferenceValue(PreferenceValueType.BOOLEAN, false))
            ))
            assertTrue("plektra_prefs:$key" in summary.skippedKeys)
            assertTrue("plektra_prefs:auto_correct_enabled" in summary.appliedKeys)
            assertEquals("ko-KR", SettingsManager.getAppLanguageTag(context))
        }
    }

    private fun readPlektraPrefsEntries(zipFile: File): JSONObject {
        ZipInputStream(FileInputStream(zipFile)).use { stream ->
            while (true) {
                val entry = stream.nextEntry ?: break
                if (entry.name == "prefs/plektra_prefs.json") {
                    return JSONObject(stream.readBytes().toString(Charsets.UTF_8)).getJSONObject("entries")
                }
            }
        }
        error("prefs/plektra_prefs.json missing from backup archive")
    }
}
