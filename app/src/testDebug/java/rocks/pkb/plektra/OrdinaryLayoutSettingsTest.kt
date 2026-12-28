package rocks.pkb.plektra

import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.view.descendants
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import rocks.pkb.plektra.data.layout.LayoutFileStore
import rocks.pkb.plektra.data.layout.LayoutMapping
import rocks.pkb.plektra.inputmethod.OrdinaryChoice
import rocks.pkb.plektra.inputmethod.subtype.AdditionalSubtypeUtils

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ko-rKR-w360dp-h520dp-xhdpi")
class OrdinaryLayoutSettingsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val app get() = compose.activity
    private fun button(id: Int) = compose.onNodeWithText(app.getString(id))
    private fun open() {
        button(R.string.ordinary_title).assertHasClickAction().performClick()
    }
    private fun mount() {
        SettingsManager.setKeyboardLayoutAutoByLocale(app, false)
        SettingsManager.setKeyboardLayout(app, "qwerty")
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, 1.5f)) {
                LanguageLayoutModeCard()
            }
        }
    }

    @Test fun oldOffPreviewAndCancellationDoNotChangePreferences() {
        Settings.Secure.putString(app.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD, ImeIdentity.imeId)
        val subtype = AdditionalSubtypeUtils.createAdditionalSubtypesArray(
            "ko:korean_dubeolsik", app.assets, app).single()
        shadowOf(app.getSystemService(InputMethodManager::class.java)).setCurrentInputMethodSubtype(subtype)
        SettingsManager.setKeyboardLayoutAutoByLocale(app, false)
        SettingsManager.setKeyboardLayout(app, "qwerty")
        val before = SettingsManager.getPreferences(app).all.toMap()
        mount()
        val preview = ordinaryPreview(app, null)
        assertTrue(preview.contains("KO") && preview.contains("QWERTY"))
        assertTrue(preview.contains("물리 키보드") && preview.contains("화면 키보드"))
        open()
        button(R.string.ordinary_fix).performScrollTo().performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("korean_dubeolsik", substring = true))
        compose.onNodeWithText("korean_dubeolsik", substring = true).performClick()
        button(R.string.ordinary_jamo).performScrollTo().assertIsDisplayed()
        button(android.R.string.cancel).assertIsDisplayed().performClick()
        open()
        button(android.R.string.cancel).performClick()
        compose.runOnIdle { assertEquals(before, SettingsManager.getPreferences(app).all) }
    }

    @Test fun confirmationAndReselectionDoNotRewritePreviousSettings() {
        mount()
        open()
        button(R.string.ordinary_fix).performScrollTo().performClick()
        val target = hasText("QWERTY · qwerty")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(target)
        compose.onNode(target).performClick()
        button(R.string.ordinary_latin).performScrollTo().assertIsDisplayed()
        assertNull(OrdinaryChoice.read(app))
        button(android.R.string.ok).performClick()
        compose.runOnIdle { assertEquals(OrdinaryChoice.Fixed("qwerty", true), OrdinaryChoice.read(app)) }
        open()
        button(R.string.ordinary_follow).performScrollTo().performClick()
        button(android.R.string.ok).performClick()
        compose.runOnIdle {
            assertEquals(OrdinaryChoice.Follow, OrdinaryChoice.read(app))
            assertFalse(SettingsManager.isKeyboardLayoutAutoByLocale(app))
            assertEquals("qwerty", SettingsManager.getKeyboardLayout(app))
        }
        open()
        button(R.string.ordinary_previous).performScrollTo().performClick()
        button(android.R.string.ok).performClick()
        compose.runOnIdle { assertNull(OrdinaryChoice.read(app)) }
    }

    @Test fun oldAndNewSearchTermsLeadToTheSameRowWithUnknownLanguage() {
        assertEquals(app.getString(R.string.ordinary_unknown), ordinaryPreview(app, null))
        for (term in listOf("자동 배열 매핑", "일반 입력 배열", "배열 고정", "언어별 사용", "per-app")) {
            val row = SettingLinkRegistry.search(app, term).single { it.id == SettingLinkIds.CUSTOM_INPUT_STYLES_LAYOUT_MODE }
            assertEquals(SettingsDestination.CustomInputStyles, row.route.destination)
            assertEquals(R.string.ordinary_title, row.titleRes)
        }
    }

    @Test fun fullAndPartialRemainDistinctWhenAnOldPairHasNoLayoutChoice() {
        val results = mutableListOf<Boolean>()
        compose.setContent { RestoreScopeDialog(true, {}, results::add, missingChoice = true) }
        button(R.string.ordinary_restore_full).assertIsDisplayed().assertHasClickAction()
        button(R.string.ordinary_restore_partial).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf(false), results) }
    }

    private val mapping get() = File(app.filesDir, "locale_layout_mapping.json")
    private val germanFlag = "legacy_german_qwertz_default_migrated"
    private val oldGerman = "german_multitap_qwertz"

    private fun editStyle(tag: String, layout: String, layoutName: String, buttonId: Int) {
        // Verify the original identity independently of the localized text used to click the row.
        val language = java.util.Locale.forLanguageTag(tag.replace('_', '-'))
            .getDisplayName(app.resources.configuration.locales[0])
        val title = "$language · $layoutName"
        compose.runOnIdle {
            val style = loadCustomInputStyles(app).single { it.locale == tag && it.layout == layout }
            assertEquals(title, style.displayName)
        }
        val row = hasText(title)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(row)
        // As in SuggestionSettingsLayoutTest, a focused dialog can keep Espresso busy.
        fun settle() = repeat(22) {
            compose.mainClock.advanceTimeByFrame()
            shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        compose.mainClock.autoAdvance = false
        try {
            compose.onNode(row).performClick()
            settle()
            val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
            val decor = requireNotNull(dialog.window).decorView as android.view.ViewGroup
            val root = decor.descendants.filterIsInstance<RootForTest>().single()
            fun nodes(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::nodes)
            var node = nodes(root.semanticsOwner.unmergedRootSemanticsNode).single { n ->
                n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == app.getString(buttonId) } == true
            }
            while (!node.config.contains(SemanticsActions.OnClick)) node = requireNotNull(node.parent)
            assertTrue(node.config[SemanticsActions.OnClick].action!!.invoke())
            settle()
            assertFalse(dialog.isShowing)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h850dp-xhdpi")
    fun unchangedGermanSystemStyleMigratesOnlyOnSaveAndStaysMigrated() {
        val prefs = SettingsManager.getPreferences(app)
        SettingsManager.setCustomInputStyles(app, "es_ES:azerty")
        SettingsManager.setAdditionalSuggestionLocalesForInputStyle(app, "de_DE", oldGerman, listOf("en-US"))
        val pin = OrdinaryChoice.Fixed("qwerty", true)
        assertTrue(OrdinaryChoice.save(app, pin))
        val original = JSONObject().put("de", oldGerman).put("de_DE", oldGerman)
            .put("de_AT", "qwertz").put("de_CH", "mine").put("de_LU", oldGerman)
            .put("fr", "azerty").put("de_BE", oldGerman).toString()
        mapping.writeText(original)
        val modified = java.nio.file.Files.getLastModifiedTime(mapping.toPath())
        fun untouched() = compose.runOnIdle {
            assertEquals(original, mapping.readText())
            assertEquals(modified, java.nio.file.Files.getLastModifiedTime(mapping.toPath()))
            assertFalse(prefs.contains(germanFlag))
        }
        compose.setContent { CustomInputStylesScreen(onBack = {}) }
        untouched()
        editStyle("de_DE", oldGerman, "QWERTZ Multi-Tap", R.string.custom_input_styles_cancel)
        untouched()
        editStyle("es_ES", "azerty", "AZERTY", R.string.custom_input_styles_save)
        untouched()
        repeat(2) { attempt ->
            editStyle(
                "de_DE",
                if (attempt == 0) oldGerman else "qwertz",
                if (attempt == 0) "QWERTZ Multi-Tap" else "QWERTZ | Deutsch",
                R.string.custom_input_styles_save
            )
            compose.runOnIdle {
                val saved = JSONObject(mapping.readText())
                assertTrue(prefs.getBoolean(germanFlag, false))
                for (locale in listOf("de_DE", "de", "de_LU", "de_AT")) {
                    assertEquals(locale, "qwertz", saved.getString(locale))
                }
                assertEquals("mine", saved.getString("de_CH"))
                assertEquals("azerty", saved.getString("fr"))
                assertEquals(oldGerman, saved.getString("de_BE"))
                assertEquals(pin, OrdinaryChoice.read(app))
                assertEquals(listOf("en-US"),
                    SettingsManager.getAdditionalSuggestionLocalesForInputStyle(app, "de_DE", "qwertz"))
                assertEquals("qwertz", loadCustomInputStyles(app).single { it.locale == "de_DE" }.layout)
            }
        }
    }

    @Test fun germanMigrationHonorsAnExplicitChangeAndNeverReinterpretsCompletedData() {
        mapping.writeText(JSONObject().put("de_DE", "qwertz").put("de_AT", oldGerman).toString())
        assertEquals(oldGerman, updateLocaleLayoutMapping(app, "de_DE", oldGerman, previousSystemLayout = "qwertz"))
        val prefs = SettingsManager.getPreferences(app)
        assertTrue(prefs.getBoolean(germanFlag, false))
        assertEquals("qwertz", JSONObject(mapping.readText()).getString("de_AT"))
        // The same state can also be present after a buggy old save. Its origin is unknowable.
        assertEquals(oldGerman, updateLocaleLayoutMapping(app, "de_DE", oldGerman, previousSystemLayout = oldGerman))
        assertEquals(oldGerman, JSONObject(mapping.readText()).getString("de_DE"))
        assertEquals("azerty", updateLocaleLayoutMapping(app, "de_DE", "azerty", previousSystemLayout = oldGerman))
        assertEquals("azerty", JSONObject(mapping.readText()).getString("de_DE"))
    }

    @Test fun germanSystemSaveKeepsAShadowingUserLayout() {
        assertTrue(LayoutFileStore.saveLayout(app, oldGerman,
            mapOf(android.view.KeyEvent.KEYCODE_Z to LayoutMapping("x", "X"))))
        mapping.writeText(JSONObject().put("de_DE", oldGerman).toString())
        assertEquals(oldGerman, updateLocaleLayoutMapping(app, "de_DE", oldGerman, previousSystemLayout = oldGerman))
        assertEquals(oldGerman, JSONObject(mapping.readText()).getString("de_DE"))
        assertEquals(OrdinaryChoice.Fixed(oldGerman, false), OrdinaryChoice.pin(app, oldGerman))
        assertFalse(SettingsManager.getPreferences(app).contains(germanFlag))
    }

    @Test fun failedGermanMappingWriteDoesNotPublishMigrationOrLoseOriginal() {
        val original = JSONObject().put("de_DE", oldGerman).toString()
        mapping.writeText(original)
        // A regular file in place of the atomic writer's staging directory forces a real I/O failure.
        val staging = File(app.filesDir, "settings-staging")
        val saved = File(app.filesDir, "saved-staging")
        if (staging.exists()) assertTrue(staging.renameTo(saved))
        try {
            assertTrue(staging.createNewFile())
            assertNull(updateLocaleLayoutMapping(app, "de_DE", oldGerman, previousSystemLayout = oldGerman))
            assertFalse(SettingsManager.getPreferences(app).contains(germanFlag))
            assertEquals(original, mapping.readText())
        } finally {
            assertTrue(staging.delete())
            if (saved.exists()) assertTrue(saved.renameTo(staging))
        }
        assertEquals("qwertz", updateLocaleLayoutMapping(app, "de_DE", oldGerman, previousSystemLayout = oldGerman))
        assertTrue(SettingsManager.getPreferences(app).getBoolean(germanFlag, false))
    }
}
