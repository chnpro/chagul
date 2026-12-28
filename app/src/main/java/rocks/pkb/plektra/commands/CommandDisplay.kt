package rocks.pkb.plektra.commands

import android.content.Context
import androidx.annotation.StringRes
import rocks.pkb.plektra.R
import rocks.pkb.plektra.SettingsManager

// Presentation only. Never put these strings in CommandTarget, the registry or a saved shortcut.
private data class CommandText(@StringRes val title: Int?, @StringRes val subtitle: Int?)

private val fixedText = mapOf(
    CommandSourceId.AppActions to mapOf(
        "niagara.search" to CommandText(R.string.command_title_niagara_search, null),
        "niagara.agenda" to CommandText(R.string.command_title_niagara_agenda, null),
        "tasker.select_task" to CommandText(R.string.command_title_tasker_select_task, null),
        "tasker.preferences" to CommandText(R.string.command_title_tasker_preferences, null),
        "tasker.create_shortcut" to CommandText(R.string.command_title_tasker_create_shortcut, null),
        "homeassistant.navigate" to CommandText(R.string.command_title_homeassistant_navigate, null),
        "homeassistant.voice_command" to CommandText(R.string.command_title_homeassistant_voice_command, null),
    ),
    CommandSourceId.Plektra to mapOf(
        "plektra.quick_launcher" to CommandText(null, R.string.command_detail_search),
        "plektra.main" to CommandText(null, R.string.command_detail_open_settings),
        "plektra.toggle_software_keyboard_mode" to CommandText(R.string.clicks_button_mode_toggle_keyboard_mode, R.string.command_detail_toggle),
    ),
    CommandSourceId.DeviceControl to mapOf(
        "device.home" to CommandText(R.string.command_title_device_home, R.string.app_appearance_mode_system),
        "device.media.play_pause" to CommandText(R.string.nav_mode_action_media_play_pause, R.string.nav_mode_category_media),
        "device.media.previous" to CommandText(R.string.nav_mode_desc_media_previous, R.string.nav_mode_category_media),
        "device.media.next" to CommandText(R.string.nav_mode_desc_media_next, R.string.nav_mode_category_media),
        "device.volume.up" to CommandText(R.string.clicks_number_preset_volume_up, R.string.command_detail_audio),
        "device.volume.down" to CommandText(R.string.clicks_number_preset_volume_down, R.string.command_detail_audio),
        "device.volume.mute" to CommandText(R.string.command_title_device_volume_mute, R.string.command_detail_audio),
        "device.brightness.up" to CommandText(R.string.command_title_device_brightness_up, R.string.command_detail_display),
        "device.brightness.down" to CommandText(R.string.command_title_device_brightness_down, R.string.command_detail_display),
        "device.shade.notifications" to CommandText(R.string.command_title_device_shade_notifications, R.string.app_appearance_mode_system),
        "device.shade.quick_settings" to CommandText(R.string.command_title_device_shade_quick_settings, R.string.app_appearance_mode_system),
        "settings.android.main" to CommandText(R.string.settings_title, R.string.settings_title),
        "settings.android.apps" to CommandText(R.string.setting_link_quick_launcher_source_apps, R.string.settings_title),
        "settings.android.default_apps" to CommandText(R.string.command_title_settings_android_default_apps, R.string.settings_title),
        "settings.android.input_method" to CommandText(R.string.command_title_settings_android_input_method, R.string.settings_title),
        "settings.android.accessibility" to CommandText(R.string.settings_category_accessibility, R.string.settings_title),
        "settings.android.language_input" to CommandText(R.string.command_title_settings_android_language_input, R.string.settings_title),
        "settings.android.bluetooth" to CommandText(R.string.command_title_settings_android_bluetooth, R.string.settings_title),
        "settings.android.wifi" to CommandText(null, R.string.settings_title),
        "settings.android.internet_panel" to CommandText(R.string.command_title_settings_android_internet_panel, R.string.command_detail_panel),
        "settings.android.display" to CommandText(R.string.command_title_settings_android_display, R.string.settings_title),
        "settings.unihertz.keyboard_backlight" to CommandText(R.string.keyboard_backlight_section_title, R.string.settings_title),
        "settings.android.sound" to CommandText(R.string.settings_category_sounds, R.string.settings_title),
        "settings.android.nfc" to CommandText(null, R.string.settings_title),
        "settings.android.battery" to CommandText(R.string.command_title_settings_android_battery, R.string.settings_title),
        "settings.android.notifications" to CommandText(R.string.typing_sound_output_notification, R.string.settings_title),
        "settings.android.plektra_notifications" to CommandText(R.string.command_title_settings_android_plektra_notifications, R.string.settings_title),
    ),
    CommandSourceId.NavActions to mapOf(
        "nav.keycode.DPAD_UP" to CommandText(R.string.nav_mode_desc_dpad_up, R.string.nav_mode_title),
        "nav.keycode.DPAD_DOWN" to CommandText(R.string.nav_mode_desc_dpad_down, R.string.nav_mode_title),
        "nav.keycode.DPAD_LEFT" to CommandText(R.string.nav_mode_desc_dpad_left, R.string.nav_mode_title),
        "nav.keycode.DPAD_RIGHT" to CommandText(R.string.nav_mode_desc_dpad_right, R.string.nav_mode_title),
        "nav.keycode.TAB" to CommandText(null, R.string.nav_mode_title),
        "nav.keycode.MOVE_HOME" to CommandText(R.string.nav_mode_desc_move_home, R.string.nav_mode_title),
        "nav.keycode.MOVE_END" to CommandText(R.string.nav_mode_desc_move_end, R.string.nav_mode_title),
        "nav.keycode.PAGE_UP" to CommandText(R.string.nav_mode_desc_page_up, R.string.nav_mode_title),
        "nav.keycode.PAGE_DOWN" to CommandText(R.string.nav_mode_desc_page_down, R.string.nav_mode_title),
        "nav.keycode.ESCAPE" to CommandText(null, R.string.nav_mode_title),
        "nav.keycode.DPAD_CENTER" to CommandText(R.string.nav_mode_desc_dpad_center, R.string.nav_mode_title),
        "nav.keycode.FORWARD_DEL" to CommandText(R.string.nav_mode_desc_forward_del, R.string.nav_mode_title),
        "nav.action.copy" to CommandText(R.string.nav_mode_action_copy, R.string.nav_mode_action),
        "nav.action.paste" to CommandText(R.string.nav_mode_action_paste, R.string.nav_mode_action),
        "nav.action.cut" to CommandText(R.string.nav_mode_action_cut, R.string.nav_mode_action),
        "nav.action.undo" to CommandText(R.string.nav_mode_action_undo, R.string.nav_mode_action),
        "nav.action.select_all" to CommandText(R.string.nav_mode_desc_select_all, R.string.nav_mode_action),
        "nav.action.expand_selection_left" to CommandText(R.string.nav_mode_desc_expand_selection_left, R.string.nav_mode_action),
        "nav.action.expand_selection_right" to CommandText(R.string.nav_mode_desc_expand_selection_right, R.string.nav_mode_action),
        "nav.action.move_word_left" to CommandText(R.string.nav_mode_desc_move_word_left, R.string.nav_mode_action),
        "nav.action.move_word_right" to CommandText(R.string.nav_mode_desc_move_word_right, R.string.nav_mode_action),
        "nav.action.expand_selection_word_left" to CommandText(R.string.nav_mode_desc_expand_selection_word_left, R.string.nav_mode_action),
        "nav.action.expand_selection_word_right" to CommandText(R.string.nav_mode_desc_expand_selection_word_right, R.string.nav_mode_action),
        "nav.action.page_start" to CommandText(R.string.nav_mode_desc_page_start, R.string.nav_mode_action),
        "nav.action.page_end" to CommandText(R.string.nav_mode_desc_page_end, R.string.nav_mode_action),
        "nav.action.toggle_minimal_ui" to CommandText(R.string.nav_mode_desc_toggle_minimal_ui, R.string.nav_mode_action),
        "nav.action.media_play_pause" to CommandText(R.string.nav_mode_action_media_play_pause, R.string.nav_mode_action),
        "nav.action.media_previous" to CommandText(R.string.nav_mode_desc_media_previous, R.string.nav_mode_action),
        "nav.action.media_next" to CommandText(R.string.nav_mode_desc_media_next, R.string.nav_mode_action),
    ),
)

