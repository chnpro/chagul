package rocks.pkb.plektra

import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import java.text.Normalizer
import java.util.Locale

/**
 * Stable identifiers for addressable settings entries. They are the path segment
 * of internal settings navigation and must never change once shipped.
 */
object SettingLinkIds {
    // Main screen navigation rows
    const val MAIN_KEYBOARDS_DEVICES = "main.keyboards_devices"
    const val MAIN_MODIFIERS = "main.modifiers"
    const val MAIN_CUSTOM_INPUT_STYLES = "main.custom_input_styles"
    const val MAIN_TEXT_INPUT = "main.text_input"
    const val MAIN_AUTO_CORRECTION = "main.auto_correction"
    const val MAIN_KEYBOARD_THEME = "main.keyboard_theme"
    const val MAIN_APP_APPEARANCE = "main.app_appearance"
    const val MAIN_APP_LANGUAGE = "main.app_language"
    const val MAIN_STATUS_BAR_BUTTONS = "main.status_bar_buttons"
    const val MAIN_CUSTOMIZATION = "main.customization"
    const val MAIN_LAUNCHER_SHORTCUTS = "main.launcher_shortcuts"
    const val MAIN_NAV_MODE = "main.nav_mode"
    const val MAIN_APP_ENTER_BEHAVIOR = "main.app_enter_behavior"
    const val MAIN_ADVANCED = "main.advanced"
    const val MAIN_ACCESSIBILITY = "main.accessibility"
    const val MAIN_ABOUT = "main.about"

    // App appearance
    const val CUSTOMIZATION_APP_ICON = "customization.app_icon"
    const val APP_APPEARANCE_THEME_MODE = "app_appearance.theme_mode"
    const val APP_APPEARANCE_DARK_SURFACE = "app_appearance.dark_surface"
    const val APP_APPEARANCE_DYNAMIC_COLOR = "app_appearance.dynamic_color"
    const val APP_APPEARANCE_KOREAN_DESCRIPTION_SIZE = "app_appearance.korean_description_size"
    const val APP_APPEARANCE_SETTINGS_STYLE = "app_appearance.settings_style"
    const val APP_APPEARANCE_SETTINGS_FULLSCREEN = "app_appearance.settings_fullscreen"

    // Text input screen
    const val TEXT_INPUT_TEXT_EXPANSION = "text_input.text_expansion"
    const val TEXT_INPUT_AUTO_CAPITALIZE = "text_input.auto_capitalize"
    const val TEXT_INPUT_AUTO_CAPITALIZE_RESPECT_MANUAL_SHIFT_OFF =
        "text_input.auto_capitalize_respect_manual_shift_off"
    const val TEXT_INPUT_AUTO_CAPITALIZE_RESTRICTED_FIELDS =
        "text_input.auto_capitalize_restricted_fields"
    const val TEXT_INPUT_AUTO_CAPITALIZE_AFTER_PERIOD = "text_input.auto_capitalize_after_period"
    const val TEXT_INPUT_DOUBLE_SPACE_TO_PERIOD = "text_input.double_space_to_period"
    const val TEXT_INPUT_HANGUL_DOUBLE_TAP = "text_input.hangul_double_tap"
    const val TEXT_INPUT_HANGUL_DOUBLE_TAP_INTERVAL = "text_input.hangul_double_tap_interval"
    const val TEXT_INPUT_AUTO_SPACE_AFTER_SUGGESTION = "text_input.auto_space_after_suggestion"
    const val TEXT_INPUT_AUTO_SPACE_PUNCTUATION = "text_input.auto_space_punctuation"
    const val TEXT_INPUT_COMMA_SPACE = "text_input.comma_space"
    const val TEXT_INPUT_SPACED_HYPHEN_TO_EN_DASH = "text_input.spaced_hyphen_to_en_dash"
    const val TEXT_INPUT_MID_WORD_QUOTE_TO_APOSTROPHE = "text_input.mid_word_quote_to_apostrophe"
    const val TEXT_INPUT_SMART_QUOTES = "text_input.smart_quotes"
    const val TEXT_INPUT_CLEAR_ALT_ON_SPACE = "text_input.clear_alt_on_space"
    const val TEXT_INPUT_AUTO_SHOW_KEYBOARD = "text_input.auto_show_keyboard"
    const val TEXT_INPUT_AUTO_SHOW_RESPECT_APP_VISIBILITY = "text_input.auto_show_respect_app_visibility"
    const val TEXT_INPUT_SEARCH_BAR_WAITS = "text_input.search_bar_waits"
    const val TEXT_INPUT_EXPERIMENTAL_SMOOTH_CARET = "text_input.experimental_smooth_caret"
    const val TEXT_INPUT_ALT_CTRL_SPEECH_SHORTCUT = "text_input.alt_ctrl_speech_shortcut"
    const val TEXT_INPUT_SHIFT_BACKSPACE_DELETE = "text_input.shift_backspace_delete"
    const val TEXT_INPUT_ALT_BACKSPACE_DELETE = "text_input.alt_backspace_delete"
    const val TEXT_INPUT_BACKSPACE_AT_START_DELETE = "text_input.backspace_at_start_delete"
    const val TEXT_INPUT_DELETE_NAV_MODE = "text_input.delete_nav_mode"

    // Keyboards & devices screen
    const val KEYBOARDS_DEVICES_KEYBOARD_SWITCHING_AUTO = "keyboards_devices.keyboard_switching_auto"
    const val KEYBOARDS_DEVICES_KEYBOARD_SWITCHING_SHORTCUT =
        "keyboards_devices.keyboard_switching_shortcut"
    const val KEYBOARDS_DEVICES_TOGGLE_TOASTS = "keyboards_devices.toggle_toasts"
    const val KEYBOARDS_DEVICES_ON_SCREEN_KEYBOARD = "keyboards_devices.on_screen_keyboard"
    const val KEYBOARDS_DEVICES_BUILT_IN_KEYBOARDS = "keyboards_devices.built_in_keyboards"
    const val KEYBOARDS_DEVICES_KEYBOARD_ACCESSORIES = "keyboards_devices.keyboard_accessories"

    // Auto-correction category screen
    const val AUTO_CORRECTION_TEXT_REPLACEMENTS = "auto_correction.text_replacements"
    const val AUTO_CORRECTION_LANGUAGES = "auto_correction.languages"
    const val AUTO_CORRECTION_AUTO_REPLACE = "auto_correction.auto_replace"
    const val AUTO_CORRECTION_MAX_DISTANCE = "auto_correction.max_distance"
    const val AUTO_CORRECTION_USER_DICTIONARY = "auto_correction.user_dictionary"
    const val AUTO_CORRECTION_EXPERIMENTAL_SUGGESTIONS = "auto_correction.experimental_suggestions"
    const val AUTO_CORRECTION_SUGGESTIONS = "auto_correction.suggestions"
    const val AUTO_CORRECTION_SUGGESTIONS_PERSONALIZATION = "auto_correction.suggestions_personalization"
    const val AUTO_CORRECTION_ADD_WORD_BUTTON = "auto_correction.add_word_button"
    const val AUTO_CORRECTION_AUTO_LEARN_WORDS = "auto_correction.auto_learn_words"
    const val AUTO_CORRECTION_STARTER_WORDS = "auto_correction.starter_words"
    const val AUTO_CORRECTION_ACCENT_MATCHING = "auto_correction.accent_matching"
    const val AUTO_CORRECTION_KEYBOARD_PROXIMITY = "auto_correction.keyboard_proximity"
    const val AUTO_CORRECTION_EDIT_TYPE_RANKING = "auto_correction.edit_type_ranking"
    const val AUTO_CORRECTION_EXACT_TYPING = "auto_correction.exact_typing"

    // Accessibility screen
    const val ACCESSIBILITY_LIVE_READ = "accessibility.live_read"
    const val ACCESSIBILITY_READ_SECOND_ROW = "accessibility.read_second_row"
    const val KEYBOARD_BAR_HARDWARE_ONLY = "status_bar.hardware_only"
    const val KEYBOARD_BAR_HIDE_IME_CAPTION = "keyboard_bar.hide_ime_caption_bar"
    const val KEYBOARD_BAR_SHARED_ROW_VARIATIONS_FIRST = "keyboard_bar.shared_row_variations_first"
    const val KEYBOARD_BAR_SYSTEM_CONTROLS = "keyboard_bar.system_controls"
    const val ACCESSIBILITY_SUGGESTIONS_DELAY = "accessibility.suggestions_delay"
    const val ACCESSIBILITY_BOUNCE_KEYS = "accessibility.bounce_keys"
    const val ACCESSIBILITY_BOUNCE_KEYS_CHARACTER_KEYS = "accessibility.bounce_keys_character_keys"
    const val ACCESSIBILITY_BOUNCE_KEYS_MODIFIER_KEYS = "accessibility.bounce_keys_modifier_keys"
    const val ACCESSIBILITY_BOUNCE_KEYS_SPACE = "accessibility.bounce_keys_space"
    const val ACCESSIBILITY_BOUNCE_KEYS_ENTER = "accessibility.bounce_keys_enter"
    const val ACCESSIBILITY_BOUNCE_KEYS_BACKSPACE = "accessibility.bounce_keys_backspace"
    const val ACCESSIBILITY_OVERLAPPING_KEYS = "accessibility.overlapping_keys"

    // Advanced screen
    const val ADVANCED_TRACKPAD_GESTURES = "advanced.trackpad_gestures"
    const val ADVANCED_BACKUP = "advanced.backup"
    const val ADVANCED_RESTORE = "advanced.restore"
    const val ADVANCED_SWIPE_INCREMENTAL_THRESHOLD = "advanced.swipe_incremental_threshold"
    const val ADVANCED_SENSITIVE_CLIPBOARD_RETENTION_TIME = "advanced.sensitive_clipboard_retention_time"
    const val ADVANCED_HISTORY = "advanced.history"
    const val ADVANCED_RECENTS = "advanced.clear_recents"
    const val ADVANCED_CLIPBOARD_RETENTION_TIME = "advanced.clipboard_retention_time"
    const val ADVANCED_EXPERIMENTAL_CANDIDATES_VIEW = "advanced.experimental_candidates_view"
    const val ADVANCED_SHOW_TUTORIAL = "advanced.show_tutorial"
    const val ADVANCED_SHOW_RELEASE_NOTES_TUTORIAL = "advanced.show_release_notes_tutorial"
    const val ADVANCED_SHARE_SAVE_FOLDER = "advanced.share_save_folder"
    const val ADVANCED_SHARE_GALLERY_ALBUM = "advanced.share_gallery_album"

