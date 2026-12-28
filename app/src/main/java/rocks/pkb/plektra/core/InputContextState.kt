package rocks.pkb.plektra.core

import android.text.InputType
import android.view.inputmethod.EditorInfo

/**
 * Immutable snapshot of the active input field. Extracted once per EditorInfo
 * to avoid duplicating the same detection logic across the IME.
 */
data class InputContextState(
    val isEditable: Boolean,
    val isReallyEditable: Boolean,
    val inputClass: Int,
    val inputVariation: Int,
    val inputType: Int,
    val restrictedReason: RestrictedReason?,
    val isAppRawMode: Boolean = false,
    val noPersonalizedLearning: Boolean = false,
    val isSnippetEditor: Boolean = false,
    val isInternalSearch: Boolean = false
) {

    val isPhoneField: Boolean
        get() = inputClass == InputType.TYPE_CLASS_PHONE

    val isNumericField: Boolean
        get() = inputClass == InputType.TYPE_CLASS_NUMBER || isPhoneField

    // Granular flags for different smart features
    // These allow fine-grained control over what to disable based on field type
    
    /**
     * Disable word suggestions (dictionary-based suggestions).
     * Disabled for: PASSWORD, URI, EMAIL, FILTER, LITERAL_ENTRY
     */
    val shouldDisableSuggestions: Boolean
        get() = isAppRawMode || restrictedReason != null

    /**
     * Disable usage-based learning and personalized ranking/predictions.
     * Disabled for restricted fields, raw-mode apps, and private/incognito editors
     * that set [EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING].
     */
    val shouldDisablePersonalizedLearning: Boolean
        get() = shouldDisableSuggestions || noPersonalizedLearning
    
    /**
     * Disable auto-correction (automatic word replacement).
     * Disabled for: PASSWORD, URI, EMAIL, FILTER, LITERAL_ENTRY
     */
    val shouldDisableAutoCorrect: Boolean
        get() = isAppRawMode || restrictedReason != null
    
    /**
     * Disable auto-capitalization (automatic capitalization after period/enter).
     * Disabled for: PASSWORD, URI, EMAIL, FILTER, LITERAL_ENTRY
     */
    val shouldDisableAutoCapitalize: Boolean
        get() = isAppRawMode || restrictedReason != null
    
    /**
     * Disable double-space-to-period conversion.
     * Disabled for: PASSWORD, URI, EMAIL, FILTER, LITERAL_ENTRY
     */
    val shouldDisableDoubleSpaceToPeriod: Boolean
        get() = isAppRawMode || restrictedReason != null
    
    /**
     * Disable character variations (accented characters, special variants).
     * Disabled for: EMAIL (no accents in email addresses)
     * Enabled for: URI (browsers use URI fields as search bars), PASSWORD (accents may be needed), FILTER (accents in search queries)
     */
    val shouldDisableVariations: Boolean
        get() = restrictedReason == RestrictedReason.EMAIL
    
    /**
     * Field requires all characters to be capitalized (textCapCharacters flag).
     * When this is true, caps lock should be enabled automatically.
     */
    val requiresCapCharacters: Boolean
        get() = (inputType and InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) != 0
    
    /**
     * Field requires first letter of each word to be capitalized (textCapWords flag).
     * When this is true, the first letter after space/punctuation should be capitalized.
     */
    val requiresCapWords: Boolean
        get() = (inputType and InputType.TYPE_TEXT_FLAG_CAP_WORDS) != 0
    
    /**
     * Field requires first letter of each sentence to be capitalized (textCapSentences flag).
     * When this is true, the first letter after sentence-ending punctuation should be capitalized.
     */
    val requiresCapSentences: Boolean
        get() = (inputType and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0
    
    // Legacy flag for backward compatibility (maps to shouldDisableSuggestions)
    // TODO: Gradually replace all usages with specific flags
    val shouldDisableSmartFeatures: Boolean
        get() = shouldDisableSuggestions

    val isPasswordField: Boolean
        get() = restrictedReason == RestrictedReason.PASSWORD

    val isUriField: Boolean
        get() = restrictedReason == RestrictedReason.URI

    val isEmailField: Boolean
        get() = restrictedReason == RestrictedReason.EMAIL

    val isFilterField: Boolean
        get() = restrictedReason == RestrictedReason.FILTER

    enum class RestrictedReason {
        PASSWORD,
        URI,
        EMAIL,
        FILTER,
        LITERAL_ENTRY
    }

    companion object {

        // A field-scoped request; no application-wide preferences are changed.
        const val SEARCH_IME_OPTION = "rocks.pkb.plektra.internal_search"
        const val SNIPPET_IME_OPTION = "rocks.pkb.plektra.snippet_editor"
        const val LITERAL_ENTRY_IME_OPTION = "rocks.pkb.plektra.literal_entry"

        val EMPTY = InputContextState(
            isEditable = false,
            isReallyEditable = false,
            inputClass = InputType.TYPE_NULL,
            inputVariation = 0,
            inputType = InputType.TYPE_NULL,
            restrictedReason = null
        )

        fun fromEditorInfo(info: EditorInfo?, isRawModeApp: Boolean = false): InputContextState {
            if (info == null) {
                return EMPTY
            }

            val inputType = info.inputType
            val inputClass = inputType and InputType.TYPE_MASK_CLASS
            val inputVariation = inputType and InputType.TYPE_MASK_VARIATION

            val isTextInput = inputClass != InputType.TYPE_NULL
            val isNotNoInput = inputClass != 0
            val isEditable = isTextInput && isNotNoInput

            val isReallyEditable = isEditable && (
                inputClass == InputType.TYPE_CLASS_TEXT ||
                inputClass == InputType.TYPE_CLASS_NUMBER ||
                inputClass == InputType.TYPE_CLASS_PHONE ||
                inputClass == InputType.TYPE_CLASS_DATETIME
            )

            // Check URI first (more specific) before password variations
            val restrictedReason = when {
                inputClass == InputType.TYPE_CLASS_TEXT && inputVariation == InputType.TYPE_TEXT_VARIATION_URI ->
                    RestrictedReason.URI

                (inputClass == InputType.TYPE_CLASS_TEXT && (
                    inputVariation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    inputVariation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    inputVariation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
                (inputClass == InputType.TYPE_CLASS_NUMBER && inputVariation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) ->
                    RestrictedReason.PASSWORD

                inputClass == InputType.TYPE_CLASS_TEXT && (inputVariation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                    inputVariation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS) ->
                    RestrictedReason.EMAIL

                inputClass == InputType.TYPE_CLASS_TEXT && inputVariation == InputType.TYPE_TEXT_VARIATION_FILTER ->
                    RestrictedReason.FILTER

                inputClass == InputType.TYPE_CLASS_TEXT &&
                    info.privateImeOptions?.split(',')?.any {
                        it.trim() == LITERAL_ENTRY_IME_OPTION
                    } == true -> RestrictedReason.LITERAL_ENTRY

                else -> null
            }

            val noPersonalizedLearning =
                (info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0 ||
                    info.privateImeOptions?.split(',')?.any {
                        it.trim() in setOf("noPersonalizedLearning", "noPersonalizedLearning=true", "incognito", "incognito=true")
                    } == true

            val state = InputContextState(
                isEditable = isEditable,
                isReallyEditable = isReallyEditable,
                inputClass = inputClass,
                inputVariation = inputVariation,
                inputType = inputType,
                restrictedReason = restrictedReason,
                isAppRawMode = isRawModeApp,
                noPersonalizedLearning = noPersonalizedLearning,
                isInternalSearch = info.packageName == rocks.pkb.plektra.BuildConfig.APPLICATION_ID &&
                    (info.imeOptions and EditorInfo.IME_MASK_ACTION == EditorInfo.IME_ACTION_SEARCH ||
                        info.privateImeOptions?.split(',')?.any { it.trim() == SEARCH_IME_OPTION } == true),
                isSnippetEditor = restrictedReason == RestrictedReason.LITERAL_ENTRY &&
                    info.packageName == rocks.pkb.plektra.BuildConfig.APPLICATION_ID &&
                    inputVariation != InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS &&
                    info.privateImeOptions?.split(',')?.any { it.trim() == SNIPPET_IME_OPTION } == true
            )

            return state
        }
    }
}

