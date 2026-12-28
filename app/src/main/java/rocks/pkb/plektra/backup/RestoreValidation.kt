package rocks.pkb.plektra.backup

import rocks.pkb.plektra.inputmethod.OrdinaryChoice

import android.util.JsonReader
import android.util.JsonToken
import org.json.JSONArray
import org.json.JSONObject
import rocks.pkb.plektra.CustomLanguageSwitchSettings
import rocks.pkb.plektra.KeyboardBarArrangement
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.core.suggestions.UnknownWordStore
import rocks.pkb.plektra.core.suggestions.UserDictionaryStore
import rocks.pkb.plektra.data.mappings.KeyMappingLoader
import java.io.StringReader

internal object RestoreValidation {
    // JSONObject alone drops repeated names, accepts trailing documents and coerces field types.
    fun document(raw: String) {
        JsonReader(StringReader(raw)).use { reader ->
            readValue(reader, 0)
            require(reader.peek() == JsonToken.END_DOCUMENT)
        }
    }

    private fun readValue(reader: JsonReader, depth: Int) {
        require(depth <= 64)
        when (reader.peek()) {
            JsonToken.BEGIN_OBJECT -> {
                val names = hashSetOf<String>()
                reader.beginObject()
                while (reader.hasNext()) {
                    require(names.add(reader.nextName()))
                    readValue(reader, depth + 1)
                }
                reader.endObject()
            }
            JsonToken.BEGIN_ARRAY -> {
                reader.beginArray()
                while (reader.hasNext()) readValue(reader, depth + 1)
                reader.endArray()
            }
            else -> reader.skipValue()
        }
    }

    fun preferences(entries: Map<String, PreferenceValue>) {
        entries.forEach { (key, entry) ->
            when {
                key == OrdinaryChoice.KEY -> requireNotNull(OrdinaryChoice.decode(entry.string()))
                key == "user_dictionary_entries" -> {
                    val raw = entry.string()
                    document(raw)
                    UserDictionaryStore.decode(raw)
                }
                key == UnknownWordStore.KEY_BLOCKED_WORDS -> {
                    val raw = entry.string()
                    document(raw)
                    val array = JSONArray(raw)
                    val seen = hashSetOf<String>()
                    require(array.length() <= UnknownWordStore.MAX_BLOCKED_WORDS)
                    for (i in 0 until array.length()) {
                        val word = array.get(i)
                        require(word is String && word.isNotBlank() && seen.add(word))
                    }
                }
                key.startsWith(rocks.pkb.plektra.CorrectionEdits.PREFIX) -> {
                    val tag = key.removePrefix(rocks.pkb.plektra.CorrectionEdits.PREFIX)
                    require(rocks.pkb.plektra.CorrectionEdits.language(tag) != null)
                    require(entry.string().matches(Regex("[A-Za-z0-9+/]{43}=:[01]+")))
                }
                key.startsWith("auto_correct_custom_") -> {
                    require(key.removePrefix("auto_correct_custom_").isNotBlank())
                    val raw = entry.string()
                    document(raw)
                    val replacements = JSONObject(raw)
                    val seen = hashSetOf<String>()
                    replacements.keys().forEach { trigger ->
                        val value = replacements.get(trigger)
                        require(trigger.isNotBlank() && value is String && value.isNotBlank())
                        require(seen.add(trigger.trim().lowercase()))
                    }
                }
                key == "keyboard_bar_arrangement" ->
                    require(KeyboardBarArrangement.entries.any { it.name == entry.string() })
                key.startsWith("keyboard_bar_slim_") || key == SettingsManager.KEY_PREFIXLESS_ENABLED ->
                    require(entry.type == PreferenceValueType.BOOLEAN && entry.value is Boolean)
            }
        }
    }

    fun switchPair(entry: PreferenceValue) {
        val raw = entry.string()
        document(raw)
        requireNotNull(CustomLanguageSwitchSettings.decode(raw))
    }

    private fun PreferenceValue.string(): String {
        require(type == PreferenceValueType.STRING && value is String)
        return value
    }

    /** The old word -> true set is converted only in the private extraction directory. */
    fun defaults(raw: String): String {
        document(raw)
        if (raw.trimStart().startsWith("{")) {
            val words = JSONObject(raw)
            require(words.length() > 0)
            val array = JSONArray()
            words.keys().forEach { word ->
                require(word.isNotBlank() && words.get(word) == true)
                array.put(JSONObject().put("w", word).put("f", 1))
            }
            return array.toString()
        }
        val array = JSONArray(raw)
        val seen = hashSetOf<String>()
        for (i in 0 until array.length()) {
            val entry = array.getJSONObject(i)
            val word = entry.get("w")
            require(word is String && word.isNotBlank() && seen.add(word))
            if (entry.has("f")) require(entry.get("f") is Int && entry.getInt("f") > 0)
        }
        return raw
    }

    fun mappings(name: String, json: JSONObject) {
        when (name) {
            "variations.json" -> {
                fun strings(array: JSONArray) {
                    for (i in 0 until array.length()) require(array.get(i) is String)
                }
                fun variations(group: JSONObject) {
                    group.keys().forEach { key -> strings(group.getJSONArray(key)) }
                }
                if (json.has("variations")) variations(json.getJSONObject("variations"))
                if (json.has("layoutVariationOverrides")) {
                    val layouts = json.getJSONObject("layoutVariationOverrides")
                    layouts.keys().forEach { variations(layouts.getJSONObject(it)) }
                }
                for (key in listOf("staticVariations", "staticVariationsShift", "staticVariationsAlt", "emailVariations")) {
                    if (json.has(key)) strings(json.getJSONArray(key))
                }
            }
            "locale_layout_mapping.json" -> json.keys().forEach { locale ->
                val layout = json.get(locale)
                require(locale.isNotBlank() && layout is String && layout.isNotBlank())
            }
            "ctrl_key_mappings.json" -> {
                val mappings = json.getJSONObject("mappings")
                mappings.keys().forEach { key ->
                    require(KeyMappingLoader.isCtrlKeyName(key))
                    val item = mappings.getJSONObject(key)
                    val type = item.get("type")
                    require(type is String)
                    when (type) {
                        "action", "command", "keycode" -> {
                            val value = item.get(type)
                            require(value is String && value.isNotBlank())
                            if (type == "keycode") require(KeyMappingLoader.isCtrlTargetKeycode(value))
                        }
                        "native_ctrl", "none" -> Unit
                        else -> error("Invalid mapping type")
                    }
                }
            }
        }
    }
}