    // Trackpad gesture screen
    const val TRACKPAD_GESTURES_ENABLED = "trackpad.gestures_enabled"
    const val TRACKPAD_PROVIDER = "trackpad.provider"
    const val TRACKPAD_SHIZUKU_DEVICE = "trackpad.shizuku_device"
    const val TRACKPAD_SENSITIVITY = "trackpad.sensitivity"
    const val TRACKPAD_SUGGESTION_SWIPE_THRESHOLD = "trackpad.suggestion_swipe_threshold"
    const val TRACKPAD_DELETE_SWIPE_THRESHOLD = "trackpad.delete_swipe_threshold"
    const val TRACKPAD_DEBUG = "trackpad.debug"

    // Modifiers screen
    const val MODIFIERS_LONG_PRESS_MODIFIER = "modifiers.long_press_modifier"
    const val MODIFIERS_LONG_PRESS_THRESHOLD = "modifiers.long_press_threshold"
    const val MODIFIERS_INDICATORS = "modifiers.indicators"
    const val MODIFIERS_SYM_LAYERS = "modifiers.sym_layers"
    const val MODIFIERS_SYM_SHORTCUTS = "modifiers.sym_shortcuts"
    const val MODIFIERS_ALT_BINDING = "modifiers.alt_binding"
    const val MODIFIERS_ALT_KEY_SHORTCUTS = "modifiers.alt_key_shortcuts"
    const val MODIFIERS_CONTROL_NAV_MODE = "modifiers.control_nav_mode"
    const val MODIFIERS_SHIFT_TAP_LATCHES = "modifiers.shift_tap_latches"
    const val MODIFIERS_ALT_TAP_LATCHES = "modifiers.alt_tap_latches"
    const val MODIFIERS_ALT_LATCH_STAYS_ON_SPACE = "modifiers.alt_latch_stays_on_space"
    const val MODIFIERS_CTRL_TAP_LATCHES = "modifiers.ctrl_tap_latches"
    const val MODIFIERS_CTRL_LATCH_STAYS_ON_SPACE = "modifiers.ctrl_latch_stays_on_space"
    const val MODIFIERS_SMART_ALT_OFF = "modifiers.smart_alt_off"
    const val MODIFIERS_SMART_CTRL_OFF = "modifiers.smart_ctrl_off"
    // Custom input styles screen
    const val CUSTOM_LANGUAGE_SWITCH = "custom_input_styles.language_switch"
    const val LANGUAGE_SWITCH_KEY = "custom_input_styles.language_switch_key"
    const val LANGUAGE_SWITCH_FIRST = "custom_input_styles.language_switch_first"
    const val LANGUAGE_SWITCH_SECOND = "custom_input_styles.language_switch_second"
    const val CUSTOM_INPUT_STYLES_LAYOUT_MODE = "custom_input_styles.layout_mode"
    const val CUSTOM_INPUT_STYLES_ALT_SHIFT_LAYOUT_SWITCH =
        "custom_input_styles.alt_shift_layout_switch"
    const val CUSTOM_INPUT_STYLES_ALT_ENTER_LAYOUT_SWITCH =
        "custom_input_styles.alt_enter_layout_switch"
    const val CUSTOM_INPUT_STYLES_CTRL_SPACE_LAYOUT_SWITCH =
        "custom_input_styles.ctrl_space_layout_switch"
    const val CUSTOM_INPUT_STYLES_LAYOUT_SWITCH_TOAST = "custom_input_styles.layout_switch_toast"

    // About screen
    const val ABOUT_SUPPORT_KO_FI = "about.support_ko_fi"
    const val ABOUT_SUPPORT_OPEN_COLLECTIVE = "about.support_open_collective"
    const val ABOUT_PLEKTRA_GITHUB = "about.plektra_github"

    // Keyboard theme editor (customization sub-screen): behaviour toggles and
    // the aggregated LED colors. Individual color picker fields stay
    // unregistered by design.
    const val KEYBOARD_THEME_TOGGLE_SHOW_LEDS = "keyboard_theme.toggle_show_leds"
    const val KEYBOARD_THEME_TOGGLE_DISTRIBUTE_SPACING = "keyboard_theme.toggle_distribute_spacing"
    const val KEYBOARD_THEME_TOGGLE_ORTHOLINEAR = "keyboard_theme.toggle_ortholinear"
    const val KEYBOARD_THEME_TOGGLE_ATTACH_POPUP = "keyboard_theme.toggle_attach_popup"
    const val KEYBOARD_THEME_TOGGLE_POPUP_TAIL = "keyboard_theme.toggle_popup_tail"
    const val KEYBOARD_THEME_TOGGLE_PREVIEW_ON_HOLD = "keyboard_theme.toggle_preview_on_hold"
    const val KEYBOARD_THEME_TOGGLE_CHARACTER_PICKER = "keyboard_theme.toggle_character_picker"
    const val KEYBOARD_THEME_LED_COLORS = "keyboard_theme.led_colors"

    // Modifier indicator chips (rendered on the modifiers screen)
    const val MODIFIERS_INDICATOR_BOTTOM_STRIP = "modifiers.indicator_bottom_strip"
    const val MODIFIERS_INDICATOR_MENU_BAR = "modifiers.indicator_menu_bar"
    const val MODIFIERS_INDICATOR_STATUS_BAR = "modifiers.indicator_status_bar"

    // Modifier badge beside the text cursor (rendered on the modifiers screen)
    const val MODIFIERS_CARET_BADGE = "modifiers.caret_badge"
    const val MODIFIERS_CARET_BADGE_CUSTOM_COLORS = "modifiers.caret_badge_custom_colors"
    const val MODIFIERS_CARET_BADGE_ARMED_COLOR = "modifiers.caret_badge_armed_color"
    const val MODIFIERS_CARET_BADGE_LOCKED_COLOR = "modifiers.caret_badge_locked_color"
}

/**
 * Where a settings entry lives in the settings navigation tree.
 */
data class SettingRoute(
    val destination: SettingsDestination,
    val customizationDestination: String? = null,
    val keyboardThemeTarget: SettingsManager.KeyboardThemeTarget? = null,
    val keyboardThemeTab: KeyboardThemeEditorTab? = null,
    val keyboardsDevicesDestination: KeyboardsDevicesDestination = KeyboardsDevicesDestination.Main,
    val symCustomization: Boolean = false
)

enum class KeyboardThemeEditorTab {
    Colors,
    Keys
}

enum class SettingAvailability {
    Always,
    HangulDoubleTapEnabled,
    AutoCapitalizeEnabled,
    TextReplacementsEnabled,
    AutoReplaceEnabled,
    CtrlTapLatchesEnabled,
    TrackpadShizukuProvider,
    SuggestionsPersonalizationEnabled
}

data class SettingEntry(
    val id: String,
    val titleRes: Int,
    val summaryRes: Int? = null,
    val route: SettingRoute,
    val availability: SettingAvailability = SettingAvailability.Always,
    val unavailableFallbackId: String? = null,
    val availabilityCheck: ((Context) -> Boolean)? = null
) {
    // Keep the existing translated Nav mapping title where the dedicated title is unavailable.
    internal fun displayTitleRes(context: Context): Int {
        if (context.resources.configuration.locales[0].language == "ko") {
            when (id) {
                "quick_launcher.sym_in_text_fields" -> return R.string.search_sym_in_text_fields
                "quick_launcher.alt_in_text_fields" -> return R.string.search_alt_in_text_fields
            }
        }
        if (titleRes != R.string.keyboard_switching_shortcut_search_title) return titleRes
        return when (context.resources.configuration.locales[0].language) {
            "ko", "en" -> titleRes
            else -> R.string.settings_nav_mode_configure
        }
    }

    fun isAvailable(context: Context): Boolean = (availabilityCheck?.invoke(context) ?: true) && when (availability) {
        SettingAvailability.Always -> true
        SettingAvailability.HangulDoubleTapEnabled -> SettingsManager.getHangulDoubleTapEnabled(context)
        SettingAvailability.AutoCapitalizeEnabled ->
            SettingsManager.getAutoCapitalizeFirstLetter(context)
        SettingAvailability.TextReplacementsEnabled ->
            SettingsManager.getAutoCorrectEnabled(context)
        SettingAvailability.AutoReplaceEnabled ->
            SettingsManager.isAutoReplaceOnSpaceEnterActive(context)
        SettingAvailability.CtrlTapLatchesEnabled ->
            SettingsManager.getCtrlTapLatches(context)
        SettingAvailability.TrackpadShizukuProvider ->
            SettingsManager.getTrackpadProvider(context) == SettingsManager.TRACKPAD_PROVIDER_SHIZUKU
        SettingAvailability.SuggestionsPersonalizationEnabled ->
            SettingsManager.getSuggestionsPersonalizationEnabled(context)
    }
}

/**
 * Registry of all addressable settings entries. It is the single source of
 * truth for the settings search and for resolving deep links.
 */
object SettingLinkRegistry {

    val LINK_SCHEME = BuildConfig.APPLICATION_ID
    const val LINK_HOST = "setting"
    private val settingIdPattern = Regex("^[a-z0-9_]+(\\.[a-z0-9_]+)+$")

    private fun entry(
        id: String,
        titleRes: Int,
        summaryRes: Int? = null,
        destination: SettingsDestination,
        customizationDestination: String? = null,
        keyboardThemeTarget: SettingsManager.KeyboardThemeTarget? = null,
        keyboardThemeTab: KeyboardThemeEditorTab? = null,
        availability: SettingAvailability = SettingAvailability.Always,
        unavailableFallbackId: String? = null
    ) = SettingEntry(
        id = id,
        titleRes = titleRes,
        summaryRes = summaryRes,
        route = SettingRoute(
            destination = destination,
            customizationDestination = customizationDestination,
            keyboardThemeTarget = keyboardThemeTarget,
            keyboardThemeTab = keyboardThemeTab
        ),
        availability = availability,
        unavailableFallbackId = unavailableFallbackId
    )

