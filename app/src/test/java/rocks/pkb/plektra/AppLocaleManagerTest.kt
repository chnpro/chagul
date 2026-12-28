package rocks.pkb.plektra

import android.content.res.Configuration
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-rUS")
class AppLocaleManagerTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val prefs get() = SettingsManager.getPreferences(app)

    @Before fun clearSettings() {
        prefs.edit().clear().commit()
    }

    @Test fun existingPickerOrderAndNativeLabelsArePreserved() {
        assertEquals(listOf(null, "en", "it", "de", "es", "pl", "ru", "uk", "vi", "hy", "ko"),
            AppLocaleManager.choices)
        assertEquals("한국어" to "Korean", appLanguageChoiceLabels(app, "ko", Locale.ENGLISH))
        assertEquals("한국어" to null, appLanguageChoiceLabels(app, "ko", Locale.KOREAN))
        assertFalse(prefs.contains(SettingsManager.KEY_APP_LANGUAGE_TAG))
    }

    @Test fun defaultFollowsBaseAndExplicitLanguageOnlyOverridesUiResources() {
        val base = app.createConfigurationContext(Configuration(app.resources.configuration).apply {
            setLocale(Locale.KOREA)
        })
        val systemLocales = app.resources.configuration.locales
        val processLocale = Locale.getDefault()
        assertSame(base, AppLocaleManager.wrapContext(base))
        assertEquals("앱 표시 언어", base.getString(R.string.app_language_title))
        assertEquals("시스템 기본값", currentAppLanguageLabel(base))

        SettingsManager.setAppLanguageTag(app, "ko")
        val korean = AppLocaleManager.wrapContext(app)
        assertEquals("한국어", currentAppLanguageLabel(korean))
        assertEquals("시스템 기본값 (English)",
            korean.getString(R.string.app_language_system_default_with_detected, "English"))
        assertEquals("쌍 자·모음 더블탭 입력", korean.getString(R.string.hangul_double_tap_title))
        assertEquals("입력 언어 EN, 키보드 배열 QWERTY",
            korean.getString(R.string.status_bar_button_language_state_description, "EN", "QWERTY"))
        assertTrue(SettingLinkRegistry.search(korean, "한국어").any { it.id == SettingLinkIds.MAIN_APP_LANGUAGE })
        assertEquals("ko", prefs.getString("app_language_tag", null))
        assertEquals("앱 표시 언어", AppLocaleManager.wrapContext(app).getString(R.string.app_language_title))

        SettingsManager.setAppLanguageTag(app, "en")
        val english = AppLocaleManager.wrapContext(base)
        assertEquals("App language", english.getString(R.string.app_language_title))
        assertEquals("Double-tap Korean keys", english.getString(R.string.hangul_double_tap_title))
        SettingsManager.setAppLanguageTag(app, null)
        assertFalse(prefs.contains(SettingsManager.KEY_APP_LANGUAGE_TAG))
        assertSame(base, AppLocaleManager.wrapContext(base))
        assertEquals(systemLocales, app.resources.configuration.locales)
        assertEquals(processLocale, Locale.getDefault())
    }

    @Test fun missingKoreanShortcutFallsBackToDefaultEvenOnSpanishBase() {
        // This shortcut intentionally has no Korean entry. An identical translation
        // would mask a regression in fallback, so check the resource sources too.
        val id = R.string.shift_backspace_delete_title
        val name = app.resources.getResourceEntryName(id)
        val res = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        fun definitions(dir: File) = dir.listFiles().orEmpty().filter { it.extension == "xml" }.flatMap { file ->
            val strings = parser.parse(file).getElementsByTagName("string")
            (0 until strings.length).map { strings.item(it) }
                .filter { it.attributes.getNamedItem("name").nodeValue == name }
                .map { it.textContent }
        }
        val defaultText = definitions(File(res, "values")).single()
        assertEquals("Shift + Backspace", defaultText)
        val koreanDirs = res.listFiles().orEmpty().filter { it.name.startsWith("values-ko") }
        assertTrue(koreanDirs.isNotEmpty())
        for (dir in koreanDirs) assertTrue(dir.name, definitions(dir).isEmpty())

        assertSame(app, AppLocaleManager.wrapContext(app, "fr"))
        val spanish = AppLocaleManager.wrapContext(app, "es")
        assertNotEquals(defaultText, spanish.getString(id))
        SettingsManager.setAppLanguageTag(app, "ko")
        val korean = AppLocaleManager.wrapContext(spanish)
        assertEquals("쌍 자·모음 더블탭 입력", korean.getString(R.string.hangul_double_tap_title))
        assertEquals(defaultText, korean.getString(id))
    }

    @Test fun malformedSelectionsCannotReplaceRegionalTagsOrRewriteDamagedStorage() {
        for (tag in listOf("de-DE", "ko-KR", "ko-Kore-KR", "el", "pt-BR")) {
            SettingsManager.setAppLanguageTag(app, tag)
            SettingsManager.setAppLanguageTag(app, "ko--KR")
            SettingsManager.setAppLanguageTag(app, "  ")
            assertEquals(tag, SettingsManager.getAppLanguageTag(app))
        }
        for (tag in listOf(" ", "ko_KR", "en-", "x-private", "not-a-language")) {
            prefs.edit().putString(SettingsManager.KEY_APP_LANGUAGE_TAG, tag).commit()
            assertSame(app, AppLocaleManager.wrapContext(app))
            assertEquals(tag, prefs.getString(SettingsManager.KEY_APP_LANGUAGE_TAG, null))
        }
        prefs.edit().putInt(SettingsManager.KEY_APP_LANGUAGE_TAG, 1).commit()
        assertSame(app, AppLocaleManager.wrapContext(app))
        assertEquals(1, prefs.getInt(SettingsManager.KEY_APP_LANGUAGE_TAG, 0))
    }

    @Test fun displaySelectionNeverRewritesInputOrReplacementPreferences() {
        SettingsManager.setHangulDoubleTapEnabled(app, true)
        SettingsManager.setHangulDoubleTapIntervalMs(app, 250L)
        SettingsManager.setPrefixlessEnabled(app, true)
        assertTrue(SettingsManager.editSnippet(app, emptyMap(), null, "addr", "private", true, false))
        prefs.edit().putString("custom_input_styles", "ko_KR:korean_dubeolsik")
            .putString("keyboard_layout", "qwerty")
            .putString("auto_correct_enabled_languages", "de")
            .putString("user_dictionary_entries", "[]").commit()
        val before = prefs.all.toMap()
        for (tag in AppLocaleManager.choices + listOf(null)) {
            SettingsManager.setAppLanguageTag(app, tag)
            assertEquals(tag, SettingsManager.getAppLanguageTag(app))
            assertEquals(before, prefs.all - SettingsManager.KEY_APP_LANGUAGE_TAG)
            assertEquals(setOf("addr"), SettingsManager.prefixlessNoSpace(app))
        }
    }
}
