package rocks.pkb.plektra.backup

import rocks.pkb.plektra.core.InstallTarget
import rocks.pkb.plektra.dictionaries.DictionaryFileInstaller
import rocks.pkb.plektra.inputmethod.DirectBootKeyboardConfig.Companion.SOURCE_LOCK

import rocks.pkb.plektra.inputmethod.OrdinaryChoice

import android.content.ContentResolver
import android.content.Context
import android.content.SharedPreferences
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import rocks.pkb.plektra.core.writeSettingsFileAtomically
import rocks.pkb.plektra.AppIconManager
import rocks.pkb.plektra.AppIconVariant
import rocks.pkb.plektra.AppLocaleManager
import rocks.pkb.plektra.BuildConfig
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.data.layout.LayoutFileStore
import rocks.pkb.plektra.inputmethod.DeviceSpecific
import rocks.pkb.plektra.inputmethod.DirectBootKeyboardConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipFile

object BackupManager {
    private const val TAG = "BackupManager"

    suspend fun createBackup(context: Context, targetUri: Uri): BackupResult = withContext(Dispatchers.IO) {
        if (!DirectBootKeyboardConfig.isUserUnlocked(context)) {
            return@withContext BackupResult.Failure("Unlock before creating a backup")
        }
        val staging = File(context.cacheDir, "backup_${UUID.randomUUID()}")
        val workingDir = File(staging, "contents")
        try {
            val customTypingSoundActive =
                SettingsManager.getTypingSoundMode(context) == SettingsManager.TYPING_SOUND_MODE_CUSTOM
            val hasTypingSoundPack = if (customTypingSoundActive) {
                val storedPackName = SettingsManager.getPreferences(context).getString(
                    SettingsManager.KEY_TYPING_SOUND_CUSTOM_FILE_NAME,
                    null
                )
                if (storedPackName != SettingsManager.TYPING_SOUND_CUSTOM_PACK_DIR) {
                    throw IllegalStateException("Custom typing sound mode has no supported sound pack selected")
                }
                if (!FileBackupHelper.validateTypingSoundPack(context.filesDir)) {
                    throw IllegalStateException("Custom typing sound mode requires a valid sound pack")
                }
                true
            } else {
                FileBackupHelper.hasValidTypingSoundPack(context.filesDir)
            }
            val prefsDir = File(workingDir, "prefs").apply { mkdirs() }
            val filesDir = File(workingDir, "files").apply { mkdirs() }

            val prefComponents = PreferencesBackupHelper.dumpSharedPreferences(
                context,
                prefsDir,
                hasTypingSoundPack
            )
            val fileComponents = FileBackupHelper.snapshotInternalFiles(
                context,
                filesDir,
                includeTypingSoundPack = hasTypingSoundPack
            )
            val exportedThemes = PreferencesBackupHelper.readPreferencesFromBackup(prefsDir)["plektra_prefs"].orEmpty()
                .filterKeys { it.startsWith("keyboard_theme_") }.values.mapNotNull { it.value as? String }
            val imageComponents = ThemeImageBackup.snapshot(context, File(workingDir, "theme-images"), exportedThemes)
            val components = (prefComponents + fileComponents + imageComponents).sorted()

            val metadata = BackupMetadata(
                versionCode = BuildConfig.VERSION_CODE,
                versionName = BuildConfig.VERSION_NAME,
                timestamp = OffsetDateTime.now(ZoneOffset.UTC).toString(),
                components = components,
                sourceDevice = DeviceSpecific.detectedDeviceIdentity()
            )
            File(workingDir, "backup_meta.json").writeText(metadata.toJsonString())

            // Finish the archive before opening a potentially existing document for truncation.
            val archive = File(staging, "backup.zip")
            ZipHelper.zip(workingDir, archive.outputStream())
            publishBackup(context.contentResolver, targetUri, archive)

            BackupResult.Success(metadata)
        } catch (e: Exception) {
            Log.e(TAG, "Backup failed: ${e.javaClass.simpleName}")
            BackupResult.Failure("Unable to create backup")
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun publishBackup(resolver: ContentResolver, uri: Uri, archive: File) {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        // Check the central directory and the uncompressed CRC of every staged entry.
        ZipFile(archive).use { index ->
            checkNotNull(index.getEntry("backup_meta.json"))
            for (entry in index.entries()) {
                val crc = CRC32()
                var size = 0L
                index.getInputStream(entry).use { input ->
                    while (true) {
                        val count = input.read(buffer)
                        if (count == -1) break
                        crc.update(buffer, 0, count)
                        size += count
                    }
                }
                check(size == entry.size && crc.value == entry.crc)
            }
        }

        // Plain "w" can keep the old suffix. Never retry a refused "wt" as "w".
        archive.inputStream().use { input ->
            val output = resolver.openOutputStream(uri, "wt") ?: throw IOException("No backup output")
            output.use { input.copyTo(it) }
        }

        // Providers can ignore truncation or silently lose bytes on close. Compare the
        // published document including EOF, without trusting reported lengths or seeking.
        val actual = ByteArray(buffer.size)
        archive.inputStream().use { expected ->
            val stored = resolver.openInputStream(uri) ?: throw IOException("No backup input")
            DataInputStream(stored).use { input ->
                while (true) {
                    val count = expected.read(buffer)
                    if (count == -1) break
                    input.readFully(actual, 0, count)
                    for (i in 0 until count) check(actual[i] == buffer[i])
                }
                check(input.read() == -1)
            }
        }
    }
}

sealed class BackupResult {
    data class Success(val metadata: BackupMetadata) : BackupResult()
    data class Failure(val reason: String) : BackupResult()
}

data class PreferencesRestoreSummary(
    val appliedKeys: List<String>,
    val skippedKeys: List<String>
)

data class FileRestoreSummary(
    val restoredFiles: List<String>,
    val skippedFiles: List<String>,
    val missingDictionaries: List<String> = emptyList()
)

object PreferencesBackupHelper {
    private const val TAG = "PreferencesBackup"
    private val typingSoundPackPreferenceKeys = setOf(
        SettingsManager.KEY_TYPING_SOUND_CUSTOM_FILE_NAME,
        SettingsManager.KEY_TYPING_SOUND_CUSTOM_DISPLAY_NAME
    )

    fun dumpSharedPreferences(
        context: Context,
        destinationDir: File,
        hasTypingSoundPack: Boolean = FileBackupHelper.hasValidTypingSoundPack(context.filesDir)
    ): List<String> {
        val sharedPrefsDir = File(context.dataDir, "shared_prefs")
        if (!sharedPrefsDir.exists()) {
            return emptyList()
        }

        val components = mutableListOf<String>()
        sharedPrefsDir.listFiles { file -> file.extension == "xml" }?.forEach { file ->
            val prefName = file.name.removeSuffix(".xml")
            if (!BackupPreferenceContract.shouldExportPreferenceFile(prefName)) {
                return@forEach
            }
            val prefs = context.getSharedPreferences(prefName, Context.MODE_PRIVATE)
            val prefsJson = buildPreferencesJson(prefName, prefs, hasTypingSoundPack)
            val outFile = File(destinationDir, "$prefName.json")
            outFile.writeText(prefsJson.toString(2))
            components.add("prefs/${outFile.name}")
        }
        return components
    }

    private fun buildPreferencesJson(
        prefName: String,
        prefs: SharedPreferences,
        hasTypingSoundPack: Boolean
    ): JSONObject {
        val json = JSONObject()
        json.put("name", prefName)
        val entries = JSONObject()
        // A failed launcher switch may compensate its tentative preference. Take the
        // snapshot under the same lock, but encode it outside the critical section.
        val values = synchronized(AppIconManager) { prefs.all }
        values.forEach { (key, value) ->
            val requiresTypingSoundPack = prefName == "plektra_prefs" && (
                key in typingSoundPackPreferenceKeys ||
                    key == SettingsManager.KEY_TYPING_SOUND_MODE &&
                    value == SettingsManager.TYPING_SOUND_MODE_CUSTOM
                )
            if (requiresTypingSoundPack && !hasTypingSoundPack) {
                Log.w(TAG, "Not exporting custom typing-sound state without a valid pack")
                return@forEach
            }
            val expectedType = BackupPreferenceContract.expectedExportType(prefName, key)
            if (expectedType == null) {
                return@forEach
            }
            if (prefName == "plektra_prefs" && key == SettingsManager.KEY_PREFIXLESS_NO_SPACE) {
                require(value is Set<*> && value.all { it is String }) { "Invalid snippet spacing" }
            }
            if (prefName == "plektra_prefs" && key == SettingsManager.KEY_APP_LANGUAGE_TAG &&
                (value !is String || !AppLocaleManager.isValidTag(value))) return@forEach
            if (prefName == "plektra_prefs" && key == SettingsManager.KEY_APP_ICON_VARIANT) {
                val icon = AppIconVariant.decode(value) ?: return@forEach
                entries.put(key, PreferenceValue(PreferenceValueType.STRING, icon.preferenceValue).toJson())
                return@forEach
            }
            val prefValue = PreferenceValue.fromAny(value)?.coerceTo(expectedType)
            if (prefValue == null) {
                Log.w(TAG, "Not exporting preference with incompatible type")
                return@forEach
            }
            entries.put(key, prefValue.toJson())
        }
        if (prefName == "notes") {
            NotesBackupValidation.validate(prefs.all.mapNotNull { (key, value) ->
                PreferenceValue.fromAny(value)?.let { key to it }
            }.toMap())
        }
        json.put("entries", entries)
        return json
    }

    fun readPreferencesFromBackup(prefsDir: File): Map<String, Map<String, PreferenceValue>> {
        if (!prefsDir.exists() || !prefsDir.isDirectory) {
            return emptyMap()
        }
        val result = mutableMapOf<String, Map<String, PreferenceValue>>()
        prefsDir.listFiles { file -> file.extension == "json" }?.forEach { file ->
            val targetName = PreferenceSchemas.restorePreferenceFileName(file.nameWithoutExtension)
            if (!BackupPreferenceContract.shouldExportPreferenceFile(targetName)) return@forEach
            try {
                val content = file.readText()
                RestoreValidation.document(content)
                val json = JSONObject(content)
                require(json.optString("name", file.nameWithoutExtension) == file.nameWithoutExtension) {
                    "Preference file name does not match its contents"
                }
                val entriesJson = json.getJSONObject("entries")
                val entries = mutableMapOf<String, PreferenceValue>()
                val keys = entriesJson.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val targetKey = PreferenceSchemas.restoreKey(targetName, key)
                    if (!PreferenceSchemas.isRecognized(targetName, targetKey)) continue
                    val valueJson = entriesJson.getJSONObject(key)
                    if (valueJson.optString("type").equals("string_set", ignoreCase = true)) {
                        val items = valueJson.getJSONArray("value")
                        val linkedOptions = targetKey == SettingsManager.KEY_PREFIXLESS_ALLOWED ||
                            targetKey == SettingsManager.KEY_PREFIXLESS_NO_SPACE
                        val seen = hashSetOf<String>()
                        for (index in 0 until items.length()) {
                            val item = items.get(index)
                            require(item is String && (!linkedOptions || seen.add(item))) { "Invalid string set" }
                        }
                    }
                    val prefValue = PreferenceValue.fromJson(valueJson)
                        ?: throw IOException("Invalid preference type: $key")
                    if (targetName == "plektra_prefs" && targetKey == SettingsManager.KEY_PREFIXLESS_NO_SPACE) {
                        // Generic coercion would accept a lone string as a set.
                        require(prefValue.type == PreferenceValueType.STRING_SET) { "Invalid snippet spacing" }
                    }
                    requireValidPreferenceValue(prefValue)
                    val coerced = prefValue.coerceTo(PreferenceSchemas.expectedType(targetName, targetKey))
                    require(coerced != null) {
                        "Incompatible preference type: $key"
                    }
                    requireValidPreferenceValue(coerced)
                    if (prefValue.value is Number && coerced.value is Number) {
                        require(prefValue.value.toString().toBigDecimal().compareTo(
                            coerced.value.toString().toBigDecimal()) == 0) { "Lossy preference conversion: $key" }
                    }
                    entries[key] = prefValue
                }
                if (targetName == "plektra_prefs") {
                    validateSnippets(entries)
                    RestoreValidation.preferences(entries)
                    entries[SettingsManager.KEY_LANGUAGE_SWITCH_PAIR]?.let(RestoreValidation::switchPair)
                }
                if (targetName == "notes") NotesBackupValidation.validate(entries)
                result[file.nameWithoutExtension] = entries
            } catch (e: Exception) {
                throw IOException("Invalid preferences backup: ${file.name}", e)
            }
        }
        return PreferenceSchemas.normalizeForRestore(result)
    }

    private fun requireValidPreferenceValue(value: PreferenceValue) {
        val valid = when (value.type) {
            PreferenceValueType.BOOLEAN -> value.value is Boolean
            PreferenceValueType.INT -> value.value is Number &&
                value.value.toString().toBigDecimal().compareTo(value.value.toInt().toBigDecimal()) == 0
            PreferenceValueType.LONG -> value.value is Number &&
                value.value.toString().toBigDecimal().compareTo(value.value.toLong().toBigDecimal()) == 0
            PreferenceValueType.FLOAT -> value.value is Number && value.value.toFloat().isFinite()
            PreferenceValueType.STRING -> value.value is String
            PreferenceValueType.STRING_SET -> value.value is Set<*> && value.value.all { it is String }
        }
        require(valid) { "Invalid preference value" }
    }

    private fun validateSnippets(entries: Map<String, PreferenceValue>) {
        val list = entries[SettingsManager.KEY_SNIPPETS]
        val keys: Set<String> = if (list == null) emptySet() else {
            val raw = list.value
            require(list.type == PreferenceValueType.STRING && raw is String)
            requireNotNull(SettingsManager.decodeSnippets(raw)) { "Invalid snippet data" }.keys
        }
        // Spacing survives disabling permission, so validate each set against the list.
        for (key in listOf(SettingsManager.KEY_PREFIXLESS_ALLOWED, SettingsManager.KEY_PREFIXLESS_NO_SPACE)) {
            val entry = entries[key] ?: continue
            val items = entry.value
            require(entry.type == PreferenceValueType.STRING_SET &&
                items is Set<*> && items.all { it is String && it in keys }
            ) { "Invalid snippet options" }
        }
    }

    fun restorePreferences(
        context: Context,
        backedUpPrefs: Map<String, Map<String, PreferenceValue>>,
        excludedKeys: Set<String> = emptySet(),
        hasRestoredTypingSoundPack: Boolean = false,
        resetMissingSwitch: Boolean = false,
        resetMissingChoice: Boolean = false,
        beforeCommit: (String, Set<String>) -> Unit = { _, _ -> }
    ): PreferencesRestoreSummary {
        val applied = mutableListOf<String>()
        val skipped = mutableListOf<String>()

        val normalized = PreferenceSchemas.normalizeForRestore(backedUpPrefs)
        normalized["notes"]?.let(NotesBackupValidation::validate)
        normalized["plektra_prefs"]?.let { entries ->
            validateSnippets(entries)
            RestoreValidation.preferences(entries)
            if (SettingsManager.KEY_SNIPPETS in entries &&
                "plektra_prefs:${SettingsManager.KEY_SNIPPETS}" !in excludedKeys) {
                require(listOf(SettingsManager.KEY_PREFIXLESS_ALLOWED, SettingsManager.KEY_PREFIXLESS_NO_SPACE,
                    SettingsManager.KEY_PREFIXLESS_ENABLED).none { "plektra_prefs:$it" in excludedKeys }) {
                    "Cannot split snippet options from the list"
                }
            }
        }
        normalized.forEach { (prefName, entries) ->
            if (!BackupPreferenceContract.shouldExportPreferenceFile(prefName)) {
                skipped.addAll(entries.keys.map { "$prefName:$it" })
                return@forEach
            }
            val prefs = context.getSharedPreferences(prefName, Context.MODE_PRIVATE)
            val editor = prefs.edit()
            val touched = mutableSetOf<String>()
            // Only an explicit full settings restore owns an absent pre-choice field.
            if (prefName == "plektra_prefs" && resetMissingChoice &&
                OrdinaryChoice.KEY !in entries && "$prefName:${OrdinaryChoice.KEY}" !in excludedKeys) {
                touched += OrdinaryChoice.KEY
                editor.remove(OrdinaryChoice.KEY)
            }
            fun disarmSwitch() {
                touched += SettingsManager.KEY_LANGUAGE_SWITCH_REGISTRATION
                touched += SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED
                editor.remove(SettingsManager.KEY_LANGUAGE_SWITCH_REGISTRATION)
                    .putBoolean(SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED, false)
            }
            if (prefName == "plektra_prefs" && resetMissingSwitch &&
                SettingsManager.KEY_LANGUAGE_SWITCH_PAIR !in entries &&
                "$prefName:${SettingsManager.KEY_LANGUAGE_SWITCH_PAIR}" !in excludedKeys) {
                disarmSwitch()
            }
            val restoreSnippetList = SettingsManager.KEY_SNIPPETS in entries &&
                "$prefName:${SettingsManager.KEY_SNIPPETS}" !in excludedKeys
            if (prefName == "plektra_prefs" && restoreSnippetList) {
                // Older lists carry neither opt-in nor spacing exceptions. An unrelated
                // import, including one containing only the global toggle, owns no list.
                for (key in listOf(SettingsManager.KEY_PREFIXLESS_ENABLED, SettingsManager.KEY_PREFIXLESS_ALLOWED,
                    SettingsManager.KEY_PREFIXLESS_NO_SPACE)) {
                    if (key !in entries) {
                        touched += key
                        editor.remove(key)
                    }
                }
            }

            entries.forEach { (key, value) ->
                val qualifiedKey = "$prefName:$key"
                if (excludedKeys.contains(qualifiedKey)) {
                    skipped.add(qualifiedKey)
                    return@forEach
                }
                val expectedType = PreferenceSchemas.expectedType(prefName, key)
                val recognized = PreferenceSchemas.isRecognized(prefName, key)
                if (!recognized) {
                    Log.w(TAG, "Ignoring unknown preference")
                    skipped.add(qualifiedKey)
                    return@forEach
                }

                if (prefName == "plektra_prefs" && !restoreSnippetList &&
                    (key == SettingsManager.KEY_PREFIXLESS_NO_SPACE ||
                        key == SettingsManager.KEY_PREFIXLESS_ALLOWED ||
                        key == SettingsManager.KEY_PREFIXLESS_ENABLED && SettingsManager.KEY_SNIPPETS in entries)
                ) {
                    skipped.add(qualifiedKey)
                    return@forEach
                }

                if (!isTypingSoundPreferenceRestorable(
                        prefName,
                        key,
                        value,
                        hasRestoredTypingSoundPack
                    )
                ) {
                    skipped.add(qualifiedKey)
                    return@forEach
                }

                // A missing or invalid UI language never clears the destination's selection.
                if (prefName == "plektra_prefs" && key == SettingsManager.KEY_APP_LANGUAGE_TAG &&
                    (value.type != PreferenceValueType.STRING || value.value !is String ||
                        !AppLocaleManager.isValidTag(value.value))) {
                    skipped.add(qualifiedKey)
                    return@forEach
                }

                if (prefName == "plektra_prefs" && key == SettingsManager.KEY_APP_ICON_VARIANT &&
                    (value.type != PreferenceValueType.STRING || AppIconVariant.decode(value.value) == null)) {
                    skipped.add(qualifiedKey)
                    return@forEach
                }

                val coerced = value.coerceTo(expectedType)
                if (coerced == null) {
                    skipped.add(qualifiedKey)
                    return@forEach
                }

                val restoredKey = PreferenceSchemas.restoreKey(prefName, key)
                // Import OFF, never upgrade an existing local OFF via a legacy or foreign ON.
                // Keep the destination retention policy for data that is not in this ZIP.
                if (prefName == "plektra_prefs" && skipPrivacyChange(context, restoredKey, coerced.value)) {
                    skipped.add(qualifiedKey)
                    return@forEach
                }
                if (prefName == "plektra_prefs" && restoredKey == SettingsManager.KEY_LANGUAGE_SWITCH_PAIR) {
                    if (rocks.pkb.plektra.CustomLanguageSwitchSettings.decode(coerced.value.toString()) == null) {
                        skipped.add(qualifiedKey)
                        return@forEach
                    }
                    // Commit together so restore rollback also restores the previous binding.
                    disarmSwitch()
                }
                touched += restoredKey
                when (coerced.type) {
                    PreferenceValueType.BOOLEAN -> editor.putBoolean(restoredKey, coerced.value as Boolean)
                    PreferenceValueType.INT -> editor.putInt(restoredKey, (coerced.value as Number).toInt())
                    PreferenceValueType.LONG -> {
                        val number = (coerced.value as Number).toLong()
                        editor.putLong(restoredKey, if (restoredKey == SettingsManager.KEY_HANGUL_DOUBLE_TAP_INTERVAL) {
                            SettingsManager.normalizeHangulDoubleTapInterval(number)
                        } else number)
                    }
                    PreferenceValueType.FLOAT -> editor.putFloat(restoredKey, (coerced.value as Number).toFloat())
                    PreferenceValueType.STRING -> {
                        val restoredValue = when {
                            prefName == "plektra_prefs" && key == SettingsManager.KEY_APP_ICON_VARIANT ->
                                requireNotNull(AppIconVariant.decode(value.value)).preferenceValue
                            key == "pastierina_mode_override" && coerced.value == "pastierina" -> "slim"
                            else -> coerced.value?.toString()
                        }
                        editor.putString(restoredKey, restoredValue)
                    }
                    PreferenceValueType.STRING_SET -> {
                        val setValue = (coerced.value as? Set<*>)?.mapNotNull { it?.toString() }?.toSet()
                        if (setValue != null) {
                            editor.putStringSet(restoredKey, setValue)
                        } else {
                            skipped.add(qualifiedKey)
                        }
                    }
                }
                if (prefName == "plektra_prefs") {
                    // A restored list has no trustworthy ownership information on this device.
                    // The same commit (and RestoreSnapshot rollback) covers both list and history.
                    if (restoredKey == "custom_input_styles") {
                        touched += SettingsManager.KEY_LEGACY_AUTO_LOCALES
                        touched += SettingsManager.KEY_AUTO_ADDED_STYLES
                        SettingsManager.clearInputStyleHistory(editor)
                    }
                    SettingsManager.clicksButtonBindingSyncMarkerInvalidatedBy(restoredKey)?.let {
                        touched += it
                        editor.remove(it)
                    }
                }
                applied.add(qualifiedKey)
            }
            // Use commit() instead of apply() to ensure values are written synchronously
            // This ensures listeners are called immediately and UI updates work correctly
            beforeCommit(prefName, touched)
            check(editor.commit()) { "Unable to save restored preferences" }
            if (prefName == "plektra_prefs" && applied.any { it.startsWith("plektra_prefs:snippets_") }) {
                SettingsManager.snippetsRestored()
            }
        }

        return PreferencesRestoreSummary(appliedKeys = applied, skippedKeys = skipped)
    }

    internal fun skipPrivacyChange(context: Context, key: String, value: Any?): Boolean {
        val prefs = SettingsManager.getPreferences(context)
        return when (key) {
            "clipboard_history_enabled", SettingsManager.KEY_SUGGESTIONS_PERSONALIZATION_ENABLED ->
                value == true && (prefs.contains(key) && !prefs.getBoolean(key, false) ||
                    !rocks.pkb.plektra.Privacy.local(context).getBoolean(key, true))
            SettingsManager.KEY_SUGGESTIONS_AUTO_LEARN_THRESHOLD ->
                (value as? Number)?.toInt() !in SettingsManager.SUGGESTIONS_AUTO_LEARN_THRESHOLDS ||
                    (value != 0 && (prefs.contains(key) || !rocks.pkb.plektra.Privacy.local(context).getBoolean(key, true)))
            "clipboard_retention_time", "sensitive_clipboard_retention_time" ->
                prefs.contains(key) || rocks.pkb.plektra.Privacy.legacyRetention(context) ||
                    SettingsManager.getClipboardHistoryEnabled(context) ||
                    (value as? Number)?.toLong()?.let {
                        it < 0 || it > (Long.MAX_VALUE / 2) / 60_000L || (key == "sensitive_clipboard_retention_time" && it > 120)
                    } != false
            else -> false
        }
    }

    private fun isTypingSoundPreferenceRestorable(
        prefName: String,
        key: String,
        value: PreferenceValue,
        hasRestoredTypingSoundPack: Boolean
    ): Boolean {
        if (prefName != "plektra_prefs") return true
        return when (key) {
            SettingsManager.KEY_TYPING_SOUND_CUSTOM_FILE_NAME ->
                value.value == SettingsManager.TYPING_SOUND_CUSTOM_PACK_DIR && hasRestoredTypingSoundPack
            SettingsManager.KEY_TYPING_SOUND_CUSTOM_DISPLAY_NAME -> hasRestoredTypingSoundPack
            SettingsManager.KEY_TYPING_SOUND_MODE ->
                value.value != SettingsManager.TYPING_SOUND_MODE_CUSTOM || hasRestoredTypingSoundPack
            else -> true
        }
    }
}

object FileBackupHelper {
    private const val TAG = "FileBackupHelper"
    private val allowedFiles = setOf(
        "ctrl_key_mappings.json",
        "variations.json",
        "user_defaults.json",
        "locale_layout_mapping.json",
        DictionaryPackageBackup.MANIFEST
    )
    private val allowedDirectories = setOf(
        "keyboard_layouts",
        DictionaryPackageBackup.DIRECTORY
    )

