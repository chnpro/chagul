package rocks.pkb.plektra.backup

import rocks.pkb.plektra.data.layout.LayoutFileStore

import rocks.pkb.plektra.core.InstallTarget
import rocks.pkb.plektra.core.TargetChanged

import rocks.pkb.plektra.inputmethod.OrdinaryChoice

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import rocks.pkb.plektra.DeviceIdentitySnapshot
import rocks.pkb.plektra.CustomLanguageSwitchSettings
import rocks.pkb.plektra.AppBroadcastActions
import rocks.pkb.plektra.AppIconManager
import rocks.pkb.plektra.AppIconVariant
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.R
import rocks.pkb.plektra.core.suggestions.UserDictionaryStore
import rocks.pkb.plektra.core.writeSettingsFileAtomically
import rocks.pkb.plektra.inputmethod.DeviceSpecific
import rocks.pkb.plektra.inputmethod.DirectBootKeyboardConfig
import rocks.pkb.plektra.inputmethod.subtype.AdditionalSubtypeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

object RestoreManager {
    private const val TAG = "RestoreManager"
    private const val USER_DICTIONARY_PREF_KEY = "plektra_prefs:user_dictionary_entries"
    private const val CUSTOM_INPUT_STYLES_PREF_KEY = "plektra_prefs:custom_input_styles"
    private const val HIDDEN_META = "plektra_prefs:${SettingsManager.KEY_CLICKS_META_BUTTON_MODE}"
    private fun affectsKeyboard(key: String) = key != SettingsManager.KEY_APP_ICON_VARIANT &&
        key != SettingsManager.KEY_CLICKS_META_BUTTON_MODE

    private const val ICON_KEY = "plektra_prefs:${SettingsManager.KEY_APP_ICON_VARIANT}"
    private const val USER_DEFAULTS_FILE_NAME = "user_defaults.json"

    enum class PostRestoreAction {
        REFRESH_USER_DICTIONARY,
        REGISTER_CUSTOM_INPUT_STYLES
    }

    enum class ImportMode {
        UNCHANGED,
        ADAPT_TO_CURRENT_DEVICE
    }

    data class DeviceChange(
        val source: DeviceIdentitySnapshot,
        val target: DeviceIdentitySnapshot
    )

    private data class PostRestoreTriggerRule(
        val action: PostRestoreAction,
        val matchingAppliedPrefKeys: Set<String> = emptySet(),
        val matchingRestoredFileNames: Set<String> = emptySet()
    )

    private val postRestoreTriggerRules = listOf(
        PostRestoreTriggerRule(
            action = PostRestoreAction.REFRESH_USER_DICTIONARY,
            matchingAppliedPrefKeys = setOf(USER_DICTIONARY_PREF_KEY),
            matchingRestoredFileNames = setOf(USER_DEFAULTS_FILE_NAME)
        ),
        PostRestoreTriggerRule(
            action = PostRestoreAction.REGISTER_CUSTOM_INPUT_STYLES,
            matchingAppliedPrefKeys = setOf(CUSTOM_INPUT_STYLES_PREF_KEY)
        )
    )

