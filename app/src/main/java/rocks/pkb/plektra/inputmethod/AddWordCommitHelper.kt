package rocks.pkb.plektra.inputmethod

import rocks.pkb.plektra.EditorSession
import rocks.pkb.plektra.Privacy

import android.view.inputmethod.InputConnection
import rocks.pkb.plektra.core.AutoSpaceTracker

object AddWordCommitHelper {
    fun commitAutoSpaceAfterAddWord(inputConnection: InputConnection) {
        AutoSpaceTracker.clear()
        val editor = EditorSession.active
        val revision = Privacy.generation
        fun current() = !Privacy.restoring && revision == Privacy.generation && editor === EditorSession.active &&
            (editor == null || editor.current() && editor.allowsInspection() &&
                editor.connection === ((inputConnection as? EditorBoundaryConnection)?.editor ?: inputConnection))
        try {
            if (!current() || inputConnection.getTextAfterCursor(1, 0)?.isEmpty() != true || !current()) return
            if (!inputConnection.commitText(" ", 1) || !current()) return
            if (inputConnection.getTextBeforeCursor(1, 0)?.toString() == " " && current()) {
                AutoSpaceTracker.markAutoSpace()
            }
        } catch (_: RuntimeException) {
            // A remote editor may have applied the space. Never resend it.
        }
    }
}
