package rocks.pkb.plektra.inputmethod

import android.os.Build
import android.text.Editable
import android.text.Selection
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import rocks.pkb.plektra.core.hangul.HangulComposer
import rocks.pkb.plektra.core.hangul.HangulResult
import rocks.pkb.plektra.core.hangul.HangulState

/** One active syllable, plus a temporary prefix during a physical double tap. */
internal class HangulEditorSession(private val onSpanCleared: () -> Unit = {}) {
    // Bound both retained keystrokes and the editor read on crossing a syllable boundary.
    private val wordHistory = ArrayDeque<List<HangulState>>()
    private fun rememberPrefix(steps: List<HangulState>) {
        if (wordHistory.size == MAX_PREFIX_SYLLABLES) wordHistory.removeFirst()
        wordHistory.addLast(steps)
    }
    private val composer = HangulComposer(::rememberPrefix)

    private class FirstTap(val token: Any, val before: List<HangulState>, val committed: String)

    // A shifted jamo can create a new syllable (압 -> 아ㅃ). Until release, keep both
    // characters in our own span so a hold never needs to erase committed editor text.
    private class DoubleTap(val first: List<HangulState>, val prefix: List<HangulState>) {
        val prefixText = prefix.lastOrNull()?.text.orEmpty()
    }

    private var firstTap: FirstTap? = null
    private var doubleTap: DoubleTap? = null
    private val spanText get() = doubleTap?.let { it.prefixText + composer.state.text } ?: composer.state.text
    private var releasedPreviewStart = -1
    private var unconfirmedRemoteRange = false

    enum class TapResult { NOT_APPLICABLE, APPLIED, EDIT_FAILED }

    private companion object {
        const val MAX_PREFIX_SYLLABLES = 128
    }

    private var owner: InputConnection? = null
    private var unavailable = false
    private var start = 0
    private var spanReported = false
    private var editing = false
    private val end get() = start + spanText.length
    val active get() = composer.state.text.isNotEmpty()

    // A held key may replace only its own last step, even if a later step looks identical.
    var lastInput: Any? = null
        private set

    // Report only accepted, visible changes. The observer never drives composition or undo.
    var onSuffixEdit: ((InputConnection, Int, String, String) -> Unit)? = null

    fun canFinishForSnippet(connection: InputConnection): Boolean =
        !unavailable && !editing && !unconfirmedRemoteRange && doubleTap == null &&
            (!active || (connection === owner && ownsSpan(readCursor(connection))))

    fun reset() {
        clearSpan()
        owner = null
        unavailable = false
    }

    fun startInput(connection: InputConnection?, restarting: Boolean) {
        // A restart can replace the InputConnection wrapper while retaining the same editable
        // and composing span. Never send old text or an edit to a different field.
        if (restarting && active && connection != null && connection !== owner) {
            clearSpan()
            safely { connection.finishComposingText() }
        } else {
            finish(connection)
        }
        reset()
    }

    private fun clearSpan() {
        onSpanCleared()
        firstTap = null
        doubleTap = null
        releasedPreviewStart = -1
        unconfirmedRemoteRange = false
        wordHistory.clear()
        composer.reset()
        lastInput = null
        spanReported = false
    }

    fun finish(connection: InputConnection?) {
        finishBeforeCommand(connection)
    }

    fun finishBeforeCommand(connection: InputConnection?): Boolean {
        if (owner !== connection) {
            val safe = !active
            reset()
            return safe
        }
        if (!active) return true
        if (connection == null) return false
        // The syllable is visible already. Never reinsert the engine buffer.
        clearSpan()
        val finished = safely { connection.finishComposingText() }
        if (!finished) unavailable = true
        return finished
    }