    internal fun validateRestoreFiles(filesDir: File): Int {
        validateTypingSoundPack(filesDir)
        DictionaryPackageBackup.validate(filesDir)
        var count = 0
        val layoutIds = mutableSetOf<String>()
        filesDir.walkTopDown().filter { it.isFile }.forEach { file ->
            val relative = file.toRelativeString(filesDir).replace("\\", "/")
            if (shouldBackupPath(relative, includeTypingSoundPack = true)) {
                if (file.extension.equals("json", ignoreCase = true)) {
                    val raw = file.readText()
                    if (relative == "user_defaults.json") {
                        val validated = RestoreValidation.defaults(raw)
                        if (validated != raw) file.writeText(validated)
                    } else {
                        RestoreValidation.document(raw)
                        if (relative in allowedFiles) {
                            val json = JSONObject(raw)
                            // Empty old placeholder, not a request to erase mappings.
                            if (relative == "ctrl_key_mappings.json" && json.length() == 0) {
                                check(file.delete())
                                return@forEach
                            }
                            RestoreValidation.mappings(relative, json)
                        }
                    }
                }
                if (relative.startsWith("keyboard_layouts/")) {
                    require(relative == "keyboard_layouts/${file.name}" && file.extension == "json" &&
                        layoutIds.add(LayoutFileStore.backupLayoutId(file))) {
                        "Invalid keyboard layout in backup: $relative"
                    }
                }
                count++
            }
        }
        return count
    }

