package rocks.pkb.plektra.inputmethod

import android.content.Context
import android.view.inputmethod.InputMethodSubtype
import rocks.pkb.plektra.R
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.data.layout.BundledLayoutAssets
import rocks.pkb.plektra.data.layout.JsonLayoutLoader
import rocks.pkb.plektra.data.layout.LayoutFileStore
import rocks.pkb.plektra.inputmethod.DirectBootKeyboardConfig.Companion.SOURCE_LOCK
import rocks.pkb.plektra.inputmethod.subtype.AdditionalSubtypeUtils

/** Absent means the old switch still owns this editor. Never infer a pin from keyboard_layout. */
internal sealed class OrdinaryChoice {
    object Follow : OrdinaryChoice()
    data class Fixed(val id: String, val bundled: Boolean) : OrdinaryChoice()

    fun encode(): String = when (this) {
        Follow -> "v1:follow"
        is Fixed -> "v1:${if (bundled) "asset" else "user"}:$id"
    }

    companion object {
        const val KEY = "ordinary_layout_choice"

        fun decode(value: String): OrdinaryChoice? {
            if (value == "v1:follow") return Follow
            val parts = value.split(':', limit = 3)
            if (parts.size != 3 || parts[0] != "v1" || parts[1] !in setOf("asset", "user")) return null
            val id = parts[2]
            if (id.isBlank() || id.any(Character::isISOControl)) return null
            // User IDs are opaque (including punctuation). Never turn one into a path.
            if (parts[1] == "asset" && !BundledLayoutAssets.hasStrictIdSyntax(id)) return null
            return Fixed(id, parts[1] == "asset")
        }

        fun read(context: Context): OrdinaryChoice? {
            if (DirectBootStorage.isLocked(context)) return null
            return SettingsManager.getPreferences(context).getString(KEY, null)?.let { decode(it) }
        }

        /** Called only after confirmation in Input Languages. Never mirror this key to DE. */
        fun save(context: Context, choice: OrdinaryChoice?): Boolean = synchronized(SOURCE_LOCK) {
            if (DirectBootStorage.isLocked(context)) return false
            if (choice is Fixed && (decode(choice.encode()) != choice || pin(context, choice.id) != choice)) {
                return false
            }
            SettingsManager.getPreferences(context).edit().putString(KEY, choice?.encode()).apply()
            true
        }

        fun pin(context: Context, id: String): Fixed? {
            val loaded = JsonLayoutLoader.loadWithSource(context.assets, id, context, preview = true) ?: return null
            return Fixed(id, loaded.bundled)
        }
    }
}

/** The two letter planes share the very same parsed mapping when their IDs agree. */
internal class OrdinaryLayout private constructor(
    val subtype: InputMethodSubtype?,
    val choice: OrdinaryChoice?,
    val unavailable: Boolean,
    val style: String?,
    val physical: String,
    val screen: String,
    val hardwareMap: JsonLayoutLoader.LoadedLayout?,
    val screenMap: JsonLayoutLoader.LoadedLayout?
) {
    val fixed get() = choice is OrdinaryChoice.Fixed && !unavailable

    fun withHardwareCommand(context: Context, name: String): OrdinaryLayout {
        val map = if (name == screen) screenMap else JsonLayoutLoader.loadWithSource(context.assets, name, context)
        return OrdinaryLayout(subtype, choice, unavailable, style, name, screen, map, screenMap)
    }

    fun description(context: Context): String {
        val strings = context.imeStrings
        val hardware = label(context, physical, hardwareMap)
        val software = label(context, screen, screenMap)
        val current = if (physical == screen) hardware else
            strings.getString(R.string.language_switch_manual, hardware, software)
        return when {
            unavailable -> strings.getString(R.string.ordinary_unavailable, (choice as OrdinaryChoice.Fixed).id) + " · " + current
            fixed -> strings.getString(R.string.ordinary_pinned, current)
            else -> current
        }
    }

    companion object {
        fun label(context: Context, id: String, map: JsonLayoutLoader.LoadedLayout?): String {
            if (map == null) return context.imeStrings.getString(R.string.input_language_unknown)
            if (!map.bundled) {
                val name = LayoutFileStore.getLayoutMetadata(context, id)?.name ?: id
                return context.imeStrings.getString(R.string.ordinary_user_layout, name)
            }
            return LayoutFileStore.getLayoutMetadataFromAssets(context.assets, id)?.name ?: id
        }

        fun resolve(
            context: Context, subtype: InputMethodSubtype?, choice: OrdinaryChoice? = OrdinaryChoice.read(context)
        ): OrdinaryLayout {
            val assets = context.assets
            val pin = choice as? OrdinaryChoice.Fixed
            val pinned = pin?.let { JsonLayoutLoader.loadWithSource(assets, it.id, context, preview = true) }
                ?.takeIf { it.bundled == pin?.bundled }
            val style = subtype?.let { SubtypeCycler.resolveSubtypeCycleLayout(assets, context, it) }
            val common = when {
                pin != null && pinned != null -> pin.id
                choice == OrdinaryChoice.Follow -> style
                choice == null && SettingsManager.isKeyboardLayoutAutoByLocale(context) -> style
                else -> null // old ON/OFF, unknown subtype or unavailable pin
            }
            val physical = common ?: AdditionalSubtypeUtils.resolveInputStyleLayout(assets, context, subtype)
            val screen = common ?: AdditionalSubtypeUtils.resolveActiveLayout(assets, context, subtype)
            val hardwareMap = pinned ?: JsonLayoutLoader.loadWithSource(assets, physical, context, preview = true)
            val screenMap = if (physical == screen) hardwareMap else JsonLayoutLoader.loadWithSource(assets, screen, context, preview = true)
            return OrdinaryLayout(subtype, choice, pin != null && pinned == null, style, physical, screen, hardwareMap, screenMap)
        }
    }
}
