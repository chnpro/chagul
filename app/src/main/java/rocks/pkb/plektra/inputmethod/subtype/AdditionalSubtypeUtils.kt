package rocks.pkb.plektra.inputmethod.subtype

import rocks.pkb.plektra.AppLocaleManager
import android.content.Context
import android.content.res.AssetManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import rocks.pkb.plektra.R
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.data.layout.LayoutFileStore
import rocks.pkb.plektra.data.layout.LayoutFileStore.DUBEOLSIK
import rocks.pkb.plektra.data.layout.LayoutMappingRepository
import rocks.pkb.plektra.inputmethod.DirectBootKeyboardConfig
import rocks.pkb.plektra.inputmethod.PhysicalKeyboardInputMethodService
import org.json.JSONObject
import java.util.Locale

/**
 * Utility class for managing additional IME subtypes (custom input styles).
 * Handles parsing, validation, creation, and serialization of subtypes.
 */
object AdditionalSubtypeUtils {
    private const val TAG = "AdditionalSubtypeUtils"
    
    const val PREF_CUSTOM_INPUT_STYLES = "custom_input_styles"
    private const val EXTRA_KEY_KEYBOARD_LAYOUT_SET = "KeyboardLayoutSet"
    private const val EXTRA_KEY_ASCII_CAPABLE = "AsciiCapable"
    private const val EXTRA_KEY_EMOJI_CAPABLE = "EmojiCapable"
    private const val EXTRA_KEY_IS_ADDITIONAL_SUBTYPE = "isAdditionalSubtype"
    private val BASE_SUBTYPE_LOCALES = setOf(
        "en_US", "it_IT", "de_DE", "pl_PL", "da_DK",
        "no_NO", "es_ES", "pt_PT", "ru_RU", "sr_RS", "uk_UA", "ug_CN"
    )

    fun InputMethodSubtype.localeString(): String =
        languageTag.takeIf { it.isNotBlank() }
            ?: legacyLocaleString()

    fun InputMethodSubtype.languageCode(): String? =
        localeString()
            .replace('_', '-')
            .split('-')
            .firstOrNull()
            ?.takeIf { it.isNotBlank() }

    fun localeFromSubtypeString(localeString: String): Locale {
        val normalized = localeString.replace('_', '-')
        return Locale.forLanguageTag(normalized).takeIf { it.language.isNotBlank() }
            ?: Locale.ITALIAN
    }

    // The picker offers ko, system locales normally use ko_KR, and Android returns ko-KR.
    // Compare these as one input language without rewriting stored locales or legacy IDs.
    internal fun inputStyleLocaleKey(locale: String): String = when (locale.replace('_', '-').lowercase(Locale.ROOT)) {
        "ko", "ko-kr", "ko-hang", "ko-hang-kr", "ko-kore", "ko-kore-kr" -> "ko"
        else -> locale
    }

    @Suppress("DEPRECATION")
    private fun InputMethodSubtype.legacyLocaleString(): String = locale.orEmpty()

    @Suppress("DEPRECATION")
    fun setAdditionalInputMethodSubtypesCompat(
        imm: InputMethodManager,
        imeId: String,
        subtypes: Array<InputMethodSubtype>
    ) {
        imm.setAdditionalInputMethodSubtypes(imeId, subtypes)
    }

    @Suppress("DEPRECATION")
    fun setInputMethodAndSubtypeCompat(
        imm: InputMethodManager,
        token: android.os.IBinder,
        imeId: String,
        subtype: InputMethodSubtype
    ) {
        imm.setInputMethodAndSubtype(token, imeId, subtype)
    }
    
    internal data class StyleEntry(val locale: String, val layout: String, val extra: String) {
        val pair get() = "$locale:$layout"
    }