    internal fun managedRestoreRoots(): Set<String> =
        allowedFiles + allowedDirectories + SettingsManager.TYPING_SOUND_CUSTOM_DIR

    fun snapshotInternalFiles(
        context: Context,
        destinationDir: File,
        includeTypingSoundPack: Boolean = hasValidTypingSoundPack(context.filesDir)
    ): List<String> {
        val base = context.filesDir
        if (!base.exists()) {
            return emptyList()
        }

        val components = mutableListOf<String>()
        base.walkTopDown()
            .filter { it.isFile }
            .forEach { file ->
                val relative = file.toRelativeString(base).replace("\\", "/")
                if (relative.startsWith("${DictionaryPackageBackup.DIRECTORY}/") ||
                    relative == DictionaryPackageBackup.MANIFEST ||
                    (relative.startsWith("keyboard_layouts/") && (relative.count { it == '/' } != 1 || file.extension != "json")) ||
                    !shouldBackupPath(relative, includeTypingSoundPack)) {
                    return@forEach
                }
                val target = File(destinationDir, relative)
                target.parentFile?.mkdirs()
                file.copyTo(target, overwrite = true)
                components.add("files/$relative")
            }
        components.addAll(DictionaryPackageBackup.snapshot(context, destinationDir).map { "files/$it" })
        return components.distinct()
    }