    val entries: List<SettingEntry> = listOf(
        entry("main.speech_recognition", R.string.speech_settings_title, destination = SettingsDestination.SpeechRecognition),
        entry("speech.provider", R.string.speech_provider_title, destination = SettingsDestination.SpeechRecognition),
        entry("speech.model", R.string.speech_model_title, destination = SettingsDestination.SpeechRecognition),
        entry("speech.credentials", R.string.speech_api_key_title, destination = SettingsDestination.SpeechRecognition),
        entry("speech.preview", R.string.speech_preview_title, destination = SettingsDestination.SpeechRecognition),
        entry("speech.duration", R.string.speech_duration_title, destination = SettingsDestination.SpeechRecognition),
        entry("speech.pause", R.string.speech_pause_title, destination = SettingsDestination.SpeechRecognition),
        entry(
            SettingLinkIds.MAIN_KEYBOARDS_DEVICES,
            R.string.keyboards_devices_title,
            destination = SettingsDestination.KeyboardsDevices
        ),
        entry(
            SettingLinkIds.MAIN_MODIFIERS,
            R.string.modifiers_title,
            R.string.modifiers_description,
            destination = SettingsDestination.Modifiers
        ),
        entry(
            SettingLinkIds.MAIN_CUSTOM_INPUT_STYLES,
            R.string.custom_input_styles_title,
            destination = SettingsDestination.CustomInputStyles
        ),
        entry(
            SettingLinkIds.MAIN_TEXT_INPUT,
            R.string.settings_category_text_input,
            destination = SettingsDestination.TextInput
        ),
        entry(
            SettingLinkIds.MAIN_AUTO_CORRECTION,
            R.string.settings_category_auto_correction,
            destination = SettingsDestination.AutoCorrection
        ),
        entry(
            SettingLinkIds.MAIN_KEYBOARD_THEME,
            R.string.keyboard_theme_title,
            destination = SettingsDestination.Customization,
            customizationDestination = SettingsActivity.CUSTOMIZATION_DESTINATION_KEYBOARD_THEME
        ),
        entry(
            SettingLinkIds.MAIN_APP_APPEARANCE,
            R.string.app_appearance_title,
            R.string.app_appearance_description,
            destination = SettingsDestination.AppAppearance
        ),
        entry(
            SettingLinkIds.APP_APPEARANCE_THEME_MODE,
            R.string.app_appearance_mode_title,
            R.string.app_appearance_mode_description,
            destination = SettingsDestination.AppAppearance
        ),
        entry(
            SettingLinkIds.APP_APPEARANCE_DARK_SURFACE,
            R.string.app_appearance_dark_surface_title,
            R.string.app_appearance_dark_surface_description,
            destination = SettingsDestination.AppAppearance
        ),
        entry(
            SettingLinkIds.APP_APPEARANCE_DYNAMIC_COLOR,
            R.string.app_appearance_dynamic_color_title,
            R.string.app_appearance_dynamic_color_description,
            destination = SettingsDestination.AppAppearance
        ),
        entry(
            SettingLinkIds.APP_APPEARANCE_SETTINGS_STYLE,
            R.string.app_appearance_layout_style_title,
            R.string.app_appearance_layout_style_description,
            destination = SettingsDestination.AppAppearance
        ),
        SettingEntry(
            id = SettingLinkIds.APP_APPEARANCE_KOREAN_DESCRIPTION_SIZE,
            titleRes = R.string.app_appearance_korean_description_size_title,
            route = SettingRoute(SettingsDestination.AppAppearance),
            unavailableFallbackId = SettingLinkIds.MAIN_APP_APPEARANCE,
            availabilityCheck = { it.resources.configuration.locales[0].language == "ko" }
        ),
        entry(
            SettingLinkIds.APP_APPEARANCE_SETTINGS_FULLSCREEN,
            R.string.app_appearance_settings_fullscreen_title,
            R.string.app_appearance_settings_fullscreen_description,
            destination = SettingsDestination.AppAppearance
        ),
        entry(
            SettingLinkIds.MAIN_APP_LANGUAGE,
            R.string.app_language_title,
            destination = SettingsDestination.AppLanguage
        ),
        entry(
            SettingLinkIds.MAIN_STATUS_BAR_BUTTONS,
            R.string.status_bar_buttons_title,
            R.string.status_bar_buttons_description,
            destination = SettingsDestination.Customization,
            customizationDestination = SettingsActivity.CUSTOMIZATION_DESTINATION_STATUS_BAR_BUTTONS
        ),
        entry(
            SettingLinkIds.MAIN_CUSTOMIZATION,
            R.string.settings_category_customization,
            destination = SettingsDestination.Customization
        ),
        entry(
            SettingLinkIds.MAIN_LAUNCHER_SHORTCUTS,
            R.string.starter_launcher_shortcuts_title,
            R.string.starter_launcher_shortcuts_description,
            destination = SettingsDestination.Customization,
            customizationDestination = SettingsActivity.CUSTOMIZATION_DESTINATION_LAUNCHER_SHORTCUTS
        ),
        entry(
            SettingLinkIds.MAIN_NAV_MODE,
            R.string.nav_mode_title,
            R.string.settings_nav_mode_configure,
            destination = SettingsDestination.NavMode
        ),
        entry(
            SettingLinkIds.MAIN_APP_ENTER_BEHAVIOR,
            R.string.app_enter_behaviour_title,
            R.string.app_enter_behaviour_description,
            destination = SettingsDestination.Customization,
            customizationDestination = SettingsActivity.CUSTOMIZATION_DESTINATION_APP_ENTER_BEHAVIOR
        ),
        entry(
            SettingLinkIds.MAIN_ADVANCED,
            R.string.settings_category_advanced,
            destination = SettingsDestination.Advanced
        ),
        entry(
            SettingLinkIds.MAIN_ACCESSIBILITY,
            R.string.settings_category_accessibility,
            destination = SettingsDestination.Accessibility
        ),
        entry(
            SettingLinkIds.MAIN_ABOUT,
            R.string.about_title,
            destination = SettingsDestination.About
        ),
        entry(
            SettingLinkIds.CUSTOMIZATION_APP_ICON,
            R.string.app_icon_title,
            R.string.app_icon_description,
            destination = SettingsDestination.Customization,
            customizationDestination = SettingsActivity.CUSTOMIZATION_DESTINATION_APP_ICON
        ),

        entry(
            SettingLinkIds.TEXT_INPUT_TEXT_EXPANSION,
            R.string.text_expansion_title,
            R.string.text_expansion_description,
            destination = SettingsDestination.TextInput
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_AUTO_CAPITALIZE,
            R.string.auto_capitalize_title,
            R.string.auto_capitalize_description,
            destination = SettingsDestination.TextInput
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_AUTO_CAPITALIZE_RESPECT_MANUAL_SHIFT_OFF,
            R.string.auto_capitalize_respect_manual_shift_off_title,
            R.string.auto_capitalize_respect_manual_shift_off_description,
            destination = SettingsDestination.TextInput,
            availability = SettingAvailability.AutoCapitalizeEnabled,
            unavailableFallbackId = SettingLinkIds.TEXT_INPUT_AUTO_CAPITALIZE
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_AUTO_CAPITALIZE_RESTRICTED_FIELDS,
            R.string.auto_capitalize_restricted_fields_title,
            R.string.auto_capitalize_restricted_fields_description,
            destination = SettingsDestination.TextInput,
            availability = SettingAvailability.AutoCapitalizeEnabled,
            unavailableFallbackId = SettingLinkIds.TEXT_INPUT_AUTO_CAPITALIZE
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_AUTO_CAPITALIZE_AFTER_PERIOD,
            R.string.auto_capitalize_after_period_title,
            R.string.auto_capitalize_after_period_description,
            destination = SettingsDestination.TextInput
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_HANGUL_DOUBLE_TAP,
            R.string.hangul_double_tap_title,
            R.string.hangul_double_tap_description,
            destination = SettingsDestination.TextInput
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_HANGUL_DOUBLE_TAP_INTERVAL,
            R.string.hangul_double_tap_interval_title,
            R.string.hangul_double_tap_interval_description,
            destination = SettingsDestination.TextInput,
            availability = SettingAvailability.HangulDoubleTapEnabled,
            unavailableFallbackId = SettingLinkIds.TEXT_INPUT_HANGUL_DOUBLE_TAP
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_DOUBLE_SPACE_TO_PERIOD,
            R.string.double_space_to_period_title,
            R.string.double_space_to_period_description,
            destination = SettingsDestination.TextInput
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_AUTO_SPACE_PUNCTUATION,
            R.string.auto_space_punctuation_title,
            destination = SettingsDestination.TextInput
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_AUTO_SPACE_AFTER_SUGGESTION,
            R.string.auto_space_after_suggestion_title,
            R.string.auto_space_after_suggestion_description,
            destination = SettingsDestination.TextInput
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_COMMA_SPACE,
            R.string.comma_space_title,
            R.string.comma_space_description,
            destination = SettingsDestination.TextInput
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_SPACED_HYPHEN_TO_EN_DASH,
            R.string.spaced_hyphen_to_en_dash_title,
            destination = SettingsDestination.TextInput
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_MID_WORD_QUOTE_TO_APOSTROPHE,
            R.string.mid_word_quote_to_apostrophe_title,
            R.string.mid_word_quote_to_apostrophe_description,
            destination = SettingsDestination.TextInput
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_SMART_QUOTES,
            R.string.smart_quotes_title,
            destination = SettingsDestination.TextInput
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_CLEAR_ALT_ON_SPACE,
            R.string.clear_alt_on_space_title,
            R.string.clear_alt_on_space_description,
            destination = SettingsDestination.Modifiers
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_AUTO_SHOW_KEYBOARD,
            R.string.auto_show_keyboard_title,
            R.string.auto_show_keyboard_description,
            destination = SettingsDestination.TextInput
        ),
        SettingEntry(
            id = SettingLinkIds.TEXT_INPUT_AUTO_SHOW_RESPECT_APP_VISIBILITY,
            titleRes = R.string.auto_show_respect_app_visibility_title,
            summaryRes = R.string.auto_show_respect_app_visibility_description,
            route = SettingRoute(destination = SettingsDestination.TextInput),
            unavailableFallbackId = SettingLinkIds.TEXT_INPUT_AUTO_SHOW_KEYBOARD,
            availabilityCheck = { SettingsManager.getAutoShowKeyboard(it) }
        ),
        SettingEntry(
            id = SettingLinkIds.TEXT_INPUT_SEARCH_BAR_WAITS,
            titleRes = R.string.search_bar_waits_title,
            summaryRes = R.string.search_bar_waits_description,
            route = SettingRoute(destination = SettingsDestination.TextInput),
            unavailableFallbackId = SettingLinkIds.TEXT_INPUT_AUTO_SHOW_KEYBOARD,
            availabilityCheck = { SettingsManager.getAutoShowKeyboard(it) }
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_EXPERIMENTAL_SMOOTH_CARET,
            R.string.experimental_smooth_caret_title,
            R.string.experimental_smooth_caret_description,
            destination = SettingsDestination.TextInput
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_ALT_CTRL_SPEECH_SHORTCUT,
            R.string.alt_ctrl_speech_shortcut_title,
            R.string.alt_ctrl_speech_shortcut_description,
            destination = SettingsDestination.SpeechRecognition
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_SHIFT_BACKSPACE_DELETE,
            R.string.shift_backspace_delete_title,
            destination = SettingsDestination.TextInput
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_ALT_BACKSPACE_DELETE,
            R.string.alt_backspace_delete_title,
            destination = SettingsDestination.TextInput
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_BACKSPACE_AT_START_DELETE,
            R.string.backspace_at_start_delete_title,
            destination = SettingsDestination.TextInput
        ),
        entry(
            SettingLinkIds.TEXT_INPUT_DELETE_NAV_MODE,
            R.string.delete_alternatives_nav_mode_title,
            R.string.settings_nav_mode_configure,
            destination = SettingsDestination.TextInput
        ),

        entry(
            SettingLinkIds.KEYBOARDS_DEVICES_KEYBOARD_SWITCHING_AUTO,
            R.string.keyboard_switching_auto_title,
            R.string.keyboard_switching_auto_description,
            destination = SettingsDestination.KeyboardsDevices
        ),
        entry(
            SettingLinkIds.KEYBOARDS_DEVICES_KEYBOARD_SWITCHING_SHORTCUT,
            R.string.keyboard_switching_shortcut_search_title,
            R.string.keyboard_switching_override_description,
            destination = SettingsDestination.KeyboardsDevices
        ),
        entry(
            SettingLinkIds.KEYBOARDS_DEVICES_TOGGLE_TOASTS,
            R.string.software_keyboard_mode_toggle_toasts_title,
            R.string.software_keyboard_mode_toggle_toasts_description,
            destination = SettingsDestination.KeyboardsDevices
        ),
        entry(
            SettingLinkIds.KEYBOARDS_DEVICES_ON_SCREEN_KEYBOARD,
            R.string.on_screen_keyboard_title,
            destination = SettingsDestination.KeyboardsDevices
        ),
        entry(
            SettingLinkIds.KEYBOARDS_DEVICES_BUILT_IN_KEYBOARDS,
            R.string.built_in_keyboards_title,
            destination = SettingsDestination.KeyboardsDevices
        ),
        entry(
            SettingLinkIds.KEYBOARDS_DEVICES_KEYBOARD_ACCESSORIES,
            R.string.keyboard_accessories_title,
            destination = SettingsDestination.KeyboardsDevices
        ),

        entry(
            SettingLinkIds.AUTO_CORRECTION_TEXT_REPLACEMENTS,
            R.string.auto_correct_title,
            R.string.auto_correct_title_description,
            destination = SettingsDestination.AutoCorrection
        ),
        entry(
            SettingLinkIds.AUTO_CORRECTION_LANGUAGES,
            R.string.auto_correct_languages_title,
            R.string.auto_correct_languages_description,
            destination = SettingsDestination.AutoCorrection,
            availability = SettingAvailability.TextReplacementsEnabled,
            unavailableFallbackId = SettingLinkIds.AUTO_CORRECTION_TEXT_REPLACEMENTS
        ),
        entry(
            SettingLinkIds.AUTO_CORRECTION_AUTO_REPLACE,
            R.string.auto_correct_auto_replace_title,
            R.string.auto_correct_auto_replace_description,
            destination = SettingsDestination.AutoCorrection
        ),
        entry(
            SettingLinkIds.AUTO_CORRECTION_MAX_DISTANCE,
            R.string.auto_correct_max_distance_title,
            R.string.auto_correct_max_distance_description,
            destination = SettingsDestination.AutoCorrection,
            availability = SettingAvailability.AutoReplaceEnabled,
            unavailableFallbackId = SettingLinkIds.AUTO_CORRECTION_AUTO_REPLACE
        ),
        entry(
            SettingLinkIds.AUTO_CORRECTION_USER_DICTIONARY,
            R.string.auto_correct_manage_user_dict_title,
            R.string.auto_correct_manage_user_dict_description,
            destination = SettingsDestination.AutoCorrection
        ),
        entry(
            SettingLinkIds.AUTO_CORRECTION_EXPERIMENTAL_SUGGESTIONS,
            R.string.experimental_suggestions_title,
            R.string.experimental_suggestions_subtitle,
            destination = SettingsDestination.AutoCorrection
        ),
        entry(
            SettingLinkIds.AUTO_CORRECTION_SUGGESTIONS,
            R.string.auto_correct_suggestions_toggle_title,
            destination = SettingsDestination.Customization,
            customizationDestination = SettingsActivity.CUSTOMIZATION_DESTINATION_STATUS_BAR_BUTTONS
        ),
        entry(
            SettingLinkIds.AUTO_CORRECTION_STARTER_WORDS,
            R.string.auto_correct_starter_words_title,
            R.string.auto_correct_starter_words_description,
            destination = SettingsDestination.AutoCorrection
        ),
        entry(
            SettingLinkIds.AUTO_CORRECTION_SUGGESTIONS_PERSONALIZATION,
            R.string.auto_correct_suggestions_personalization_title,
            R.string.auto_correct_suggestions_personalization_description,
            destination = SettingsDestination.AutoCorrection
        ),
        entry(
            SettingLinkIds.AUTO_CORRECTION_AUTO_LEARN_WORDS,
            R.string.auto_correct_auto_learn_title,
            R.string.auto_correct_auto_learn_description,
            destination = SettingsDestination.AutoCorrection,
            // Learning needs personalization; until it is on, links lead to that switch.
            availability = SettingAvailability.SuggestionsPersonalizationEnabled,
            unavailableFallbackId = SettingLinkIds.AUTO_CORRECTION_SUGGESTIONS_PERSONALIZATION
        ),
        entry(
            SettingLinkIds.AUTO_CORRECTION_ADD_WORD_BUTTON,
            R.string.auto_correct_add_word_button_title,
            R.string.auto_correct_add_word_button_description,
            destination = SettingsDestination.AutoCorrection
        ),
        entry(
            SettingLinkIds.AUTO_CORRECTION_ACCENT_MATCHING,
            R.string.auto_correct_accent_matching_title,
            destination = SettingsDestination.AutoCorrection
        ),
        entry(
            SettingLinkIds.AUTO_CORRECTION_KEYBOARD_PROXIMITY,
            R.string.auto_correct_keyboard_proximity_title,
            R.string.auto_correct_keyboard_proximity_description,
            destination = SettingsDestination.AutoCorrection
        ),
        entry(
            SettingLinkIds.AUTO_CORRECTION_EDIT_TYPE_RANKING,
            R.string.auto_correct_edit_type_ranking_title,
            R.string.auto_correct_edit_type_ranking_description,
            destination = SettingsDestination.AutoCorrection
        ),
        entry(
            SettingLinkIds.AUTO_CORRECTION_EXACT_TYPING,
            R.string.app_raw_mode_title,
            R.string.app_raw_mode_row_description,
            destination = SettingsDestination.AutoCorrection
        ),

        entry(
            SettingLinkIds.ACCESSIBILITY_LIVE_READ,
            R.string.settings_accessibility_live_read_title,
            R.string.settings_accessibility_live_read_description,
            destination = SettingsDestination.Accessibility
        ),
        entry(
            SettingLinkIds.ACCESSIBILITY_READ_SECOND_ROW,
            R.string.settings_accessibility_second_row_title,
            R.string.settings_accessibility_second_row_description,
            destination = SettingsDestination.Accessibility
        ),
        entry(
            SettingLinkIds.ACCESSIBILITY_SUGGESTIONS_DELAY,
            R.string.settings_accessibility_suggestions_delay_title,
            destination = SettingsDestination.Accessibility
        ),
        entry(
            SettingLinkIds.ACCESSIBILITY_BOUNCE_KEYS,
            R.string.settings_accessibility_bounce_keys_title,
            R.string.settings_accessibility_bounce_keys_description,
            destination = SettingsDestination.Accessibility
        ),
        entry(
            SettingLinkIds.ACCESSIBILITY_BOUNCE_KEYS_CHARACTER_KEYS,
            R.string.settings_accessibility_bounce_keys_character_keys_title,
            R.string.settings_accessibility_bounce_keys_character_keys_description,
            destination = SettingsDestination.Accessibility
        ),
        entry(
            SettingLinkIds.ACCESSIBILITY_BOUNCE_KEYS_MODIFIER_KEYS,
            R.string.settings_accessibility_bounce_keys_modifier_keys_title,
            R.string.settings_accessibility_bounce_keys_modifier_keys_description,
            destination = SettingsDestination.Accessibility
        ),
        entry(
            SettingLinkIds.ACCESSIBILITY_BOUNCE_KEYS_SPACE,
            R.string.settings_accessibility_bounce_keys_space_title,
            R.string.settings_accessibility_bounce_keys_space_description,
            destination = SettingsDestination.Accessibility
        ),
        entry(
            SettingLinkIds.ACCESSIBILITY_BOUNCE_KEYS_ENTER,
            R.string.settings_accessibility_bounce_keys_enter_title,
            R.string.settings_accessibility_bounce_keys_enter_description,
            destination = SettingsDestination.Accessibility
        ),
        entry(
            SettingLinkIds.ACCESSIBILITY_BOUNCE_KEYS_BACKSPACE,
            R.string.settings_accessibility_bounce_keys_backspace_title,
            R.string.settings_accessibility_bounce_keys_backspace_description,
            destination = SettingsDestination.Accessibility
        ),
        entry(
            SettingLinkIds.ACCESSIBILITY_OVERLAPPING_KEYS,
            R.string.settings_accessibility_overlapping_keys_title,
            R.string.settings_accessibility_overlapping_keys_description,
            destination = SettingsDestination.Accessibility
        ),

        entry(
            SettingLinkIds.ADVANCED_TRACKPAD_GESTURES,
            R.string.trackpad_gestures_title,
            R.string.trackpad_gestures_description,
            destination = SettingsDestination.Advanced
        ),
        entry(
            SettingLinkIds.ADVANCED_BACKUP,
            R.string.backup_now,
            R.string.backup_now_description,
            destination = SettingsDestination.Advanced
        ),
        entry(
            SettingLinkIds.ADVANCED_RESTORE,
            R.string.restore_from_file,
            R.string.restore_from_file_description,
            destination = SettingsDestination.Advanced
        ),
        entry(
            SettingLinkIds.ADVANCED_SHARE_SAVE_FOLDER,
            R.string.share_save_folder_title,
            R.string.share_save_folder_description,
            destination = SettingsDestination.Advanced
        ),
        entry(
            SettingLinkIds.ADVANCED_SHARE_GALLERY_ALBUM,
            R.string.share_gallery_album_title,
            R.string.share_gallery_album_description,
            destination = SettingsDestination.Advanced
        ),
        entry(
            SettingLinkIds.ADVANCED_SWIPE_INCREMENTAL_THRESHOLD,
            R.string.swipe_incremental_threshold_title,
            destination = SettingsDestination.Advanced
        ),
        entry(SettingLinkIds.ADVANCED_HISTORY, R.string.clipboard_history_title, R.string.history_notice,
            destination = SettingsDestination.Advanced),
        entry(SettingLinkIds.ADVANCED_RECENTS, R.string.clear_recents_notice, R.string.history_delete_notice,
            destination = SettingsDestination.Advanced),
        entry(
            SettingLinkIds.ADVANCED_CLIPBOARD_RETENTION_TIME,
            R.string.clipboard_retention_time_title,
            R.string.clipboard_retention_time_description,
            destination = SettingsDestination.Advanced
        ),
        entry(
            SettingLinkIds.ADVANCED_SENSITIVE_CLIPBOARD_RETENTION_TIME,
            R.string.clipboard_sensitive_retention_title,
            R.string.clipboard_sensitive_retention_description,
            destination = SettingsDestination.Advanced
        ),
        entry(
            SettingLinkIds.ADVANCED_EXPERIMENTAL_CANDIDATES_VIEW,
            R.string.experimental_candidates_view_title,
            R.string.experimental_candidates_view_description,
            destination = SettingsDestination.Advanced
        ),
        entry(
            SettingLinkIds.ADVANCED_SHOW_TUTORIAL,
            R.string.tutorial_show,
            R.string.tutorial_review_description,
            destination = SettingsDestination.Advanced
        ),
        entry(
            SettingLinkIds.ADVANCED_SHOW_RELEASE_NOTES_TUTORIAL,
            R.string.tutorial_show_release_notes,
            R.string.tutorial_show_release_notes_description,
            destination = SettingsDestination.Advanced
        ),

        entry(
            SettingLinkIds.TRACKPAD_GESTURES_ENABLED,
            R.string.trackpad_gestures_enabled_title,
            R.string.trackpad_gestures_enabled_description,
            destination = SettingsDestination.Advanced
        ),
        entry(
            SettingLinkIds.TRACKPAD_PROVIDER,
            R.string.trackpad_provider_title,
            destination = SettingsDestination.Advanced
        ),
        entry(
            SettingLinkIds.TRACKPAD_SHIZUKU_DEVICE,
            R.string.trackpad_shizuku_device_title,
            destination = SettingsDestination.Advanced,
            availability = SettingAvailability.TrackpadShizukuProvider,
            unavailableFallbackId = SettingLinkIds.TRACKPAD_PROVIDER
        ),
        entry(
            SettingLinkIds.TRACKPAD_SENSITIVITY,
            R.string.trackpad_sensitivity_title,
            R.string.trackpad_sensitivity_description,
            destination = SettingsDestination.Advanced
        ),
        entry(
            SettingLinkIds.TRACKPAD_SUGGESTION_SWIPE_THRESHOLD,
            R.string.trackpad_suggestion_swipe_threshold_title,
            R.string.trackpad_suggestion_swipe_threshold_description,
            destination = SettingsDestination.Advanced
        ),
        entry(
            SettingLinkIds.TRACKPAD_DELETE_SWIPE_THRESHOLD,
            R.string.trackpad_delete_swipe_threshold_title,
            R.string.trackpad_delete_swipe_threshold_description,
            destination = SettingsDestination.Advanced
        ),
        entry(
            SettingLinkIds.TRACKPAD_DEBUG,
            R.string.trackpad_debug_title,
            R.string.trackpad_debug_description,
            destination = SettingsDestination.Advanced
        ),

        entry(
            SettingLinkIds.MODIFIERS_LONG_PRESS_MODIFIER,
            R.string.long_press_modifier_title,
            destination = SettingsDestination.Modifiers
        ),
        entry(
            SettingLinkIds.MODIFIERS_LONG_PRESS_THRESHOLD,
            R.string.long_press_title,
            destination = SettingsDestination.Modifiers
        ),
        entry(
            SettingLinkIds.MODIFIERS_INDICATORS,
            R.string.modifier_indicators_title,
            R.string.modifier_indicators_description,
            destination = SettingsDestination.ModifierIndicators
        ),
        entry(
            SettingLinkIds.MODIFIERS_SYM_LAYERS,
            R.string.sym_customization_title,
            R.string.sym_customization_description,
            destination = SettingsDestination.Modifiers
        ),
        entry(
            SettingLinkIds.MODIFIERS_SYM_SHORTCUTS,
            R.string.power_shortcuts_title,
            R.string.power_shortcuts_description,
            destination = SettingsDestination.Modifiers
        ),
        entry(
            SettingLinkIds.MODIFIERS_ALT_BINDING,
            R.string.alt_binding_title,
            R.string.alt_binding_description,
            destination = SettingsDestination.Modifiers
        ),
        entry(
            SettingLinkIds.MODIFIERS_ALT_KEY_SHORTCUTS,
            R.string.alt_key_shortcuts_title,
            R.string.alt_key_shortcuts_modifier_link_description,
            destination = SettingsDestination.Modifiers
        ),
        entry(
            SettingLinkIds.MODIFIERS_CONTROL_NAV_MODE,
            R.string.modifier_control_nav_mode_title,
            R.string.modifier_control_nav_mode_description,
            destination = SettingsDestination.Modifiers
        ),
        entry(
            SettingLinkIds.MODIFIERS_SHIFT_TAP_LATCHES,
            R.string.shift_tap_latches_title,
            R.string.shift_tap_latches_description,
            destination = SettingsDestination.Modifiers
        ),
        entry(
            SettingLinkIds.MODIFIERS_ALT_TAP_LATCHES,
            R.string.alt_tap_latches_title,
            R.string.alt_tap_latches_description,
            destination = SettingsDestination.Modifiers
        ),
        entry(
            SettingLinkIds.MODIFIERS_ALT_LATCH_STAYS_ON_SPACE,
            R.string.alt_latch_stays_on_space_title,
            R.string.alt_latch_stays_on_space_description,
            destination = SettingsDestination.Modifiers
        ),
        entry(
            SettingLinkIds.MODIFIERS_CTRL_TAP_LATCHES,
            R.string.ctrl_tap_latches_title,
            R.string.ctrl_tap_latches_description,
            destination = SettingsDestination.Modifiers
        ),
        entry(
            SettingLinkIds.MODIFIERS_CTRL_LATCH_STAYS_ON_SPACE,
            R.string.ctrl_latch_stays_on_space_title,
            R.string.ctrl_latch_stays_on_space_description,
            destination = SettingsDestination.Modifiers,
            availability = SettingAvailability.CtrlTapLatchesEnabled,
            unavailableFallbackId = SettingLinkIds.MODIFIERS_CTRL_TAP_LATCHES
        ),
        entry(
            SettingLinkIds.MODIFIERS_SMART_ALT_OFF,
            R.string.smart_alt_off_title,
            R.string.smart_alt_off_description,
            destination = SettingsDestination.Modifiers
        ),
        entry(
            SettingLinkIds.MODIFIERS_SMART_CTRL_OFF,
            R.string.smart_ctrl_off_title,
            R.string.smart_ctrl_off_description,
            destination = SettingsDestination.Modifiers,
            availability = SettingAvailability.CtrlTapLatchesEnabled,
            unavailableFallbackId = SettingLinkIds.MODIFIERS_CTRL_TAP_LATCHES
        ),

        entry(
            SettingLinkIds.CUSTOM_INPUT_STYLES_LAYOUT_MODE,
            R.string.ordinary_title,
            R.string.ordinary_follow_info,
            destination = SettingsDestination.CustomInputStyles
        ),
        entry(SettingLinkIds.CUSTOM_LANGUAGE_SWITCH, R.string.language_switch_title,
            R.string.language_switch_description, SettingsDestination.CustomInputStyles),
        entry(SettingLinkIds.LANGUAGE_SWITCH_KEY, R.string.language_switch_key,
            R.string.language_switch_conflict, SettingsDestination.CustomInputStyles),
        entry(SettingLinkIds.LANGUAGE_SWITCH_FIRST, R.string.language_switch_first,
            destination = SettingsDestination.CustomInputStyles),
        entry(SettingLinkIds.LANGUAGE_SWITCH_SECOND, R.string.language_switch_second,
            destination = SettingsDestination.CustomInputStyles),
        entry(
            SettingLinkIds.CUSTOM_INPUT_STYLES_ALT_SHIFT_LAYOUT_SWITCH,
            R.string.alt_shift_layout_switch_title,
            R.string.alt_shift_layout_switch_description,
            destination = SettingsDestination.CustomInputStyles
        ),
        entry(
            SettingLinkIds.CUSTOM_INPUT_STYLES_ALT_ENTER_LAYOUT_SWITCH,
            R.string.alt_enter_layout_switch_title,
            R.string.alt_enter_layout_switch_description,
            destination = SettingsDestination.CustomInputStyles
        ),
        entry(
            SettingLinkIds.CUSTOM_INPUT_STYLES_CTRL_SPACE_LAYOUT_SWITCH,
            R.string.ctrl_space_layout_switch_title,
            R.string.ctrl_space_layout_switch_description,
            destination = SettingsDestination.CustomInputStyles
        ),
        entry(
            "custom_input_styles.alt_space_previous_language",
            R.string.alt_space_previous_language_title,
            R.string.alt_space_previous_language_description,
            destination = SettingsDestination.CustomInputStyles
        ),
        entry(
            "custom_input_styles.ctrl_language_previous",
            R.string.ctrl_language_previous_title,
            R.string.ctrl_language_previous_description,
            destination = SettingsDestination.CustomInputStyles
        ),
        entry(
            SettingLinkIds.CUSTOM_INPUT_STYLES_LAYOUT_SWITCH_TOAST,
            R.string.toast_on_layout_switch_title,
            R.string.toast_on_layout_switch_description,
            destination = SettingsDestination.CustomInputStyles
        ),

        entry(
            SettingLinkIds.ABOUT_SUPPORT_KO_FI,
            R.string.settings_support_creator_ko_fi,
            destination = SettingsDestination.About
        ),
        entry(
            SettingLinkIds.ABOUT_SUPPORT_OPEN_COLLECTIVE,
            R.string.settings_support_open_collective,
            destination = SettingsDestination.About
        ),
        entry(
            SettingLinkIds.ABOUT_PLEKTRA_GITHUB,
            R.string.about_plektra_github_title,
            R.string.about_plektra_github_description,
            destination = SettingsDestination.About
        ),

        // Keyboard theme editor (customization sub-screen)
        entry(
            SettingLinkIds.KEYBOARD_THEME_TOGGLE_SHOW_LEDS,
            R.string.keyboard_theme_show_leds,
            destination = SettingsDestination.Customization,
            customizationDestination = SettingsActivity.CUSTOMIZATION_DESTINATION_STATUS_BAR_BUTTONS
        ),
        entry(
            SettingLinkIds.KEYBOARD_THEME_TOGGLE_DISTRIBUTE_SPACING,
            R.string.keyboard_theme_distribute_spacing,
            destination = SettingsDestination.Customization,
            customizationDestination = SettingsActivity.CUSTOMIZATION_DESTINATION_KEYBOARD_THEME,
            keyboardThemeTarget = SettingsManager.KeyboardThemeTarget.SOFTWARE,
            keyboardThemeTab = KeyboardThemeEditorTab.Keys
        ),
        entry(
            SettingLinkIds.KEYBOARD_THEME_TOGGLE_ORTHOLINEAR,
            R.string.keyboard_theme_ortholinear,
            destination = SettingsDestination.Customization,
            customizationDestination = SettingsActivity.CUSTOMIZATION_DESTINATION_KEYBOARD_THEME,
            keyboardThemeTarget = SettingsManager.KeyboardThemeTarget.SOFTWARE,
            keyboardThemeTab = KeyboardThemeEditorTab.Keys
        ),
        entry(
            SettingLinkIds.KEYBOARD_THEME_TOGGLE_ATTACH_POPUP,
            R.string.keyboard_theme_attach_popup,
            destination = SettingsDestination.Customization,
            customizationDestination = SettingsActivity.CUSTOMIZATION_DESTINATION_KEYBOARD_THEME,
            keyboardThemeTarget = SettingsManager.KeyboardThemeTarget.SOFTWARE,
            keyboardThemeTab = KeyboardThemeEditorTab.Keys
        ),
        entry(
            SettingLinkIds.KEYBOARD_THEME_TOGGLE_POPUP_TAIL,
            R.string.keyboard_theme_popup_tail,
            destination = SettingsDestination.Customization,
            customizationDestination = SettingsActivity.CUSTOMIZATION_DESTINATION_KEYBOARD_THEME,
            keyboardThemeTarget = SettingsManager.KeyboardThemeTarget.SOFTWARE,
            keyboardThemeTab = KeyboardThemeEditorTab.Keys
        ),
        entry(
            SettingLinkIds.KEYBOARD_THEME_TOGGLE_PREVIEW_ON_HOLD,
            R.string.keyboard_theme_preview_on_hold,
            destination = SettingsDestination.Customization,
            customizationDestination = SettingsActivity.CUSTOMIZATION_DESTINATION_KEYBOARD_THEME,
            keyboardThemeTarget = SettingsManager.KeyboardThemeTarget.SOFTWARE,
            keyboardThemeTab = KeyboardThemeEditorTab.Keys
        ),
        entry(
            SettingLinkIds.KEYBOARD_THEME_TOGGLE_CHARACTER_PICKER,
            R.string.keyboard_theme_character_picker,
            destination = SettingsDestination.Customization,
            customizationDestination = SettingsActivity.CUSTOMIZATION_DESTINATION_KEYBOARD_THEME,
            keyboardThemeTarget = SettingsManager.KeyboardThemeTarget.SOFTWARE,
            keyboardThemeTab = KeyboardThemeEditorTab.Keys
        ),
        entry(
            SettingLinkIds.KEYBOARD_THEME_LED_COLORS,
            R.string.keyboard_theme_wizard_leds,
            R.string.keyboard_theme_wizard_leds_description,
            destination = SettingsDestination.Customization,
            customizationDestination = SettingsActivity.CUSTOMIZATION_DESTINATION_KEYBOARD_THEME,
            keyboardThemeTab = KeyboardThemeEditorTab.Colors
        ),

        entry(
            "status_bar.show_on_launcher",
            R.string.keyboard_bar_show_on_launcher,
            R.string.keyboard_bar_show_on_launcher_description,
            destination = SettingsDestination.Customization,
            customizationDestination = SettingsActivity.CUSTOMIZATION_DESTINATION_STATUS_BAR_BUTTONS
        ),
        entry(
            SettingLinkIds.KEYBOARD_BAR_HARDWARE_ONLY,
            R.string.hardware_only_mode_title,
            R.string.hardware_only_mode_description,
            destination = SettingsDestination.Customization,
            customizationDestination = SettingsActivity.CUSTOMIZATION_DESTINATION_STATUS_BAR_BUTTONS
        ),
        entry(
            "status_bar.hidden_apps",
            R.string.keyboard_bar_hidden_apps_title,
            R.string.keyboard_bar_hidden_apps_row_description,
            destination = SettingsDestination.Customization,
            customizationDestination = SettingsActivity.CUSTOMIZATION_DESTINATION_STATUS_BAR_BUTTONS
        ),
        // Modifier indicator chips (rendered on the modifiers screen)
        entry(
            SettingLinkIds.MODIFIERS_INDICATOR_BOTTOM_STRIP,
            R.string.modifier_indicators_bottom_strip,
            R.string.modifier_indicators_bottom_strip_description,
            destination = SettingsDestination.ModifierIndicators
        ),
        entry(
            SettingLinkIds.MODIFIERS_INDICATOR_MENU_BAR,
            R.string.modifier_indicators_menu_bar,
            R.string.modifier_indicators_menu_bar_description,
            destination = SettingsDestination.ModifierIndicators
        ),
        entry(
            SettingLinkIds.MODIFIERS_INDICATOR_STATUS_BAR,
            R.string.modifier_indicators_status_bar,
            R.string.modifier_indicators_status_bar_description,
            destination = SettingsDestination.ModifierIndicators
        ),
        entry(
            SettingLinkIds.MODIFIERS_CARET_BADGE,
            R.string.caret_modifier_badge_title,
            R.string.caret_modifier_badge_description,
            destination = SettingsDestination.ModifierIndicators
        ),
        entry(
            SettingLinkIds.MODIFIERS_CARET_BADGE_CUSTOM_COLORS,
            R.string.caret_badge_custom_colors_title,
            R.string.caret_badge_custom_colors_description,
            destination = SettingsDestination.ModifierIndicators
        ),
        entry(
            SettingLinkIds.MODIFIERS_CARET_BADGE_ARMED_COLOR,
            R.string.caret_badge_color_armed,
            R.string.caret_badge_color_armed_description,
            destination = SettingsDestination.ModifierIndicators
        ),
        entry(
            SettingLinkIds.MODIFIERS_CARET_BADGE_LOCKED_COLOR,
            R.string.caret_badge_color_locked,
            R.string.caret_badge_color_locked_description,
            destination = SettingsDestination.ModifierIndicators
        )
    ) + customizationSettingEntries() + inputDeviceSettingEntries() + systemSettingEntries()