    /** False means no edit was attempted and the original input path can handle the key. */
    fun input(connection: InputConnection, jamo: Char, tapToken: Any? = null): Boolean {
        firstTap = null
        // Rollover: a different key can arrive before the second key's release.
        releaseDoubleTap(connection)
        if (jamo !in 'ㄱ'..'ㅣ') {
            finish(connection)
            return false
        }
        if (connection !== owner) {
            reset()
            owner = connection
        }
        if (unavailable) return false
        val cursor = readCursor(connection)
        if (active && !ownsSpan(cursor)) finish(connection)
        if (cursor == null) {
            unavailable = true
            return false
        }
        if (unavailable) return false
        if (!active) start = cursor.left

        val previous = composer.state.text
        val before = if (tapToken != null) composer.snapshot() else null
        val result = composer.input(jamo)
        if (!result.consumed) return false
        if (tapToken != null && before != null) firstTap = FirstTap(tapToken, before, result.committedText)
        // Moving a final rewrote the prefix. Reversing that edit would reach outside our span.
        lastInput = if (result.committedText.isEmpty() || result.committedText == previous) Any() else null
        apply(connection, result, previous)
        return true
    }

    fun backspace(connection: InputConnection): Boolean {
        firstTap = null
        releaseDoubleTap(connection)
        val crossing = composer.hasSingleStep && wordHistory.isNotEmpty()
        if (!validate(connection, checkPrevious = crossing)) return false
        lastInput = null
        val previous = composer.state.text
        val result = composer.backspace()
        if (!result.consumed) return false
        if (result.composingText.isEmpty() && wordHistory.isNotEmpty()) {
            // Recording editors publish both edits only at endBatchEdit. Keep them together
            // so the editor never has to report an intermediate, span-less selection.
            val removedAt = start
            val accepted = write(connection) {
                connection.beginBatchEdit()
                val requested = try {
                    if (!connection.commitText("", 1)) return@write false
                    safely { connection.setComposingRegion(start - 1, start) }
                } finally {
                    connection.endBatchEdit()
                }
                verifyReopen(connection, requested)
                true // The deletion was already sent, even if the region was rejected.
            }
            if (accepted) onSuffixEdit?.invoke(connection, removedAt, previous, "")
        } else {
            apply(connection, result, previous)
        }
        return true
    }

    private fun verifyReopen(connection: InputConnection, requested: Boolean) {
        if (owner !== connection || wordHistory.isEmpty()) return
        // A successful IPC only acknowledges the request. Check the published caret and
        // the whole retained prefix before allowing another edit. Never retry a deletion.
        val cursor = if (requested) readCursor(connection, wordHistory.size) else null
        if (cursor == null || !cursor.collapsed || cursor.left != start ||
            cursor.before.length != wordHistory.size ||
            wordHistory.indices.any { cursor.before[it] != wordHistory[it].last().text.single() }
        ) {
            clearSpan()
            if (!safely { connection.finishComposingText() }) unavailable = true
            return
        }
        start--
        composer.restore(wordHistory.removeLast())
        // Preserve spanReported so a later missing range still ends ownership.
        if (!ownsLocalSpan()) finish(connection)
    }

    /** On a rejected precondition the caller can still process the second key normally. */
    fun doubleTap(connection: InputConnection, token: Any, shifted: Char): TapResult {
        val first = firstTap?.takeIf { it.token === token } ?: return TapResult.NOT_APPLICABLE
        firstTap = null
        if (connection !== owner || !active || unavailable || editing) return TapResult.NOT_APPLICABLE
        val preview = composer.reinterpret(first.before, shifted)
        val committed = first.committed
        // A vowel may already have moved a final. Only the new syllable may be
        // changed, and only when replay produces exactly the same published prefix.
        if (committed.isNotEmpty() && preview.prefix.lastOrNull()?.text != committed) {
            return TapResult.NOT_APPLICABLE
        }
        val previous = composer.state.text
        val cursor = readCursor(connection, committed.length + previous.length)
        if (!ownsSpan(cursor) || cursor?.before != committed + previous) {
            finish(connection)
            return TapResult.NOT_APPLICABLE
        }
        doubleTap = DoubleTap(composer.snapshot(), if (committed.isEmpty()) preview.prefix else emptyList())
        composer.restore(preview.active)
        lastInput = Any()
        return if (apply(connection, HangulResult("", spanText, true), previous)) {
            TapResult.APPLIED
        } else TapResult.EDIT_FAILED
    }

    /** Publish a new prefix only once the second tap can no longer become a hold. */
    fun releaseDoubleTap(connection: InputConnection, cancelled: Boolean = false) {
        val tap = doubleTap ?: return
        lastInput = null
        if (!cancelled && tap.prefix.isEmpty()) {
            doubleTap = null
            return
        }
        if (!validate(connection)) return
        val previous = spanText
        doubleTap = null
        if (cancelled) {
            composer.restore(tap.first)
        } else {
            releasedPreviewStart = start
            rememberPrefix(tap.prefix)
        }
        val prefix = if (cancelled) "" else tap.prefixText
        apply(connection, HangulResult(prefix, composer.state.text, true), previous)
    }

