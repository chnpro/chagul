package rocks.pkb.plektra.inputmethod

import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import rocks.pkb.plektra.inputmethod.HangulEditorSession.TapResult

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HangulDoubleTapEditorSessionTest {
    private val session = HangulEditorSession()
    private val editor = HangulTestEditor()
    private val token = Any()

    private fun first(text: String, ic: InputConnection = editor) {
        text.dropLast(1).forEach { assertTrue(session.input(ic, it)) }
        assertTrue(session.input(ic, text.last(), token))
    }

    @Test fun replacingTheLastStepDoesNotDeleteSurroundingTextOrWriteAnIntermediateSyllable() {
        val changes = mutableListOf<String>()
        val target = object : HangulTestEditor("앞 ") {
            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                changes += text.toString()
                return super.setComposingText(text, newCursorPosition)
            }
            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean =
                error("Must not erase a syllable")
        }
        first("ㅇㅣㅅ", target)
        assertEquals(TapResult.APPLIED, session.doubleTap(target, token, 'ㅆ'))
        session.releaseDoubleTap(target)
        assertEquals(listOf("ㅇ", "이", "잇", "있"), changes)
        assertTrue(session.backspace(target))
        target.expect("앞 이", "이")
    }

    @Test fun batchedPreviewAndReleasePublishExactlyOnePrefixAndReopenIt() {
        val remote = BatchedHangulConnection(editor)
        first("ㅇㅏㅂ", remote)
        assertEquals(TapResult.APPLIED, session.doubleTap(remote, token, 'ㅃ'))
        editor.expect("아ㅃ", "아ㅃ")
        session.onUpdateSelection(remote, 1, 1, 0, 1)
        session.onUpdateSelection(remote, 2, 2, 0, 2)
        session.releaseDoubleTap(remote)
        editor.expect("아ㅃ", "ㅃ")
        session.onUpdateSelection(remote, 2, 2, 0, 2)
        session.onUpdateSelection(remote, 2, 2, 1, 2)
        assertTrue(session.input(remote, 'ㅏ'))
        editor.expect("아빠", "빠")
        for (text in listOf("아ㅃ", "아", "ㅇ", "")) {
            assertTrue(session.backspace(remote))
            editor.expect(text, text.takeLast(1))
        }
        assertEquals(0, remote.readsWithPendingEdits)
        assertEquals(0, editor.ordinaryDeletes)
    }

    @Test fun unresolvedWideRemotePreviewNeverAuthorizesAnEditOfThePrefix() {
        val remote = BatchedHangulConnection(editor)
        first("ㅇㅏㅂ", remote)
        assertEquals(TapResult.APPLIED, session.doubleTap(remote, token, 'ㅃ'))
        session.releaseDoubleTap(remote)
        editor.setComposingRegion(0, 2)
        session.onUpdateSelection(remote, 2, 2, 0, 2)
        assertFalse(session.backspace(remote))
        editor.expect("아ㅃ")
        assertEquals(0, editor.ordinaryDeletes)
    }

    @Test fun lateLocalPreviewReportChecksTheRealSpan() {
        first("ㅇㅏㅂ")
        assertEquals(TapResult.APPLIED, session.doubleTap(editor, token, 'ㅃ'))
        session.releaseDoubleTap(editor)
        session.onUpdateSelection(editor, 2, 2, 0, 2)
        assertTrue(session.input(editor, 'ㅏ'))
        editor.expect("아빠", "빠")
    }

    @Test fun movedVowelReusesTheAlreadyCommittedClusterPrefix() {
        val commits = mutableListOf<String>()
        val remote = object : InputConnectionWrapper(BatchedHangulConnection(editor), false) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                commits += text.toString()
                return super.commitText(text, newCursorPosition)
            }
        }
        first("ㄱㅏㅂㅅㅔ", remote)
        editor.expect("갑세", "세")
        assertNull(session.lastInput)
        assertEquals(TapResult.APPLIED, session.doubleTap(remote, token, 'ㅖ'))
        session.releaseDoubleTap(remote)
        editor.expect("갑셰", "셰")
        assertEquals(listOf("갑"), commits)
        for (text in listOf("갑ㅅ", "갑", "가", "ㄱ", "")) {
            assertTrue(session.backspace(remote))
            editor.expect(text, text.takeLast(1))
        }
    }

    @Test fun alteredCommittedPrefixIsRejectedEvenWhenTheActiveSyllableStillMatches() {
        first("ㅇㅏㄱㅐ")
        editor.buffer.replace(0, 1, "타")
        assertEquals(TapResult.NOT_APPLICABLE, session.doubleTap(editor, token, 'ㅒ'))
        assertEquals("타개", editor.text)
        assertTrue(session.input(editor, 'ㅐ'))
        editor.expect("타개ㅐ", "ㅐ")
    }

    @Test fun aSupersededFirstTapCannotReplaceAnIdenticalLaterStep() {
        first("ㄱ")
        assertTrue(session.input(editor, 'ㄱ', Any()))
        assertEquals(TapResult.NOT_APPLICABLE, session.doubleTap(editor, token, 'ㄲ'))
        editor.expect("ㄱㄱ", "ㄱ")
    }

    @Test fun movingTheCaretOrRemovingTheLocalSpanStopsReinterpretation() {
        first("ㄱ")
        editor.setSelection(0, 0)
        assertEquals(TapResult.NOT_APPLICABLE, session.doubleTap(editor, token, 'ㄲ'))
        assertEquals("ㄱ", editor.text)
        val other = HangulTestEditor()
        first("ㅇㅔ", other)
        other.finishComposingText()
        assertEquals(TapResult.NOT_APPLICABLE, session.doubleTap(other, token, 'ㅖ'))
        other.expect("에")
    }

    @Test fun changedSelectionDuringPreviewDisarmsBothHoldAndRelease() {
        first("ㅇㅏㅂ")
        assertEquals(TapResult.APPLIED, session.doubleTap(editor, token, 'ㅃ'))
        val second = requireNotNull(session.lastInput)
        editor.setSelection(0, 2)
        assertFalse(session.replaceLast(editor, second, "0") { error("wrong selection") })
        session.releaseDoubleTap(editor)
        editor.expect("아ㅃ")
        assertFalse(session.active)
    }

    @Test fun aCancelledPreviewRestoresTheCompoundVowelAndItsSteps() {
        first("ㅇㅗㅐ")
        assertEquals(TapResult.APPLIED, session.doubleTap(editor, token, 'ㅒ'))
        editor.expect("오ㅒ", "오ㅒ")
        session.releaseDoubleTap(editor, cancelled = true)
        editor.expect("왜", "왜")
        for (text in listOf("오", "ㅇ", "")) {
            assertTrue(session.backspace(editor))
            editor.expect(text, text)
        }
    }

    @Test fun aHoldReplacesOnlyTheSecondKeyAcrossABatchedBoundary() {
        val remote = BatchedHangulConnection(editor)
        first("ㄱㅏㅂㅅ", remote)
        assertEquals(TapResult.APPLIED, session.doubleTap(remote, token, 'ㅆ'))
        editor.expect("갑ㅆ", "갑ㅆ")
        val second = requireNotNull(session.lastInput)
        assertTrue(session.replaceLast(remote, second, "ㅆ") { error("jamo") })
        session.releaseDoubleTap(remote)
        editor.expect("값ㅆ", "ㅆ")
        assertTrue(session.backspace(remote))
        editor.expect("값", "값")
        assertTrue(session.backspace(remote))
        editor.expect("갑", "갑")
        assertEquals(0, remote.readsWithPendingEdits)
    }

    @Test fun ambiguousRemoteWriteIsConsumedExactlyOnceAndDisablesComposition() {
        val remote = object : InputConnectionWrapper(editor, false) {
            var calls = 0
            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                super.setComposingText(text, newCursorPosition)
                if (text != "ㄲ") return true
                calls++
                return false
            }
        }
        first("ㄱ", remote)
        assertEquals(TapResult.EDIT_FAILED, session.doubleTap(remote, token, 'ㄲ'))
        assertFalse(session.active)
        assertFalse(session.input(remote, 'ㅏ'))
        assertFalse(session.backspace(remote))
        assertEquals(1, remote.calls)
        editor.expect("ㄲ")
    }

    @Test fun partialPrefixPublicationIsNeverRetried() {
        val remote = object : InputConnectionWrapper(editor, false) {
            var commits = 0
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                commits++
                super.commitText(text, newCursorPosition)
                throw IllegalStateException("after mutation")
            }
        }
        first("ㅇㅏㅂ", remote)
        assertEquals(TapResult.APPLIED, session.doubleTap(remote, token, 'ㅃ'))
        session.releaseDoubleTap(remote)
        session.releaseDoubleTap(remote)
        assertEquals(1, remote.commits)
        editor.expect("아")
        assertFalse(session.active)
        assertFalse(session.backspace(remote))
    }

    @Test fun lostConnectionAndReusedEditorNeverAcceptAnOldToken() {
        first("ㄱ")
        val other = HangulTestEditor("앞 ")
        assertEquals(TapResult.NOT_APPLICABLE, session.doubleTap(other, token, 'ㄲ'))
        other.expect("앞 ")
        first("ㄱ", other)
        session.startInput(other, restarting = true)
        assertEquals(TapResult.NOT_APPLICABLE, session.doubleTap(other, token, 'ㄲ'))
        other.expect("앞 ㄱ")
    }

    @Test fun releasingANewPrefixRetainsOnly128EarlierSyllables() {
        repeat(130) { assertTrue(session.input(editor, 'ㅋ')) }
        first("ㅇㅏㅂ")
        assertEquals(TapResult.APPLIED, session.doubleTap(editor, token, 'ㅃ'))
        session.releaseDoubleTap(editor)
        assertTrue(session.backspace(editor))
        assertTrue(session.backspace(editor))
        assertTrue(session.backspace(editor))
        repeat(127) { assertTrue(session.backspace(editor)) }
        assertFalse(session.backspace(editor))
        editor.expect("ㅋㅋㅋ")
        assertEquals(0, editor.ordinaryDeletes)
    }
}
