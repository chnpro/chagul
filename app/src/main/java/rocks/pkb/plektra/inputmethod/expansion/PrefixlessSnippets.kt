package rocks.pkb.plektra.inputmethod.expansion

import android.os.Build
import android.text.InputType
import android.text.Selection
import android.view.KeyEvent
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import rocks.pkb.plektra.core.InputContextState

internal fun InputContextState.permitsPrefixlessSnippets(): Boolean =
    isReallyEditable && inputClass == InputType.TYPE_CLASS_TEXT && !shouldDisableSmartFeatures &&
        !noPersonalizedLearning && !isInternalSearch && inputVariation != InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS

/**
 * Evidence of direct input is separate from both the Hangul undo stack and the suggestion
 * tracker. Only accepted key edits can build it. Reading the document can disprove ownership,
 * never confer it. All offsets are absolute UTF-16 positions.
 */
internal class PrefixlessSnippets(
    private val current: () -> InputConnection?,
    private val rules: () -> Map<String, Rule>,
    private val expand: (String) -> String
) {
    class Rule(val template: String, val addSpace: Boolean = true)

    enum class Result { MISS, SPACE_ONLY, FORWARD_SPACE, PENDING, REPLACED, UNCERTAIN }

    // Retained only for the current direct word. A right-hand word cannot be
    // distinguished from a continuation by looking at the Space event alone.
    private class Insertion(val start: Int, val left: Char?, val right: String)
    private class Word(
        val owner: InputConnection, val start: Int, val text: String,
        val insertion: Insertion? = null, val deleted: Boolean = false
    ) {
        val end get() = start + text.length
    }

    private class SpaceId(event: KeyEvent) {
        private val device = event.deviceId
        private val scan = event.scanCode
        private val time = event.downTime
        var released = false
        fun matches(event: KeyEvent) = event.keyCode == KeyEvent.KEYCODE_SPACE &&
            event.deviceId == device && event.scanCode == scan && event.downTime == time
    }

    // Keep only physical identities across cancellation, release and editor changes.
    // Never retain an old connection or its text to reject a redelivered edge.
    private val consumed = ArrayDeque<SpaceId>()
    fun rememberSpace(event: KeyEvent) {
        if (consumed.size == 8) consumed.removeFirst()
        consumed.addLast(SpaceId(event))
    }

    fun duplicateSpace(event: KeyEvent): Boolean {
        if (event.repeatCount != 0 ||
            event.flags and (KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_FALLBACK) != 0
        ) return false
        val seen = consumed.firstOrNull { it.matches(event) } ?: return false
        if (event.action == KeyEvent.ACTION_DOWN || seen.released) return true
        if (event.action == KeyEvent.ACTION_UP) seen.released = true
        return false
    }

    private class Press(val word: Word, val id: SpaceId, val rule: Rule)

    private var word: Word? = null
    private var press: Press? = null
    private var generation = 0L
    private var editing = false
    private var reportedCaret = -1
    private var composingOrigin: Insertion? = null

    fun clear() {
        generation++
        composingOrigin = null
        word = null
        press = null
    }

    fun verifyContinuation(owner: InputConnection?) {
        val old = word ?: return
        if (owner == null || owner !== old.owner || snapshot(owner)?.matches(old) != true) clear()
    }

    fun onSelectionChanged(start: Int, end: Int) {
        reportedCaret = if (start == end) start else -1
        if (editing) return
        val expected = word?.end ?: press?.let { it.word.end + 1 } ?: return
        if (start != end || start != expected) {
            // Delayed notifications can refer to an earlier keystroke. Trust only a live caret.
            val owner = word?.owner ?: press?.word?.owner ?: return
            val live = if (start == end && owner === current()) snapshot(owner) else null
            if (live == null || live.start != expected || live.end != expected) clear()
        }
    }

    private fun insertionAt(before: Snapshot?): Insertion? {
        if (before == null || before.composing || before.start != before.end ||
            before.start != reportedCaret || !before.atBoundary(before.start, before.left) ||
            before.right?.let { it.isLetterOrDigit() || it == '_' } != true
        ) return null
        return Insertion(before.start, before.left, before.after)
    }

    // The Hangul suffix callback runs after the first composing edit. Take
    // evidence before that edit, and discard it even if the composer declines.
    fun beginComposition(owner: InputConnection, input: () -> Boolean): Boolean {
        if (word != null) return input()
        val epoch = generation
        val before = snapshot(owner)
        if (owner !== current() || epoch != generation) return false
        composingOrigin = insertionAt(before)
        return try { input() } finally { composingOrigin = null }
    }

    /** Only called by the normal key commit sites, never by paste, predictions or speech. */
    fun type(owner: InputConnection, text: String, commit: () -> Boolean): Boolean {
        interruptPress()
        if (owner !== current()) {
            clear()
            return false
        }
        if (!TextExpansionEngine.isValidSnippetShortcut(text)) {
            clear()
            return commit()
        }
        val epoch = generation
        val previous = word?.takeIf { it.owner === owner }
        val before = if (previous == null || previous.deleted) snapshot(owner) else null
        val start = when {
            previous != null && !previous.deleted -> previous.end
            before == null || before.composing || before.start != before.end -> null
            previous != null && !before.matches(previous) -> null
            else -> before.end
        }
        if (owner !== current() || epoch != generation) return false
        val origin = if (previous == null) insertionAt(before) else null
        editing = true
        val accepted = try { commit() } finally { editing = false }
        if (accepted && start != null && owner === current() && epoch == generation) {
            record(owner, start, "", text, origin)
        } else clear()
        return accepted
    }

    /** The composer's accepted replacement of its own suffix, including a moved final or W08. */
    fun changed(owner: InputConnection, start: Int, previous: String, inserted: String) =
        record(owner, start, previous, inserted, composingOrigin)

    private fun record(owner: InputConnection, start: Int, previous: String, inserted: String, origin: Insertion?) {
        interruptPress()
        val old = word
        val prefix = when {
            old != null && old.owner === owner && old.end == start + previous.length &&
                old.text.endsWith(previous) -> old.text.dropLast(previous.length)
            previous.isEmpty() -> ""
            else -> return clear()
        }
        val next = prefix + inserted
        word = if (start >= prefix.length && TextExpansionEngine.isValidSnippetShortcut(next)) {
            val base = start - prefix.length
            val insertion = if (old == null) {
                origin?.takeIf { it.start == base }
            } else {
                old.insertion?.takeIf { old.owner === owner && old.start == base && old.end == start + previous.length }
            }
            Word(owner, base, next, insertion, inserted.isEmpty() || next.length < (old?.text?.length ?: 0))
        } else null
    }

    // A forwarded DEL is just a prediction. It must be confirmed before another direct
    // character can continue the word, and never authorizes expansion by itself.
    fun markDeleted() {
        val old = word ?: return
        word = Word(old.owner, old.start, old.text, old.insertion, deleted = true)
    }

    fun delete(owner: InputConnection?) {
        val old = word ?: return
        if (old.owner !== owner || old.text.length <= 1) return clear()
        word = Word(old.owner, old.start, old.text.dropLast(1), old.insertion, deleted = true)
    }

    /**
     * Touch dispatches only completed taps. Hardware cannot distinguish a normal Space
     * from a hold/cancellation on DOWN. Publish the user's space immediately, then on a
     * matching UP include that space in the verified range. No timer, replay or second space.
     */
    fun space(owner: InputConnection, down: KeyEvent? = null, settled: Boolean = true): Result {
        val candidate = word
        clear()
        if (owner !== current()) return Result.MISS
        val entries = rules()
        if (entries.isEmpty()) return Result.MISS
        val epochBeforeRead = generation
        val live = snapshot(owner)
        if (owner !== current() || epochBeforeRead != generation) return Result.UNCERTAIN
        val expected = candidate?.text?.let(TextExpansionEngine::snippetKey)
        // An offset-free read can veto correction, but can never authorize a range edit.
        val token = live?.token() ?: try {
            owner.getTextBeforeCursor(WINDOW, 0)?.toString()?.let(::tokenBeforeCursor)
        } catch (_: RuntimeException) { null }
        if (live == null && (owner !== current() || epochBeforeRead != generation)) return Result.UNCERTAIN
        val visible = token?.let(TextExpansionEngine::snippetKey)
        val match = visible?.let(entries::get) ?: run {
            // A complete longer token (for example myaddr) is a miss. A stale or
            // unavailable view of a directly typed exact key must not reach autocorrect.
            return if (candidate != null && expected != null && expected in entries &&
                (live == null || live.end != candidate.end || !live.before.endsWith(candidate.text))
            ) Result.SPACE_ONLY else Result.MISS
        }
        if (live == null || live.composing || live.start != live.end) return Result.FORWARD_SPACE
        if (!settled || candidate == null || candidate.deleted || candidate.owner !== owner ||
            expected != visible || !live.matches(candidate) ||
            "{clipboard}" in match.template || match.template.isBlank()
        ) return Result.SPACE_ONLY
        if (down == null) return replace(candidate, live, match)

        val epoch = generation
        val accepted = tryEdit { owner === current() && owner.commitText(" ", 1) }
        if (!accepted || generation != epoch || owner !== current()) return Result.UNCERTAIN
        press = Press(candidate, SpaceId(down), match)
        return Result.PENDING
    }

    fun interruptPress() { press = null }

    fun pending(event: KeyEvent): Boolean = press?.id?.matches(event) == true

    fun release(event: KeyEvent, holdMs: Long): Result {
        val pending = press?.takeIf { it.id.matches(event) } ?: return Result.MISS
        clear()
        val candidate = pending.word
        val epoch = generation
        if (event.action != KeyEvent.ACTION_UP || event.isCanceled || event.isLongPress ||
            event.flags and (KeyEvent.FLAG_CANCELED_LONG_PRESS or KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_FALLBACK) != 0 ||
            event.repeatCount != 0 || event.eventTime - event.downTime !in 0L until holdMs ||
            candidate.owner !== current() || epoch != generation
        ) return Result.SPACE_ONLY
        val key = TextExpansionEngine.snippetKey(candidate.text) ?: return Result.SPACE_ONLY
        val match = rules()[key] ?: return Result.SPACE_ONLY
        if (match.template != pending.rule.template || match.addSpace != pending.rule.addSpace ||
            "{clipboard}" in match.template || match.template.isBlank()
        ) return Result.SPACE_ONLY
        val target = Word(candidate.owner, candidate.start, candidate.text + " ", candidate.insertion)
        val live = snapshot(target.owner) ?: return Result.SPACE_ONLY
        if (epoch != generation || !live.matches(target)) return Result.SPACE_ONLY
        return replace(target, live, match)
    }

    private fun replace(target: Word, live: Snapshot, rule: Rule): Result {
        val owner = target.owner
        val epoch = generation
        // Hardware already includes the trigger space in target. Touch has none.
        // The option affects only the output, never the verified source range.
        val replacement = expand(rule.template)
        val output = if (rule.addSpace) replacement + " " else replacement
        fun valid() = owner === current() && epoch == generation
        if (!valid()) return Result.UNCERTAIN
        editing = true
        try {
            // Prefer a single commit over an observable composing region. Never infer
            // composing ownership from an IPC acknowledgement or from plain text.
            val local = (owner as? BaseInputConnection)?.editable
            val published = if (local == null && Build.VERSION.SDK_INT >= 33) owner.takeSnapshot() else null
            val accepted = if (local != null || published != null) {
                if (published != null && (published.compositionStart != -1 ||
                        published.selectionStart != target.end || published.selectionEnd != target.end)
                ) return Result.UNCERTAIN
                // Committing requires both neighbours to be unchanged. If a neighbour
                // changed we must still close our own span, or the next key could erase it.
                fun ownsRegion(forCommit: Boolean): Boolean {
                    if (local != null) {
                        return (owner as BaseInputConnection).editable === local &&
                            BaseInputConnection.getComposingSpanStart(local) == target.start &&
                            BaseInputConnection.getComposingSpanEnd(local) == target.end &&
                            Selection.getSelectionStart(local) == target.end &&
                            Selection.getSelectionEnd(local) == target.end &&
                            target.end <= local.length &&
                            local.subSequence(target.start, target.end).toString() == target.text &&
                            (!forCommit || local.getOrNull(target.start - 1) == live.leftOf(target) &&
                                local.subSequence(target.end, minOf(local.length, target.end + WINDOW)).toString() == live.after)
                    }
                    if (Build.VERSION.SDK_INT < 33) return false
                    val state = owner.takeSnapshot() ?: return false
                    return state.compositionStart == target.start && state.compositionEnd == target.end &&
                        state.selectionStart == target.end && state.selectionEnd == target.end &&
                        snapshot(owner)?.let {
                            it.end == target.end && it.start == it.end && it.before.endsWith(target.text) &&
                                (!forCommit || it.leftOf(target) == live.leftOf(target) && it.after == live.after)
                        } == true
                }
                if (!valid()) return Result.UNCERTAIN
                try {
                    if (!owner.setComposingRegion(target.start, target.end) || !valid() ||
                        !ownsRegion(forCommit = true) || !valid()
                    ) return Result.UNCERTAIN
                    owner.commitText(output, 1)
                } finally {
                    tryEdit { valid() && ownsRegion(forCommit = false) && valid() && owner.finishComposingText() }
                }
            } else {
                insertBeforeSource(target, live, output, ::valid)
            }
            if (!accepted || !valid()) return Result.UNCERTAIN
            val result = snapshot(owner) ?: return Result.UNCERTAIN
            return if (valid() && result.start == target.start + output.length && result.start == result.end &&
                result.before.endsWith(output.takeLast(WINDOW)) && result.after == live.after && !result.composing
            ) Result.REPLACED else Result.UNCERTAIN
        } catch (_: RuntimeException) {
            return Result.UNCERTAIN
        } finally {
            editing = false
        }
    }

    // Recording editors may expose neither composing endpoints nor a local buffer.
    // Only move a collapsed caret. Even late delivery cannot select the user's text.
    // Keep the source intact until the complete insertion AND the original suffix
    // have been observed together, outside any batch. Never replay an edit.
    private fun insertBeforeSource(target: Word, live: Snapshot, output: String, valid: () -> Boolean): Boolean {
        val owner = target.owner
        fun atSource(value: Snapshot, position: Int) =
            value.start == position && value.end == position && !value.composing &&
                value.after == target.text + live.after
        val length = target.text.length + WINDOW
        var inserted = false
        if (!valid()) return false
        try {
            if (!owner.setSelection(target.start, target.start) || !valid()) return false
            val moved = snapshot(owner, length) ?: return false
            if (!valid() || !atSource(moved, target.start) || moved.left != live.leftOf(target)) return false
            val acknowledged = tryEdit { owner.commitText(output, 1) }
            if (!valid()) return false
            val result = snapshot(owner, length, output.length + 1) ?: return false
            if (!valid() || !atSource(result, target.start + output.length) ||
                !result.before.endsWith(output) ||
                result.before.getOrNull(result.before.length - output.length - 1) != live.leftOf(target)
            ) return false
            inserted = true
            return owner.deleteSurroundingText(0, target.text.length) && acknowledged
        } finally {
            if (!inserted) tryEdit {
                if (!valid()) return@tryEdit false
                val last = snapshot(owner, length) ?: return@tryEdit false
                valid() && (last.matches(target) || atSource(last, target.start) && last.left == live.leftOf(target)) &&
                    owner.setSelection(target.end, target.end)
            }
        }
    }

    private class Snapshot(
        val start: Int, val end: Int, val before: String, val after: String, val composing: Boolean
    ) {
        val right = after.firstOrNull()
        val left get() = before.lastOrNull()
        fun leftOf(target: Word) = before.getOrNull(before.length - target.text.length - 1)
        fun token(): String = tokenBeforeCursor(before)

        fun atBoundary(position: Int, prior: Char?) =
            position == 0 || prior != null && (prior.isWhitespace() || prior in "([{\"'")

        fun matches(target: Word): Boolean {
            if (composing || start != end || end != target.end || !before.endsWith(target.text)) return false
            val prior = leftOf(target)
            if (!atBoundary(target.start, prior)) return false
            target.insertion?.let { return target.start == it.start && prior == it.left && after == it.right }
            return right == null || right.isWhitespace() || right in ".,;:!?)]}\""
        }
    }

    private fun snapshot(owner: InputConnection, ahead: Int = WINDOW, behind: Int = WINDOW): Snapshot? {
        fun read(text: CharSequence, offset: Int, a: Int, b: Int): Snapshot? {
            if (offset < 0 || a !in 0..text.length || b !in a..text.length || b - a > WINDOW ||
                offset > Int.MAX_VALUE - b
            ) return null
            val buffer = (owner as? BaseInputConnection)?.editable
            val hasComposingSpan = text is android.text.Spanned &&
                text.getSpans((a - WINDOW).coerceAtLeast(0), b, Any::class.java).any {
                    text.getSpanFlags(it) and android.text.Spanned.SPAN_COMPOSING != 0
                }
            if (buffer != null && (Selection.getSelectionStart(buffer) != offset + a ||
                    Selection.getSelectionEnd(buffer) != offset + b)) return null
            return Snapshot(offset + a, offset + b,
                text.subSequence((a - behind).coerceAtLeast(0), a).toString(),
                text.subSequence(b, b + minOf(ahead, text.length - b)).toString(),
                hasComposingSpan || (buffer != null && BaseInputConnection.getComposingSpanStart(buffer) >= 0))
        }

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val around = try { owner.getSurroundingText(behind, ahead, InputConnection.GET_TEXT_WITH_STYLES) }
                catch (_: UnsupportedOperationException) { null }
                if (around != null && around.offset >= 0) {
                    return read(around.text, around.offset, around.selectionStart, around.selectionEnd)
                }
            }
            val request = ExtractedTextRequest().apply {
                hintMaxChars = behind + WINDOW + ahead
                flags = InputConnection.GET_TEXT_WITH_STYLES
            }
            val extracted = owner.getExtractedText(request, 0) ?: return null
            val snapshot = read(extracted.text ?: return null, extracted.startOffset,
                extracted.selectionStart, extracted.selectionEnd) ?: return null
            // An extracted fragment can end at the caret without proving end-of-document.
            if (snapshot.right == null && owner !is BaseInputConnection &&
                (owner !== current() || owner.getTextAfterCursor(1, 0)?.isEmpty() != true)
            ) return null
            snapshot
        } catch (_: RuntimeException) {
            null
        }
    }

    private inline fun tryEdit(action: () -> Boolean) = try { action() } catch (_: RuntimeException) { false }

    private companion object {
        const val WINDOW = TextExpansionEngine.MAX_SHORTCUT_CHARS + 2
        fun tokenBeforeCursor(before: String) = before.takeLastWhile { it == '_' || it.isLetterOrDigit() }
    }
}
