package rocks.pkb.plektra

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import rocks.pkb.plektra.commands.CommandLaunchSpec

data class InstalledApp(
    val packageName: String,
    val appName: String,
    val icon: Drawable?,
    val isSystemApp: Boolean = false
)

object AppListHelper {
    // Broadcasts on the main thread invalidate consumers, never start background scans.
    private val changes = MutableStateFlow(0L)
    internal val revisions = changes.asStateFlow()
    internal val revision get() = changes.value

    // Only a weak view of an explicitly requested snapshot. A new screen always queries afresh.
    private var snapshot: WeakReference<List<InstalledApp>>? = null

    @Synchronized
    fun getCachedInstalledApps(): List<InstalledApp>? = snapshot?.get()

    @Synchronized
    fun invalidateInstalledApps() {
        snapshot = null
        changes.value++
    }

    fun refreshInstalledApps(context: Context): List<InstalledApp> = getInstalledApps(context)

    fun handlePackagesChanged(
        context: Context,
        packageNames: Collection<String>,
        removeShortcuts: Boolean = false
    ) {
        if (packageNames.isEmpty()) return
        invalidateInstalledApps()
        if (!removeShortcuts) return

        // Only a non-replacing removal of a mapped package can delete the old shortcut.
        // A delayed removal after reinstall, disabled launcher or denied query is not enough.
        SettingsManager.getLauncherShortcutsRaw(context).forEach { (key, shortcut) ->
            val name = shortcut.packageName
                ?: (shortcut.commandLaunch as? CommandLaunchSpec.AppPackage)?.packageName
            if (name != null && name in packageNames && absentAfterRemoval(context, name) &&
                SettingsManager.getSavedLauncherShortcut(context, key) == shortcut
            ) {
                SettingsManager.removeLauncherShortcut(context, key)
            }
        }
    }

    private fun absentAfterRemoval(context: Context, name: String): Boolean = try {
        context.packageManager.getApplicationInfo(name, PackageManager.MATCH_DISABLED_COMPONENTS)
        false
    } catch (_: PackageManager.NameNotFoundException) {
        true
    } catch (_: RuntimeException) {
        false
    }

    internal fun launchIntent(context: Context, packageName: String): Intent? {
        if (packageName.isBlank()) return null
        return try {
            val pm = context.packageManager
            val intent = pm.getLaunchIntentForPackage(packageName) ?: return null
            val component = intent.component ?: return null
            if (component.packageName != packageName || (intent.`package` ?: packageName) != packageName) return null
            val activity = pm.getActivityInfo(component, 0)
            intent.takeIf {
                activity.packageName == packageName && activity.enabled && activity.exported &&
                    activity.applicationInfo.packageName == packageName &&
                    activity.applicationInfo.enabled && activity.applicationInfo.flags and ApplicationInfo.FLAG_SUSPENDED == 0 &&
                    (activity.permission.isNullOrEmpty() ||
                        context.checkSelfPermission(activity.permission) == PackageManager.PERMISSION_GRANTED)
            }
        } catch (_: Exception) {
            null
        }
    }

    internal fun isLaunchable(context: Context, packageName: String) = launchIntent(context, packageName) != null

    internal fun lookup(context: Context, packageName: String, active: () -> Boolean = { true }): InstalledApp? {
        val pm = context.packageManager
        return try {
            val info = pm.getApplicationInfo(packageName, 0)
            if (!active() || info.packageName != packageName || !info.enabled ||
                info.flags and ApplicationInfo.FLAG_SUSPENDED != 0) return null
            val label = pm.getApplicationLabel(info).toString()
            if (!active()) return null
            InstalledApp(packageName, label, pm.getApplicationIcon(packageName),
                info.flags and ApplicationInfo.FLAG_SYSTEM != 0)
        } catch (_: Exception) {
            null
        }
    }

    fun getInstalledApps(
        context: Context,
        active: () -> Boolean = { true },
        incomplete: () -> Unit = {}
    ): List<InstalledApp> {
        val version = revision
        fun current() = active() && version == revision
        if (!current()) return emptyList()
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val matches = try {
            context.packageManager.queryIntentActivities(launcher, 0)
        } catch (_: RuntimeException) {
            incomplete()
            return emptyList()
        }
        val seen = mutableSetOf<String>()
        val apps = mutableListOf<InstalledApp>()
        for (match in matches) {
            if (!current()) return emptyList()
            val activity = match.activityInfo ?: continue
            val name = activity.packageName ?: continue
            if (!activity.enabled || !activity.exported || !seen.add(name)) continue
            val app = lookup(context, name, ::current)
            if (app == null) incomplete() else apps.add(app)
        }
        apps.sortBy { it.appName.lowercase() }
        return synchronized(this) {
            if (!current()) return emptyList()
            snapshot = WeakReference<List<InstalledApp>>(apps)
            apps
        }
    }
}