    // Only localized rows that lost English title tokens need extra keywords.
    // Resolve from the original title resource so edits to the English title stay in sync.
    internal val koreanEnglishSearchTitles = setOf(
        R.string.app_enter_behaviour_enable_title,
        R.string.app_enter_behaviour_preset_title,
        R.string.dynamic_variation_resize_to_content_title,
        R.string.dynamic_variation_slot_count_title,
        R.string.hardware_only_mode_title,
        R.string.key_shortcuts_allow_in_text_fields_title,
        R.string.keyboard_bar_hidden_apps_title,
        R.string.keyboard_bar_hide_ime_caption_bar,
        R.string.keyboard_bar_ime_switcher_in_bar,
        R.string.keyboard_bar_show_on_launcher,
        R.string.keyboard_text_size_title,
        R.string.launcher_shortcuts_configure,
        R.string.launcher_shortcuts_title,
        R.string.layout_aware_ctrl_shortcuts_title,
        R.string.main_background_title,
        R.string.quick_launcher_animation_duration_title,
        R.string.quick_launcher_auto_start_single_title,
        R.string.quick_launcher_behaviour_title,
        R.string.quick_launcher_limit_results_title,
        R.string.quick_launcher_provider_title,
        R.string.quick_launcher_respect_keyboard_layout_title,
        R.string.quick_launcher_typo_tolerant_ranking_title,
        R.string.setting_link_haptic_duration,
        R.string.setting_link_max_icon_shrink,
        R.string.setting_link_quick_launcher_alias_first,
        R.string.setting_link_quick_launcher_favorite_color,
        R.string.setting_link_quick_launcher_highlight_favorites,
        R.string.setting_link_quick_launcher_icon_colors,
        R.string.setting_link_quick_launcher_source_navactions,
        R.string.setting_link_quick_launcher_source_plektra,
        R.string.setting_link_quick_launcher_static_top_highlight,
        R.string.setting_link_quick_launcher_top_match_color,
        R.string.setting_link_status_extended_left,
        R.string.setting_link_status_extended_right,
        R.string.setting_link_theme_hardware_chrome_rounding,
        R.string.setting_link_theme_hardware_dark_theme,
        R.string.setting_link_theme_hardware_light_theme,
        R.string.setting_link_theme_preview_viewport,
        R.string.setting_link_theme_software_chrome_rounding,
        R.string.setting_link_theme_software_dark_theme,
        R.string.setting_link_theme_software_light_theme,
        R.string.settings_category_sounds,
        R.string.shared_row_variations_first_title,
        R.string.static_variation_preset_title,
        R.string.status_bar_variations_visible_title,
        R.string.suggestions_bold_title,
        R.string.tap_haptic_system_title,
        R.string.titan2_elite_fill_bottom_corners_title,
        R.string.titan2_elite_rounded_corners_title,
        R.string.titan2_elite_top_corner_title,
        R.string.typing_sound_output_title,
        R.string.variation_customize_title,
        R.string.variation_global_layout_override_title,
    )

