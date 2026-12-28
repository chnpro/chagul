package rocks.pkb.plektra

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.CommitTextCommand
import androidx.compose.ui.text.input.EditProcessor
import androidx.compose.ui.text.input.FinishComposingTextCommand
import androidx.compose.ui.text.input.SetComposingTextCommand
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Exercise the editor buffer used by the settings search field, without a keyboard or frame clock. */
class HangulSettingsSearchEditTest {
    private val editor = EditProcessor()

    private fun composingLast(text: String): TextFieldValue {
        val prefix = text.dropLast(1)
        editor.reset(TextFieldValue(prefix, TextRange(prefix.length)), null)
        val active = editor.apply(listOf(SetComposingTextCommand(text.takeLast(1), 1)))
        assertEquals(text, active.text)
        assertEquals(TextRange(prefix.length, text.length), active.composition)
        return active
    }

    private fun finish(): TextFieldValue =
        editor.apply(listOf(FinishComposingTextCommand())).also { assertNull(it.composition) }

    private fun selectBeforeNextFrame(text: String, range: TextRange) {
        // A native selection shortcut may still use the frame rendered before finishComposingText.
        val rendered = composingLast(text)
        val current = finish()
        val selected = resolveSearchEdit(current, rendered.copy(selection = range), rendered)
        assertEquals(text, selected.text)
        assertEquals(range, selected.selection)
        assertNull(selected.composition)
        editor.reset(selected, null)
        assertEquals(selected, editor.toTextFieldValue())
    }

    private fun typeLetters(prefix: String, suffix: String) {
        var typed = prefix
        for (letter in "LED") {
            typed += letter
            val result = editor.apply(listOf(CommitTextCommand(letter.toString(), 1)))
            assertEquals(typed + suffix, result.text)
            assertEquals(TextRange(typed.length), result.selection)
            assertNull(result.composition)
        }
    }

    @Test fun selectAllAfterTwoSyllablesReplacesBothAtFirstLetter() {
        selectBeforeNextFrame("한글", TextRange(0, 2))
        typeLetters("", "")
    }

    @Test fun selectionMatchingTheOldSyllableStillEndsComposition() {
        selectBeforeNextFrame("한", TextRange(0, 1))
        typeLetters("", "")
    }

    @Test fun partialSelectionKeepsBothNeighborsAndCaretBeforeSuffix() {
        selectBeforeNextFrame("가한나", TextRange(1, 2))
        typeLetters("가", "나")
    }

    @Test fun reversedSelectionRetainsDirectionUntilReplacement() {
        selectBeforeNextFrame("가한나", TextRange(2, 1))
        typeLetters("가", "나")
    }

    @Test fun switchingWithoutSelectionKeepsOriginalTextAndAppends() {
        val rendered = composingLast("한")
        val current = finish()
        val accepted = resolveSearchEdit(rendered, current, rendered)
        assertEquals(TextFieldValue("한", TextRange(1)), accepted)
        editor.reset(accepted, null)
        typeLetters("한", "")
    }

    @Test fun settledSelectionIsUsedWithoutReplayingAnyPreviousRange() {
        composingLast("한글")
        val current = finish()
        val selected = current.copy(selection = TextRange(0, 2))
        val accepted = resolveSearchEdit(current, selected, current)
        assertEquals(selected, accepted)
        editor.reset(accepted, null)
        typeLetters("", "")
    }

    @Test fun newComposingInputKeepsItsOwnSpan() {
        val current = TextFieldValue("가", TextRange(1))
        editor.reset(current, null)
        val proposed = editor.apply(listOf(SetComposingTextCommand("하", 1)))
        val accepted = resolveSearchEdit(current, proposed, current)
        assertEquals(proposed, accepted)
        assertEquals(TextRange(1, 2), accepted.composition)
        editor.reset(accepted, null)
        val next = editor.apply(listOf(SetComposingTextCommand("한", 1)))
        assertEquals("가한", next.text)
        assertEquals(next, resolveSearchEdit(accepted, next, accepted))
    }

    @Test fun movingCaretAfterSelectionWritesAtTheNewPosition() {
        selectBeforeNextFrame("한글", TextRange(0, 2))
        val selected = editor.toTextFieldValue()
        val moved = selected.copy(selection = TextRange(1))
        val accepted = resolveSearchEdit(selected, moved, selected)
        assertEquals(moved, accepted)
        editor.reset(accepted, null)
        typeLetters("한", "글")
    }

    @Test fun clearingOrReplacingQueryDiscardsPriorSelectionAndComposition() {
        val active = composingLast("가한나")
        val cleared = resolveSearchEdit(active, TextFieldValue(), active)
        assertEquals(TextFieldValue(), cleared)
        val replacement = TextFieldValue("다음", TextRange(1))
        val accepted = resolveSearchEdit(active.copy(selection = TextRange(0, 3)), replacement, active)
        assertEquals(replacement, accepted)
        editor.reset(accepted, null)
        typeLetters("다", "음")
    }

    @Test fun movingLeftBeforeTheNextFrameDoesNotRestoreTheLastSyllable() {
        selectBeforeNextFrame("가한나", TextRange(2))
        val moved = editor.toTextFieldValue()
        val selected = moved.copy(selection = TextRange(2, 1))
        editor.reset(resolveSearchEdit(moved, selected, moved), null)
        typeLetters("가", "나")
    }

    @Test fun newComposingRegionOnAnExistingWordIsPreserved() {
        val current = TextFieldValue("가한나", TextRange(3))
        val newRegion = current.copy(selection = TextRange(2), composition = TextRange(1, 2))
        assertEquals(newRegion, resolveSearchEdit(current, newRegion, current))
    }
}
