package rocks.pkb.plektra

import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.view.KeyEvent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.stubbing.Answer
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppPickerPrivacyTest {
    @get:Rule val compose = createComposeRule()
    private val base: Context get() = RuntimeEnvironment.getApplication()
    private val pkg = "sample.picker.synthetic"
    private var label = "Synthetic picker first"
    private var denied = false
    private var scans = 0

    private fun withSyntheticApp(context: Context): Context {
        val info = ApplicationInfo().apply { packageName = pkg; enabled = true }
        val component = ComponentName(pkg, "$pkg.Start")
        val target = ActivityInfo().apply {
            packageName = pkg
            name = component.className
            applicationInfo = info
            enabled = true
            exported = true
        }
        val pm = Mockito.mock(PackageManager::class.java, Answer<Any?> { call ->
            if (denied && call.method.name in setOf("getApplicationInfo", "getLaunchIntentForPackage")) {
                throw SecurityException("synthetic provider unavailable")
            }
            when (call.method.name) {
                "queryIntentActivities" -> {
                    scans++
                    val intent = call.getArgument<Intent>(0)
                    assertTrue(intent.hasCategory(Intent.CATEGORY_LAUNCHER))
                    listOf(ResolveInfo().apply { activityInfo = target })
                }
                "getApplicationInfo" -> info
                "getApplicationLabel" -> label
                "getApplicationIcon" -> null
                "getLaunchIntentForPackage" -> Intent(Intent.ACTION_MAIN).setComponent(component)
                "getActivityInfo" -> target
                else -> call.method.invoke(context.packageManager, *call.arguments)
            }
        })
        return object : ContextWrapper(context) {
            override fun getPackageManager() = pm
        }
    }

    @Test fun pickerUsesCurrentLabelAndDoesNotReloadAfterClosing() {
        val visible = mutableStateOf(false)
        var selected: InstalledApp? = null
        compose.setContent {
            val context = LocalContext.current
            val synthetic = androidx.compose.runtime.remember(context) { withSyntheticApp(context) }
            CompositionLocalProvider(LocalContext provides synthetic) {
                if (visible.value) AppPickerDialog({ selected = it }, { visible.value = false })
            }
        }
        compose.runOnIdle {
            assertEquals(0, scans)
            visible.value = true
        }
        compose.onNodeWithText(label).assertExists()
        compose.runOnIdle {
            assertEquals(1, scans)
            label = "Synthetic picker updated"
            AppListHelper.invalidateInstalledApps()
        }
        compose.onNodeWithText(label).performClick()
        compose.runOnIdle {
            assertEquals(pkg, selected?.packageName)
            assertEquals(label, selected?.appName)
            assertEquals(2, scans)
            AppListHelper.invalidateInstalledApps()
        }
        compose.runOnIdle { assertEquals(2, scans) }
    }

    @Test fun deniedLookupAndStaleSelectionCannotDiscardSavedRules() {
        val context = withSyntheticApp(base)
        val rule = SettingsManager.AppEnterBehaviorOverride(
            pkg, SettingsManager.ENTER_BEHAVIOR_ENTER_NEWLINE,
            sendStrategy = SettingsManager.ENTER_SEND_STRATEGY_EDITOR_ACTION
        )
        SettingsManager.setAppEnterBehaviorOverrides(context, listOf(rule))
        SettingsManager.setLauncherShortcut(context, KeyEvent.KEYCODE_P, pkg, label)
        val before = SettingsManager.getLauncherShortcut(context, KeyEvent.KEYCODE_P)
        assertNotNull(before)
        val revision = AppListHelper.revision
        assertTrue(canPickApps(context, revision, listOf(pkg)))
        AppListHelper.invalidateInstalledApps()
        assertFalse(canPickApps(context, revision, listOf(pkg)))
        denied = true
        assertFalse(canPickApps(context, AppListHelper.revision, listOf(pkg)))
        assertEquals(listOf(rule), loadInitialEnterBehaviorOverrides(context, SettingsManager.ENTER_BEHAVIOR_PRESET_APP_DEFAULT))
        assertEquals(listOf(rule), SettingsManager.getAppEnterBehaviorOverrides(context))
        compose.setContent {
            val owner = LocalContext.current
            val synthetic = androidx.compose.runtime.remember(owner) { withSyntheticApp(owner) }
            CompositionLocalProvider(LocalContext provides synthetic) { LauncherShortcutsScreen(onBack = {}) }
        }
        compose.waitForIdle()
        assertEquals(before, SettingsManager.getLauncherShortcut(context, KeyEvent.KEYCODE_P))
        assertEquals(0, scans)
    }
}
