package rocks.pkb.plektra

import android.net.Uri
import android.os.UserManager
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import rocks.pkb.plektra.backup.*
import rocks.pkb.plektra.inputmethod.DirectBootKeyboardConfig
import rocks.pkb.plektra.inputmethod.DirectBootStorage
import rocks.pkb.plektra.inputmethod.SwitchKey
import rocks.pkb.plektra.inputmethod.subtype.StyleId
import rocks.pkb.plektra.inputmethod.subtype.StylePair

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CustomLanguageSwitchSettingsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val store = CustomLanguageSwitchSettings
    private val prefs get() = SettingsManager.getPreferences(app)
    private val pair = StylePair(StyleId("ko", "korean_dubeolsik", true, true, -39437152),
        StyleId("en-US", "qwerty", false, true, 605687881))
    private val key = SwitchKey(403, 251, 257, "titan2elite_qwerty", false, "a".repeat(64))

    @Before fun reset() {
        prefs.edit().clear().commit()
        store.register(app, null)
        prefs.edit().clear().commit()
    }

    private fun configure() {
        store.setPair(app, pair)
        assertTrue(store.register(app, key))
        store.setEnabled(app, true)
        assertEquals(LanguageSwitchConfig(pair, key, true), store.read(app))
    }

    @Test fun defaultsAreEmptyAndIncompleteConfigurationCannotOptIn() {
        assertEquals(LanguageSwitchConfig(), store.read(app))
        assertFalse(prefs.contains(SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED))
        store.setPair(app, pair.copy(second = null))
        store.setEnabled(app, true)
        assertFalse(store.read(app).enabled)
        store.setPair(app, pair.copy(second = pair.first))
        assertNull(store.read(app).pair.second)
        store.setPair(app, pair)
        store.setEnabled(app, true)
        assertFalse(store.read(app).enabled)
    }

    @Test fun keyRemovalAndReplacementAlwaysDisarmButKeepThePair() {
        configure()
        assertTrue(store.register(app, key.copy(code = 138, scan = 66)))
        assertFalse(store.read(app).enabled)
        assertTrue(store.register(app, null))
        assertEquals(LanguageSwitchConfig(pair), store.read(app))
    }

    @Test fun allFourRowsAreSearchableAndLinkToInputLanguages() {
        for (id in listOf(SettingLinkIds.CUSTOM_LANGUAGE_SWITCH, SettingLinkIds.LANGUAGE_SWITCH_KEY,
            SettingLinkIds.LANGUAGE_SWITCH_FIRST, SettingLinkIds.LANGUAGE_SWITCH_SECOND)) {
            val entry = requireNotNull(SettingLinkRegistry.byId(id))
            assertEquals(SettingsDestination.CustomInputStyles, entry.route.destination)
            assertEquals(id, SettingLinkRegistry.parseSettingLinkUri(Uri.parse(SettingLinkRegistry.buildLink(id))))
            assertTrue(SettingLinkRegistry.search(app, app.getString(entry.titleRes)).any { it.id == id })
        }
    }

    @Test fun koreanAndFnSearchTermsFindTheSwitch() {
        for (query in listOf("Fn", "한영 전환", "두벌식", "physical keyboard")) {
            assertTrue(SettingLinkRegistry.search(app, query).any { it.id == SettingLinkIds.CUSTOM_LANGUAGE_SWITCH })
        }
    }

    @Test fun sameDeviceArchiveRoundTripRestoresOnlyTheStyles() = runBlocking {
        configure()
        val archive = Uri.fromFile(File(app.cacheDir, "language-switch.zip"))
        assertTrue(BackupManager.createBackup(app, archive) is BackupResult.Success)
        assertTrue(RestoreManager.restore(app, archive) is RestoreResult.Success)
        assertEquals(LanguageSwitchConfig(pair), store.read(app))
        assertFalse(prefs.contains(SettingsManager.KEY_LANGUAGE_SWITCH_REGISTRATION))
    }

    @Test fun systemPreferenceCopyOnAnotherDeviceCannotActivateTheKey() {
        configure()
        assertFalse(prefs.all.values.any { it.toString().contains(key.fingerprint) })
        assertTrue(File(app.noBackupFilesDir, "language-switch-key.json").delete())
        assertTrue(prefs.getBoolean(SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED, false))
        assertEquals(LanguageSwitchConfig(pair), store.read(app))
        store.setEnabled(app, true)
        assertFalse(store.read(app).enabled)
    }

    @Test fun staleLocalRegistrationIsRejectedEvenOnTheSameKeyboard() {
        configure()
        val registration = SettingsManager.KEY_LANGUAGE_SWITCH_REGISTRATION
        val previous = prefs.getString(registration, null)
        configure()
        prefs.edit().putString(registration, previous).commit()
        assertFalse(store.read(app).enabled)
        assertNull(store.read(app).key)
    }

    @Test fun malformedOrPreFeatureBackupDoesNotReplaceExistingChoice() {
        configure()
        PreferencesBackupHelper.restorePreferences(app, mapOf("plektra_prefs" to mapOf(
            "long_press_threshold" to PreferenceValue(PreferenceValueType.LONG, 400L))))
        assertTrue(store.read(app).enabled)
        val summary = PreferencesBackupHelper.restorePreferences(app, mapOf("plektra_prefs" to mapOf(
            SettingsManager.KEY_LANGUAGE_SWITCH_PAIR to PreferenceValue(PreferenceValueType.STRING, "{broken"),
            SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED to PreferenceValue(PreferenceValueType.BOOLEAN, false))))
        assertEquals(2, summary.skippedKeys.size)
        assertEquals(LanguageSwitchConfig(pair, key, true), store.read(app))
    }

    @Test fun noSwitchDataInLockedSnapshotAndNoUseBeforeUnlock() {
        configure()
        val config = DirectBootKeyboardConfig(app)
        assertTrue(config.refresh(prefs, app.filesDir))
        assertFalse(config.read().keys.any { it.startsWith("custom_language_switch") })
        val users = shadowOf(app.getSystemService(UserManager::class.java))
        DirectBootStorage.resetForTesting()
        try {
            users.setUserUnlocked(false)
            assertEquals(LanguageSwitchConfig(), store.read(app))
            assertFalse(store.register(app, null))
            store.setEnabled(app, false)
        } finally {
            users.setUserUnlocked(true)
            DirectBootStorage.resetForTesting()
        }
        assertTrue(store.read(app).enabled)
    }
}
