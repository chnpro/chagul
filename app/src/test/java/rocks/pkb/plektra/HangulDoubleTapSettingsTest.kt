package rocks.pkb.plektra

import android.net.Uri
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.backup.BackupManager
import rocks.pkb.plektra.backup.BackupResult
import rocks.pkb.plektra.backup.PreferenceValue
import rocks.pkb.plektra.backup.PreferenceValueType
import rocks.pkb.plektra.backup.PreferencesBackupHelper
import rocks.pkb.plektra.backup.RestoreManager
import rocks.pkb.plektra.backup.RestoreResult
import rocks.pkb.plektra.inputmethod.DirectBootKeyboardConfig

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HangulDoubleTapSettingsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val prefs get() = SettingsManager.getPreferences(app)
    private val interval = SettingsManager.KEY_HANGUL_DOUBLE_TAP_INTERVAL

    @Before fun clear() {
        prefs.edit().clear().commit()
    }

    @Test fun existingInstallHasNoOptInOrMigrationWrite() {
        SettingsManager.setLongPressThreshold(app, 400)
        assertFalse(SettingsManager.getHangulDoubleTapEnabled(app))
        assertEquals(200L, SettingsManager.getHangulDoubleTapIntervalMs(app))
        assertFalse(prefs.contains(SettingsManager.KEY_HANGUL_DOUBLE_TAP))
        assertFalse(prefs.contains(interval))
    }

    @Test fun setterAndReaderClampAndQuantize() {
        for ((raw, expected) in listOf(Long.MIN_VALUE to 100L, 104L to 100L, 105L to 110L,
            191L to 190L, 399L to 400L, Long.MAX_VALUE to 400L)) {
            prefs.edit().putLong(interval, raw).commit()
            assertEquals(expected, SettingsManager.getHangulDoubleTapIntervalMs(app))
            SettingsManager.setHangulDoubleTapIntervalMs(app, raw)
            assertEquals(expected, prefs.getLong(interval, -1))
        }
    }

    @Test fun disablingPreservesAllThirtyOneSliderValues() {
        for (ms in 100L..400L step 10) {
            SettingsManager.setHangulDoubleTapEnabled(app, true)
            SettingsManager.setHangulDoubleTapIntervalMs(app, ms)
            SettingsManager.setHangulDoubleTapEnabled(app, false)
            assertEquals(ms, SettingsManager.getHangulDoubleTapIntervalMs(app))
        }
    }

    @Test fun searchAndDeepLinksUseTheVisibleSwitchWhenDisabled() {
        val switch = requireNotNull(SettingLinkRegistry.byId(SettingLinkIds.TEXT_INPUT_HANGUL_DOUBLE_TAP))
        val slider = requireNotNull(SettingLinkRegistry.byId(SettingLinkIds.TEXT_INPUT_HANGUL_DOUBLE_TAP_INTERVAL))
        assertEquals(SettingsDestination.TextInput, switch.route.destination)
        assertEquals(switch, SettingLinkRegistry.visibleTarget(app, slider))
        assertTrue(SettingLinkRegistry.search(app, app.getString(switch.titleRes)).any { it.id == switch.id })
        assertFalse(SettingLinkRegistry.search(app, app.getString(slider.titleRes)).any { it.id == slider.id })
        SettingsManager.setHangulDoubleTapEnabled(app, true)
        assertEquals(slider, SettingLinkRegistry.visibleTarget(app, slider))
        assertTrue(SettingLinkRegistry.search(app, app.getString(slider.titleRes)).any { it.id == slider.id })
    }

    @Test fun restoreNormalizesTheStoredLongBeforePublishing() {
        for ((raw, expected) in listOf(-12L to 100L, 203L to 200L, 9000L to 400L)) {
            val summary = PreferencesBackupHelper.restorePreferences(app, mapOf("plektra_prefs" to
                mapOf(interval to PreferenceValue(PreferenceValueType.LONG, raw))))
            assertTrue(summary.skippedKeys.isEmpty())
            assertEquals(expected, prefs.getLong(interval, -1))
        }
    }

    @Test fun legacyBackupHasNoImplicitOptIn() {
        PreferencesBackupHelper.restorePreferences(app, mapOf("plektra_prefs" to mapOf(
            "long_press_threshold" to PreferenceValue(PreferenceValueType.LONG, 300L))))
        assertFalse(SettingsManager.getHangulDoubleTapEnabled(app))
        assertEquals(200L, SettingsManager.getHangulDoubleTapIntervalMs(app))
    }

    @Test fun settingsRoundTripThroughARealArchive() = runBlocking {
        SettingsManager.setHangulDoubleTapEnabled(app, true)
        SettingsManager.setHangulDoubleTapIntervalMs(app, 270)
        val archive = Uri.fromFile(File(app.cacheDir, "hangul-tap.zip"))
        assertTrue(BackupManager.createBackup(app, archive) is BackupResult.Success)
        clear()
        assertTrue(RestoreManager.restore(app, archive) is RestoreResult.Success)
        assertTrue(SettingsManager.getHangulDoubleTapEnabled(app))
        assertEquals(270L, SettingsManager.getHangulDoubleTapIntervalMs(app))
    }

    @Test fun noTapSettingsEnterTheLockedSnapshot() {
        SettingsManager.setHangulDoubleTapEnabled(app, true)
        SettingsManager.setHangulDoubleTapIntervalMs(app, 240)
        SettingsManager.setLongPressThreshold(app, 360)
        val config = DirectBootKeyboardConfig(app)
        assertTrue(config.refresh(prefs, app.filesDir))
        val mirror = config.read()
        assertEquals(360L, mirror["long_press_threshold"])
        assertFalse(mirror.containsKey(interval))
        assertFalse(mirror.containsKey(SettingsManager.KEY_HANGUL_DOUBLE_TAP))
    }
}
