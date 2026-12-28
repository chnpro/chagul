package rocks.pkb.plektra

import android.content.Context
import java.io.File
import java.util.IllformedLocaleException
import java.util.Locale
import rocks.pkb.plektra.data.layout.LayoutFileStore
import rocks.pkb.plektra.dictionaries.DictionaryRepositoryManager

/** Labels only. Locale tags and layout IDs remain the keys for every operation. */
internal fun styleLanguageName(context: Context, tag: String): String {
    val locale = try {
        Locale.Builder().setLanguageTag(tag.replace('_', '-')).build()
    } catch (_: IllformedLocaleException) {
        return tag
    }
    val display = context.resources.configuration.locales[0]
    if (locale.language.isEmpty() || locale.getDisplayLanguage(display) == locale.language) return tag
    val name = inputLocaleDisplayName(context, tag).ifBlank { tag }
    return if (display.language == "ko") name.replace(" (", "(") else name
}

internal fun styleLanguageNames(context: Context, tags: List<String>): Map<String, String> {
    val names = tags.associateWith { styleLanguageName(context, it) }
    val counts = names.values.groupingBy { it }.eachCount()
    return names.mapValues { (tag, name) -> if (counts[name] == 1) name else "$name ($tag)" }
}

internal fun styleLayoutName(context: Context, layout: String): String {
    if (layout == LayoutFileStore.DUBEOLSIK) {
        return LayoutFileStore.dubeolsikOverride(context, layout)?.name?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.style_dubeolsik)
    }
    return LayoutFileStore.displayMetadata(context, layout)?.name?.takeIf { it.isNotBlank() } ?: layout
}

internal fun styleSavedMessage(context: Context, tag: String, layout: String, updated: Boolean): String {
    val label = styleLayoutName(context, layout)
    val resource = when {
        updated -> R.string.custom_input_styles_input_style_updated
        layout == LayoutFileStore.DUBEOLSIK && label == context.getString(R.string.style_dubeolsik) ->
            R.string.style_added_dubeolsik
        else -> R.string.custom_input_styles_input_style_added
    }
    return context.getString(resource, styleLanguageName(context, tag), label)
}

private fun language(tag: String) = tag.substringBefore('_').substringBefore('-').lowercase()

internal enum class StyleDictionaryStatus {
    PRESENT, LISTED, UNLISTED, UNKNOWN, INVALID;

    fun notice(context: Context, tag: String, detailed: Boolean): String? {
        when (this) {
            PRESENT -> return null
            INVALID -> return context.getString(R.string.style_dictionary_invalid)
            UNKNOWN -> return context.getString(R.string.style_dictionary_unknown)
            else -> Unit
        }
        val korean = language(tag) == "ko"
        if (!detailed) return when {
            korean -> context.getString(R.string.style_ko_missing)
            this == LISTED -> context.getString(R.string.style_dictionary_listed)
            else -> context.getString(R.string.dictionary_pack_missing, styleLanguageName(context, tag))
        }
        val explanation = context.getString(
            if (korean) R.string.style_ko_explanation else R.string.dictionary_pack_missing_suggestions
        )
        return if (this == LISTED) explanation + "\n" + context.getString(R.string.style_dictionary_listed)
            else explanation
    }
}

/** One local snapshot per screen/resume. File presence does not certify the dictionary format. */
internal class StyleDictionaries(
    private val catalog: Map<String, String>?,
    private val bundled: Set<String>?,
    private val custom: Map<String, Boolean>?,
    private val legacy: Set<String>?
) {
    val locales = buildSet {
        addAll(catalog.orEmpty().keys)
        (bundled.orEmpty() + custom.orEmpty().keys).forEach { add(it.removeSuffix("_base.dict").lowercase()) }
    }.filterNot(AppLocaleManager::isFrench)

    fun status(tag: String): StyleDictionaryStatus {
        val code = language(tag)
        val name = "${code}_base.dict"
        return when {
            code.isBlank() || custom == null -> StyleDictionaryStatus.UNKNOWN
            custom[name] == false -> StyleDictionaryStatus.INVALID
            custom[name] == true || name in bundled.orEmpty() -> StyleDictionaryStatus.PRESENT
            bundled == null || legacy == null || name in legacy || catalog == null -> StyleDictionaryStatus.UNKNOWN
            catalog.any { language(it.key) == code && it.value == name } -> StyleDictionaryStatus.LISTED
            else -> StyleDictionaryStatus.UNLISTED
        }
    }

    companion object {
        private fun files(directory: File): List<File>? = runCatching {
            if (!directory.exists()) emptyList()
            else directory.listFiles()?.filter { it.name.endsWith("_base.dict") }
        }.getOrNull()

        fun read(context: Context): StyleDictionaries {
            val catalog = runCatching {
                DictionaryRepositoryManager.offlineCatalog(context).items.associate { it.languageTag to it.filename }
            }.getOrNull()
            val bundled = runCatching {
                context.assets.list("common/dictionaries_serialized")?.filter { it.endsWith("_base.dict") }?.toSet()
            }.getOrNull()
            val directory = File(context.filesDir, "dictionaries_serialized")
            val custom = runCatching {
                files(File(directory, "custom"))?.filter { it.isFile }?.associate {
                    it.name to (it.canRead() && it.length() > 0)
                }
            }.getOrNull()
            val legacy = files(directory)?.map { it.name }?.toSet()
            return StyleDictionaries(catalog, bundled, custom, legacy)
        }
    }
}
