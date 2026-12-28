package rocks.pkb.plektra.inputmethod

import android.view.KeyEvent
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.SurroundingText
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import rocks.pkb.plektra.inputmethod.expansion.PrefixlessSnippets
import rocks.pkb.plektra.inputmethod.expansion.PrefixlessSnippets.Result

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PrefixlessSnippetSessionTest {
    private val editor = HangulTestEditor()
    private var current: InputConnection? = editor
    private val entries = mutableMapOf("addr" to "  My\nAddress ", "a" to "b", "ad" to "short", "b" to "c")
    private val noSpace = mutableSetOf<String>()
    private val session = PrefixlessSnippets({ current }, {
        entries.mapValues { (key, text) -> PrefixlessSnippets.Rule(text, key !in noSpace) }
    }) {
        check("{clipboard}" !in it)
        it
    }
    private val down = KeyEvent(100L, 100L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SPACE, 0)
    private val up = KeyEvent.changeAction(down, KeyEvent.ACTION_UP)

    private fun type(text: String, owner: InputConnection = checkNotNull(current)) {
        for (ch in text) assertTrue(session.type(owner, ch.toString()) { owner.commitText(ch.toString(), 1) })
    }

    private fun space() = session.space(checkNotNull(current))

    @Test fun offPreservesAllWhitespaceAndOnlyOnAddsOneSpace() {
        for (replacement in listOf("  leading", "trailing   ", "  A  B\nC\n", "\t한글 😀\t", "가".repeat(80))) {
            entries["addr"] = replacement
            for (addSpace in listOf(true, false)) {
                current = HangulTestEditor()
                if (addSpace) noSpace.remove("addr") else noSpace.add("addr")
                type("AdDr")
                assertEquals(Result.REPLACED, space())
                (current as HangulTestEditor).expect(replacement + if (addSpace) " " else "")
            }
        }
    }

    @Test fun sameReplacementUsesTheMatchedKeyToChooseSpacing() {
        entries["ad"] = "b"
        noSpace.add("a")
        type("AD")
        assertEquals(Result.REPLACED, space())
        type("A")
        assertEquals(Result.REPLACED, space())
        editor.expect("b b")
    }

    @Test fun changingSpacingDuringPhysicalPressLeavesDownSpaceAlone() {
        type("a")
        assertEquals(Result.PENDING, session.space(editor, down))
        noSpace.add("a")
        assertEquals(Result.SPACE_ONLY, session.release(up, 500))
        editor.expect("a ")
    }

    @Test fun offDoesNotCreateABoundaryAfterAPeriod() {
        entries["a"] = "done."
        noSpace.add("a")
        type("a")
        assertEquals(Result.REPLACED, space())
        type("b")
        assertEquals(Result.SPACE_ONLY, space())
        editor.expect("done.b")
        editor.commitText(" ", 1)
        type("b")
        assertEquals(Result.REPLACED, space())
        editor.expect("done.b c ")
    }

    @Test fun offWithoutAbsoluteOffsetsCannotAuthorizeRangeEdits() {
        noSpace.add("a")
        current = object : InputConnectionWrapper(editor, false) {
            override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int) =
                SurroundingText(editor.text, editor.caret, editor.caret, -1)
            override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? = null
            override fun setSelection(start: Int, end: Int): Boolean = throw AssertionError("unknown selection")
            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean =
                throw AssertionError("unknown source")
        }
        type("a")
        assertEquals(Result.FORWARD_SPACE, space())
        editor.expect("a")
    }

    @Test fun offRemoteCleanupUsesOnlyTheVerifiedSourceLength() {
        noSpace.add("addr")
        for (physical in listOf(false, true)) {
            val target = HangulTestEditor("안녕").apply { setSelection(0, 0) }
            val deletions = mutableListOf<Pair<Int, Int>>()
            val remote = object : InputConnectionWrapper(target, false) {
                override fun takeSnapshot(): android.view.inputmethod.TextSnapshot? = null
                override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                    deletions.add(beforeLength to afterLength)
                    return super.deleteSurroundingText(beforeLength, afterLength)
                }
            }
            current = remote
            session.onSelectionChanged(0, 0)
            type("addr")
            if (physical) {
                assertEquals(Result.PENDING, session.space(remote, down))
                assertEquals(Result.REPLACED, session.release(up, 500))
            } else assertEquals(Result.REPLACED, space())
            assertEquals(listOf(0 to (if (physical) 5 else 4)), deletions)
            target.expect("  My\nAddress 안녕")
            assertEquals(entries.getValue("addr").length, target.caret)
        }
    }

    @Test fun offRefusedRemoteCleanupIsNeverRetriedOnAnotherUp() {
        noSpace.add("a")
        var deletes = 0
        val remote = object : InputConnectionWrapper(editor, false) {
            override fun takeSnapshot(): android.view.inputmethod.TextSnapshot? = null
            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                deletes++
                return false
            }
        }
        current = remote
        type("a")
        assertEquals(Result.PENDING, session.space(remote, down))
        assertEquals(Result.UNCERTAIN, session.release(up, 500))
        assertEquals(Result.MISS, session.release(up, 500))
        assertEquals(1, deletes)
        editor.expect("ba ")
        editor.commitText("x", 1)
        editor.expect("bxa ")
    }

    @Test fun foldedExactMatchKeepsReplacementCaseWhitespaceAndNewline() {
        for (key in listOf("addr", "Addr", "ADDR")) {
            type(key)
            assertEquals(Result.REPLACED, space())
        }
        editor.expect("  My\nAddress  ".repeat(3))
    }

    @Test fun noUnicodeEquivalenceOrJamoFolding() {
        val forms = listOf("ㄱ", "ᄀ", "ㄱㅏ", "가", "가", "ㄱㅅ", "ㄳ", "ㄱㄱ", "ㄲ", "가ㄱ", "각", "확인", "ㄴemail", "_12", "한".repeat(40))
        forms.forEachIndexed { i, key -> entries[key] = "R$i" }
        for (key in forms) {
            type(key.uppercase())
            assertEquals(Result.REPLACED, space())
        }
        editor.expect(forms.indices.joinToString("") { "R$it " })
    }

    @Test fun shortAndLongKeysWaitForSpaceAndNeverChain() {
        type("a")
        editor.expect("a")
        assertEquals(Result.REPLACED, space())
        assertEquals(Result.MISS, space())
        type("ad")
        assertEquals(Result.REPLACED, space())
        type("addr")
        assertEquals(Result.REPLACED, space())
        editor.expect("b short   My\nAddress  ")
    }

    @Test fun longerWordsAndOverflowCannotMatchSuffix() {
        for (key in listOf("address", "myaddr", "x".repeat(41) + "addr")) {
            type(key)
            assertNotEquals(Result.REPLACED, space())
            editor.commitText(" ", 1)
        }
        editor.expect("address myaddr " + "x".repeat(41) + "addr ")
    }

    @Test fun preExistingLeftAndRightLettersBlockExpansion() {
        editor.commitText("my", 1)
        type("addr")
        assertNotEquals(Result.REPLACED, space())
        editor.commitText(" ess", 1)
        editor.setSelection(7, 7)
        type("addr")
        assertEquals(Result.SPACE_ONLY, space())
        editor.expect("myaddr address")
    }

    @Test fun parenthesesAreOutsideTheVerifiedRange() {
        editor.commitText("()", 1)
        editor.setSelection(1, 1)
        type("ad")
        assertEquals(Result.REPLACED, space())
        editor.expect("(short )")
    }

    @Test fun pastedAndReexposedWordsDoNotBecomeDirectInput() {
        editor.commitText("addr", 1)
        assertEquals(Result.SPACE_ONLY, space())
        editor.commitText(" ", 1)
        type("addrx")
        session.delete(editor)
        editor.deleteSurroundingText(1, 0)
        assertEquals(Result.SPACE_ONLY, space())
        editor.expect("addr addr")
    }

    @Test fun verifiedTypoDeletionCanContinueWithNewDirectKeys() {
        type("adq")
        session.delete(editor)
        editor.deleteSurroundingText(1, 0)
        type("dr")
        assertEquals(Result.REPLACED, space())
    }

    @Test fun identicalTextElsewhereCannotReuseTheOriginalRange() {
        editor.commitText("addr ", 1)
        type("addr")
        editor.setSelection(4, 4)
        assertEquals(Result.SPACE_ONLY, space())
        editor.expect("addr addr")
    }

    @Test fun selectionAndCursorRoundTripInvalidateEvidence() {
        type("addr")
        editor.setSelection(1, 4)
        session.onSelectionChanged(1, 4)
        editor.setSelection(4, 4)
        assertEquals(Result.SPACE_ONLY, space())
        editor.commitText(" ", 1)
        type("addr")
        editor.setSelection(8, 8)
        session.onSelectionChanged(8, 8)
        editor.setSelection(9, 9)
        assertEquals(Result.SPACE_ONLY, space())
    }

    @Test fun replacingConnectionOrRestartingDropsOwnership() {
        type("addr")
        current = InputConnectionWrapper(editor, false)
        assertEquals(Result.SPACE_ONLY, space())
        editor.commitText(" ", 1)
        type("addr")
        session.clear()
        assertEquals(Result.SPACE_ONLY, space())
    }

    @Test fun externalChangeEvenToAnotherAllowedSpellingFails() {
        type("addr")
        editor.buffer.replace(0, 4, "ADDR")
        assertEquals(Result.SPACE_ONLY, space())
        editor.expect("ADDR")
    }

    @Test fun clipboardRuleIsRejectedBeforeExpandingVariables() {
        entries["a"] = "prefix {clipboard}"
        type("a")
        assertEquals(Result.SPACE_ONLY, space())
        editor.expect("a")
    }

    @Test fun hardwareSpaceAppearsOnDownAndReleasesExactlyOnce() {
        type("a")
        assertEquals(Result.PENDING, session.space(editor, down))
        editor.expect("a ")
        assertEquals(Result.REPLACED, session.release(up, 500))
        assertEquals(Result.MISS, session.release(up, 500))
        editor.expect("b ")
    }

    @Test fun cancelRepeatAndHoldNeverExpandOrAppendAnotherSpace() {
        for (event in listOf(KeyEvent.changeFlags(up, KeyEvent.FLAG_CANCELED),
            KeyEvent.changeTimeRepeat(up, 130L, 1), KeyEvent.changeTimeRepeat(up, 600L, 0))) {
            type("a")
            assertEquals(Result.PENDING, session.space(editor, down))
            assertEquals(Result.SPACE_ONLY, session.release(event, 500))
        }
        editor.expect("a ".repeat(3))
    }

    @Test fun anotherKeyOrExternalWriteBetweenEdgesAbandonsThePress() {
        type("a")
        session.space(editor, down)
        type("a")
        assertEquals(Result.MISS, session.release(up, 500))
        session.space(editor, down)
        editor.commitText("x", 1)
        assertEquals(Result.SPACE_ONLY, session.release(up, 500))
        editor.expect("a a x")
    }

    @Test fun unresolvedComposingRangeIsNeverReplaced() {
        type("addr")
        editor.setComposingRegion(0, 4)
        assertEquals(Result.FORWARD_SPACE, space())
        editor.expect("addr", "addr")
    }

    @Test fun recordingEditorIsReadOnlyAfterPublication() {
        val recording = BatchedHangulConnection(editor)
        current = recording
        type("a")
        assertEquals(Result.REPLACED, space())
        assertEquals(0, recording.readsWithPendingEdits)
        editor.expect("b ")
    }

    @Test fun delayedBatchCannotTriggerALateRetry() {
        val recording = BatchedHangulConnection(editor)
        current = recording
        recording.beginBatchEdit()
        type("a")
        assertEquals(Result.SPACE_ONLY, space())
        recording.endBatchEdit()
        assertEquals(Result.SPACE_ONLY, space())
        editor.expect("a")
    }

    @Test fun webViewWithoutAbsoluteOffsetsNeverReceivesRangeEdits() {
        current = object : InputConnectionWrapper(editor, false) {
            override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int) =
                SurroundingText(editor.text, editor.caret, editor.caret, -1)
            override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? = null
            override fun setSelection(start: Int, end: Int): Boolean = error("unknown range")
        }
        type("addr")
        assertNotEquals(Result.REPLACED, space())
        editor.expect("addr")
    }

    @Test fun rejectedOrSilentlyIgnoredSelectionCannotInsertOrDelete() {
        for (answer in listOf(false, true)) {
            current = object : InputConnectionWrapper(editor, false) {
                override fun setSelection(start: Int, end: Int) = answer
            }
            type("a")
            assertEquals(Result.UNCERTAIN, space())
            editor.commitText(" ", 1)
        }
        editor.expect("a a ")
        assertEquals(0, editor.ordinaryDeletes)
    }

    @Test fun wrongPublishedSelectionIsNotOverwrittenOrMoved() {
        current = object : InputConnectionWrapper(editor, false) {
            override fun setSelection(start: Int, end: Int) = super.setSelection(0, 2)
        }
        type("addr")
        assertEquals(Result.UNCERTAIN, space())
        editor.expect("addr")
        assertEquals(2, editor.caret)
    }

    @Test fun silentCommitFailureCannotRunReplacementAgain() {
        var attempts = 0
        current = object : InputConnectionWrapper(editor, false) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                if (text != "b ") return super.commitText(text, newCursorPosition)
                attempts++
                return true
            }
        }
        type("a")
        assertEquals(Result.UNCERTAIN, space())
        assertEquals(1, attempts)
        editor.expect("a")
        editor.commitText("x", 1)
        editor.expect("ax")
    }

    @Test fun changedConnectionDuringSelectionCannotReceiveTheOutput() {
        current = object : InputConnectionWrapper(editor, false) {
            override fun setSelection(start: Int, end: Int): Boolean {
                current = HangulTestEditor()
                return true
            }
        }
        type("a")
        assertEquals(Result.UNCERTAIN, space())
        editor.expect("a")
        (current as HangulTestEditor).expect("")
    }

    @Test fun failedCommitIsNotRetried() {
        var attempts = 0
        current = object : InputConnectionWrapper(editor, false) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                if (text != "b ") return super.commitText(text, newCursorPosition)
                attempts++
                return false
            }
        }
        type("a")
        assertEquals(Result.UNCERTAIN, space())
        assertEquals(1, attempts)
        editor.expect("a")
        editor.commitText("x", 1)
        editor.expect("ax")
    }

    @Test fun exceptionAfterARealEditDoesNotReplaySpaceOrRestoreSource() {
        var commits = 0
        current = object : InputConnectionWrapper(editor, false) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                val ok = super.commitText(text, newCursorPosition)
                if (text == "b ") {
                    commits++
                    throw IllegalStateException()
                }
                return ok
            }
        }
        type("a")
        assertEquals(Result.UNCERTAIN, space())
        assertEquals(1, commits)
        editor.expect("b ")
    }
}
