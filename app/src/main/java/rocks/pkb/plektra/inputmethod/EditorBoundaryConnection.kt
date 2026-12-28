package rocks.pkb.plektra.inputmethod

import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper

/**
 * Some UI actions (clipboard, suggestions, software keys) edit the connection directly.
 * Leave reads and rendering alone, ending the active composition just before an edit.
 */
internal class EditorBoundaryConnection(
    val editor: InputConnection,
    private val isCurrent: (EditorBoundaryConnection) -> Boolean = { true },
    private val beforeEdit: () -> Unit
) : InputConnectionWrapper(editor, false) {
    internal fun prepareEdit(): Boolean {
        // A restart can reuse the same editor while replacing the keyboard listener.
        if (!isCurrent(this)) return false
        beforeEdit()
        return isCurrent(this)
    }

    private inline fun edit(action: () -> Boolean): Boolean = prepareEdit() && action()

    override fun commitText(text: CharSequence?, newCursorPosition: Int) =
        edit { super.commitText(text, newCursorPosition) }

    override fun setComposingText(text: CharSequence?, newCursorPosition: Int) =
        edit { super.setComposingText(text, newCursorPosition) }

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int) =
        edit { super.deleteSurroundingText(beforeLength, afterLength) }

    override fun setSelection(start: Int, end: Int) = edit { super.setSelection(start, end) }

    override fun sendKeyEvent(event: KeyEvent) = edit { super.sendKeyEvent(event) }

    override fun performContextMenuAction(id: Int) = edit { super.performContextMenuAction(id) }

    override fun performEditorAction(editorAction: Int) = edit { super.performEditorAction(editorAction) }
}
