package rocks.pkb.plektra

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.work.WorkManager
import rocks.pkb.plektra.inputmethod.DirectBootStorage

/** Best-effort removal of one periodic job for a feature disabled in this build. */
internal class DisabledWorkCleanup(
    private val name: String,
    private val clearNotifications: (Context) -> Unit = {}
) {
    private val handler by lazy { Handler(Looper.getMainLooper()) }

    fun run(context: Context) {
        val app = context.applicationContext
        if (DirectBootStorage.runAfterUnlock(app) { run(app) }) return
        clearNotifications(app)
        handler.removeCallbacksAndMessages(this)
        if (cancelIfReady(app)) return

        // A Direct Boot IME may start this process without the AndroidX Startup provider.
        // Unlocking storage doesn't imply provider readiness. Recheck once, then leave
        // cleanup to the next normal launch. Both workers also gate execution themselves.
        handler.postDelayed({
            if (!cancelIfReady(app)) {
                Log.i("DisabledWorkCleanup", "WorkManager unavailable, deferring cleanup of $name")
            }
        }, this, 1_000L)
    }

    private fun cancelIfReady(app: Context): Boolean {
        if (!WorkManager.isInitialized()) return false
        WorkManager.getInstance(app).cancelUniqueWork(name)
        return true
    }
}
