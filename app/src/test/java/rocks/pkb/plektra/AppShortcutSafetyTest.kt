package rocks.pkb.plektra

import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.stubbing.Answer
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import rocks.pkb.plektra.commands.*
import rocks.pkb.plektra.inputmethod.LauncherShortcutController

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AppShortcutSafetyTest {
    private val target = "example.synthetic.mapped"
    private val key = KeyEvent.KEYCODE_K
    private var installed = true
    private var enabled = true
    private var denied = false
    private var label = "SyntheticAliasLabel"
    private var launchTo = target
    private var scans = 0
    private var homeChecks = 0
    private val intercepted = mutableListOf<String?>()
    private val base get() = RuntimeEnvironment.getApplication()
    private val ctx by lazy {
        val pm = Mockito.mock(PackageManager::class.java, Answer<Any?> { call ->
            fun packageInfo() = ApplicationInfo().apply { packageName = target; enabled = this@AppShortcutSafetyTest.enabled }
            fun activity() = ActivityInfo().apply {
                name = "$target.Start"
                packageName = target
                applicationInfo = packageInfo()
                enabled = this@AppShortcutSafetyTest.enabled
                exported = true
            }
            when (call.method.name) {
                "queryIntentActivities" -> {
                    val intent = call.getArgument<Intent>(0)
                    if (intent.hasCategory(Intent.CATEGORY_HOME)) {
                        assertEquals(target, intent.`package`)
                        homeChecks++
                    } else scans++
                    if (denied) throw SecurityException(target)
                    if (installed && enabled) List(2) { ResolveInfo().apply { activityInfo = activity() } }
                    else emptyList<ResolveInfo>()
                }
                "getApplicationInfo" -> {
                    assertEquals(target, call.arguments[0])
                    if (denied) throw SecurityException(target)
                    if (!installed) throw PackageManager.NameNotFoundException(target)
                    packageInfo()
                }
                "getApplicationLabel" -> label
                "getApplicationIcon" -> null
                "getActivityInfo" -> activity()
                "getLaunchIntentForPackage" -> {
                    assertEquals(target, call.arguments[0])
                    if (denied) throw SecurityException(label)
                    if (!installed) null else Intent(Intent.ACTION_MAIN).setComponent(ComponentName(launchTo, "$launchTo.Start"))
                }
                else -> call.method.invoke(base.packageManager, *call.arguments)
            }
        })
        object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getPackageManager(): PackageManager = pm
            override fun startActivity(intent: Intent) { intercepted.add(intent.component?.packageName) }
        }
    }

    private fun notifyChange(action: String, replacing: Boolean = false) {
        AppPackageChangeMonitor.handlePackageIntent(ctx, Intent(action, Uri.parse("package:$target"))
            .putExtra(Intent.EXTRA_REPLACING, replacing))
    }

    @Test fun mappedShortcutResolvesOnlyTheTargetAndNeverRetriesOrRedirects() {
        val launcher = LauncherShortcutController(ctx)
        SettingsManager.setLauncherShortcut(ctx, key, target, label)
        val saved = SettingsManager.getSavedLauncherShortcut(ctx, key)
        assertTrue(launcher.isLauncher(target))
        assertEquals(1, homeChecks)
        assertTrue(launcher.handleLauncherShortcut(key))
        launchTo = "example.synthetic.unexpected"
        assertFalse(launcher.handleLauncherShortcut(key))
        launchTo = target
        enabled = false
        assertFalse(launcher.handleLauncherShortcut(key))
        enabled = true
        denied = true
        assertFalse(launcher.handleLauncherShortcut(key))
        assertEquals(saved, SettingsManager.getSavedLauncherShortcut(ctx, key))
        assertEquals(listOf(target), intercepted)
        assertEquals(0, scans)
    }

    @Test fun replacementReinstallAndPermissionFailuresKeepValidMappingOnlyRealRemovalCleansIt() {
        SettingsManager.setLauncherShortcut(ctx, key, target, label)
        val saved = SettingsManager.getSavedLauncherShortcut(ctx, key)
        assertNotNull(saved)
        installed = false
        notifyChange(Intent.ACTION_PACKAGE_REMOVED, replacing = true)
        assertEquals(saved, SettingsManager.getSavedLauncherShortcut(ctx, key))
        installed = true
        notifyChange(Intent.ACTION_PACKAGE_ADDED)
        notifyChange(Intent.ACTION_PACKAGE_REPLACED)
        notifyChange(Intent.ACTION_PACKAGE_REMOVED) // Delayed event after the new installation.
        assertEquals(saved, SettingsManager.getSavedLauncherShortcut(ctx, key))
        enabled = false
        notifyChange(Intent.ACTION_PACKAGE_CHANGED)
        notifyChange(Intent.ACTION_PACKAGE_REMOVED)
        denied = true
        notifyChange(Intent.ACTION_PACKAGE_REMOVED)
        assertEquals(saved, SettingsManager.getSavedLauncherShortcut(ctx, key))
        denied = false
        installed = false
        notifyChange(Intent.ACTION_PACKAGE_REMOVED)
        assertNull(SettingsManager.getSavedLauncherShortcut(ctx, key))
        assertEquals(0, scans)
        assertTrue(intercepted.isEmpty())
    }

    @Test fun refreshIsOnDemandAndCannotPublishAcrossChangesOrAfterDenial() {
        ShadowLog.clear()
        val source = AppCommandSource()
        val registry = CommandRegistry(ctx, listOf(source))
        assertEquals(label, registry.search(CommandSurface.QuickLauncher, "syntheticalias").single().label)
        assertEquals(1, scans)
        val old = label
        label = "SyntheticNewLabel"
        notifyChange(Intent.ACTION_PACKAGE_CHANGED)
        assertNull(AppListHelper.getCachedInstalledApps())
        assertEquals(1, scans)
        assertEquals(label, registry.getCommands(CommandSurface.AssignedKey).single().label)
        assertEquals(label, registry.resolve("app:$target")?.label)
        assertEquals(2, scans)
        var stopped = false
        val stale = AppListHelper.getInstalledApps(ctx, active = {
            if (!stopped) {
                stopped = true
                AppListHelper.invalidateInstalledApps()
            }
            true
        })
        assertTrue(stale.isEmpty())
        assertNull(AppListHelper.getCachedInstalledApps())
        denied = true
        var incomplete = false
        assertTrue(registry.getCommands(CommandSurface.QuickLauncher, incomplete = { incomplete = true }).isEmpty())
        assertTrue(incomplete)
        val logs = ShadowLog.getLogs().joinToString { it.msg + it.throwable?.stackTraceToString() }
        val prefs = SettingsManager.getPreferences(ctx).all.toString()
        for (marker in listOf(target, old, label)) {
            assertFalse(logs.contains(marker))
            assertFalse(prefs.contains(marker))
        }
    }
}
