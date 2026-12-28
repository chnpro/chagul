package rocks.pkb.plektra

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import rocks.pkb.plektra.ui.theme.PlektraTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-rUS-w411dp-h1800dp")
class TutorialAppLanguageTest {
    @get:Rule val compose = createComposeRule()

    @Test fun tutorialOffersEverySettingsLanguageAndSavesKorean() {
        val context: Context = ApplicationProvider.getApplicationContext()
        SettingsManager.getPreferences(context).edit().clear().commit()
        compose.setContent {
            PlektraTheme {
                TutorialCustomizationPageContent(TutorialPageType.Customization(
                    "Setup", "Choose an app language", Icons.Filled.Settings, MaterialTheme.colorScheme.primary
                ))
            }
        }
        compose.onNodeWithText("System default", substring = true).performClick()
        for (tag in AppLocaleManager.choices.filterNotNull()) {
            val locale = Locale.forLanguageTag(tag)
            val native = locale.getDisplayLanguage(locale)
            val translated = locale.getDisplayLanguage(Locale.US)
            val title = if (native.equals(translated, true)) native else "$native - $translated"
            compose.onNodeWithText(title).assertExists()
        }
        compose.onNodeWithText("한국어 - Korean").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals("ko", SettingsManager.getAppLanguageTag(context))
    }

    @Test fun englishCaptionExamples() =
        checkExamples("Before: extra caption bar", "After: compact ")

    @Test
    @Config(sdk = [33], qualifiers = "ko-rKR-w320dp-h1800dp")
    fun koreanCaptionExamplesAtSmallWidth() =
        checkExamples("변경 전 · 추가 캡션 바", "변경 후 · 더 간결한 ")

    private fun checkExamples(before: String, afterPrefix: String) {
        val context: Context = ApplicationProvider.getApplicationContext()
        val product = context.getString(R.string.app_name)
        val after = afterPrefix + product
        val page = TutorialPageType.ImeCaptionBar(
            context.getString(R.string.tutorial_android16_ime_caption_title),
            context.getString(R.string.tutorial_android16_ime_caption_description, product)
        )
        compose.setContent { PlektraTheme { TutorialImeCaptionBarPageContent(page) } }
        compose.onNodeWithText(before).assertExists()
        compose.onNodeWithText(after).assertExists()
        fun bounds(label: String) = compose.onNodeWithContentDescription(label, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val upper = bounds(before)
        val lower = bounds(after)
        org.junit.Assert.assertTrue(upper.bottom <= lower.top && lower.width > 0f)
        assertEquals(upper.width, lower.width, 1f)
        fun checkImage(id: Int, height: Int, expected: String, widthPx: Float, heightPx: Float) {
            val bytes = context.resources.openRawResource(id).use { it.readBytes() }
            val hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            assertEquals(expected, hash.joinToString("") { "%02x".format(Locale.ROOT, it) })
            assertEquals(widthPx * height / 1436f, heightPx, 1.5f)
        }
        checkImage(R.drawable.tutorial_titan2_ime_caption_bar_with, 315,
            "6679944baf6a8cac57a263518f5ada1215aef3a8756dbd15beb476b5837eaf60", upper.width, upper.height)
        checkImage(R.drawable.tutorial_titan2_ime_caption_bar_without, 234,
            "2324676b7c41b2dbaedba3b62e9eb720108d77479530b74a5bb682d46aa127c1", lower.width, lower.height)
    }
}