    internal val koreanEnglishTitleIds = setOf(
        "text_expansion.snippets.tab",
        "text_expansion.snippets.enter",
        "text_expansion.snippets.space",
        "text_expansion.snippets.prefix_space",
        "text_expansion.emoji_symbols.tab",
        "text_expansion.emoji_symbols.enter",
        "text_expansion.emoji_symbols.space",
        "text_expansion.emoji_symbols.prefix_space",
        "text_expansion.snippets.presentation",
        "text_expansion.emoji_symbols.presentation",
        "main.speech_recognition",
        SettingLinkIds.MAIN_TEXT_INPUT,
        SettingLinkIds.MAIN_STATUS_BAR_BUTTONS,
        SettingLinkIds.MAIN_CUSTOMIZATION,
        SettingLinkIds.MAIN_APP_ENTER_BEHAVIOR,
    )

    internal val w19cEnglishSearchTitles = setOf(
        R.string.settings_accessibility_live_read_title,
        R.string.settings_accessibility_second_row_title,
        R.string.settings_accessibility_suggestions_delay_title,
        R.string.settings_accessibility_overlapping_keys_title,
        R.string.trackpad_gestures_title,
        R.string.backup_now,
        R.string.restore_from_file,
        R.string.share_save_folder_title,
        R.string.share_gallery_album_title,
        R.string.swipe_incremental_threshold_title,
        R.string.trackpad_provider_title,
        R.string.trackpad_shizuku_device_title,
        R.string.trackpad_debug_title,
        R.string.key_correction_calibration_title,
        R.string.corner_calibration_title,
        R.string.settings_accessibility_bounce_keys_delay_link_title,
        R.string.trackpad_gesture_add_word_title,
        R.string.trackpad_gesture_add_word_full_width_title
    )

