package rocks.pkb.plektra.inputmethod

import android.view.KeyEvent

/** IME-thread state for one physical pair. The editor independently verifies the opaque token. */
internal class HangulDoubleTapController {
    enum class Release { NONE, STALE, COMPLETE, CANCEL }

    private class Press(val code: Int, event: KeyEvent, val token: Any, val second: Boolean) {
        val device = event.deviceId
        val scan = event.scanCode
        val downTime = event.downTime
        val time = event.eventTime
        var releasedAt = 0L

        fun sameKey(key: Int, event: KeyEvent) =
            key == code && event.deviceId == device && event.scanCode == scan
    }

    private var press: Press? = null
    val tracking get() = press != null

    fun reset() {
        press = null
    }

    // A boundary breaks a pair, but a two-character preview still needs its own key-up.
    fun interrupt() {
        if (press?.second != true) reset()
    }

    /** A detached keyboard cannot deliver the matching up for an outstanding preview. */
    fun onDeviceRemoved(deviceId: Int): Release {
        val cancel = press?.let { it.second && it.device == deviceId } == true
        if (cancel) reset() else interrupt()
        return if (cancel) Release.CANCEL else Release.NONE
    }

    /** Take at the first accepted down, before any shortcut can return early. */
    fun take(key: Int, event: KeyEvent?, interval: Long): Any? {
        val first = press ?: return null
        if (first.second) return null
        reset()
        if (event == null || !first.sameKey(key, event) || !validDown(event)) return null
        if (first.releasedAt < first.time || first.releasedAt > event.downTime ||
            event.downTime <= first.downTime || event.eventTime - first.time !in 1L..interval
        ) return null
        return first.token
    }

    fun start(key: Int, event: KeyEvent, token: Any, second: Boolean) {
        press = if (validDown(event)) Press(key, event, token, second) else null
    }

    fun onUp(key: Int, event: KeyEvent?, holdMs: Long, duplicate: Boolean = false): Release {
        val current = press ?: return Release.NONE
        if (current.code != key) return Release.NONE
        if (event == null || event.action != KeyEvent.ACTION_UP || !current.sameKey(key, event) ||
            (!duplicate && event.downTime != current.downTime) || current.releasedAt != 0L
        ) return Release.STALE
        val cancelled = event.isCanceled || event.eventTime < current.time
        if (current.second) {
            reset()
            return if (cancelled) Release.CANCEL else Release.COMPLETE
        }
        if (cancelled || duplicate || event.isLongPress || event.repeatCount != 0 ||
            event.eventTime - current.time >= holdMs
        ) reset() else current.releasedAt = event.eventTime
        return Release.NONE
    }

    private fun validDown(event: KeyEvent) = event.action == KeyEvent.ACTION_DOWN &&
        event.repeatCount == 0 && !event.isCanceled && !event.isLongPress &&
        event.downTime > 0 && event.eventTime >= event.downTime
}
