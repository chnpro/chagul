package rocks.pkb.plektra.inputmethod

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import rocks.pkb.plektra.SettingsManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AppIdentityLogTest : HangulInputFixture() {
    private val editorPkg = "example.synthetic.privateeditor"
    private val target = "example.synthetic.privatetarget"
    private val label = "SyntheticDisplayLabel"
    private val query = "SyntheticSearchMarker"

    private fun assertNoIdentifiers(payload: String) {
        for (value in listOf(editorPkg, target, label, query)) {
            assertFalse("Unexpected identifier in diagnostic output", payload.contains(value))
        }
    }

    private fun checkLogs() {
        ShadowLog.getLogs().forEach {
            assertNoIdentifiers(it.tag + " " + it.msg + " " + it.throwable?.stackTraceToString())
        }
    }

    @Test fun restartedFieldAndPhysicalTypingDoNotPutEditorOrMappingsIntoLogsOrExport() {
        ShadowLog.clear()
        SettingsManager.setLauncherShortcut(app, KeyEvent.KEYCODE_W, target, label)
        val mapping = SettingsManager.getSavedLauncherShortcut(app, KeyEvent.KEYCODE_W)
        assertEquals(label, mapping?.commandTitle)
        assertEquals("app:$target", mapping?.commandId)
        SettingsManager.getPreferences(app).edit()
            .putString("quick_launcher_command_customizations", """{"app:$target":{"custom_search":"$query"}}""")
            .commit()
        assertEquals(query, SettingsManager.getQuickLauncherCommandCustomizations(app)["app:$target"]?.customSearch)

        val info = EditorInfo().apply {
            packageName = editorPkg
            actionLabel = label
            inputType = InputType.TYPE_CLASS_TEXT
            initialSelStart = 0
            initialSelEnd = 0
        }
        field("mInputEditorInfo").set(service, info)
        DebugCaptureStore.begin()
        service.onStartInput(info, true)
        type("gksrmf")
        editor.expect("한글", "글")
        shadowOf(Looper.getMainLooper()).idleFor(1200, TimeUnit.MILLISECONDS)
        val snapshot = requireNotNull(DebugCaptureStore.imeContextSnapshot())
        assertEquals(InputType.TYPE_CLASS_TEXT, snapshot.inputType)
        assertNull(snapshot.packageName)
        val build = Class.forName("rocks.pkb.plektra.MainActivityKt").declaredMethods
            .single { it.name == "buildKeyboardDebugReport" }.apply { isAccessible = true }
        val report = build.invoke(null, app, null, emptyList<Any>(), true, true) as String
        assertTrue(report.contains("[ime_context]"))
        assertNoIdentifiers(report + snapshot)
        checkLogs()
    }

    @Test fun malformedPrivateMappingsLogOnlyFailureCategoriesAndRemainUnchanged() {
        ShadowLog.clear()
        val prefs = SettingsManager.getPreferences(app)
        val broken = """{"app:$target":{"title":"$label","search":"$query","unclosed":"""
        val keys = listOf("launcher_shortcuts", "command_surface_sources",
            "quick_launcher_command_customizations", "app_enter_behavior_overrides")
        keys.forEach { prefs.edit().putString(it, broken).commit() }
        assertTrue(SettingsManager.getLauncherShortcutsRaw(app).isEmpty())
        assertFalse(SettingsManager.getCommandSourceVisibility(app).isEmpty())
        assertTrue(SettingsManager.getQuickLauncherCommandCustomizations(app).isEmpty())
        assertTrue(SettingsManager.getAppEnterBehaviorOverrides(app).isEmpty())
        keys.forEach { assertEquals(broken, prefs.getString(it, null)) }
        val failures = ShadowLog.getLogsForTag("SettingsManager").filter { it.type == android.util.Log.ERROR }
        assertTrue(failures.size >= keys.size)
        assertTrue(failures.all { it.throwable == null })
        checkLogs()
    }

    @Test fun deniedExternalSearchAndInternalFallbackDoNotLogExceptionData() {
        SettingsManager.setQuickLauncherBehavior(app, SettingsManager.QUICK_LAUNCHER_BEHAVIOR_NIAGARA)
        var attempts = 0
        val blocked = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent) {
                attempts++
                throw SecurityException("$target/$label $query")
            }

            override fun getSystemService(name: String): Any? {
                if (name == Context.INPUT_METHOD_SERVICE) throw SecurityException(editorPkg)
                return super.getSystemService(name)
            }
        }
        ShadowLog.clear()
        assertFalse(QuickLauncherOpener.open(blocked))
        assertEquals(2, attempts)
        assertFalse(SubtypeCycler.cycleToNextSubtype(blocked, service.javaClass, app.assets))
        assertEquals(2, ShadowLog.getLogsForTag("QuickLauncherOpener").size)
        assertTrue(ShadowLog.getLogsForTag("SubtypeCycler").any { it.type == android.util.Log.ERROR })
        checkLogs()
    }
}
