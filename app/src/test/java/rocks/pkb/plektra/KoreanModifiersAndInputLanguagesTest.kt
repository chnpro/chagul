package rocks.pkb.plektra

import android.content.res.Configuration
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-rUS")
class KoreanModifiersAndInputLanguagesTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val ko by lazy {
        app.createConfigurationContext(Configuration(app.resources.configuration).apply {
            setLocale(Locale.KOREA)
        })
    }

    @Test fun typingIncludesBothGroupsAlongsideDeviceStrings() {
        // KoreanSettingsCommonTest covers duplicates, blank values, arguments and line breaks.
        val file = listOf("src/main/res", "app/src/main/res")
            .map { File(it, "values-ko/typing.xml") }.first { it.isFile }
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(file).getElementsByTagName("string")
        val names = (0 until nodes.length).mapTo(mutableSetOf()) {
            nodes.item(it).attributes.getNamedItem("name").nodeValue
        }
        for (required in listOf(modifierIds, inputLanguageIds)) {
            val missing = required - names
            assertTrue("Missing from typing.xml: $missing", missing.isEmpty())
        }
    }

    @Test fun selectedLocaleDistinguishesStylesLanguagesLayoutsAndModifiers() {
        for ((id, english, korean) in listOf(
            Triple(R.string.modifier_indicators_title, "Modifier indicators", "수정 키 상태 표시"),
            Triple(R.string.alt_binding_title, "Alt modifier layer", "Alt 수정 키 레이어"),
            Triple(R.string.alt_key_shortcuts_title, "Alt Key Shortcuts", "Alt 키 단축키"),
            Triple(R.string.custom_input_styles_title, "Input Languages", "입력 언어"),
            Triple(R.string.custom_input_styles_list_title, "Input languages", "입력 스타일"),
            Triple(R.string.keyboard_layout_title, "Keyboard Layout", "키보드 배열"),
            Triple(R.string.language_switch_title, "Custom language switch", "사용자 지정 언어 전환"),
            Triple(R.string.keyboard_layout_multitap_badge, "multitap", "멀티탭")
        )) {
            assertEquals(english, app.getString(id))
            assertEquals(korean, ko.getString(id))
        }
        assertEquals("앱 표시 언어", ko.getString(R.string.app_language_title))
        for (context in listOf(app, ko)) {
            assertEquals("한국어 · 두벌식 (Dubeolsik)", context.getString(R.string.input_method_name_ko_dubeolsik))
        }
        assertEquals("물리 키보드 A · 화면 키보드 B", ko.getString(R.string.language_switch_manual, "A", "B"))
    }

    private fun containsAll(id: Int, vararg fragments: String) {
        val text = ko.getString(id)
        for (fragment in fragments) assertTrue("Missing '$fragment' in '$text'", text.contains(fragment))
    }

    @Test fun modifierStatesAndReleaseConditionsAreDistinct() {
        containsAll(R.string.caret_badge_color_armed_description, "다음 키에만", "Shift", "Alt", "Ctrl")
        containsAll(R.string.caret_badge_color_locked_description, "Caps Lock", "Alt 잠금", "Ctrl 잠금")
        containsAll(R.string.caret_badge_color_pick, "누르고 있는 동안", "흐리게")
        containsAll(R.string.shift_tap_latches_description, "다음 한 글자", "대문자 잠금")
        containsAll(R.string.alt_tap_latches_description, "선택한 SYM 레이어", "자동 해제")
        containsAll(R.string.alt_latch_stays_on_space_description, "Space", "Enter", "일회성 Alt만")
        containsAll(R.string.smart_alt_off_description, "(\" ( [ {)", "잠금이 해제")
        assertFalse(ko.getString(R.string.smart_alt_off_description).contains('\\'))
        containsAll(R.string.ctrl_latch_stays_on_space_description, "한 번 눌러", "Ctrl+Space", "유지")
        containsAll(R.string.smart_ctrl_off_description, "단축키를 한 번", "커서를 이동", "선택 범위", "잠금이 유지")
        assertEquals("위의 ‘한 번 눌러 Ctrl 잠금’ 설정을 켜야 합니다.",
            ko.getString(R.string.smart_ctrl_off_requires_tap_latch, ko.getString(R.string.ctrl_tap_latches_title)))
    }

    @Test fun symNavigationKeepsMappingsAndSeparatesPanelsFromLayers() {
        assertEquals("키 레이어", ko.getString(R.string.sym_cycle_type_key_layer))
        assertEquals("패널", ko.getString(R.string.sym_cycle_type_panel))
        assertEquals("이모지 선택기", ko.getString(R.string.sym_cycle_emoji_picker_panel))
        assertEquals("문자 이모티콘", ko.getString(R.string.emoji_category_kaomoji))
        containsAll(R.string.sym_paged_navigation_note, "Q(‹)", "P(›)", "그대로 저장", "편집", "SYM을 누른 채")
        containsAll(R.string.emoji_pages_description, "Shift+Q", "Shift+P", "A를 누르면 검색", "✎", "편집")
        containsAll(R.string.sym_reset_confirm_message, "이 레이어", "취소할 수 없습니다")
        assertEquals("A 키에 지정할 이모지 선택", ko.getString(R.string.emoji_picker_title_for_letter, "A"))
    }

    @Test fun barProfilesAndIndicatorLocationsAreUnambiguous() {
        assertEquals("Android 상태 표시줄", ko.getString(R.string.modifier_indicators_menu_bar))
        assertEquals("단어 추천 옆", ko.getString(R.string.modifier_indicators_status_bar))
        assertEquals("하단 표시줄 LED", ko.getString(R.string.modifier_indicators_bottom_strip))
        for ((id, label) in listOf(R.string.keyboard_bar_normal_profile to "Normal", R.string.keyboard_bar_slim_profile to "Slim")) {
            val profile = ko.getString(id)
            assertEquals(label, profile)
            assertEquals("지금 $label 사용", ko.getString(R.string.keyboard_bar_use_profile, profile))
            assertEquals("$label 설정 초기화…", ko.getString(R.string.keyboard_bar_reset_profile, profile))
        }
    }

    @Test fun switchGuidanceSeparatesCaptureWindowFromTapAndExplainsReactivation() {
        containsAll(R.string.alt_space_previous_language_description, "역순", "Alt+Space", "QuickLauncher", "꺼집니다")
        containsAll(R.string.ctrl_language_previous_description, "Ctrl", "일회성", "잠금", "화면의 언어 키")
        containsAll(R.string.language_switch_prompt, "5초 안에", "물리 키 하나만", "300ms 미만")
        containsAll(R.string.language_switch_description, "두 입력 스타일", "다른 스타일", "첫 번째")
        containsAll(R.string.language_switch_conflict, "Fn 같은", "키 또는 두 입력 스타일 중 하나", "꺼집니다")
        containsAll(R.string.language_switch_setup, "서로 다른", "백업", "다시 등록", "직접 켜세요")
        containsAll(R.string.language_switch_register_again, "전환 키", "다시 등록", "기능을 켜세요")
    }

    @Test fun dictionaryAndLayoutMessagesPreserveFormatsAndFailureReasons() {
        containsAll(R.string.custom_input_styles_custom_locale_invalid_error, "xx_XX", "xx 형식")
        containsAll(R.string.installed_dictionaries_import_invalid_name, "*_base.dict")
        containsAll(R.string.installed_dictionaries_download_hash_mismatch, "검증")
        containsAll(R.string.installed_dictionaries_uninstall_cannot_delete_asset, "기본 제공", "삭제할 수 없습니다")
        containsAll(R.string.dictionary_pack_missing_suggestions, "개인 사전", "기본 사전", "단어 추천")
        containsAll(R.string.layout_import_mappings_not_object, "mappings", "JSON 객체")
        containsAll(R.string.layout_import_missing_mappings, "mappings 객체가 없습니다")
        containsAll(R.string.layout_import_write_failed, "저장하지 못했습니다")
        assertEquals("배열을 가져오지 못했습니다. 예시", ko.getString(R.string.layout_import_error, "예시"))
        assertEquals("‘A’ 배열을 삭제할까요? 이 작업은 취소할 수 없습니다.",
            ko.getString(R.string.layout_delete_confirmation_message, "A"))
    }

    private fun result(query: String, id: String) = SettingLinkRegistry.search(ko, query).singleOrNull { it.id == id }

    @Test fun searchResolvesModifiersIndicatorsAndSymRoutes() {
        val queries = mapOf(
            SettingLinkIds.MODIFIERS_LONG_PRESS_MODIFIER to listOf("길게 누르기", "one-shot"),
            SettingLinkIds.MODIFIERS_LONG_PRESS_THRESHOLD to listOf("길게 누르기", "long press delay"),
            SettingLinkIds.MODIFIERS_INDICATORS to listOf("수정 키 상태 표시", "where modifier state shows"),
            SettingLinkIds.MODIFIERS_CARET_BADGE to listOf("커서", "caret"),
            SettingLinkIds.MODIFIERS_INDICATOR_BOTTOM_STRIP to listOf("하단 표시줄", "strip"),
            SettingLinkIds.MODIFIERS_INDICATOR_MENU_BAR to listOf("안드로이드", "status bar"),
            SettingLinkIds.MODIFIERS_INDICATOR_STATUS_BAR to listOf("단어 추천 옆", "symbols")
        )
        for ((id, terms) in queries) {
            val destination = if (id == SettingLinkIds.MODIFIERS_LONG_PRESS_MODIFIER ||
                id == SettingLinkIds.MODIFIERS_LONG_PRESS_THRESHOLD
            ) SettingsDestination.Modifiers else SettingsDestination.ModifierIndicators
            for (term in terms) assertEquals("$term → $id", destination, result(term, id)?.route?.destination)
        }
        assertTrue(requireNotNull(result("문자 이모티콘", "sym.kaomoji_pages")).route.symCustomization)
    }

    @Test fun bothSwitchRowsAreSearchableRegardlessOfRank() {
        for (term in listOf("한영전환", "한영 전환", "Fn", "두벌식", "Dubeolsik", "switch key")) {
            val results = SettingLinkRegistry.search(ko, term)
            for (id in listOf(SettingLinkIds.CUSTOM_LANGUAGE_SWITCH, SettingLinkIds.LANGUAGE_SWITCH_KEY)) {
                val entry = results.singleOrNull { it.id == id }
                assertEquals("$term → $id", SettingsDestination.CustomInputStyles, entry?.route?.destination)
            }
        }
        for (term in listOf("자동 배열 매핑", "per-app")) {
            assertEquals(SettingsDestination.CustomInputStyles,
                result(term, SettingLinkIds.CUSTOM_INPUT_STYLES_LAYOUT_MODE)?.route?.destination)
        }
    }

    @Test fun disabledCtrlOptionsLeaveSearchAndResolveToTheTapLockRow() {
        val children = mapOf(
            SettingLinkIds.MODIFIERS_CTRL_LATCH_STAYS_ON_SPACE to "배열 전환 후 Ctrl 잠금 유지",
            SettingLinkIds.MODIFIERS_SMART_CTRL_OFF to "단축키 사용 후 Ctrl 자동 해제"
        )
        for (enabled in listOf(false, true)) {
            SettingsManager.setCtrlTapLatches(ko, enabled)
            for ((id, term) in children) {
                val entry = requireNotNull(SettingLinkRegistry.byId(id))
                assertEquals(enabled, result(term, id) != null)
                val target = SettingLinkRegistry.visibleTarget(ko, entry)
                assertEquals(if (enabled) id else SettingLinkIds.MODIFIERS_CTRL_TAP_LATCHES, target.id)
                assertEquals(SettingsDestination.Modifiers, target.route.destination)
            }
        }
    }

    private val modifierIds = setOf(
        "alt_binding_current_device",
        "alt_binding_description",
        "alt_binding_first_key_layer",
        "alt_binding_title",
        "alt_key_shortcuts_modifier_link_description",
        "alt_key_shortcuts_title",
        "alt_latch_stays_on_space_description",
        "alt_latch_stays_on_space_title",
        "alt_tap_latches_description",
        "alt_tap_latches_title",
        "caret_badge_color_armed",
        "caret_badge_color_armed_description",
        "caret_badge_color_locked",
        "caret_badge_color_locked_description",
        "caret_badge_color_pick",
        "caret_badge_custom_colors_description",
        "caret_badge_custom_colors_title",
        "caret_modifier_badge_description",
        "caret_modifier_badge_grant_overlay",
        "caret_modifier_badge_needs_overlay",
        "caret_modifier_badge_title",
        "clear_alt_on_space_description",
        "clear_alt_on_space_title",
        "ctrl_latch_stays_on_space_description",
        "ctrl_latch_stays_on_space_title",
        "ctrl_tap_latches_description",
        "ctrl_tap_latches_title",
        "custom_variation_input",
        "emoji_category_activities",
        "emoji_category_animals_and_nature",
        "emoji_category_flags",
        "emoji_category_food_and_drink",
        "emoji_category_kaomoji",
        "emoji_category_objects",
        "emoji_category_people_and_body",
        "emoji_category_smileys_and_emotion",
        "emoji_category_symbols",
        "emoji_category_travel_and_places",
        "emoji_category_unicode_symbols",
        "emoji_pages_description",
        "emoji_pages_emoji_title",
        "emoji_pages_symbols_title",
        "emoji_picker_close",
        "emoji_picker_error",
        "emoji_picker_expanded_height_description",
        "emoji_picker_expanded_height_title",
        "emoji_picker_extras_title",
        "emoji_picker_no_results",
        "emoji_picker_search_label",
        "emoji_picker_stays_open_description",
        "emoji_picker_stays_open_title",
        "emoji_picker_title",
        "emoji_picker_title_for_letter",
        "emoji_skin_tone_title",
        "emoji_style_description",
        "emoji_style_noto",
        "emoji_style_system",
        "emoji_style_title",
        "kaomoji_placement_emoji",
        "kaomoji_placement_off",
        "kaomoji_placement_symbols",
        "kaomoji_placement_title",
        "keyboard_bar_more_options",
        "keyboard_bar_requires_suggestions",
        "keyboard_bar_reset_action",
        "keyboard_bar_reset_confirmation",
        "keyboard_bar_reset_profile",
        "keyboard_bar_use_profile",
        "kw_caret_modifier_badge",
        "kw_indicator_bottom_strip",
        "kw_indicator_menu_bar",
        "kw_indicator_status_bar",
        "kw_modifier_indicators",
        "kw_modifiers_long_press_modifier",
        "kw_modifiers_long_press_threshold",
        "long_press_modifier_alt",
        "long_press_modifier_sym",
        "long_press_modifier_sym_emoji",
        "long_press_modifier_sym_symbols",
        "long_press_modifier_title",
        "long_press_modifier_variations",
        "long_press_title",
        "modifier_control_nav_mode_description",
        "modifier_control_nav_mode_title",
        "modifier_indicators_bottom_strip",
        "modifier_indicators_bottom_strip_description",
        "modifier_indicators_description",
        "modifier_indicators_menu_bar",
        "modifier_indicators_menu_bar_description",
        "modifier_indicators_status_bar",
        "modifier_indicators_status_bar_description",
        "modifier_indicators_title",
        "modifier_tap_behaviour_title",
        "modifiers_section_alt_modifier",
        "modifiers_section_control",
        "modifiers_section_long_press",
        "power_shortcuts_description",
        "power_shortcuts_title",
        "shift_tap_latches_description",
        "shift_tap_latches_title",
        "smart_alt_off_description",
        "smart_alt_off_title",
        "smart_ctrl_off_description",
        "smart_ctrl_off_requires_tap_latch",
        "smart_ctrl_off_title",
        "sym_auto_close_description",
        "sym_auto_close_title",
        "sym_auto_close_touch_description",
        "sym_auto_close_touch_title",
        "sym_behavior_section_title",
        "sym_customization_description",
        "sym_customization_title",
        "sym_customize_title",
        "sym_cycle_clipboard_panel",
        "sym_cycle_device_layer",
        "sym_cycle_emoji_layer",
        "sym_cycle_emoji_picker_panel",
        "sym_cycle_symbols_layer",
        "sym_cycle_type_key_layer",
        "sym_cycle_type_panel",
        "sym_edit_emoji_layer_title",
        "sym_edit_layer_content_description",
        "sym_edit_shortcuts_description",
        "sym_edit_shortcuts_title",
        "sym_edit_symbols_layer_title",
        "sym_modifiers_deeplink_description",
        "sym_move_down",
        "sym_move_up",
        "sym_paged_navigation_note",
        "sym_reset_confirm_button",
        "sym_reset_confirm_message",
        "sym_reset_confirm_title",
        "sym_reset_to_default",
        "sym_shortcuts_compatibility_description",
        "sym_shortcuts_compatibility_info",
        "sym_shortcuts_compatibility_title",
        "sym_swap_pages_description",
        "sym_swap_pages_title",
        "unicode_category_arrows",
        "unicode_category_currency",
        "unicode_category_math",
        "unicode_category_misc",
        "unicode_category_punctuation",
        "unicode_category_technical",
        "unicode_category_variations",
        "unicode_picker_close",
        "unicode_picker_title",
        "unicode_picker_title_for_letter"
    )

    private val inputLanguageIds = setOf(
        "alt_enter_layout_switch_description",
        "alt_enter_layout_switch_title",
        "alt_shift_layout_switch_description",
        "alt_shift_layout_switch_title",
        "alt_space_previous_language_description",
        "alt_space_previous_language_title",
        "ctrl_language_previous_description",
        "ctrl_language_previous_title",
        "ctrl_space_layout_switch_description",
        "ctrl_space_layout_switch_title",
        "custom_input_styles_add",
        "custom_input_styles_add_custom_locale",
        "custom_input_styles_add_dialog_title",
        "custom_input_styles_cancel",
        "custom_input_styles_cannot_hide_last",
        "custom_input_styles_change_layout_hint",
        "custom_input_styles_custom_locale_empty_error",
        "custom_input_styles_custom_locale_hint",
        "custom_input_styles_custom_locale_invalid_error",
        "custom_input_styles_custom_locale_label",
        "custom_input_styles_custom_locale_placeholder",
        "custom_input_styles_custom_locale_title",
        "custom_input_styles_delete",
        "custom_input_styles_delete_confirm_message",
        "custom_input_styles_delete_confirm_title",
        "custom_input_styles_duplicate_error",
        "custom_input_styles_edit_dialog_title",
        "custom_input_styles_edit_system_locale_title",
        "custom_input_styles_empty",
        "custom_input_styles_hide_system_locale",
        "custom_input_styles_input_style_added",
        "custom_input_styles_input_style_deleted",
        "custom_input_styles_input_style_updated",
        "custom_input_styles_installed_dictionaries",
        "custom_input_styles_language_label",
        "custom_input_styles_layout_mapping_updated",
        "custom_input_styles_list_title",
        "custom_input_styles_no_extra_suggestion_dictionaries",
        "custom_input_styles_primary_suggestion_dictionary",
        "custom_input_styles_save",
        "custom_input_styles_select_layout",
        "custom_input_styles_select_locale",
        "custom_input_styles_show_system_locale",
        "custom_input_styles_suggestion_dictionaries",
        "custom_input_styles_system_badge",
        "custom_input_styles_system_locale_hint",
        "dictionary_download_manage",
        "dictionary_pack_missing",
        "dictionary_pack_missing_suggestions",
        "installed_dictionaries_available_online",
        "installed_dictionaries_download",
        "installed_dictionaries_download_failed",
        "installed_dictionaries_download_hash_mismatch",
        "installed_dictionaries_download_invalid_format",
        "installed_dictionaries_download_network_error",
        "installed_dictionaries_download_success",
        "installed_dictionaries_empty",
        "installed_dictionaries_import",
        "installed_dictionaries_import_failed",
        "installed_dictionaries_import_invalid_format",
        "installed_dictionaries_import_invalid_name",
        "installed_dictionaries_import_success",
        "installed_dictionaries_imported_badge",
        "installed_dictionaries_installed_badge",
        "installed_dictionaries_language_code",
        "installed_dictionaries_manifest_error",
        "installed_dictionaries_refresh",
        "installed_dictionaries_size",
        "installed_dictionaries_title",
        "installed_dictionaries_uninstall",
        "installed_dictionaries_uninstall_cannot_delete_asset",
        "installed_dictionaries_uninstall_confirm_message",
        "installed_dictionaries_uninstall_confirm_title",
        "installed_dictionaries_uninstall_failed",
        "installed_dictionaries_uninstall_not_found",
        "installed_dictionaries_uninstall_success",
        "keyboard_layout_editor_title",
        "keyboard_layout_mode_auto_description",
        "keyboard_layout_mode_manual_description",
        "keyboard_layout_mode_title",
        "keyboard_layout_multitap_badge",
        "keyboard_layout_no_conversion",
        "keyboard_layout_no_conversion_description",
        "keyboard_layout_title",
        "keyboard_layout_viewer_empty",
        "keyboard_layout_viewer_multitap_off",
        "keyboard_layout_viewer_multitap_on",
        "keyboard_layout_viewer_open",
        "keyboard_layout_viewer_subtitle",
        "keyboard_layout_viewer_title",
        "keyboard_layout_viewer_unavailable",
        "kw_custom_input_styles_layout_mode",
        "kw_language_switch",
        "language_switch_builtin",
        "language_switch_conflict",
        "language_switch_custom",
        "language_switch_description",
        "language_switch_external",
        "language_switch_failed",
        "language_switch_first",
        "language_switch_internal",
        "language_switch_key",
        "language_switch_manual",
        "language_switch_missing",
        "language_switch_need_styles",
        "language_switch_prompt",
        "language_switch_register_again",
        "language_switch_rejected",
        "language_switch_save",
        "language_switch_second",
        "language_switch_setup",
        "language_switch_title",
        "language_switch_unavailable",
        "language_switch_unset",
        "layout_delete_confirmation_message",
        "layout_delete_confirmation_title",
        "layout_delete_content_description",
        "layout_delete_failed",
        "layout_delete_success",
        "layout_download_from_cloud",
        "layout_import_content_description",
        "layout_import_empty_mappings",
        "layout_import_error",
        "layout_import_from_file",
        "layout_import_invalid_mapping",
        "layout_import_invalid_name",
        "layout_import_malformed_json",
        "layout_import_mappings_not_object",
        "layout_import_missing_mappings",
        "layout_import_name_conflict",
        "layout_import_no_supported_mappings",
        "layout_import_write_failed",
        "layout_imported_successfully",
        "layout_switch_shortcuts_title",
        "online_layouts_download",
        "online_layouts_download_failed",
        "online_layouts_download_hash_mismatch",
        "online_layouts_download_invalid_format",
        "online_layouts_download_network_error",
        "online_layouts_download_success",
        "online_layouts_empty",
        "online_layouts_manifest_error",
        "online_layouts_refresh",
        "online_layouts_size",
        "online_layouts_title",
        "online_layouts_uninstall",
        "online_layouts_uninstall_confirm_message",
        "online_layouts_uninstall_confirm_title",
        "online_layouts_uninstall_failed",
        "online_layouts_uninstall_success",
        "toast_on_layout_switch_description",
        "toast_on_layout_switch_title"
    )
}
