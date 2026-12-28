package rocks.pkb.plektra

import android.content.SharedPreferences
import android.util.Base64
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Older editors could save a complete default table alongside personal edits.
 * Only a direct edit establishes permission to use that row across input languages.
 * Never infer authorship from a translation, table size or language region.
 */
internal object CorrectionEdits {
    const val PREFIX = "auto_correct_edits_"

    fun language(tag: String): String? = tag.substringBefore('-').substringBefore('_')
        .lowercase().takeIf { it == "it" || it == "fr" }

    // A single checksum binds the flags to this saved snapshot, even across restores.
    // No extra copy of the triggers or replacements is needed.
    private fun header(rules: Map<String, String>): String {
        val bytes = JSONObject(rules.toSortedMap()).toString().toByteArray()
        return Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(bytes), Base64.NO_WRAP) + ":"
    }

    fun confirmed(rules: Map<String, String>, marker: String?): Set<String> {
        if (marker == null || rules.isEmpty()) return emptySet()
        val prefix = header(rules)
        if (!marker.startsWith(prefix) || marker.length != prefix.length + rules.size) return emptySet()
        val flags = marker.substring(prefix.length)
        if (flags.any { it != '0' && it != '1' }) return emptySet()
        return rules.keys.sorted().filterIndexed { i, _ -> flags[i] == '1' }.toSet()
    }

    fun save(
        editor: SharedPreferences.Editor,
        prefs: SharedPreferences,
        tag: String,
        previous: Map<String, String>,
        current: Map<String, String>,
        editedTrigger: String?
    ) {
        val key = PREFIX + tag
        val known = confirmed(previous, prefs.getString(key, null))
        val flags = current.keys.sorted().joinToString("") { trigger ->
            if (trigger == editedTrigger || (trigger in known && previous[trigger] == current[trigger])) "1" else "0"
        }
        if ('1' in flags) editor.putString(key, header(current) + flags) else editor.remove(key)
    }
}
