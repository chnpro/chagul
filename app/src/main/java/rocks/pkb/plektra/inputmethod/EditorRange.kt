package rocks.pkb.plektra.inputmethod

import android.os.Build
import android.text.Selection
import android.text.Spanned
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import rocks.pkb.plektra.EditorSession
import rocks.pkb.plektra.Privacy
import rocks.pkb.plektra.core.Punctuation

/** One bounded editor observation. Kept in memory only for the lifetime of a candidate/tap. */
internal class EditorRange private constructor(
    private val owner: InputConnection,
    private val session: EditorSession?,
    private val policy: Long,
    val start: Int,
    val before: String,
    val selected: String,
    val after: String,
    val composingStart: Int,
    val composingEnd: Int
) {
    val end get() = start + selected.length
    val composing get() = composingStart >= 0
    fun live() = permitted(owner, session, policy)
    fun sameSelection(a: Int, b: Int, c: Int, d: Int) =
        a == start && b == end && c == composingStart && d == composingEnd

    fun matches(connection: InputConnection): Boolean {
        if (!live() || connection.raw() !== owner) return false
        val now = read(owner) ?: return false
        return live() && sameSelection(now.start, now.end, now.composingStart, now.composingEnd) &&
            before == now.before && after == now.after && selected == now.selected
    }

    fun ownsTap(value: String): Boolean {
        if (value.isEmpty() || composing || selected.isNotEmpty() || !before.endsWith(value)) return false
        val text = before + after
        return safeEdge(text, before.length - value.length) && safeEdge(text, before.length)
    }

    class Word(val left: Int, val right: Int, val text: String, val following: Char?)

    fun word(): Word? {
        val text = before + selected + after
        fun boundary(i: Int) = Punctuation.isWordBoundary(text[i], text.getOrNull(i - 1), text.getOrNull(i + 1))
        var left = before.length
        var right = left + selected.length
        if ((left until right).any { boundary(it) }) return null
        while (left > 0 && !boundary(left - 1)) left--
        while (right < text.length && !boundary(right)) right++
        if ((left == 0 && start != before.length) || (right == text.length && after.length == WINDOW)) return null
        if (!safeEdge(text, left) || !safeEdge(text, right)) return null
        val next = text.getOrNull(right)
        val offset = start - before.length
        return Word(offset + left, offset + right, text.substring(left, right), next)
    }

    /** No delete/insert pair. With older editors a rejected or unconfirmed selection
     * ends the operation before text is sent. An uncertain write is never retried.
     */
    fun replace(connection: InputConnection, left: Int, right: Int, value: String): EditorRange? {
        if (left !in (start - before.length)..start || right < end || right - end > after.length ||
            left > Int.MAX_VALUE - value.length || !matches(connection)) return null
        val prefix = before.dropLast(start - left)
        val suffix = after.drop(right - end)
        val old = before.takeLast(start - left) + selected + after.take(right - end)
        val text = prefix + old + suffix
        fun sameSuffix(actual: String) = if (after.length < WINDOW) actual == suffix else actual.startsWith(suffix)
        if (!safeEdge(text, prefix.length) || !safeEdge(text, prefix.length + old.length)) return null
        if (composing && (left != composingStart || right != composingEnd)) return null
        return try {
            if (connection is EditorBoundaryConnection && (!connection.prepareEdit() || !matches(connection))) return null
            if (!live()) return null
            val sent = when {
                composing || (start == left && end == right) -> owner.commitText(value, 1)
                Build.VERSION.SDK_INT >= 34 -> owner.replaceText(left, right, value, 1, null)
                else -> {
                    if (old.length > WINDOW || !owner.setSelection(left, right) || !live()) return null
                    val range = read(owner) ?: return null
                    if (!live() || range.composing || range.start != left || range.selected != old ||
                        !range.before.endsWith(prefix) || !sameSuffix(range.after)) return null
                    owner.commitText(value, 1)
                }
            }
            if (!sent || !live()) return null
            val result = read(owner) ?: return null
            result.takeIf {
                live() && !it.composing && it.start == left + value.length && it.selected.isEmpty() &&
                    it.before.endsWith((prefix + value).takeLast(WINDOW)) && sameSuffix(it.after)
            }
        } catch (_: RuntimeException) { null }
    }

    companion object {
        private const val WINDOW = 64
        private fun InputConnection.raw() = (this as? EditorBoundaryConnection)?.editor ?: this

        private fun permitted(owner: InputConnection, session: EditorSession?, policy: Long) =
            !Privacy.restoring && policy == Privacy.generation && EditorSession.active === session &&
                (session == null || (session.connection === owner && session.current() && session.allowsInspection()))

        // Do not detach a mark, a joined emoji, a low surrogate or a Hangul jamo sequence.
        private fun safeEdge(text: String, index: Int): Boolean {
            val prev = text.getOrNull(index - 1)
            val next = text.getOrNull(index)
            if (prev == '\u200d' || prev?.isHighSurrogate() == true || next?.isLowSurrogate() == true) return false
            if (next == null) return true
            val code = text.codePointAt(index)
            if (code in 0x1f3fb..0x1f3ff || code in 0x1f1e6..0x1f1ff || code in 0x1100..0x11ff) return false
            return next.category !in setOf(CharCategory.NON_SPACING_MARK, CharCategory.ENCLOSING_MARK,
                CharCategory.COMBINING_SPACING_MARK, CharCategory.FORMAT)
        }

        fun read(connection: InputConnection): EditorRange? {
            val owner = connection.raw()
            val session = EditorSession.active
            val policy = Privacy.generation
            if (!permitted(owner, session, policy)) return null
            val flags = InputConnection.GET_TEXT_WITH_STYLES
            fun observe(text: CharSequence, offset: Int, a: Int, b: Int, extracted: Boolean): EditorRange? {
                if (offset < 0 || a !in 0..text.length || b !in a..text.length || b - a > WINDOW ||
                    offset > Int.MAX_VALUE - text.length || !permitted(owner, session, policy)) return null
                val left = (a - WINDOW).coerceAtLeast(0)
                val right = b + minOf(WINDOW, text.length - b)
                val before = text.subSequence(left, a).toString()
                val after = text.subSequence(b, right).toString()
                if (before.length < WINDOW && offset + a != before.length) return null
                if (extracted && owner.getTextBeforeCursor(WINDOW, 0)?.toString() != before) return null
                // Short responses can be clipped even with a known absolute offset.
                if ((extracted || after.length < WINDOW) && (!permitted(owner, session, policy) ||
                        owner.getTextAfterCursor(WINDOW, 0)?.toString() != after)) return null
                if (!permitted(owner, session, policy)) return null
                var c = session?.composingStart ?: -1
                var d = session?.composingEnd ?: -1
                val local = (owner as? BaseInputConnection)?.editable
                if (local != null) {
                    if (Selection.getSelectionStart(local) != offset + a || Selection.getSelectionEnd(local) != offset + b ||
                        local.subSequence(offset + left, offset + right).toString() != text.subSequence(left, right).toString()) return null
                    c = BaseInputConnection.getComposingSpanStart(local)
                    d = BaseInputConnection.getComposingSpanEnd(local)
                } else if (text is Spanned) {
                    for (span in text.getSpans(left, right, Any::class.java)) {
                        if (text.getSpanFlags(span) and Spanned.SPAN_COMPOSING == 0) continue
                        val x = offset + text.getSpanStart(span)
                        val y = offset + text.getSpanEnd(span)
                        if (c >= 0 && (x != c || y != d)) return null
                        c = x
                        d = y
                    }
                }
                if ((c < 0) != (d < 0) || d < c || !permitted(owner, session, policy)) return null
                return EditorRange(owner, session, policy, offset + a, before, text.subSequence(a, b).toString(), after, c, d)
            }
            return try {
                if (Build.VERSION.SDK_INT >= 31) {
                    val around = try { owner.getSurroundingText(WINDOW, WINDOW, flags) }
                        catch (_: UnsupportedOperationException) { null }
                    if (around != null && around.offset >= 0)
                        return observe(around.text, around.offset, around.selectionStart, around.selectionEnd, false)
                }
                if (!permitted(owner, session, policy)) return null
                val request = ExtractedTextRequest().apply {
                    hintMaxChars = WINDOW * 3
                    this.flags = InputConnection.GET_TEXT_WITH_STYLES
                }
                val part = owner.getExtractedText(request, 0) ?: return null
                if (part.partialStartOffset > 0 || part.partialEndOffset > 0) return null
                observe(part.text ?: return null, part.startOffset, part.selectionStart, part.selectionEnd, true)
            } catch (_: RuntimeException) { null }
        }
    }
}
