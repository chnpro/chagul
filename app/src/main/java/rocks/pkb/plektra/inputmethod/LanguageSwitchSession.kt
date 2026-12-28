package rocks.pkb.plektra.inputmethod

import android.os.Handler
import android.provider.Settings
import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import rocks.pkb.plektra.CustomLanguageSwitchSettings
import rocks.pkb.plektra.LanguageSwitchConfig
import rocks.pkb.plektra.core.InputContextState
import rocks.pkb.plektra.inputmethod.subtype.ActiveStyles
import rocks.pkb.plektra.inputmethod.subtype.InputStylePairResolver
import rocks.pkb.plektra.inputmethod.subtype.StyleId
import rocks.pkb.plektra.inputmethod.subtype.sameSelection

internal interface LanguageSwitchPlatform {
    fun identify(event: KeyEvent): SwitchKey?
    fun active(): ActiveStyles
    fun current(): InputMethodSubtype?
    fun select(imeId: String, target: InputMethodSubtype)
}

internal class AndroidLanguageSwitch(private val ime: PhysicalKeyboardInputMethodService) : LanguageSwitchPlatform {
    private val resolver = InputStylePairResolver(ime)
    override fun identify(event: KeyEvent) = SwitchKey.identify(ime, event)
    override fun active(): ActiveStyles {
        val styles = resolver.active()
        return if (Settings.Secure.getString(ime.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) == styles.imeId)
            styles else ActiveStyles.EMPTY
    }
    override fun current() = ime.getSystemService(InputMethodManager::class.java).currentInputMethodSubtype
    override fun select(imeId: String, target: InputMethodSubtype) = ime.switchInputMethod(imeId, target)
}