    // The picker and Android registration must choose the same representative. This view
    // never rewrites stored aliases, their extras, or the original locale used for legacy IDs.
    internal fun styleEntries(context: Context, prefString: String): List<StyleEntry> {
        val entries = prefString.split(';').mapNotNull { raw ->
            val fields = raw.split(':', limit = 3).map { it.trim() }
            if (fields.size < 2 || AppLocaleManager.isFrench(fields[0])) null else StyleEntry(fields[0], fields[1], fields.getOrNull(2).orEmpty())
        }
        val korean = entries.filter { inputStyleLocaleKey(it.locale) == "ko" }.groupBy { it.layout }
        if (korean.values.none { it.size > 1 }) return entries

        val active = runCatching {
            context.getSystemService(InputMethodManager::class.java)?.currentInputMethodSubtype
        }.getOrNull()?.takeIf { isAdditionalSubtype(it) && inputStyleLocaleKey(it.localeString()) == "ko" }
        val preferred = korean.mapValues { (layout, aliases) ->
            val visible = aliases.filterNot { SettingsManager.isSystemInputStyleHidden(context, it.locale, layout) }
            val current = active?.takeIf { getKeyboardLayoutFromSubtype(it) == layout }
            visible.firstOrNull { it.locale == current?.legacyLocaleString() }
                ?: visible.firstOrNull { current?.hashCode() == stableSubtypeId(it.locale, layout) }
                ?: visible.firstOrNull() ?: aliases.first()
        }
        val emitted = mutableSetOf<String>()
        return entries.mapNotNull { entry ->
            when {
                inputStyleLocaleKey(entry.locale) != "ko" -> entry
                emitted.add(entry.layout) -> preferred.getValue(entry.layout)
                else -> null
            }
        }
    }

