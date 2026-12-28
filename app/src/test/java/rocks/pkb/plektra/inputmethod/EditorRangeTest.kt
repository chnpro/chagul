package rocks.pkb.plektra.inputmethod

import android.text.InputType
import android.view.inputmethod.EditorInfo
import rocks.pkb.plektra.core.InputContextState

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.InputConnection
import android.view.inputmethod.SurroundingText
import java.lang.reflect.Proxy
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import rocks.pkb.plektra.EditorSession
import rocks.pkb.plektra.core.AutoSpaceTracker
import rocks.pkb.plektra.data.layout.LayoutMapping
import rocks.pkb.plektra.data.layout.TapMapping
import rocks.pkb.plektra.inputmethod.suggestions.SuggestionButtonHandler

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 30, 33, 34])
class EditorRangeTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val view by lazy { View(context) }
    private val taps = MultiTapController(Handler(Looper.getMainLooper()), 400)
    private val mapping = LayoutMapping("a", "A", multiTapEnabled = true,
        taps = listOf(TapMapping("a", "A"), TapMapping("ä", "Ä")))

    private class Editor(var text: String) {
        var a = text.length
        var b = a
        var offset = 0
        var clipTail = false
        var allowHistory = false
        var learningCalls = 0
        private fun fragment() = text.substring(offset.coerceAtLeast(0), if (clipTail) b else text.length)
        var reads = 0
        var modernReads = 0
        var deletes = 0
        var selects = 0
        var commits = 0
        var replacements = 0
        var spaces = 0
        var successes = 0
        var readable = true
        var acceptSelection = true
        var applyEdit = true
        var reply = true
        var afterSelection: () -> Unit = {}
        var afterWrite: () -> Unit = {}
        val writes get() = commits + replacements
        private fun edit(left: Int, right: Int, value: String): Boolean {
            if (value.endsWith(" ")) spaces++
            if (applyEdit) {
                text = text.replaceRange(left, right, value)
                a = left + value.length
                b = a
            }
            afterWrite()
            return reply
        }

        val ic = Proxy.newProxyInstance(InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java)) { _, method, arguments ->
            val args = arguments.orEmpty()
            when (method.name) {
                "getSurroundingText" -> {
                    reads++
                    modernReads++
                    check(Build.VERSION.SDK_INT >= 31)
                    if (readable && offset >= 0) SurroundingText(fragment(), a - offset, b - offset, offset) else null
                }
                "getExtractedText" -> {
                    reads++
                    if (readable) ExtractedText().also {
                        it.text = fragment()
                        it.startOffset = offset
                        it.selectionStart = a - offset
                        it.selectionEnd = b - offset
                    } else null
                }
                "getTextBeforeCursor" -> if (readable) text.take(a).takeLast(args[0] as Int) else null
                "getTextAfterCursor" -> if (readable) text.drop(b).take(args[0] as Int) else null
                "setSelection" -> {
                    selects++
                    if (acceptSelection) {
                        a = args[0] as Int
                        b = args[1] as Int
                        afterSelection()
                    }
                    acceptSelection
                }
                "deleteSurroundingText" -> { deletes++; false }
                "commitText" -> { commits++; edit(a, b, args[0].toString()) }
                "replaceText" -> {
                    check(Build.VERSION.SDK_INT >= 34)
                    replacements++
                    edit(args[0] as Int, args[1] as Int, args[2].toString())
                }
                else -> false
            }
        } as InputConnection

        fun bind(): EditorSession = EditorSession(ic, { true }, { allowHistory }).also { EditorSession.active = it }
    }

    private fun button(e: Editor): View.OnClickListener {
        val session = e.bind()
        session.suggestion = EditorRange.read(e.ic)
        return SuggestionButtonHandler.createSuggestionClickListener("hello", e.ic,
            shouldDisableAutoCapitalize = true, onSuggestionCommitted = {
                e.successes++
                if (session.canRecord()) e.learningCalls++ // Synthetic observer, no database or input log.
            })
    }

    private fun tap(e: Editor) = taps.handleTap(KeyEvent.KEYCODE_A, mapping, false, e.ic)

    @After fun clean() {
        taps.cancelAll()
        EditorSession.active = null
        AutoSpaceTracker.clear()
    }

    @Test fun oneConfirmedRequestUsesSupportedApiAndConsumesCandidate() {
        val editor = Editor("한 😀 hel").apply { allowHistory = true }
        val click = button(editor)
        repeat(2) { click.onClick(view) }
        assertEquals("한 😀 hello ", editor.text)
        assertEquals(editor.text.length, editor.a)
        assertEquals(editor.a, editor.b)
        assertEquals(1, editor.writes)
        assertEquals(1, editor.spaces)
        assertEquals(1, editor.successes)
        assertEquals(1, editor.learningCalls)
        assertEquals(0, editor.deletes)
        assertEquals(if (Build.VERSION.SDK_INT >= 34) 1 else 0, editor.replacements)
        assertEquals(if (Build.VERSION.SDK_INT < 34) 1 else 0, editor.selects)
        assertEquals(Build.VERSION.SDK_INT >= 31, editor.modernReads > 0)
    }

    @Test fun movementSelectionExternalEditAndCompositionInvalidatePriorCandidate() {
        for (change in 0..4) {
            val e = Editor("abc hel")
            val click = button(e)
            when (change) {
                0 -> { e.a = 3; e.b = 3 }
                1 -> e.a = 4
                2 -> e.text = "xyz hel"
                3 -> EditorSession.active!!.apply { composingStart = 0; composingEnd = 3 }
                else -> e.bind()
            }
            click.onClick(view)
            assertEquals(0, e.selects + e.deletes + e.writes + e.successes)
        }
    }

    @Test fun deniedOrUnverifiableRangeNeverDeletes() {
        for (initial in listOf("a".repeat(100), "hel\u0301", "hel\u200d😀", "hel")) {
            val e = Editor(initial)
            if (initial == "hel") e.offset = -1
            if (initial.startsWith("hel") && initial.length > 3) { e.a = 3; e.b = 3 }
            button(e).onClick(view)
            assertEquals(initial, e.text)
            assertEquals(0, e.selects + e.deletes + e.writes)
        }
    }

    @Test fun delayedFalseOrMissingResultNeverRetriesOrLearns() {
        for (mode in 0..4) {
            val e = Editor("hel").apply { allowHistory = true }
            val click = button(e)
            when (mode) {
                0 -> e.applyEdit = false
                1 -> e.reply = false
                2 -> e.afterWrite = { e.readable = false }
                3 -> e.afterWrite = { e.bind() }
                else -> { e.reply = false; e.applyEdit = false }
            }
            repeat(2) { click.onClick(view) }
            assertEquals(1, e.writes)
            assertEquals(1, e.spaces)
            assertEquals(0, e.successes + e.deletes + e.learningCalls)
            assertEquals(if (e.applyEdit) "hello " else "hel", e.text)
            assertFalse(AutoSpaceTracker.isPending())
        }
    }

    @Test @Config(sdk = [29, 30, 33])
    fun selectionFailureOrReusedConnectionDuringSelectionStopsBeforeCommit() {
        for (accepted in listOf(false, true)) {
            val e = Editor("hel")
            e.acceptSelection = accepted
            e.afterSelection = { e.bind() }
            button(e).onClick(view)
            assertEquals(1, e.selects)
            assertEquals(0, e.deletes + e.writes + e.successes)
            assertEquals("hel", e.text)
        }
    }

    @Test fun suggestionsRespectPunctuationAndExistingSpaces() {
        for (tail in listOf(" ", ",", ".", "!", "\n")) {
            val e = Editor("hel$tail").apply { a = 3; b = 3 }
            button(e).onClick(view)
            assertEquals("hello$tail", e.text)
            assertEquals(5, e.a)
            assertEquals(0, e.spaces + e.deletes)
        }
    }

    @Test fun protectedOrFinishedEditorDoesNotReadOrWriteFromOldButton() {
        val e = Editor("hel")
        val click = button(e)
        val reads = e.reads
        EditorSession.active!!.allowsInspection = { false }
        assertNull(EditorRange.read(e.ic))
        click.onClick(view)
        EditorSession.active = null
        click.onClick(view)
        assertEquals(reads, e.reads)
        assertEquals(0, e.writes + e.selects + e.deletes)
    }

    @Test fun ownSelectionCyclesAt399ButNotAt400Milliseconds() {
        val e = Editor("한😀")
        e.bind()
        tap(e)
        taps.onSelection(e.a, e.b, -1, -1)
        shadowOf(Looper.getMainLooper()).idleFor(399, TimeUnit.MILLISECONDS)
        assertTrue(tap(e).replacedInWindow)
        shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS)
        assertFalse(tap(e).replacedInWindow)
        assertEquals("한😀äa", e.text)
        assertEquals(0, e.deletes)
    }

    @Test fun cursorPasteRebindCombiningMarkOrUnreadableTextStartsFresh() {
        for (mode in 0..4) {
            taps.finalizeCycle()
            val e = Editor("가😀")
            e.bind()
            tap(e)
            when (mode) {
                0 -> taps.onSelection(0, 0, -1, -1)
                1 -> { e.text += "pastea"; e.a += 6; e.b = e.a }
                2 -> e.bind()
                3 -> { e.text += "\u0301"; e.a++; e.b++ }
                else -> e.readable = false
            }
            val before = e.text
            assertFalse(tap(e).replacedInWindow)
            assertEquals(before + "a", e.text)
            assertEquals(0, e.deletes)
        }
    }

    @Test fun failedMultiTapDoesNotInsertTwiceOrOwnTheNextCharacter() {
        val e = Editor("")
        e.bind()
        tap(e)
        e.reply = false
        val result = tap(e)
        assertTrue(result.handled)
        assertFalse(result.verified)
        assertEquals("ä", e.text)
        assertEquals(2, e.writes)
        e.reply = true
        tap(e)
        assertEquals("äa", e.text)
        assertEquals(0, e.deletes)
    }

    @Test fun nonzeroFragmentUsesAbsoluteCursorAndClippedResponsesAreRejected() {
        val prefix = "abc ".repeat(22)
        val e = Editor(prefix + "hel").apply { offset = 8 }
        button(e).onClick(view)
        assertEquals(prefix + "hello ", e.text)
        assertEquals(e.text.length, e.a)
        assertEquals(1, e.writes)
        assertEquals(0, e.deletes)
        for (clipEnd in listOf(false, true)) {
            val cut = Editor(prefix + "helvetica").apply {
                a = prefix.length + 3
                b = a
                offset = if (clipEnd) 8 else prefix.length
                clipTail = clipEnd
            }
            button(cut).onClick(view)
            assertEquals(0, cut.writes + cut.selects + cut.deletes)
            assertEquals(prefix + "helvetica", cut.text)
        }
    }

    @Test fun passwordAndWebEmailPermitOrdinaryKeysWithoutInspectionAndPrivateWordDoesNotLearn() {
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_NORMAL)) {
            val policy = InputContextState.fromEditorInfo(EditorInfo().apply {
                inputType = InputType.TYPE_CLASS_TEXT or variation
                imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            })
            val e = Editor("hel").apply { allowHistory = !policy.shouldDisablePersonalizedLearning }
            val session = e.bind()
            session.allowsInspection = { !policy.shouldDisableSuggestions }
            session.suggestion = EditorRange.read(e.ic)
            SuggestionButtonHandler.createSuggestionClickListener("hello", e.ic,
                shouldDisableAutoCapitalize = true, onSuggestionCommitted = {
                    if (session.canRecord()) e.learningCalls++
                }).onClick(view)
            if (variation == InputType.TYPE_TEXT_VARIATION_NORMAL) {
                assertEquals("hello ", e.text)
            } else {
                repeat(2) { tap(e) }
                assertEquals("helaa", e.text)
                assertEquals(0, e.reads + e.selects + e.deletes)
            }
            assertEquals(0, e.learningCalls)
        }
    }

    @Test fun addWordSpaceDoesNotMarkOrRetryAnUnconfirmedWrite() {
        for (rejected in listOf(true, false)) {
            val e = Editor("hel").apply { reply = !rejected; applyEdit = rejected }
            e.bind()
            AddWordCommitHelper.commitAutoSpaceAfterAddWord(e.ic)
            assertEquals(1, e.spaces)
            assertEquals(1, e.writes)
            assertFalse(AutoSpaceTracker.isPending())
        }
    }
}