/** Main-thread coordinator. Android has no success return for switchInputMethod. */
internal class LanguageSwitchSession(
    private val ime: PhysicalKeyboardInputMethodService,
    private val handler: Handler,
    private val platform: LanguageSwitchPlatform = AndroidLanguageSwitch(ime)
) {
    class Tap(val connection: InputConnection, val current: StyleId, val target: StyleId)
    private class Pending(val from: InputMethodSubtype, val to: InputMethodSubtype, val tap: Tap)
    private val keys = LanguageSwitchKeyController<Tap>()
    private var config = LanguageSwitchConfig()
    val enabled get() = config.enabled
    private var pending: Pending? = null
    private var applied: InputMethodSubtype? = null
    private var cycleToast: InputMethodSubtype? = null
    private var awaitingInitial = false

    fun editorLayoutChanged(actual: InputMethodSubtype?) {
        applied = actual
        if (actual == null && ime.ordinaryLayout != null) {
            awaitingInitial = true
            handler.postDelayed(recheck, 50L)
            handler.postDelayed(lastCheck, 250L)
        }
    }

    // A successful binder call only means the request was submitted.
    fun cycleRequested(from: InputMethodSubtype?, to: InputMethodSubtype, toast: Boolean) {
        if (to.sameSelection(applied)) {
            if (toast) ime.showConfirmedCycleToast(to)
            return
        }
        clearAnnouncement()
        applied = from
        cycleToast = to.takeIf { toast }
        announced = to
        if (!reconcile()) {
            handler.postDelayed(recheck, 50L)
            handler.postDelayed(lastCheck, 1000L)
        }
    }
    // A notification can precede Android's readback, or belong to a superseded switch.
    // Recheck the selection only. Never select again on a timer.
    private var announced: InputMethodSubtype? = null
    private val recheck = Runnable { reconcile() }
    private val lastCheck = Runnable {
        reconcile()
        clearAnnouncement()
    }
    private val timeout = Runnable {
        reconcile()
        pending = null
    }

    fun reload() {
        reset()
        supersede()
        config = CustomLanguageSwitchSettings.read(ime)
    }

    fun interrupt() = keys.interrupt()
    fun reset() = keys.reset()

    // A delayed request may still change Android's global selection. Leave that to the
    // normal subtype callback, without polling or completing a tap against another editor.
    fun editorChanged() {
        reset()
        clearAnnouncement()
        pending = null
        handler.removeCallbacks(timeout)
    }

    fun longPress(event: KeyEvent?) = keys.longPress(event)
    fun supersede() {
        interrupt()
        clearAnnouncement()
        handler.removeCallbacks(timeout)
        pending = null
        applied = null
    }

    fun observeDown(event: KeyEvent?, state: InputContextState, hardware: Boolean) {
        if (!config.enabled && announced == null && !awaitingInitial) return
        if (!hardware || !state.permitsLanguageSwitch(!DirectBootStorage.isLocked(ime))) {
            keys.interrupt()
            return
        }
        reconcile()
        if (config.enabled) keys.observeDown(event)
    }

    fun takeUp(event: KeyEvent?) = keys.takeUp(event)

    private fun verified(event: KeyEvent?, mappedCode: Int, allowLogicalModifier: Boolean = false): Boolean {
        val key = config.key ?: return false
        return config.enabled && event != null && key.code == mappedCode && key.matches(event) &&
            ime.permitsSwitchKey(mappedCode, allowLogicalModifier) &&
            runCatching { platform.identify(event) == key }.getOrDefault(false)
    }

    fun down(event: KeyEvent?, mappedCode: Int): Boolean {
        if (event == null) return false
        if (keys.owns(event)) return true
        if (!event.hasNoModifiers() || !verified(event, mappedCode, allowLogicalModifier = true)) return false
        val blocked = ime.logicalSwitchModifierActive
        if (blocked && !keys.isOnlyKeyDown(event)) return false
        val connection = ime.currentInputConnection ?: return false
        if (pending != null) {
            keys.acceptDown(event, null)
            return true
        }
        val styles = runCatching { platform.active() }.getOrNull() ?: return false
        if (mappedCode in styles.mappedKeys) return false
        val from = styles.identify(current()) ?: return false
        val to = config.pair.target(from, styles.styles.keys) ?: return false
        // Own both edges of a dedicated tap blocked by a logical modifier. A null token
        // cannot switch later, even if the latch is cleared before Up.
        keys.acceptDown(event, if (blocked) null else Tap(connection, from, to))
        return true
    }

    fun release(release: LanguageSwitchKeyController.Release<Tap>, event: KeyEvent?, mappedCode: Int) {
        val tap = release.token ?: return
        if (pending != null || tap.connection !== ime.currentInputConnection || !verified(event, mappedCode) ||
            config != CustomLanguageSwitchSettings.read(ime)) return
        val styles = runCatching { platform.active() }.getOrNull() ?: return
        if (mappedCode in styles.mappedKeys || tap.current != styles.identify(current()) ||
            tap.target != config.pair.target(tap.current, styles.styles.keys)) return
        val request = Pending(styles.styles.getValue(tap.current), styles.styles.getValue(tap.target), tap)
        clearAnnouncement()
        applied = request.from
        pending = request
        try {
            platform.select(styles.imeId, request.to)
        } catch (_: RuntimeException) {
            pending = null
            return
        }
        if (pending === request) {
            handler.postDelayed(timeout, 1000)
            reconcile()
        }
    }

    private fun current() = runCatching { platform.current() }.getOrNull()

    fun beforeSoftwareKey(): Boolean = reconcile()

    private fun clearAnnouncement() {
        cycleToast = null
        if (announced == null && !awaitingInitial) return
        awaitingInitial = false
        announced = null
        handler.removeCallbacks(recheck)
        handler.removeCallbacks(lastCheck)
    }

    private fun reconcile(): Boolean {
        val request = pending
        // Common typing path: no binder call, active-style lookup or editor access.
        if (request == null && announced == null && !awaitingInitial) return false
        if (request != null && request.tap.connection !== ime.currentInputConnection) {
            editorChanged()
            return false
        }
        val actual = current() ?: return false
        if (actual.sameSelection(applied)) return false
        // A newer user choice can also overtake the announced one. With a known
        // previous selection, follow a changed readback even if neither event named it.
        if (request == null && !awaitingInitial && applied == null && !actual.sameSelection(announced)) return false
        val active = if (request != null) runCatching { platform.active() }.getOrNull() else null
        if (request != null && active?.identify(actual) == null) return false
        ime.applyConfirmedSelection(actual, confirm(actual, active))
        return true
    }

    private fun confirm(actual: InputMethodSubtype, active: ActiveStyles?): Boolean {
        val request = pending
        val ours = request != null && request.tap.connection === ime.currentInputConnection &&
            request.to.sameSelection(actual) && active != null &&
            request.tap.target == active.identify(actual) && config.pair.validIn(active.styles.keys)
        pending = null
        handler.removeCallbacks(timeout)
        if (actual.sameSelection(cycleToast)) ime.showConfirmedCycleToast(actual)
        clearAnnouncement()
        applied = actual
        return ours
    }

    /** null = stale/duplicate, false = ordinary system or shortcut change, true = confirmed pair. */
    fun callback(subtype: InputMethodSubtype): Boolean? {
        val actual = current()
        // Without W09 and without any system readback, retain the original callback-only path.
        if (actual == null && !config.enabled && pending == null && applied == null &&
            ime.ordinaryLayout == null) return false
        if (!subtype.sameSelection(actual)) {
            clearAnnouncement()
            announced = subtype
            handler.postDelayed(recheck, 50L)
            handler.postDelayed(lastCheck, 250L)
            return null
        }
        if (subtype.sameSelection(applied)) {
            if (subtype.sameSelection(announced)) clearAnnouncement()
            // Same subtype ID can now refer to a different user file.
            if (pending == null && announced == null) ime.refreshConfirmedFiles(subtype)
            return null
        }
        val active = if (pending != null) runCatching { platform.active() }.getOrNull() else null
        return confirm(subtype, active)
    }
}