    // Resolve both logical layout IDs and physical storage paths during inspection and
    // again under the same lock as publication. No archive entries are changed here.
    internal fun installationTargets(context: Context, root: File): Map<String, InstallTarget> =
        synchronized(SOURCE_LOCK) {
            val targets = linkedMapOf<String, InstallTarget>()
            val paths = mutableSetOf<File>()
            for (file in root.walkTopDown().filter { it.isFile }) {
                val relative = file.relativeTo(root).invariantSeparatorsPath
                val target = when {
                    relative.startsWith("keyboard_layouts/") ->
                        LayoutFileStore.restoreTarget(context, file, prepare = false)
                    relative.startsWith("${DictionaryPackageBackup.DIRECTORY}/") ->
                        DictionaryFileInstaller.destination(context, file.name)
                    else -> continue
                }
                require(paths.add(target))
                targets[relative] = InstallTarget.capture(target)
            }
            targets
        }

    fun restoreFiles(context: Context, extractedFilesDir: File): FileRestoreSummary = synchronized(SOURCE_LOCK) {
        validateRestoreFiles(extractedFilesDir)
        return restoreValidatedFiles(context, extractedFilesDir)
    }

    internal fun restoreValidatedFiles(
        context: Context, extractedFilesDir: File, beforeWrite: ((String) -> Unit)? = null
    ): FileRestoreSummary {
        val restored = mutableListOf<String>()
        val skipped = mutableListOf<String>()

        if (!extractedFilesDir.exists()) {
            return FileRestoreSummary(restoredFiles = restored, skippedFiles = skipped)
        }
        val targetRoot = context.filesDir
        val backups = mutableListOf<Pair<File, File>>()

        try {
            extractedFilesDir.walkTopDown()
                .filter { it.isFile }
                .forEach { source ->
                    val relative = source.toRelativeString(extractedFilesDir).replace("\\", "/")
                    if (relative == DictionaryPackageBackup.MANIFEST || isTypingSoundPackPath(relative)) {
                        return@forEach
                    }
                    if (!shouldBackupPath(relative, includeTypingSoundPack = true)) {
                        skipped.add(relative)
                        return@forEach
                    }

                    val target = if (relative.startsWith("keyboard_layouts/")) {
                        LayoutFileStore.restoreTarget(context, source)
                    } else if (relative.startsWith("${DictionaryPackageBackup.DIRECTORY}/")) {
                        DictionaryFileInstaller.destination(context, source.name)
                    } else File(targetRoot, relative)
                    // Safe layout targets can be canonical even when filesDir uses a path alias.
                    val path = target.canonicalFile.relativeTo(targetRoot.canonicalFile)
                    check(!path.startsWith(".."))
                    target.parentFile?.mkdirs()
                    beforeWrite?.invoke(path.invariantSeparatorsPath)
                    if (beforeWrite == null && target.exists()) {
                        val backupFile = File.createTempFile("restore_backup_", ".bak", context.cacheDir)
                        target.copyTo(backupFile, overwrite = true)
                        backups.add(target to backupFile)
                    }
                    
                    // Special handling for variations.json: merge with defaults instead of overwriting
                    if (relative.equals("variations.json", ignoreCase = true)) {
                        mergeVariationsFile(context, source, target)
                    } else {
                        target.writeSettingsFileAtomically { out -> source.inputStream().use { it.copyTo(out) } }
                    }
                    if (relative.startsWith("keyboard_layouts/") ||
                        relative.startsWith("${DictionaryPackageBackup.DIRECTORY}/")) InstallTarget.changed(target)
                    restored.add(path.invariantSeparatorsPath)
                }
            val pack = "${SettingsManager.TYPING_SOUND_CUSTOM_DIR}/${SettingsManager.TYPING_SOUND_CUSTOM_PACK_DIR}"
            if (File(extractedFilesDir, pack).isDirectory) beforeWrite?.invoke(pack)
            restored.addAll(
                replaceTypingSoundPack(
                    targetRoot = targetRoot,
                    rollbackRoot = context.cacheDir,
                    extractedFilesRoot = extractedFilesDir
                )
            )
        } catch (e: Exception) {
            backups.reversed().forEach { (target, backup) ->
                runCatching { target.writeSettingsFileAtomically { out -> backup.inputStream().use { it.copyTo(out) } } }
            }
            throw e
        } finally {
            backups.forEach { (_, backup) -> backup.delete() }
        }

        return FileRestoreSummary(restoredFiles = restored, skippedFiles = skipped,
            missingDictionaries = DictionaryPackageBackup.missing(context, extractedFilesDir))
    }

