package rocks.pkb.plektra.inputmethod

import android.text.Editable
import android.text.Selection
import android.text.SpannableStringBuilder
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnectionWrapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Use Android's real composing spans, selection replacement, deletion and cursor positioning. */
internal open class HangulTestEditor(initial: String = "") :
    BaseInputConnection(View(RuntimeEnvironment.getApplication()), true) {
    val buffer = SpannableStringBuilder(initial).apply { Selection.setSelection(this, length) }
    val text get() = buffer.toString()
    val caret get() = Selection.getSelectionEnd(buffer)
    val spanStart get() = BaseInputConnection.getComposingSpanStart(buffer)
    val spanEnd get() = BaseInputConnection.getComposingSpanEnd(buffer)
    val actions = mutableListOf<Int>()
    val menuActions = mutableListOf<Int>()
    var offset = 0
    var ordinaryDeletes = 0

    override fun getEditable(): Editable = buffer

    override fun getExtractedText(request: ExtractedTextRequest?, flags: Int) = ExtractedText().apply {
        text = buffer.toString()
        startOffset = offset
        selectionStart = Selection.getSelectionStart(buffer)
        selectionEnd = Selection.getSelectionEnd(buffer)
    }

    override fun performContextMenuAction(id: Int): Boolean {
        menuActions += id
        return true
    }

    override fun performEditorAction(actionCode: Int): Boolean {
        actions += actionCode
        return true
    }

    override fun sendKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return true
        return when {
            event.isCtrlPressed && event.keyCode == KeyEvent.KEYCODE_V -> commitText("paste", 1)
            event.keyCode == KeyEvent.KEYCODE_DEL -> {
                ordinaryDeletes++
                if (Selection.getSelectionStart(buffer) != caret) commitText("", 1)
                else deleteSurroundingText(1, 0)
            }
            event.keyCode == KeyEvent.KEYCODE_ENTER -> commitText("\n", 1)
            event.keyCode == KeyEvent.KEYCODE_SPACE -> commitText(" ", 1)
            event.keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 ->
                commitText((event.keyCode - KeyEvent.KEYCODE_0).toString(), 1)
            event.unicodeChar != 0 -> commitText(event.unicodeChar.toChar().toString(), 1)
            else -> false
        }
    }

    fun expect(expected: String, composing: String = "") {
        assertEquals(expected, text)
        if (composing.isEmpty()) {
            assertEquals(-1, spanStart)
            assertEquals(-1, spanEnd)
        } else {
            assertEquals(caret, spanEnd)
            assertEquals(caret - composing.length, spanStart)
            assertEquals(composing, buffer.subSequence(spanStart, spanEnd).toString())
        }
    }
}