    /**
     * Parses a preference string and creates an array of InputMethodSubtype objects.
     * Format: "locale:layout[:extra];locale:layout[:extra];..."
     * 
     * @param prefString The preference string containing subtype definitions
     * @param assets AssetManager to check layout availability
     * @param context Context for checking layout availability
     * @return Array of valid InputMethodSubtype objects
     */
    fun createAdditionalSubtypesArray(
        prefString: String?,
        assets: AssetManager,
        context: Context
    ): Array<InputMethodSubtype> {
        if (prefString.isNullOrBlank()) {
            return emptyArray()
        }
        
        val availableLayouts = LayoutMappingRepository.getAvailableLayouts(assets, context).toSet()
        val subtypes = mutableListOf<InputMethodSubtype>()

        for ((localeStr, layoutName, extra) in styleEntries(context, prefString)) {
            try {
                // Validate locale
                if (!isValidLocale(localeStr)) {
                    Log.w(TAG, "Invalid locale")
                    continue
                }
                
                // Validate layout exists
                if (!availableLayouts.contains(layoutName)) {
                    Log.w(TAG, "Layout not available, skipping")
                    continue
                }

                if (SettingsManager.isSystemInputStyleHidden(context, localeStr, layoutName)) continue

                if (isRedundantWithBaseSubtype(assets, context, localeStr, layoutName)) {
                    continue
                }
                
                // Create subtype
                val subtype = createSubtype(localeStr, layoutName, extra, assets, context)
                if (subtype != null) {
                    subtypes.add(subtype)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error parsing input style")
            }
        }
        
        return subtypes.toTypedArray()
    }
    
    /**
     * Creates a preference string from an array of subtypes.
     * Format: "locale:layout[:extra];locale:layout[:extra];..."
     */
    fun createPrefSubtypes(subtypeArray: Array<InputMethodSubtype>): String {
        return subtypeArray.joinToString(";") { subtype ->
            val locale = subtype.legacyLocaleString().takeIf { inputStyleLocaleKey(it) == "ko" }
                ?: subtype.localeString()
            val extraValue = subtype.extraValue ?: ""
            val layoutName = extractLayoutFromExtraValue(extraValue) ?: ""
            val otherExtras = extractOtherExtras(extraValue)
            
            if (otherExtras.isNotEmpty()) {
                "$locale:$layoutName:$otherExtras"
            } else {
                "$locale:$layoutName"
            }
        }
    }
    
    /**
     * Checks if a subtype is an additional (custom) subtype.
     */
    fun isAdditionalSubtype(subtype: InputMethodSubtype): Boolean {
        val extraValue = subtype.extraValue ?: return false
        return extraValue.contains(EXTRA_KEY_IS_ADDITIONAL_SUBTYPE)
    }
    
    /**
     * Creates an InputMethodSubtype with the specified locale and layout.
     */
    private fun createSubtype(
        localeStr: String,
        layoutName: String,
        extra: String,
        assets: AssetManager,
        context: Context
    ): InputMethodSubtype? {
        return try {
            // Parse locale
            val locale = parseLocale(localeStr)
            if (locale == null) {
                Log.w(TAG, "Failed to parse locale")
                return null
            }
            
            val bundledDubeolsik = layoutName == DUBEOLSIK && LayoutFileStore.dubeolsikOverride(context, layoutName) == null
            val idLocale = if (bundledDubeolsik) inputStyleLocaleKey(localeStr) else localeStr

            // Build extra value
            val extraValueBuilder = StringBuilder()
            extraValueBuilder.append("$EXTRA_KEY_KEYBOARD_LAYOUT_SET=$layoutName")
            extraValueBuilder.append(",")
            if (!bundledDubeolsik) {
                extraValueBuilder.append(EXTRA_KEY_ASCII_CAPABLE)
                extraValueBuilder.append(",")
            }
            extraValueBuilder.append(EXTRA_KEY_EMOJI_CAPABLE)
            extraValueBuilder.append(",")
            extraValueBuilder.append(EXTRA_KEY_IS_ADDITIONAL_SUBTYPE)
            
            if (extra.isNotEmpty()) {
                extraValueBuilder.append(",")
                extraValueBuilder.append(extra)
            }
            
            val extraValue = extraValueBuilder.toString()
            
            // Before Android 14 there is no dynamic name override. Distinguish both Korean layouts.
            val nameResId = when {
                inputStyleLocaleKey(localeStr) != "ko" -> getLocaleNameResId(localeStr)
                bundledDubeolsik -> R.string.input_method_name_ko_dubeolsik
                layoutName == "qwerty" -> R.string.input_method_name_ko_qwerty
                else -> R.string.input_method_name_ko
            }
            
            val supportsNameOverride = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            val builder = InputMethodSubtype.InputMethodSubtypeBuilder()
                .setSubtypeNameResId(if (supportsNameOverride) 0 else nameResId)
                .setSubtypeLocale(localeStr)
                .setLanguageTag(locale.toLanguageTag())
                .setSubtypeMode("keyboard")
                .setSubtypeExtraValue(extraValue)
                .setSubtypeId(stableSubtypeId(idLocale, layoutName))
                .setIsAuxiliary(false)
                .setOverridesImplicitlyEnabledSubtype(false)

            if (supportsNameOverride) {
                builder.setSubtypeNameOverride(
                    buildSubtypeDisplayName(context, assets, locale, localeStr, layoutName)
                )
            }

            builder.build()
        } catch (e: Exception) {
            Log.e(TAG, "Error creating subtype")
            null
        }
    }

    internal fun buildSubtypeDisplayName(
        context: Context,
        assets: AssetManager,
        locale: Locale,
        localeStr: String,
        layoutName: String
    ): String {
        val languageLabel = getLocaleNameResId(localeStr)
            .takeIf { it != 0 }
            ?.let(context::getString)
            ?: locale.getDisplayLanguage(context.resources.configuration.locales[0])
                .replaceFirstChar { character ->
                    if (character.isLowerCase()) character.titlecase() else character.toString()
                }
        val layoutLabel = LayoutFileStore.displayMetadata(context, layoutName, assets)?.name
            ?.takeIf { it.isNotBlank() }
            ?.substringBefore(" | ")
            ?: layoutName

        return "$languageLabel · $layoutLabel"
    }

    private fun stableSubtypeId(locale: String, layout: String): Int {
        return "plektra-subtype-v2|$locale|$layout".hashCode().takeUnless { it == 0 } ?: 1
    }
    
    /**
     * Validates if a locale string is valid.
     */
    private fun isValidLocale(localeStr: String): Boolean {
        return try {
            parseLocale(localeStr) != null
        } catch (e: Exception) {
            false
        }
    }
    
    /**
     * Parses a locale string (e.g., "en_US", "it_IT", "de") into a Locale object.
     */
    private fun parseLocale(localeStr: String): Locale? {
        return try {
            Locale.forLanguageTag(localeStr.replace('_', '-'))
                .takeIf { it.language.isNotBlank() }
        } catch (e: Exception) {
            null
        }
    }
    
    /**
     * Gets the resource ID for a locale's display name.
     * Returns 0 for custom locales - Android will auto-generate the name from the locale.
     */
    private fun getLocaleNameResId(localeStr: String): Int {
        if (inputStyleLocaleKey(localeStr) == "ko") return R.string.input_method_name_ko
        val langCode = localeStr.split("_")[0].lowercase()
        return when (langCode) {
            "en" -> R.string.input_method_name_en
            "it" -> R.string.input_method_name_it
            "de" -> R.string.input_method_name_de
            "pl" -> R.string.input_method_name_pl
            "es" -> R.string.input_method_name_es
            "pt" -> R.string.input_method_name_pt
            "ru" -> R.string.input_method_name_ru
            "ug" -> R.string.input_method_name_ug
            else -> 0 // Use 0 for custom locales - Android will auto-generate name from locale
        }
    }
    
    /**
     * Extracts the layout name from extraValue.
     */
    private fun extractLayoutFromExtraValue(extraValue: String): String? {
        val parts = extraValue.split(",")
        for (part in parts) {
            if (part.startsWith("$EXTRA_KEY_KEYBOARD_LAYOUT_SET=")) {
                return part.substringAfter("=")
            }
        }
        return null
    }
    
    /**
     * Extracts other extras (excluding layout, ascii, emoji, isAdditionalSubtype).
     */
    private fun extractOtherExtras(extraValue: String): String {
        val parts = extraValue.split(",")
        val filtered = parts.filter { part ->
            !part.startsWith("$EXTRA_KEY_KEYBOARD_LAYOUT_SET=") &&
            part != EXTRA_KEY_ASCII_CAPABLE &&
            part != EXTRA_KEY_EMOJI_CAPABLE &&
            part != EXTRA_KEY_IS_ADDITIONAL_SUBTYPE
        }
        return filtered.joinToString(",")
    }
    
    /**
     * Finds a subtype by locale.
     */
    fun findSubtypeByLocale(
        subtypes: Array<InputMethodSubtype>,
        locale: String
    ): InputMethodSubtype? {
        return subtypes.firstOrNull { localesMatch(it.localeString(), locale) }
    }
    
    /**
     * Finds a subtype by locale and keyboard layout set.
     */
    fun findSubtypeByLocaleAndKeyboardLayoutSet(
        subtypes: Array<InputMethodSubtype>,
        locale: String,
        layoutName: String
    ): InputMethodSubtype? {
        return subtypes.firstOrNull { subtype ->
            localesMatch(subtype.localeString(), locale) &&
            extractLayoutFromExtraValue(subtype.extraValue ?: "") == layoutName
        }
    }
    
    /**
     * Gets the keyboard layout name from a subtype's extraValue.
     */
    fun getKeyboardLayoutFromSubtype(subtype: InputMethodSubtype): String? {
        return extractLayoutFromExtraValue(subtype.extraValue ?: "")
    }

    fun matchesLocaleAndKeyboardLayoutSet(
        subtype: InputMethodSubtype,
        locale: String,
        layoutName: String
    ): Boolean {
        return localesMatch(subtype.localeString(), locale) &&
            getKeyboardLayoutFromSubtype(subtype) == layoutName
    }

    private fun localesMatch(left: String, right: String): Boolean {
        if (AppLocaleManager.isFrench(left) || AppLocaleManager.isFrench(right)) return false
        if (inputStyleLocaleKey(left) == "ko" && inputStyleLocaleKey(right) == "ko") return true
        val leftTag = localeFromSubtypeString(left).toLanguageTag()
        val rightTag = localeFromSubtypeString(right).toLanguageTag()
        return leftTag.equals(rightTag, ignoreCase = true)
    }

    private fun isRedundantWithBaseSubtype(
        assets: AssetManager,
        context: Context,
        locale: String,
        layoutName: String
    ): Boolean {
        if (locale !in BASE_SUBTYPE_LOCALES) {
            return false
        }
        return getLayoutForLocale(assets, locale, context) == layoutName
    }

    /**
     * Resolves the active keyboard layout based on the central layout mode:
     * - Auto mode: subtype layout -> locale mapping
     * - Manual mode: explicit user-selected layout from settings
     */
    fun resolveActiveLayout(
        assets: AssetManager,
        context: Context,
        subtype: InputMethodSubtype?
    ): String {
        if (AppLocaleManager.isFrench(subtype?.localeString())) return "qwerty"
        if (!SettingsManager.isKeyboardLayoutAutoByLocale(context)) {
            return SettingsManager.getKeyboardLayout(context)
        }

        if (subtype != null) {
            val layoutFromSubtype = getKeyboardLayoutFromSubtype(subtype)
            if (!layoutFromSubtype.isNullOrEmpty()) {
                return layoutFromSubtype
            }
            val locale = subtype.localeString().ifBlank { "en_US" }
            return getLayoutForLocale(assets, locale, context)
        }

        // No subtype available: keep current selection to avoid unexpected jumps.
        return SettingsManager.getKeyboardLayout(context)
    }

    /**
     * Resolves the concrete layout declared by an input style, when present.
     * Falls back to the normal active-layout resolver for base/system subtypes.
     */
    fun resolveInputStyleLayout(
        assets: AssetManager,
        context: Context,
        subtype: InputMethodSubtype?
    ): String {
        if (AppLocaleManager.isFrench(subtype?.localeString())) return "qwerty"
        val layoutFromSubtype = subtype?.let { getKeyboardLayoutFromSubtype(it) }
        if (!layoutFromSubtype.isNullOrEmpty()) {
            return layoutFromSubtype
        }
        return resolveActiveLayout(assets, context, subtype)
    }
    
    /**
     * Gets the default keyboard layout for a locale from the JSON mapping.
     * First checks custom file (if context provided), then falls back to assets.
     * Falls back to "qwerty" if not found.
     */
    fun getLayoutForLocale(assets: AssetManager, locale: String, context: Context? = null): String {
        if (AppLocaleManager.isFrench(locale)) return "qwerty"
        val korean = inputStyleLocaleKey(locale) == "ko"
        val languageOnly = if (korean) "ko" else locale.substringBefore("_").substringBefore("-")

        // First, try custom file if context is provided
        if (context != null) {
            try {
                val customMappingFile = java.io.File(context.filesDir, "locale_layout_mapping.json")
                if (customMappingFile.exists() && customMappingFile.canRead()) {
                    val jsonString = customMappingFile.readText()
                    val json = JSONObject(jsonString)
                    if (json.has(locale)) {
                        val layout = json.getString(locale)
                        if (layout.isNotEmpty()) {
                            return layout
                        }
                    }
                    if (korean && localeFromSubtypeString(locale).country == "KR") {
                        // System settings use an underscore, while Android language tags use a hyphen.
                        json.optString("ko_KR", "").ifEmpty { json.optString("ko-KR", "") }
                            .takeIf { it.isNotEmpty() }?.let { return it }
                    }
                    if (languageOnly.isNotEmpty() && json.has(languageOnly)) {
                        val layout = json.getString(languageOnly)
                        if (layout.isNotEmpty()) {
                            return layout
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error reading custom locale-layout mapping, falling back to assets")
            }
        }
        
        // Fallback to assets
        return try {
            assets.open("common/locale_layout_mapping.json").use { input ->
                val jsonString = input.bufferedReader().use { it.readText() }
                val json = JSONObject(jsonString)
                val exact = json.optString(locale, "")
                when {
                    exact.isNotEmpty() -> exact
                    languageOnly.isNotEmpty() -> json.optString(languageOnly, "qwerty")
                    else -> "qwerty"
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error loading layout, defaulting to qwerty")
            "qwerty"
        }
    }
    
    /** Locale-only records from older versions cannot establish which layout the user added. */
    fun removeSystemLocalesWithoutDictionary(context: Context) {
        try {
            val currentKeys = getSystemEnabledLocales(context).map(::inputStyleLocaleKey).toSet()
            if (currentKeys.isEmpty()) return // Locale lookup failed. Do not remove anything.
            synchronized(DirectBootKeyboardConfig.SOURCE_LOCK) {
                if (!SettingsManager.hasInputStyleHistory(context)) return
                val tracked = SettingsManager.autoAddedInputStyles(context)
                val obsolete = tracked.filterTo(mutableSetOf()) {
                    !AppLocaleManager.isFrench(it.substringBefore(':')) && inputStyleLocaleKey(it.substringBefore(':')) !in currentKeys
                }
                val entries = SettingsManager.getCustomInputStyles(context).split(';')
                val kept = entries.filterNot { it in obsolete }
                SettingsManager.saveInputStyles(context, kept.joinToString(";"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error removing system locales without dictionary")
        }
    }

    /**
     * Checks if a subtype should be kept based on current system locales.
     * Returns true if the subtype should be kept, false if it should be removed.
     */
    fun shouldKeepSubtype(
        subtype: InputMethodSubtype,
        currentSystemLocales: Set<String>,
        systemLanguageCodes: Set<String>
    ): Boolean {
        if (AppLocaleManager.isFrench(subtype.localeString())) return false
        // Keep supported additional (custom) subtypes. They may not be present in system locales.
        if (isAdditionalSubtype(subtype)) return true

        // For system subtypes (from method.xml), keep only if locale (or language root) is still in system.
        val subtypeLocale = subtype.localeString()
        val languageCode = subtypeLocale.split("_").first().lowercase()
        return currentSystemLocales.contains(subtypeLocale) || systemLanguageCodes.contains(languageCode)
    }

    fun shouldKeepSubtype(
        context: Context,
        assets: AssetManager,
        subtype: InputMethodSubtype,
        currentSystemLocales: Set<String>,
        systemLanguageCodes: Set<String>
    ): Boolean {
        if (!shouldKeepSubtype(subtype, currentSystemLocales, systemLanguageCodes)) {
            return false
        }

        val locale = subtype.localeString()
        val layout = getKeyboardLayoutFromSubtype(subtype)
            ?: getLayoutForLocale(assets, locale, context)
        return !SettingsManager.isSubtypeInputStyleHidden(context, locale, layout, isAdditionalSubtype(subtype))
    }
    
    /**
     * Automatically adds system locales without dictionary to custom input styles.
     * This ensures that new system languages are immediately usable even if they don't have a dictionary.
     * 
     * NOTE: This function does NOT remove locales - that should be done separately via
     * removeSystemLocalesWithoutDictionary() only when system configuration changes.
     */
    fun autoAddSystemLocalesWithoutDictionary(context: Context) {
        try {
            val systemLocales = getSystemEnabledLocales(context)
            val localesWithDict = getLocalesWithDictionary(context)
            synchronized(DirectBootKeyboardConfig.SOURCE_LOCK) {
                val currentStyles = SettingsManager.getCustomInputStyles(context)
                val existing = currentStyles.split(';').mapTo(mutableSetOf()) {
                    inputStyleLocaleKey(it.substringBefore(':').trim())
                }
                val added = systemLocales.filter { locale ->
                    locale !in localesWithDict && locale !in BASE_SUBTYPE_LOCALES &&
                        existing.add(inputStyleLocaleKey(locale))
                }.map { locale ->
                    "$locale:${getLayoutForLocale(context.assets, locale, context)}"
                }
                if (added.isEmpty()) return
                val updated = (listOf(currentStyles).filterNot { it.isBlank() } + added).joinToString(";")
                SettingsManager.saveInputStyles(context, updated, autoAdded = added)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error auto-adding system locales without dictionary")
        }
    }
    
    /**
     * Gets the list of system-enabled locales.
     * Returns locales in format "en_US", "it_IT", etc.
     */
    private fun getSystemEnabledLocales(context: Context): List<String> {
        val locales = mutableListOf<String>()
        try {
            val config = context.applicationContext.resources.configuration
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val localeList = config.locales
                for (i in 0 until localeList.size()) {
                    val locale = localeList[i]
                    val localeStr = formatLocaleStringForSystem(locale)
                    if (localeStr.isNotEmpty() && !locales.contains(localeStr)) {
                        locales.add(localeStr)
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                val locale = config.locale
                val localeStr = formatLocaleStringForSystem(locale)
                if (localeStr.isNotEmpty()) {
                    locales.add(localeStr)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting system locales")
            return emptyList()
        }
        return locales.filterNot(AppLocaleManager::isFrench)
    }
    
    /**
     * Formats a Locale object to "en_US" format.
     */
    private fun formatLocaleStringForSystem(locale: Locale): String {
        val language = locale.language
        val country = locale.country
        return if (country.isNotEmpty()) {
            "${language}_$country"
        } else {
            language
        }
    }
    
    /**
     * Gets the list of locales that have dictionaries available.
     * Checks both serialized (.dict) and JSON (.json) formats.
     */
    private fun getLocalesWithDictionary(context: Context): Set<String> {
        val localesWithDict = mutableSetOf<String>()
        try {
            val assets = context.assets
            
            // Check serialized dictionaries from assets
            try {
                val serializedFiles = assets.list("common/dictionaries_serialized")
                serializedFiles?.forEach { fileName ->
                    if (fileName.endsWith("_base.dict")) {
                        val langCode = fileName.removeSuffix("_base.dict")
                        localesWithDict.addAll(getLocaleVariantsForLanguage(langCode))
                    }
                }
            } catch (e: Exception) {
                // If serialized directory doesn't exist, continue
            }

            // Check custom/imported serialized dictionaries in app storage
            try {
                val localDir = java.io.File(context.filesDir, "dictionaries_serialized/custom")
                val localFiles = localDir.listFiles { file ->
                    file.isFile && file.name.endsWith("_base.dict")
                }
                localFiles?.forEach { file ->
                    val langCode = file.name.removeSuffix("_base.dict")
                    localesWithDict.addAll(getLocaleVariantsForLanguage(langCode))
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error checking local dictionaries_serialized")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking dictionaries")
        }
        return localesWithDict
    }
    
    /**
     * Maps a language code (e.g., "en", "it") to common locale variants.
     */
    private fun getLocaleVariantsForLanguage(langCode: String): List<String> {
        // Common locale variants for each language
        val variants = when (langCode.lowercase()) {
            "en" -> listOf("en_US", "en_GB", "en_AU", "en_CA", "en")
            "it" -> listOf("it_IT", "it_CH", "it")
            "de" -> listOf("de_DE", "de_AT", "de_CH", "de")
            "pl" -> listOf("pl_PL", "pl")
            "da" -> listOf("da_DK", "da")
            "no" -> listOf("no_NO", "nb_NO", "nn_NO", "nb", "nn", "no")
            "nb" -> listOf("nb_NO", "no_NO", "nb", "no")
            "nn" -> listOf("nn_NO", "no_NO", "nn", "no")
            "es" -> listOf("es_ES", "es_MX", "es_AR", "es")
            "pt" -> listOf("pt_PT", "pt_BR", "pt")
            "ru" -> listOf("ru_RU", "ru")
            else -> listOf(langCode)
        }
        return variants
    }
    
    /**
     * Registers additional subtypes (custom input styles) with the system.
     * Can be called from MainActivity or from the IME service.
     * 
     * @param context Context for accessing system services and assets
     */
    fun registerAdditionalSubtypes(context: Context) {
        try {
            // Auto-add system locales without dictionary first
            autoAddSystemLocalesWithoutDictionary(context)
            
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                ?: run {
                    Log.e(TAG, "InputMethodManager not available")
                    return
                }
            
            // Get IME ID
            val componentName = android.content.ComponentName(
                context,
                PhysicalKeyboardInputMethodService::class.java
            )
            
            // Find the actual IME in the system list to get the correct ID format
            val inputMethodInfo = imm.inputMethodList.firstOrNull { info ->
                info.packageName == context.packageName && 
                info.serviceName == PhysicalKeyboardInputMethodService::class.java.name
            }
            
            if (inputMethodInfo == null) {
                Log.d(TAG, "IME not found in system list, will retry when IME is enabled")
                return
            }
            
            val imeId = inputMethodInfo.id
            
            val prefString = SettingsManager.getCustomInputStyles(context)
            val subtypes = createAdditionalSubtypesArray(
                prefString,
                context.assets,
                context
            )
            
            Log.d(TAG, "Created ${subtypes.size} additional subtypes")
            
            // Always call setAdditionalInputMethodSubtypes, even with empty array to remove old subtypes
            setAdditionalInputMethodSubtypesCompat(imm, imeId, subtypes)
            Log.d(TAG, "Successfully called setAdditionalInputMethodSubtypes with ${subtypes.size} subtypes")
            
            if (subtypes.isNotEmpty()) {
                // Try to explicitly enable the additional subtypes after a delay
                Handler(Looper.getMainLooper()).postDelayed({
                    try {
                        // Re-fetch InputMethodInfo to get updated subtype list
                        val updatedInfo = imm.inputMethodList.firstOrNull { 
                            it.packageName == context.packageName && 
                            it.serviceName == PhysicalKeyboardInputMethodService::class.java.name
                        }
                        
                        if (updatedInfo != null) {
                            // Get all subtypes from InputMethodInfo (including the newly added ones)
                            val allSubtypes = mutableListOf<InputMethodSubtype>()
                            for (i in 0 until updatedInfo.subtypeCount) {
                                allSubtypes.add(updatedInfo.getSubtypeAt(i))
                            }
                            
                            // Get currently enabled subtypes (include implicit ones from method.xml)
                            val currentlyEnabled = imm.getEnabledInputMethodSubtypeList(updatedInfo, true)
                            val currentSystemLocales = getSystemEnabledLocales(context).toSet()
                            val systemLanguageCodes = currentSystemLocales.map { locale ->
                                locale.split("_").first().lowercase(Locale.ROOT)
                            }.toSet()
                            val enabledHashCodes = currentlyEnabled
                                .filter { subtype ->
                                    shouldKeepSubtype(
                                        context,
                                        context.assets,
                                        subtype,
                                        currentSystemLocales,
                                        systemLanguageCodes
                                    )
                                }
                                .map { it.hashCode() }
                                .toMutableSet()
                            
                            // Add hash codes of additional subtypes to enabled set
                            subtypes.forEach { additionalSubtype ->
                                // Find matching subtype in allSubtypes by locale and extraValue
                                val additionalLayout = getKeyboardLayoutFromSubtype(additionalSubtype)
                                val matchingSubtype = allSubtypes.firstOrNull { subtype ->
                                    additionalLayout != null &&
                                        isAdditionalSubtype(subtype) &&
                                        matchesLocaleAndKeyboardLayoutSet(
                                            subtype,
                                            additionalSubtype.localeString(),
                                            additionalLayout
                                        )
                                }
                                if (matchingSubtype != null) {
                                    enabledHashCodes.add(matchingSubtype.hashCode())
                                }
                            }
                            
                            // Enable visible base subtypes plus all configured additional subtypes.
                            if (enabledHashCodes.isNotEmpty()) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                    imm.setExplicitlyEnabledInputMethodSubtypes(
                                        updatedInfo.id,
                                        enabledHashCodes.toIntArray()
                                    )
                                    Log.d(TAG, "Explicitly enabled ${enabledHashCodes.size} subtypes (${subtypes.size} additional)")
                                } else {
                                    Log.d(TAG, "Skipping explicit subtype enable: requires Android 14+")
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Could not explicitly enable subtypes")
                    }
                }, 500) // Wait 500ms for system to process registration
            } else {
                Log.d(TAG, "No subtypes to register, removed all additional subtypes")
                // When removing all subtypes, also clean up enabled subtypes list
                Handler(Looper.getMainLooper()).postDelayed({
                    try {
                        val updatedInfo = imm.inputMethodList.firstOrNull { 
                            it.packageName == context.packageName && 
                            it.serviceName == PhysicalKeyboardInputMethodService::class.java.name
                        }
                        
                        if (updatedInfo != null) {
                            // Get currently enabled subtypes (include implicit ones from method.xml)
                            val currentlyEnabled = imm.getEnabledInputMethodSubtypeList(updatedInfo, true)
                            val currentSystemLocales = getSystemEnabledLocales(context).toSet()
                            val systemLanguageCodes = currentSystemLocales.map { locale ->
                                locale.split("_").first().lowercase(Locale.ROOT)
                            }.toSet()

                            val systemSubtypes = currentlyEnabled.filter { subtype ->
                                !isAdditionalSubtype(subtype) &&
                                    shouldKeepSubtype(
                                        context,
                                        context.assets,
                                        subtype,
                                        currentSystemLocales,
                                        systemLanguageCodes
                                    )
                            }
                            
                            if (systemSubtypes.isNotEmpty()) {
                                val systemHashCodes = systemSubtypes.map { it.hashCode() }.toIntArray()
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                    imm.setExplicitlyEnabledInputMethodSubtypes(
                                        updatedInfo.id,
                                        systemHashCodes
                                    )
                                    Log.d(TAG, "Cleaned up enabled subtypes, kept ${systemHashCodes.size} system subtypes")
                                } else {
                                    Log.d(TAG, "Skipping enabled subtype cleanup: requires Android 14+")
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Could not clean up enabled subtypes")
                    }
                }, 500) // Wait 500ms for system to process removal
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error registering additional subtypes")
        }
    }
}