    internal fun replaceTypingSoundPack(
        targetRoot: File,
        rollbackRoot: File,
        extractedFilesRoot: File,
        installStagedPack: (File, File) -> Unit = { staging, target ->
            if (!staging.renameTo(target) && !staging.copyRecursively(target, overwrite = true)) {
                throw IOException("Unable to install restored typing sound pack")
            }
        }
    ): List<String> {
        if (!validateTypingSoundPack(extractedFilesRoot)) return emptyList()

        val relativePackPath =
            "${SettingsManager.TYPING_SOUND_CUSTOM_DIR}/${SettingsManager.TYPING_SOUND_CUSTOM_PACK_DIR}"
        val sourcePack = File(extractedFilesRoot, relativePackPath)
        val targetSoundRoot = File(targetRoot, SettingsManager.TYPING_SOUND_CUSTOM_DIR).apply { mkdirs() }
        val targetPack = File(targetSoundRoot, SettingsManager.TYPING_SOUND_CUSTOM_PACK_DIR)
        val uniqueSuffix = System.nanoTime().toString()
        val stagingPack = File(targetSoundRoot, "${SettingsManager.TYPING_SOUND_CUSTOM_PACK_DIR}_restore_$uniqueSuffix")
        val rollbackPack = File(rollbackRoot, "typing_sound_pack_rollback_$uniqueSuffix")
        val restoredPaths = sourcePack.walkTopDown()
            .filter(File::isFile)
            .map { file -> file.toRelativeString(extractedFilesRoot).replace("\\", "/") }
            .toList()

        try {
            if (!sourcePack.copyRecursively(stagingPack, overwrite = true)) {
                throw IOException("Unable to stage restored typing sound pack")
            }
            if (targetPack.exists() && !targetPack.copyRecursively(rollbackPack, overwrite = true)) {
                throw IOException("Unable to preserve existing typing sound pack")
            }

            try {
                if (targetPack.exists() && !targetPack.deleteRecursively()) {
                    throw IOException("Unable to remove existing typing sound pack")
                }
                installStagedPack(stagingPack, targetPack)
            } catch (error: Exception) {
                targetPack.deleteRecursively()
                if (rollbackPack.exists() && !rollbackPack.copyRecursively(targetPack, overwrite = true)) {
                    error.addSuppressed(IOException("Unable to roll back existing typing sound pack"))
                }
                throw error
            }
            return restoredPaths
        } finally {
            stagingPack.deleteRecursively()
            rollbackPack.deleteRecursively()
        }
    }