    /** Reinterpret a held jamo without deleting an entire syllable via deleteSurroundingText. */
    fun replaceLast(
        connection: InputConnection,
        token: Any,
        replacement: String,
        commitSymbol: () -> Boolean
    ): Boolean {
        if (lastInput !== token || !validate(connection)) return false
        lastInput = null
        firstTap = null
        val previous = spanText
        val tap = doubleTap
        doubleTap = null
        // A hold owns only the second physical press. The first is still a full input.
        if (tap != null) composer.restore(tap.first) else composer.backspace()
        val jamo = replacement.singleOrNull()
        if (jamo != null && jamo in 'ㄱ'..'ㅣ') {
            return apply(connection, composer.input(jamo), previous)
        }
        // Restore the part of the syllable preceding this key before normal symbol handling.
        val restored = composer.state.text
        clearSpan()
        if (!write(connection) { connection.commitText(restored, 1) }) return false
        return safely(commitSymbol)
    }

    private fun apply(connection: InputConnection, result: HangulResult, previous: String): Boolean {
        val prefix = result.committedText
        val composing = result.composingText
        val replacedAt = start
        start += prefix.length
        if (composing.isEmpty()) clearSpan()
        val accepted = write(connection) {
            when {
                composing.isEmpty() -> connection.commitText(prefix, 1)
                prefix.isEmpty() -> attemptWrite(connection, previous, previous.isNotEmpty(), { composing }) {
                    connection.setComposingText(composing, 1)
                }
                else -> {
                    connection.beginBatchEdit()
                    try {
                        // If commitText fails before replacing the old span, the entire
                        // result is missing. Once it succeeds only the suffix may be missing.
                        val committed = attemptWrite(connection, previous, true, { prefix + composing }) {
                            connection.commitText(prefix, 1)
                        }
                        committed && attemptWrite(connection, prefix, false, { composing }) {
                            connection.setComposingText(composing, 1)
                        }
                    } finally {
                        connection.endBatchEdit()
                    }
                }
            }
        }
        if (accepted) onSuffixEdit?.invoke(connection, replacedAt, previous, prefix + composing)
        return accepted
    }

    /**
     * Only a synchronous local Editable can prove that the original text, selection and
     * span survived a rejected write. Remote reads can be stale, so never retry over IPC.
     * A fallback is a plain commit and still terminates composition until the next session.
     */
    private inline fun attemptWrite(
        connection: InputConnection,
        expected: String,
        hasSpan: Boolean,
        missingText: () -> String,
        edit: () -> Boolean
    ): Boolean {
        val local = connection as? BaseInputConnection ?: return edit()
        val buffer = local.editable ?: return edit()
        val length = buffer.length
        val caret = Selection.getSelectionEnd(buffer)
        val recoverable = buffer.matches(caret, expected, hasSpan)
        if (safely(edit)) return true
        if (recoverable && owner === connection && local.editable === buffer &&
            buffer.length == length && buffer.matches(caret, expected, hasSpan)) {
            connection.commitText(missingText(), 1)
        }
        return false
    }

    private inline fun write(connection: InputConnection, edit: () -> Boolean): Boolean {
        editing = true
        val accepted = try {
            safely(edit)
        } finally {
            editing = false
        }
        if (!accepted) {
            // Even a recovered write ends composition for this session.
            clearSpan()
            unavailable = true
            safely { connection.finishComposingText() }
        }
        return accepted
    }

    private inline fun safely(edit: () -> Boolean): Boolean = try {
        edit()
    } catch (_: RuntimeException) {
        false
    }

