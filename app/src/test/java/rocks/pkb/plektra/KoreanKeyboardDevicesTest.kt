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
import rocks.pkb.plektra.backlight.KeyboardBacklightFeature

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-rUS")
class KoreanKeyboardDevicesTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val ko by lazy {
        app.createConfigurationContext(Configuration(app.resources.configuration).apply {
            setLocale(Locale.KOREA)
        })
    }

    @Test fun typingFileIncludesEveryKeyboardAndDeviceString() {
        // KoreanSettingsCommonTest checks uniqueness, values and formats across all ko files.
        // Other settings groups will share typing.xml.
        val file = listOf("src/main/res", "app/src/main/res")
            .map { File(it, "values-ko/typing.xml") }.first { it.isFile }
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(file).getElementsByTagName("string")
        val names = (0 until nodes.length).mapTo(mutableSetOf()) {
            nodes.item(it).attributes.getNamedItem("name").nodeValue
        }
        val missing = deviceIds - names
        assertTrue("Missing from typing.xml: $missing", missing.isEmpty())
    }

    @Test fun devicePagesAndLayoutChoicesUseTheSelectedLanguage() {
        for ((id, english, korean) in listOf(
            Triple(R.string.hardware_keyboards_title, "Built-in Keyboards", "내장 키보드"),
            Triple(R.string.virtual_keyboard_behaviour_title, "On-screen Keyboard", "화면 키보드"),
            Triple(R.string.keyboard_switching_auto_title, "Automatic keyboard switching", "키보드 자동 전환"),
            Triple(R.string.clicks_firmware_updates_title, "Firmware updates", "펌웨어 업데이트"),
            Triple(R.string.software_keyboard_key_correction_title, "Key correction", "키 터치 보정"),
            Triple(R.string.software_keyboard_nearest_key_touch_title, "Nearest key touch", "가까운 키로 입력"),
            Triple(R.string.software_keyboard_layout_style_extended_iso, "Extended ISO", "확장 ISO"),
            Triple(R.string.software_keyboard_layout_style_full_ansi, "Full ANSI", "전체 ANSI"),
            Triple(R.string.software_keyboard_layout_style_full_iso, "Full ISO", "전체 ISO")
        )) {
            assertEquals(english, app.getString(id))
            assertEquals(korean, ko.getString(id))
        }
        assertEquals("Ctrl을 누르고 있는 동안 네비게이션(Nav) 모드 사용", ko.getString(R.string.nav_mode_ctrl_hold_title))
        assertTrue(ko.getString(R.string.keyboard_custom_profiles_binding_description).contains("개발 중"))
        assertTrue(ko.getString(R.string.clicks_all_key_mappings_description).contains("개발 중"))
    }

    @Test fun calibrationPreservesSignedOffsetsAndTheThreeErrorRates() {
        assertEquals("A: 가로 +1.5 mm, 세로 -2.0 mm(터치 32회)",
            ko.getString(R.string.key_correction_offset_row, "A", 1.5f, -2f, 32))
        assertEquals("터치 200회 검증 결과 · 오입력률: 터치 영역 판정 12.5 % · 보정값 미적용 8.0 % · 보정값 적용 5.5 %",
            ko.getString(R.string.key_correction_validation, 200, 12.5f, 8f, 5.5f))
    }

    @Test fun clicksDistinguishesBatteryLevelsGainsAndLastKnownValues() {
        assertEquals("키보드 잔량 80%(실시간)", ko.getString(R.string.clicks_charging_reserve_soc_live, 80))
        assertEquals("키보드 잔량 80%(마지막 확인)", ko.getString(R.string.clicks_charging_reserve_soc_last_known, 80))
        assertEquals("키보드 잔량 80%, 휴대전화 잔량 25%, 예비 잔량까지 키보드 40포인트 ≈ 휴대전화 +12포인트",
            ko.getString(R.string.clicks_charging_reserve_projection_live, 80, 25, 40, 12))
        assertEquals("키보드 잔량 80%(마지막 확인), 예비 잔량까지 키보드 40포인트 ≈ 휴대전화 +12포인트",
            ko.getString(R.string.clicks_charging_reserve_projection_last_known_without_phone, 80, 40, 12))
        assertEquals("키보드 잔량 80%, 예비 잔량까지 40포인트, 보정 측정 2/3회, 키보드 잔량 변화 8/20포인트",
            ko.getString(R.string.clicks_charging_reserve_calibration_live, 80, 40, 2, 3, 8, 20))
        val automation = ko.getString(R.string.clicks_charging_automation_description)
        for (condition in listOf("시작 기준 이하", "예비 잔량보다 많으면", "중지 기준 이상", "예비 잔량 이하")) {
            assertTrue(condition, automation.contains(condition))
        }
    }

    @Test fun clicksFirmwareAndGattMessagesKeepTheirDeviceContext() {
        assertEquals("키보드 조명 및 밝기(0–100%)", ko.getString(R.string.clicks_backlight_description))
        assertTrue(ko.getString(R.string.clicks_firmware_updates_install_app).contains("Google Play에서 Clicks 앱"))
        assertTrue(ko.getString(R.string.clicks_firmware_updates_open_app).contains("Clicks 앱"))
        assertTrue(ko.getString(R.string.clicks_firmware_status_update_required, "1.0.8").contains("1.0.9 이상"))
        assertEquals("연결됨, 슬롯 2, 펌웨어 1.0.9, 키보드 배터리 89%",
            ko.getString(R.string.clicks_device_status_with_firmware_and_battery, "2", "1.0.9", "89"))
        assertEquals("Clicks Power Keyboard 연결이 끊어졌습니다(GATT 19).",
            ko.getString(R.string.clicks_gatt_error_disconnected, 19))
        assertTrue(ko.getString(R.string.clicks_host_name_limit).contains("UTF-8 기준 최대 30바이트"))
        assertEquals("여는 대괄호", ko.getString(R.string.clicks_number_preset_left_bracket))
        assertEquals("닫는 대괄호", ko.getString(R.string.clicks_number_preset_right_bracket))
    }

    @Test fun backlightMessagesDistinguishPermissionRecoveryAndUnconfirmedWrites() {
        assertTrue(ko.getString(R.string.keyboard_backlight_shizuku_not_running).contains("Shizuku를 시작"))
        assertTrue(ko.getString(R.string.keyboard_backlight_shizuku_not_authorized).contains("권한"))
        assertEquals("이 기능을 끄면 자동 꺼짐 시간이 이전 설정인 2.5초로 돌아갑니다.",
            ko.getString(R.string.keyboard_backlight_restore_timeout, "2.5"))
        assertTrue(ko.getString(R.string.keyboard_backlight_outcome_read_failed).contains("아무것도 변경하지 않았습니다"))
        val uncertain = ko.getString(R.string.keyboard_backlight_outcome_uncertain)
        assertTrue(uncertain.contains("나중에 적용"))
        assertTrue(uncertain.contains("이전 자동 꺼짐 시간은 저장"))
        assertTrue(uncertain.contains("휴대전화를 다시 시작"))
    }

    private fun finds(query: String, id: String) = SettingLinkRegistry.search(ko, query).any { it.id == id }

    @Test fun koreanAndEnglishKeywordsFindTheIntendedDeviceRows() {
        for ((id, queries) in mapOf(
            SettingLinkIds.KEYBOARDS_DEVICES_KEYBOARD_ACCESSORIES to listOf("커버", "cover"),
            SettingLinkIds.KEYBOARDS_DEVICES_BUILT_IN_KEYBOARDS to listOf("물리 키보드", "layouts"),
            SettingLinkIds.KEYBOARDS_DEVICES_ON_SCREEN_KEYBOARD to listOf("가상 키보드", "software keyboard"),
            "on_screen.key_hints" to listOf("보조 각인", "길게 누르기 SYM", "corner labels"),
            "on_screen.key_correction" to listOf("키 터치 보정"),
            "clicks.firmware_updates" to listOf("펌웨어 업데이트")
        )) {
            for (query in queries) assertTrue("$query → $id", finds(query, id))
        }
        assertEquals(KeyboardsDevicesDestination.OnScreen,
            requireNotNull(SettingLinkRegistry.byId("on_screen.key_hints")).route.keyboardsDevicesDestination)
        assertEquals(KeyboardsDevicesDestination.PowerKeyboard,
            requireNotNull(SettingLinkRegistry.byId("clicks.firmware_updates")).route.keyboardsDevicesDestination)
    }

    @Test fun koreanSearchRespectsSettingsDeviceAndBuildConditions() {
        for (enabled in listOf(false, true)) {
            SettingsManager.setSoftwareKeyboardLongPressLayerPopupEnabled(ko, enabled)
            SettingsManager.setNavModeEnabled(ko, enabled)
            assertEquals(enabled, finds("키 아래에 레이어 팝업", "on_screen.layer_popup_below"))
            assertEquals(enabled, finds("Ctrl 네비게이션", "nav_mode.ctrl_hold"))
        }
        assertEquals(BuildConfig.ENABLE_ACCESSIBILITY_SERVICE, finds("런처 버튼", "clicks.buttons.launcher_button"))
        assertEquals(KeyboardBacklightFeature.isOffered(ko),
            finds("화면에 맞춰 백라이트 켜기", "hardware.keyboard_backlight_follows_display"))
    }

    private val deviceIds = setOf(
        "alt_key_editor_blank_profile_description",
        "alt_key_editor_blank_profile_title",
        "alt_key_editor_clone_profile_description",
        "alt_key_editor_clone_profile_title",
        "alt_key_editor_create_section",
        "alt_key_editor_mappings_description",
        "alt_key_editor_mappings_title",
        "alt_key_editor_matching_description",
        "alt_key_editor_matching_title",
        "alt_key_editor_scope_section",
        "alt_key_editor_stub_description",
        "alt_key_editor_summary",
        "alt_key_editor_title",
        "alt_key_editor_transfer_description",
        "alt_key_editor_transfer_title",
        "clicks_all_key_mappings_description",
        "clicks_all_key_mappings_title",
        "clicks_alt_button_hardware_description",
        "clicks_alt_button_title",
        "clicks_alt_native_action",
        "clicks_alt_native_description",
        "clicks_apply",
        "clicks_backlight_brightness_title",
        "clicks_backlight_description",
        "clicks_backlight_timeout_dialog_title",
        "clicks_backlight_title",
        "clicks_binding_alt_output_description",
        "clicks_binding_category_function",
        "clicks_binding_category_key",
        "clicks_binding_category_original",
        "clicks_binding_category_plektra_shortcut",
        "clicks_binding_category_shortcut",
        "clicks_binding_custom_description",
        "clicks_binding_shortcut_description",
        "clicks_bluetooth_permission_continue",
        "clicks_bluetooth_permission_description",
        "clicks_bluetooth_permission_not_now",
        "clicks_bluetooth_permission_title",
        "clicks_button_binding_applying",
        "clicks_button_binding_failure",
        "clicks_button_binding_last_known",
        "clicks_button_binding_pending",
        "clicks_button_binding_reading",
        "clicks_button_binding_success",
        "clicks_button_bindings_description",
        "clicks_button_bindings_screen_description",
        "clicks_button_bindings_title",
        "clicks_button_mode_alt_description",
        "clicks_button_mode_native",
        "clicks_button_mode_native_description",
        "clicks_button_mode_open_plektra",
        "clicks_button_mode_open_plektra_description",
        "clicks_button_mode_quick_launcher_description",
        "clicks_button_mode_sym_description",
        "clicks_button_mode_tab_description",
        "clicks_button_mode_toggle_emoji_picker",
        "clicks_button_mode_toggle_emoji_picker_description",
        "clicks_button_mode_toggle_keyboard_mode",
        "clicks_button_mode_toggle_keyboard_mode_description",
        "clicks_charging_automation_description",
        "clicks_charging_automation_title",
        "clicks_charging_connection_boundary_description",
        "clicks_charging_reserve_calibration_last_known",
        "clicks_charging_reserve_calibration_live",
        "clicks_charging_reserve_projection_last_known",
        "clicks_charging_reserve_projection_last_known_without_phone",
        "clicks_charging_reserve_projection_live",
        "clicks_charging_reserve_projection_live_without_phone",
        "clicks_charging_reserve_soc_last_known",
        "clicks_charging_reserve_soc_last_known_unavailable",
        "clicks_charging_reserve_soc_live",
        "clicks_charging_reserve_soc_live_unavailable",
        "clicks_charging_reserve_title",
        "clicks_charging_start_title",
        "clicks_charging_stop_title",
        "clicks_close_input_on_disconnect_description",
        "clicks_close_input_on_disconnect_title",
        "clicks_cursor_mode_description",
        "clicks_cursor_mode_help",
        "clicks_cursor_mode_title",
        "clicks_device_status_connected",
        "clicks_device_status_disconnected",
        "clicks_device_status_firmware_permission",
        "clicks_device_status_last_known",
        "clicks_device_status_title",
        "clicks_device_status_with_battery",
        "clicks_device_status_with_firmware",
        "clicks_device_status_with_firmware_and_battery",
        "clicks_firmware_minimum_description",
        "clicks_firmware_status_supported",
        "clicks_firmware_status_title",
        "clicks_firmware_status_update_required",
        "clicks_firmware_updates_install_app",
        "clicks_firmware_updates_open_app",
        "clicks_firmware_updates_title",
        "clicks_function_dictation",
        "clicks_function_dictation_description",
        "clicks_function_language_switch",
        "clicks_function_language_switch_description",
        "clicks_gatt_error_connect_start",
        "clicks_gatt_error_connection_timeout",
        "clicks_gatt_error_control_service",
        "clicks_gatt_error_disconnected",
        "clicks_gatt_error_not_bonded",
        "clicks_gatt_error_notifications",
        "clicks_gatt_error_operation_timeout",
        "clicks_gatt_error_services",
        "clicks_gatt_identity_title",
        "clicks_gatt_identity_value",
        "clicks_host_name_dialog_title",
        "clicks_host_name_label",
        "clicks_host_name_limit",
        "clicks_host_name_unnamed",
        "clicks_host_slot_active_label",
        "clicks_host_slot_label",
        "clicks_host_slots_description",
        "clicks_host_slots_none",
        "clicks_host_slots_title",
        "clicks_host_slots_value",
        "clicks_idle_timeout_dialog_title",
        "clicks_launcher_button_hardware_description",
        "clicks_launcher_button_title",
        "clicks_launcher_interception_disabled",
        "clicks_launcher_interception_enabled",
        "clicks_launcher_interception_title",
        "clicks_launcher_native_action",
        "clicks_launcher_native_description",
        "clicks_manual_wireless_charging_description",
        "clicks_manual_wireless_charging_title",
        "clicks_microphone_button_hardware_description",
        "clicks_microphone_button_title",
        "clicks_microphone_native_action",
        "clicks_microphone_native_description",
        "clicks_minutes_value",
        "clicks_number_preset_left_bracket",
        "clicks_number_preset_media_next",
        "clicks_number_preset_media_previous",
        "clicks_number_preset_play_pause",
        "clicks_number_preset_right_bracket",
        "clicks_number_preset_volume_down",
        "clicks_number_preset_volume_mute",
        "clicks_number_preset_volume_up",
        "clicks_number_row_description",
        "clicks_number_row_input_mode_adjacent",
        "clicks_number_row_input_mode_any",
        "clicks_number_row_input_mode_description",
        "clicks_number_row_input_mode_ignore_all",
        "clicks_number_row_input_mode_long_press",
        "clicks_number_row_input_mode_normal",
        "clicks_number_row_input_mode_title",
        "clicks_number_row_repeat_description",
        "clicks_number_row_repeat_title",
        "clicks_number_row_title",
        "clicks_overlapping_keys_mode_adjacent",
        "clicks_overlapping_keys_mode_all",
        "clicks_overlapping_keys_mode_off",
        "clicks_power_keyboard_description",
        "clicks_recommended_settings_description",
        "clicks_recommended_settings_failure",
        "clicks_recommended_settings_success",
        "clicks_recommended_settings_title",
        "clicks_red_button_hardware_description",
        "clicks_red_button_title",
        "clicks_red_native_action",
        "clicks_red_native_description",
        "clicks_release_order_description",
        "clicks_release_order_title",
        "clicks_remap_custom_value",
        "clicks_remap_native_number_action",
        "clicks_seconds_value",
        "clicks_section_automation",
        "clicks_section_backlight_power",
        "clicks_section_device",
        "clicks_section_key_mappings",
        "clicks_section_keyboard_behavior",
        "clicks_section_wireless_charging",
        "clicks_show_keyboard_only_with_text_focus_description",
        "clicks_show_keyboard_only_with_text_focus_title",
        "clicks_soft_return_description",
        "clicks_soft_return_help",
        "clicks_soft_return_title",
        "clicks_sticky_alt_description",
        "clicks_sticky_alt_help",
        "clicks_sticky_alt_title",
        "clicks_sticky_shift_description",
        "clicks_sticky_shift_help",
        "clicks_sticky_shift_title",
        "hardware_keyboard_behavior_title",
        "hardware_keyboard_curated_profiles_title",
        "hardware_keyboard_custom_profiles_empty",
        "hardware_keyboard_custom_profiles_title",
        "hardware_keyboard_detected_device_title",
        "hardware_keyboard_device_bound",
        "hardware_keyboard_profile_select_label",
        "hardware_keyboards_description",
        "hardware_keyboards_title",
        "hardware_keypad_auto_open_description",
        "hardware_keypad_auto_open_title",
        "key_correction_calibration_explanation",
        "key_correction_no_profiles",
        "key_correction_offset_row",
        "key_correction_offsets_disabled",
        "key_correction_offsets_enabled",
        "key_correction_offsets_unvalidated",
        "key_correction_open_calibration",
        "key_correction_open_training",
        "key_correction_profile_summary",
        "key_correction_reset",
        "key_correction_reset_done",
        "key_correction_validation",
        "keyboard_accessory_clicks_connected",
        "keyboard_accessory_clicks_disconnected",
        "keyboard_backlight_check_again",
        "keyboard_backlight_firmware_changed",
        "keyboard_backlight_follows_display_description",
        "keyboard_backlight_follows_display_title",
        "keyboard_backlight_last_read",
        "keyboard_backlight_open_system_settings",
        "keyboard_backlight_outcome_no_original",
        "keyboard_backlight_outcome_read_failed",
        "keyboard_backlight_outcome_record_failed",
        "keyboard_backlight_outcome_service_unverified",
        "keyboard_backlight_outcome_uncertain",
        "keyboard_backlight_outcome_unrestorable",
        "keyboard_backlight_outcome_write_failed",
        "keyboard_backlight_read_at",
        "keyboard_backlight_restore_light_off",
        "keyboard_backlight_restore_timeout",
        "keyboard_backlight_section_title",
        "keyboard_backlight_shizuku_allow",
        "keyboard_backlight_shizuku_not_authorized",
        "keyboard_backlight_shizuku_not_running",
        "keyboard_backlight_state_off_light_disabled",
        "keyboard_backlight_state_off_timeout",
        "keyboard_backlight_state_on",
        "keyboard_backlight_state_reading",
        "keyboard_backlight_state_unknown",
        "keyboard_backlight_system_settings_unavailable",
        "keyboard_currency_symbol_description",
        "keyboard_currency_symbol_title",
        "keyboard_custom_profiles_binding_description",
        "keyboard_profile_option_auto",
        "keyboard_profile_option_clicks_power_converted",
        "keyboard_profile_override_auto_description",
        "keyboard_profile_override_manual_description",
        "keyboard_source_active",
        "keyboard_source_device_bound",
        "keyboard_source_device_bound_detected",
        "keyboard_source_on_screen",
        "keyboard_source_physical",
        "keyboard_source_standby",
        "keyboard_sources_section_title",
        "keyboard_switching_auto_description",
        "keyboard_switching_auto_title",
        "keyboard_switching_current_title",
        "keyboard_switching_override_description",
        "keyboard_switching_override_nav",
        "keyboard_switching_override_shortcut",
        "keyboard_switching_section_title",
        "keyboard_switching_shortcut_unassigned",
        "keyboard_switching_status_built_in",
        "keyboard_switching_status_clicks",
        "keyboard_switching_status_no_physical",
        "keyboard_switching_status_override_hardware",
        "keyboard_switching_status_override_virtual",
        "keyboard_switching_status_virtual",
        "kw_keyboards_devices_accessories",
        "kw_keyboards_devices_built_in",
        "kw_keyboards_devices_on_screen",
        "kw_on_screen_key_hints",
        "nav_mode_ctrl_hold_title",
        "on_screen_keyboard_section_appearance",
        "on_screen_keyboard_section_layout",
        "on_screen_keyboard_section_touch",
        "software_ctrl_shortcut_corner_icons",
        "software_ctrl_shortcut_display_description",
        "software_ctrl_shortcut_display_title",
        "software_ctrl_shortcut_icons_corner_letters",
        "software_ctrl_shortcut_icons_letters",
        "software_ctrl_shortcut_letters_only",
        "software_keyboard_emoji_page_in_cycle_description",
        "software_keyboard_emoji_page_in_cycle_title",
        "software_keyboard_key_correction_description",
        "software_keyboard_key_correction_title",
        "software_keyboard_key_hints_description",
        "software_keyboard_key_hints_title",
        "software_keyboard_layout_style_description",
        "software_keyboard_layout_style_extended_iso",
        "software_keyboard_layout_style_full_ansi",
        "software_keyboard_layout_style_full_iso",
        "software_keyboard_layout_style_title",
        "software_keyboard_left_modifier_key_title",
        "software_keyboard_long_press_layer_popup_below_key_description",
        "software_keyboard_long_press_layer_popup_below_key_title",
        "software_keyboard_long_press_layer_popup_description",
        "software_keyboard_long_press_layer_popup_title",
        "software_keyboard_mode_toggle_toasts_description",
        "software_keyboard_mode_toggle_toasts_title",
        "software_keyboard_modifier_keys_title",
        "software_keyboard_nearest_key_touch_description",
        "software_keyboard_nearest_key_touch_title",
        "software_keyboard_number_row_description",
        "software_keyboard_number_row_title",
        "software_keyboard_right_modifier_key_title",
        "software_keyboard_theme_link_description",
        "software_keyboard_theme_link_title",
        "titan2_layout_description",
        "titan2_layout_title",
        "typing_training_calibration_done",
        "typing_training_calibration_run",
        "virtual_keyboard_behaviour_title"
    )
}
