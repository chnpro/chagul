package rocks.pkb.plektra

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat

object AppPackageChangeMonitor {
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            handlePackageIntent(context, intent)
        }
    }

    @Synchronized
    fun register(context: Context) {
        if (registered) return
        val appContext = context.applicationContext
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }

        ContextCompat.registerReceiver(
            appContext,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        registered = true
    }

    internal fun handlePackageIntent(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_PACKAGE_REMOVED ||
            intent.getBooleanExtra(Intent.EXTRA_REPLACING, false) ||
            !intent.getBooleanExtra(Intent.EXTRA_DATA_REMOVED, true) ||
            (android.os.Build.VERSION.SDK_INT >= 35 && intent.getBooleanExtra(Intent.EXTRA_ARCHIVAL, false))
        ) {
            AppListHelper.invalidateInstalledApps()
            return
        }
        val name = intent.data?.takeIf { it.scheme == "package" }?.schemeSpecificPart
        if (name.isNullOrBlank()) {
            AppListHelper.invalidateInstalledApps()
            return
        }
        AppListHelper.handlePackagesChanged(context.applicationContext, listOf(name), removeShortcuts = true)
    }
}
