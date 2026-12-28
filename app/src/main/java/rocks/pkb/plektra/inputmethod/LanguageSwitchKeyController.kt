package rocks.pkb.plektra.inputmethod

import android.content.Context
import android.text.InputType
import android.view.InputDevice
import android.view.KeyEvent
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.core.InputContextState
import java.security.MessageDigest

/** Only this binding is portable across reconnects. Never persist Android device IDs or descriptors. */
internal data class SwitchKey(
    val code: Int, val scan: Int, val source: Int,
    val profile: String, val external: Boolean, val fingerprint: String
) {
    fun valid() = allowedCode(code) && scan > 0 && source == InputDevice.SOURCE_KEYBOARD &&
        profile.isNotBlank() && fingerprint.matches(Regex("[0-9a-f]{64}"))

    fun matches(event: KeyEvent) = code == event.keyCode && scan == event.scanCode && source == event.source

    companion object {
        // Android 17 ends at KEYCODE_CONTEXTUAL_INSERT. Reserve all standard keys even on older releases.
        private const val LAST_ANDROID_17_KEY = 340

        // Clicks reserves F11/F12. Never take a standard character, modifier or OS shortcut.
        fun allowedCode(code: Int) = code !in InputEventRouter.swipeToDeleteKeyCodes &&
            (code in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F10 ||
                code in KeyEvent.KEYCODE_F13..KeyEvent.KEYCODE_F24 ||
                (code > LAST_ANDROID_17_KEY && (android.os.Build.VERSION.SDK_INT <= 37 || code > KeyEvent.getMaxKeyCode())))

        fun physical(event: KeyEvent): Boolean = event.deviceId >= 0 && event.scanCode > 0 &&
            event.source == InputDevice.SOURCE_KEYBOARD && event.flags and (
                KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_FALLBACK or KeyEvent.FLAG_VIRTUAL_HARD_KEY
            ) == 0 && event.flags and KeyEvent.FLAG_FROM_SYSTEM != 0

        fun identify(context: Context, event: KeyEvent): SwitchKey? {
            if (!physical(event) || !allowedCode(event.keyCode) || event.isSystem || KeyEvent.isModifierKey(event.keyCode) ||
                event.isPrintingKey || event.unicodeChar != 0) return null
            val device = event.device ?: return null
            if (device.isVirtual || !device.isEnabled || !device.supportsSource(InputDevice.SOURCE_KEYBOARD) ||
                device.descriptor.isNullOrBlank()) return null
            // Android can expose indistinguishable accessories. Fail closed while both are connected.
            if (InputDevice.getDeviceIds().any { id ->
                    id != device.id && InputDevice.getDevice(id)?.descriptor == device.descriptor
                }) return null
            val profileOverride = SettingsManager.getPhysicalKeyboardProfileOverride(context)
            if (DeviceSpecific.remapHardwareKeyEvent(event.keyCode, event, profileOverride).keyCode != event.keyCode) return null
            val profile = DeviceSpecific.resolveInputProfile(device, profileOverride)
            val digest = MessageDigest.getInstance("SHA-256").digest(device.descriptor.toByteArray())
            return SwitchKey(event.keyCode, event.scanCode, event.source, profile.profileId,
                device.isExternal, digest.joinToString("") { "%02x".format(it) })
        }
    }
}

internal fun InputContextState.permitsLanguageSwitch(unlocked: Boolean): Boolean =
    unlocked && isReallyEditable && inputClass == InputType.TYPE_CLASS_TEXT &&
        !isAppRawMode && !noPersonalizedLearning &&
        (restrictedReason == null || restrictedReason == InputContextState.RestrictedReason.LITERAL_ENTRY && isSnippetEditor) &&
        inputVariation != InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS

/** Owned presses survive cancellation solely to swallow their matching releases. No event replay. */
internal class LanguageSwitchKeyController<T : Any> {
    private data class Key(val device: Int, val source: Int, val code: Int, val scan: Int)
    private fun KeyEvent.key() = Key(deviceId, source, keyCode, scanCode)
    private data class Press<T>(val key: Key, val down: Long, val time: Long, var token: T?)
    class Release<T>(val token: T?)

    // Only currently held key identities, never a typing history.
    private val held = mutableMapOf<Key, Long>()
    private var press: Press<T>? = null
    private var lastDown = Long.MIN_VALUE
    private var released: Key? = null

    fun interrupt() { press?.token = null }

    fun isOnlyKeyDown(event: KeyEvent) = held.size == 1 && held[event.key()] == event.downTime

    fun owns(event: KeyEvent): Boolean {
        val current = press ?: return false
        return current.key == event.key() && current.down == event.downTime
    }

    fun reset() {
        interrupt()
        held.clear()
        released = null
    }

    fun longPress(event: KeyEvent?): Boolean {
        interrupt()
        return event != null && owns(event)
    }

    private fun KeyEvent.clean() = SwitchKey.physical(this) && repeatCount == 0 && !isCanceled && !isLongPress &&
        flags and KeyEvent.FLAG_CANCELED_LONG_PRESS == 0 &&
        downTime > 0 && eventTime >= downTime && hasNoModifiers()

    /** Observe overlap even before filters and early returns. Do not arm until after filters. */
    fun observeDown(event: KeyEvent?) {
        if (event == null || event.action != KeyEvent.ACTION_DOWN) {
            interrupt()
            return
        }
        val key = event.key()
        val current = press
        if (current != null && (current.key != key || current.down != event.downTime ||
                current.time != event.eventTime || !event.clean())) interrupt()
        held[key] = event.downTime
    }

    fun acceptDown(event: KeyEvent, token: T?) {
        val key = event.key()
        val current = press
        if (owns(event) || event.action != KeyEvent.ACTION_DOWN || held[key] != event.downTime) return
        val overlap = held.size != 1 || (current != null && event.downTime - current.down in 0L..299L)
        val eligible = event.clean() && event.downTime > lastDown && !overlap
        lastDown = maxOf(lastDown, event.downTime)
        released = null
        press = Press(key, event.downTime, event.eventTime, token.takeIf { eligible })
    }

    /** Remove ownership first. A release rejected later by a hardware filter cannot survive. */
    fun takeUp(event: KeyEvent?): Release<T>? {
        if (event != null && released != null && event.downTime == lastDown && released == event.key()) {
            return Release(null)
        }
        if (press == null && held.isEmpty()) return null
        if (event == null) {
            interrupt()
            return null
        }
        val key = event.key()
        val heldSince = held[key]
        if (heldSince == event.downTime) held.remove(key)
        val current = press ?: return null
        if (current.key != key || current.down != event.downTime) {
            interrupt()
            return null
        }
        press = null
        if (current.down == lastDown) released = key
        val tap = event.action == KeyEvent.ACTION_UP && event.clean() && held.isEmpty() &&
            heldSince == current.down && event.eventTime > current.time &&
            event.eventTime - current.down in 1L..299L
        return Release(current.token.takeIf { tap })
    }
}