    private val entriesById: Map<String, SettingEntry> =
        entries.associateBy { it.id }

    /**
     * Invisible per-entry keyword strings that extend search beyond the
     * (partly visible) titles and summaries, e.g. synonyms such as "LED" for
     * modifier indicators or "layout" for input languages. These strings are
     * never rendered; they exist purely for [search]. Internal so tests can
     * assert that every assignment targets a registered entry.
     */
    internal val keywordsById: Map<String, Int> = mapOf(
        SettingLinkIds.MAIN_NAV_MODE to R.string.kw_main_nav_mode,
        SettingLinkIds.KEYBOARDS_DEVICES_KEYBOARD_SWITCHING_SHORTCUT to R.string.kw_keyboard_switching_shortcut,
        SettingLinkIds.TEXT_INPUT_HANGUL_DOUBLE_TAP to R.string.kw_hangul_double_tap,
        "text_expansion.snippets.manage" to R.string.kw_snippets_manage,
        SettingLinkIds.AUTO_CORRECTION_AUTO_REPLACE to R.string.kw_auto_replace,
        SettingLinkIds.AUTO_CORRECTION_USER_DICTIONARY to R.string.kw_user_dictionary,
        "speech.credentials" to R.string.kw_speech_credentials,
        "status_bar.presentation" to R.string.kw_status_bar_presentation,
        "on_screen.key_hints" to R.string.kw_on_screen_key_hints,
        SettingLinkIds.MAIN_KEYBOARDS_DEVICES to R.string.kw_main_keyboards_devices,
        SettingLinkIds.MAIN_MODIFIERS to R.string.kw_main_modifiers,
        SettingLinkIds.MAIN_CUSTOM_INPUT_STYLES to R.string.kw_main_custom_input_styles,
        SettingLinkIds.MAIN_TEXT_INPUT to R.string.kw_main_text_input,
        SettingLinkIds.MAIN_AUTO_CORRECTION to R.string.kw_main_auto_correction,
        SettingLinkIds.MAIN_KEYBOARD_THEME to R.string.kw_main_keyboard_theme,
        SettingLinkIds.MAIN_APP_APPEARANCE to R.string.kw_main_app_appearance,
        SettingLinkIds.APP_APPEARANCE_THEME_MODE to R.string.kw_app_appearance_theme_mode,
        SettingLinkIds.APP_APPEARANCE_DARK_SURFACE to R.string.kw_app_appearance_dark_surface,
        SettingLinkIds.APP_APPEARANCE_DYNAMIC_COLOR to R.string.kw_app_appearance_dynamic_color,
        SettingLinkIds.APP_APPEARANCE_KOREAN_DESCRIPTION_SIZE to R.string.kw_app_appearance_korean_description_size,
        SettingLinkIds.APP_APPEARANCE_SETTINGS_STYLE to R.string.kw_app_appearance_settings_style,
        SettingLinkIds.APP_APPEARANCE_SETTINGS_FULLSCREEN to R.string.kw_app_appearance_settings_fullscreen,
        SettingLinkIds.MAIN_APP_LANGUAGE to R.string.kw_main_app_language,
        SettingLinkIds.MAIN_CUSTOMIZATION to R.string.kw_main_customization,
        SettingLinkIds.MAIN_ADVANCED to R.string.kw_main_advanced,
        SettingLinkIds.MAIN_ACCESSIBILITY to R.string.kw_main_accessibility,
        SettingLinkIds.MAIN_ABOUT to R.string.kw_main_about,
        SettingLinkIds.TEXT_INPUT_AUTO_SPACE_PUNCTUATION to R.string.kw_text_input_auto_space_punctuation,
        SettingLinkIds.TEXT_INPUT_AUTO_SPACE_AFTER_SUGGESTION to R.string.kw_text_input_auto_space_after_suggestion,
        SettingLinkIds.TEXT_INPUT_SPACED_HYPHEN_TO_EN_DASH to R.string.kw_text_input_spaced_hyphen,
        SettingLinkIds.TEXT_INPUT_SMART_QUOTES to R.string.kw_text_input_smart_quotes,
        SettingLinkIds.TEXT_INPUT_EXPERIMENTAL_SMOOTH_CARET to R.string.kw_text_input_smooth_caret,
        SettingLinkIds.TEXT_INPUT_SHIFT_BACKSPACE_DELETE to R.string.kw_text_input_shift_backspace,
        SettingLinkIds.TEXT_INPUT_ALT_BACKSPACE_DELETE to R.string.kw_text_input_alt_backspace,
        SettingLinkIds.TEXT_INPUT_BACKSPACE_AT_START_DELETE to R.string.kw_text_input_backspace_start,
        SettingLinkIds.KEYBOARDS_DEVICES_ON_SCREEN_KEYBOARD to R.string.kw_keyboards_devices_on_screen,
        SettingLinkIds.KEYBOARDS_DEVICES_BUILT_IN_KEYBOARDS to R.string.kw_keyboards_devices_built_in,
        SettingLinkIds.KEYBOARDS_DEVICES_KEYBOARD_ACCESSORIES to R.string.kw_keyboards_devices_accessories,
        SettingLinkIds.AUTO_CORRECTION_LANGUAGES to R.string.kw_auto_correction_languages,
        SettingLinkIds.AUTO_CORRECTION_SUGGESTIONS to R.string.kw_auto_correction_suggestions,
        SettingLinkIds.AUTO_CORRECTION_SUGGESTIONS_PERSONALIZATION to R.string.kw_auto_correction_suggestions_personalization,
        SettingLinkIds.AUTO_CORRECTION_STARTER_WORDS to R.string.kw_auto_correction_starter_words,
        SettingLinkIds.AUTO_CORRECTION_ADD_WORD_BUTTON to R.string.kw_auto_correction_add_word_button,
        SettingLinkIds.AUTO_CORRECTION_AUTO_LEARN_WORDS to R.string.kw_auto_correction_auto_learn,
        SettingLinkIds.AUTO_CORRECTION_ACCENT_MATCHING to R.string.kw_auto_correction_accent_matching,
        SettingLinkIds.AUTO_CORRECTION_EXACT_TYPING to R.string.kw_auto_correction_exact_typing,
        SettingLinkIds.ACCESSIBILITY_SUGGESTIONS_DELAY to R.string.kw_accessibility_suggestions_delay,
        SettingLinkIds.ADVANCED_SWIPE_INCREMENTAL_THRESHOLD to R.string.kw_advanced_swipe_threshold,
        SettingLinkIds.ADVANCED_SHARE_SAVE_FOLDER to R.string.kw_share_save_folder,
        SettingLinkIds.ADVANCED_SHARE_GALLERY_ALBUM to R.string.kw_share_gallery_album,
        SettingLinkIds.MODIFIERS_LONG_PRESS_MODIFIER to R.string.kw_modifiers_long_press_modifier,
        SettingLinkIds.MODIFIERS_LONG_PRESS_THRESHOLD to R.string.kw_modifiers_long_press_threshold,
        SettingLinkIds.MODIFIERS_INDICATORS to R.string.kw_modifier_indicators,
        SettingLinkIds.CUSTOM_INPUT_STYLES_LAYOUT_MODE to R.string.kw_custom_input_styles_layout_mode,
        SettingLinkIds.CUSTOM_LANGUAGE_SWITCH to R.string.kw_language_switch,
        SettingLinkIds.LANGUAGE_SWITCH_KEY to R.string.kw_language_switch,
        SettingLinkIds.ABOUT_SUPPORT_KO_FI to R.string.kw_about_support_ko_fi,
        SettingLinkIds.ABOUT_SUPPORT_OPEN_COLLECTIVE to R.string.kw_about_support_open_collective,
        SettingLinkIds.ABOUT_PLEKTRA_GITHUB to R.string.kw_about_plektra_github,
        SettingLinkIds.KEYBOARD_THEME_TOGGLE_SHOW_LEDS to R.string.kw_theme_toggle_show_leds,
        SettingLinkIds.KEYBOARD_THEME_TOGGLE_DISTRIBUTE_SPACING to R.string.kw_theme_toggle_distribute_spacing,
        SettingLinkIds.KEYBOARD_THEME_TOGGLE_ORTHOLINEAR to R.string.kw_theme_toggle_ortholinear,
        SettingLinkIds.KEYBOARD_THEME_TOGGLE_ATTACH_POPUP to R.string.kw_theme_toggle_attach_popup,
        SettingLinkIds.KEYBOARD_THEME_TOGGLE_POPUP_TAIL to R.string.kw_theme_toggle_popup_tail,
        SettingLinkIds.KEYBOARD_THEME_TOGGLE_PREVIEW_ON_HOLD to R.string.kw_theme_toggle_preview_on_hold,
        SettingLinkIds.KEYBOARD_THEME_TOGGLE_CHARACTER_PICKER to R.string.kw_theme_toggle_character_picker,
        SettingLinkIds.KEYBOARD_THEME_LED_COLORS to R.string.kw_theme_led_colors,
        SettingLinkIds.MODIFIERS_INDICATOR_BOTTOM_STRIP to R.string.kw_indicator_bottom_strip,
        SettingLinkIds.MODIFIERS_INDICATOR_MENU_BAR to R.string.kw_indicator_menu_bar,
        SettingLinkIds.MODIFIERS_INDICATOR_STATUS_BAR to R.string.kw_indicator_status_bar,
        SettingLinkIds.MODIFIERS_CARET_BADGE to R.string.kw_caret_modifier_badge
    )