    private fun shouldBackupPath(relative: String, includeTypingSoundPack: Boolean): Boolean {
        val normalized = relative.removePrefix("./")
        if (allowedFiles.contains(normalized)) {
            return true
        }
        if (includeTypingSoundPack && isTypingSoundPackPath(normalized)) {
            return true
        }
        return allowedDirectories.any { dir ->
            normalized == dir || normalized.startsWith("$dir/")
        }
    }

    internal fun hasValidTypingSoundPack(root: File): Boolean =
        runCatching { validateTypingSoundPack(root) }.getOrDefault(false)

    internal fun validateTypingSoundPack(root: File): Boolean {
        val typingSoundRoot = File(root, SettingsManager.TYPING_SOUND_CUSTOM_DIR)
        if (!typingSoundRoot.exists()) return false

        val canonicalRootPath = typingSoundRoot.canonicalFile.toPath()
        val files = typingSoundRoot.walkTopDown().filter(File::isFile).toList()
        if (files.isEmpty()) return false
        if (files.size > SettingsManager.TYPING_SOUND_MAX_PACK_FILES) {
            throw IllegalArgumentException("Typing sound pack has too many files")
        }

        var totalBytes = 0L
        var hasNormalSound = false
        files.forEach { file ->
            val canonicalFilePath = file.canonicalFile.toPath()
            if (!canonicalFilePath.startsWith(canonicalRootPath)) {
                throw IllegalArgumentException("Typing sound pack escapes its storage directory")
            }
            val relative = file.toRelativeString(root).replace("\\", "/")
            if (!isTypingSoundPackPath(relative)) {
                throw IllegalArgumentException("Unsupported typing sound pack path: $relative")
            }
            if (file.length() > SettingsManager.TYPING_SOUND_MAX_FILE_BYTES) {
                throw IllegalArgumentException("Typing sound pack file exceeds size limit")
            }
            if (!TypingSoundAudioValidator.hasSupportedAudioContent(file)) {
                throw IllegalArgumentException("Typing sound pack contains invalid audio content")
            }
            totalBytes += file.length()
            if (totalBytes > SettingsManager.TYPING_SOUND_MAX_PACK_BYTES) {
                throw IllegalArgumentException("Typing sound pack exceeds total size limit")
            }
            if (relative.split('/')[2] == "normal") {
                hasNormalSound = true
            }
        }
        if (!hasNormalSound) {
            throw IllegalArgumentException("Typing sound pack has no normal-key sound")
        }
        return true
    }