/** Like a recording editor, reads see the last published document until the outer batch ends. */
internal class BatchedHangulConnection(private val target: HangulTestEditor) :
    InputConnectionWrapper(target, false) {
    private var depth = 0
    private val pending = mutableListOf<() -> Boolean>()
    var readsWithPendingEdits = 0
        private set

    override fun beginBatchEdit(): Boolean {
        depth++
        return true
    }

    override fun endBatchEdit(): Boolean {
        check(depth > 0)
        if (--depth == 0) {
            pending.forEach { check(it()) }
            pending.clear()
        }
        return depth > 0
    }

    private fun queue(edit: () -> Boolean): Boolean {
        if (depth == 0) return edit()
        pending.add(edit)
        return true
    }

    override fun commitText(text: CharSequence?, newCursorPosition: Int) =
        queue { target.commitText(text, newCursorPosition) }

    override fun setComposingText(text: CharSequence?, newCursorPosition: Int) =
        queue { target.setComposingText(text, newCursorPosition) }

    override fun setComposingRegion(start: Int, end: Int) = queue { target.setComposingRegion(start, end) }

    override fun finishComposingText() = queue { target.finishComposingText() }

    override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): android.view.inputmethod.SurroundingText {
        if (pending.isNotEmpty()) readsWithPendingEdits++
        return requireNotNull(target.getSurroundingText(beforeLength, afterLength, flags))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HangulEditorSessionTest {
    private val session = HangulEditorSession()
    private val editor = HangulTestEditor()

    private fun type(keys: String) {
        for (key in keys) assertTrue(session.input(editor, key))
    }

    @Test
    fun committingThePrefixReplacesExactlyTheOldSpanAndFinishingIsIdempotent() {
        type("ㄷㅏㄹㄱ")
        editor.expect("닭", "닭")
        type("ㅏ")
        editor.expect("달가", "가")
        assertNull(session.lastInput)
        session.finish(editor)
        session.finish(editor)
        editor.expect("달가")
        assertFalse(session.backspace(editor))
    }

    @Test
    fun deletionUndoesOnlyTheActiveInputsIncludingMovedFinals() {
        for ((keys, steps) in listOf(
            "ㅎㅏㄴ" to listOf("한", "하", "ㅎ", ""),
            "ㄱㅗㅏ" to listOf("과", "고", "ㄱ", ""),
            "ㄷㅏㄹㄱ" to listOf("닭", "달", "다", "ㄷ", ""),
            "ㄲㅏ" to listOf("까", "ㄲ", ""),
            "ㅇㅒ" to listOf("얘", "ㅇ", ""),
            "ㅎㅏㄴㅏ" to listOf("하나", "하ㄴ", "하", "ㅎ", ""),
            "ㄱㅏㅂㅅㅣ" to listOf("갑시", "갑ㅅ", "갑", "가", "ㄱ", ""),
            "ㄲㅘㄺㅏ" to listOf("꽐가", "꽐ㄱ", "꽐", "꽈", "ㄲ", ""),
            "ㄱㅗㅏㄹㄱㅏ" to listOf("괄가", "괄ㄱ", "괄", "과", "고", "ㄱ", ""),
            "ㅇㅒㅆㅖ" to listOf("얘쎼", "얘ㅆ", "얘", "ㅇ", "")
        )) {
            val target = HangulTestEditor("A")
            for (key in keys) assertTrue(session.input(target, key))
            for ((index, expected) in steps.withIndex()) {
                if (index > 0) assertTrue(session.backspace(target))
                target.expect("A$expected", if (index == steps.lastIndex) "" else expected.takeLast(1))
            }
            assertFalse(session.backspace(target))
            assertEquals(0, target.ordinaryDeletes)
        }
    }

    @Test
    fun deferredEditorDeletesAcrossSyllablesWithoutReadingUnpublishedEdits() {
        val remote = BatchedHangulConnection(editor)
        for (key in "ㄱㅏㄴㅏ") assertTrue(session.input(remote, key))
        editor.expect("가나", "나")
        session.onUpdateSelection(remote, 2, 2, 1, 2)
        for (expected in listOf("가ㄴ", "가", "ㄱ", "")) {
            assertTrue(session.backspace(remote))
            editor.expect(expected, expected.takeLast(1))
            session.onUpdateSelection(remote, editor.caret, editor.caret, editor.spanStart, editor.spanEnd)
        }
        assertEquals(0, remote.readsWithPendingEdits)
    }

    @Test
    fun delayedSelectionsFromTheRemovedSyllableDoNotCancelThePublishedRegion() {
        val remote = BatchedHangulConnection(editor)
        for (key in "ㄷㅏㄹㄱㅏ") assertTrue(session.input(remote, key))
        session.onUpdateSelection(remote, 2, 2, 1, 2)
        repeat(2) { assertTrue(session.backspace(remote)) }
        editor.expect("달", "달")
        // The removed syllable's old caret arrives on both sides of the new report.
        session.onUpdateSelection(remote, 2, 2, 1, 2)
        session.onUpdateSelection(remote, 1, 1, 0, 1)
        session.onUpdateSelection(remote, 2, 2, -1, -1)
        assertTrue(session.backspace(remote))
        editor.expect("다", "다")
        assertEquals(0, remote.readsWithPendingEdits)
    }

    @Test
    fun aWiderReportedRegionAfterReopeningEndsOwnershipWithoutOverwritingThePrefix() {
        val remote = BatchedHangulConnection(editor)
        for (key in "ㄱㅏㄴㅏㄷㅏ") assertTrue(session.input(remote, key))
        repeat(2) { assertTrue(session.backspace(remote)) }
        editor.expect("가나", "나")
        session.onUpdateSelection(remote, 2, 2, 1, 2)
        editor.setComposingRegion(0, 2)
        session.onUpdateSelection(remote, 2, 2, 0, 2)
        assertFalse(session.backspace(remote))
        editor.expect("가나")
    }

    @Test
    fun changedTargetIsNeverMarkedForReopeningEvenWhenTheCaretDidNotMove() {
        val target = object : HangulTestEditor() {
            var regions = 0
            override fun setComposingRegion(start: Int, end: Int): Boolean {
                regions++
                return super.setComposingRegion(start, end)
            }
        }
        val remote = BatchedHangulConnection(target)
        for (key in "ㄱㅏㄴㅏ") assertTrue(session.input(remote, key))
        assertTrue(session.backspace(remote))
        target.buffer.replace(0, 1, "타")
        assertTrue(session.backspace(remote))
        target.expect("타")
        assertEquals(0, target.regions)
        assertFalse(session.backspace(remote))
    }

    @Test
    fun caretMovedDuringPublicationDropsHistoryAndNeverRepeatsTheDeletion() {
        val remote = object : InputConnectionWrapper(BatchedHangulConnection(editor), false) {
            var moveOnPublish = false
            override fun endBatchEdit(): Boolean {
                val nested = super.endBatchEdit()
                if (moveOnPublish) editor.setSelection(0, 0)
                return nested
            }
        }
        for (key in "ㄱㅏㄴㅏ") assertTrue(session.input(remote, key))
        assertTrue(session.backspace(remote))
        remote.moveOnPublish = true
        assertTrue(session.backspace(remote))
        editor.expect("가")
        assertEquals(0, editor.caret)
        assertFalse(session.backspace(remote))
        assertEquals(0, editor.ordinaryDeletes)
    }

    @Test
    fun fastBatchedDeletionUsesOneAdditionalSnapshotOnlyWhenCrossingASyllable() {
        val batched = BatchedHangulConnection(editor)
        val remote = object : InputConnectionWrapper(batched, false) {
            var reads = 0
            override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): android.view.inputmethod.SurroundingText {
                assertTrue(beforeLength in 0..128 && afterLength == 0)
                reads++
                return requireNotNull(super.getSurroundingText(beforeLength, afterLength, flags))
            }
        }
        // No callbacks between keystrokes. Each syllable consists of exactly three steps.
        repeat(20) { for (key in "ㅎㅏㄴㄱㅡㄹ") assertTrue(session.input(remote, key)) }
        assertEquals(120, remote.reads)
        repeat(120) { assertTrue(session.backspace(remote)) }
        editor.expect("")
        assertEquals(120 + 120 + 39, remote.reads)
        assertEquals(0, batched.readsWithPendingEdits)
    }

    @Test
    fun reopeningChecksTheEntireRemainingWordWhenAnEarlierSyllableChanged() {
        type("ㄱㅏㄴㅏㄷㅏ")
        editor.expect("가나다", "다")
        editor.buffer.replace(0, 1, "차")
        assertTrue(session.backspace(editor))
        editor.expect("차나ㄷ", "ㄷ")
        assertTrue(session.backspace(editor))
        editor.expect("차나")
        assertFalse(session.backspace(editor))
    }

    @Test
    fun reopenedSyllableContinuesAtTheCaretWithoutTouchingSurroundingText() {
        editor.commitText("🚀!", 1)
        editor.setSelection(2, 2)
        type("ㄷㅏㄹㄱㅏ")
        repeat(2) { assertTrue(session.backspace(editor)) }
        editor.expect("🚀달!", "달")
        session.onUpdateSelection(editor, 3, 3, 2, 3)
        type("ㄱ")
        editor.expect("🚀닭!", "닭")
        assertEquals(3, editor.caret)
        session.startInput(editor, restarting = true)
        assertFalse(session.backspace(editor))
        editor.expect("🚀닭!")
    }

    @Test
    fun rejectedIgnoredOrThrowingRegionsNeverDuplicateThePrefixOrRepeatDelete() {
        for (mode in 0..3) {
            val target = object : HangulTestEditor("앞") {
                override fun setComposingRegion(start: Int, end: Int): Boolean = when (mode) {
                    0 -> false
                    1 -> true
                    2 -> throw UnsupportedOperationException()
                    else -> { super.setComposingRegion(start, end); false }
                }
            }
            for (key in "ㄱㅏㄴㅏ") assertTrue(session.input(target, key))
            repeat(2) { assertTrue(session.backspace(target)) }
            target.expect("앞가")
            assertFalse(session.backspace(target))
            assertTrue(session.input(target, 'ㄴ'))
            target.expect("앞가ㄴ", "ㄴ")
        }
    }

    @Test
    fun collapsedRemoteCaretAndMatchingWordPermitRestorationButASelectionDoesNot() {
        val remote = InputConnectionWrapper(editor, false)
        for (key in "ㄱㅏㄴㅏㄷㅏ") assertTrue(session.input(remote, key))
        repeat(2) { assertTrue(session.backspace(remote)) }
        editor.expect("가나", "나")
        assertTrue(session.backspace(remote))
        editor.expect("가ㄴ", "ㄴ")
        editor.setSelection(0, 2)
        assertFalse(session.backspace(remote))
        editor.expect("가ㄴ")
    }

    @Test
    fun aReportedRemoteSpanDisappearingAfterAnIgnoredRegionEndsOwnership() {
        val remote = object : InputConnectionWrapper(editor, false) {
            override fun setComposingRegion(start: Int, end: Int) = true
        }
        for (key in "ㄱㅏㄴㅏ") assertTrue(session.input(remote, key))
        session.onUpdateSelection(remote, 2, 2, 1, 2)
        repeat(2) { assertTrue(session.backspace(remote)) }
        editor.expect("가")
        session.onUpdateSelection(remote, 1, 1, -1, -1)
        assertFalse(session.backspace(remote))
        assertTrue(session.input(remote, 'ㄴ'))
        editor.expect("가ㄴ", "ㄴ")
    }

    @Test
    fun unbrokenLongInputKeepsOnlyBoundedRecentHistoryAndNeverReadsEarlierText() {
        val target = object : InputConnectionWrapper(editor, false) {
            var longestRead = 0
            override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): android.view.inputmethod.SurroundingText {
                longestRead = maxOf(longestRead, beforeLength)
                return requireNotNull(super.getSurroundingText(beforeLength, afterLength, flags))
            }
        }
        repeat(140) { assertTrue(session.input(target, 'ㄱ')) }
        assertEquals(1, target.longestRead)
        repeat(129) { assertTrue(session.backspace(target)) }
        editor.expect("ㄱ".repeat(11))
        assertFalse(session.backspace(target))
        assertEquals(128, target.longestRead)
    }

    @Test
    fun reverseSelectionAndDelayedCallbacksUseTheLiveCaretAndUtf16Offsets() {
        editor.commitText("🚀abcd!", 1)
        editor.setSelection(6, 2)
        type("ㅎ")
        session.onUpdateSelection(editor, 3, 3, 2, 3)
        type("ㅏㄴㄱ")
        session.onUpdateSelection(editor, 3, 3, 2, 3)
        session.onUpdateSelection(editor, 4, 4, 3, 4)
        type("ㅡㄹ")
        editor.expect("🚀한글!", "글")
        assertEquals(4, editor.caret)
    }

    @Test
    @Config(sdk = [29])
    fun partialExtractedTextUsesItsDocumentOffsetEvenWithoutCandidateReports() {
        editor.offset = 90
        type("ㅇㅏ")
        session.onUpdateSelection(editor, 91, 91, -1, -1)
        type("ㄴㄴ")
        session.onUpdateSelection(editor, 92, 92, 91, 92)
        type("ㅕㅇ")
        editor.expect("안녕", "녕")
        editor.offset = 50
        type("ㅏ")
        editor.expect("안녕ㅏ", "ㅏ")
    }

    @Test
    fun externalMoveWithIdenticalPrecedingTextDoesNotReuseTheOldHistory() {
        editor.commitText("가!", 1)
        type("ㄱㅏ")
        editor.setSelection(1, 1)
        session.onUpdateSelection(editor, 1, 1, 2, 3)
        editor.expect("가!가")
        type("ㄴ")
        editor.expect("가ㄴ!가", "ㄴ")
    }

    @Test
    fun newSelectionBeforeCallbackReplacesOnlySelectedText() {
        editor.commitText("ABC", 1)
        type("ㄱㅏ")
        editor.setSelection(0, 2)
        type("ㄴㅏ")
        editor.expect("나C가", "나")
    }

    @Test
    fun silentExternalEditAtSameCaretPreventsReplayAndDeletion() {
        type("ㅎㅏ")
        editor.commitText("X", 1)
        assertFalse(session.backspace(editor))
        editor.expect("X")
        type("ㄴ")
        editor.commitText("Z", 1)
        type("ㅏ")
        editor.expect("XZㅏ", "ㅏ")
    }

    @Test
    fun anUnexpectedWiderSpanMustNotBeReplacedWithASingleSyllable() {
        editor.commitText("A", 1)
        type("ㄱ")
        editor.setComposingRegion(0, 2)
        session.onUpdateSelection(editor, 2, 2, 0, 2)
        type("ㅏ")
        editor.expect("Aㄱㅏ", "ㅏ")
    }

    @Test
    fun disappearanceOfKnownComposingRangeAtSameCaretEndsOwnership() {
        type("ㄱ")
        session.onUpdateSelection(editor, 1, 1, 0, 1)
        editor.finishComposingText()
        session.onUpdateSelection(editor, 1, 1, -1, -1)
        type("ㅏ")
        editor.expect("ㄱㅏ", "ㅏ")
    }

    @Test
    fun twoSessionsAndAReplacementConnectionShareNoState() {
        val other = HangulEditorSession()
        val second = HangulTestEditor()
        type("ㄱㅗ")
        assertTrue(other.input(second, 'ㄴ'))
        type("ㅏ")
        editor.expect("과", "과")
        assertTrue(other.input(second, 'ㅏ'))
        second.expect("나", "나")
        other.finish(second)
        assertTrue(session.input(second, 'ㄴ'))
        second.expect("나ㄴ", "ㄴ")
        session.onUpdateSelection(null, 0, 0, -1, -1)
        assertFalse(session.active)
        assertEquals("과", editor.text)
    }

    @Test
    fun unsupportedTextFinishesOnceAndCanUseNormalCommit() {
        type("ㄱㅏ")
        assertFalse(session.input(editor, '!'))
        editor.commitText("!", 1)
        editor.expect("가!")
    }

    @Test
    fun restartWithANewWrapperFinishesTheOldSpanInTheSameEditable() {
        type("ㄱ")
        val rebound = InputConnectionWrapper(editor, false)
        session.startInput(rebound, restarting = true)
        editor.expect("ㄱ")
        assertTrue(session.input(rebound, 'ㅏ'))
        editor.expect("ㄱㅏ", "ㅏ")
    }

    @Test
    @Config(sdk = [29])
    fun unreadableEditorUsesOrdinaryCommitsWithoutRetryingTheReadForEachKey() {
        var reads = 0
        val unreadable = object : InputConnectionWrapper(editor, false) {
            override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? {
                reads++
                return null
            }
        }
        for (jamo in "ㄱㅏ") {
            assertFalse(session.input(unreadable, jamo))
            unreadable.commitText(jamo.toString(), 1)
        }
        editor.expect("ㄱㅏ")
        assertEquals(1, reads)
    }

    @Test
    fun rejectedWriteAfterMutationIsNeverReplayedAndDisablesCompositionUntilRestart() {
        val rejecting = object : InputConnectionWrapper(editor, false) {
            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                super.setComposingText(text, newCursorPosition)
                return false
            }
        }
        assertTrue(session.input(rejecting, 'ㄱ'))
        assertFalse(session.active)
        assertFalse(session.input(rejecting, 'ㅏ'))
        rejecting.commitText("ㅏ", 1)
        editor.expect("ㄱㅏ")
        session.reset()
        assertTrue(session.input(editor, 'ㄴ'))
        editor.expect("ㄱㅏㄴ", "ㄴ")
    }

    @Test
    fun failedPrefixCommitStopsTheBatchWithoutInsertingTheNextSyllable() {
        val broken = object : InputConnectionWrapper(editor, false) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                super.commitText(text, newCursorPosition)
                throw IllegalStateException()
            }
        }
        for (key in "ㄷㅏㄹㄱㅏ") assertTrue(session.input(broken, key))
        editor.expect("달")
        assertFalse(session.active)
        assertFalse(session.backspace(broken))
    }

    @Test
    fun delayedLongPressCannotReplaceANewerSyllableOrAnExternallyMovedSelection() {
        type("ㄱ")
        val first = requireNotNull(session.lastInput)
        type("ㅏ")
        assertFalse(session.replaceLast(editor, first, "3") { error("stale press") })
        editor.expect("가", "가")
        val recent = requireNotNull(session.lastInput)
        editor.setSelection(0, 0)
        assertFalse(session.replaceLast(editor, recent, "1") { error("wrong cursor") })
        editor.expect("가")
    }

    @Test
    fun directUiEditsRespectTheComposingSpanAndReadOnlyRequestsLeaveItOpen() {
        val ui = EditorBoundaryConnection(editor) { session.finish(editor) }
        type("ㅎㅏㄴ")
        assertEquals("한", ui.getTextBeforeCursor(1, 0).toString())
        editor.expect("한", "한")
        ui.commitText("paste", 1)
        editor.expect("한paste")
        type("ㄱㅏ")
        ui.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        editor.expect("한paste")
        assertFalse(session.active)
    }

    @Test
    fun firstRejectedWriteCanCommitOnceAtAnUnchangedLocalCaret() {
        val target = object : HangulTestEditor("!") {
            override fun setComposingText(text: CharSequence?, newCursorPosition: Int) = false
        }
        assertTrue(session.input(target, 'ㄱ'))
        target.expect("!ㄱ")
        assertFalse(session.active)
        assertFalse(session.input(target, 'ㅏ'))
    }

    @Test
    fun equalLengthMutationOrSelectionChangeDoesNotPermitAFallback() {
        for (moved in listOf(true, false)) {
            val target = object : HangulTestEditor("!") {
                override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                    if (text != "가") return super.setComposingText(text, newCursorPosition)
                    if (moved) setSelection(0, 0) else super.setComposingText("X", 1)
                    return false
                }
            }
            for (key in "ㄱㅏ") assertTrue(session.input(target, key))
            target.expect(if (moved) "!ㄱ" else "!X")
            assertEquals(if (moved) 0 else 2, target.caret)
            assertFalse(session.backspace(target))
        }
    }

    @Test
    fun prefixRejectedBeforeMutationCanCommitTheWholeResultOnlyOnceLocally() {
        val target = object : HangulTestEditor("!") {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean =
                if (text == "달") false else super.commitText(text, newCursorPosition)
        }
        for (key in "ㄷㅏㄹㄱㅏ") assertTrue(session.input(target, key))
        target.expect("!달가")
        assertEquals(3, target.caret)
        assertFalse(session.active)
        assertFalse(session.backspace(target))
    }

    @Test
    fun secondWriteThrowsBeforeMutationAndOnlyTheMissingSuffixIsCommittedLocally() {
        val target = object : HangulTestEditor("🚀!") {
            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                if (text == "가") throw IllegalStateException()
                return super.setComposingText(text, newCursorPosition)
            }
        }
        target.setSelection(2, 2)
        for (key in "ㄷㅏㄹㄱㅏ") assertTrue(session.input(target, key))
        target.expect("🚀달가!")
        assertEquals(4, target.caret)
        assertFalse(session.active)
        assertFalse(session.input(target, 'ㄴ'))
        target.commitText("ㄴ", 1)
        session.startInput(target, restarting = true)
        for (key in "ㅁㅏ") assertTrue(session.input(target, key))
        target.expect("🚀달가ㄴ마!", "마")
    }

    @Test
    fun partialOrCompleteMutationWithFailureIsNeverFollowedByReplay() {
        for (partial in listOf(true, false)) {
            val target = object : HangulTestEditor() {
                override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                    if (text != "가") return super.setComposingText(text, newCursorPosition)
                    super.setComposingText(if (partial) "ㄱ" else text, newCursorPosition)
                    return false
                }
            }
            for (key in "ㄷㅏㄹㄱㅏ") assertTrue(session.input(target, key))
            target.expect(if (partial) "달ㄱ" else "달가")
            assertFalse(session.active)
            assertFalse(session.backspace(target))
        }
    }

    @Test
    fun successWithoutAComposingSpanDoesNotAllowReplacementOrDeletion() {
        val target = object : HangulTestEditor("!") {
            override fun setComposingText(text: CharSequence?, newCursorPosition: Int) =
                commitText(text, newCursorPosition)
        }
        for (key in "ㄱㅏ") {
            if (!session.input(target, key)) target.commitText(key.toString(), 1)
        }
        assertFalse(session.backspace(target))
        target.expect("!ㄱㅏ")
        assertEquals(0, target.ordinaryDeletes)
    }

    @Test
    fun identicalTextWithExternallyRemovedOrWidenedSpanDoesNotAuthorizeDeletion() {
        editor.commitText("!", 1)
        type("ㄱㅏ")
        editor.finishComposingText()
        assertFalse(session.backspace(editor))
        editor.expect("!가")
        type("ㄴ")
        editor.setComposingRegion(0, editor.caret)
        assertFalse(session.backspace(editor))
        editor.expect("!가ㄴ")
    }

    @Test
    fun surroundingReadExceptionFallsBackToPartialExtractWithOffset() {
        editor.offset = 12
        val target = object : InputConnectionWrapper(editor, false) {
            override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): Nothing =
                throw UnsupportedOperationException()
        }
        for (key in "ㄱㅏ") assertTrue(session.input(target, key))
        session.onUpdateSelection(target, 13, 13, 12, 13)
        editor.expect("가", "가")
    }

    @Test
    fun unavailableQueriesAndAmbiguousRemoteFailureUseDirectInputUntilRestart() {
        val target = object : InputConnectionWrapper(editor, false) {
            var readable = false
            override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int) = null
            override fun getExtractedText(request: ExtractedTextRequest?, flags: Int) =
                if (readable) super.getExtractedText(request, flags) else null
            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                if (text == "가") return false
                return super.setComposingText(text, newCursorPosition)
            }
        }
        assertFalse(session.input(target, 'ㄱ'))
        target.commitText("ㄱ", 1)
        target.readable = true
        session.startInput(target, restarting = true)
        for (key in "ㄷㅏㄹㄱㅏ") assertTrue(session.input(target, key))
        editor.expect("ㄱ달")
        assertFalse(session.active)
        assertFalse(session.backspace(target))
        val fresh = HangulTestEditor()
        for (key in "ㄱㅏ") assertTrue(session.input(fresh, key))
        fresh.expect("가", "가")
        editor.expect("ㄱ달")
    }

    @Test
    fun matchingCallbacksWithoutCandidateOffsetsDoNotDoubleReadOnEveryKeystroke() {
        val target = object : InputConnectionWrapper(editor, false) {
            var reads = 0
            var writes = 0
            var commits = 0
            override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): android.view.inputmethod.SurroundingText {
                assertTrue(beforeLength in 0..1 && afterLength == 0)
                reads++
                return requireNotNull(super.getSurroundingText(beforeLength, afterLength, flags))
            }
            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                writes++
                return super.setComposingText(text, newCursorPosition)
            }
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                commits++
                return super.commitText(text, newCursorPosition)
            }
        }
        editor.commitText("x".repeat(10000), 1)
        repeat(20) {
            for (key in "ㅎㅏㄴㄱㅡㄹ") {
                assertTrue(session.input(target, key))
                session.onUpdateSelection(target, editor.caret, editor.caret, -1, -1)
            }
        }
        assertEquals("한글".repeat(20), editor.text.takeLast(40))
        assertEquals(120, target.reads)
        assertEquals(120, target.writes)
        assertEquals(39, target.commits)
        editor.setSelection(0, 0)
        assertFalse(session.backspace(target))
    }
}
