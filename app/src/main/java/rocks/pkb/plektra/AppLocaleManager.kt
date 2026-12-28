package rocks.pkb.plektra

import android.content.Context
import android.content.res.Configuration
import java.util.IllformedLocaleException
import java.util.Locale

object AppLocaleManager {
    // Both pickers use this order. A missing preference follows the device.
    internal val choices = listOf(null, "en", "it", "de", "es", "pl", "ru", "uk", "vi", "hy", "ko")

    // Only the primary language identifies a removed locale. Preserve region-only matches.
    internal fun isFrench(tag: String?): Boolean =
        tag?.trim()?.substringBefore('-')?.substringBefore('_').equals("fr", ignoreCase = true)

    // Older backups may contain a region or a language outside the picker (e.g. el).
    // Never rewrite that value to its language-only equivalent.
    private val isoLanguages by lazy { Locale.getISOLanguages().toSet() }

    // forLanguageTag alone silently accepts a valid prefix of a malformed tag.
    internal fun isValidTag(tag: String): Boolean {
        if (tag.isBlank() || '_' in tag) return false
        return try {
            val language = Locale.Builder().setLanguageTag(tag).build().language
            language in choices || language in isoLanguages
        } catch (_: IllformedLocaleException) {
            false
        }
    }

    fun wrapContext(base: Context): Context = wrapContext(base, SettingsManager.getAppLanguageTag(base))

    internal fun wrapContext(base: Context, tag: String?): Context {
        if (tag == null || isFrench(tag)) return base
        val config = Configuration(base.resources.configuration)
        config.setLocale(Locale.forLanguageTag(tag))
        return base.createConfigurationContext(config)
    }
}
