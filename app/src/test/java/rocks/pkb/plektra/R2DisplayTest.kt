package rocks.pkb.plektra

import android.content.ContextWrapper
import java.io.File
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.clipboard.ClipboardRetention
import rocks.pkb.plektra.data.layout.LayoutFileStore

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-rUS")
class R2DisplayTest {
    @get:Rule val folder = TemporaryFolder()
    private val app get() = RuntimeEnvironment.getApplication()
    private val ko by lazy { AppLocaleManager.wrapContext(app, "ko") }
    private val en by lazy { AppLocaleManager.wrapContext(app, "en") }
    private val local by lazy {
        object : ContextWrapper(ko) {
            override fun getFilesDir(): File = folder.root
        }
    }

    @Before fun clearSettings() {
        SettingsManager.getPreferences(app).edit().clear().commit()
    }

    @Test fun displayLanguageDoesNotRewriteSavedStylesOrTheirOrder() {
        val stored = "ko:korean_dubeolsik;ko:qwerty"
        SettingsManager.setCustomInputStyles(app, stored)
        val first = loadCustomInputStyles(ko)
        val other = loadCustomInputStyles(en)
        assertEquals(listOf("한국어 · 두벌식", "한국어 · QWERTY"), first.filter { it.locale == "ko" }.map { it.displayName })
        assertTrue(first.any { it.isSystemLocale && it.displayName == "영어(미국) · QWERTY" })
        assertEquals("Korean · Dubeolsik", other.first { it.locale == "ko" }.displayName)
        assertEquals(first.map { it.locale to it.layout }, other.map { it.locale to it.layout })
        assertEquals(first, loadCustomInputStyles(ko))
        assertEquals(stored, SettingsManager.getCustomInputStyles(app))
    }

    @Test fun confirmationUsesTheLocalizedLayoutButKeepsAnOverride() {
        assertEquals("한국어 · 두벌식을 추가했습니다.", styleSavedMessage(ko, "ko", "korean_dubeolsik", false))
        assertEquals("Added Korean · Dubeolsik.", styleSavedMessage(en, "ko", "korean_dubeolsik", false))
        layout("korean_dubeolsik", "Custom")
        assertTrue("한국어 · Custom" in styleSavedMessage(local, "ko", "korean_dubeolsik", false))
        assertTrue("한국어 · Custom" in styleSavedMessage(local, "ko", "korean_dubeolsik", true))
    }

    @Test fun regionsScriptsAliasesAndUnrecognizedIdsStayDistinct() {
        val tags = listOf("en_US", "en-US", "en-GB", "zh-Hant-TW", "zh-Hans-TW")
        val names = styleLanguageNames(ko, tags)
        assertEquals(tags, names.keys.toList())
        assertEquals(tags.size, names.values.toSet().size)
        assertEquals("한국어", styleLanguageName(ko, "ko"))
        assertEquals("bad__tag", styleLanguageName(ko, "bad__tag"))
        assertEquals("zz_ZZ", styleLanguageName(en, "zz_ZZ"))
        assertEquals("unknown_id", styleLayoutName(ko, "unknown_id"))
    }

    private fun layout(id: String, name: String): File {
        val file = if (id == LayoutFileStore.DUBEOLSIK) File(LayoutFileStore.getLayoutsDirectory(local), "$id.json")
            else LayoutFileStore.getLayoutFile(local, id)
        file.writeText("""{"name":"$name","description":"local","mappings":{"KEYCODE_Q":{"lowercase":"x","uppercase":"X"}}}""")
        return file
    }

    @Test fun validLocalOverrideIsRespectedWithoutChangingTheFile() {
        val f = layout("korean_dubeolsik", "내_두벌")
        val before = f.readText()
        assertEquals("내_두벌", styleLayoutName(local, "korean_dubeolsik"))
        assertEquals(before, f.readText())
    }

    @Test fun identicalUserLabelsDoNotMergeOrChangeTheRemovalTarget() {
        for (id in listOf("my_a", "my_b")) layout(id, "내_배열")
        SettingsManager.setCustomInputStyles(local, "ko:my_a;ko:my_b")
        val rows = loadCustomInputStyles(local).filter { it.locale == "ko" }
        assertEquals(listOf("my_a", "my_b"), rows.map { it.layout })
        assertTrue(rows.all { "내_배열" in it.displayName })
        assertEquals(2, rows.map { it.displayName }.toSet().size)
        removeCustomInputStyle(local, rows.last().locale, rows.last().layout)
        assertEquals("ko:my_a", SettingsManager.getCustomInputStyles(local))
    }

