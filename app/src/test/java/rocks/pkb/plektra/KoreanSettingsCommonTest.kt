package rocks.pkb.plektra

import android.content.res.Configuration
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.w3c.dom.Element

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-rUS")
class KoreanSettingsCommonTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val korean get() = app.createConfigurationContext(
        Configuration(app.resources.configuration).apply { setLocale(Locale.KOREA) }
    )

    private val res = listOf(File("src/main/res"), File("app/src/main/res"))
        .first { it.isDirectory }

    private fun readStrings(directory: String): Map<String, Map<String, String>> {
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val owners = mutableMapOf<String, String>()
        return File(res, directory).listFiles().orEmpty().filter { it.extension == "xml" }
            .associate { file ->
                val nodes = parser.parse(file).getElementsByTagName("string")
                val strings = mutableMapOf<String, String>()
                for (i in 0 until nodes.length) {
                    val node = nodes.item(i) as Element
                    val name = node.getAttribute("name")
                    val previous = owners.put(name, file.name)
                    assertTrue("$directory/$name in $previous and ${file.name}", previous == null)
                    strings[name] = node.textContent
                }
                file.name to strings
            }
    }

    @Test fun koreanFilesHaveUniqueNonEmptyStringsAndPreserveArgumentsAndLineBreaks() {
        val defaults = readStrings("values").values.flatMap { it.entries }
            .associate { it.key to it.value }
        val localized = readStrings("values-ko")
        assertTrue(localized.getValue("strings.xml").isNotEmpty())
        for (file in localized.values) {
            for ((name, value) in file) {
                val original = defaults.getValue(name)
                assertTrue(name, value.isNotBlank())
                // Korean puts the total first. Check the complete indexed sequences in both languages.
                if (name == "share_gallery_partial" || name == "share_progress") {
                    val suffix = if (name == "share_gallery_partial") listOf("%3\$s") else emptyList()
                    assertEquals(name, listOf("%1\$d", "%2\$d") + suffix, arguments(original, name))
                    assertEquals(name, listOf("%2\$d", "%1\$d") + suffix, arguments(value, name))
                } else {
                    assertEquals(name, arguments(original, name), arguments(value, name))
                }
                assertEquals(name, original.split("\\n").size, value.split("\\n").size)
                assertEquals(name, original.count { it == '\n' }, value.count { it == '\n' })
            }
        }
    }

    @Test fun hiddenAppSummaryKeepsBothQuantitiesAndSeparateEmptyLabel() {
        val id = R.plurals.keyboard_bar_hidden_apps_summary
        val name = app.resources.getResourceEntryName(id)
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        for (directory in listOf("values", "values-ko")) {
            val declaration = File(res, directory).listFiles().orEmpty().filter { it.extension == "xml" }
                .flatMap { file ->
                    val groups = parser.parse(file).getElementsByTagName("plurals")
                    (0 until groups.length).map { groups.item(it) as Element }
                }.single { it.getAttribute("name") == name }
            val items = declaration.getElementsByTagName("item")
            val forms = (0 until items.length).map { items.item(it) as Element }
            val expected = if (directory == "values-ko") listOf("other") else listOf("one", "other")
            assertEquals(directory, expected, forms.map { it.getAttribute("quantity") }.sorted())
            for (form in forms) {
                assertEquals(directory, 1, form.textContent.count { it == '%' })
                assertTrue(directory, "%d" in form.textContent)
            }
        }
        val ko = korean
        assertEquals("선택한 앱 없음", ko.getString(R.string.keyboard_bar_hidden_apps_summary_none))
        for (count in listOf(0, 1, 2, 1_000_000)) {
            assertEquals("앱 ${count}개", ko.resources.getQuantityString(id, count, count))
            assertEquals(if (count == 1) "1 app" else "$count apps", app.resources.getQuantityString(id, count, count))
        }
        assertEquals("앱 1개", ko.resources.getQuantityString(id, 1, 1))
        assertEquals("앱 2개", ko.resources.getQuantityString(id, 2, 2))
        assertEquals("1 app", app.resources.getQuantityString(id, 1, 1))
        assertEquals("2 apps", app.resources.getQuantityString(id, 2, 2))
    }

    @Test fun keyboardPreviewAndFormattedDescriptionsKeepTheirDisplayContracts() {
        val ko = korean
        assertEquals(listOf("네", "감사합니다", "또 만나요"),
            ko.getString(R.string.keyboard_text_size_preview_words).split('|'))
        assertEquals("선택한 크기 — 150%", ko.getString(R.string.keyboard_text_size_selected, 150))
        assertTrue("0%" in ko.getString(R.string.titan2_elite_max_icon_shrink_description))
        assertEquals("스페이스바", ko.getString(R.string.software_keyboard_accessibility_space))
        assertEquals("Space", app.getString(R.string.software_keyboard_accessibility_space))
        assertEquals("항목 2개", ko.getString(R.string.status_bar_button_clipboard_state_items, 2))
        val navigation = ko.getString(R.string.sym_navigation_key_content_description, "Q", "←", "★")
        assertTrue(listOf("Q", "←", "★").all { it in navigation })
        val failure = ko.getString(R.string.typing_sound_import_failed)
        for (part in listOf("ZIP", "normal/", "space/", "backspace/", "enter/", "modifier/")) {
            assertTrue(part, part in failure)
        }
    }

    @Test fun ledSearchAndShortNavKeycapsStillUseDefaultsWhileDescriptionsAreLocalized() {
        val localized = readStrings("values-ko").values.flatMap { it.keys }.toSet()
        val ko = korean
        // These used to inherit English. Pin both locales and keep the existing search terms.
        val labels = mapOf(
            R.string.keyboard_theme_show_leds to ("Show LEDs" to "LED 표시"),
            R.string.nav_mode_action_select_all to ("SelAll" to "전체 선택"),
            R.string.nav_mode_action_expand_selection_left to ("←Sel" to "←선택"),
            R.string.nav_mode_action_expand_selection_right to ("→Sel" to "선택→"),
            R.string.nav_mode_action_move_word_left to ("←Word" to "←단어"),
            R.string.nav_mode_action_move_word_right to ("Word→" to "단어→"),
            R.string.nav_mode_action_expand_selection_word_left to ("←WordSel" to "←단어 선택"),
            R.string.nav_mode_action_expand_selection_word_right to ("WordSel→" to "단어 선택→"),
            R.string.nav_mode_action_page_start to ("DocStart" to "문서 시작"),
            R.string.nav_mode_action_page_end to ("DocEnd" to "문서 끝")
        )
        for ((id, pair) in labels) {
            val name = app.resources.getResourceEntryName(id)
            assertTrue(name, name in localized)
            assertEquals(name, pair.first, app.getString(id))
            assertEquals(name, pair.second, ko.getString(id))
        }
        val keywords = R.string.kw_theme_toggle_show_leds
        assertTrue(app.resources.getResourceEntryName(keywords) in localized)
        assertEquals("LED, LEDs, lights, indicators, on-screen keyboard", app.getString(keywords))
        val terms = ko.getString(keywords).split(", ")
        assertTrue(terms.containsAll(app.getString(keywords).split(", ") + listOf("LED 표시", "표시등", "Show LEDs")))
        assertEquals("전체 선택", ko.getString(R.string.nav_mode_desc_select_all))
        assertEquals("문서 끝", ko.getString(R.string.nav_mode_desc_page_end))
        assertTrue("키 코드, 동작, 명령, Ctrl 조합 그대로 전달, 할당 안 함" in ko.getString(R.string.nav_mode_guide_text))
    }

    @Test fun commonFileContainsExactlyTheApprovedIds() {
        val expected = setOf(
            "about_title",
            "add",
            "app_appearance_dark_surface_oled",
            "app_appearance_description",
            "app_appearance_mode_dark",
            "app_appearance_mode_light",
            "app_appearance_mode_system",
            "app_appearance_summary_dynamic",
            "app_appearance_title",
            "app_enter_behaviour_description",
            "app_enter_behaviour_title",
            "auto_correct_clear_search",
            "built_in_keyboards_title",
            "cancel",
            "clear",
            "close",
            "custom_input_styles_title",
            "delete",
            "feature_status_construction_content_description",
            "feature_status_construction_hint",
            "feature_status_experimental_content_description",
            "feature_status_experimental_hint",
            "keyboard_accessories_title",
            "keyboard_bar_geometry",
            "keyboard_theme_title",
            "keyboards_devices_title",
            "kw_about_support_open_collective",
            "kw_main_about",
            "kw_main_accessibility",
            "kw_main_advanced",
            "kw_main_app_appearance",
            "kw_main_auto_correction",
            "kw_main_custom_input_styles",
            "kw_main_customization",
            "kw_main_keyboard_theme",
            "kw_main_keyboards_devices",
            "kw_main_modifiers",
            "kw_main_text_input",
            "modifiers_description",
            "modifiers_section_indicators",
            "modifiers_title",
            "nav_mode_title",
            "off",
            "on",
            "on_screen_keyboard_title",
            "save",
            "settings_category_accessibility",
            "settings_category_advanced",
            "settings_category_auto_correction",
            "settings_category_customization",
            "settings_category_text_input",
            "settings_group_customization",
            "settings_group_plektra",
            "settings_group_smart_features",
            "settings_group_system",
            "settings_group_typing",
            "settings_group_utility",
            "settings_info_content_description",
            "settings_link_copied_toast",
            "settings_link_copy",
            "settings_link_copy_markdown",
            "settings_link_share",
            "settings_link_unavailable_toast",
            "settings_link_with_description",
            "settings_nav_mode_configure",
            "settings_search_close",
            "settings_search_hint",
            "settings_search_no_results",
            "settings_section_collapsed",
            "settings_section_expanded",
            "settings_title",
            "speech_settings_title",
            "starter_launcher_shortcuts_description",
            "status_bar_buttons_description",
            "status_bar_buttons_title"
        )
        assertEquals(expected, readStrings("values-ko").getValue("settings_common.xml").keys)
    }

    @Test fun homeTitlesAndAccessibilityLabelsUseTheSelectedLocale() {
        val context = korean
        assertEquals("Settings", app.getString(R.string.settings_title))
        assertEquals("Nav Mode", app.getString(R.string.nav_mode_title))
        assertEquals("설정", context.getString(R.string.settings_title))
        assertEquals("스마트 기능", context.getString(R.string.settings_group_smart_features))
        assertEquals("검색어 지우기", context.getString(R.string.auto_correct_clear_search))
        assertEquals("검색 닫기", context.getString(R.string.settings_search_close))
        assertEquals("입력 언어 세부 정보", context.getString(R.string.settings_info_content_description, "입력 언어"))
        for ((id, title) in mapOf(
            SettingLinkIds.MAIN_KEYBOARDS_DEVICES to "키보드 및 기기",
            SettingLinkIds.MAIN_MODIFIERS to "수정 키",
            SettingLinkIds.MAIN_CUSTOM_INPUT_STYLES to "입력 언어",
            SettingLinkIds.MAIN_TEXT_INPUT to "스마트 입력 기능",
            SettingLinkIds.MAIN_AUTO_CORRECTION to "자동 교정",
            SettingLinkIds.MAIN_NAV_MODE to "네비게이션(Nav) 모드",
            "main.speech_recognition" to "음성 입력"
        )) {
            assertEquals(id, title, context.getString(requireNotNull(SettingLinkRegistry.byId(id)).titleRes))
        }
    }

    @Test fun koreanSearchFindsHomeEntriesByTitleAndBilingualKeywords() {
        val context = korean
        for ((query, id) in mapOf(
            "Nav" to SettingLinkIds.MAIN_NAV_MODE,
            "Nav 모드" to SettingLinkIds.MAIN_NAV_MODE,
            "네비게이션" to SettingLinkIds.MAIN_NAV_MODE,
            "보조 키" to SettingLinkIds.MAIN_MODIFIERS,
            "단어 추천" to SettingLinkIds.MAIN_AUTO_CORRECTION,
            "suggestions" to SettingLinkIds.MAIN_AUTO_CORRECTION,
            "음성 입력" to "main.speech_recognition"
        )) {
            assertTrue("$query → $id", SettingLinkRegistry.search(context, query).any { it.id == id })
        }
    }

    private val formatToken = Regex("%(?:[0-9]+\\$)?[-#+ 0,(<]*[0-9]*(?:\\.[0-9]+)?[a-zA-Z%]|%")

    private fun arguments(text: String, name: String = ""): List<String> {
        // Only these plain descriptions use numeric percentages. A space is a valid numeric flag.
        val token = when (name) {
            "titan2_elite_max_icon_shrink_description", "keyboard_text_size_reference", "clicks_backlight_description" ->
                Regex("[0-9]+%(?!%)|" + formatToken.pattern)
            else -> formatToken
        }
        return token.findAll(text).map { it.value }.toList()
    }

    @Test fun percentageProseAndSpaceFlagsHaveDifferentContracts() {
        assertEquals(listOf("0%"), arguments("0% disables shrinking", "titan2_elite_max_icon_shrink_description"))
        assertEquals(listOf("100%"), arguments("100% — reference", "keyboard_text_size_reference"))
        assertEquals(listOf("% d", "%1\$ d", "%2\$s", "%%", "% d", "%"),
            arguments("0% d %1\$ d %2\$s %% % d %"))
        assertEquals(" 7", String.format(Locale.ROOT, "%1\$ d", 7))
    }
}