// Ctrl mappings store only an ID. Resolve bundled names without enumerating installed
// applications or looking at user-provided labels. App IDs have a separate app: namespace.
internal fun ctrlCommandDescriptionRes(id: String): Int? = when (id) {
    PlektraCommandSource.COMMAND_QUICK_LAUNCHER -> R.string.quick_launcher_provider_plektra
    PlektraCommandSource.COMMAND_MAIN_ACTIVITY -> R.string.app_name
    else -> fixedText.values.firstNotNullOfOrNull { it[id]?.title }
}

private fun Context.isKoreanDisplay() = resources.configuration.locales[0].language == "ko"

private fun Context.commandText(source: CommandSourceId?, id: String?): CommandText? {
    if (source == null || id == null || !isKoreanDisplay()) return null
    return fixedText[source]?.get(id)
}

internal fun CommandSourceId.displayName(context: Context): String {
    if (!context.isKoreanDisplay()) return displayLabel
    return when (this) {
        CommandSourceId.Apps -> context.getString(R.string.setting_link_quick_launcher_source_apps)
        CommandSourceId.Plektra -> displayLabel
        CommandSourceId.AppActions -> context.getString(R.string.setting_link_quick_launcher_source_appactions)
        CommandSourceId.DeviceControl -> context.getString(R.string.setting_link_quick_launcher_source_devicecontrol)
        CommandSourceId.NavActions -> context.getString(R.string.setting_link_quick_launcher_source_navactions)
    }
}

internal fun CommandTarget.displayTitle(context: Context): String =
    context.commandText(source, id)?.title?.let(context::getString) ?: label

internal fun CommandTarget.displaySubtitle(context: Context): String =
    context.commandText(source, id)?.subtitle?.let(context::getString) ?: subtitle ?: source.displayName(context)

internal fun SettingsManager.LauncherShortcut.displayTitle(context: Context): String? {
    if (type != SettingsManager.LauncherShortcut.TYPE_COMMAND) return commandTitle
    val source = CommandSourceId.fromStorageValue(commandSource)
    if (source == CommandSourceId.Plektra) {
        when (commandId) {
            PlektraCommandSource.COMMAND_QUICK_LAUNCHER -> return context.getString(R.string.quick_launcher_provider_plektra)
            PlektraCommandSource.COMMAND_MAIN_ACTIVITY -> return context.getString(R.string.app_name)
        }
    }
    if (source == CommandSourceId.DeviceControl && commandId == "settings.android.plektra_notifications") {
        return context.getString(R.string.command_title_settings_android_plektra_notifications)
    }
    return context.commandText(source, commandId)?.title?.let(context::getString) ?: commandTitle
}