    suspend fun inspect(context: Context, sourceUri: Uri): RestoreInspectionResult =
        withContext(Dispatchers.IO) {
            if (!DirectBootKeyboardConfig.isUserUnlocked(context)) {
                return@withContext RestoreInspectionResult.Failure("Unlock before inspecting a backup")
            }
            val workingDir = File(context.cacheDir, "restore_inspection_${java.util.UUID.randomUUID()}")
                .apply { mkdirs() }
            val extractedDir = File(workingDir, "unzipped").apply { mkdirs() }
            try {
                val digest = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    ZipHelper.extractChecked(input, extractedDir)
                } ?: return@withContext RestoreInspectionResult.Failure("Unable to open source backup")

                val (metadata, prefs) = readAndValidateBackup(extractedDir)
                val currentDevice = DeviceSpecific.detectedDeviceIdentity()
                RestoreInspectionResult.Success(
                    archiveDigest = digest,
                    preferenceCount = prefs.values.sumOf { it.size },
                    groupLabels = inspectedGroups(prefs, extractedDir),
                    fileCount = listOf("files", ThemeImageBackup.DIRECTORY).sumOf { dir ->
                        File(extractedDir, dir).walkTopDown().count { it.isFile }
                    },
                    metadata = metadata,
                    deviceChange = detectDeviceChange(metadata?.sourceDevice, currentDevice),
                    needsSwitchScope = needsSwitchScope(prefs),
                    missingLayoutChoice = OrdinaryChoice.KEY !in prefs["plektra_prefs"].orEmpty(),
                    hasSwitchPair = SettingsManager.KEY_LANGUAGE_SWITCH_PAIR in prefs["plektra_prefs"].orEmpty()
                ).also { inspection ->
                    val root = File(extractedDir, "files")
                    inspection.targets = FileBackupHelper.installationTargets(context, root)
                    inspection.layoutNames = inspection.targets.filter { (relative, target) ->
                        target.exists && relative.startsWith("keyboard_layouts/")
                    }.keys.associateWith { relative -> LayoutFileStore.backupLayoutId(File(root, relative)) }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Restore inspection failed: ${e.javaClass.simpleName}")
                RestoreInspectionResult.Failure("Invalid or unreadable backup")
            } finally {
                workingDir.deleteRecursively()
            }
        }

    // Show categories present in the inspected payload without echoing private values or filenames.
    private fun inspectedGroups(prefs: Map<String, Map<String, PreferenceValue>>, root: File): List<Int> {
        val keys = prefs["plektra_prefs"].orEmpty().keys
        val files = File(root, "files").list().orEmpty().toSet()
        return buildList {
            if (keys.isNotEmpty()) add(R.string.settings_title)
            if (keys.any { it.startsWith("user_dictionary_") } || USER_DEFAULTS_FILE_NAME in files)
                add(R.string.restore_group_words)
            if (SettingsManager.KEY_SNIPPETS in keys) add(R.string.snippets_title)
            if (prefs["notes"].orEmpty().isNotEmpty()) add(R.string.restore_group_notes)
            if (keys.any { it.startsWith("software_keyboard_key_correction_") })
                add(R.string.software_keyboard_key_correction_title)
            if (files.any { it in setOf("keyboard_layouts", "variations.json", "ctrl_key_mappings.json", "locale_layout_mapping.json") })
                add(R.string.restore_group_layouts)
            if (DictionaryPackageBackup.MANIFEST in files || "dictionaries_serialized" in files)
                add(R.string.restore_group_dictionaries)
            if (SettingsManager.TYPING_SOUND_CUSTOM_DIR in files) add(R.string.typing_sound_title)
            if (File(root, ThemeImageBackup.DIRECTORY).walkTopDown().any { it.isFile })
                add(R.string.restore_group_photos)
        }
    }

    private fun needsSwitchScope(prefs: Map<String, Map<String, PreferenceValue>>): Boolean {
        val settings = prefs["plektra_prefs"] ?: return false
        // A launcher-only import cannot reset physical keyboard registration.
        return settings.keys.any(::affectsKeyboard) &&
            SettingsManager.KEY_LANGUAGE_SWITCH_PAIR !in settings
    }

