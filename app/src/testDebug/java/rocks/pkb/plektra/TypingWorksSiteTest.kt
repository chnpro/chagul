package rocks.pkb.plektra

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import rocks.pkb.plektra.training.TypingTrainingActivity
import rocks.pkb.plektra.training.TypingTrainingReminderPolicy
import rocks.pkb.plektra.training.TypingTrainingSharing

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-rUS-w411dp-h1400dp")
class TypingWorksSiteTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val ids = setOf("advanced.typing_works", "advanced.typing_works_test")

    @Before
    fun resetSettings() {
        SettingsManager.getPreferences(context).edit().clear().commit()
    }

    private fun advanced() = ActivityScenario.launch<SettingsActivity>(
        Intent(context, SettingsActivity::class.java).putSettingsPage(SettingsPage(SettingsDestination.Advanced))
    )

    @Test
    fun advancedShowsBothExternalSitesAndKeepsLocalTraining() {
        advanced().use { scenario ->
            for (label in listOf(
                "Typing Works", "Practice Korean typing on an external site",
                "Typing Works — Test", "Take a Korean typing test on an external site"
            )) {
                compose.onNodeWithText(label).performScrollTo().assertIsDisplayed()
            }
            scenario.onActivity { assertNull(shadowOf(it).nextStartedActivity) }
            compose.onNodeWithText("Typing training").performScrollTo().performClick()
            scenario.onActivity {
                assertEquals(TypingTrainingActivity::class.java.name, shadowOf(it).nextStartedActivity.component?.className)
            }
        }
    }

    @Test
    fun eachTapSendsOnlyItsFixedHttpsUri() {
        advanced().use { scenario ->
            for ((label, url) in mapOf(
                "Typing Works" to "https://typing.works/",
                "Typing Works — Test" to "https://test.typing.works/"
            )) {
                compose.onNodeWithText(label).performScrollTo().performClick()
                scenario.onActivity {
                    val intent = requireNotNull(shadowOf(it).nextStartedActivity)
                    assertEquals(Intent.ACTION_VIEW, intent.action)
                    assertEquals(url, intent.dataString)
                    assertNull(intent.extras)
                    assertNull(intent.clipData)
                    assertNull(intent.selector)
                    assertNull(intent.component)
                    assertNull(intent.`package`)
                    assertNull(shadowOf(it).nextStartedActivity)
                }
            }
        }
    }

    @Test
    fun missingHandlerReturnsFailureWithoutRetry() {
        assertLaunchFailure(ActivityNotFoundException())
    }

    @Test
    fun blockedHandlerReturnsFailureWithoutRetry() {
        assertLaunchFailure(SecurityException())
    }

    private fun assertLaunchFailure(error: RuntimeException) {
        var attempts = 0
        val blocked = object : ContextWrapper(context) {
            override fun startActivity(intent: Intent) {
                attempts++
                throw error
            }
        }
        for (site in TypingWorksSite.entries) assertFalse(site.open(blocked))
        assertEquals(2, attempts)
    }

    @Test
    fun searchAndSharedLinksTargetAdvancedWithoutLaunchingSites() {
        val results = SettingLinkRegistry.search(context, "Typing Works")
        assertEquals(ids, results.map { it.id }.toSet())
        for (entry in results) {
            assertEquals(entry, SettingLinkRegistry.visibleTarget(context, entry))
            assertEquals(SettingsDestination.Advanced, entry.route.toSettingsPage().destination)
            val uri = Uri.parse(SettingLinkRegistry.buildLink(entry.id))
            assertEquals(entry.id, SettingLinkRegistry.parseSettingLinkUri(uri))
            val intent = Intent(Intent.ACTION_VIEW, uri).setClass(context, SettingsActivity::class.java)
            assertEquals(SettingsDestination.Advanced, intent.settingsPage().destination)
            ActivityScenario.launch<SettingsActivity>(intent).use { scenario ->
                compose.waitForIdle()
                compose.onNodeWithText(context.getString(entry.titleRes)).assertIsDisplayed()
                scenario.onActivity { assertNull(shadowOf(it).nextStartedActivity) }
            }
        }
    }

    @Test
    fun selectingSearchResultsOnlyStartsInternalSettingsNavigation() {
        SettingsManager.setSettingsFullscreenEnabled(context, true)
        val search = context.getString(R.string.settings_search_hint)
        for (id in ids) {
            val title = context.getString(requireNotNull(SettingLinkRegistry.byId(id)).titleRes)
            val intent = Intent(context, SettingsActivity::class.java)
                .putSettingsPage(SettingsPage(SettingsDestination.AppAppearance))
            ActivityScenario.launch<SettingsActivity>(intent).use { scenario ->
                compose.onNodeWithContentDescription(search).performClick()
                compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))
                    .performTextInput("Typing Works")
                compose.onNode(
                    hasText(title) and hasClickAction() and
                        hasAnyAncestor(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, search))
                ).performClick()
                compose.waitForIdle()
                scenario.onActivity {
                    val started = requireNotNull(shadowOf(it).nextStartedActivity)
                    assertEquals(SettingsActivity::class.java.name, started.component?.className)
                    assertEquals("${rocks.pkb.plektra.BuildConfig.APPLICATION_ID}://setting/$id", started.dataString)
                    assertNull(shadowOf(it).nextStartedActivity)
                }
            }
        }
    }

    @Test
    fun koreanDisplayLanguageLocalizesRowsSearchAndFailure() {
        SettingsManager.setAppLanguageTag(context, "ko")
        val korean = AppLocaleManager.wrapContext(context)
        assertEquals(ids, SettingLinkRegistry.search(korean, "한국어 타자").map { it.id }.toSet())
        assertEquals("링크를 열 수 없습니다. 사용 가능한 브라우저가 있는지 확인하세요.",
            korean.getString(R.string.typing_works_open_failed))
        advanced().use {
            compose.onNodeWithText("외부 사이트에서 한국어 타자 연습하기").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("외부 사이트에서 한국어 타자 테스트하기").performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun siteTapsPreserveInputLanguagesAndLayout() {
        SettingsManager.setCustomInputStyles(context, "ko_KR:korean_dubeolsik")
        SettingsManager.setAdditionalImeSubtypes(context, setOf("de"))
        advanced().use {
            compose.onNodeWithText("Typing Works").performScrollTo().performClick()
            compose.onNodeWithText("Typing Works — Test").performScrollTo().performClick()
        }
        assertEquals("ko_KR:korean_dubeolsik", SettingsManager.getCustomInputStyles(context))
        assertEquals(setOf("de"), SettingsManager.getAdditionalImeSubtypes(context))
    }

    @Test
    fun externalPracticeKeepsTrainingSharingAndOfficialUpdatesDisabled() {
        assertEquals("", BuildConfig.TYPING_TRAINING_UPLOAD_URL)
        assertFalse(TypingTrainingSharing.isConfigured)
        assertFalse(TypingTrainingReminderPolicy.isAvailable())
        assertFalse(BuildConfig.ENABLE_GITHUB_UPDATE_CHECKS)
    }
}
