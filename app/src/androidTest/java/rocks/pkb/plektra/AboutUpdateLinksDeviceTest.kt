package rocks.pkb.plektra

import android.content.Intent
import android.content.res.Resources
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AboutUpdateLinksDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun aboutKeepsSourceAndPlayAttestationsButNotApkPromotion() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, SettingsActivity::class.java)
            .putSettingsPage(SettingsPage(SettingsDestination.About))
        ActivityScenario.launch<SettingsActivity>(intent).use { scenario ->
            lateinit var resources: Resources
            scenario.onActivity { resources = it.resources }
            compose.onNodeWithText(resources.getString(R.string.about_plektra_github_title)).assertExists()
            if (BuildConfig.DISTRIBUTION_CHANNEL == "play") {
                compose.onNodeWithText(resources.getString(R.string.about_signing_attestations)).assertExists()
            }
            compose.onNodeWithText(resources.getString(R.string.about_play_build_description)).assertDoesNotExist()
            compose.onNodeWithText(resources.getString(R.string.about_canonical_downloads)).assertDoesNotExist()
        }
    }
}
