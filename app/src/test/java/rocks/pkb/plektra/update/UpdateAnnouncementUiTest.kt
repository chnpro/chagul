package rocks.pkb.plektra.update

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import rocks.pkb.plektra.R
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.inputmethod.NotificationHelper
import rocks.pkb.plektra.ui.theme.AppThemeMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class UpdateAnnouncementUiTest {

    private fun assertNoDistributionUi(mode: AppThemeMode) {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        SettingsManager.setAppThemeMode(activity, mode)
        val manager = activity.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val prefix = "https://github.com/pkb-rocks/plektra/releases"
        val tag = "nightly/v26.10"
        val urls = listOf(null, "$prefix/tag/$tag", "$prefix/tag/nightly%2Fv26.10",
            "$prefix/tag/v26.10", "https://github.com/chnpro/chagul/releases")
        for (url in urls) {
            showUpdateDialog(activity, tag, "upstream", url)
            for (kind in listOf("successor", "stable", "nightly")) {
                val nightly = kind == "nightly"
                val stable = kind == "stable"
                showReleaseNotice(activity, UpdateCheckResult(
                    successful = true, hasAnnouncement = true, releaseTag = tag,
                    displayName = "upstream", releasePageUrl = url,
                    isNightlyUpdate = nightly, isPlektraStableUpdate = stable,
                    downloadUrl = "$prefix/download/$tag/Plektra.apk"
                ))
                assertFalse(NotificationHelper.showUpdateAvailableNotification(
                    activity, "upstream", url, nightly, stable))
                shadowOf(Looper.getMainLooper()).idle()
                org.junit.Assert.assertNull(ShadowAlertDialog.getLatestAlertDialog())
                org.junit.Assert.assertNull(shadowOf(activity).nextStartedActivity)
                assertTrue(shadowOf(manager).allNotifications.isEmpty())
                assertFalse(SettingsManager.isReleaseDismissed(activity, tag))
            }
        }
    }

    @Test @Config(qualifiers = "notnight")
    fun noUpstreamOrDraftReleaseUiEvenWithForcedDarkTheme() = assertNoDistributionUi(AppThemeMode.DARK)

    @Test @Config(qualifiers = "night")
    fun noUpstreamOrDraftReleaseUiEvenWithForcedLightTheme() = assertNoDistributionUi(AppThemeMode.LIGHT)
}
