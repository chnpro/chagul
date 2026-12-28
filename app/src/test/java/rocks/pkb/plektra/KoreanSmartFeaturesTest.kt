package rocks.pkb.plektra

import java.io.File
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
class KoreanSmartFeaturesTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val ko by lazy { AppLocaleManager.wrapContext(app, "ko") }

    @Test fun smartFeaturesIncludesAllThreeGroups() {
        // KoreanSettingsCommonTest checks duplicates, blank values, formats and line breaks.
        val file = listOf("src/main/res", "app/src/main/res")
            .map { File(it, "values-ko/smart_features.xml") }.first { it.isFile }
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(file).getElementsByTagName("string")
        val names = (0 until nodes.length).mapTo(mutableSetOf()) {
            nodes.item(it).attributes.getNamedItem("name").nodeValue
        }
        for (group in listOf(smartInputIds, correctionIds, speechIds)) {
            val missing = group - names
            assertTrue("Missing from smart_features.xml: $missing", missing.isEmpty())
        }
    }

    private fun containsAll(id: Int, vararg fragments: String) {
        val value = ko.getString(id)
        for (fragment in fragments) assertTrue("Missing '$fragment' in '$value'", value.contains(fragment))
    }

    @Test fun localizedTitlesDistinguishExpansionRulesAndDictionaryCorrection() {
        for ((id, english, korean) in listOf(
            Triple(R.string.text_expansion_title, "Text expansion", "문구 확장"),
            Triple(R.string.snippets_title, "Snippets", "단축문자"),
            Triple(R.string.snippets_value_label, "Replacement text", "치환 문구"),
            Triple(R.string.auto_correct_title, "Text replacements", "텍스트 치환"),
            Triple(R.string.auto_correct_auto_replace_title, "Automatic correction", "사전 기반 자동 교정"),
            Triple(R.string.auto_correct_section_suggestions, "Suggestions", "단어 추천"),
            Triple(R.string.speech_provider_title, "Provider", "제공자"),
            Triple(R.string.speech_key_placeholder, "Enter a key", "API 키 입력")
        )) {
            assertEquals(english, app.getString(id))
            assertEquals(korean, ko.getString(id))
        }
        containsAll(R.string.auto_correct_languages_description, "치환 규칙", "사전 기반 자동 교정보다 먼저")
        containsAll(R.string.auto_correct_auto_replace_requires_suggestions, ko.getString(R.string.experimental_suggestions_title))
    }

    @Test fun doubleTapExplainsHardwareLayoutTimingAndBounceFiltering() {
        containsAll(R.string.hangul_double_tap_description, "표준 두벌식", "같은 물리 키", "두 번",
            "ㄲ, ㄸ, ㅃ, ㅆ, ㅉ, ㅒ, ㅖ", "학교", "하꾜")
        assertEquals("더블탭 판정 시간", ko.getString(R.string.hangul_double_tap_interval_title))
        containsAll(R.string.hangul_double_tap_bounce_hint, "반복 키 입력 방지", "먼저", "더블탭 판정 시간보다 길면")
        assertEquals("멀티탭", ko.getString(R.string.keyboard_layout_multitap_badge))
    }

    @Test fun punctuationHelpMatchesBothColumnLabelsAndPreservesParagraphs() {
        val paragraphs = ko.getString(R.string.auto_space_punctuation_help_text).split("\n\n")
        assertEquals(2, paragraphs.size)
        assertTrue(paragraphs[0].contains(ko.getString(R.string.auto_space_punctuation_before_column)))
        assertTrue(paragraphs[0].contains("직접 입력한 공백은 유지"))
        assertTrue(paragraphs[1].contains(ko.getString(R.string.auto_space_punctuation_after_column)))
        assertTrue(paragraphs[1].contains("Enter"))
        for (name in listOf("french_punctuation_spacing", "french_punctuation_only_french")) {
            assertTrue(SettingLinkRegistry.byId("text_input.$name") == null)
            for (field in listOf("title", "description")) {
                assertEquals(0, ko.resources.getIdentifier(name + "_" + field, "string", ko.packageName))
            }
        }
    }

    @Test fun prefixlessSpaceIsIndependentOfPrefixedExpansionAndPreservesLiteralExamples() {
        containsAll(R.string.text_expansion_description, "단축문자", "이모지·기호 단축 코드")
        containsAll(R.string.snippets_enable_description, "접두사 뒤에")
        containsAll(R.string.snippets_manage_description, "치환 문구", "여러 줄")
        containsAll(R.string.snippets_prefixless_description, "이 설정을 켜고", "각 항목", "전체를 정확히",
            "수정 키 없이 Space", "영문 대소문자는 구분하지 않습니다")
        containsAll(R.string.snippets_prefixless_clipboard, "클립보드", "접두사가 필요")
        assertEquals("치환 후 공백 추가", ko.getString(R.string.snippets_add_space))
        containsAll(R.string.snippets_no_space_help, "꺼도", "Space로 치환", "공백과 줄바꿈은 유지")
        containsAll(R.string.expansion_space_description, "정확히 일치", "공백을 추가")
        val variables = Regex("[{][a-z]+[}]").findAll(ko.getString(R.string.snippets_placeholders_help))
        assertEquals(listOf("{date}", "{time}", "{datetime}", "{isodate}", "{day}", "{clipboard}"),
            variables.map { it.value }.toList())
        containsAll(R.string.emoji_shortcodes_enable_description, ":name")
        containsAll(R.string.symbol_shortcodes_enable_description, ":name")
        containsAll(R.string.emoji_symbols_close_title, ":name:")
    }

    @Test fun replacementDialogAndDictionaryUseDistinctEmptyStates() {
        assertEquals("원문", ko.getString(R.string.add_substitution_trigger_label))
        assertEquals("치환 결과 · 예시", ko.getString(R.string.add_substitution_replacement_label, "예시"))
        containsAll(R.string.add_substitution_also_dictionary, "치환 결과", "개인 사전")
        assertEquals("검색…", ko.getString(R.string.auto_correct_search_placeholder))
        assertEquals("검색 결과가 없습니다.", ko.getString(R.string.auto_correct_no_corrections_found))
        containsAll(R.string.auto_correct_no_corrections, "치환 규칙", "+")
        assertEquals("아직 저장한 단어가 없습니다.", ko.getString(R.string.user_dict_empty_state))
        assertEquals("단어 추가", ko.getString(R.string.user_dict_add_button))
    }

    @Test fun exactTypingReusesTheBrowserNameAndPreservesCommandCase() {
        assertEquals("목록에서 앱 제거", ko.getString(R.string.app_enter_behaviour_remove_app))
        assertEquals("이 웹 앱은 브라우저에서 실행되므로 브라우저에도 ‘입력 그대로 사용’이 적용됩니다.",
            ko.getString(R.string.app_raw_mode_webapk_note, "브라우저"))
        containsAll(R.string.app_raw_mode_description, "`ls -la`", "`Ls -la.`")
    }

    @Test fun autoLearningExplainsWhatIsCountedDeletedAndRetained() {
        assertEquals("3회 사용 후", ko.getString(R.string.auto_correct_auto_learn_after, 3))
        containsAll(R.string.auto_correct_auto_learn_description, "실험적 단어 추천", "맞춤 단어 추천", "키보드 바")
        containsAll(R.string.auto_correct_auto_learn_info, "다음 단어", "세 개 미만", "48자", "언어별",
            "두벌식", "다시 학습하지 않습니다", "사용 횟수는 삭제", "학습한 단어는 유지")
    }

    @Test fun providerLabelsAndErrorsUseOnlySyntheticFormatArguments() {
        for (provider in listOf("OpenAI", "OpenRouter")) {
            assertEquals("$provider API 키", ko.getString(R.string.speech_provider_key, provider))
        }
        containsAll(R.string.speech_key_valid, "인증에 성공", "모델 사용 권한", "크레딧", "변환할 때")
        containsAll(R.string.speech_zdr_description, "OpenRouter", "모델", "전송 전에도 다시 확인")
        containsAll(R.string.speech_zdr_compact, "ZDR 지원 여부", "필터링", "실제 보관은 제공자가 관리")
        containsAll(R.string.speech_zdr_unavailable, "ZDR 음성 모델이 없습니다")
        containsAll(R.string.speech_zdr_unavailable, "오디오는 전송되지 않습니다")
        containsAll(R.string.speech_error_live, "OpenAI", "GPT Live Transcribe")
        containsAll(R.string.speech_external_enable, "Android", "FUTO Voice Input")
        assertEquals("음성을 인식하지 못했습니다(HTTP 503).", ko.getString(R.string.speech_error_http, 503))
    }

    @Test fun speechDurationSilenceAndMicrophoneActionsRemainDistinct() {
        assertEquals("현재 입력 언어를 우선 사용하고, 사용할 수 없으면 기기 언어를 사용합니다. 둘 다 사용할 수 없으면 인식기가 언어를 선택합니다.", ko.getString(R.string.speech_language_description))
        assertEquals("최대 녹음 시간", ko.getString(R.string.speech_duration_title))
        assertEquals("5분", ko.getString(R.string.speech_duration_minutes, 5L))
        containsAll(R.string.speech_duration_description, ko.getString(R.string.speech_pause_title), "별도로")
        assertEquals("3초 후 종료됩니다. 계속하려면 말씀하세요.", ko.getString(R.string.speech_pause_countdown, 3))
        containsAll(R.string.speech_recording_state, "녹음 중", "누르면 종료")
        for (id in listOf(R.string.speech_processing, R.string.speech_processing_state)) {
            containsAll(id, "변환 중", "누르면 취소")
        }
        assertEquals("음성 입력", ko.getString(R.string.status_bar_button_microphone_description))
        assertEquals("켜짐", ko.getString(R.string.status_bar_state_on))
        assertEquals("꺼짐", ko.getString(R.string.status_bar_state_off))
    }

    private fun find(query: String, id: String) = SettingLinkRegistry.search(ko, query).singleOrNull { it.id == id }

    @Test fun dedicatedSearchKeywordsKeepEnglishPhrasesAndAddKoreanTerms() {
        val registered = SettingLinkRegistry.keywordsById.values.associateBy {
            app.resources.getResourceEntryName(it)
        }
        for (name in (smartInputIds + correctionIds + speechIds).filter { it.startsWith("kw_") }) {
            val id = registered.getValue(name)
            val english = app.getString(id).split(',').map { it.trim() }
            val localized = ko.getString(id).split(',').map { it.trim() }
            assertTrue(name, localized.containsAll(english))
            assertTrue(name, localized.any { term -> term.any { it in '가'..'힣' } })
        }
    }

    @Test fun localizedSearchFindsRegisteredTargetsRegardlessOfRank() {
        for ((query, id) in listOf(
            "쌍자음" to SettingLinkIds.TEXT_INPUT_HANGUL_DOUBLE_TAP,
            "더블탭" to SettingLinkIds.TEXT_INPUT_HANGUL_DOUBLE_TAP,
            "문구 확장" to SettingLinkIds.TEXT_INPUT_TEXT_EXPANSION,
            "단축문자" to "text_expansion.snippets.manage",
            "접두사 없이" to "text_expansion.snippets.prefixless",
            "curly quotes" to SettingLinkIds.TEXT_INPUT_SMART_QUOTES
        )) {
            assertEquals(query, SettingsDestination.TextInput, find(query, id)?.route?.destination)
        }
        for ((query, id) in listOf(
            "텍스트 치환" to SettingLinkIds.AUTO_CORRECTION_TEXT_REPLACEMENTS,
            "사전 기반 자동 교정" to SettingLinkIds.AUTO_CORRECTION_AUTO_REPLACE,
            "개인 사전" to SettingLinkIds.AUTO_CORRECTION_USER_DICTIONARY,
            "exact typing" to SettingLinkIds.AUTO_CORRECTION_EXACT_TYPING
        )) {
            assertEquals(query, SettingsDestination.AutoCorrection, find(query, id)?.route?.destination)
        }
        for (term in listOf("단어 추천", "suggestions")) {
            val route = requireNotNull(find(term, SettingLinkIds.AUTO_CORRECTION_SUGGESTIONS)).route
            assertEquals(SettingsDestination.Customization, route.destination)
            assertEquals(SettingsActivity.CUSTOMIZATION_DESTINATION_STATUS_BAR_BUTTONS, route.customizationDestination)
        }
        assertEquals(SettingsDestination.SpeechRecognition, find("음성 입력", "main.speech_recognition")?.route?.destination)
        assertEquals(SettingsDestination.SpeechRecognition, find("API 키", "speech.credentials")?.route?.destination)
    }

    @Test fun disabledChildrenLeaveSearchAndLinksResolveToTheirParent() {
        val parents = mapOf(
            "text_input.hangul_double_tap_interval" to "text_input.hangul_double_tap",
            "text_input.auto_capitalize_respect_manual_shift_off" to "text_input.auto_capitalize",
            "text_input.auto_capitalize_restricted_fields" to "text_input.auto_capitalize",
            "text_input.auto_show_respect_app_visibility" to "text_input.auto_show_keyboard",
            "text_input.search_bar_waits" to "text_input.auto_show_keyboard",
            "auto_correction.languages" to "auto_correction.text_replacements",
            "auto_correction.max_distance" to "auto_correction.auto_replace",
            "auto_correction.auto_learn_words" to "auto_correction.suggestions_personalization"
        )
        for (enabled in listOf(false, true)) {
            SettingsManager.setHangulDoubleTapEnabled(ko, enabled)
            SettingsManager.setAutoCapitalizeFirstLetter(ko, enabled)
            SettingsManager.setFrenchPunctuationSpacing(ko, enabled)
            assertFalse(SettingsManager.shouldApplyFrenchPunctuationSpacing(ko))
            SettingsManager.setAutoShowKeyboard(ko, enabled)
            SettingsManager.setAutoCorrectEnabled(ko, enabled)
            SettingsManager.setExperimentalSuggestionsEnabled(ko, enabled)
            SettingsManager.setAutoReplaceOnSpaceEnter(ko, enabled)
            SettingsManager.setSuggestionsPersonalizationEnabled(ko, enabled)
            for ((id, parent) in parents) {
                val entry = requireNotNull(SettingLinkRegistry.byId(id))
                val term = ko.getString(entry.titleRes)
                assertEquals(id, enabled, find(term, id) != null)
                assertEquals(id, if (enabled) id else parent, SettingLinkRegistry.visibleTarget(ko, entry).id)
            }
        }
        SettingsManager.setExperimentalSuggestionsEnabled(ko, false)
        assertFalse(requireNotNull(SettingLinkRegistry.byId(SettingLinkIds.AUTO_CORRECTION_MAX_DISTANCE)).isAvailable(ko))
    }

    private val smartInputIds = setOf(
        "auto_capitalize_after_period_description",
        "auto_capitalize_after_period_title",
        "auto_capitalize_description",
        "auto_capitalize_respect_manual_shift_off_description",
        "auto_capitalize_respect_manual_shift_off_title",
        "auto_capitalize_restricted_fields_description",
        "auto_capitalize_restricted_fields_title",
        "auto_capitalize_title",
        "auto_show_keyboard_description",
        "auto_show_keyboard_title",
        "auto_show_respect_app_visibility_description",
        "auto_show_respect_app_visibility_title",
        "auto_space_after_suggestion_description",
        "auto_space_after_suggestion_title",
        "auto_space_punctuation_after_column",
        "auto_space_punctuation_before_column",
        "auto_space_punctuation_character_column",
        "auto_space_punctuation_choose_off",
        "auto_space_punctuation_dialog_instruction",
        "auto_space_punctuation_help_action",
        "auto_space_punctuation_help_text",
        "auto_space_punctuation_help_title",
        "auto_space_punctuation_reset",
        "auto_space_punctuation_title",
        "backspace_at_start_delete_title",
        "comma_space_description",
        "comma_space_title",
        "delete_alternatives_description",
        "delete_alternatives_nav_mode_title",
        "delete_alternatives_selection_hint",
        "double_space_to_period_description",
        "double_space_to_period_title",
        "emoji_shortcodes_enable_description",
        "emoji_shortcodes_enable_title",
        "emoji_symbols_close_description",
        "emoji_symbols_close_title",
        "emoji_symbols_title",
        "expansion_enter_description",
        "expansion_enter_title",
        "expansion_prefix_space_description",
        "expansion_prefix_space_title",
        "expansion_presentation_bar",
        "expansion_presentation_off",
        "expansion_presentation_popup",
        "expansion_presentation_title",
        "expansion_space_description",
        "expansion_space_title",
        "expansion_tab_description",
        "expansion_tab_title",
        "experimental_smooth_caret_description",
        "experimental_smooth_caret_title",
        "hangul_double_tap_bounce_hint",
        "hangul_double_tap_description",
        "hangul_double_tap_interval_description",
        "hangul_double_tap_interval_title",
        "hangul_double_tap_title",
        "kw_text_input_alt_backspace",
        "kw_text_input_auto_space_after_suggestion",
        "kw_text_input_auto_space_punctuation",
        "kw_text_input_backspace_start",
        "kw_text_input_shift_backspace",
        "kw_text_input_smart_quotes",
        "kw_text_input_smooth_caret",
        "kw_text_input_spaced_hyphen",
        "mid_word_quote_to_apostrophe_description",
        "mid_word_quote_to_apostrophe_title",
        "search_bar_waits_description",
        "search_bar_waits_title",
        "settings_style_label",
        "smart_quotes_title",
        "snippets_add",
        "snippets_add_space",
        "snippets_delete",
        "snippets_duplicate",
        "snippets_edit",
        "snippets_empty",
        "snippets_enable_description",
        "snippets_enable_title",
        "snippets_manage_description",
        "snippets_manage_title",
        "snippets_no_space_help",
        "snippets_placeholders_help",
        "snippets_prefix_description",
        "snippets_prefix_error",
        "snippets_prefix_title",
        "snippets_prefixless_allow",
        "snippets_prefixless_clipboard",
        "snippets_prefixless_description",
        "snippets_prefixless_title",
        "snippets_save",
        "snippets_shortcut_help",
        "snippets_shortcut_label",
        "snippets_title",
        "snippets_update_failed",
        "snippets_value_label",
        "spaced_hyphen_to_en_dash_title",
        "symbol_shortcodes_enable_description",
        "symbol_shortcodes_enable_title",
        "text_expansion_description",
        "text_expansion_title",
        "text_input_section_capitalization",
        "text_input_section_delete",
        "text_input_section_keyboard_behavior",
        "text_input_section_korean",
        "text_input_section_spacing_punctuation",
        "text_input_section_typography"
    )

    private val correctionIds = setOf(
        "add_substitution_also_dictionary",
        "add_substitution_failed",
        "add_substitution_replacement_label",
        "add_substitution_saved",
        "add_substitution_title",
        "add_substitution_trigger_label",
        "app_enter_behaviour_add_app",
        "app_enter_behaviour_remove_app",
        "app_picker_cancel",
        "app_picker_search_placeholder",
        "app_picker_title",
        "app_raw_mode_description",
        "app_raw_mode_row_description",
        "app_raw_mode_title",
        "app_raw_mode_webapk_note",
        "auto_correct_accent_matching_title",
        "auto_correct_add_correction",
        "auto_correct_add_replacement_to_dictionary",
        "auto_correct_add_word_button_description",
        "auto_correct_add_word_button_title",
        "auto_correct_at_least_one_language_required",
        "auto_correct_auto_learn_after",
        "auto_correct_auto_learn_description",
        "auto_correct_auto_learn_info",
        "auto_correct_auto_learn_off",
        "auto_correct_auto_learn_title",
        "auto_correct_auto_replace_description",
        "auto_correct_auto_replace_requires_suggestions",
        "auto_correct_auto_replace_title",
        "auto_correct_cancel",
        "auto_correct_corrected",
        "auto_correct_custom_languages",
        "auto_correct_delete",
        "auto_correct_edit",
        "auto_correct_edit_correction",
        "auto_correct_edit_description",
        "auto_correct_edit_type_ranking_description",
        "auto_correct_edit_type_ranking_title",
        "auto_correct_follow_active_languages_description",
        "auto_correct_follow_active_languages_title",
        "auto_correct_keyboard_bar_link_description",
        "auto_correct_keyboard_proximity_description",
        "auto_correct_keyboard_proximity_title",
        "auto_correct_languages_description",
        "auto_correct_languages_title",
        "auto_correct_manage_user_dict_description",
        "auto_correct_manage_user_dict_title",
        "auto_correct_max_distance_description",
        "auto_correct_max_distance_off",
        "auto_correct_max_distance_title",
        "auto_correct_no_corrections",
        "auto_correct_no_corrections_found",
        "auto_correct_original",
        "auto_correct_other_languages",
        "auto_correct_ricette_plektra_description",
        "auto_correct_save",
        "auto_correct_search_description",
        "auto_correct_search_placeholder",
        "auto_correct_section_suggestions",
        "auto_correct_settings_description",
        "auto_correct_settings_title",
        "auto_correct_starter_words_description",
        "auto_correct_starter_words_title",
        "auto_correct_suggestions_personalization_description",
        "auto_correct_suggestions_personalization_title",
        "auto_correct_suggestions_toggle_title",
        "auto_correct_system_language",
        "auto_correct_title",
        "auto_correct_title_description",
        "experimental_suggestions_subtitle",
        "experimental_suggestions_title",
        "kw_auto_correction_accent_matching",
        "kw_auto_correction_add_word_button",
        "kw_auto_correction_auto_learn",
        "kw_auto_correction_exact_typing",
        "kw_auto_correction_languages",
        "kw_auto_correction_starter_words",
        "kw_auto_correction_suggestions",
        "kw_auto_correction_suggestions_personalization",
        "user_dict_add_button",
        "user_dict_add_hint",
        "user_dict_auto_learn_link_description",
        "user_dict_auto_learned_label",
        "user_dict_edit_title",
        "user_dict_empty_state",
        "user_dict_title"
    )

    private val speechIds = setOf(
        "alt_ctrl_speech_shortcut_description",
        "alt_ctrl_speech_shortcut_title",
        "speech_android_availability",
        "speech_api_key_title",
        "speech_duration_description",
        "speech_duration_minutes",
        "speech_duration_one_minute",
        "speech_duration_title",
        "speech_duration_unlimited",
        "speech_error_auth",
        "speech_error_credits",
        "speech_error_http",
        "speech_error_live",
        "speech_error_rate_limit",
        "speech_external_enable",
        "speech_external_install",
        "speech_external_missing",
        "speech_external_settings",
        "speech_futo_description",
        "speech_key_check",
        "speech_key_checking",
        "speech_key_hide",
        "speech_key_missing",
        "speech_key_placeholder",
        "speech_key_remove",
        "speech_key_save",
        "speech_key_save_error",
        "speech_key_saved",
        "speech_key_show",
        "speech_key_valid",
        "speech_language_description",
        "speech_model_audio",
        "speech_model_live",
        "speech_model_title",
        "speech_model_transcription",
        "speech_models_loading",
        "speech_models_refresh",
        "speech_pause_countdown",
        "speech_pause_default",
        "speech_pause_long",
        "speech_pause_manual",
        "speech_pause_short",
        "speech_pause_title",
        "speech_preview_continuous",
        "speech_preview_description",
        "speech_preview_three_words",
        "speech_preview_title",
        "speech_processing",
        "speech_processing_state",
        "speech_provider_android_short",
        "speech_provider_futo_short",
        "speech_provider_key",
        "speech_provider_openai_short",
        "speech_provider_router_short",
        "speech_provider_title",
        "speech_recognition_error_generic",
        "speech_recognition_error_network",
        "speech_recognition_error_no_match",
        "speech_recognition_error_not_available",
        "speech_recognition_error_permission",
        "speech_recognition_error_timeout",
        "speech_recognition_prompt",
        "speech_recording_state",
        "speech_system_pause_description",
        "speech_zdr_compact",
        "speech_zdr_docs",
        "speech_zdr_unavailable",
        "status_bar_button_microphone_description",
        "status_bar_state_off",
        "status_bar_state_on"
    )
}
