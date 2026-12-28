package rocks.pkb.plektra

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import rocks.pkb.plektra.dictionaries.InstalledDictionariesScreen
import rocks.pkb.plektra.inputmethod.speech.SpeechProvider
import rocks.pkb.plektra.inputmethod.speech.SpeechSettings
import rocks.pkb.plektra.layout.OnlineLayoutsScreen

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w411dp-h2400dp")
class PrivacyEntryTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun dictionariesWaitForRefreshEvenWithoutInstalledFiles() {
        var requests = 0
        compose.setContent {
            InstalledDictionariesScreen(access = SyntheticAccess, fetchCatalog = {
                requests++
                Result.failure(IllegalStateException("synthetic"))
            }, onBack = {})
        }
        compose.runOnIdle { assertEquals(0, requests) }
        compose.onNodeWithContentDescription(context.getString(R.string.installed_dictionaries_refresh)).performClick()
        compose.runOnIdle { assertEquals(1, requests) }
    }

    @Test fun layoutsWaitForRefresh() {
        var requests = 0
        compose.setContent {
            OnlineLayoutsScreen(access = SyntheticAccess, fetchCatalog = {
                requests++
                Result.failure(IllegalStateException("synthetic"))
            }, onBack = {})
        }
        compose.runOnIdle { assertEquals(0, requests) }
        compose.onNodeWithContentDescription(context.getString(R.string.online_layouts_refresh)).performClick()
        compose.runOnIdle { assertEquals(1, requests) }
    }

    @Test fun selectingOpenRouterDoesNotRequestModelsOnEntry() {
        SpeechSettings.setProvider(context, SpeechProvider.OPENROUTER)
        var requests = 0
        compose.setContent {
            SpeechSettingsScreen(access = SyntheticAccess, loadModels = {
                requests++
                emptyList()
            }, onBack = {})
        }
        compose.runOnIdle { assertEquals(0, requests) }
        compose.onNodeWithText(context.getString(R.string.speech_models_refresh)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, requests) }
    }

    @Test fun publicDictionaryScreenOnlyOffersLocalFiles() {
        var requests = 0
        compose.setContent {
            InstalledDictionariesScreen(fetchCatalog = { requests++; error("unexpected") }, onBack = {})
        }
        compose.onNodeWithText(context.getString(R.string.dictionary_offline)).assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.installed_dictionaries_import)).assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.installed_dictionaries_refresh)).assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.installed_dictionaries_download)).assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, requests) }
    }

    @Test fun publicLayoutDirectEntryCannotRefreshOrInstall() {
        var requests = 0
        compose.setContent {
            OnlineLayoutsScreen(fetchCatalog = { requests++; error("unexpected") }, onBack = {})
        }
        compose.onNodeWithText(context.getString(R.string.lookup_notice)).assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.online_layouts_refresh)).assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.online_layouts_download)).assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, requests) }
    }

    @Test @Config(qualifiers = "ko-rKR-w411dp-h2400dp")
    fun publicVoicePreservesOldChoiceAndOnlyRemovesTheConfirmedKey() {
        SpeechSettings.setProvider(context, SpeechProvider.OPENROUTER)
        val credentials = context.getSharedPreferences("speech_credentials", Context.MODE_PRIVATE)
        credentials.edit().putString("OPENAI", "synthetic-a").putString("OPENROUTER", "synthetic-b").commit()
        val stats = context.getSharedPreferences("speech_usage", Context.MODE_PRIVATE)
        stats.edit().putString("OPENAI:dummy", "local").commit()
        var requests = 0
        compose.setContent { SpeechSettingsScreen(loadModels = { requests++; emptyList() }, onBack = {}) }
        compose.onNodeWithText(context.getString(R.string.voice_unavailable)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.speech_models_refresh)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.speech_key_check)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.speech_key_save)).assertDoesNotExist()
        compose.onNodeWithText("OpenRouter").assertDoesNotExist()
        compose.onNodeWithText("OpenAI").assertDoesNotExist()
        compose.onNodeWithText("synthetic-a").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(0, requests)
            assertEquals(SpeechProvider.OPENROUTER, SpeechSettings.selection(context))
            assertEquals("synthetic-b", credentials.getString("OPENROUTER", null))
        }
        val remove = context.getString(R.string.voice_remove_saved_key, "OpenAI")
        compose.onNodeWithText(remove).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
        compose.runOnIdle { assertTrue(SpeechSettings.hasKey(context, SpeechProvider.OPENAI)) }
        compose.onNodeWithText(remove).performClick()
        compose.onNodeWithText(context.getString(R.string.delete)).performClick()
        compose.runOnIdle {
            assertFalse(SpeechSettings.hasKey(context, SpeechProvider.OPENAI))
            assertTrue(SpeechSettings.hasKey(context, SpeechProvider.OPENROUTER))
            assertEquals("local", stats.getString("OPENAI:dummy", null))
        }
        compose.onNodeWithText(context.getString(R.string.voice_remove_usage)).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.delete)).performClick()
        compose.runOnIdle { assertTrue(stats.all.isEmpty()) }
        compose.onNodeWithText("Android").performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.voice_system)).performScrollTo().assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(SpeechProvider.SYSTEM, SpeechSettings.selection(context))
            assertEquals(0, requests)
        }
    }

    @Test fun freshSelectionAndSearchLinksExplainThePublicChoices() {
        var requests = 0
        assertEquals(SpeechProvider.SYSTEM, SpeechSettings.selection(context))
        for (id in listOf("speech.model", "speech.credentials")) {
            val uri = android.net.Uri.parse(SettingLinkRegistry.buildLink(id))
            assertEquals(id, SettingLinkRegistry.parseSettingLinkUri(uri))
            assertEquals(SettingsDestination.SpeechRecognition, SettingLinkRegistry.byId(id)?.route?.destination)
        }
        compose.setContent { SpeechSettingsScreen(loadModels = { requests++; emptyList() }, onBack = {}) }
        compose.onNodeWithText(context.getString(R.string.voice_unavailable)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.voice_system)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.speech_key_check)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.speech_models_refresh)).assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, requests) }
    }

    @Test fun futoNeedsExplicitSelectionAndSeparateInstallTap() {
        val urls = mutableListOf<String>()
        val fake = object : androidx.compose.ui.platform.UriHandler {
            override fun openUri(uri: String) { urls += uri }
        }
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalUriHandler provides fake) {
                SpeechSettingsScreen(onBack = {})
            }
        }
        val install = context.getString(R.string.speech_external_install)
        compose.onNodeWithText(install).assertDoesNotExist()
        compose.onNodeWithText("FUTO").performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.speech_external_missing)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.speech_external_settings)).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(SpeechProvider.FUTO, SpeechSettings.selection(context))
            assertTrue(urls.isEmpty())
        }
        compose.onNodeWithText(install).performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(rocks.pkb.plektra.inputmethod.speech.ExternalSpeechProvider.FUTO_DOWNLOAD_URL), urls)
        }
    }
}
