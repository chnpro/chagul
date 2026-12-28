package rocks.pkb.plektra.inputmethod

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.InputMethodSubtype
import rocks.pkb.plektra.core.InputContextState
import rocks.pkb.plektra.data.layout.LayoutFileStore.DUBEOLSIK
import rocks.pkb.plektra.data.layout.LayoutMapping
import rocks.pkb.plektra.data.layout.LayoutMappingRepository
import rocks.pkb.plektra.inputmethod.subtype.AdditionalSubtypeUtils

/** Maps input styles to supported layout sources independently of the editor's composition. */
internal object HangulInputPolicy {
    fun supportsStyle(subtype: InputMethodSubtype?): Boolean =
        subtype != null && AdditionalSubtypeUtils.matchesLocaleAndKeyboardLayoutSet(subtype, "ko", DUBEOLSIK)

    fun supportsLayout(activeLayout: String): Boolean =
        activeLayout == DUBEOLSIK && LayoutMappingRepository.bundledLayoutName == activeLayout

    // The view supplies the source of its own letter plane. Never infer it from the
    // hardware repository or accept arbitrary onText / SYM output as a mapped key.
    fun supportsSoftwareKey(bundledLayoutName: String?, keyCode: Int, text: String): Boolean =
        bundledLayoutName == DUBEOLSIK && (keyCode == KeyEvent.KEYCODE_DEL ||
            (keyCode in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z && text.length == 1 && text[0] in 'ㄱ'..'ㅣ'))

    fun supportsEditor(state: InputContextState): Boolean =
        state.isReallyEditable && state.inputClass == InputType.TYPE_CLASS_TEXT &&
            !state.isAppRawMode && !state.isPasswordField &&
            (state.restrictedReason != InputContextState.RestrictedReason.LITERAL_ENTRY || state.isSnippetEditor)

    fun plainHardwareEvent(event: KeyEvent?): Boolean =
        event != null && event.flags and KeyEvent.FLAG_SOFT_KEYBOARD == 0 &&
            !event.isMetaPressed && !event.isFunctionPressed && !event.isSymPressed

    /** Called only on the already gated, bundled hardware path with resolved layout text. */
    fun doubleTapOutput(
        key: Int, event: KeyEvent, text: String,
        mapping: LayoutMapping? = LayoutMappingRepository.getMapping(key)
    ): Char? {
        if (!plainHardwareEvent(event) || event.action != KeyEvent.ACTION_DOWN ||
            event.repeatCount != 0 || event.isCanceled || event.isLongPress ||
            event.isShiftPressed || event.isCapsLockOn || event.isAltPressed || event.isCtrlPressed ||
            event.deviceId < 0 || event.flags and KeyEvent.FLAG_FALLBACK != 0 ||
            !event.isFromSource(android.view.InputDevice.SOURCE_KEYBOARD)
        ) return null
        if (mapping == null) return null
        if (text != mapping.lowercase || text.length != 1 || text[0] !in "ㄱㄷㅂㅅㅈㅐㅔ") return null
        return mapping.uppercase.singleOrNull()
    }
}
