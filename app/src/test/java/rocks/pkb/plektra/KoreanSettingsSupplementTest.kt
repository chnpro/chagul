package rocks.pkb.plektra

import android.content.Context
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.data.layout.LayoutFileStore.LayoutImportError
import rocks.pkb.plektra.data.layout.LayoutFileStore.LayoutImportResult

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-rUS")
class KoreanSettingsSupplementTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val ko by lazy { AppLocaleManager.wrapContext(app, "ko") }

    private fun checkRow(context: Context, id: String, destination: SettingsDestination, vararg terms: String) {
        val entry = requireNotNull(SettingLinkRegistry.byId(id))
        assertTrue(id, entry.isAvailable(context))
        assertEquals(id, SettingLinkRegistry.visibleTarget(context, entry).id)
        for (term in terms) {
            val row = SettingLinkRegistry.search(context, term).singleOrNull { it.id == id }
            assertEquals("$term → $id", destination, row?.route?.destination)
        }
    }

    @Test fun navigationAndKeyboardOverrideHaveSeparateLocalizedTitlesAndRoutes() {
        checkRow(ko, "main.nav_mode", SettingsDestination.NavMode,
            "Nav", "Nav 모드", "네비게이션", "내비게이션", "내비게이션 모드", "탐색 모드")
        val id = "keyboards_devices.keyboard_switching_shortcut"
        val entry = requireNotNull(SettingLinkRegistry.byId(id))
        val title = "화면 키보드 임시 전환 단축키"
        assertEquals(title, ko.getString(entry.displayTitleRes(ko)))
        checkRow(ko, id, SettingsDestination.KeyboardsDevices,
            title, "Nav 모드 키 매핑", "Configure navigation mode key mappings", "temporary on-screen keyboard toggle shortcut")
        assertEquals("Temporary on-screen keyboard toggle shortcut", app.getString(entry.displayTitleRes(app)))
        checkRow(app, id, SettingsDestination.KeyboardsDevices,
            "Temporary on-screen keyboard toggle shortcut", "Configure navigation mode key mappings")
        val it = AppLocaleManager.wrapContext(app, "it")
        assertEquals(R.string.settings_nav_mode_configure, entry.displayTitleRes(it))
        checkRow(it, id, SettingsDestination.KeyboardsDevices, it.getString(R.string.settings_nav_mode_configure))
    }

    @Test fun koreanSearchRetainsWholeEnglishPhrasesAtTheirOwnDestinations() {
        checkRow(ko, "text_input.hangul_double_tap", SettingsDestination.TextInput,
            "쌍자음", "더블탭", "연속 입력", "Double-tap Korean keys", "double tap")
        checkRow(ko, "text_expansion.snippets.manage", SettingsDestination.TextInput,
            "단축문자 관리", "치환 후 공백", "치환 후 공백 추가", "Manage snippets")
        checkRow(ko, "auto_correction.auto_replace", SettingsDestination.AutoCorrection,
            "사전 기반 자동 교정", "Automatic correction")
        checkRow(ko, "auto_correction.user_dictionary", SettingsDestination.AutoCorrection,
            "개인 사전", "Personal dictionary")
        checkRow(ko, "speech.credentials", SettingsDestination.SpeechRecognition, "API 키", "API key")
        checkRow(ko, "modifiers.long_press_modifier", SettingsDestination.Modifiers,
            "길게 누르기", "Long press action", "one-shot")
        checkRow(ko, "custom_input_styles.layout_mode", SettingsDestination.CustomInputStyles,
            "자동 배열 매핑", "Automatic Layout Mapping", "per-app")
    }

    @Test fun appearanceAndKeyboardKeywordsRetainEnglishTermsAndFindTheSameRowsInKorean() {
        val rows = mapOf(
            "app_appearance.theme_mode" to "야간 모드",
            "app_appearance.dark_surface" to "다크모드 배경",
            "app_appearance.dynamic_color" to "배경 화면",
            "app_appearance.settings_fullscreen" to "상태표시줄",
            "app_appearance.settings_style" to "간결한 보기",
            "keyboard_theme.toggle_ortholinear" to "격자형",
            "keyboard_theme.toggle_distribute_spacing" to "키간격",
            "keyboard_theme.toggle_attach_popup" to "팝업 붙이기",
            "keyboard_theme.toggle_popup_tail" to "팝업꼬리",
            "keyboard_theme.toggle_preview_on_hold" to "길게누르기",
            "keyboard_theme.toggle_character_picker" to "문자선택기",
            "keyboard_theme.led_colors" to "수정키 색상",
            "status_bar.presentation" to "슬림 프로필"
        )
        for ((id, term) in rows) {
            val entry = requireNotNull(SettingLinkRegistry.byId(id))
            val keyword = SettingLinkRegistry.keywordsById.getValue(id)
            val english = app.getString(keyword).split(',').map { it.trim() }
            val korean = ko.getString(keyword).split(',').map { it.trim() }
            assertTrue(id, korean.containsAll(english))
            assertTrue(id, korean.any { word -> word.any { it in '가'..'힣' } })
            val destination = if (id.startsWith("app_appearance.")) SettingsDestination.AppAppearance
                else SettingsDestination.Customization
            val englishTitle = app.getString(entry.titleRes)
            checkRow(ko, id, destination, term, englishTitle)
            checkRow(app, id, destination, englishTitle)
        }
        checkRow(ko, "app_appearance.settings_style", SettingsDestination.AppAppearance, "Compact with dividers")
    }

    @Test fun localizedUtilityQueriesOpenTheirOwnEditors() {
        for ((id, term, editor) in listOf(
            Triple("quick_launcher.pill_mode", "입력 전 검색창 축소", "launcher_shortcut_cosmetic"),
            Triple("quick_launcher.typo_tolerant_ranking", "오타 허용 검색", "launcher_shortcut_behavior"),
            Triple("app_enter_behavior.preset", "메신저 프리셋", "app_enter_behavior"),
            Triple("status_bar.hidden_apps", "키보드 바를 항상 숨길 앱", "status_bar_buttons")
        )) {
            checkRow(ko, id, SettingsDestination.Customization, term)
            val hit = SettingLinkRegistry.search(ko, term).single { it.id == id }
            assertEquals(id, editor, hit.route.customizationDestination)
        }
        val sym = requireNotNull(SettingLinkRegistry.byId("quick_launcher.sym_in_text_fields"))
        val alt = requireNotNull(SettingLinkRegistry.byId("quick_launcher.alt_in_text_fields"))
        assertEquals("입력란에서 허용", ko.getString(sym.titleRes))
        assertEquals("입력란에서 허용", ko.getString(alt.titleRes))
    }

    @Test fun sharedLabelsAndLauncherHintsKeepTheirOriginalScopes() {
        assertEquals("단어 추천을 켜야 합니다.", ko.getString(R.string.keyboard_bar_requires_suggestions))
        assertEquals("목록에서 앱 제거", ko.getString(R.string.app_enter_behaviour_remove_app))
        assertEquals("Alt 수정 키 레이어", ko.getString(R.string.long_press_modifier_alt))
        assertEquals("검색어를 입력하세요…", ko.getString(R.string.quick_launcher_search_placeholder))
        assertEquals("앱이나 명령을 검색하세요.", ko.getString(R.string.quick_launcher_type_to_search))
        assertEquals("자동 / 미검증", ko.getString(R.string.app_enter_behaviour_strategy_auto))
        val ranking = ko.getString(R.string.quick_launcher_ranking_info_body)
        assertTrue("검색 별칭" in ranking && "즐겨찾기" in ranking && "오타" in ranking)
        val limit = ko.getString(R.string.quick_launcher_limit_results_description)
        assertTrue("3개" in limit && "즐겨찾기" in limit && "축소" in limit)
        val hint = ko.getString(R.string.quick_launcher_text_field_shortcuts_hint)
        assertTrue("SYM" in hint && "할당" in hint && "Space" !in hint)
    }

    @Test fun extraSearchTermsDoNotBypassAvailabilityOrCreateAPerSnippetSetting() {
        val interval = requireNotNull(SettingLinkRegistry.byId("text_input.hangul_double_tap_interval"))
        val key = SettingsManager.getHangulDoubleTapEnabled(ko)
        try {
            for (enabled in listOf(false, true)) {
                SettingsManager.setHangulDoubleTapEnabled(ko, enabled)
                val target = SettingLinkRegistry.visibleTarget(ko, interval)
                assertEquals(if (enabled) interval.id else "text_input.hangul_double_tap", target.id)
                assertEquals(enabled, SettingLinkRegistry.search(ko, "더블탭 판정 시간").any { it.id == interval.id })
            }
        } finally {
            SettingsManager.setHangulDoubleTapEnabled(ko, key)
        }
        val result = SettingLinkRegistry.search(ko, "치환 후 공백 추가")
        assertEquals(listOf("text_expansion.snippets.manage"), result.filter {
            it.id.startsWith("text_expansion.snippets.")
        }.map { it.id })
    }

    // Compose controls have separate click targets. Check their wiring as well as the labels.
    private fun source(file: String) = listOf("src/main/java", "app/src/main/java")
        .map { File(it, "rocks/pkb/plektra/$file.kt") }.first { it.isFile }.readText()

    @Test fun dictionaryActionsHaveIndependentLabelsAndOnlyClosingSearchEndsIt() {
        val dictionary = source("AutoCorrectionCategoryScreen")
        for (screen in listOf("SettingLinkUi", "AutoCorrectEditScreen", "AutoCorrectionCategoryScreen")) {
            assertEquals(1, source(screen).split("R.string.auto_correct_clear_search").size - 1)
        }
        assertTrue(dictionary.contains("if (searchActive) R.string.settings_search_close"))
        val actions = mapOf("Edit" to "user_dict_edit_title", "Delete" to "delete", "Clear" to "user_dict_clear_input")
        val compact = dictionary.filterNot { it.isWhitespace() }
        for ((icon, label) in actions) {
            assertTrue(compact.contains("imageVector=Icons.Filled.$icon,contentDescription=stringResource(R.string.$label)"))
        }
        assertEquals("검색어 지우기", ko.getString(R.string.auto_correct_clear_search))
        assertEquals("검색 닫기", ko.getString(R.string.settings_search_close))
        assertEquals("단어 편집", ko.getString(R.string.user_dict_edit_title))
        assertEquals("삭제", ko.getString(R.string.delete))
        assertEquals("입력 지우기", ko.getString(R.string.user_dict_clear_input))
    }

    @Test fun importAndEmojiFailuresNeverPresentRawExceptionText() {
        val failure = importKeyboardLayoutDocument(ko, "malformed private-input") as LayoutImportResult.Failure
        assertEquals(LayoutImportError.MALFORMED_JSON, failure.error)
        assertEquals(R.string.layout_import_malformed_json, failure.error.messageResource())
        val reasons = LayoutImportError.values().map { ko.getString(it.messageResource()) }
        assertEquals(reasons.size, reasons.distinct().size)
        assertTrue(reasons.none { "private-input" in it || it.isBlank() })
        val picker = source("EmojiPickerDialog")
        assertFalse(picker.contains("throwable.message"))
        assertTrue(picker.contains("R.string.emoji_picker_error"))
        val importAction = source("KeyboardLayoutSettingsScreen").substringAfter("val importLauncher").substringBefore("fun launchLocalImport")
        assertFalse(importAction.contains("e.message"))
        assertFalse(importAction.contains("importResult.detail"))
        assertTrue(importAction.contains("R.string.layout_import_failed"))
        assertEquals("배열을 가져오지 못했습니다.", ko.getString(R.string.layout_import_failed))
        assertEquals("이모지를 불러오지 못했습니다.", ko.getString(R.string.emoji_picker_error))
    }

    @Test fun firmwareAndPlektraLatchesStayDistinct() {
        val alt = ko.getString(R.string.clicks_sticky_alt_help)
        val shift = ko.getString(R.string.clicks_sticky_shift_help)
        assertTrue("펌웨어" in alt && "SYM 잠금" in alt && "Chagul 챠글의 Alt 잠금" in alt)
        assertTrue("펌웨어" in shift && "Caps Lock" in shift && "Chagul 챠글의 Shift 잠금" in shift)
    }

    @Test @Config(sdk = [34])
    fun originalEnglishTitlesStillReachAllAffectedKoreanRows() {
        SettingsManager.setStatusBarPresentationMode(ko, SettingsManager.StatusBarPresentationMode.FULL_STATUS_BAR)
        SettingsManager.setSuggestionsEnabled(ko, true)
        SettingsManager.setStatusBarVariationsEnabled(ko, true)
        KeyboardBarConfiguration.setArrangement(ko, KeyboardBarArrangement.SHARED)
        SettingsManager.setPowerShortcutsEnabled(ko, true)
        SettingsManager.setQuickLauncherAltShortcutsOutsideTextFields(ko, true)
        SettingsManager.setTapHapticUseSystem(ko, false)
        SettingsManager.setTitan2EliteRoundedCornerInsetsEnabled(ko, true)
        SettingsManager.setNavModeEnabled(ko, true)
        for (target in listOf(SettingsManager.KeyboardThemeTarget.HARDWARE, SettingsManager.KeyboardThemeTarget.SOFTWARE)) {
            SettingsManager.setKeyboardThemeAssignmentMode(ko, target, SettingsManager.KEYBOARD_THEME_ASSIGNMENT_MODE_FOLLOW_SYSTEM)
        }
        val titles = SettingLinkRegistry.koreanEnglishSearchTitles
        val rows = SettingLinkRegistry.entries.filter { it.titleRes in titles }
        assertEquals(53, titles.size)
        assertEquals(54, rows.size)
        for (row in rows) {
            val english = app.getString(row.titleRes)
            val localized = ko.getString(row.displayTitleRes(ko))
            checkRow(ko, row.id, row.route.destination, english, localized)
            checkRow(app, row.id, row.route.destination, english)
            val keyQuery = when (row.id) {
                "status_bar.hardware_only" -> "hardware keyboard"
                "app_enter_behavior.preset" -> "messaging preset"
                "quick_launcher.auto_start_single" -> "unique match"
                "quick_launcher.typo_tolerant_ranking" -> "typo search"
                "quick_launcher.sym_in_text_fields" -> "SYM allow"
                "quick_launcher.alt_in_text_fields" -> "Alt allow"
                else -> null
            }
            if (keyQuery != null) checkRow(ko, row.id, row.route.destination, keyQuery)
            assertEquals(row.id, SettingLinkRegistry.parseSettingLinkUri(android.net.Uri.parse(SettingLinkRegistry.buildLink(row.id))))
        }
        SettingsManager.setStatusBarPresentationMode(ko, SettingsManager.StatusBarPresentationMode.SLIM)
        assertFalse(SettingLinkRegistry.search(ko, "Show variation row").any { it.id == "status_bar.variations_visible" })
        assertTrue(SettingLinkRegistry.search(ko, "Dynamic variation slots").any { it.id == "status_bar.variation_slots" })
    }

    @Test fun symAndAltSearchTitlesAreDistinctWhileSharedLinksKeepTheirOwnFallbacks() {
        val led = requireNotNull(SettingLinkRegistry.byId("keyboard_theme.toggle_show_leds"))
        assertEquals(R.string.keyboard_theme_show_leds, led.titleRes)
        assertEquals("Show LEDs", app.getString(led.displayTitleRes(app)))
        assertEquals("LED 표시", ko.getString(led.displayTitleRes(ko)))
        for (query in listOf("표시등", "LED 표시", "Show LEDs")) {
            assertTrue(query, SettingLinkRegistry.search(ko, query).any { it.id == led.id })
        }
        val german = app.createConfigurationContext(android.content.res.Configuration().apply { setLocale(java.util.Locale.GERMAN) })
        for (key in listOf("SYM", "Alt")) {
            val id = "quick_launcher.${key.lowercase()}_in_text_fields"
            val row = requireNotNull(SettingLinkRegistry.byId(id))
            val title = "입력란에서 $key 단축키 허용"
            assertEquals(title, ko.getString(row.displayTitleRes(ko)))
            assertEquals(row.titleRes, row.displayTitleRes(app))
            assertEquals(row.titleRes, row.displayTitleRes(german))
            assertEquals("launcher_shortcuts", row.route.customizationDestination)
            for (enabled in listOf(false, true)) {
                if (key == "SYM") SettingsManager.setPowerShortcutsEnabled(ko, enabled)
                else SettingsManager.setQuickLauncherAltShortcutsOutsideTextFields(ko, enabled)
                assertEquals(enabled, SettingLinkRegistry.search(ko, title).any { it.id == id })
                assertEquals(enabled, SettingLinkRegistry.search(ko, "Allow in text fields").any { it.id == id })
                val link = "${BuildConfig.APPLICATION_ID}://setting/$id"
                assertEquals(link, SettingLinkRegistry.buildLink(id))
                val expected = if (enabled) id else "quick_launcher.${key.lowercase()}_shortcuts"
                assertEquals(expected, SettingLinkRegistry.visibleTarget(ko, row).id)
            }
        }
    }
}
