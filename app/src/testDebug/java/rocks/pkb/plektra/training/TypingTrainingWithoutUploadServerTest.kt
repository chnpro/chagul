package rocks.pkb.plektra.training

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowContentResolver
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast
import rocks.pkb.plektra.BuildConfig
import rocks.pkb.plektra.R
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.TypingTrainingReminderSetting
import rocks.pkb.plektra.TypingTrainingWhatsNewCard

/**
 * The first Compose rule can inherit state written outside a frame by earlier Robolectric
 * tests. The session list also changes on the paused main looper after the file is saved.
 * Deliver both notifications on this test's looper, including before the initial idle check.
 */
private fun applyTrainingSnapshots() = TestRule { base, _ ->
    object : Statement() {
        override fun evaluate() {
            val handler = Handler(Looper.getMainLooper())
            val applyChanges = Runnable { Snapshot.sendApplyNotifications() }
            val observer = Snapshot.registerGlobalWriteObserver { handler.post(applyChanges) }
            try {
                Snapshot.sendApplyNotifications()
                base.evaluate()
            } finally {
                observer.dispose()
                handler.removeCallbacks(applyChanges)
            }
        }
    }
}

/**
 * Exercise the KR build defaults for local storage and export. A test-only URL provides
 * a positive control for the sharing UI without submitting a session.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TypingTrainingWithoutUploadServerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val sessionDir get() = File(context.filesDir, "typing-training")

    @get:Rule(order = 0) val snapshots = applyTrainingSnapshots()
    @get:Rule(order = 1) val activity = createAndroidComposeRule<TypingTrainingActivity>()

    @After
    fun restoreBuildGate() {
        TypingTrainingSharing.uploadUrl = BuildConfig.TYPING_TRAINING_UPLOAD_URL
        context.getSharedPreferences(TypingTrainingConsent.PREFERENCES, Context.MODE_PRIVATE).edit().clear().commit()
        SettingsManager.getPreferences(context).edit().remove(TypingTrainingConsent.LEGACY_KEY).commit()
        sessionDir.deleteRecursively()
    }

    private fun text(id: Int, vararg args: Any) = activity.activity.getString(id, *args)

    private fun shown(value: String) = activity.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun withoutUploadServerSessionsAreSavedAndExportedButNotShared() {
        TypingTrainingConsent.give(context)
        assertFalse(TypingTrainingSharing.isConfigured)
        recordSession("hello world ")

        val files = sessionDir.listFiles { file -> file.name.startsWith("session-") }.orEmpty()
        assertEquals(1, files.size)
        assertTrue(files.single().readText().contains("\"typedText\":\"hello world \""))

        activity.waitUntil(timeoutMillis = 5_000) { shown(text(R.string.typing_training_share_all, 1)) }
        activity.onNodeWithText(text(R.string.typing_training_share_all, 1)).performScrollTo().assertIsNotEnabled()
        activity.onNodeWithText(text(R.string.typing_training_share_not_configured)).assertExists()

        val target = Downloads()
        val authority = requireNotNull(MediaStore.Downloads.EXTERNAL_CONTENT_URI.authority)
        target.attachInfo(context, ProviderInfo().apply { this.authority = authority })
        ShadowContentResolver.registerProviderInternal(authority, target)
        val bytes = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerOutputStream(target.destination, bytes)
        activity.onNodeWithContentDescription(text(R.string.typing_training_export)).performScrollTo().performClick()
        waitForToast()
        assertEquals(
            text(R.string.typing_training_exported, "Download/Chagul 챠글 typing training"),
            ShadowToast.getTextOfLatestToast()
        )
        assertEquals(1, target.insertions)
        assertEquals(files.single().name, target.details.getAsString(MediaStore.Downloads.DISPLAY_NAME))
        assertEquals("application/json", target.details.getAsString(MediaStore.Downloads.MIME_TYPE))
        assertEquals("Download/Chagul 챠글 typing training", target.details.getAsString(MediaStore.Downloads.RELATIVE_PATH))
        assertArrayEquals(files.single().readBytes(), bytes.toByteArray())
        assertLocalOnly()
    }

    private class Downloads : ContentProvider() {
        val destination: Uri = Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, "42")
        lateinit var details: ContentValues
        var insertions = 0
        override fun onCreate() = true
        override fun getType(uri: Uri) = "application/json"
        override fun insert(uri: Uri, values: ContentValues?): Uri {
            check(uri == MediaStore.Downloads.EXTERNAL_CONTENT_URI)
            details = ContentValues(requireNotNull(values))
            insertions++
            return destination
        }
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?): Int = error("Unexpected deletion")
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?): Int = error("Unexpected update")
    }

    @Test
    fun withUploadServerTheSavedSessionCanBeShared() {
        TypingTrainingSharing.uploadUrl = "https://datadrop.example"
        recordSession("hello world ")

        activity.waitUntil(timeoutMillis = 5_000) { shown(text(R.string.typing_training_share_all, 1)) }
        activity.onNodeWithText(text(R.string.typing_training_share_all, 1)).performScrollTo().assertIsEnabled()
        assertFalse(shown(text(R.string.typing_training_share_not_configured)))
    }

    @Test
    @Config(qualifiers = "ko-rKR-w411dp-h1200dp")
    fun oneExportWarningForSavedSessionsDisappearsAfterImmediateDeletion() {
        SettingsManager.setAppLanguageTag(context, "ko")
        activity.activityRule.scenario.recreate()
        assertEquals("연습 기록 바로 삭제", activity.activity.getString(R.string.typing_training_delete))
        val warning = "내보낸 파일에는 입력 내용과 터치 위치, 키 입력 기록이 포함될 수 있습니다."
        activity.onNodeWithText(warning).assertDoesNotExist()
        sessionDir.mkdirs()
        val unrelated = File(sessionDir, "fixture.json").apply { writeText("{}") }
        val older = File(sessionDir, "session-100-old.json").apply { writeText("""{"typedText":"prior"}""") }
        recordSession("synthetic text ")
        activity.waitUntil(timeoutMillis = 5_000) { shown(text(R.string.typing_training_share_all, 2)) }
        val deletes = activity.onAllNodesWithContentDescription(text(R.string.typing_training_delete))
        for (count in 2 downTo 1) {
            activity.waitUntil(timeoutMillis = 5_000) { deletes.fetchSemanticsNodes().size == count }
            activity.onNodeWithText(warning).performScrollTo().assertExists()
            deletes[0].performScrollTo().performClick()
            activity.onNodeWithText(text(R.string.training_delete_confirm, 1)).assertExists()
            activity.onNodeWithText(text(R.string.typing_training_delete)).performClick()
            activity.waitUntil(timeoutMillis = 5_000) { deletes.fetchSemanticsNodes().size == count - 1 }
            assertEquals(count == 2, older.exists())
        }
        activity.waitUntil(timeoutMillis = 5_000) { !shown(warning) }
        assertEquals(listOf(unrelated), sessionDir.listFiles().orEmpty().toList())
        assertEquals("{}", unrelated.readText())
        assertLocalOnly()
        activity.onNodeWithContentDescription(text(R.string.typing_training_export)).assertDoesNotExist()
    }

    private fun assertLocalOnly() {
        assertEquals("", BuildConfig.TYPING_TRAINING_UPLOAD_URL)
        assertEquals("", BuildConfig.TYPING_TRAINING_AGE_RECIPIENT)
        assertFalse(TypingTrainingReminderPolicy.isAvailable())
        activity.onNodeWithText(text(R.string.typing_training_share_consent_title)).assertDoesNotExist()
        // The delegate is read only after the asynchronous list refresh. No thread can have
        // constructed a client successfully without also passing the recipient check.
        val field = TypingTrainingActivity::class.java.getDeclaredField("uploader\$delegate")
        field.isAccessible = true
        assertFalse((field.get(activity.activity) as Lazy<*>).isInitialized())
    }

    @Test
    fun emptyLocalListAndAbandonedExerciseNeverCreateASession() {
        activity.onNodeWithText(text(R.string.typing_training_no_sessions)).performScrollTo().assertExists()
        activity.onNodeWithText(text(R.string.training_word_missing)).assertExists()
        assertFalse(TypingTrainingConsent.isGiven(context))
        assertLocalOnly()
        activity.onNodeWithText(text(R.string.typing_training_start)).performScrollTo().performClick()
        activity.waitForIdle()
        activity.runOnUiThread {
            requireNotNull(findEditText(activity.activity.window.decorView)).append("discard me")
            activity.activity.onBackPressedDispatcher.onBackPressed()
        }
        activity.waitForIdle()
        activity.onNodeWithText(text(R.string.typing_training_no_sessions)).assertExists()
        assertTrue(sessionDir.listFiles().orEmpty().none { it.name.startsWith("session-") })
        assertLocalOnly()
    }

    @Test
    fun mixedFilesSurviveRecreationAndCancelAndOnlyDisplayedSessionsAreCleared() {
        SettingsManager.getPreferences(context).edit().putBoolean(TypingTrainingConsent.LEGACY_KEY, true).commit()
        assertFalse(TypingTrainingConsent.isGiven(context))
        assertFalse(SettingsManager.getPreferences(context).contains(TypingTrainingConsent.LEGACY_KEY))
        recordSession("local sample ")
        activity.waitUntil(timeoutMillis = 5_000) { shown(text(R.string.typing_training_share_all, 1)) }
        val original = sessionDir.listFiles()!!.single { it.name.startsWith("session-") }
        val second = File(sessionDir, "session-200-copy.json").apply { writeBytes(original.readBytes()) }
        val legacy = File(sessionDir, "session-150-legacy.json").apply { writeText("""{"wordList":"de-1k","seed":3}""") }
        val broken = File(sessionDir, "session-100-broken.json").apply { writeText("{") }
        val other = File(sessionDir, "calibration.json").apply { writeText("untouched") }
        val log = TypingTrainingSharing.sharedLog(context).apply {
            writeText(TypingTrainingUploader.sessionId(original.readBytes()) + "\n")
        }
        val before = sessionDir.listFiles()!!.associateWith { it.readBytes() }
        val profiles = SettingsManager.getSoftwareKeyboardKeyCorrectionProfiles(context)
        TypingTrainingConsent.give(context)
        repeat(2) {
            activity.activityRule.scenario.recreate()
            activity.waitUntil(timeoutMillis = 5_000) { shown("broken") }
            for (name in listOf("legacy", "copy")) activity.onNodeWithText(name).assertExists()
            assertEquals(2, activity.onAllNodesWithContentDescription(text(R.string.typing_training_shared)).fetchSemanticsNodes().size)
            assertEquals(4, activity.onAllNodesWithContentDescription(text(R.string.typing_training_export)).fetchSemanticsNodes().size)
            activity.onNodeWithText(text(R.string.typing_training_share_all, 2)).assertIsNotEnabled()
            assertLocalOnly()
        }
        fun requestDelete() {
            activity.onNodeWithText(text(R.string.training_clear)).performScrollTo().performClick()
            activity.onNodeWithText(text(R.string.training_delete_confirm, 4)).assertExists()
        }
        requestDelete()
        activity.onNodeWithText(text(android.R.string.cancel)).performClick()
        activity.waitForIdle()
        before.forEach { (file, bytes) -> assertArrayEquals(bytes, file.readBytes()) }
        requestDelete()
        val later = File(sessionDir, "session-300-later.json").apply { writeText("""{"seed":5}""") }
        activity.onNodeWithText(text(R.string.typing_training_delete)).performClick()
        activity.waitUntil(timeoutMillis = 5_000) { shown("later") && !shown("broken") }
        assertEquals(setOf(other, log, later), sessionDir.listFiles()!!.toSet())
        assertTrue(listOf(original, second, legacy, broken).none { it.exists() })
        for (file in listOf(log, other)) assertArrayEquals(before.getValue(file), file.readBytes())
        assertEquals(profiles, SettingsManager.getSoftwareKeyboardKeyCorrectionProfiles(context))
        assertTrue(TypingTrainingConsent.isGiven(context))
        assertLocalOnly()
    }

    private fun recordSession(typed: String) {
        val before = sessionDir.listFiles().orEmpty().toSet()
        activity.onNodeWithText(text(R.string.typing_training_start)).performScrollTo().performClick()
        activity.waitForIdle()
        val field = requireNotNull(findEditText(activity.activity.window.decorView)) { "No training field" }
        activity.runOnUiThread { field.append(typed) }
        activity.onNodeWithText(text(R.string.typing_training_stop)).performClick()
        activity.waitUntil(timeoutMillis = 5_000) {
            sessionDir.listFiles().orEmpty().any { it.name.startsWith("session-") && it !in before }
        }
    }

    /** The export runs on Dispatchers.IO; its toast is posted back to the paused main looper. */
    private fun waitForToast() {
        val deadline = System.currentTimeMillis() + 5_000
        while (ShadowToast.shownToastCount() == 0 && System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        }
    }

    private fun findEditText(view: View): EditText? = when (view) {
        is EditText -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findEditText(view.getChildAt(it)) }
        else -> null
    }
}

