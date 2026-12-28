package rocks.pkb.plektra.inputmethod

import android.app.KeyguardManager
import android.content.Context
import android.provider.Settings
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import rocks.pkb.plektra.CustomLanguageSwitchSettings
import rocks.pkb.plektra.LanguageSwitchConfig
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.data.layout.JsonLayoutLoader
import rocks.pkb.plektra.data.layout.LayoutFileStore
import rocks.pkb.plektra.data.layout.LayoutMapping
import rocks.pkb.plektra.inputmethod.subtype.ActiveStyles
import rocks.pkb.plektra.inputmethod.subtype.AdditionalSubtypeUtils
import rocks.pkb.plektra.inputmethod.subtype.InputStylePairResolver
import rocks.pkb.plektra.inputmethod.subtype.StyleId

/** A local selection. No IME token, shared layout mutation or preference writes. */
internal class QuickLauncherKeyboard(
    private val context: Context,
    private val identify: (KeyEvent) -> SwitchKey? = { SwitchKey.identify(context, it) },
    private val styles: () -> ActiveStyles = localStyles(context)
) {
    private val imm get() = context.getSystemService(InputMethodManager::class.java)
    private val enabled = SettingsManager.getQuickLauncherRespectKeyboardLayout(context)
    private var subtype = runCatching { imm.currentInputMethodSubtype }.getOrNull()
    var name = runCatching {
        if (enabled) AdditionalSubtypeUtils.resolveInputStyleLayout(context.assets, context, subtype)
        else AdditionalSubtypeUtils.resolveActiveLayout(context.assets, context, subtype)
    }.getOrElse { SettingsManager.getKeyboardLayout(context) }
        private set
    private var loaded = if (enabled) JsonLayoutLoader.loadWithSource(context.assets, name, context) else null
    val layout: Map<Int, LayoutMapping> get() = loaded?.mappings.orEmpty()
    val dubeolsik get() = loaded?.bundled == true && name == LayoutFileStore.DUBEOLSIK &&
        HangulInputPolicy.supportsStyle(subtype)

    private data class Tap(
        val config: LanguageSwitchConfig, val from: StyleId, val to: StyleId, val target: InputMethodSubtype
    )
    private val keys = LanguageSwitchKeyController<Tap>()
    private var spaceDown: Long? = null
    private var lastSpaceDown: Long? = null

    private companion object {
        fun localStyles(context: Context): () -> ActiveStyles {
            val resolver = InputStylePairResolver(context)
            return {
                val active = resolver.active()
                val selected = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
                if (selected == active.imeId) active else ActiveStyles.EMPTY
            }
        }
    }

    fun reset() {
        keys.reset()
        spaceDown = null
    }

    private fun select(target: InputMethodSubtype, expected: StyleId?, onSwitch: () -> Unit) {
        val next = SubtypeCycler.resolveSubtypeCycleLayout(context.assets, context, target)
        val source = JsonLayoutLoader.loadWithSource(context.assets, next, context) ?: return
        if (source.mappings.isEmpty() ||
            (expected != null && (expected.layout != next || expected.bundled != source.bundled))) return
        onSwitch()
        subtype = target
        name = next
        loaded = source
    }

    private fun nextSubtype(): InputMethodSubtype? {
        val info = imm.inputMethodList.firstOrNull {
            it.packageName == context.packageName && it.serviceName == PhysicalKeyboardInputMethodService::class.java.name
        } ?: return null
        val enabledStyles = SubtypeCycler.getCycleableSubtypes(
            context, context.assets, imm.getEnabledInputMethodSubtypeList(info, true)
        )
        return SubtypeCycler.cycleTarget(enabledStyles, subtype)
    }

    // Recheck registration, device, mapped-key conflicts and the actual pair on both edges.
    private fun candidate(event: KeyEvent): Tap? {
        if (!SwitchKey.allowedCode(event.keyCode) || !event.hasNoModifiers() ||
            !SwitchKey.physical(event) || context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        ) return null
        val config = CustomLanguageSwitchSettings.read(context)
        val key = config.key ?: return null
        if (!config.enabled || !key.matches(event) || identify(event) != key) return null
        val active = styles()
        if (key.code in active.mappedKeys) return null
        val from = active.identify(subtype) ?: return null
        val to = config.pair.target(from, active.styles.keys) ?: return null
        return Tap(config, from, to, active.styles.getValue(to))
    }

    fun down(event: KeyEvent, onSwitch: () -> Unit): Boolean {
        if (!enabled) return false
        keys.observeDown(event)
        if (keys.owns(event)) return true
        if (event.keyCode == KeyEvent.KEYCODE_SPACE) {
            if (spaceDown == event.downTime || (spaceDown != null && event.repeatCount > 0)) return true
            if (event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed &&
                !event.isSymPressed && !event.isFunctionPressed && SettingsManager.isCtrlSpaceLayoutSwitchEnabled(context)
            ) {
                if (event.repeatCount == 0 && !event.isCanceled && lastSpaceDown != event.downTime) {
                    spaceDown = event.downTime
                    lastSpaceDown = event.downTime
                    runCatching { nextSubtype() }.getOrNull()?.let { select(it, null, onSwitch) }
                }
                return true
            }
        }
        val tap = runCatching { candidate(event) }.getOrNull() ?: return false
        keys.acceptDown(event, tap)
        return true
    }

    fun up(event: KeyEvent, onSwitch: () -> Unit): Boolean {
        if (!enabled) return false
        val release = keys.takeUp(event)
        if (event.keyCode == KeyEvent.KEYCODE_SPACE && spaceDown == event.downTime) {
            spaceDown = null
            return true
        }
        if (release == null) return false
        val tap = release.token ?: return true
        val current = runCatching { candidate(event) }.getOrNull() ?: return true
        if (current == tap) select(current.target, tap.to, onSwitch)
        return true
    }
}
