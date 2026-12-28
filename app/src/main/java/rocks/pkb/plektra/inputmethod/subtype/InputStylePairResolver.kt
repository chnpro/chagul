package rocks.pkb.plektra.inputmethod.subtype

import android.content.Context
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.data.layout.JsonLayoutLoader
import rocks.pkb.plektra.data.layout.LayoutFileStore
import rocks.pkb.plektra.inputmethod.PhysicalKeyboardInputMethodService
import rocks.pkb.plektra.inputmethod.SubtypeCycler
import rocks.pkb.plektra.inputmethod.subtype.AdditionalSubtypeUtils.localeString
import java.util.Locale

internal data class StyleId(
    val tag: String, val layout: String, val additional: Boolean, val bundled: Boolean, val subtypeId: Int
) {
    val logicalKey get() = tag to layout

    companion object {
        fun tag(locale: String): String? = runCatching {
            val parsed = Locale.Builder().setLanguageTag(locale.replace('_', '-')).build()
            if (parsed.language.isBlank()) null else AdditionalSubtypeUtils.inputStyleLocaleKey(parsed.toLanguageTag())
        }.getOrNull()
    }
}

internal data class StylePair(val first: StyleId? = null, val second: StyleId? = null) {
    val complete get() = first != null && second != null && first.logicalKey != second.logicalKey
    fun validIn(styles: Collection<StyleId>) =
        first != null && second != null && complete && first in styles && second in styles
    fun target(current: StyleId, styles: Collection<StyleId>): StyleId? {
        if (!validIn(styles) || current !in styles) return null
        return if (current == first) second else first
    }
}

// Explicit subtype IDs can make Android equality compare only hashes.
internal fun InputMethodSubtype.sameSelection(other: InputMethodSubtype?) =
    other != null && hashCode() == other.hashCode() && mode == other.mode &&
        localeString() == other.localeString() && extraValue == other.extraValue

internal data class ActiveStyles(
    val imeId: String,
    val styles: Map<StyleId, InputMethodSubtype>,
    val mappedKeys: Set<Int>
) {
    fun identify(subtype: InputMethodSubtype?) =
        styles.entries.singleOrNull { it.value.sameSelection(subtype) }?.key

    companion object {
        val EMPTY = ActiveStyles("", emptyMap(), emptySet())
    }
}

/** Like the cycler, include implicitly enabled styles. Never pick the first ambiguous match. */
internal class InputStylePairResolver(private val context: Context) {
    // APK assets cannot change during the process. Check custom files again at each switch.
    private val bundledKeys = mutableMapOf<String, Set<Int>>()

    fun active(): ActiveStyles = runCatching {
        val imm = context.getSystemService(InputMethodManager::class.java)
        val info = imm.enabledInputMethodList.singleOrNull {
            it.packageName == context.packageName && it.serviceName == PhysicalKeyboardInputMethodService::class.java.name
        } ?: return@runCatching ActiveStyles.EMPTY
        val enabled = imm.getEnabledInputMethodSubtypeList(info, true)
        val registered = (0 until info.subtypeCount).map { info.getSubtypeAt(it) }
        val conflicts = registered.groupingBy { it.hashCode() }.eachCount().filterValues { it > 1 }.keys
        val matching = enabled.filter { candidate -> registered.any { candidate.sameSelection(it) } }
        resolve(info.id, matching, conflicts)
    }.getOrDefault(ActiveStyles.EMPTY)

    internal fun resolve(
        imeId: String, enabled: List<InputMethodSubtype>, conflicts: Set<Int> = emptySet()
    ): ActiveStyles {
        val configured = AdditionalSubtypeUtils.styleEntries(context, SettingsManager.getCustomInputStyles(context))
            .map { StyleId.tag(it.locale) to it.layout }.toSet()
        val mapped = mutableSetOf<Int>()
        val candidates = enabled.mapNotNull { subtype ->
            if (subtype.mode != "keyboard" || subtype.isAuxiliary || subtype.hashCode() in conflicts) return@mapNotNull null
            val raw = subtype.localeString()
            val tag = StyleId.tag(raw) ?: return@mapNotNull null
            val additional = AdditionalSubtypeUtils.isAdditionalSubtype(subtype)
            val layout = SubtypeCycler.resolveSubtypeCycleLayout(context.assets, context, subtype)
            if (layout.isBlank() || SettingsManager.isSubtypeInputStyleHidden(context, raw, layout, additional) ||
                (additional && (tag to layout) !in configured)) return@mapNotNull null
            val custom = LayoutFileStore.getLayoutFile(context, layout).exists()
            val keys = if (!custom) bundledKeys[layout] else null
            val bundled = if (keys != null) {
                mapped.addAll(keys)
                true
            } else {
                val loaded = JsonLayoutLoader.loadWithSource(context.assets, layout, context) ?: return@mapNotNull null
                if (loaded.mappings.isEmpty()) return@mapNotNull null
                mapped.addAll(loaded.mappings.keys)
                if (loaded.bundled) bundledKeys[layout] = loaded.mappings.keys.toSet()
                loaded.bundled
            }
            StyleId(tag, layout, additional, bundled, subtype.hashCode()) to subtype
        }
        val hashes = enabled.groupingBy { it.hashCode() }.eachCount()
        val logical = candidates.groupingBy { it.first.logicalKey }.eachCount()
        val unique = candidates.filter { (id, _) -> hashes[id.subtypeId] == 1 && logical[id.logicalKey] == 1 }
        return ActiveStyles(imeId, unique.toMap(), mapped)
    }
}
