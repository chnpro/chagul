package rocks.pkb.plektra.inputmethod

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnectionWrapper
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsSearchField
import rocks.pkb.plektra.inputmethod.expansion.PrefixlessSnippets

/** Use the same editor as the device reproducer, including its real batch publication timing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@OptIn(ExperimentalComposeUiApi::class)
class HangulComposeEditorTest {
    @get:Rule val compose = createComposeRule()

    // Exercise the connection protocol only. The IME separately excludes internal search.
    @Test
    fun recordedSelectionMustBeVisibleBeforeReplacingATypedRange() {
        val query = mutableStateOf("")
        lateinit var connection: InputConnection
        val interceptor = PlatformTextInputInterceptor { request, _ ->
            connection = request.createInputConnection(EditorInfo())
            awaitCancellation()
        }
        compose.setContent {
            InterceptPlatformTextInput(interceptor) {
                SettingsSearchField(query.value, { query.value = it })
            }
        }
        compose.onNode(hasSetTextAction()).performClick()
        val session = PrefixlessSnippets({ connection }, { mapOf("ㄱㅅ" to PrefixlessSnippets.Rule("done")) }) { it }
        compose.runOnIdle {
            for (text in listOf("ㄱ", "ㅅ")) {
                assertTrue(session.type(connection, text) { connection.commitText(text, 1) })
            }
            assertEquals("ㄱㅅ", query.value)
            assertEquals(PrefixlessSnippets.Result.REPLACED, session.space(connection))
            assertEquals("done ", query.value)
        }
    }

    @Test
    fun composeInsertionBeforeExistingWordPreservesFollowingText() {
        checkInsertionBeforeWord(addSpace = true)
    }

    @Test
    fun composeOffKeepsCaretAndNextLetterImmediatelyBeforeTheOriginalWord() {
        checkInsertionBeforeWord(addSpace = false)
    }

    private fun checkInsertionBeforeWord(addSpace: Boolean) {
        val query = mutableStateOf("안녕")
        lateinit var connection: InputConnection
        val interceptor = PlatformTextInputInterceptor { request, _ ->
            connection = request.createInputConnection(EditorInfo())
            awaitCancellation()
        }
        compose.setContent {
            InterceptPlatformTextInput(interceptor) {
                SettingsSearchField(query.value, { query.value = it })
            }
        }
        compose.onNode(hasSetTextAction()).performClick()
        val session = PrefixlessSnippets({ connection }, { mapOf("ㄱㅅ" to PrefixlessSnippets.Rule("done", addSpace)) }) { it }
        compose.runOnIdle {
            assertTrue(connection.setSelection(0, 0))
            session.onSelectionChanged(0, 0)
            for (text in listOf("ㄱ", "ㅅ")) {
                assertTrue(session.type(connection, text) { connection.commitText(text, 1) })
            }
            assertEquals("ㄱㅅ안녕", query.value)
            assertEquals(PrefixlessSnippets.Result.REPLACED, session.space(connection))
            if (!addSpace) {
                assertEquals("done안녕", query.value)
                val state = requireNotNull(connection.getExtractedText(ExtractedTextRequest(), 0))
                assertEquals(4, state.selectionStart)
                assertEquals(4, state.selectionEnd)
                assertTrue(connection.commitText("x", 1))
                assertEquals("donex안녕", query.value)
                return@runOnIdle
            }
            assertEquals("done 안녕", query.value)
            assertTrue(connection.commitText("x", 1))
            assertEquals("done x안녕", query.value)
        }
    }

    @Test
    fun delayedCaretPublicationDoesNotSelectTheSourceInCompose() {
        val query = mutableStateOf("")
        lateinit var connection: InputConnection
        val interceptor = PlatformTextInputInterceptor { request, _ ->
            connection = request.createInputConnection(EditorInfo())
            awaitCancellation()
        }
        compose.setContent {
            InterceptPlatformTextInput(interceptor) {
                SettingsSearchField(query.value, { query.value = it })
            }
        }
        compose.onNode(hasSetTextAction()).performClick()
        compose.runOnIdle {
            val delayed = mutableListOf<Pair<Int, Int>>()
            val wrapper = object : InputConnectionWrapper(connection, false) {
                override fun setSelection(start: Int, end: Int) = delayed.add(start to end)
            }
            val session = PrefixlessSnippets({ wrapper }, { mapOf("ㄱ" to PrefixlessSnippets.Rule("done")) }) { it }
            assertTrue(session.type(wrapper, "ㄱ") { wrapper.commitText("ㄱ", 1) })
            assertEquals(PrefixlessSnippets.Result.UNCERTAIN, session.space(wrapper))
            connection.beginBatchEdit()
            try {
                for ((start, end) in delayed) connection.setSelection(start, end)
            } finally {
                connection.endBatchEdit()
            }
            assertTrue(connection.commitText("ㄴ", 1))
            assertEquals("ㄱㄴ", query.value)
            val state = requireNotNull(connection.getExtractedText(ExtractedTextRequest(), 0))
            assertEquals(2, state.selectionStart)
            assertEquals(2, state.selectionEnd)
            assertTrue(delayed.all { it.first == it.second })
        }
    }

    @Test
    fun searchFieldRetainsThePreviousSyllableAcrossRecordedEdits() {
        val query = mutableStateOf("")
        lateinit var connection: InputConnection
        val interceptor = PlatformTextInputInterceptor { request, _ ->
            connection = request.createInputConnection(EditorInfo())
            awaitCancellation()
        }
        compose.setContent {
            InterceptPlatformTextInput(interceptor) {
                SettingsSearchField(query.value, { query.value = it })
            }
        }
        compose.onNode(hasSetTextAction()).performClick()
        val session = HangulEditorSession()
        for ((keys, stages) in listOf(
            "ㄱㅏㄴㅏ" to listOf("가나", "가ㄴ", "가", "ㄱ", ""),
            "ㄷㅏㄹㄱㅏ" to listOf("달가", "달ㄱ", "달", "다", "ㄷ", ""),
            "ㅁㅜㅓㅎㅐ" to listOf("뭐해", "뭐ㅎ", "뭐", "무", "ㅁ", "")
        )) {
            compose.runOnIdle {
                for (key in keys) assertTrue(session.input(connection, key))
                assertEquals(stages.first(), query.value)
            }
            for (expected in stages.drop(1)) {
                compose.runOnIdle {
                    assertTrue(session.backspace(connection))
                    assertEquals(expected, query.value)
                }
            }
        }
    }
}
