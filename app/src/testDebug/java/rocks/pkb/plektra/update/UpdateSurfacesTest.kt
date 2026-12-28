package rocks.pkb.plektra.update

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import rocks.pkb.plektra.R
import rocks.pkb.plektra.SettingsDestination
import rocks.pkb.plektra.SettingsPage
import rocks.pkb.plektra.SettingsScreen
import rocks.pkb.plektra.TutorialScreen
import rocks.pkb.plektra.ui.theme.PlektraTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class UpdateSurfacesTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun openWithoutRequest(content: @Composable () -> Unit) {
        Mockito.mockConstruction(Request.Builder::class.java).use { requests ->
            compose.setContent { PlektraTheme { content() } }
            compose.waitForIdle()
            assertEquals(0, requests.constructed().size)
        }
    }

    @Test
    fun settingsOfferNoManualUpdate() {
        openWithoutRequest { SettingsScreen(page = SettingsPage(SettingsDestination.Main)) }
        compose.onNodeWithText(context.getString(R.string.settings_support_open_collective)).assertExists()
        compose.onNodeWithText(context.getString(R.string.settings_stable_update_section_title)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.settings_update_section_title)).assertDoesNotExist()
    }

    @Test
    fun firstRunTutorialOpensWithoutRequest() {
        openWithoutRequest { TutorialScreen(onComplete = {}) }
        val title = context.getString(R.string.tutorial_page_welcome_title, context.getString(R.string.app_name))
        compose.onNodeWithText(title).assertExists()
    }

    @Test
    fun updateTutorialShowsLocalNotesWithoutRequest() {
        openWithoutRequest { TutorialScreen(updateTutorial = true, onComplete = {}) }
        compose.onNodeWithText(context.getString(R.string.tutorial_whats_new_description)).assertExists()
    }

}