    fun byId(id: String): SettingEntry? = entriesById[
        when (id) {
            "status_bar.slim_left", "status_bar.slim_right" -> "status_bar.presentation"
            else -> id
        }
    ]

    /**
     * Returns an addressable row that is actually present for the current settings.
     * Conditional child rows fall back to the visible parent that enables them.
     */
    fun visibleTarget(context: Context, entry: SettingEntry): SettingEntry {
        var candidate = entry
        val visited = mutableSetOf<String>()
        while (!candidate.isAvailable(context) && visited.add(candidate.id)) {
            candidate = candidate.unavailableFallbackId?.let(entriesById::get) ?: return candidate
        }
        return candidate
    }

    fun buildLink(id: String): String = "$LINK_SCHEME://$LINK_HOST/$id"

    fun shareText(product: String, breadcrumb: String, title: String): String =
        listOf(product, breadcrumb, title).filter(String::isNotBlank).joinToString(" › ")

    fun parseSettingLinkUri(uri: Uri): String? =
        parseSettingLink(uri.scheme, uri.host, uri.path)

    fun parseSettingLink(scheme: String?, host: String?, path: String?): String? {
        val id = when {
            scheme == LINK_SCHEME && host == LINK_HOST ->
                path?.trim()?.removePrefix("/")
            else -> null
        }
        return id?.takeIf(settingIdPattern::matches)
    }