    @Test fun catalogIsLocalAndMatchesTheRepositoryByLanguage() {
        val d = StyleDictionaries.read(local)
        assertEquals(StyleDictionaryStatus.UNLISTED, d.status("ko_KR"))
        assertEquals(StyleDictionaryStatus.LISTED, d.status("en-GB"))
        assertTrue("ko" in getAvailableInputStyleLocales(local, d))
        assertTrue("사전 관리" in d.status("en-US").notice(ko, "en-US", true)!!)
    }

    @Test fun filePresenceInvalidInputAndLegacyAreSeparateFromCatalogAvailability() {
        val dir = File(local.filesDir, "dictionaries_serialized").apply { mkdirs() }
        val pending = File(dir, "ko_base.dict").apply { writeText("pending") }
        assertEquals(StyleDictionaryStatus.UNKNOWN, StyleDictionaries.read(local).status("ko"))
        val file = File(File(dir, "custom").apply { mkdirs() }, pending.name)
        file.writeBytes(byteArrayOf())
        assertEquals(StyleDictionaryStatus.INVALID, StyleDictionaries.read(local).status("ko"))
        val available = StyleDictionaries(null, setOf("ko_base.dict"), mapOf("en_base.dict" to true), null)
        for (tag in listOf("ko-Hang-KR", "en_US")) {
            assertEquals(StyleDictionaryStatus.PRESENT, available.status(tag))
            assertNull(available.status(tag).notice(ko, tag, true))
        }
    }

    @Test fun unreadableSourcesAndInvalidFilesDoNotPromiseAvailability() {
        val missing = StyleDictionaries(null, emptySet(), emptyMap(), emptySet())
        val unreadable = StyleDictionaries(emptyMap(), null, emptyMap(), emptySet())
        for (snapshot in listOf(missing, unreadable)) {
            assertEquals(StyleDictionaryStatus.UNKNOWN, snapshot.status("ko"))
            assertTrue("확인할 수 없습니다" in snapshot.status("ko").notice(ko, "ko", true)!!)
        }
        assertTrue("Cannot read" in StyleDictionaryStatus.INVALID.notice(en, "ko", false)!!)
    }

    @Test fun koreanGuidanceDependsOnInputLanguageAndUsesTheDisplayLocale() {
        val state = StyleDictionaryStatus.UNLISTED
        assertEquals("한글 입력 가능 · 기본 사전 미설치", state.notice(ko, "ko", false))
        assertTrue("개인 사전" in state.notice(ko, "ko_KR", true)!!)
        assertTrue("type in Korean" in state.notice(en, "ko", true)!!)
        for (other in listOf("fr", "en_US", "ug")) {
            for (detailed in listOf(true, false)) {
                assertFalse("한글" in state.notice(ko, other, detailed)!!)
                assertFalse("Korean" in state.notice(en, other, detailed)!!)
            }
        }
    }

    @Test fun defaultsAndStoredValuesAreReportedWithoutChangingSettings() {
        assertEquals("일반 항목은 24시간 보관합니다. 민감 표시 항목은 저장하지 않습니다.",
            ClipboardRetention.fromSettings(ko).notice(ko.resources).substringAfterLast("\n"))
        SettingsManager.setClipboardRetentionTime(ko, 90L)
        SettingsManager.setSensitiveClipboardRetentionTime(ko, 60L)
        val current = ClipboardRetention.fromSettings(ko)
        assertEquals("일반 항목은 90분 보관합니다. 민감 표시 항목은 1시간 보관합니다.",
            current.notice(ko.resources).substringAfterLast("\n"))
        assertEquals(current, ClipboardRetention.fromSettings(en))
    }

    @Test fun exactDurationUnitsNeverRoundAndKeepEnglishPluralForms() {
        val cases = mapOf(1L to "1 minute", 30L to "30 minutes", 60L to "1 hour", 90L to "90 minutes",
            120L to "2 hours", 1440L to "24 hours", 1441L to "1441 minutes")
        for ((value, text) in cases) {
            val notice = ClipboardRetention(value, value.coerceAtMost(120)).notice(en.resources).substringAfterLast("\n")
            assertTrue(notice, notice.startsWith("Unpinned items are kept for $text."))
            if (value <= 120) assertTrue(notice, notice.endsWith("sensitive are kept for $text."))
        }
    }

    @Test fun zeroMeansDifferentThingsForNormalAndSensitiveItems() {
        val retention = ClipboardRetention(0L, 0L)
        assertEquals("일반 항목은 삭제할 때까지 보관합니다. 민감 표시 항목은 저장하지 않습니다.",
            retention.notice(ko.resources).substringAfterLast("\n"))
        assertEquals("Unpinned items are kept until deleted. Items marked sensitive are not saved.",
            retention.notice(en.resources).substringAfterLast("\n"))
    }
}
