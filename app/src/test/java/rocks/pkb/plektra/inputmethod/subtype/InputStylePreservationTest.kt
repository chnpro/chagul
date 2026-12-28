package rocks.pkb.plektra.inputmethod.subtype

import android.view.inputmethod.InputMethodManager
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.addCustomInputStyle
import rocks.pkb.plektra.data.layout.JsonLayoutLoader
import rocks.pkb.plektra.data.layout.LayoutFileStore
import rocks.pkb.plektra.loadCustomInputStyles
import rocks.pkb.plektra.removeCustomInputStyle
import rocks.pkb.plektra.updateCustomInputStyle
import rocks.pkb.plektra.updateLocaleLayoutMapping

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ko-rKR")
class InputStylePreservationTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = SettingsManager.getPreferences(context)
    private val dubeolsik = "korean_dubeolsik"
    private val korean = "ko_KR:$dubeolsik"
    private val latin = "ko_KR:qwerty"
    private var styles: String
        get() = SettingsManager.getCustomInputStyles(context)
        set(value) = SettingsManager.setCustomInputStyles(context, value)

    @Before
    fun reset() {
        prefs.edit().clear().commit()
    }

    private fun autoAdd(expected: String = korean) {
        AdditionalSubtypeUtils.autoAddSystemLocalesWithoutDictionary(context)
        assertEquals(expected, styles)
    }

    private fun removeKorean() {
        RuntimeEnvironment.setQualifiers("en-rUS")
        AdditionalSubtypeUtils.removeSystemLocalesWithoutDictionary(context)
    }

    private fun subtypes() = AdditionalSubtypeUtils.createAdditionalSubtypesArray(styles, context.assets, context)
    private fun rows() = loadCustomInputStyles(context).filter { it.locale.startsWith("ko") }

    @Test
    fun autoAddedDubeolsikRemainsIdentifiableAfterReordering() {
        autoAdd()
        styles = "$latin;$korean"
        removeKorean()
        assertEquals(latin, styles)
    }

    @Test
    fun autoAddedQwertyRemainsIdentifiableAfterReordering() {
        updateLocaleLayoutMapping(context, "ko_KR", "qwerty")
        autoAdd(latin)
        styles = "$korean;$latin"
        removeKorean()
        assertEquals(korean, styles)
    }

    @Test
    fun systemRowFollowsTrackedLayoutRatherThanFirstEntry() {
        autoAdd()
        styles = "$latin;$korean"
        assertEquals(dubeolsik, rows().single { it.isSystemLocale }.layout)
    }

    @Test
    fun editedSystemLayoutBecomesUserOwned() {
        autoAdd()
        assertTrue(updateCustomInputStyle(context, rows().single(), "ko_KR", "qwerty", listOf("en")))
        removeKorean()
        assertEquals(latin, styles)
        assertEquals(listOf("en"), SettingsManager.getAdditionalSuggestionLocalesForInputStyle(context, "ko_KR", "qwerty"))
    }

    @Test
    fun editingOnlySuggestionsAlsoRetainsTheStyle() {
        autoAdd()
        assertTrue(updateCustomInputStyle(context, rows().single(), "ko_KR", dubeolsik, listOf("de")))
        removeKorean()
        assertEquals(korean, styles)
    }

    @Test
    fun deleteThenExplicitlyAddSamePairDoesNotRestoreOwnership() {
        autoAdd()
        removeCustomInputStyle(context, "ko_KR", dubeolsik)
        assertTrue(addCustomInputStyle(context, "ko_KR", dubeolsik, emptyList()))
        removeKorean()
        assertEquals(korean, styles)
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun cleanupWithoutHistoryDoesNotWriteAnExplicitDefault() {
        assertFalse(prefs.contains("custom_input_styles"))
        assertFalse(SettingsManager.hasInputStyleHistory(context))
        AdditionalSubtypeUtils.removeSystemLocalesWithoutDictionary(context)
        assertFalse(prefs.contains("custom_input_styles"))
    }

    @Test
    fun stalePairWithoutTargetIsForgottenBeforeManualReAdd() {
        autoAdd()
        prefs.edit().putString("custom_input_styles", latin).commit()
        AdditionalSubtypeUtils.removeSystemLocalesWithoutDictionary(context)
        assertFalse(prefs.contains("auto_added_system_input_styles"))
        assertTrue(addCustomInputStyle(context, "ko_KR", dubeolsik, emptyList()))
        removeKorean()
        assertEquals("$latin;$korean", styles)
    }

    @Test
    @Config(qualifiers = "ja-rJP")
    fun otherSystemLanguageRemovesOnlyItsOwnAutomaticLayout() {
        autoAdd("ja_JP:qwerty")
        styles = "ja_JP:azerty;ja_JP:qwerty;ko:qwerty"
        RuntimeEnvironment.setQualifiers("en-rUS")
        AdditionalSubtypeUtils.removeSystemLocalesWithoutDictionary(context)
        assertEquals("ja_JP:azerty;ko:qwerty", styles)
    }

    @Test
    fun missingTrackedPairDoesNotTransferToRemainingLayout() {
        autoAdd()
        styles = latin
        removeKorean()
        assertEquals(latin, styles)
    }

    @Test
    fun legacyLocaleAloneCannotProveOwnershipEvenOfASingleEntry() {
        styles = latin
        prefs.edit().putStringSet("auto_added_system_locales", setOf("ko_KR")).commit()
        removeKorean()
        assertEquals(latin, styles)
    }

    @Test
    fun changedLocaleSpellingOrExtraDoesNotProveOwnership() {
        autoAdd()
        styles = "ko-KR:$dubeolsik;$korean:personal"
        removeKorean()
        assertEquals("ko-KR:$dubeolsik;$korean:personal", styles)
    }

    @Test
    fun identicalDuplicatePairsAreAmbiguous() {
        autoAdd()
        styles = "$korean;$korean"
        removeKorean()
        assertEquals("$korean;$korean", styles)
    }

    @Test
    fun changingSystemRegionToLanguageOnlyDoesNotRemoveOrDuplicateStyle() {
        autoAdd()
        RuntimeEnvironment.setQualifiers("ko")
        AdditionalSubtypeUtils.removeSystemLocalesWithoutDictionary(context)
        autoAdd()
    }

    @Test
    fun visibleAliasWinsEvenIfHiddenAliasIsFirst() {
        styles = "$latin:regional;ko:qwerty:visible"
        SettingsManager.hideSystemInputStyle(context, "ko-KR", "qwerty")
        assertEquals("ko:qwerty:visible", AdditionalSubtypeUtils.createPrefSubtypes(subtypes()))
        val row = rows().single()
        assertEquals("ko", row.locale)
        assertFalse(row.isHidden)
        assertTrue(SettingsManager.isSystemInputStyleHidden(context, "ko_KR", "qwerty"))
    }

    @Test
    fun activeLegacyIdAndItsExtrasSurviveAnotherAliasComingFirst() {
        styles = "$latin:active"
        val current = subtypes().single()
        shadowOf(context.getSystemService(InputMethodManager::class.java)).setCurrentInputMethodSubtype(current)
        val saved = "ko:qwerty:other;$latin:active"
        styles = saved
        val registered = subtypes().single()
        assertEquals(current.hashCode(), registered.hashCode())
        assertTrue(registered.containsExtraValueKey("active"))
        assertEquals("ko_KR", rows().single().locale)
        assertEquals(saved, styles)
    }

    @Test
    fun editingOneAliasPreservesTheOtherAndItsSuggestions() {
        styles = "$latin:regional;ko:qwerty:language"
        SettingsManager.setAdditionalSuggestionLocalesForInputStyle(context, "ko", "qwerty", listOf("es"))
        val row = rows().single()
        assertTrue(updateCustomInputStyle(context, row, row.locale, dubeolsik, listOf("en")))
        assertEquals("$korean:regional;ko:qwerty:language", styles)
        assertEquals(listOf("es"), SettingsManager.getAdditionalSuggestionLocalesForInputStyle(context, "ko", "qwerty"))
    }

    @Test
    fun removingOneSpellingKeepsOtherRawIdAndSharedSuggestionKey() {
        styles = "$latin:regional;ko-KR:qwerty:other"
        SettingsManager.setAdditionalSuggestionLocalesForInputStyle(context, "ko-KR", "qwerty", listOf("es"))
        removeCustomInputStyle(context, "ko_KR", "qwerty")
        assertEquals("ko-KR:qwerty:other", styles)
        assertEquals(listOf("es"), SettingsManager.getAdditionalSuggestionLocalesForInputStyle(context, "ko-KR", "qwerty"))
    }

    @Test
    fun removingLanguageAliasPreservesSuggestionsUsedByRegionalFallback() {
        styles = "ko:qwerty:language;$latin:regional"
        SettingsManager.setAdditionalSuggestionLocalesForInputStyle(context, "ko", "qwerty", listOf("es"))
        assertEquals(listOf("es"), SettingsManager.getAdditionalSuggestionLocalesForInputStyle(context, "ko_KR", "qwerty"))
        removeCustomInputStyle(context, "ko", "qwerty")
        assertEquals("$latin:regional", styles)
        assertEquals(listOf("es"), SettingsManager.getAdditionalSuggestionLocalesForInputStyle(context, "ko_KR", "qwerty"))
    }

    @Test
    fun lookupOfOldNameBasedLayoutKeepsOriginalFileAndLogicalSelection() {
        val file = File(LayoutFileStore.getLayoutsDirectory(context), "$dubeolsik.json")
        val original = """{"name":"Legacy","mappings":{"KEYCODE_Q":{"lowercase":"x","uppercase":"X"}}}"""
        file.writeText(original)
        styles = korean
        assertEquals("Legacy", LayoutFileStore.displayMetadata(context, dubeolsik)?.name)
        assertEquals(dubeolsik, AdditionalSubtypeUtils.getKeyboardLayoutFromSubtype(subtypes().single()))
        assertEquals("x", JsonLayoutLoader.loadLayout(context.assets, dubeolsik, context)
            ?.get(android.view.KeyEvent.KEYCODE_Q)?.lowercase)
        assertEquals(korean, styles)
        assertTrue(file.exists())
        assertEquals(original, file.readText())
        val selected = LayoutFileStore.getLayoutFile(context, dubeolsik)
        assertEquals(file.name, selected.name)
        assertEquals(file.canonicalFile, selected.canonicalFile)
    }

    @Test
    fun exactUserMappingWinsThenRegionalAliasThenLanguageDefault() {
        val file = File(context.filesDir, "locale_layout_mapping.json")
        file.writeText("""{"ko_KR":"qwerty","ko-KR":"azerty","ko":"qwertz"}""")
        fun lookup(locale: String) = AdditionalSubtypeUtils.getLayoutForLocale(context.assets, locale, context)
        assertEquals("qwerty", lookup("ko_KR"))
        assertEquals("azerty", lookup("ko-KR"))
        assertEquals("qwertz", lookup("ko"))
        assertEquals("qwerty", lookup("ko-Hang-KR"))
        file.writeText("""{"ko-KR":"azerty","ko":"qwertz"}""")
        assertEquals("azerty", lookup("ko_KR"))
        assertEquals("qwertz", lookup("ko-Hang"))
    }
}