    suspend fun restore(
        context: Context,
        sourceUri: Uri,
        importMode: ImportMode = ImportMode.UNCHANGED,
        fullSettingsRestore: Boolean = false,
        inspection: RestoreInspectionResult.Success? = null
    ): RestoreResult = withContext(Dispatchers.IO) {
        if (!DirectBootKeyboardConfig.isUserUnlocked(context)) {
            return@withContext RestoreResult.Failure("Unlock before restoring a backup")
        }
        val workingDir = File(context.cacheDir, "restore_${java.util.UUID.randomUUID()}").apply { mkdirs() }
        val extractedDir = File(workingDir, "unzipped").apply { mkdirs() }
        val recoveryIssues = linkedSetOf<String>()

        try {
            val digest = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                ZipHelper.extractChecked(input, extractedDir)
            } ?: return@withContext RestoreResult.Failure("Unable to open source backup")

            val (metadata, prefsData) = readAndValidateBackup(extractedDir)
            // The document provider is opened a second time. Never apply a scope
            // decision to a different switch group or different device metadata.
            if (inspection != null) {
                val hasPair = SettingsManager.KEY_LANGUAGE_SWITCH_PAIR in prefsData["plektra_prefs"].orEmpty()
                require(inspection.archiveDigest == digest && inspection.metadata == metadata &&
                    inspection.hasSwitchPair == hasPair && inspection.needsSwitchScope == needsSwitchScope(prefsData))
            }
            val filesDir = File(extractedDir, "files")
            // Neither an app version nor a component count establishes that a missing
            // key is a reset. Only an explicitly selected full settings restore does.
            val resetMissingSwitch = fullSettingsRestore && needsSwitchScope(prefsData)

            // Rollback state, import, publication and any rollback form one transaction: no other change
            // of the keyboard sources falls in between, and no half-restored state is published.
            // Absent, wrong-type and unknown values cannot request a launcher change.
            // Only the seven recognized spellings map to the single public alias.
            val icon = prefsData["plektra_prefs"]?.get(SettingsManager.KEY_APP_ICON_VARIANT)
                ?.takeIf { it.type == PreferenceValueType.STRING }?.let { AppIconVariant.decode(it.value) }
            val (fileSummary, imported) = DirectBootKeyboardConfig.sourceTransaction(context) { publish ->
                if (inspection != null &&
                    inspection.targets != FileBackupHelper.installationTargets(context, filesDir)) throw TargetChanged()
                rocks.pkb.plektra.Privacy.restoring {
                val snapshot = RestoreSnapshot(context, File(workingDir, "rollback"))
                try {
                    val ordinaryFiles = FileBackupHelper.restoreValidatedFiles(context, filesDir, snapshot::beforeWrite)
                    if (File(extractedDir, ThemeImageBackup.DIRECTORY).exists()) {
                        snapshot.beforeWrite(ThemeImageBackup.DIRECTORY)
                    }
                    val imageFiles = ThemeImageBackup.restore(context, File(extractedDir, "theme-images"))
                    val fileSummary = ordinaryFiles.copy(restoredFiles = ordinaryFiles.restoredFiles + imageFiles)
                    val excludedKeys = BackupPreferencePolicy.runtimeDerivedKeys +
                        if (importMode == ImportMode.ADAPT_TO_CURRENT_DEVICE) {
                            BackupPreferencePolicy.targetDeviceDerivedKeys
                        } else {
                            emptySet()
                        }
                    val prefsSummary = PreferencesBackupHelper.restorePreferences(
                        context,
                        prefsData,
                        // Keep the preference and its external PM state together. Neither is visible
                        // to startup reconciliation while the rest of this transaction can roll back.
                        excludedKeys = excludedKeys + ICON_KEY + HIDDEN_META,
                        resetMissingSwitch = resetMissingSwitch,
                        resetMissingChoice = fullSettingsRestore && prefsData["plektra_prefs"].orEmpty()
                            .keys.any(::affectsKeyboard),
                        beforeCommit = snapshot::beforeCommit,
                        hasRestoredTypingSoundPack = fileSummary.restoredFiles.any { path ->
                            path.startsWith(
                                "${SettingsManager.TYPING_SOUND_CUSTOM_DIR}/" +
                                    "${SettingsManager.TYPING_SOUND_CUSTOM_PACK_DIR}/"
                            )
                        }
                    )
                    if ("ctrl_key_mappings.json" in fileSummary.restoredFiles) {
                        snapshot.beforeCommit("plektra_prefs", setOf(SettingsManager.KEY_NAV_MODE_DEFAULT_MAPPINGS_VERSION))
                        SettingsManager.markNavMappingsRestored(context)
                    }
                    // Publish only after the selected files and settings are in place.
                    if (!publish()) throw IOException("The keyboard copy for use before unlock could not be updated")
                    UserDictionaryStore.restored(
                        context,
                        USER_DICTIONARY_PREF_KEY in prefsSummary.appliedKeys,
                        "plektra_prefs:user_dictionary_blocked_words" in prefsSummary.appliedKeys
                    )
                    if (resetMissingSwitch ||
                        "plektra_prefs:${SettingsManager.KEY_LANGUAGE_SWITCH_PAIR}" in prefsSummary.appliedKeys) {
                        CustomLanguageSwitchSettings.retireRestoredBinding(context)
                    }
                    fileSummary to prefsSummary
                } catch (failure: Exception) {
                    snapshot.rollback(recoveryIssues)
                    // Never republish a known mixture of old and new sources.
                    if (recoveryIssues.isNotEmpty() || !publish()) recoveryIssues.add("pre-unlock keyboard")
                    throw failure
                }
                }
            }
            // Only a successful publication can request a switch. Failed switches retain the
            // previous selection and stay in skippedKeys, even for a full settings import.
            val iconApplied = icon != null && ICON_KEY in imported.skippedKeys &&
                AppIconManager.reconcile(context, icon).success
            val prefsSummary = if (iconApplied) imported.copy(
                appliedKeys = imported.appliedKeys + ICON_KEY,
                skippedKeys = imported.skippedKeys - ICON_KEY
            ) else imported
            val postRestoreActions = collectTriggeredPostRestoreActions(prefsSummary, fileSummary)
            // Storage and the locked snapshot have committed. A notification failure
            // cannot roll them back or truthfully be reported as a failed import.
            var refreshIncomplete = icon != null && !iconApplied
            fun notify(action: () -> Unit) {
                try {
                    action()
                } catch (e: Exception) {
                    refreshIncomplete = true
                    Log.w(TAG, "Restore refresh failed: ${e.javaClass.simpleName}")
                }
            }
            postRestoreActions.forEach { action -> notify { notifyPostRestoreEffects(context, setOf(action)) } }
            val paths = fileSummary.restoredFiles
            if (paths.any { it.startsWith("dictionaries_serialized/") }) {
                notify { rocks.pkb.plektra.dictionaries.DictionaryRepositoryManager.notifyDictionariesChanged(context) }
            }
            val nav = "ctrl_key_mappings.json" in paths
            val layouts = "locale_layout_mapping.json" in paths || paths.any { it.startsWith("keyboard_layouts/") }
            val variations = "variations.json" in paths
            if (nav || layouts || variations) notify {
                context.sendBroadcast(Intent(AppBroadcastActions.KEYBOARD_FILES_RESTORED)
                    .setPackage(context.packageName)
                    .putExtra("nav", nav).putExtra("layouts", layouts).putExtra("variations", variations))
            }

            RestoreResult.Success(
                metadata = metadata,
                preferencesSummary = prefsSummary,
                fileSummary = fileSummary,
                postActionsTriggered = postRestoreActions,
                refreshIncomplete = refreshIncomplete,
                appIconFailed = icon != null && !iconApplied
            )
        } catch (e: Exception) {
            Log.e(TAG, "Restore failed: ${e.javaClass.simpleName}")
            RestoreResult.Failure(if (recoveryIssues.isNotEmpty()) {
                "Import failed and recovery is incomplete. Check ${recoveryIssues.joinToString()}. " +
                    "Do not clear the app cache. Check remaining recovery files in cache/${workingDir.name}/rollback"
            } else if (e is TargetChanged) context.getString(rocks.pkb.plektra.R.string.install_conflict)
            else "Invalid backup or restore failed", recoveryIssues.isNotEmpty())
        } finally {
            extractedDir.deleteRecursively()
            if (recoveryIssues.isEmpty()) workingDir.deleteRecursively()
        }
    }

    private fun readAndValidateBackup(
        extractedDir: File
    ): Pair<BackupMetadata?, Map<String, Map<String, PreferenceValue>>> {
        val metadataFile = File(extractedDir, "backup_meta.json")
        if (metadataFile.exists()) RestoreValidation.document(metadataFile.readText())
        val metadata = BackupMetadata.fromFile(metadataFile)
        require(!metadataFile.exists() || metadata != null) { "Invalid backup metadata" }
        if (metadata != null && org.json.JSONObject(metadataFile.readText()).has("components")) {
            // Legacy backups can omit the inventory entirely. When present it names
            // archive members, never the scope the user intends to restore.
            val actual = extractedDir.walkTopDown().filter { it.isFile && it != metadataFile }
                .map { it.relativeTo(extractedDir).invariantSeparatorsPath }.toSet()
            val declared = metadata.components.map { it.removePrefix("./") }
            require(declared.size == actual.size && declared.toSet() == actual)
        }
        val prefs = PreferencesBackupHelper.readPreferencesFromBackup(File(extractedDir, "prefs"))
        val fileCount = FileBackupHelper.validateRestoreFiles(File(extractedDir, "files"))
        val images = ThemeImageBackup.validate(File(extractedDir, "theme-images"))
        val themeValues = prefs["plektra_prefs"].orEmpty().filterKeys { it.startsWith("keyboard_theme_") }
            .values.mapNotNull { it.value as? String }
        // A dangling reference falls back to the theme's colours, so it is logged rather than rejected.
        val missing = rocks.pkb.plektra.ThemeTextureModel.referencedAssets(themeValues) - images.toSet()
        if (missing.isNotEmpty()) Log.w(TAG, "Backup lacks ${missing.size} referenced theme image(s)")
        require(prefs.values.any { it.isNotEmpty() } || fileCount > 0 || images.isNotEmpty()) {
            "Backup contains no supported settings or user files"
        }
        return metadata to prefs
    }

    private class RestoreSnapshot(private val context: Context, private val directory: File) {
        private val preferenceFiles = listOf("plektra_prefs", "notes").associateWith { name ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).all.mapValues { (_, value) -> PreferenceValue.fromAny(value)!! }
        }
        private enum class Original { ABSENT, FILE, DIRECTORY }

        private val files = linkedMapOf<String, Original>()
        private val keys = mutableMapOf<String, MutableSet<String>>()

        init {
            directory.mkdirs()
            val entries = org.json.JSONObject()
            preferenceFiles.forEach { (name, preferences) ->
                val values = org.json.JSONObject()
                preferences.forEach { (key, value) -> values.put(key, value.toJson()) }
                entries.put(name, values)
            }
            File(directory, "preferences.json").writeText(entries.toString())
        }

        fun beforeCommit(name: String, touched: Set<String>) {
            if (touched.isNotEmpty()) keys.getOrPut(name) { mutableSetOf() }.addAll(touched)
        }

        fun beforeWrite(path: String) {
            check(path !in files)
            val source = File(context.filesDir, path)
            val state = when {
                source.isFile -> Original.FILE
                source.isDirectory -> Original.DIRECTORY
                else -> Original.ABSENT
            }
            if (state != Original.ABSENT) copy(source, File(directory, path))
            files[path] = state
        }

        // Try every affected group even if one storage location becomes unavailable.
        // Never include user-provided filenames or exception messages in the result.
        fun rollback(issues: MutableSet<String>) {
            fun recover(group: String, action: () -> Unit) {
                try {
                    action()
                } catch (_: Exception) {
                    issues += group
                }
            }
            for ((path, state) in files.toList().asReversed()) {
                val group = when (path.substringBefore('/')) {
                    "keyboard_layouts", "locale_layout_mapping.json" -> "layouts"
                    "ctrl_key_mappings.json" -> "Nav mappings"
                    "user_defaults.json" -> "dictionary defaults"
                    "variations.json" -> "variations"
                    "theme-images" -> "theme images"
                    SettingsManager.TYPING_SOUND_CUSTOM_DIR -> "typing sounds"
                    else -> "dictionary packs"
                }
                recover(group) {
                    val target = File(context.filesDir, path)
                    val original = File(directory, path)
                    // Loss of a staged original is not evidence that the target was absent.
                    when (state) {
                        Original.FILE -> target.writeSettingsFileAtomically { out ->
                            original.inputStream().use { it.copyTo(out) }
                        }
                        Original.DIRECTORY -> {
                            check(original.isDirectory)
                            // Keep the installed directory until a replacement is ready.
                            val staging = File(directory, "staged-${java.util.UUID.randomUUID()}")
                            copy(original, staging)
                            val displaced = File(directory, "displaced-${java.util.UUID.randomUUID()}")
                            if (target.exists()) check(target.renameTo(displaced))
                            if (!staging.renameTo(target)) {
                                displaced.renameTo(target)
                                throw IOException("Directory recovery failed")
                            }
                        }
                        Original.ABSENT -> check(!target.exists() || target.deleteRecursively())
                    }
                }
            }
            for ((name, touched) in keys) {
                recover(if (name == "notes") "notes" else "settings") {
                    restoreKeys(name, touched)
                }
            }
            val settings = keys["plektra_prefs"].orEmpty()
            recover("dictionary cache") {
                UserDictionaryStore.restored(context, "user_dictionary_entries" in settings,
                    "user_dictionary_blocked_words" in settings)
            }
            if (settings.any { it.startsWith("snippets_") }) recover("snippets") {
                SettingsManager.snippetsRestored()
            }
            if (ThemeImageBackup.DIRECTORY in files) recover("theme images") {
                rocks.pkb.plektra.ThemeTextureStore.invalidate()
            }
        }

        private fun restoreKeys(name: String, touched: Set<String>) {
            val preferences = preferenceFiles.getValue(name)
            val editor = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
            for (key in touched) {
                val value = preferences[key]
                if (value == null) {
                    editor.remove(key)
                } else {
                    when (value.type) {
                        PreferenceValueType.BOOLEAN -> editor.putBoolean(key, value.value as Boolean)
                        PreferenceValueType.INT -> editor.putInt(key, value.value as Int)
                        PreferenceValueType.LONG -> editor.putLong(key, value.value as Long)
                        PreferenceValueType.FLOAT -> editor.putFloat(key, value.value as Float)
                        PreferenceValueType.STRING -> editor.putString(key, value.value as String)
                        PreferenceValueType.STRING_SET -> editor.putStringSet(key,
                            (value.value as Set<*>).map { it as String }.toSet())
                    }
                }
            }
            check(editor.commit()) { "Unable to roll back restored preferences" }
        }

        private fun copy(source: File, target: File) {
            if (source.isDirectory) {
                if (!source.copyRecursively(target, overwrite = true)) throw IOException("Unable to stage restore")
            } else {
                target.parentFile?.mkdirs()
                source.copyTo(target, overwrite = true)
            }
        }
    }

    internal fun detectDeviceChange(
        source: DeviceIdentitySnapshot?,
        target: DeviceIdentitySnapshot
    ): DeviceChange? {
        source ?: return null
        val changed = if (source.stableId != null && target.stableId != null) {
            source.stableId != target.stableId
        } else {
            fun hardwareIdentity(device: DeviceIdentitySnapshot): List<String>? {
                if (device.model.isBlank() || device.device.isBlank()) return null
                return listOf(device.manufacturer, device.model, device.device)
                    .map { it.lowercase(java.util.Locale.ROOT) }
            }
            val sourceIdentity = hardwareIdentity(source) ?: return null
            val targetIdentity = hardwareIdentity(target) ?: return null
            sourceIdentity != targetIdentity
        }
        return if (changed) DeviceChange(source, target) else null
    }

    internal fun shouldNotifyUserDictionaryRefresh(
        preferencesSummary: PreferencesRestoreSummary,
        fileSummary: FileRestoreSummary
    ): Boolean {
        return collectTriggeredPostRestoreActions(preferencesSummary, fileSummary)
            .contains(PostRestoreAction.REFRESH_USER_DICTIONARY)
    }

    internal fun collectTriggeredPostRestoreActions(
        preferencesSummary: PreferencesRestoreSummary,
        fileSummary: FileRestoreSummary
    ): Set<PostRestoreAction> {
        val appliedPrefKeys = preferencesSummary.appliedKeys.toSet()
        val restoredFiles = fileSummary.restoredFiles

        return postRestoreTriggerRules.mapNotNullTo(linkedSetOf()) { rule ->
            val prefMatch = rule.matchingAppliedPrefKeys.any(appliedPrefKeys::contains)
            val fileMatch = rule.matchingRestoredFileNames.any { fileName ->
                restoredFiles.any { restored ->
                    restored == fileName || restored.endsWith("/$fileName")
                }
            }
            if (prefMatch || fileMatch) rule.action else null
        }
    }

    private fun notifyPostRestoreEffects(
        context: Context,
        actions: Set<PostRestoreAction>
    ) {
        Log.i(TAG, "Restore post-actions triggered: $actions")
        if (actions.isEmpty()) return

        actions.forEach { action ->
            when (action) {
                PostRestoreAction.REFRESH_USER_DICTIONARY -> {
                    val intent = Intent(AppBroadcastActions.USER_DICTIONARY_UPDATED).apply {
                        putExtra("restored", true)
                        setPackage(context.packageName)
                    }
                    context.sendBroadcast(intent)
                    Log.i(TAG, "Sent user dictionary refresh broadcast after restore")
                }
                PostRestoreAction.REGISTER_CUSTOM_INPUT_STYLES -> {
                    AdditionalSubtypeUtils.registerAdditionalSubtypes(context.applicationContext)
                    Log.i(TAG, "Registered custom input styles after restore")
                }
            }
        }
    }
}

