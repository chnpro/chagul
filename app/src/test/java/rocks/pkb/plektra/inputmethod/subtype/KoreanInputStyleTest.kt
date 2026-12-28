package rocks.pkb.plektra.inputmethod.subtype

import java.io.File
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.addCustomInputStyle
import rocks.pkb.plektra.backup.PreferencesBackupHelper
import rocks.pkb.plektra.getAvailableInputStyleLocales
import rocks.pkb.plektra.inputmethod.SubtypeCycler
import rocks.pkb.plektra.inputmethod.subtype.AdditionalSubtypeUtils.languageCode
import rocks.pkb.plektra.loadCustomInputStyles
import rocks.pkb.plektra.removeCustomInputStyle
import rocks.pkb.plektra.updateCustomInputStyle
import rocks.pkb.plektra.updateLocaleLayoutMapping

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-rUS")
class KoreanInputStyleTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val assets get() = context.assets
    private val layout = "korean_dubeolsik"

    @Before
    fun setUp() {
        SettingsManager.getPreferences(context).edit().clear().commit()
    }

    private fun subtypes(styles: String) =
        AdditionalSubtypeUtils.createAdditionalSubtypesArray(styles, assets, context)

    private fun koreanStyles() = loadCustomInputStyles(context).filter { it.locale.startsWith("ko") }

    @Test
    fun pickerOffersKoreanOnceAndResolvesRegionalAndScriptTagsWithoutADictionary() {
        val languages = getAvailableInputStyleLocales(context)
        assertEquals(listOf("ko"), languages.filter { it.substringBefore('-').substringBefore('_') == "ko" })
        listOf("ko", "ko_KR", "ko-KR", "ko-Hang-KR", "ko-Kore-KR").forEach { tag ->
            assertEquals("ko", AdditionalSubtypeUtils.localeFromSubtypeString(tag).language)
            assertEquals(tag, layout, AdditionalSubtypeUtils.getLayoutForLocale(assets, tag, context))
            val subtype = subtypes("$tag:$layout").single()
            assertEquals("ko", subtype.languageCode())
            assertTrue(AdditionalSubtypeUtils.isAdditionalSubtype(subtype))
            assertFalse(subtype.containsExtraValueKey("AsciiCapable"))
            assertEquals(layout, AdditionalSubtypeUtils.resolveInputStyleLayout(assets, context, subtype))
            assertEquals(layout, SubtypeCycler.resolveSubtypeCycleLayout(assets, context, subtype))
        }
    }

    @Test
    fun newLayoutDoesNotEnableKoreanOrChangeOtherDefaults() {
        AdditionalSubtypeUtils.autoAddSystemLocalesWithoutDictionary(context)
        assertEquals("", SettingsManager.getCustomInputStyles(context))
        assertEquals("qwerty", SettingsManager.getKeyboardLayout(context))
        assertEquals(listOf("qwerty"), SettingsManager.getKeyboardLayoutList(context))
        assertTrue(SettingsManager.isKeyboardLayoutAutoByLocale(context))
        assertEquals("qwerty", AdditionalSubtypeUtils.getLayoutForLocale(assets, "en_US", context))
        assertEquals("qwerty", AdditionalSubtypeUtils.getLayoutForLocale(assets, "fr_FR", context))
        assertEquals("qwertz", AdditionalSubtypeUtils.getLayoutForLocale(assets, "de_DE", context))
        assertTrue(subtypes("en_US:qwerty;fr_FR:azerty;de_DE:qwertz").isEmpty())
    }

    @Test
    fun aliasesCoalescePerLayoutAndPreserveLegacyQwertyIdentityAndExtras() {
        val styles = "ko_KR:qwerty:legacyFlag;ko:$layout"
        val registered = subtypes("$styles;ko-KR:$layout;ko-Hang-KR:$layout;ko:qwerty")
        assertEquals(2, registered.size)
        val (legacy, korean) = registered
        assertEquals(styles, AdditionalSubtypeUtils.createPrefSubtypes(registered))
        assertEquals("plektra-subtype-v2|ko_KR|qwerty".hashCode(), legacy.hashCode())
        assertEquals("qwerty", AdditionalSubtypeUtils.resolveInputStyleLayout(assets, context, legacy))
        assertTrue(legacy.containsExtraValueKey("AsciiCapable"))
        assertNotEquals(legacy.hashCode(), korean.hashCode())
        assertNotEquals(legacy.nameResId, korean.nameResId)
        assertNotEquals(subtypes("en_US:$layout").single().hashCode(), korean.hashCode())
        assertEquals(subtypes("ko_KR:$layout").single().hashCode(), korean.hashCode())
        assertTrue(AdditionalSubtypeUtils.matchesLocaleAndKeyboardLayoutSet(korean, "ko-KR", layout))
        assertFalse(AdditionalSubtypeUtils.matchesLocaleAndKeyboardLayoutSet(legacy, "ko-KR", layout))
        assertEquals(registered.toList(), SubtypeCycler.getCycleableSubtypes(context, assets, registered.toList()))
    }

    @Test
    fun displayNameBuilderDistinguishesKoreanLayouts() {
        fun label(id: String) = AdditionalSubtypeUtils.buildSubtypeDisplayName(
            context, assets, Locale.KOREA, "ko-KR", id
        )
        assertEquals("한국어 · 두벌식 (Dubeolsik)", label(layout))
        assertEquals("한국어 · QWERTY", label("qwerty"))
    }

    @Test
    @Config(qualifiers = "ko-rKR")
    fun koreanSystemLocaleDoesNotReplaceOrDuplicateSavedQwerty() {
        listOf("ko", "ko_KR", "ko-KR").forEach { locale ->
            val saved = "$locale:qwerty"
            SettingsManager.setCustomInputStyles(context, saved)
            AdditionalSubtypeUtils.autoAddSystemLocalesWithoutDictionary(context)
            assertEquals(saved, SettingsManager.getCustomInputStyles(context))
            val style = koreanStyles().single()
            assertTrue(style.isSystemLocale)
            assertEquals(locale, style.locale)
            assertEquals("qwerty", style.layout)
        }
    }

    @Test
    @Config(qualifiers = "ko-rKR")
    fun koreanSystemDefaultIsAddedOnceAndCleanupPreservesAnExplicitSecondStyle() {
        repeat(2) { AdditionalSubtypeUtils.autoAddSystemLocalesWithoutDictionary(context) }
        assertEquals("ko_KR:$layout", SettingsManager.getCustomInputStyles(context))
        assertEquals(layout, koreanStyles().single().layout)
        SettingsManager.setCustomInputStyles(context, "ko_KR:$layout;ko_KR:qwerty")
        RuntimeEnvironment.setQualifiers("en-rUS")
        AdditionalSubtypeUtils.removeSystemLocalesWithoutDictionary(context)
        assertEquals("ko_KR:qwerty", SettingsManager.getCustomInputStyles(context))
    }

    @Test
    fun customStyleCanBeAddedAndRemovedWithoutAffectingLegacyOrSimilarlyNamedLayouts() {
        val original = "ko_KR:qwerty;ko:${layout}_custom;de:qwertz"
        SettingsManager.setCustomInputStyles(context, original)
        assertTrue(addCustomInputStyle(context, "ko", layout, emptyList()))
        assertFalse(addCustomInputStyle(context, "ko_KR", layout, emptyList()))
        assertFalse(addCustomInputStyle(context, "ko", "qwerty", emptyList()))
        assertEquals(3, koreanStyles().size)
        removeCustomInputStyle(context, "ko", layout)
        assertEquals(original, SettingsManager.getCustomInputStyles(context))
    }

    @Test
    @Config(qualifiers = "ko-rKR")
    fun editingSystemQwertyUpdatesTheRegisteredPairAndKeepsExtraFields() {
        SettingsManager.setCustomInputStyles(context, "ko_KR:qwerty:legacyFlag;ko:qwerty_custom")
        val system = koreanStyles().single { it.isSystemLocale }
        assertTrue(updateCustomInputStyle(context, system, system.locale, layout, emptyList()))
        val saved = SettingsManager.getCustomInputStyles(context)
        assertEquals("ko_KR:$layout:legacyFlag;ko:qwerty_custom", saved)
        assertEquals(layout, AdditionalSubtypeUtils.getLayoutForLocale(assets, "ko-KR", context))
        assertEquals(layout, AdditionalSubtypeUtils.getKeyboardLayoutFromSubtype(subtypes(saved).single()))
    }

    @Test
    fun customMappingAndManualSelectionRetainTheirExistingPrecedence() {
        updateLocaleLayoutMapping(context, "ko", "qwertz")
        updateLocaleLayoutMapping(context, "fr_FR", "azerty")
        assertEquals("qwertz", AdditionalSubtypeUtils.getLayoutForLocale(assets, "ko_KR", context))
        updateLocaleLayoutMapping(context, "ko_KR", "qwerty")
        assertEquals("qwerty", AdditionalSubtypeUtils.getLayoutForLocale(assets, "ko_KR", context))
        assertEquals("qwerty", AdditionalSubtypeUtils.getLayoutForLocale(assets, "ko-KR", context))
        val korean = subtypes("ko_KR:$layout").single()
        assertEquals(layout, AdditionalSubtypeUtils.resolveActiveLayout(assets, context, korean))
        SettingsManager.setKeyboardLayout(context, "azerty")
        SettingsManager.setKeyboardLayoutAutoByLocale(context, false)
        assertEquals("azerty", AdditionalSubtypeUtils.resolveActiveLayout(assets, context, korean))
        assertEquals(layout, AdditionalSubtypeUtils.resolveInputStyleLayout(assets, context, korean))
        assertEquals("azerty", SettingsManager.getKeyboardLayout(context))
    }

    @Test
    fun backupRestoresLayoutOrderAndStylesWithIndependentVisibility() {
        val styles = "ko_KR:qwerty;ko:$layout"
        val order = listOf("qwerty", layout, "azerty")
        SettingsManager.setCustomInputStyles(context, styles)
        SettingsManager.setKeyboardLayoutList(context, order)
        SettingsManager.setKeyboardLayout(context, layout)
        SettingsManager.hideSystemInputStyle(context, "ko_KR", "qwerty")
        val directory = File(context.cacheDir, "korean-style-backup").apply { mkdirs() }
        PreferencesBackupHelper.dumpSharedPreferences(context, directory)
        val backup = PreferencesBackupHelper.readPreferencesFromBackup(directory)
        SettingsManager.getPreferences(context).edit().clear().commit()
        PreferencesBackupHelper.restorePreferences(context, backup)
        assertEquals(layout, SettingsManager.getKeyboardLayout(context))
        assertEquals(order, SettingsManager.getKeyboardLayoutList(context))
        assertTrue(SettingsManager.isSystemInputStyleHidden(context, "ko-KR", "qwerty"))
        val restored = SettingsManager.getCustomInputStyles(context)
        assertEquals(styles, restored)
        assertEquals(layout, AdditionalSubtypeUtils.getKeyboardLayoutFromSubtype(subtypes(restored).single()))
        SettingsManager.showSystemInputStyle(context, "ko-KR", "qwerty")
        assertEquals(2, subtypes(restored).size)
    }
}
