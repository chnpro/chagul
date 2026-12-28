package rocks.pkb.plektra.inputmethod.subtype

import android.view.inputmethod.InputMethodSubtype
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.data.layout.LayoutFileStore
import rocks.pkb.plektra.inputmethod.SubtypeCycler

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-rUS")
class InputStylePairResolverTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val resolver by lazy { InputStylePairResolver(app) }
    private val dubeol = LayoutFileStore.DUBEOLSIK
    private val en = base("en_US")
    private val de = base("de_DE")
    private lateinit var ko: InputMethodSubtype

    private fun base(locale: String, id: Int = 0) = InputMethodSubtype.InputMethodSubtypeBuilder()
        .setSubtypeMode("keyboard").setSubtypeLocale(locale).setSubtypeId(id).build()

    private fun extra(raw: String) =
        AdditionalSubtypeUtils.createAdditionalSubtypesArray(raw, app.assets, app).single()

    @Before fun prepare() {
        SettingsManager.getPreferences(app).edit().clear().commit()
        SettingsManager.setCustomInputStyles(app, "ko:$dubeol")
        ko = extra("ko:$dubeol")
    }

    @Test fun exactActivePairTogglesAndThirdStyleGoesToFirst() {
        val active = resolver.resolve("ime", listOf(en, de, ko))
        val a = requireNotNull(active.identify(ko))
        val b = requireNotNull(active.identify(en))
        val c = requireNotNull(active.identify(de))
        assertEquals("en-US" to "qwerty", b.logicalKey)
        assertEquals("ko" to dubeol, a.logicalKey)
        val pair = StylePair(a, b)
        assertEquals(b, pair.target(a, active.styles.keys))
        assertEquals(a, pair.target(b, active.styles.keys))
        assertEquals(a, pair.target(c, active.styles.keys))
        assertNull(pair.target(c, listOf(a, b)))
        assertFalse(StylePair(a, a.copy(bundled = false)).complete)
    }

    @Test fun localeKeepsScriptsAndRegionsExceptExistingKoreanAliases() {
        assertEquals("ko", StyleId.tag("ko_Hang_KR"))
        assertEquals("zh-Hant-TW", StyleId.tag("zh_Hant_TW"))
        assertNotEquals(StyleId.tag("en_US"), StyleId.tag("en_GB"))
        assertNull(StyleId.tag("bad tag"))
        assertNull(StyleId.tag(""))
    }

    @Test fun anotherKoreanLayoutDoesNotReplaceHiddenOrRemovedStyle() {
        SettingsManager.setCustomInputStyles(app, "ko_KR:qwerty;ko:$dubeol")
        val qwerty = extra("ko_KR:qwerty")
        val all = listOf(en, qwerty, ko)
        val before = resolver.resolve("ime", all)
        val pair = StylePair(before.identify(qwerty), before.identify(ko))
        assertTrue(pair.validIn(before.styles.keys))
        SettingsManager.hideSystemInputStyle(app, "ko_KR", "qwerty")
        val hidden = resolver.resolve("ime", all)
        assertNull(hidden.identify(qwerty))
        assertNotNull(hidden.identify(ko))
        assertFalse(pair.validIn(hidden.styles.keys))
        SettingsManager.showSystemInputStyle(app, "ko_KR", "qwerty")
        SettingsManager.setCustomInputStyles(app, "ko:$dubeol")
        assertNull(resolver.resolve("ime", all).identify(qwerty))
    }

    @Test fun inactiveStyleAndUnrecognizedCurrentNeverBecomeThirdStyle() {
        val before = resolver.resolve("ime", listOf(en, ko, de))
        val pair = StylePair(before.identify(ko), before.identify(en))
        val after = resolver.resolve("ime", listOf(en, de))
        assertFalse(pair.validIn(after.styles.keys))
        assertNull(after.identify(null))
        assertNull(after.identify(ko))
        assertNull(after.identify(base("fr_FR", en.hashCode())))
    }

    @Test fun collisionsAndLogicalDuplicatesAreNotResolvedByOrder() {
        val en1 = base("en_US", 77)
        val en2 = base("en_US", 88)
        for (enabled in listOf(listOf(en1, en2), listOf(en2, en1), listOf(en1, base("de_DE", 77)))) {
            assertTrue(resolver.resolve("ime", enabled).styles.isEmpty())
        }
        assertTrue(resolver.resolve("ime", listOf(en1), setOf(77)).styles.isEmpty())
    }

    @Test fun customShadowOfBundledIdRequiresAnExplicitNewSelection() {
        val active = listOf(ko, en)
        val before = resolver.resolve("ime", active)
        val pair = StylePair(before.identify(ko), before.identify(en))
        val json = """{"mappings":{"KEYCODE_R":{"lowercase":"a","uppercase":"A"}}}"""
        assertTrue(LayoutFileStore.saveLayoutFromJson(app, dubeol, json) is LayoutFileStore.LayoutImportResult.Success)
        try {
            val changed = resolver.resolve("ime", active)
            assertFalse(pair.validIn(changed.styles.keys))
            assertFalse(requireNotNull(changed.identify(ko)).bundled)
        } finally {
            LayoutFileStore.deleteLayout(app, dubeol)
        }
        assertTrue(pair.validIn(resolver.resolve("ime", active).styles.keys))
    }

    @Test fun realCustomLayoutCanBeSelectedUntilItsFileDisappears() {
        val custom = "w09_custom"
        val json = """{"mappings":{"KEYCODE_R":{"lowercase":"x","uppercase":"X"}}}"""
        assertTrue(LayoutFileStore.saveLayoutFromJson(app, custom, json) is LayoutFileStore.LayoutImportResult.Success)
        val subtype: InputMethodSubtype
        try {
            SettingsManager.setCustomInputStyles(app, "ko:$dubeol;ko:$custom")
            subtype = extra("ko:$custom")
            val active = resolver.resolve("ime", listOf(ko, subtype))
            val id = requireNotNull(active.identify(subtype))
            assertTrue(id.additional)
            assertFalse(id.bundled)
            assertTrue(StylePair(active.identify(ko), id).validIn(active.styles.keys))
        } finally {
            LayoutFileStore.deleteLayout(app, custom)
        }
        assertNull(resolver.resolve("ime", listOf(ko, subtype)).identify(subtype))
    }

    @Test fun pairingNeverChangesTheCyclerOrderOrRegistrationPreferences() {
        val before = SettingsManager.getCustomInputStyles(app)
        val list = listOf(de, ko, en)
        val active = resolver.resolve("ime", list)
        assertEquals(active.identify(ko), StylePair(active.identify(ko), active.identify(en))
            .target(requireNotNull(active.identify(de)), active.styles.keys))
        assertEquals(list, SubtypeCycler.getCycleableSubtypes(app, app.assets, list))
        assertEquals(before, SettingsManager.getCustomInputStyles(app))
    }
}