    fun onUpdateSelection(
        connection: InputConnection?,
        newStart: Int,
        newEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        if (editing || !active) return
        if (connection == null || owner !== connection) {
            reset()
            return
        }
        if (newStart == end && newEnd == end) {
            if (candidatesStart == start && candidatesEnd == end) {
                releasedPreviewStart = -1
                unconfirmedRemoteRange = false
                spanReported = true
                return
            }
            // The preview and its published suffix have the same caret. An old report
            // can arrive between release and the new range. A local span is verifiable
            // immediately. Over IPC, require the new report before any further edit.
            if (candidatesStart >= 0 && candidatesStart == releasedPreviewStart &&
                candidatesStart + 1 == start && candidatesEnd == end
            ) {
                releasedPreviewStart = -1
                if (connection is BaseInputConnection) validate(connection) else unconfirmedRemoteRange = true
                return
            }
            // Some editors never supply candidate positions. A previously reported range
            // disappearing at the current caret, however, ends ownership of that range.
            if (candidatesStart < 0 && candidatesEnd < 0) {
                // An unchanged caret provides no new information in a range-less editor.
                // Every subsequent write still validates the live text and position.
                if (spanReported) finish(connection)
                return
            }
            if (candidatesStart >= 0 && candidatesEnd == end) {
                finish(connection)
                return
            }
        }
        // Reports may be delayed or coalesced. Compare with the live editor before abandoning
        // the newer syllable. The next edit also validates the text when no callback arrived.
        validate(connection)
    }

    private fun validate(connection: InputConnection, checkPrevious: Boolean = false): Boolean {
        if (connection !== owner) reset()
        if (!active) return false
        // Verify the target of a possible region request before changing the document.
        // Both the current and preceding Hangul units occupy one UTF-16 code unit each.
        val cursor = readCursor(connection, spanText.length + if (checkPrevious) 1 else 0)
        if (cursor == null || !ownsSpan(cursor)) {
            finish(connection)
            return false
        }
        if (checkPrevious && (start < 1 || cursor.before.length != 2 ||
                cursor.before.first() != wordHistory.last().last().text.single())) {
            wordHistory.clear()
        }
        return true
    }

    private class Cursor(val left: Int, val collapsed: Boolean, val before: String)

    private fun Editable.matches(caret: Int, expected: String, composing: Boolean): Boolean {
        val left = caret - expected.length
        return left >= 0 && Selection.getSelectionStart(this) == caret && Selection.getSelectionEnd(this) == caret &&
            BaseInputConnection.getComposingSpanStart(this) == (if (composing) left else -1) &&
            BaseInputConnection.getComposingSpanEnd(this) == (if (composing) caret else -1) &&
            subSequence(left, caret).toString() == expected
    }

    private fun ownsSpan(cursor: Cursor?): Boolean {
        if (unconfirmedRemoteRange) return false
        if (cursor == null || !cursor.collapsed || cursor.left != end || !cursor.before.endsWith(spanText)) {
            return false
        }
        return ownsLocalSpan()
    }

    private fun ownsLocalSpan(): Boolean {
        // Local editors expose the real span, including when setComposingText silently
        // committed instead. Remote snapshots may omit spans even with GET_TEXT_WITH_STYLES.
        val local = owner as? BaseInputConnection ?: return true
        return safely {
            val buffer = local.editable ?: return@safely false
            buffer.matches(Selection.getSelectionEnd(buffer), spanText, composing = true)
        }
    }

    private fun readCursor(connection: InputConnection, length: Int = spanText.length): Cursor? {
        // Prefer a bounded, single snapshot with absolute positions. No editor text is retained.
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val surrounding = try {
                    connection.getSurroundingText(length, 0, 0)
                } catch (_: UnsupportedOperationException) {
                    null
                }
                if (surrounding != null && surrounding.offset >= 0) {
                    return cursor(surrounding.text, surrounding.offset, surrounding.selectionStart,
                        surrounding.selectionEnd, length)
                }
            }
            val request = ExtractedTextRequest().apply { hintMaxChars = maxOf(32, length) }
            val extracted = connection.getExtractedText(request, 0) ?: return null
            cursor(extracted.text ?: return null, extracted.startOffset, extracted.selectionStart,
                extracted.selectionEnd, length)
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun cursor(text: CharSequence, offset: Int, a: Int, b: Int, length: Int): Cursor? {
        val left = minOf(a, b)
        if (offset < 0 || left < 0 || maxOf(a, b) > text.length) return null
        val before = text.subSequence((left - length).coerceAtLeast(0), left).toString()
        return Cursor(offset + left, a == b, before)
    }
}
