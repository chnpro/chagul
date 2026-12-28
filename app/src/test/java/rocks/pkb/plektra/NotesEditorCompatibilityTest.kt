package rocks.pkb.plektra

import android.text.InputType
import android.util.TypedValue
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 33], qualifiers = "ko-rKR-w574dp-h640dp-300dpi")
class NotesEditorCompatibilityTest {
    @Test fun platformStyleSelectionAndKoreanCompositionRemainAvailable() {
        val controller = Robolectric.buildActivity(NotesActivity::class.java).setup()
        try {
            val activity = controller.get()
            val body = activity.findViewById<EditText>(R.id.notes_body)
            val platform = TypedValue()
            val local = TypedValue()
            assertTrue(activity.theme.resolveAttribute(android.R.attr.editTextStyle, platform, true))
            assertTrue(body.context.theme.resolveAttribute(android.R.attr.editTextStyle, local, true))
            assertEquals(platform.resourceId, local.resourceId)
            assertTrue(body.context.theme.resolveAttribute(androidx.appcompat.R.attr.windowActionBar, local, true))
            assertFalse(body.isSuggestionsEnabled)
            assertTrue(body.requestFocus())
            body.setText("Aold★")
            body.setSelection(1, 4)
            val info = EditorInfo()
            val input = checkNotNull(body.onCreateInputConnection(info))
            assertEquals(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE, info.inputType)
            assertTrue(input.setComposingText("ㅎ", 1))
            assertTrue(input.setComposingText("하", 1))
            assertTrue(input.commitText("한", 1))
            assertEquals("A한★", body.text.toString())
            assertEquals(2 to 2, body.selectionStart to body.selectionEnd)
            assertTrue(body.hasFocus())
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
