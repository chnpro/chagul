package rocks.pkb.plektra

import android.content.Context
import rocks.pkb.plektra.inputmethod.PhysicalKeyboardInputMethodService

object SoftwareKeyboardModeActions {
    val ACTION_TOGGLE = "${BuildConfig.APPLICATION_ID}.action.TOGGLE_SOFTWARE_KEYBOARD_MODE"

    internal fun labelFor(context: Context, mode: SettingsManager.SoftwareKeyboardMode): String {
        val display = if (context is PhysicalKeyboardInputMethodService) {
            context.displayContext
        } else {
            AppLocaleManager.wrapContext(context.applicationContext)
        }
        return display.getString(when (mode) {
            SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL -> R.string.software_keyboard_mode_toggle_now_virtual
            SettingsManager.SoftwareKeyboardMode.FORCE_HARDWARE -> R.string.software_keyboard_mode_toggle_now_hardware
            SettingsManager.SoftwareKeyboardMode.AUTO -> R.string.software_keyboard_mode_auto_short
        })
    }

    fun toggleTemporaryMode(context: Context): SettingsManager.SoftwareKeyboardMode {
        val current = SettingsManager.resolveEffectiveSoftwareKeyboardMode(context)
        val next = when (current) {
            SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL -> SettingsManager.SoftwareKeyboardMode.FORCE_HARDWARE
            SettingsManager.SoftwareKeyboardMode.FORCE_HARDWARE,
            SettingsManager.SoftwareKeyboardMode.AUTO -> SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL
        }
        SettingsManager.setSoftwareKeyboardModeRuntimeOverride(context, next)
        return next
    }

    fun clearTemporaryMode(context: Context) {
        SettingsManager.setSoftwareKeyboardModeRuntimeOverride(context, null)
    }
}
