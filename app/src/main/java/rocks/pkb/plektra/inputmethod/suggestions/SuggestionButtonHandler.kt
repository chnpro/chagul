package rocks.pkb.plektra.inputmethod.suggestions

import rocks.pkb.plektra.EditorSession
import rocks.pkb.plektra.inputmethod.EditorRange

import android.content.Context
import android.util.Log
import android.view.View
import android.view.inputmethod.InputConnection
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.core.suggestions.CasingHelper
import rocks.pkb.plektra.inputmethod.AutoCapitalizeHelper
import rocks.pkb.plektra.inputmethod.DebugCaptureStore
import rocks.pkb.plektra.inputmethod.VariationButtonHandler
import rocks.pkb.plektra.core.AutoSpaceTracker
import rocks.pkb.plektra.core.Punctuation

/**
 * Handles clicks on suggestion buttons (full word replacements).
 */
object SuggestionButtonHandler {
    private const val TAG = "SuggestionButtonHandler"

    fun createSuggestionClickListener(
        suggestion: String,
        inputConnection: InputConnection?,
        listener: VariationButtonHandler.OnVariationSelectedListener? = null,
        shouldDisableAutoCapitalize: Boolean,
        onSuggestionCommitted: (() -> Unit)? = null
    ): View.OnClickListener {
        val expected = inputConnection?.let(::target)
        return View.OnClickListener {
            Log.d(TAG, "Suggestion button clicked")

            if (inputConnection == null || expected == null) {
                Log.w(TAG, "No inputConnection available to insert suggestion")
                return@OnClickListener
            }

            val context = it.context.applicationContext ?: it.context
            val committed = commitExpected(
                expected = expected,
                context = context,
                inputConnection = inputConnection,
                suggestion = suggestion,
                shouldDisableAutoCapitalize = shouldDisableAutoCapitalize
            )
            if (committed) {
                onSuggestionCommitted?.invoke()
                if (expected.live()) listener?.onVariationSelected(suggestion)
            }
        }
    }

    fun commitSuggestion(
        context: Context,
        inputConnection: InputConnection,
        suggestion: String,
        shouldDisableAutoCapitalize: Boolean,
        autoSpaceAfterSuggestion: Boolean = SettingsManager.getAutoSpaceAfterSuggestion(
            context.applicationContext ?: context
        )
    ): Boolean {
        return commitExpected(context, inputConnection, suggestion, shouldDisableAutoCapitalize,
            target(inputConnection) ?: return false, autoSpaceAfterSuggestion)
    }

    private fun target(connection: InputConnection): EditorRange? {
        val editor = EditorSession.active
        return if (editor != null) editor.suggestion else EditorRange.read(connection)
    }

    private fun commitExpected(
        context: Context, inputConnection: InputConnection, suggestion: String,
        shouldDisableAutoCapitalize: Boolean, expected: EditorRange,
        autoSpaceAfterSuggestion: Boolean = SettingsManager.getAutoSpaceAfterSuggestion(context)
    ): Boolean {
        if (suggestion.isBlank() || !expected.live()) return false
        val editor = EditorSession.active
        if (editor != null && editor.suggestion !== expected) return false
        val word = expected.word() ?: return false
        val appContext = context.applicationContext ?: context
        val forceCapital = try {
            !shouldDisableAutoCapitalize && SettingsManager.getAutoCapitalizeFirstLetter(appContext) &&
                AutoCapitalizeHelper.shouldAutoCapitalizeAtCursor(appContext, inputConnection, false)
        } catch (_: RuntimeException) { return false }
        val replacement = CasingHelper.applyCasing(suggestion, word.text, forceCapital)
        val space = autoSpaceAfterSuggestion && replacement.lastOrNull()?.let {
            !it.isWhitespace() && Punctuation.normalizeApostrophe(it) != '\''
        } == true && word.following == null
        if (!expected.live() || (editor != null && editor.suggestion !== expected)) return false
        // Consume this generation even on a negative/ambiguous reply. Send the requested
        // space together with the word so it cannot arrive in another field.
        editor?.suggestion = null
        AutoSpaceTracker.clear()
        val value = if (space) "$replacement " else replacement
        expected.replace(inputConnection, word.left, word.right, value) ?: return false
        if (!expected.live()) return false
        if (space) AutoSpaceTracker.markAutoSpace()
        if (editor?.canRecord() == true) {
            DebugCaptureStore.recordAutoCorrectionCommit(
                before = word.text, after = replacement,
                trigger = DebugCaptureStore.AutoCorrectionTrigger.SUGGESTION_TAP, source = "UNKNOWN"
            )
        }
        return true
    }
}
