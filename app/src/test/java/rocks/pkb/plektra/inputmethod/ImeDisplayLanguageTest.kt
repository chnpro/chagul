package rocks.pkb.plektra.inputmethod

import android.content.Context
import android.inputmethodservice.InputMethodService
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.ViewCompat
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import rocks.pkb.plektra.R
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.inputmethod.statusbar.ButtonState
import rocks.pkb.plektra.inputmethod.statusbar.StatusBarButtonHost
import rocks.pkb.plektra.inputmethod.statusbar.StatusBarButtonId
import rocks.pkb.plektra.inputmethod.statusbar.StatusBarButtonRegistry
import rocks.pkb.plektra.inputmethod.statusbar.StatusBarCallbacks
import rocks.pkb.plektra.inputmethod.statusbar.button.MicrophoneButtonFactory
import rocks.pkb.plektra.inputmethod.ui.VariationBarView

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-rUS")
class ImeDisplayLanguageTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var ime: PhysicalKeyboardInputMethodService
    private lateinit var bar: VariationBarView
    private lateinit var host: StatusBarButtonHost
    private val imm get() = ime.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

    private fun field(owner: Any, name: String): Any =
        owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(owner)!!

    @Before fun attachExistingInputBar() {
        SettingsManager.getPreferences(app).edit().clear().commit()
        ime = Robolectric.buildService(PhysicalKeyboardInputMethodService::class.java).create().get()
        val controller = field(ime, "candidatesBarController")
        bar = field(field(controller, "inputStatusBar"), "variationBarView") as VariationBarView
        bar.ensureView()
        host = field(bar, "buttonHost") as StatusBarButtonHost
    }

    @After fun release() {
        ime.onDestroy()
    }

    private fun button(id: StatusBarButtonId) =
        requireNotNull(host.getOrCreateButton(id, 80, StatusBarCallbacks(), 90, 80)).button

    @Test fun existingHintAndMicrophoneFollowW14WithoutReplayingFeedback() {
        val mic = button(StatusBarButtonId.Microphone) as ImageView
        val hint = field(bar, "emptyHintView") as TextView
        fun expect(tag: String?, label: Int, message: Int? = null, seconds: Int? = null) {
            val oldIcon = mic.drawable
            SettingsManager.setAppLanguageTag(app, tag)
            assertEquals(tag ?: "en", ime.imeStrings.configuration.locales[0].language)
            fun text(id: Int) = if (seconds == null) ime.imeStrings.getString(id) else ime.imeStrings.getString(id, seconds)
            assertEquals(ime.imeStrings.getString(R.string.status_bar_button_microphone_description), mic.contentDescription)
            assertEquals(text(label), ViewCompat.getStateDescription(mic))
            if (message != null) assertEquals(text(message), hint.text.toString())
            assertSame(oldIcon, mic.drawable)
        }

        expect("ko", R.string.status_bar_state_off)
        bar.setMicrophoneButtonActive(true)
        bar.showSpeechRecognitionHint(true)
        expect("en", R.string.speech_recording_state, R.string.speech_recognition_prompt)
        bar.updateSpeechFeedback(false, 3)
        expect("ko", R.string.speech_pause_countdown, R.string.speech_pause_countdown, 3)
        expect(null, R.string.speech_pause_countdown, R.string.speech_pause_countdown, 3)
        bar.updateSpeechFeedback(true, null)
        expect("ko", R.string.speech_processing_state, R.string.speech_processing)
        bar.setMicrophoneButtonActive(false)
        bar.showSpeechRecognitionHint(false)
        assertEquals(ime.imeStrings.getString(R.string.swipe_to_move_cursor), hint.text.toString())
        expect(null, R.string.status_bar_state_off)
        assertSame(mic, button(StatusBarButtonId.Microphone))
    }

    @Test @Config(qualifiers = "ko-rKR")
    fun explicitEnglishAndSystemKoreanKeepInputConnectionSubtypeAndSpeechSession() {
        val subtype = InputMethodSubtype.InputMethodSubtypeBuilder()
            .setSubtypeLocale("de_DE").setSubtypeMode("keyboard")
            .setSubtypeExtraValue("KeyboardLayoutSet=qwertz").build()
        shadowOf(imm).setCurrentInputMethodSubtype(subtype)
        val connection = mock(InputConnection::class.java)
        for (name in listOf("mInputConnection", "mStartedInputConnection")) {
            InputMethodService::class.java.getDeclaredField(name).apply { isAccessible = true }.set(ime, connection)
        }
        val session = field(ime, "speechEditorSession")
        val mic = button(StatusBarButtonId.Microphone)
        val language = button(StatusBarButtonId.Language) as TextView
        bar.setMicrophoneButtonActive(true)
        bar.updateSpeechFeedback(true, null)
        for (tag in listOf("en", null)) {
            SettingsManager.setAppLanguageTag(app, tag)
            assertEquals(tag ?: "ko", ime.imeStrings.configuration.locales[0].language)
            assertEquals(ime.imeStrings.getString(R.string.speech_processing_state), ViewCompat.getStateDescription(mic))
            assertEquals(subtype, imm.currentInputMethodSubtype)
            assertEquals("DE", language.text.toString())
            assertSame(connection, ime.currentInputConnection)
            assertEquals(session, field(ime, "speechEditorSession"))
        }
    }

    @Test fun unknownLanguageLabelChangesWithoutReplacingTheLayoutOrButton() {
        // Robolectric starts without a subtype. Its setter only accepts a real subtype.
        assertNull(imm.currentInputMethodSubtype)
        val language = button(StatusBarButtonId.Language)
        SettingsManager.setAppLanguageTag(app, "ko")
        val korean = ViewCompat.getStateDescription(language).toString()
        assertTrue(korean.contains("알 수 없음"))
        assertTrue(korean.contains("qwerty", ignoreCase = true))
        assertNull(imm.currentInputMethodSubtype)
        SettingsManager.setAppLanguageTag(app, "en")
        val english = ViewCompat.getStateDescription(language).toString()
        assertTrue(english.contains("Unknown"))
        assertTrue(english.contains("qwerty", ignoreCase = true))
        assertSame(language, button(StatusBarButtonId.Language))
        assertNull(imm.currentInputMethodSubtype)
    }

    @Test fun genericMicrophoneStateUsesDisplayResourcesBeforeDetailedSpeechFeedback() {
        val factory = MicrophoneButtonFactory()
        val mic = factory.create(ime, 80, StatusBarCallbacks()).view
        SettingsManager.setAppLanguageTag(app, "ko")
        factory.update(mic, ButtonState.MicrophoneState(isActive = true))
        assertEquals("켜짐", ViewCompat.getStateDescription(mic))
        factory.update(mic, ButtonState.MicrophoneState(isActive = false))
        assertEquals("꺼짐", ViewCompat.getStateDescription(mic))
        factory.cleanup(mic)
    }

    @Test fun microphoneOnlyHostRefreshesIndependentOfLanguageButtonPresence() {
        val standalone = StatusBarButtonHost(ime, StatusBarButtonRegistry())
        val mic = requireNotNull(standalone.getOrCreateButton(
            StatusBarButtonId.Microphone, 80, StatusBarCallbacks(), 90, 80
        )).button
        standalone.setMicrophoneActive(true)
        standalone.updateSpeechFeedback(false, 2)
        SettingsManager.setAppLanguageTag(app, "ko")
        standalone.refreshLanguageText()
        assertEquals("음성 입력", mic.contentDescription)
        assertEquals(ime.imeStrings.getString(R.string.speech_pause_countdown, 2), ViewCompat.getStateDescription(mic))
        standalone.cleanup()
    }

    @Test fun existingClipboardAndSlimStatesChangeLanguageWithoutTouchingHistoryOrSelection() {
        val clip = button(StatusBarButtonId.Clipboard)
        val slim = button(StatusBarButtonId.MinimalUi)
        host.updateClipboardCount(3)
        host.setMinimalUiActive(true)
        val manager = field(ime, "clipboardHistoryManager") as rocks.pkb.plektra.clipboard.ClipboardHistoryManager
        val panel = rocks.pkb.plektra.inputmethod.ui.ClipboardHistoryView(ime, manager)
        val connection = mock(InputConnection::class.java)
        panel.setInputConnection(connection)
        val adapter = field(panel, "adapter")
        val before = manager.uiState()
        for (tag in listOf("ko", "en")) {
            SettingsManager.setAppLanguageTag(app, tag)
            panel.refreshDisplayLanguage()
            val strings = ime.imeStrings
            assertEquals(strings.getString(R.string.status_bar_button_clipboard_description), clip.contentDescription)
            assertEquals(strings.getString(R.string.status_bar_button_clipboard_state_items, 3), ViewCompat.getStateDescription(clip))
            assertEquals(strings.getString(R.string.status_bar_state_on), ViewCompat.getStateDescription(slim))
            assertEquals(strings.getString(R.string.clipboard_history_title), (field(panel, "titleText") as TextView).text.toString())
            assertSame(adapter, field(panel, "adapter"))
            assertSame(connection, field(panel, "currentInputConnection"))
            assertEquals(before.entries, manager.uiState().entries)
        }
    }
}
