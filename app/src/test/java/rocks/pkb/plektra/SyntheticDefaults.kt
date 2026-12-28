package rocks.pkb.plektra

import org.json.JSONObject
import rocks.pkb.plektra.inputmethod.AutoCorrector

/** Exercise the default-rule guard with invented data. Loading the next table resets both maps. */
internal fun syntheticDefaults(code: String, examples: Map<String, String>) {
    AutoCorrector.loadCustomCorrections(code, JSONObject(examples).toString())
    val field = AutoCorrector::class.java.getDeclaredField("bundledCorrections").apply { isAccessible = true }
    @Suppress("UNCHECKED_CAST")
    val tables = field.get(AutoCorrector) as MutableMap<String, Map<String, String>>
    tables[code] = tables[code].orEmpty() + examples
}