    private fun isTypingSoundPackPath(relative: String): Boolean {
        val parts = relative.split('/')
        return parts.size == 4 &&
            parts[0] == SettingsManager.TYPING_SOUND_CUSTOM_DIR &&
            parts[1] == SettingsManager.TYPING_SOUND_CUSTOM_PACK_DIR &&
            parts[2] in SettingsManager.TYPING_SOUND_GROUPS &&
            parts[3].substringAfterLast('.', "").lowercase() in SettingsManager.TYPING_SOUND_AUDIO_EXTENSIONS
    }

    /**
     * Merges variations.json from backup with current/default values.
     * Preserves default keys (like emailVariations) that may not exist in older backups.
     */
    private fun mergeVariationsFile(context: Context, backupFile: File, targetFile: File) {
        try {
            // Load current/default JSON (from file or assets)
            val currentJson = loadCurrentVariationsJson(context)
            
            // Load backup JSON
            val backupJsonString = backupFile.readText()
            val backupJson = JSONObject(backupJsonString)
            
            // Create merged JSON starting with current/default
            val mergedJson = if (currentJson != null) {
                JSONObject(currentJson.toString())
            } else {
                JSONObject()
            }
            
            // Merge backup values into merged JSON
            // This preserves user customizations from backup while keeping defaults for missing keys
            val backupKeys = backupJson.keys()
            while (backupKeys.hasNext()) {
                val key = backupKeys.next()
                val backupValue = backupJson.get(key)
                mergedJson.put(key, backupValue)
            }
            
            // Write merged JSON to target file
            targetFile.writeSettingsFileAtomically(mergedJson.toString(2))
            Log.d(TAG, "Merged variations.json from backup, preserving default keys")
        } catch (e: Exception) {
            throw IOException("Unable to merge variations", e)
        }
    }
    
