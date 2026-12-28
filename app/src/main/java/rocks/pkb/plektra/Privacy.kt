package rocks.pkb.plektra

import android.app.KeyguardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.inputmethod.InputConnection
import rocks.pkb.plektra.inputmethod.DirectBootKeyboardConfig
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicLong

/** Never part of either backup contract. A portable preference alone grants no permission. */
internal object Privacy {
    const val LOCAL = "privacy_local"
    const val HISTORY = "clipboard_history_enabled"
    private const val LEGACY = "legacy_clipboard_defaults"
    private val revision = AtomicLong()
    val generation get() = revision.get()
    private val observers = CopyOnWriteArraySet<() -> Unit>()
    @Volatile var restoring = false
        private set

    fun local(context: Context) = context.getSharedPreferences(LOCAL, Context.MODE_PRIVATE)

    fun allowed(context: Context, key: String) =
        DirectBootKeyboardConfig.isUserUnlocked(context) && local(context).getBoolean(key, false)

    fun select(context: Context, key: String, enabled: Boolean) {
        local(context).edit().putBoolean(key, enabled).apply()
        revision.incrementAndGet()
    }

    // Detect a pre-existing DB before the first open. Never reinterpret legacy unbounded rows
    // as new 24-hour rows just because the old app did not materialize its defaults.
    fun legacyRetention(context: Context): Boolean {
        if (!DirectBootKeyboardConfig.isUserUnlocked(context)) return false
        val prefs = local(context)
        if (!prefs.contains(LEGACY)) {
            prefs.edit().putBoolean(LEGACY, context.getDatabasePath("plektra_clipboard.db").exists()).apply()
        }
        return prefs.getBoolean(LEGACY, false)
    }

    fun interactive(context: Context): Boolean =
        DirectBootKeyboardConfig.isUserUnlocked(context) &&
            context.getSystemService(PowerManager::class.java)?.isInteractive == true &&
            context.getSystemService(KeyguardManager::class.java)?.let { !it.isDeviceLocked && !it.isKeyguardLocked } == true

    fun observe(observer: () -> Unit) { observers.add(observer) }
    fun remove(observer: () -> Unit) { observers.remove(observer) }
    fun changed() {
        revision.incrementAndGet()
        val handler = Handler(Looper.getMainLooper())
        observers.forEach { observer ->
            if (Looper.myLooper() == handler.looper) observer()
            else handler.post { if (observer in observers) observer() }
        }
    }

    // Called inside the serialized keyboard source transaction, including rollback.
    fun <T> restoring(block: () -> T): T {
        restoring = true
        return try {
            changed()
            block()
        } finally {
            restoring = false
            changed()
        }
    }
}

/** A new object even when Android reuses the connection for a different field. */
internal class EditorSession(
    val connection: InputConnection,
    private val live: () -> Boolean,
    private val allowsHistory: () -> Boolean
) {
    var allowsInspection: () -> Boolean = { true }
    var composingStart = -1
    var composingEnd = -1
    @Volatile var suggestion: rocks.pkb.plektra.inputmethod.EditorRange? = null
    var beforePaste: () -> Unit = {}

    fun current() = active === this && live()
    fun canRecord() = current() && !Privacy.restoring && allowsHistory()

    companion object {
        @Volatile var active: EditorSession? = null
        fun commit(connection: InputConnection?, write: () -> Boolean, record: () -> Unit): Boolean {
            val session = active
            if (connection == null || (session != null && (session.connection !== connection || !session.current()))) return false
            val generation = Privacy.generation
            val permitted = session?.canRecord() == true
            if (!write()) return false
            if (permitted && generation == Privacy.generation && session?.canRecord() == true) record()
            return true
        }
    }
}
