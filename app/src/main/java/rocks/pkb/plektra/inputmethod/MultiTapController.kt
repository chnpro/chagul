package rocks.pkb.plektra.inputmethod

import android.os.SystemClock
import rocks.pkb.plektra.EditorSession
import rocks.pkb.plektra.Privacy

import android.os.Handler
import android.view.inputmethod.InputConnection
import rocks.pkb.plektra.data.layout.LayoutMapping
import rocks.pkb.plektra.data.layout.LayoutMappingRepository
import rocks.pkb.plektra.data.layout.isRealMultiTap

data class MultiTapState(
    var lastKeyCode: Int = -1,
    var tapIndex: Int = 0,
    var expiry: Long = 0L,
    var active: Boolean = false,
    var suppressLongPress: Boolean = false,
    var lastCommitLength: Int = 0,
    var useUppercase: Boolean = false,
    var replacedInWindow: Boolean = false,
    var lastCommitText: String = "",
    /** Another key's long press changed text since the last tap: verify before replacing. */
    var verifyBeforeReplace: Boolean = false
)

/**
 * Coordinates multi-tap cycles, including timeout scheduling and long-press suppression.
 */
class MultiTapController(
    private val handler: Handler,
    private val timeoutMs: Long
) {
    companion object {
        const val TIMEOUT_MS = 400L
    }

    val state = MultiTapState()
    private var expected: EditorRange? = null
    private var lastMapping: LayoutMapping? = null

    fun onSelection(start: Int, end: Int, composingStart: Int, composingEnd: Int) {
        if (expected?.sameSelection(start, end, composingStart, composingEnd) == false) finalizeCycle()
    }

    private val timeoutRunnable = Runnable {
        finalizeCycle()
    }

    fun resetForNewKey(keyCode: Int) {
        if (state.active && state.lastKeyCode != keyCode) {
            finalizeCycle()
        }
    }

    /** A long press can also move another key's anchor. Never guess the new position. */
    fun endCycleFor(longPressKeyCode: Int) {
        if (!state.active) return
        if (state.lastKeyCode == longPressKeyCode) finalizeCycle()
        else state.verifyBeforeReplace = true
    }

    fun isLongPressSuppressed(keyCode: Int): Boolean {
        return state.active && state.suppressLongPress && state.lastKeyCode == keyCode
    }

    data class TapResult(
        val handled: Boolean,
        val committedText: String?,
        val replacedInWindow: Boolean,
        val verified: Boolean = false
    )

    fun handleTap(
        keyCode: Int,
        mapping: LayoutMapping,
        useUppercase: Boolean,
        inputConnection: InputConnection
    ): TapResult {
        if (!mapping.isRealMultiTap) {
            finalizeCycle()
            return TapResult(handled = false, committedText = null, replacedInWindow = false)
        }

        val now = SystemClock.uptimeMillis()
        val session = EditorSession.active
        val policy = Privacy.generation
        fun current() = session === EditorSession.active && (session == null ||
            (session.current() && session.connection === inputConnection)) && policy == Privacy.generation && !Privacy.restoring
        val consumed = TapResult(true, null, false)
        val previous = expected
        val isSameKeyWithinWindow = state.active && state.lastKeyCode == keyCode &&
            lastMapping == mapping && now < state.expiry && previous != null &&
            previous.ownsTap(state.lastCommitText) && previous.matches(inputConnection)
        val nextTapIndex = if (isSameKeyWithinWindow) (state.tapIndex + 1) % mapping.taps.size else 0
        val activeUppercase = if (isSameKeyWithinWindow) state.useUppercase else useUppercase
        val text = LayoutMappingRepository.resolveText(mapping, activeUppercase, nextTapIndex)
            ?: return TapResult(false, null, false)
        val length = state.lastCommitLength
        finalizeCycle()
        if (!current()) return consumed
        val result = if (isSameKeyWithinWindow && previous != null) {
            previous.replace(inputConnection, previous.start - length, previous.start, text) ?: return consumed
        } else {
            val prior = EditorRange.read(inputConnection)
            if (!current()) return consumed
            val sent = try { inputConnection.commitText(text, 1) } catch (_: RuntimeException) { false }
            if (!sent || !current()) return consumed
            // A normal key still works in an unreadable editor. It grants no right to replace.
            val observed = if (prior != null && !prior.composing) EditorRange.read(inputConnection) else null
            if (observed == null || prior == null || observed.composing || observed.selected.isNotEmpty() ||
                observed.start != prior.start + text.length || observed.after != prior.after ||
                !observed.before.endsWith((prior.before + text).takeLast(64)) || !observed.before.endsWith(text)
            ) return TapResult(true, text, false)
            observed
        }
        if (!current()) return consumed
        expected = result
        lastMapping = mapping
        state.lastKeyCode = keyCode
        state.tapIndex = nextTapIndex
        state.expiry = now + timeoutMs
        state.active = true
        state.suppressLongPress = true
        state.lastCommitLength = text.length
        state.lastCommitText = text
        state.verifyBeforeReplace = false
        state.useUppercase = activeUppercase
        state.replacedInWindow = isSameKeyWithinWindow

        handler.removeCallbacks(timeoutRunnable)
        handler.postDelayed(timeoutRunnable, timeoutMs)
        return TapResult(true, text, isSameKeyWithinWindow, verified = true)
    }

    fun finalizeCycle() {
        expected = null
        lastMapping = null
        state.active = false
        state.suppressLongPress = false
        state.lastCommitLength = 0
        state.useUppercase = false
        state.lastCommitText = ""
        state.verifyBeforeReplace = false
        handler.removeCallbacks(timeoutRunnable)
    }

    fun cancelAll() = finalizeCycle()
}