    /**
     * Screen titles used for breadcrumbs in search results and the link sheet.
     */
    val destinationTitles: Map<SettingsDestination, Int> = mapOf(
        SettingsDestination.Main to R.string.settings_title,
        SettingsDestination.KeyboardsDevices to R.string.keyboards_devices_title,
        SettingsDestination.TextInput to R.string.settings_category_text_input,
        SettingsDestination.SpeechRecognition to R.string.speech_settings_title,
        SettingsDestination.Accessibility to R.string.settings_category_accessibility,
        SettingsDestination.AutoCorrection to R.string.settings_category_auto_correction,
        SettingsDestination.Customization to R.string.settings_category_customization,
        SettingsDestination.NavMode to R.string.nav_mode_title,
        SettingsDestination.Advanced to R.string.settings_category_advanced,
        SettingsDestination.About to R.string.about_title,
        SettingsDestination.CustomInputStyles to R.string.custom_input_styles_title,
        SettingsDestination.AppLanguage to R.string.app_language_title,
        SettingsDestination.AppAppearance to R.string.app_appearance_title,
        SettingsDestination.Modifiers to R.string.modifiers_title,
        SettingsDestination.ModifierIndicators to R.string.modifiers_section_indicators
    )

    val keyboardsDevicesSubtitles: Map<KeyboardsDevicesDestination, Int> = mapOf(
        KeyboardsDevicesDestination.OnScreen to R.string.on_screen_keyboard_title,
        KeyboardsDevicesDestination.BuiltIn to R.string.built_in_keyboards_title,
        KeyboardsDevicesDestination.PowerKeyboard to R.string.keyboard_accessories_title
    )

    val customizationSubtitles: Map<String, Int> = mapOf(
        SettingsActivity.CUSTOMIZATION_DESTINATION_STATUS_BAR_BUTTONS to
            R.string.status_bar_buttons_title,
        SettingsActivity.CUSTOMIZATION_DESTINATION_LAUNCHER_SHORTCUTS to
            R.string.starter_launcher_shortcuts_title,
        SettingsActivity.CUSTOMIZATION_DESTINATION_APP_ENTER_BEHAVIOR to
            R.string.app_enter_behaviour_title,
        SettingsActivity.CUSTOMIZATION_DESTINATION_KEYBOARD_THEME to
            R.string.keyboard_theme_title,
        SettingsActivity.CUSTOMIZATION_DESTINATION_APP_ICON to
            R.string.app_icon_title,
        SettingsActivity.CUSTOMIZATION_DESTINATION_MAIN_BACKGROUND to
            R.string.main_background_title
    ) + customizationSettingSubtitles()

    // These pages use the customization host but are reached from the main screen.
    internal val customizationBreadcrumbParents: Map<String, String?> = mapOf(
        "status_bar_buttons" to null,
        "keyboard_theme" to null,
        "display_geometry" to null,
        "launcher_shortcuts" to null,
        "app_enter_behavior" to null,
        "keyboard_bar_buttons" to "status_bar_buttons",
        "keyboard_bar_variations" to "status_bar_buttons",
        "keyboard_theme_assignment" to "keyboard_theme",
        "launcher_shortcut_behavior" to "launcher_shortcuts",
        "launcher_shortcut_cosmetic" to "launcher_shortcuts",
        "launcher_shortcut_assignments" to "launcher_shortcuts"
    )

    internal fun breadcrumbTitles(route: SettingRoute): List<Int> = buildList {
        add(R.string.settings_title)
        val sub = route.customizationDestination
        if (route.destination == SettingsDestination.Customization &&
            customizationBreadcrumbParents.containsKey(sub)
        ) {
            customizationBreadcrumbParents[sub]?.let(customizationSubtitles::get)?.let(::add)
        } else {
            destinationTitles[route.destination]?.let(::add)
        }
        sub?.let(customizationSubtitles::get)?.let(::add)
        keyboardsDevicesSubtitles[route.keyboardsDevicesDestination]?.let(::add)
    }

    /**
     * Search across all registered entries. The query is split into tokens;
     * an entry matches only when every token matches, and ranks by the summed
     * per-token scores (see [scoreMatch]). Matching is case-insensitive and
     * diacritics-insensitive on the localized title, summary, and invisible
     * keywords.
     */
    fun search(context: Context, query: String): List<SettingEntry> {
        val tokens = tokenizeForSearch(query)
        if (tokens.isEmpty()) return emptyList()
        val english = if (context.resources.configuration.locales[0].language == "ko") {
            context.createConfigurationContext(Configuration().apply { setLocale(Locale.ENGLISH) })
        } else null
        data class Scored(val entry: SettingEntry, val score: Int, val sortKey: String)

        return entries.asSequence()
            .filter { entry -> entry.isAvailable(context) }
            .mapNotNull { entry ->
            val title = normalizeForSearch(context.getString(entry.displayTitleRes(context)))
            val summary = entry.summaryRes?.let { normalizeForSearch(context.getString(it)) }
            val preserveAboutEnglish = entry.id == SettingLinkIds.ABOUT_PLEKTRA_GITHUB ||
                entry.id == SettingLinkIds.ABOUT_SUPPORT_KO_FI
            val keywords = normalizeForSearch(listOfNotNull(
                keywordsById[entry.id]?.let(context::getString),
                if (english != null && (entry.titleRes in koreanEnglishSearchTitles ||
                        entry.titleRes in w19cEnglishSearchTitles || entry.id in koreanEnglishTitleIds ||
                        preserveAboutEnglish)
                ) english.getString(entry.titleRes) else null,
                if (english != null && preserveAboutEnglish) entry.summaryRes?.let(english::getString) else null,
                if (english != null && preserveAboutEnglish) keywordsById[entry.id]?.let(english::getString) else null,
                if (entry.id == SettingLinkIds.CUSTOM_INPUT_STYLES_LAYOUT_MODE)
                    context.getString(R.string.ordinary_keywords) + " " + context.getString(R.string.keyboard_layout_mode_title)
                else null,
                breadcrumbTitles(entry.route).drop(1)
                    .joinToString(" ", transform = context::getString),
                entry.id.replace('.', ' ').replace('_', ' ')
            ).joinToString(" "))
            var score = 0
            for (token in tokens) {
                score += tokenScore(title, summary, keywords, token) ?: return@mapNotNull null
            }
            Scored(entry, score, title)
            }
            .sortedWith(compareByDescending<Scored> { it.score }.thenBy { it.sortKey })
            .map { it.entry }
            .toList()
    }

    /**
     * Token-based relevance: title prefix (6) › title word prefix (4) › title
     * substring (2) › summary/keyword word prefix (1) › summary/keyword
     * substring (0); tokens are summed. Returns null when any token matches
     * nowhere. Diacritics are folded, so "grosse" matches "große".
     */
    fun scoreMatch(
        title: String,
        summary: String?,
        normalizedQuery: String,
        keywords: String? = null
    ): Int? {
        val tokens = tokenizeForSearch(normalizedQuery)
        if (tokens.isEmpty()) return null
        val normalizedTitle = normalizeForSearch(title)
        val normalizedSummary = summary?.let { normalizeForSearch(it) }
        val normalizedKeywords = keywords?.let { normalizeForSearch(it) }
        var total = 0
        for (token in tokens) {
            total += tokenScore(normalizedTitle, normalizedSummary, normalizedKeywords, token)
                ?: return null
        }
        return total
    }

    private fun tokenScore(title: String, summary: String?, keywords: String?, token: String): Int? =
        when {
            title.startsWith(token) -> 6
            title.split(SEARCH_TOKEN_SEPARATOR).any { it.startsWith(token) } -> 4
            title.contains(token) -> 2
            listOfNotNull(summary, keywords)
                .any { text -> text.split(SEARCH_TOKEN_SEPARATOR).any { it.startsWith(token) } } -> 1
            listOfNotNull(summary, keywords).any { it.contains(token) } -> 0
            else -> null
        }

    private fun tokenizeForSearch(query: String): List<String> =
        normalizeForSearch(query).split(SEARCH_TOKEN_SEPARATOR).filter { it.isNotEmpty() }

    private fun normalizeForSearch(text: String): String =
        Normalizer.normalize(text.lowercase().replace("ß", "ss"), Normalizer.Form.NFD)
            .replace(MARK_REGEX, "")

    private val SEARCH_TOKEN_SEPARATOR = Regex("[^\\p{L}\\p{N}]+")
    private val MARK_REGEX = Regex("\\p{M}+")
}
