package rocks.pkb.plektra.backup

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.stubbing.Answer
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.AppIconManager
import rocks.pkb.plektra.AppIconVariant
import rocks.pkb.plektra.LauncherAliases
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.inputmethod.DirectBootKeyboardConfig

/** Use real preferences, ZIP import/export and publication. Model just the launcher PM calls. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AppIconBackupTest {
    private val key = SettingsManager.KEY_APP_ICON_VARIANT
    private val base: Context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = SettingsManager.getPreferences(base)
    private lateinit var context: Context
    private lateinit var names: Map<AppIconVariant, ComponentName>
    private val states = mutableMapOf<ComponentName, Int>()
    private var denied = false
    private var calls = 0

    private fun active() = names.filter { (variant, name) ->
        when (states[name] ?: PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> variant == AppIconVariant.Chagul
            else -> false
        }
    }

    @Before fun setup() {
        prefs.edit().clear().commit()
        names = mapOf(AppIconVariant.Chagul to LauncherAliases.component(base.packageName))
        val manager = Mockito.mock(PackageManager::class.java, Answer<Any?> { call ->
            when (call.method.name) {
                "getComponentEnabledSetting" -> states[call.getArgument<ComponentName>(0)] ?: 0
                "setComponentEnabledSettings" -> {
                    calls++
                    if (denied) throw SecurityException("simulated denial")
                    val changes = call.getArgument<List<PackageManager.ComponentEnabledSetting>>(0)
                    assertEquals(changes.size, changes.map { it.componentName }.distinct().size)
                    for (change in changes) {
                        assertEquals(PackageManager.DONT_KILL_APP, change.enabledFlags)
                        val component = requireNotNull(change.componentName)
                        assertTrue(component in names.values)
                        states[component] = change.enabledState
                    }
                    null
                }
                "queryIntentActivities" -> {
                    val intent = call.getArgument<Intent>(0)
                    assertEquals(base.packageName, intent.`package`)
                    assertEquals(Intent.ACTION_MAIN, intent.action)
                    assertTrue(intent.hasCategory(Intent.CATEGORY_LAUNCHER))
                    active().values.map { component ->
                        ResolveInfo().apply {
                            activityInfo = ActivityInfo().apply {
                                packageName = component.packageName
                                name = component.className
                                targetActivity = "rocks.pkb.plektra.MainActivity"
                                exported = true
                            }
                        }
                    }
                }
                else -> call.method.invoke(base.packageManager, *call.arguments)
            }
        })
        context = object : ContextWrapper(base) {
            override fun getPackageManager() = manager
        }
    }

    private fun archive(entries: Map<String, PreferenceValue>): Uri {
        val file = File.createTempFile("icons", ".zip", base.cacheDir)
        val values = JSONObject()
        entries.forEach { (name, item) -> values.put(name, item.toJson()) }
        ZipOutputStream(file.outputStream()).use {
            it.putNextEntry(ZipEntry("prefs/plektra_prefs.json"))
            it.write(JSONObject().put("name", "plektra_prefs").put("entries", values).toString().toByteArray())
            it.closeEntry()
        }
        return Uri.fromFile(file)
    }

    private fun expect(icon: AppIconVariant) {
        assertEquals(icon.preferenceValue, prefs.getString(key, null))
        assertEquals(setOf(icon), active().keys)
    }

    @Test fun defaultDesignRoundTripsAcrossBothImportModes() = runBlocking {
        for (source in AppIconVariant.entries) {
            assertTrue(AppIconManager.reconcile(context, source).success)
            val zip = File.createTempFile("icons", ".zip", base.cacheDir)
            val uri = Uri.fromFile(zip)
            assertTrue(BackupManager.createBackup(context, uri) is BackupResult.Success)
            ZipFile(zip).use { file ->
                val json = file.getInputStream(file.getEntry("prefs/plektra_prefs.json")).bufferedReader().use { it.readText() }
                val entry = JSONObject(json).getJSONObject("entries").getJSONObject(key)
                assertEquals("string", entry.getString("type"))
                assertEquals(source.preferenceValue, entry.getString("value"))
            }
            for (mode in RestoreManager.ImportMode.entries) {
                prefs.edit().putString(key, "open_orange").commit()
                val result = RestoreManager.restore(context, uri, mode) as RestoreResult.Success
                assertTrue("plektra_prefs:$key" in result.preferencesSummary.appliedKeys)
                assertFalse("plektra_prefs:$key" in result.preferencesSummary.skippedKeys)
                expect(source)
            }
        }
    }

    @Test fun olderAndPartialArchivesNeverResetTheDestinationIcon() = runBlocking {
        prefs.edit().putString(key, "open_orange").commit()
        val uri = archive(mapOf("app_language_tag" to PreferenceValue(PreferenceValueType.STRING, "ko")))
        for (full in listOf(false, true)) {
            assertTrue(RestoreManager.restore(context, uri, fullSettingsRestore = full) is RestoreResult.Success)
            assertEquals("open_orange", prefs.getString(key, null))
            assertEquals(setOf(AppIconVariant.Chagul), active().keys)
        }
        assertEquals(0, calls)
    }

    @Test fun legacyIconsNeverOverwriteTheHiddenMetaModeOrResetFn() = runBlocking {
        val meta = SettingsManager.KEY_CLICKS_META_BUTTON_MODE
        for (legacy in listOf("closed_orange", "open_orange", "closed_blue", "open_blue", "orange", "blue", "kr")) {
            prefs.edit().putString(meta, "tab").putBoolean(SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED, true).commit()
            val uri = archive(mapOf(key to PreferenceValue(PreferenceValueType.STRING, legacy),
                meta to PreferenceValue(PreferenceValueType.STRING, "quick_launcher")))
            for (mode in RestoreManager.ImportMode.entries) {
                val inspection = RestoreManager.inspect(context, uri) as RestoreInspectionResult.Success
                assertFalse(inspection.needsSwitchScope)
                val result = RestoreManager.restore(context, uri, mode, true, inspection) as RestoreResult.Success
                assertTrue("plektra_prefs:$meta" in result.preferencesSummary.skippedKeys)
                assertEquals("tab", prefs.getString(meta, null))
                assertEquals(SettingsManager.ClicksPowerButtonMode.NATIVE, SettingsManager.getClicksMetaButtonMode(context))
                assertTrue(prefs.getBoolean(SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED, false))
                expect(AppIconVariant.Chagul)
            }
        }
    }

    @Test fun inspectionAndInvalidChoicesNeverActivateAnAlias() = runBlocking {
        for (invalid in listOf(PreferenceValue(PreferenceValueType.INT, 42),
            PreferenceValue(PreferenceValueType.STRING, "rocks.pkb.plektra.MainActivity"))) {
            val uri = archive(mapOf(key to invalid))
            val inspection = RestoreManager.inspect(context, uri) as RestoreInspectionResult.Success
            assertFalse(inspection.needsSwitchScope)
            val result = RestoreManager.restore(context, uri, inspection = inspection) as RestoreResult.Success
            assertTrue("plektra_prefs:$key" in result.preferencesSummary.skippedKeys)
            assertFalse(prefs.contains(key))
            assertEquals(setOf(AppIconVariant.Chagul), active().keys)
            assertEquals(0, calls)
        }
    }

    @Test fun legacyIconOnlyRestoreDoesNotDisarmFn() = runBlocking {
        prefs.edit().putBoolean(SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED, true).commit()
        val uri = archive(mapOf(key to PreferenceValue(PreferenceValueType.STRING, "blue")))
        val inspection = RestoreManager.inspect(context, uri) as RestoreInspectionResult.Success
        assertFalse(inspection.needsSwitchScope)
        assertEquals(0, calls)
        assertTrue(RestoreManager.restore(context, uri, fullSettingsRestore = true,
            inspection = inspection) is RestoreResult.Success)
        expect(AppIconVariant.Chagul)
        assertTrue(prefs.getBoolean(SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED, false))
    }

    @Test fun failedPublicationTouchesNeitherPreferenceNorPackageManager() = runBlocking {
        prefs.edit().putString(key, "open_orange").commit()
        val uri = archive(mapOf(key to PreferenceValue(PreferenceValueType.STRING, "kr"),
            "app_language_tag" to PreferenceValue(PreferenceValueType.STRING, "ko")))
        DirectBootKeyboardConfig.awaitPendingRefresh()
        var failed = false
        try {
            DirectBootKeyboardConfig.faultInjector = { stage ->
                if (stage == "capture" && !failed) {
                    failed = true
                    throw IOException("simulated failure")
                }
            }
            assertTrue(RestoreManager.restore(context, uri) is RestoreResult.Failure)
        } finally {
            DirectBootKeyboardConfig.faultInjector = null
        }
        assertTrue(failed)
        assertEquals("open_orange", prefs.getString(key, null))
        assertEquals(0, calls)
    }

    @Test fun packageDenialAfterPublicationReportsIncompleteAndRetainsPreviousChoice() = runBlocking {
        prefs.edit().putString(key, "open_blue").commit()
        states[names.getValue(AppIconVariant.Chagul)] = PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        denied = true
        val uri = archive(mapOf(key to PreferenceValue(PreferenceValueType.STRING, "kr")))
        val result = RestoreManager.restore(context, uri) as RestoreResult.Success
        assertTrue(result.refreshIncomplete)
        assertTrue(result.appIconFailed)
        assertTrue("plektra_prefs:$key" in result.preferencesSummary.skippedKeys)
        assertFalse("plektra_prefs:$key" in result.preferencesSummary.appliedKeys)
        assertEquals("open_blue", prefs.getString(key, null))
        assertEquals(setOf(AppIconVariant.Chagul), active().keys)
    }

    @Test fun corruptLocalTypeIsSafeAndNeverExported() = runBlocking {
        prefs.edit().putInt(key, 7).putString("app_language_tag", "ko").commit()
        assertTrue(AppIconManager.reconcile(context).success)
        assertEquals(setOf(AppIconVariant.Chagul), active().keys)
        val zip = File.createTempFile("icons", ".zip", base.cacheDir)
        assertTrue(BackupManager.createBackup(context, Uri.fromFile(zip)) is BackupResult.Success)
        ZipFile(zip).use { file ->
            val json = file.getInputStream(file.getEntry("prefs/plektra_prefs.json")).bufferedReader().use { it.readText() }
            assertFalse(JSONObject(json).getJSONObject("entries").has(key))
        }
    }
}
