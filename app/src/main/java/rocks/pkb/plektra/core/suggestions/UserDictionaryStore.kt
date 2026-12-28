package rocks.pkb.plektra.core.suggestions

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import rocks.pkb.plektra.SettingsManager
import org.json.JSONArray
import org.json.JSONObject
import rocks.pkb.plektra.inputmethod.DirectBootKeyboardConfig.Companion.SOURCE_LOCK

class UserDictionaryStore {

    data class UserEntry(
        val word: String,
        val frequency: Int,
        val lastUsed: Long,
        /** Added by learning unknown words; a manual add or edit clears it. */
        val autoLearned: Boolean = false
    )

    private fun prefs(context: Context): SharedPreferences = SettingsManager.getPreferences(context)

    fun loadUserEntries(context: Context): List<DictionaryEntry> = synchronized(SOURCE_LOCK) {
        if (!refresh(context)) return emptyList()
        cache.values.map { DictionaryEntry(it.word, it.frequency, SuggestionSource.USER) }
    }

    // A queued use or a second store instance must never persist a pre-restore snapshot.
    private fun refresh(context: Context): Boolean = try {
        val raw = prefs(context).getString(KEY_USER_DICTIONARY, "[]") ?: "[]"
        if (raw != cachedRaw) {
            val entries = decode(raw)
            cache.clear()
            cache.putAll(entries)
            cachedRaw = raw
        }
        true
    } catch (_: Exception) {
        Log.e(TAG, "Invalid user dictionary")
        false
    }

    /**
     * Adds [word] or counts another use of it. [autoLearned] marks a word that learning unknown
     * words added; adding it by hand, here or with "+", clears the mark and an earlier block.
     */
    fun addWord(context: Context, word: String, autoLearned: Boolean = false): Unit = synchronized(SOURCE_LOCK) {
        if (!refresh(context)) return
        // Store word as-is (case preserved), but use lowercase for cache key
        // DictionaryRepository will normalize it properly with baseLocale
        val cacheKey = word.lowercase()
        val entry = cache[cacheKey]
        val updated = if (entry != null) {
            entry.copy(
                frequency = entry.frequency.coerceAtMost(Int.MAX_VALUE - 1) + 1,
                lastUsed = System.currentTimeMillis(),
                autoLearned = entry.autoLearned && autoLearned
            )
        } else {
            UserEntry(word, 1, System.currentTimeMillis(), autoLearned)
        }
        cache[cacheKey] = updated
        persist(context)
        if (!autoLearned) UnknownWordLearningStorage.onUserWordAddedManually(context, word)
    }

    /** Removes [word]; it is then not learned again on its own until the user adds it. */
    fun removeWord(context: Context, word: String): Unit = synchronized(SOURCE_LOCK) {
        if (!refresh(context)) return
        // Remove using lowercase key for case-insensitive lookup
        cache.remove(word.lowercase())
        persist(context)
        UnknownWordLearningStorage.onUserWordRemoved(context, word)
    }

    fun updateWord(context: Context, oldWord: String, newWord: String): Unit = synchronized(SOURCE_LOCK) {
        if (!refresh(context)) return
        val oldKey = oldWord.lowercase()
        val newKey = newWord.lowercase()
        val existing = cache[oldKey] ?: return
        cache.remove(oldKey)
        cache[newKey] = existing.copy(word = newWord, lastUsed = System.currentTimeMillis(), autoLearned = false)
        persist(context)
        // The replaced spelling was rejected like a removed word; the new one was chosen by hand.
        if (oldKey != newKey) UnknownWordLearningStorage.onUserWordRemoved(context, oldWord)
        UnknownWordLearningStorage.onUserWordAddedManually(context, newWord)
    }

    fun markUsed(context: Context, word: String): Unit = synchronized(SOURCE_LOCK) {
        if (!refresh(context)) return
        val cacheKey = word.lowercase()
        cache[cacheKey]?.let {
            cache[cacheKey] = it.copy(lastUsed = System.currentTimeMillis(), frequency = it.frequency.coerceAtMost(Int.MAX_VALUE - 1) + 1)
            persist(context)
        }
        Unit
    }

    fun getSnapshot(): List<UserEntry> = synchronized(SOURCE_LOCK) { cache.values.sortedByDescending { it.lastUsed } }

    private fun persist(context: Context) {
        try {
            val array = JSONArray()
            cache.values.forEach { entry ->
                val obj = JSONObject()
                obj.put(KEY_WORD, entry.word)
                obj.put(KEY_FREQ, entry.frequency)
                obj.put(KEY_LAST_USED, entry.lastUsed)
                if (entry.autoLearned) obj.put(KEY_AUTO_LEARNED, true)
                array.put(obj)
            }
            val raw = array.toString()
            prefs(context).edit().putString(KEY_USER_DICTIONARY, raw).apply()
            cachedRaw = raw
        } catch (e: Exception) {
            cachedRaw = null
            Log.e(TAG, "Unable to persist user dictionary")
        }
    }

    companion object {
        private const val TAG = "UserDictionaryStore"
        private const val KEY_USER_DICTIONARY = "user_dictionary_entries"
        private const val KEY_WORD = "w"
        private const val KEY_FREQ = "f"
        private const val KEY_LAST_USED = "u"
        private const val KEY_AUTO_LEARNED = "a"
        private val cache: MutableMap<String, UserEntry> = mutableMapOf()
        private var cachedRaw: String? = null

        // Also read the string-array form found in older archives without rewriting it.
        internal fun decode(raw: String): Map<String, UserEntry> {
            val array = JSONArray(raw)
            val result = linkedMapOf<String, UserEntry>()
            val legacy = array.opt(0) is String
            for (i in 0 until array.length()) {
                val entry = if (legacy) {
                    val word = array.get(i)
                    require(word is String)
                    UserEntry(word, 1, 0)
                } else {
                    val obj = array.getJSONObject(i)
                    val word = obj.get(KEY_WORD)
                    val frequency = if (obj.has(KEY_FREQ)) obj.get(KEY_FREQ) else 1
                    val lastUsed = if (obj.has(KEY_LAST_USED)) obj.get(KEY_LAST_USED) else 0L
                    val learned = if (obj.has(KEY_AUTO_LEARNED)) obj.get(KEY_AUTO_LEARNED) else false
                    require(word is String && frequency is Int && frequency > 0 && learned is Boolean)
                    require(lastUsed is Long || lastUsed is Int)
                    val time = (lastUsed as Number).toLong()
                    require(time >= 0)
                    UserEntry(word, frequency, time, learned)
                }
                require(entry.word.isNotBlank() && result.put(entry.word.lowercase(), entry) == null)
            }
            return result
        }

        internal fun restored(context: Context, wordsChanged: Boolean, blocksChanged: Boolean) {
            check(Thread.holdsLock(SOURCE_LOCK))
            if (wordsChanged) {
                cachedRaw = null
                check(UserDictionaryStore().refresh(context))
            }
            if (wordsChanged || blocksChanged) restoreRevision++
            if (blocksChanged) blockRevision++
        }

        @Volatile internal var restoreRevision = 0L
            private set
        @Volatile internal var blockRevision = 0L
            private set
    }
}