sealed class RestoreInspectionResult {
    data class Success(
        val metadata: BackupMetadata?,
        val deviceChange: RestoreManager.DeviceChange?,
        val archiveDigest: String,
        val needsSwitchScope: Boolean = false,
        val missingLayoutChoice: Boolean = false,
        val hasSwitchPair: Boolean = false,
        val preferenceCount: Int = 0,
        val fileCount: Int = 0,
        val groupLabels: List<Int> = emptyList()
    ) : RestoreInspectionResult() {
        internal var targets: Map<String, InstallTarget> = emptyMap()
        internal var layoutNames: Map<String, String> = emptyMap()
        internal fun replacementNames(): List<String> = targets.filterValues { it.exists }.map { (relative, target) ->
            val name = target.file.name
            val label = layoutNames[relative]?.takeIf { "$it.json" != name }
            val display = if (label == null) name else "$label ($name)"
            buildString {
                for (char in display) {
                    if (char.isISOControl() || char.category in setOf(CharCategory.FORMAT, CharCategory.LINE_SEPARATOR,
                            CharCategory.PARAGRAPH_SEPARATOR)) append("\\u%04x".format(char.code))
                    else append(char)
                }
            }
        }
    }

    data class Failure(val reason: String) : RestoreInspectionResult()
}

sealed class RestoreResult {
    data class Success(
        val metadata: BackupMetadata?,
        val preferencesSummary: PreferencesRestoreSummary,
        val fileSummary: FileRestoreSummary,
        val postActionsTriggered: Set<RestoreManager.PostRestoreAction>,
        val refreshIncomplete: Boolean = false,
        val appIconFailed: Boolean = false
    ) : RestoreResult()

    data class Failure(val reason: String, val recoveryIncomplete: Boolean = false) : RestoreResult()
}
