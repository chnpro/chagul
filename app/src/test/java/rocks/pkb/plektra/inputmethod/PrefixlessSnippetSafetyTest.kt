package rocks.pkb.plektra.inputmethod

import android.text.InputType
import android.text.Selection
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.TextSnapshot
import android.widget.EditText
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PrefixlessSnippetSafetyTest : HangulTapFixture() {
    private val space = KeyEvent.KEYCODE_SPACE
    private val flagged = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    private val bar get() = field("candidatesBarController").get(service) as CandidatesBarController

    @Before fun enable() {
        SettingsManager.setPrefixlessEnabled(app, true)
        for (key in listOf("ㄱ", "ㄱㅅ", "addr")) {
            assertTrue(SettingsManager.editSnippet(app, SettingsManager.getSnippets(app), null, key, "OK", true))
        }
    }

    @Test fun plainEditTextBeforeFirstInputViewCanExpand() {
        val view = EditText(app).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            setText("")
            setSelection(0)
        }
        val info = EditorInfo()
        val connection = requireNotNull(view.onCreateInputConnection(info))
        assertEquals(InputType.TYPE_CLASS_TEXT, info.inputType)
        start(type = info.inputType, connection = connection)
        keys("rt")
        val event = down(space)
        assertEquals("ㄱㅅ ", view.text.toString())
        up(event)
        assertEquals("OK ", view.text.toString())
        assertEquals(3, view.selectionStart)
        assertEquals(3, view.selectionEnd)
    }

    @Test fun editorChangesAreNotTreatedAsImeAddedFlags() {
        for (change in listOf<(EditorInfo) -> Unit>(
            { it.inputType = InputType.TYPE_CLASS_TEXT },
            { it.inputType = it.inputType or InputType.TYPE_TEXT_FLAG_MULTI_LINE },
            { it.inputType = it.inputType or InputType.TYPE_TEXT_VARIATION_PASSWORD },
            { it.imeOptions = it.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING }
        )) {
            start()
            keys("r")
            val event = down(space)
            change(requireNotNull(service.currentInputEditorInfo))
            up(event)
            editor.expect("ㄱ ")
        }
    }

    private enum class Response { IMMEDIATE, LATE, IGNORE, REFUSE, THROW, REJECT_COMMIT }

    private inner class Recording(val target: HangulTestEditor, val response: Response) :
        InputConnectionWrapper(target, false) {
        val queued = mutableListOf<Pair<Int, Int>>()
        var requestedRange = false
        var commits = 0

        override fun setSelection(start: Int, end: Int): Boolean {
            if (start != end) requestedRange = true
            return when (response) {
                Response.LATE -> queued.add(start to end)
                Response.IGNORE -> true
                Response.REFUSE -> false
                Response.THROW -> error("selection unavailable")
                else -> super.setSelection(start, end)
            }
        }

        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
            if (text == "OK " || text == "OK") {
                commits++
                if (response == Response.REJECT_COMMIT) return false
            }
            return super.commitText(text, newCursorPosition)
        }

        fun publish(notify: Boolean = true) {
            for ((a, b) in queued) {
                val old = target.caret
                target.setSelection(a, b)
                if (notify) service.onUpdateSelection(old, old, a, b, -1, -1)
            }
            queued.clear()
        }
    }

    private fun attempt(response: Response, touch: Boolean = false): Recording {
        if (touch) {
            SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL)
            service.setInputView(service.onCreateInputView())
        }
        val connection = Recording(HangulTestEditor(), response)
        start(connection.target, type = flagged, connection = connection)
        if (touch) service.onWindowShown()
        keys("r")
        editor.expect("ㄱ", "ㄱ")
        if (touch) bar.letterView().touchKey("space") else press(space)
        return connection
    }

    private fun expectCaret(text: String, caret: Int = text.length) {
        assertEquals(text, editor.text)
        assertEquals(caret, Selection.getSelectionStart(editor.buffer))
        assertEquals(caret, editor.caret)
    }

    private fun late(touch: Boolean, notify: Boolean = true) {
        val c = attempt(Response.LATE, touch)
        val source = if (touch) "ㄱ" else "ㄱ "
        assertEquals(source, editor.text)
        c.publish(notify)
        keys("s")
        expectCaret(source + "ㄴ")
        assertEquals(0, c.commits)
        assertFalse(c.requestedRange)
    }

    @Test fun delayedPhysicalSelectionCannotEraseSourceOnFollowingKey() = late(false)
    @Test fun delayedTouchSelectionCannotEraseSourceOnFollowingKey() = late(true)
    @Test fun delayedPublicationWithoutCallbackCannotEraseSource() = late(false, false)

    @Test fun delayedPublicationAfterOuterBatchPreservesSource() {
        val target = HangulTestEditor()
        val c = Recording(target, Response.LATE)
        start(target, type = flagged, connection = c)
        keys("r")
        val event = down(space)
        c.beginBatchEdit()
        up(event)
        c.endBatchEdit()
        c.publish()
        keys("s")
        expectCaret("ㄱ ㄴ")
    }

    @Test fun delayedSelectionAndBackspaceDeleteOnlyTheSpace() {
        val c = attempt(Response.LATE)
        c.publish()
        press(KeyEvent.KEYCODE_DEL)
        expectCaret("ㄱ")
    }

    @Test fun delayedSelectionDoesNotOverrideNewCursor() {
        val c = attempt(Response.LATE)
        c.publish()
        editor.setSelection(1, 1)
        service.onUpdateSelection(2, 2, 1, 1, -1, -1)
        keys("s")
        expectCaret("ㄱㄴ ", 2)
    }

    @Test fun oldConnectionPublicationCannotLeaveSelectedTextOrEditNewField() {
        val c = attempt(Response.LATE)
        start(HangulTestEditor("ㄱ "), type = flagged)
        c.publish(false)
        keys("s")
        expectCaret("ㄱ ㄴ")
        c.target.expect("ㄱ ")
        assertEquals(c.target.caret, Selection.getSelectionStart(c.target.buffer))
        c.target.commitText("x", 1)
        assertEquals("ㄱ x", c.target.text)
    }

    @Test fun ignoredRejectedAndThrowingSelectionPreserveTheNextKey() {
        for (response in listOf(Response.IGNORE, Response.REFUSE, Response.THROW)) {
            val c = attempt(response)
            keys("s")
            expectCaret("ㄱ ㄴ")
            assertEquals(0, c.commits)
        }
    }

    @Test fun failedCommitIsNotReplayedOrLeftSelected() {
        val c = attempt(Response.REJECT_COMMIT)
        keys("s")
        expectCaret("ㄱ ㄴ")
        assertEquals(1, c.commits)
    }

    @Test fun publishedRangeCommitsOnceThenAcceptsTheNextKey() {
        val c = attempt(Response.IMMEDIATE)
        keys("s")
        expectCaret("OK ㄴ")
        assertEquals(1, c.commits)
        assertFalse(c.requestedRange)
    }

    @Test fun sameTextAtAnotherOffsetIsNotOwnedOnUp() {
        start(HangulTestEditor("ㄱ "), type = flagged)
        keys("r")
        val event = down(space)
        editor.setSelection(2, 2)
        up(event)
        keys("s")
        expectCaret("ㄱ ㄴㄱ ", 3)
    }

    @Test fun observableCompositionNeverQueuesSelectionOnADelayingEditor() {
        val target = HangulTestEditor()
        val queued = mutableListOf<Pair<Int, Int>>()
        val connection = object : InputConnectionWrapper(target, false) {
            override fun takeSnapshot(): TextSnapshot? = target.takeSnapshot()
            override fun setSelection(start: Int, end: Int) = queued.add(start to end)
        }
        start(target, type = flagged, connection = connection)
        keys("r")
        press(space)
        for ((a, b) in queued) target.setSelection(a, b)
        keys("s")
        expectCaret("OK ㄴ")
        assertTrue(queued.isEmpty())
    }

    @Test fun rangeOnlyDelayCannotAffectFollowingTextOnAnOpaqueConnection() {
        val target = HangulTestEditor("()")
        target.setSelection(1, 1)
        val queued = mutableListOf<Pair<Int, Int>>()
        val connection = object : InputConnectionWrapper(target, false) {
            override fun setSelection(start: Int, end: Int) =
                if (start == end) super.setSelection(start, end) else queued.add(start to end)
        }
        start(target, type = flagged, connection = connection)
        keys("rt")
        press(space)
        for ((a, b) in queued) target.setSelection(a, b)
        keys("s")
        expectCaret("(OK ㄴ)", 5)
        assertTrue(queued.isEmpty())
    }

    @Test fun changedSourceAfterInsertionCannotAuthorizeDeletion() {
        val target = HangulTestEditor()
        var deletes = 0
        val connection = object : InputConnectionWrapper(target, false) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                val ok = super.commitText(text, newCursorPosition)
                if (text == "OK ") target.buffer.insert(target.caret, "X")
                return ok
            }
            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                deletes++
                return super.deleteSurroundingText(beforeLength, afterLength)
            }
        }
        start(target, type = flagged, connection = connection)
        keys("r")
        press(space)
        assertEquals(0, deletes)
        assertEquals("OK Xㄱ ", target.text)
        assertEquals(target.caret, Selection.getSelectionStart(target.buffer))
    }

    @Test fun silentRegionRejectionNeverCommitsOverAnUnprovenRange() {
        val target = object : HangulTestEditor() {
            override fun setComposingRegion(start: Int, end: Int) = true
        }
        start(target, type = flagged)
        keys("r")
        press(space)
        keys("s")
        expectCaret("ㄱ ㄴ")
    }

    @Test fun refusedCleanupCannotCauseARetryOrEraseTheSource() {
        val target = HangulTestEditor()
        var attempts = 0
        val connection = object : InputConnectionWrapper(target, false) {
            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                assertEquals(0, beforeLength)
                assertEquals("ㄱ ", target.text.substring(target.caret, target.caret + afterLength))
                attempts++
                return false
            }
        }
        start(target, type = flagged, connection = connection)
        keys("r")
        val event = down(space)
        up(event)
        up(event)
        keys("s")
        assertEquals(1, attempts)
        expectCaret("OK ㄴㄱ ", 4)
    }

    @Test fun duplicateOrdinaryAndPrefixDownMustNotAddASpace() {
        SettingsManager.setDoubleSpaceToPeriod(app, true)
        SettingsManager.setSnippetsEnabled(app, true)
        switchTo(englishQwerty())
        for ((source, expected) in listOf("word" to "word ", "!addr" to "OK ")) {
            start(HangulTestEditor(source), type = flagged)
            time += 100
            val event = hardwareEdge(space, time)
            send(event)
            send(KeyEvent(event))
            up(event)
            expectCaret(expected)
        }
    }

    private fun send(event: KeyEvent): Boolean {
        val handled = service.onKeyDown(space, event)
        if (!handled) editor.sendKeyEvent(event)
        return handled
    }

    private fun first(): KeyEvent {
        switchTo(englishQwerty())
        start(type = flagged)
        keys("addr")
        time += 100L
        val event = hardwareEdge(space, time, scan = 57)
        assertTrue(send(event))
        expectCaret("addr ")
        return event
    }

    private fun duplicate(downTwice: Boolean, upTwice: Boolean) {
        val event = first()
        if (downTwice) send(KeyEvent(event))
        up(event)
        if (upTwice) up(event)
        expectCaret("OK ")
        assertTrue(send(KeyEvent(event)))
        up(event)
        expectCaret("OK ")
    }

    @Test fun duplicateDownIsConsumedBeforeAppFallback() = duplicate(true, false)
    @Test fun duplicateUpAndLateReplayCannotEditAgain() = duplicate(false, true)
    @Test fun bothEdgesCanBeRedelivered() = duplicate(true, true)

    @Test fun overlappingTypingAndDelayedDuplicateCannotReopenPress() {
        val event = first()
        keys("xyz")
        send(KeyEvent(event))
        up(event)
        expectCaret("addr xyz")
    }

    @Test fun staleEdgesCannotInsertIntoReplacementConnection() {
        val event = first()
        val previous = editor
        start(type = flagged)
        send(KeyEvent(event))
        up(event)
        expectCaret("")
        previous.expect("addr ")
    }

    @Test fun distinctSpaceAndSecondKeyboardAreNotDuplicates() {
        for (otherDevice in listOf(false, true)) {
            val event = first()
            up(event)
            val next = hardwareEdge(space, if (otherDevice) time else time + 40,
                device = if (otherDevice) 6 else 5, scan = 57)
            send(next)
            up(next)
            expectCaret("OK  ")
        }
    }

    @Test fun realRepeatCancelsExpansionAndHoldDoesNotExpand() {
        val event = first()
        send(KeyEvent.changeTimeRepeat(event, time + 150, 1))
        up(event, 180)
        expectCaret("addr  ")
        val held = first()
        up(held, 500)
        expectCaret("addr ")
    }

    @Test fun canceledPressDoesNotAcceptLateEdges() {
        val event = first()
        up(event, flags = KeyEvent.FLAG_CANCELED)
        send(KeyEvent(event))
        up(event)
        expectCaret("addr ")
    }

    @Test fun ordinaryWordStillGetsDoubleSpacePeriodAndModifiedSpaceDoesNotExpand() {
        SettingsManager.setDoubleSpaceToPeriod(app, true)
        switchTo(englishQwerty())
        start(type = flagged)
        keys("word")
        press(space)
        press(space)
        expectCaret("word. ")
        keys("addr")
        press(space, KeyEvent.META_SHIFT_ON)
        expectCaret("word. addr ")
    }

    @Test fun screenTapCancelsPhysicalCandidateAndLateReplay() {
        SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL)
        service.setInputView(service.onCreateInputView())
        start(type = flagged)
        service.onWindowShown()
        keys("r")
        val event = down(space)
        bar.letterView().touchKey("space")
        send(KeyEvent(event))
        up(event)
        expectCaret("ㄱ  ")
    }

    private fun between(left: String, right: String) =
        HangulTestEditor(left + right).apply { setSelection(left.length, left.length) }

    private fun omitSpace(key: String, text: String = "OK") {
        assertTrue(SettingsManager.editSnippet(app, SettingsManager.getSnippets(app), key, key, text, true, false))
    }

    @Test fun physicalToggleBeforeRightWordKeepsDownAndMovesCaretByOutputLength() {
        val text = "감사합니다."
        for (spaceOn in listOf(true, false)) {
            assertTrue(SettingsManager.editSnippet(app, SettingsManager.getSnippets(app), "ㄱㅅ", "ㄱㅅ", text, true, spaceOn))
            start(between("오늘 ", "안녕"))
            keys("rt")
            val event = down(space)
            expectCaret("오늘 ㄱㅅ 안녕", 6)
            up(event)
            val left = "오늘 " + text + if (spaceOn) " " else ""
            expectCaret(left + "안녕", left.length)
            keys("s")
            expectCaret(left + "ㄴ안녕", left.length + 1)
            press(KeyEvent.KEYCODE_DEL)
            expectCaret(left + "안녕", left.length)
            press(KeyEvent.KEYCODE_DEL)
            expectCaret(left.dropLast(1) + "안녕", left.length - 1)
        }
    }

    @Test fun screenOffBeforeRightWordBackspaceDeletesOnlyFinalPunctuation() {
        omitSpace("ㄱㅅ", "감사합니다.")
        SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL)
        start(between("오늘 ", "안녕"))
        service.setInputView(service.onCreateInputView())
        service.onWindowShown()
        for (key in listOf("r", "t", "space")) bar.letterView().touchKey(key)
        val left = "오늘 감사합니다."
        expectCaret(left + "안녕", left.length)
        bar.letterView().touchKey("backspace")
        expectCaret(left.dropLast(1) + "안녕", left.length - 1)
        bar.letterView().touchKey("s")
        expectCaret(left.dropLast(1) + "ㄴ안녕", left.length)
    }

    @Test fun offDuplicateEdgesDoNotReopenAnExpansionOrDeleteTheNextLetter() {
        omitSpace("addr")
        val event = first()
        send(KeyEvent(event))
        up(event)
        expectCaret("OK")
        keys("x")
        send(KeyEvent(event))
        up(event)
        expectCaret("OKx")
    }

    @Test fun offCanceledHeldAndRepeatedPressKeepOrdinarySpaces() {
        omitSpace("addr")
        up(first(), flags = KeyEvent.FLAG_CANCELED)
        expectCaret("addr ")
        up(first(), 500)
        expectCaret("addr ")
        val repeated = first()
        send(KeyEvent.changeTimeRepeat(repeated, time + 150, 1))
        up(repeated, 180)
        expectCaret("addr  ")
    }

    @Test fun offInterleavedLetterCancelsWithoutLosingSpaceOrTail() {
        omitSpace("ㄱㅅ")
        start(between("", "안녕"))
        keys("rt")
        val event = down(space)
        keys("s")
        up(event)
        expectCaret("ㄱㅅ ㄴ안녕", 4)
    }

    @Test fun offScreenSpaceInterruptsHeldHardwareWithoutDeletingEitherSpace() {
        omitSpace("ㄱ")
        SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL)
        service.setInputView(service.onCreateInputView())
        start(type = flagged)
        service.onWindowShown()
        keys("r")
        val event = down(space)
        bar.letterView().touchKey("space")
        up(event)
        expectCaret("ㄱ  ")
    }

    @Test fun offMovedCaretAndReplacedConnectionRejectTheOldRelease() {
        omitSpace("ㄱㅅ")
        start(between("", "안녕"))
        keys("rt")
        val event = down(space)
        editor.setSelection(0, 0)
        service.onUpdateSelection(3, 3, 0, 0, -1, -1)
        up(event)
        expectCaret("ㄱㅅ 안녕", 0)
        start(between("", "안녕"))
        keys("rt")
        val pending = down(space)
        val original = editor
        start(between("ㄱㅅ ", "안녕"))
        up(pending)
        expectCaret("ㄱㅅ 안녕", 3)
        original.expect("ㄱㅅ 안녕")
    }

    @Test fun offChangedRightWordCannotAuthorizeCleanup() {
        omitSpace("ㄱㅅ")
        start(between("", "안녕"))
        keys("rt")
        val event = down(space)
        editor.buffer.replace(4, 5, "전")
        up(event)
        expectCaret("ㄱㅅ 안전", 3)
    }

    @Test fun offDelayedPhysicalAndTouchPublicationLeaveTheSourceForTheNextKey() {
        omitSpace("ㄱ")
        late(false)
        late(true)
    }

    @Test fun offRejectedCommitDoesNotConsumeDownSpaceOrReplayOnNextLetter() {
        omitSpace("ㄱ")
        val c = attempt(Response.REJECT_COMMIT)
        keys("s")
        expectCaret("ㄱ ㄴ")
        assertEquals(1, c.commits)
        assertFalse(c.requestedRange)
    }

    @Test fun offUnownedShortcutAndInWordSuffixKeepTheirOrdinarySpace() {
        omitSpace("ㄱㅅ")
        start(between("ㄱㅅ", "안녕"))
        press(space)
        expectCaret("ㄱㅅ 안녕", 3)
        start(between("안", "녕"))
        keys("rt")
        press(space)
        expectCaret("안ㄱㅅ 녕", 4)
    }

    @Test fun hardwareSpaceBeforeKoreanPreservesTailAndNextJamo() {
        start(between("", "안녕"))
        keys("rt")
        val event = down(space)
        expectCaret("ㄱㅅ 안녕", 3)
        up(event)
        expectCaret("OK 안녕", 3)
        keys("s")
        expectCaret("OK ㄴ안녕", 4)
    }

    @Test fun afterWhitespaceKeepsEnglishAndFollowingLines() {
        start(between("오늘 ", "Hello\n두 번째 줄\n끝"))
        keys("rt")
        press(space)
        expectCaret("오늘 OK Hello\n두 번째 줄\n끝", 6)
    }

    @Test fun englishBeforeHangulAllowsOrdinaryBackspaceAndEditing() {
        switchTo(englishQwerty())
        start(between("", "입니다"))
        type("addr")
        press(space)
        expectCaret("OK 입니다", 3)
        press(KeyEvent.KEYCODE_DEL)
        expectCaret("OK입니다", 2)
        type("x")
        expectCaret("OKx입니다", 3)
    }

    @Test fun touchKeysAndSpacePreserveExistingRightWord() {
        SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL)
        start(between("오늘 ", "안녕"))
        service.setInputView(service.onCreateInputView())
        service.onWindowShown()
        for (key in listOf("r", "t", "space")) bar.letterView().touchKey(key)
        expectCaret("오늘 OK 안녕", 6)
    }

    @Test fun doubleTapBeforeWordUsesFinalVisibleJamo() {
        assertTrue(SettingsManager.editSnippet(app, SettingsManager.getSnippets(app), null, "ㄲ", "fast", true))
        start(between("", "word"))
        keys("rr")
        press(space)
        expectCaret("fast word", 5)
    }

    @Test fun rightEvidenceDoesNotRelaxLeftBoundaryOrExactMatch() {
        start(between("안", "녕"))
        keys("rt")
        press(space)
        expectCaret("안ㄱㅅ 녕", 4)
        switchTo(englishQwerty())
        for (key in listOf("myaddr", "address")) {
            start(between("", "안녕"))
            type(key)
            press(space)
            expectCaret("$key 안녕", key.length + 1)
        }
    }

    @Test fun documentOrExternallyInsertedShortcutHasNoOwnershipBeforeWord() {
        start(between("ㄱㅅ", "안녕"))
        press(space)
        expectCaret("ㄱㅅ 안녕", 3)
        start(between("", "안녕"))
        editor.commitText("ㄱㅅ", 1)
        press(space)
        expectCaret("ㄱㅅ 안녕", 3)
    }

    @Test fun suffixAppearingDuringInputIsNotPreexisting() {
        start()
        keys("r")
        editor.buffer.append("안녕")
        editor.setSelection(1, 1)
        keys("t")
        press(space)
        expectCaret("ㄱㅅ 안녕", 3)
    }

    @Test fun changedTailWithSameInitialLetterCancelsOnRelease() {
        start(between("", "안녕"))
        keys("rt")
        val event = down(space)
        editor.buffer.replace(4, 5, "전")
        up(event)
        expectCaret("ㄱㅅ 안전", 3)
    }

    @Test fun movedCaretBeforeReleaseLosesOwnershipEvenAfterReturning() {
        start(between("", "안녕"))
        keys("rt")
        val event = down(space)
        editor.setSelection(0, 0)
        service.onUpdateSelection(3, 3, 0, 0, -1, -1)
        editor.setSelection(3, 3)
        up(event)
        expectCaret("ㄱㅅ 안녕", 3)
    }

    @Test fun replacementConnectionWithIdenticalTailCannotAcceptOldRelease() {
        val original = between("", "안녕")
        start(original)
        keys("rt")
        val event = down(space)
        start(between("ㄱㅅ ", "안녕"))
        up(event)
        expectCaret("ㄱㅅ 안녕", 3)
        original.expect("ㄱㅅ 안녕")
    }

    @Test fun typingBetweenSpaceEdgesPreservesBothWords() {
        start(between("", "안녕"))
        keys("rt")
        val event = down(space)
        keys("s")
        up(event)
        expectCaret("ㄱㅅ ㄴ안녕", 4)
    }

    @Test fun delayedOpaqueCaretBeforeWordCannotEraseSourceOrTail() {
        val c = Recording(between("", "안녕"), Response.LATE)
        start(c.target, type = flagged, connection = c)
        keys("rt")
        press(space)
        c.publish()
        keys("s")
        expectCaret("ㄱㅅ ㄴ안녕", 4)
        assertFalse(c.requestedRange)
        assertEquals(0, c.commits)
    }

    @Test fun opaqueEditorVerifiesSourceAndWordTogetherBeforeCleanup() {
        val c = Recording(between("", "안녕"), Response.IMMEDIATE)
        start(c.target, type = flagged, connection = c)
        keys("rt")
        press(space)
        expectCaret("OK 안녕", 3)
        assertFalse(c.requestedRange)
        assertEquals(1, c.commits)
    }

    @Test fun confirmedCursorMoveCanStartANewWord() {
        start(HangulTestEditor("오늘 안녕"))
        editor.setSelection(3, 3)
        service.onUpdateSelection(5, 5, 3, 3, -1, -1)
        keys("rt")
        press(space)
        expectCaret("오늘 OK 안녕", 6)
    }

    @Test fun staleInitialCaretCannotAuthorizeInWordReplacement() {
        start(HangulTestEditor("안녕"))
        editor.setSelection(0, 0)
        keys("rt")
        press(space)
        expectCaret("ㄱㅅ 안녕", 3)
    }

    @Test fun disappearingRightWordDoesNotBecomeAnEndBoundary() {
        start(between("", "안녕"))
        keys("rt")
        val event = down(space)
        editor.buffer.delete(3, 5)
        up(event)
        expectCaret("ㄱㅅ ", 3)
    }

    @Test fun tailChangeDuringRegionClaimReleasesOnlyTheVerifiedComposition() {
        val target = object : HangulTestEditor("안녕") {
            override fun setComposingRegion(start: Int, end: Int): Boolean {
                val accepted = super.setComposingRegion(start, end)
                buffer.replace(end + 1, end + 2, "전")
                return accepted
            }
        }
        target.setSelection(0, 0)
        start(target)
        keys("rt")
        press(space)
        editor.expect("ㄱㅅ 안전")
        keys("s")
        expectCaret("ㄱㅅ ㄴ안전", 4)
    }

    @Test fun longRightTextSurvivesOpaqueCleanupAndNextKey() {
        val tail = "영어abc😀\n".repeat(120)
        val c = Recording(between("", tail), Response.IMMEDIATE)
        start(c.target, type = flagged, connection = c)
        keys("rt")
        press(space)
        keys("s")
        expectCaret("OK ㄴ" + tail, 4)
        assertEquals(1, c.commits)
        assertFalse(c.requestedRange)
    }
}
