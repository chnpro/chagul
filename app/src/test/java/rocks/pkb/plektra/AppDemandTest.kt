package rocks.pkb.plektra

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.Resetter
import org.robolectric.shadows.ShadowApplicationPackageManager
import org.robolectric.shadows.ShadowLog
import rocks.pkb.plektra.commands.CommandRegistry
import rocks.pkb.plektra.commands.CommandSurface
import rocks.pkb.plektra.inputmethod.HangulInputFixture
import rocks.pkb.plektra.inputmethod.QuickLauncherActivity
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Intercept the OS calls, including calls made before the first test callback. */
@Implements(className = "android.app.ApplicationPackageManager", isInAndroidSdk = false, looseSignatures = true)
class DemandPackages : ShadowApplicationPackageManager() {
    companion object {
        const val PKG = "sample.demand.synthetic"
        const val LABEL = "SyntheticDemandLabel"
        @Volatile var histories = 0
        @Volatile var scans = 0
        @Volatile var labels = 0
        @Volatile var icons = 0
        @Volatile var onScan: (() -> Unit)? = null

        @JvmStatic @Resetter fun clearDemand() {
            histories = 0
            scans = 0
            labels = 0
            icons = 0
            onScan = null
        }
    }

    @Implementation
    override fun getChangedPackages(sequenceNumber: Int): Any? {
        histories++
        return null
    }

    @Implementation
    override fun queryIntentActivities(intent: Intent, flags: Int): MutableList<ResolveInfo> {
        if (!intent.hasCategory(Intent.CATEGORY_LAUNCHER) || intent.`package` != null) {
            return super.queryIntentActivities(intent, flags)
        }
        scans++
        onScan?.invoke()
        val entry = ActivityInfo().apply {
            packageName = PKG
            name = "$PKG.Start"
            enabled = true
            exported = true
        }
        return mutableListOf(ResolveInfo().apply { activityInfo = entry })
    }

    @Implementation
    override fun getApplicationInfo(packageName: String, flags: Int): ApplicationInfo {
        if (packageName != PKG) return super.getApplicationInfo(packageName, flags)
        return ApplicationInfo().apply {
            this.packageName = PKG
            enabled = true
            nonLocalizedLabel = LABEL
        }
    }

    @Implementation
    protected fun getApplicationLabel(info: ApplicationInfo): CharSequence {
        if (info.packageName == PKG) labels++
        return info.nonLocalizedLabel ?: info.packageName
    }

    @Implementation
    override fun getApplicationIcon(packageName: String): Drawable {
        if (packageName != PKG) return super.getApplicationIcon(packageName)
        icons++
        return ColorDrawable(0)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = PlektraApplication::class, shadows = [DemandPackages::class])
class AppDemandTest : HangulInputFixture() {
    @Before fun assertQuietStartup() {
        assertEquals(0, DemandPackages.scans)
        assertEquals(0, DemandPackages.labels)
        assertEquals(0, DemandPackages.icons)
        assertEquals(0, DemandPackages.histories)
    }

    // Explicit teardown for a local shadow outside Robolectric's generated shadow provider.
    @After fun resetProbe() { DemandPackages.clearDemand() }

    private val main get() = shadowOf(Looper.getMainLooper())
    private fun changed() {
        AppPackageChangeMonitor.handlePackageIntent(app, Intent(Intent.ACTION_PACKAGE_CHANGED,
            Uri.parse("package:" + DemandPackages.PKG)))
        Snapshot.sendApplyNotifications()
        main.idle()
    }

    private fun settle(activity: QuickLauncherActivity) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (activity.debugIsLoadingCommands()) {
            check(System.nanoTime() < deadline)
            Thread.sleep(10)
            main.idle()
        }
    }

    @Test fun ordinaryStartupImeRecreationAndTypingAreQuietUntilUserRequestsApps() {
        assertTrue(app is PlektraApplication)
        type("gksrmf")
        editor.expect("한글", "글")
        tearDown()
        createService()
        type("rk")
        editor.expect("가", "가")
        changed()
        main.idleFor(1500, TimeUnit.MILLISECONDS)
        assertEquals(0, DemandPackages.histories)
        assertEquals(0, DemandPackages.scans)
        assertEquals(0, DemandPackages.labels)
        assertEquals(0, DemandPackages.icons)
        assertTrue(app.getSharedPreferences("app_list_cache_prefs", Context.MODE_PRIVATE).all.isEmpty())

        val registry = CommandRegistry(app)
        val result = registry.search(CommandSurface.QuickLauncher, "DemandLabel")
        assertEquals(listOf("app:" + DemandPackages.PKG), result.map { it.id })
        assertEquals(1, DemandPackages.scans)
        assertEquals(1, DemandPackages.labels)
        assertEquals(1, DemandPackages.icons)
        assertEquals(0, DemandPackages.histories)
        val output = ShadowLog.getLogs().joinToString { it.msg + it.throwable?.stackTraceToString() }
        val prefs = SettingsManager.getPreferences(app).all.toString()
        for (word in listOf(DemandPackages.PKG, "DemandLabel")) {
            assertFalse(output.contains(word))
            assertFalse(prefs.contains(word))
        }
        // Check the history detector itself without installing anything.
        app.packageManager.getChangedPackages(0)
        assertEquals(1, DemandPackages.histories)
    }

    @Test fun finishingDuringQueryDropsResponseAndDoesNotRestartAfterChanges() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val returned = CountDownLatch(1)
        DemandPackages.onScan = {
            started.countDown()
            check(release.await(10, TimeUnit.SECONDS))
            returned.countDown()
        }
        val owner = Robolectric.buildActivity(QuickLauncherActivity::class.java)
        val activity = owner.get()
        var executions = 0
        activity.executeCommand = { executions++; true }
        try {
            owner.setup().windowFocusChanged(true)
            main.idle()
            assertTrue(started.await(10, TimeUnit.SECONDS))
            assertEquals(1, DemandPackages.scans)
            activity.finish()
            release.countDown()
            assertTrue(returned.await(10, TimeUnit.SECONDS))
            changed()
            main.idleFor(2, TimeUnit.SECONDS)
            assertEquals(1, DemandPackages.scans)
            assertEquals(0, DemandPackages.labels)
            assertTrue(activity.debugResults().isEmpty())
            assertEquals(0, executions)
        } finally {
            release.countDown()
            owner.pause().stop().destroy()
        }
    }

    @Test fun explicitSelectionUsesOnlyTheCurrentListAndClosesOnce() {
        val owner = Robolectric.buildActivity(QuickLauncherActivity::class.java)
        val activity = owner.get()
        val launches = mutableListOf<String>()
        activity.executeCommand = { launches.add(it.id) }
        try {
            owner.setup().windowFocusChanged(true)
            settle(activity)
            val target = activity.debugResults().single { it.id == "app:" + DemandPackages.PKG }
            AppListHelper.invalidateInstalledApps()
            activity.selectCommand(target)
            assertTrue(launches.isEmpty())
            Snapshot.sendApplyNotifications()
            main.idle()
            settle(activity)
            val current = activity.debugResults().single { it.id == target.id }
            activity.selectCommand(current)
            activity.selectCommand(current)
            assertEquals(listOf(target.id), launches)
            assertTrue(activity.isFinishing)
        } finally {
            owner.pause().stop().destroy()
        }
    }
}
