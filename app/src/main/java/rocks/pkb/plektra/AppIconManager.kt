package rocks.pkb.plektra

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT as DEFAULT
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import rocks.pkb.plektra.inputmethod.DirectBootKeyboardConfig
import rocks.pkb.plektra.inputmethod.DirectBootStorage

enum class AppIconVariant(val preferenceValue: String) {
    // Keep the existing ZIP spelling for the default. The artwork is always D1.
    Chagul("kr");

    companion object {
        fun decode(value: Any?): AppIconVariant? = when (value) {
            "closed_orange", "open_orange", "closed_blue", "open_blue",
            "orange", "blue", Chagul.preferenceValue -> Chagul
            else -> null
        }
    }
}

internal object LauncherAliases {
    fun component(packageName: String): ComponentName =
        ComponentName(packageName, "rocks.pkb.plektra.ChagulLauncherAlias")
}

internal interface LauncherStore {
    fun stored(): String?
    fun save(value: String?): Boolean
    fun overrides(): Map<AppIconVariant, Int>
    fun launchable(): Set<AppIconVariant>
    fun change(settings: Map<AppIconVariant, Int>)
}

private class AndroidLauncherStore(context: Context) : LauncherStore {
    private val prefs = SettingsManager.getPreferences(context)
    private val pm = context.packageManager
    private val components = mapOf(AppIconVariant.Chagul to LauncherAliases.component(context.packageName))
    private val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        .setPackage(context.packageName)

    override fun stored(): String? = try {
        prefs.getString(SettingsManager.KEY_APP_ICON_VARIANT, null)
    } catch (_: ClassCastException) {
        null
    }

    override fun save(value: String?) =
        prefs.edit().putString(SettingsManager.KEY_APP_ICON_VARIANT, value).commit()

    override fun overrides() = components.mapValues { pm.getComponentEnabledSetting(it.value) }

    @Suppress("DEPRECATION")
    override fun launchable(): Set<AppIconVariant> {
        val names = pm.queryIntentActivities(launcher, 0).map { it.activityInfo }
            .filter { it.exported && it.targetActivity == "rocks.pkb.plektra.MainActivity" }
            .map { ComponentName(it.packageName, it.name) }.toSet()
        return components.filterValues { it in names }.keys
    }

    override fun change(settings: Map<AppIconVariant, Int>) {
        if (Build.VERSION.SDK_INT >= 33) {
            pm.setComponentEnabledSettings(settings.map { (variant, state) ->
                PackageManager.ComponentEnabledSetting(
                    components.getValue(variant), state, PackageManager.DONT_KILL_APP
                )
            })
        } else {
            val (variant, state) = settings.entries.single()
            pm.setComponentEnabledSetting(components.getValue(variant), state, PackageManager.DONT_KILL_APP)
        }
    }
}

internal data class IconResult(val active: AppIconVariant?, val success: Boolean)

internal class LauncherSelection(private val store: LauncherStore) {
    private fun activate() {
        val icon = AppIconVariant.Chagul
        if (store.overrides().getValue(icon) != DEFAULT) {
            store.change(mapOf(icon to DEFAULT))
        }
        check(store.launchable() == setOf(icon))
    }

    fun apply(request: AppIconVariant? = null): IconResult {
        val old = store.stored()
        // Startup repairs the component only. Never infer a selection from stale overrides.
        val requestedValue = request?.preferenceValue
        val write = requestedValue != null && old != requestedValue
        return try {
            if (write) check(store.save(requestedValue))
            activate()
            IconResult(AppIconVariant.Chagul, true)
        } catch (failure: Exception) {
            // A failed synchronous preferences commit can still have changed memory.
            if (write) runCatching { store.save(old) }
            runCatching { activate() }
            IconResult(store.launchable().singleOrNull(), false)
        }
    }
}

object AppIconManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // All startup, update and backup callers use the same serialized worker entry point.
    @Synchronized
    internal fun reconcile(context: Context, request: AppIconVariant? = null): IconResult {
        val result = try {
            if (!DirectBootKeyboardConfig.isUserUnlocked(context) || DirectBootStorage.isLocked(context)) {
                return IconResult(null, false)
            }
            LauncherSelection(AndroidLauncherStore(context)).apply(request)
        } catch (failure: Exception) {
            Log.w("AppIcon", "Cannot read launcher state: ${failure.javaClass.simpleName}")
            IconResult(null, false)
        }
        if (!result.success) Log.w("AppIcon", "Launcher selection not confirmed")
        return result
    }

    internal fun refresh(context: Context, finished: () -> Unit = {}) {
        val app = context.applicationContext
        scope.launch {
            try {
                reconcile(app)
            } finally {
                finished()
            }
        }
    }
}
