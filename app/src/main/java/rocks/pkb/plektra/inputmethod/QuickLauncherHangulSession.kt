package rocks.pkb.plektra.inputmethod

import android.view.KeyEvent
import rocks.pkb.plektra.core.hangul.HangulComposer
import rocks.pkb.plektra.core.hangul.HangulState

/** Only the live syllable belongs to this composer. The Activity owns all committed text. */
internal class QuickLauncherHangulSession {
    data class Edit(val start: Int, val end: Int, val text: String)

    // As in HangulEditorSession, only reopen syllables produced in this uninterrupted word.
    private val history = ArrayDeque<List<HangulState>>()
    private fun remember(steps: List<HangulState>) {
        if (history.size == 128) history.removeFirst()
        history.addLast(steps)
    }
    private val composer = HangulComposer(::remember)
    private val taps = HangulDoubleTapController()
    private class First(val before: List<HangulState>, val committed: String)
    private var first: First? = null
    // A double tap can turn a final into a new initial. Keep the first input until
    // the second press is released, in case it is canceled or becomes a hold.
    private var beforeSecond: List<HangulState>? = null
    private var previewPrefix = emptyList<HangulState>()
    private var end = 0
    private val span get() = previewPrefix.lastOrNull()?.text.orEmpty() + composer.state.text
    val active get() = composer.state.text.isNotEmpty()
    var lastInput: Any? = null
        private set

    fun finish() {
        history.clear()
        composer.reset()
        forgetPress()
        end = 0
    }

    private fun forgetPress(acceptPreview: Boolean = false) {
        if (acceptPreview && previewPrefix.isNotEmpty()) remember(previewPrefix)
        taps.reset()
        first = null
        beforeSecond = null
        previewPrefix = emptyList()
        lastInput = null
    }

    fun interruptPair() {
        taps.interrupt()
        first = null
    }

    fun checkSelection(text: String, start: Int, stop: Int) {
        if (active && (start != end || stop != end || end > text.length ||
                !text.regionMatches(end - span.length, span, 0, span.length))) finish()
    }

    private fun edit(start: Int, stop: Int, text: String): Edit {
        end = start + text.length
        return Edit(start, stop, text)
    }

    fun input(
        start: Int, stop: Int, event: KeyEvent, jamo: Char, alternate: Char?, interval: Long
    ): Edit {
        val previous = taps.take(event.keyCode, event, interval)
        val candidate = first?.takeIf { it === previous }
        // Rollover commits any pending preview prefix before changing the next syllable.
        forgetPress(acceptPreview = true)
        val left = start - composer.state.text.length
        lastInput = Any()
        if (candidate != null && alternate != null) {
            val replacement = composer.reinterpret(candidate.before, alternate)
            val prefix = replacement.prefix.lastOrNull()?.text.orEmpty()
            if (candidate.committed.isEmpty() || candidate.committed == prefix) {
                beforeSecond = composer.snapshot()
                if (candidate.committed.isEmpty()) previewPrefix = replacement.prefix
                composer.restore(replacement.active)
                taps.start(event.keyCode, event, candidate, second = true)
                return edit(left, stop, span)
            }
        }
        val before = if (alternate != null) composer.snapshot() else null
        val old = composer.state.text
        val result = composer.input(jamo)
        // A moved final already changed the preceding syllable outside the live range.
        if (result.committedText.isNotEmpty() && result.committedText != old) lastInput = null
        if (before != null) {
            val token = First(before, result.committedText)
            first = token
            taps.start(event.keyCode, event, token, second = false)
        }
        return edit(left, stop, result.committedText + result.composingText)
    }

    fun release(event: KeyEvent, holdMs: Long): Edit? {
        when (taps.onUp(event.keyCode, event, holdMs)) {
            HangulDoubleTapController.Release.CANCEL -> {
                val saved = beforeSecond ?: return null
                val left = end - span.length
                forgetPress()
                composer.restore(saved)
                return edit(left, end, span)
            }
            HangulDoubleTapController.Release.COMPLETE -> forgetPress(acceptPreview = true)
            else -> Unit
        }
        return null
    }

    fun hold(token: Any, replacement: String): Edit? {
        if (lastInput !== token || !active) return null
        val left = end - span.length
        val saved = beforeSecond
        forgetPress()
        if (saved != null) composer.restore(saved) else composer.backspace()
        val letter = replacement.singleOrNull()
        if (letter != null && letter in 'ㄱ'..'ㅣ') {
            val result = composer.input(letter)
            return edit(left, end, result.committedText + result.composingText)
        }
        history.clear()
        return edit(left, end, composer.commit().committedText + replacement)
    }

    fun backspace(query: String): Edit {
        forgetPress(acceptPreview = true)
        val left = end - composer.state.text.length
        val result = composer.backspace()
        if (result.composingText.isEmpty() && history.isNotEmpty()) {
            val previous = history.removeLast()
            if (left > 0 && previous.last().text == query[left - 1].toString()) composer.restore(previous)
            else history.clear()
        }
        return edit(left, end, result.composingText)
    }
}