/** The reminder switch and What's new card follow the same build gate. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TypingTrainingReminderSurfacesTest {
    @get:Rule(order = 0) val snapshots = applyTrainingSnapshots()
    @get:Rule(order = 1) val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun clearState() {
        SettingsManager.getPreferences(context).edit().clear().commit()
        TypingTrainingSharing.sharedLog(context).delete()
    }

    @After
    fun restoreBuildGate() {
        TypingTrainingSharing.uploadUrl = BuildConfig.TYPING_TRAINING_UPLOAD_URL
        TypingTrainingReminderPolicy.releaseChannel = BuildConfig.RELEASE_CHANNEL
        TypingTrainingSharing.sharedLog(context).delete()
    }

    private fun shown(id: Int) = compose.onAllNodesWithText(context.getString(id)).fetchSemanticsNodes().isNotEmpty()

    private fun showSurfaces(uploadUrl: String) {
        TypingTrainingReminderPolicy.releaseChannel = "nightly"
        TypingTrainingSharing.uploadUrl = uploadUrl
        compose.setContent {
            Column {
                TypingTrainingWhatsNewCard()
                TypingTrainingReminderSetting()
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun nightlyWithoutUploadServerShowsNoReminderOrWhatsNewCard() {
        showSurfaces(uploadUrl = BuildConfig.TYPING_TRAINING_UPLOAD_URL)

        assertFalse(shown(R.string.typing_training_whats_new_title))
        assertFalse(shown(R.string.typing_training_reminder_setting_title))
    }

    @Test
    fun nightlyWithUploadServerShowsReminderAndWhatsNewCard() {
        showSurfaces(uploadUrl = "https://datadrop.example")

        assertTrue(shown(R.string.typing_training_whats_new_title))
        assertTrue(shown(R.string.typing_training_reminder_setting_description))
        // The next What's new page leaves the card out.
        assertTrue(SettingsManager.getTypingTrainingWhatsNewShown(context))
    }

    @Test
    fun whatsNewCardShownBeforeStaysAway() {
        SettingsManager.setTypingTrainingWhatsNewShown(context)
        showSurfaces(uploadUrl = "https://datadrop.example")

        assertFalse(shown(R.string.typing_training_whats_new_title))
        assertTrue(shown(R.string.typing_training_reminder_setting_description))
    }

    @Test
    fun whatsNewCardStaysAwayOnceTheReminderIsOff() {
        SettingsManager.setTypingTrainingReminderEnabled(context, false)
        showSurfaces(uploadUrl = "https://datadrop.example")

        assertFalse(shown(R.string.typing_training_whats_new_title))
        assertFalse(SettingsManager.getTypingTrainingWhatsNewShown(context))
    }

    @Test
    fun whatsNewCardStaysAwayAfterSharing() {
        TypingTrainingSharing.sharedLog(context).apply { parentFile?.mkdirs(); writeText("${"a".repeat(64)}\n") }
        showSurfaces(uploadUrl = "https://datadrop.example")

        assertFalse(shown(R.string.typing_training_whats_new_title))
    }
}