    /**
     * Loads current variations.json from file or assets (default).
     */
    private fun loadCurrentVariationsJson(context: Context): JSONObject? {
        return try {
            val variationsFile = File(context.filesDir, "variations.json")
            val jsonString = if (variationsFile.exists()) {
                variationsFile.readText()
            } else {
                // Load from assets (default)
                context.assets.open("common/variations/variations.json").bufferedReader().use { it.readText() }
            }
            JSONObject(jsonString)
        } catch (e: Exception) {
            throw IOException("Unable to read existing variations", e)
        }
    }
}

internal object TypingSoundAudioValidator {
    private const val MAX_PROBE_BYTES = 128 * 1024
    private const val MAX_SAMPLE_PROBE_BYTES = 1024 * 1024

    fun hasSupportedAudioContent(file: File): Boolean {
        if (!file.isFile || file.length() <= 0L) return false
        val probe = readProbe(file) ?: return false
        val hasExpectedContainer = when (file.extension.lowercase()) {
            "ogg" -> probe.startsWithAscii("OggS") && (
                probe.containsAscii("vorbis") ||
                    probe.containsAscii("OpusHead") ||
                    probe.containsBytes(
                        byteArrayOf(
                            0x7f,
                            'F'.code.toByte(),
                            'L'.code.toByte(),
                            'A'.code.toByte(),
                            'C'.code.toByte()
                        )
                    )
                )
            "wav" ->
                probe.startsWithAscii("RIFF") &&
                    probe.hasAsciiAt("WAVE", 8) &&
                    probe.containsAscii("fmt ")
            "mp3" -> probe.containsMpegAudioFrame()
            "m4a" -> probe.hasAsciiAt("ftyp", 4) && (
                probe.containsAscii("M4A ") ||
                    probe.containsAscii("isom") ||
                    probe.containsAscii("mp42") ||
                    probe.containsAscii("mp41")
                )
            else -> false
        }
        return hasExpectedContainer && hasDecodableAudioSample(file)
    }

    private fun hasDecodableAudioSample(file: File): Boolean = runCatching {
        val extractor = MediaExtractor()
        try {
            FileInputStream(file).use { input ->
                extractor.setDataSource(input.fd)
                val trackIndex = (0 until extractor.trackCount).firstOrNull { index ->
                    val mime = extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)
                    mime?.startsWith("audio/") == true
                } ?: return@runCatching false
                extractor.selectTrack(trackIndex)
                val sampleBuffer = ByteBuffer.allocate(
                    minOf(file.length(), MAX_SAMPLE_PROBE_BYTES.toLong()).toInt()
                )
                extractor.readSampleData(sampleBuffer, 0) > 0
            }
        } finally {
            extractor.release()
        }
    }.getOrDefault(false)

    private fun readProbe(file: File): ByteArray? = runCatching {
        val targetSize = minOf(file.length(), MAX_PROBE_BYTES.toLong()).toInt()
        val probe = ByteArray(targetSize)
        FileInputStream(file).use { input ->
            var offset = 0
            while (offset < probe.size) {
                val read = input.read(probe, offset, probe.size - offset)
                if (read < 0) break
                if (read == 0) continue
                offset += read
            }
            if (offset == probe.size) probe else probe.copyOf(offset)
        }
    }.getOrNull()

    private fun ByteArray.startsWithAscii(value: String): Boolean = hasAsciiAt(value, 0)

    private fun ByteArray.hasAsciiAt(value: String, offset: Int): Boolean {
        val expected = value.toByteArray(Charsets.US_ASCII)
        if (offset < 0 || offset + expected.size > size) return false
        return expected.indices.all { index -> this[offset + index] == expected[index] }
    }

    private fun ByteArray.containsAscii(value: String): Boolean =
        containsBytes(value.toByteArray(Charsets.US_ASCII))

    private fun ByteArray.containsBytes(value: ByteArray): Boolean {
        if (value.isEmpty() || value.size > size) return false
        return (0..size - value.size).any { offset ->
            value.indices.all { index -> this[offset + index] == value[index] }
        }
    }

    private fun ByteArray.containsMpegAudioFrame(): Boolean {
        if (size < 4) return false
        for (index in 0 until size - 3) {
            val first = this[index].toInt() and 0xff
            val second = this[index + 1].toInt() and 0xff
            val third = this[index + 2].toInt() and 0xff
            val sync = first == 0xff && second and 0xe0 == 0xe0
            val validVersion = second and 0x18 != 0x08
            val validLayer = second and 0x06 != 0
            val validBitrate = third and 0xf0 != 0 && third and 0xf0 != 0xf0
            val validSampleRate = third and 0x0c != 0x0c
            if (sync && validVersion && validLayer && validBitrate && validSampleRate) return true
        }
        return false
    }
}
