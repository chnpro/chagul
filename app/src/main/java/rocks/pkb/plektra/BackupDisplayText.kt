package rocks.pkb.plektra

import android.content.Context
import rocks.pkb.plektra.backup.BackupMetadata

internal fun Context.backupSourceName(metadata: BackupMetadata?, name: String): String =
    if (metadata?.sourceDisplayNameMissing == true) getString(R.string.w19c_device_unknown) else name

private val failureLabels = mapOf(
    "Unlock before creating a backup" to R.string.w19c_unlock_backup,
    "Unable to create backup" to R.string.w19c_backup_io,
    "Unlock before inspecting a backup" to R.string.w19c_unlock_check,
    "Unable to open source backup" to R.string.w19c_restore_open,
    "Invalid or unreadable backup" to R.string.w19c_restore_invalid,
    "Unlock before restoring a backup" to R.string.w19c_unlock_restore,
    "Invalid backup or restore failed" to R.string.w19c_restore_error
)

private val recoveryLabels = mapOf(
    "pre-unlock keyboard" to R.string.w19c_recover_preunlock,
    "layouts" to R.string.w19c_recover_layouts,
    "Nav mappings" to R.string.w19c_recover_nav,
    "dictionary defaults" to R.string.w19c_recover_dictionary,
    "variations" to R.string.keyboard_bar_variations_title,
    "theme images" to R.string.w19c_recover_themes,
    "typing sounds" to R.string.typing_sound_title,
    "dictionary packs" to R.string.w19c_recover_packs,
    "settings" to R.string.settings_title,
    "dictionary cache" to R.string.w19c_recover_cache,
    "snippets" to R.string.snippets_title,
    "notes" to R.string.notes_title
)

// Match only the full RestoreManager message and its generated directory name.
private val incompleteRecovery = Regex(
    """Import failed and recovery is incomplete\. Check ([a-zA-Z ,\-]+)\. """ +
        """Do not clear the app cache\. Check remaining recovery files in """ +
        """cache/(restore_[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12})/rollback"""
)

internal fun Context.backupReasonText(reason: String): String {
    if (resources.configuration.locales[0].language != "ko") return reason
    failureLabels[reason]?.let { return getString(it) }
    val match = incompleteRecovery.matchEntire(reason) ?: return reason
    val issues = match.groupValues[1].split(", ")
    if (issues.size != issues.toSet().size) return reason
    val labels = issues.map { getString(recoveryLabels[it] ?: return reason) }
    return getString(R.string.w19c_restore_incomplete, labels.joinToString(), match.groupValues[2])
}
