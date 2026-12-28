package rocks.pkb.plektra.update

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import android.os.UserManager
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import rocks.pkb.plektra.BuildConfig
import rocks.pkb.plektra.LauncherAliases
import rocks.pkb.plektra.R
import rocks.pkb.plektra.SettingLinkRegistry
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.inputmethod.DirectBootStorage
import rocks.pkb.plektra.training.TypingTrainingReminderPolicy
import rocks.pkb.plektra.training.TypingTrainingReminderWorker
import rocks.pkb.plektra.training.TypingTrainingConsent
import rocks.pkb.plektra.training.TypingTrainingUploader
import java.util.concurrent.TimeUnit

/** The update reminder setting: its link, its availability and its stored interval. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class UpdateReminderSettingLinkTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun clearSettings() {
        SettingsManager.getPreferences(context).edit().clear().commit()
    }

    @Test
    fun reminderCannotBeOpenedByLinkOrSearch() {
        val id = "advanced.update_reminders"
        assertFalse(shouldUseGithubUpdateChecks(context))
        assertNull(SettingLinkRegistry.byId(id))
        assertFalse(SettingLinkRegistry.search(context, context.getString(R.string.update_reminder_title)).any { it.id == id })
    }

    @Test
    fun disabledEntryPointsNeverBuildAnHttpRequest() {
        SettingsManager.setUpdateReminderInterval(context, UpdateReminderInterval.DAILY)
        Mockito.mockConstruction(Request.Builder::class.java).use { requests ->
            val results = mutableListOf<UpdateCheckResult>()
            for (channel in listOf("nightly", "stable")) {
                for (automatic in listOf(true, false)) {
                    checkForUpdateNotices(context, channel, automatic) { results.add(it) }
                }
            }
            var usedLocalNotes = false
            fetchReleaseNotesForVersion(context, "26.09", "de") { usedLocalNotes = it == null }
            val worker = UpdateCheckWorker(context, Mockito.mock(WorkerParameters::class.java))
            assertEquals(ListenableWorker.Result.success(), worker.doWork())
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(List(4) { UpdateCheckResult(successful = true) }, results)
            assertTrue(usedLocalNotes)
            assertEquals(0, requests.constructed().size)
        }
    }

    @Test
    fun reconcileCancelsOnlyTheLegacyWorkAndUpdateNotifications() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ids = listOf(1, 2, 3, 4, 3201)
        ids.forEach { manager.notify(it, Notification.Builder(context, "test").setSmallIcon(R.drawable.ic_keyboard_24).build()) }
        assertEquals(ids.toSet(), manager.activeNotifications.map { it.id }.toSet())
        val work = Mockito.mock(WorkManager::class.java)
        Mockito.mockStatic(WorkManager::class.java).use { stub ->
            stub.`when`<Boolean> { WorkManager.isInitialized() }.thenReturn(true)
            stub.`when`<WorkManager> { WorkManager.getInstance(context) }.thenReturn(work)
            UpdateCheckWorker.schedule(context)
            Mockito.verify(work).cancelUniqueWork("plektra_update_check")
            Mockito.verifyNoMoreInteractions(work)
        }
        assertEquals(setOf(1, 3201), manager.activeNotifications.map { it.id }.toSet())
    }

    @Test
    fun unavailableManagerNeverStartsWorkOrNetworkingEvenOnRepeatedLaunch() {
        val notifications = context.getSystemService(NotificationManager::class.java)
        notifications.notify(2, Notification.Builder(context, "test").setSmallIcon(R.drawable.ic_keyboard_24).build())
        assertFalse(BuildConfig.ENABLE_GITHUB_UPDATE_CHECKS)
        Mockito.mockConstruction(Request.Builder::class.java).use { requests ->
            Mockito.mockStatic(WorkManager::class.java).use { stub ->
                repeat(2) { UpdateCheckWorker.schedule(context) }
                assertFalse(notifications.activeNotifications.any { it.id == 2 })
                shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.MINUTES)
                stub.verify({ WorkManager.isInitialized() }, Mockito.times(3))
                stub.verifyNoMoreInteractions()
                val worker = UpdateCheckWorker(context, Mockito.mock(WorkerParameters::class.java))
                assertEquals(ListenableWorker.Result.success(), worker.doWork())
            }
            assertTrue(requests.constructed().isEmpty())
        }
    }

    @Test
    fun lateStartupCancelsOnlyTheLegacyCheckOnce() {
        val work = Mockito.mock(WorkManager::class.java)
        Mockito.mockStatic(WorkManager::class.java).use { stub ->
            stub.`when`<Boolean> { WorkManager.isInitialized() }.thenReturn(false, true)
            stub.`when`<WorkManager> { WorkManager.getInstance(context) }.thenReturn(work)
            UpdateCheckWorker.schedule(context)
            Mockito.verifyNoInteractions(work)
            shadowOf(Looper.getMainLooper()).idleFor(10, TimeUnit.SECONDS)
            Mockito.verify(work).cancelUniqueWork("plektra_update_check")
            Mockito.verifyNoMoreInteractions(work)
        }
    }

    @Test
    fun nextReadyLaunchRecoversAfterStartupFailedWithoutChangingLauncher() {
        val prefs = SettingsManager.getPreferences(context)
        prefs.edit().putString(SettingsManager.KEY_APP_ICON_VARIANT, "closed_blue").commit()
        fun states() = context.packageManager.getComponentEnabledSetting(LauncherAliases.component(context.packageName))
        val before = states()
        val work = Mockito.mock(WorkManager::class.java)
        Mockito.mockStatic(WorkManager::class.java).use { stub ->
            stub.`when`<WorkManager> { WorkManager.getInstance(context) }.thenReturn(work)
            UpdateCheckWorker.schedule(context)
            shadowOf(Looper.getMainLooper()).idleFor(10, TimeUnit.SECONDS)
            Mockito.verifyNoInteractions(work)
            stub.`when`<Boolean> { WorkManager.isInitialized() }.thenReturn(true)
            repeat(2) { UpdateCheckWorker.schedule(context) }
            Mockito.verify(work, Mockito.times(2)).cancelUniqueWork("plektra_update_check")
            Mockito.verifyNoMoreInteractions(work)
        }
        assertEquals(before, states())
        assertEquals("closed_blue", prefs.getString(SettingsManager.KEY_APP_ICON_VARIANT, null))
    }

    @Test
    fun completedOnboardingLeavesBothDisabledJobsIndependentDuringLateStartup() {
        assertFalse(TypingTrainingReminderPolicy.isAvailable())
        val work = Mockito.mock(WorkManager::class.java)
        Mockito.mockStatic(WorkManager::class.java).use { stub ->
            stub.`when`<WorkManager> { WorkManager.getInstance(context) }.thenReturn(work)
            UpdateCheckWorker.schedule(context)
            TypingTrainingReminderWorker.schedule(context)
            Mockito.verifyNoInteractions(work)
            stub.`when`<Boolean> { WorkManager.isInitialized() }.thenReturn(true)
            shadowOf(Looper.getMainLooper()).idleFor(10, TimeUnit.SECONDS)
            Mockito.verify(work).cancelUniqueWork("plektra_update_check")
            Mockito.verify(work).cancelUniqueWork("plektra_typing_training_reminder")
            Mockito.verifyNoMoreInteractions(work)
        }
    }

    @Test
    fun disabledTrainingReminderDoesNotUploadOrAcquireAnUnavailableManager() {
        assertEquals("", BuildConfig.TYPING_TRAINING_UPLOAD_URL)
        Mockito.mockConstruction(Request.Builder::class.java).use { requests ->
            Mockito.mockStatic(WorkManager::class.java).use { stub ->
                TypingTrainingReminderWorker.schedule(context)
                shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.MINUTES)
                stub.verify({ WorkManager.isInitialized() }, Mockito.times(2))
                stub.verifyNoMoreInteractions()
                val worker = TypingTrainingReminderWorker(context, Mockito.mock(WorkerParameters::class.java))
                assertEquals(ListenableWorker.Result.success(), worker.doWork())
            }
            assertTrue(requests.constructed().isEmpty())
        }
    }

    @Test
    fun restoredOrLocalConsentCannotScheduleOrSendWhenTheServerIsDisabled() {
        val prefs = SettingsManager.getPreferences(context)
        val local = context.getSharedPreferences(TypingTrainingConsent.PREFERENCES, Context.MODE_PRIVATE)
        val work = Mockito.mock(WorkManager::class.java)
        val file = java.io.File(context.filesDir, "typing-training/session-100-local.json")
        file.parentFile!!.mkdirs()
        file.writeText("""{"typedText":"synthetic"}""")
        try {
            SettingsManager.setTypingTrainingReminderEnabled(context, true)
            prefs.edit().putBoolean(TypingTrainingConsent.LEGACY_KEY, true).commit()
            Mockito.mockConstruction(TypingTrainingUploader::class.java).use { uploaders ->
                Mockito.mockConstruction(Request.Builder::class.java).use { requests ->
                    Mockito.mockStatic(WorkManager::class.java).use { stub ->
                        stub.`when`<Boolean> { WorkManager.isInitialized() }.thenReturn(true)
                        stub.`when`<WorkManager> { WorkManager.getInstance(context) }.thenReturn(work)
                        for (given in listOf(false, true)) {
                            if (given) TypingTrainingConsent.give(context)
                            assertEquals(given, TypingTrainingConsent.isGiven(context))
                            assertFalse(prefs.contains(TypingTrainingConsent.LEGACY_KEY))
                            TypingTrainingReminderWorker.schedule(context)
                            val worker = TypingTrainingReminderWorker(context, Mockito.mock(WorkerParameters::class.java))
                            assertEquals(ListenableWorker.Result.success(), worker.doWork())
                        }
                        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.MINUTES)
                        Mockito.verify(work, Mockito.times(2)).cancelUniqueWork("plektra_typing_training_reminder")
                        Mockito.verifyNoMoreInteractions(work)
                    }
                    assertEquals(0, requests.constructed().size)
                }
                assertEquals(0, uploaders.constructed().size)
            }
            assertEquals("""{"typedText":"synthetic"}""", file.readText())
        } finally {
            local.edit().clear().commit()
            file.delete()
        }
    }

    @Test
    fun lockedProcessWaitsForUnlockAndThenForProviderStartup() {
        val users = shadowOf(context.getSystemService(UserManager::class.java))
        DirectBootStorage.resetForTesting()
        users.setUserUnlocked(false)
        try {
            val work = Mockito.mock(WorkManager::class.java)
            Mockito.mockStatic(WorkManager::class.java).use { stub ->
                UpdateCheckWorker.schedule(context)
                DirectBootStorage.completeUnlock(context)
                stub.verifyNoInteractions()
                stub.`when`<WorkManager> { WorkManager.getInstance(context) }.thenReturn(work)
                users.setUserUnlocked(true)
                DirectBootStorage.completeUnlock(context)
                stub.verify { WorkManager.isInitialized() }
                Mockito.verifyNoInteractions(work)
                stub.`when`<Boolean> { WorkManager.isInitialized() }.thenReturn(true)
                shadowOf(Looper.getMainLooper()).idleFor(10, TimeUnit.SECONDS)
                DirectBootStorage.completeUnlock(context)
                Mockito.verify(work).cancelUniqueWork("plektra_update_check")
                Mockito.verifyNoMoreInteractions(work)
            }
        } finally {
            users.setUserUnlocked(true)
            DirectBootStorage.resetForTesting()
        }
    }

    @Test
    fun intervalDefaultsToTheChannelAndPersists() {
        assertEquals(UpdateReminderInterval.defaultFor(BuildConfig.RELEASE_CHANNEL), SettingsManager.getUpdateReminderInterval(context))

        SettingsManager.setUpdateReminderInterval(context, UpdateReminderInterval.OFF)
        assertEquals(UpdateReminderInterval.OFF, SettingsManager.getUpdateReminderInterval(context))

        SettingsManager.setUpdateReminderLastNotified(context, "v26.12", 1234L)
        assertEquals("v26.12" to 1234L, SettingsManager.getUpdateReminderLastNotified(context))
    }
}
