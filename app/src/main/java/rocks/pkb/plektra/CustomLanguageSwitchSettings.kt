package rocks.pkb.plektra

import android.content.Context
import org.json.JSONObject
import rocks.pkb.plektra.core.writeSettingsFileAtomically
import rocks.pkb.plektra.inputmethod.DirectBootStorage
import rocks.pkb.plektra.inputmethod.DirectBootKeyboardConfig.Companion.SOURCE_LOCK
import rocks.pkb.plektra.inputmethod.SwitchKey
import rocks.pkb.plektra.inputmethod.subtype.StyleId
import rocks.pkb.plektra.inputmethod.subtype.StylePair
import java.io.File
import java.util.UUID

internal data class LanguageSwitchConfig(
    val pair: StylePair = StylePair(), val key: SwitchKey? = null, val enabled: Boolean = false
)

internal object CustomLanguageSwitchSettings {
    private const val VERSION = 1
    private const val LOCAL_VERSION = 2
    private fun file(context: Context) = File(context.noBackupFilesDir, "language-switch-key.json")

    private fun StyleId.json() = JSONObject().put("tag", tag).put("layout", layout)
        .put("additional", additional).put("bundled", bundled).put("id", subtypeId)

    private fun JSONObject.style(name: String): StyleId? = if (!has(name)) null else getJSONObject(name).run {
        val tag = get("tag") as String
        val layout = get("layout") as String
        require(StyleId.tag(tag) == tag && layout.isNotBlank())
        StyleId(tag, layout, get("additional") as Boolean, get("bundled") as Boolean, get("id") as Int)
    }

    internal fun decode(raw: String): StylePair? = runCatching {
        val json = JSONObject(raw)
        require(json.get("version") == VERSION)
        val pair = StylePair(json.style("first"), json.style("second"))
        require(pair.first != null || pair.second != null)
        require(pair.first == null || pair.second == null || pair.complete)
        pair
    }.getOrNull()

    fun read(context: Context): LanguageSwitchConfig = synchronized(SOURCE_LOCK) {
        if (DirectBootStorage.isLocked(context)) return LanguageSwitchConfig()
        val prefs = SettingsManager.getPreferences(context)
        val pair = runCatching {
            prefs.getString(SettingsManager.KEY_LANGUAGE_SWITCH_PAIR, null)?.let(::decode)
        }.getOrNull() ?: StylePair()
        var confirmed = false
        val key = runCatching {
            val registration = prefs.getString(SettingsManager.KEY_LANGUAGE_SWITCH_REGISTRATION, null)
                ?: return@runCatching null
            val json = JSONObject(file(context).readText())
            require(json.get("registration") == registration)
            // A matching UUID in a v1 file cannot establish a local opt-in, even
            // before the startup migration or if it cannot write the replacement.
            require(json.get("version") == LOCAL_VERSION)
            confirmed = (json.opt("enabledFor") as? String)?.let(::decode) == pair
            SwitchKey(json.get("code") as Int, json.get("scan") as Int, json.get("source") as Int,
                json.getString("profile"), json.get("external") as Boolean, json.getString("fingerprint"))
                .takeIf { it.valid() }
        }.getOrNull()
        val enabled = confirmed && pair.complete && key != null && runCatching {
            prefs.getBoolean(SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED, false)
        }.getOrDefault(false)
        return LanguageSwitchConfig(pair, key, enabled)
    }

    // W11 reused the registration UUID across ON and OFF. A replayed ON snapshot
    // is indistinguishable from a normal update. Retire v1 only, keeping both styles.
    fun upgradeLocalBinding(context: Context): Unit = synchronized(SOURCE_LOCK) {
        if (DirectBootStorage.isLocked(context)) return
        val local = file(context)
        if (!local.isFile) return
        val binding = runCatching { JSONObject(local.readText()) }.getOrNull() ?: return
        if (binding.opt("version") != VERSION) return
        val prefs = SettingsManager.getPreferences(context)
        // Retry on the next startup if clearing the stale approval fails. No v1
        // key can pass read(), setPair() or setEnabled() while this is pending.
        if (prefs.edit().remove(SettingsManager.KEY_LANGUAGE_SWITCH_REGISTRATION)
                .putBoolean(SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED, false).commit()) {
            local.delete()
        }
    }

    // Last fallible step after publication. Do not leave a key that a stale system
    // preference copy with the old registration could later reactivate.
    internal fun retireRestoredBinding(context: Context) {
        check(Thread.holdsLock(SOURCE_LOCK))
        val local = file(context)
        check(!local.exists() || local.delete())
    }

    fun setPair(context: Context, pair: StylePair): Unit = synchronized(SOURCE_LOCK) {
        if (DirectBootStorage.isLocked(context) || (pair.first != null && pair.second != null && !pair.complete)) return
        val existing = read(context).key
        if (existing != null && !register(context, existing)) return
        val encoded = JSONObject().put("version", VERSION)
            .put("first", pair.first?.json()).put("second", pair.second?.json())
        SettingsManager.getPreferences(context).edit()
            .putString(SettingsManager.KEY_LANGUAGE_SWITCH_PAIR, encoded.toString().takeIf { pair != StylePair() })
            .putBoolean(SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED, false).apply()
    }

    fun setEnabled(context: Context, enabled: Boolean): Unit = synchronized(SOURCE_LOCK) {
        if (DirectBootStorage.isLocked(context)) return
        val config = read(context)
        if (enabled && (config.key == null || !config.pair.complete)) return
        if (config.key != null && writeBinding(context, config.key, enabled)) return
        if (!enabled) {
            // Fail closed even when the local file cannot be rewritten.
            SettingsManager.getPreferences(context).edit()
                .remove(SettingsManager.KEY_LANGUAGE_SWITCH_REGISTRATION)
                .putBoolean(SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED, false).apply()
        }
    }

    // A restored preference file cannot activate an unrelated local key. Replacing a key
    // changes the registration even when the same physical key is picked again.
    fun register(context: Context, key: SwitchKey?): Boolean = synchronized(SOURCE_LOCK) {
        writeBinding(context, key, false)
    }

    private fun writeBinding(context: Context, key: SwitchKey?, enabled: Boolean): Boolean = runCatching {
        if (DirectBootStorage.isLocked(context) || key?.valid() == false) return@runCatching false
        val registration = key?.let { UUID.randomUUID().toString() }
        if (key == null) {
            val local = file(context)
            if (local.exists() && !local.delete()) return@runCatching false
        } else {
            val json = JSONObject().put("version", LOCAL_VERSION).put("registration", registration)
                .put("code", key.code).put("scan", key.scan).put("source", key.source)
                .put("profile", key.profile).put("external", key.external).put("fingerprint", key.fingerprint)
            if (enabled) {
                val raw = SettingsManager.getPreferences(context).getString(SettingsManager.KEY_LANGUAGE_SWITCH_PAIR, null)
                json.put("enabledFor", requireNotNull(raw))
            }
            file(context).writeSettingsFileAtomically(json.toString())
        }
        SettingsManager.getPreferences(context).edit()
            .putString(SettingsManager.KEY_LANGUAGE_SWITCH_REGISTRATION, registration)
            .putBoolean(SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED, enabled).apply()
        true
    }.getOrDefault(false)
}
