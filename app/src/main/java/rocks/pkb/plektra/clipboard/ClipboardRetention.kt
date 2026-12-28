package rocks.pkb.plektra.clipboard

import android.content.Context
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.R

/**
 * Retention rules for clipboard history.
 * @param normalMinutes Normal retention in minutes; zero keeps unpinned entries until deleted.
 * @param sensitiveMinutes Sensitive retention, zero rejects sensitive copies, 1–120 minutes otherwise; applies even to legacy pinned rows.
 */
internal data class ClipboardRetention(val normalMinutes: Long, val sensitiveMinutes: Long) {
    private val sensitiveMillis = sensitiveMinutes.coerceIn(0, 120) * 60_000L

    fun notice(strings: android.content.res.Resources): String {
        fun duration(minutes: Long): String {
            val hours = minutes % 60L == 0L
            val amount = if (hours) minutes / 60L else minutes
            val units = if (hours) R.plurals.history_hours else R.plurals.history_minutes
            return strings.getQuantityString(units, amount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), amount)
        }
        val normal = if (normalMinutes == 0L) strings.getString(R.string.history_until_deleted)
            else strings.getString(R.string.history_normal_for, duration(normalMinutes))
        val sensitive = if (sensitiveMinutes == 0L) strings.getString(R.string.history_sensitive_off)
            else strings.getString(R.string.history_sensitive_for, duration(sensitiveMinutes))
        return strings.getString(R.string.history_notice) + "\n\n" +
            strings.getString(R.string.history_current, normal, sensitive)
    }

    fun normalCutoff(now: Long): Long =
        if (normalMinutes > 0) now - normalMinutes * 60_000L else Long.MIN_VALUE

    fun sensitiveCutoff(now: Long): Long = if (sensitiveMillis == 0L) Long.MAX_VALUE else now - sensitiveMillis

    fun isExpired(entry: ClipboardHistoryEntry, now: Long): Boolean =
        if (entry.isSensitive) entry.timeStamp <= sensitiveCutoff(now)
        else !entry.isPinned && entry.timeStamp <= normalCutoff(now)

    fun expiresAt(entry: ClipboardHistoryEntry): Long = when {
        entry.isSensitive -> if (sensitiveMillis == 0L) 0L else entry.timeStamp + sensitiveMillis
        !entry.isPinned && normalMinutes > 0 -> entry.timeStamp + normalMinutes * 60_000L
        else -> Long.MAX_VALUE
    }

    companion object {
        fun fromSettings(context: Context) = ClipboardRetention(
            SettingsManager.getClipboardRetentionTime(context),
            SettingsManager.getSensitiveClipboardRetentionTime(context)
        )
    }
}
