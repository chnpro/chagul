package rocks.pkb.plektra

import android.app.Dialog
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import rocks.pkb.plektra.data.layout.LayoutFileStore
import rocks.pkb.plektra.data.mappings.AltModifierMappingResolver
import rocks.pkb.plektra.data.mappings.KeyMappingLoader
import rocks.pkb.plektra.inputmethod.DirectBootStorage
import rocks.pkb.plektra.inputmethod.LanguageSwitchKeyController
import rocks.pkb.plektra.inputmethod.SwitchKey
import rocks.pkb.plektra.inputmethod.subtype.ActiveStyles
import rocks.pkb.plektra.inputmethod.subtype.InputStylePairResolver
import rocks.pkb.plektra.inputmethod.subtype.StyleId
import java.util.Locale

private enum class Picker { KEY, FIRST, SECOND }

@Composable
internal fun LanguageSwitchSettingsRows(inputStyles: List<CustomInputStyle>) {
    val context = LocalContext.current
    var config by remember { mutableStateOf(CustomLanguageSwitchSettings.read(context)) }
    var active by remember { mutableStateOf(ActiveStyles.EMPTY) }
    var reserved by remember { mutableStateOf(emptySet<Int>()) }
    var picker by remember { mutableStateOf<Picker?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    CheckImeStatusWhileStarted { revision++ }
    DisposableEffect(context) {
        val prefs = SettingsManager.getPreferences(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == rocks.pkb.plektra.inputmethod.OrdinaryChoice.KEY ||
                key == "keyboard_layout" || key == "keyboard_layout_auto_by_locale") revision++
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    LifecycleResumeEffect(Unit) {
        revision++
        onPauseOrDispose { picker = null }
    }
    LaunchedEffect(revision, inputStyles, picker) {
        if (DirectBootStorage.isLocked(context)) return@LaunchedEffect
        config = CustomLanguageSwitchSettings.read(context)
        val (catalog, conflicts) = withContext(Dispatchers.IO) {
            val catalog = InputStylePairResolver(context).active()
            catalog to (catalog.mappedKeys + KeyMappingLoader.loadCtrlKeyMappings(context.assets, context).keys +
                AltModifierMappingResolver.resolve(context.assets, context).keys +
                SettingsManager.getSymMappings(context).keys + SettingsManager.getSymMappingsPage2(context).keys)
        }
        active = catalog
        reserved = conflicts
    }

    val pair = config.pair
    val valid = pair.validIn(active.styles.keys)
    val conflict = config.key?.code?.let { it in reserved } == true
    val ready = valid && !conflict && config.key != null
    val guidance = stringResource(when {
        config.key == null && pair.complete -> R.string.language_switch_register_again
        conflict -> R.string.language_switch_conflict
        active.styles.size < 2 -> R.string.language_switch_need_styles
        pair.complete && !valid -> R.string.language_switch_missing
        !ready -> R.string.language_switch_setup
        else -> R.string.language_switch_description
    })
    fun refresh() { config = CustomLanguageSwitchSettings.read(context) }
    SettingsToggleRow(
        title = stringResource(R.string.language_switch_title),
        linkId = SettingLinkIds.CUSTOM_LANGUAGE_SWITCH,
        checked = ready && config.enabled,
        description = guidance,
        alwaysInlineDescription = true,
        onCheckedChange = { enabled ->
            if (enabled && !ready) Toast.makeText(context, guidance, Toast.LENGTH_LONG).show()
            else {
                CustomLanguageSwitchSettings.setEnabled(context, enabled)
                refresh()
            }
        }
    )
    SettingsNavigationRow(
        title = stringResource(R.string.language_switch_key),
        linkId = SettingLinkIds.LANGUAGE_SWITCH_KEY,
        description = config.key?.label() ?: stringResource(R.string.language_switch_unset),
        info = stringResource(R.string.language_switch_conflict),
        onClick = { picker = Picker.KEY }
    )
    for (first in listOf(true, false)) {
        val id = if (first) pair.first else pair.second
        SettingsNavigationRow(
            title = stringResource(if (first) R.string.language_switch_first else R.string.language_switch_second),
            linkId = if (first) SettingLinkIds.LANGUAGE_SWITCH_FIRST else SettingLinkIds.LANGUAGE_SWITCH_SECOND,
            description = when {
                id == null -> stringResource(R.string.language_switch_unset)
                id !in active.styles -> stringResource(R.string.language_switch_unavailable, id.label())
                else -> id.label()
            },
            alwaysInlineDescription = true,
            onClick = { picker = if (first) Picker.FIRST else Picker.SECOND }
        )
    }

    val close = { picker = null }
    when (picker) {
        null -> Unit
        Picker.KEY -> SwitchKeyDialog(config.key, reserved, close) { key ->
            if (!CustomLanguageSwitchSettings.register(context, key)) {
                Toast.makeText(context, R.string.language_switch_failed, Toast.LENGTH_LONG).show()
            }
            refresh()
            close()
        }
        else -> {
            val first = picker == Picker.FIRST
            val current = if (first) pair.first else pair.second
            val other = if (first) pair.second else pair.first
            AlertDialog(
                onDismissRequest = close,
                title = { Text(stringResource(if (first) R.string.language_switch_first else R.string.language_switch_second)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                        if (active.styles.size < 2) Text(stringResource(R.string.language_switch_need_styles))
                        active.styles.keys.forEach { id ->
                            SettingsRadioChoice(
                                label = id.label(), selected = id == current,
                                enabled = id.logicalKey != other?.logicalKey,
                                onSelect = {
                                    if (id != current) {
                                        CustomLanguageSwitchSettings.setPair(context,
                                            if (first) pair.copy(first = id) else pair.copy(second = id))
                                        refresh()
                                    }
                                    close()
                                }
                            )
                        }
                    }
                },
                dismissButton = {
                    if (current != null) TextButton(onClick = {
                        CustomLanguageSwitchSettings.setPair(context,
                            if (first) pair.copy(first = null) else pair.copy(second = null))
                        refresh()
                        close()
                    }) { Text(stringResource(R.string.clear)) }
                },
                confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } }
            )
        }
    }
}

@Composable
private fun StyleId.label(): String {
    val context = LocalContext.current
    val name = if (tag == "ko" && layout == LayoutFileStore.DUBEOLSIK && bundled) {
        stringResource(R.string.input_method_name_ko_dubeolsik)
    } else Locale.forLanguageTag(tag).getDisplayName(context.resources.configuration.locales[0])
    val origin = stringResource(if (bundled) R.string.language_switch_builtin else R.string.language_switch_custom)
    val choice = rocks.pkb.plektra.inputmethod.OrdinaryChoice.read(context)
    val details = if (choice is rocks.pkb.plektra.inputmethod.OrdinaryChoice.Fixed) {
        val pin = rocks.pkb.plektra.inputmethod.OrdinaryChoice.pin(context, choice.id)
        " · " + stringResource(if (choice == pin) R.string.ordinary_pinned else R.string.ordinary_unavailable, choice.id)
    } else if (choice != null || SettingsManager.isKeyboardLayoutAutoByLocale(context)) "" else {
        val manual = SettingsManager.getKeyboardLayout(context)
        " · " + stringResource(R.string.language_switch_manual, if (additional) layout else manual, manual)
    }
    return "$name ($tag) · $layout · $origin$details"
}

@Composable
private fun SwitchKey.label(): String {
    val name = KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").let {
        if (it == code.toString()) it else "$it ($code)"
    }
    val kind = stringResource(if (external) R.string.language_switch_external else R.string.language_switch_internal)
    return "$kind · $name / $scan"
}

/** The IME can bypass this window without routing any input to an app-global listener. */
internal object SwitchKeyCapture {
    private var windowView: View? = null
    val focused get() = windowView?.hasWindowFocus() == true
    fun attach(view: View) { windowView = view }
    fun detach(view: View) { if (windowView === view) windowView = null }
}

internal class SwitchKeyPicker {
    private val keys = LanguageSwitchKeyController<SwitchKey>()
    var done = false
        private set
    var selection: SwitchKey? = null
        private set

    fun cancel() {
        keys.reset()
        selection = null
        done = true
    }

    fun handle(event: KeyEvent, key: SwitchKey?) {
        if (done) return
        if (key == null || !key.matches(event) || !key.valid() || !SwitchKey.physical(event)) return cancel()
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                keys.observeDown(event)
                keys.acceptDown(event, key)
            }
            KeyEvent.ACTION_UP -> {
                selection = keys.takeUp(event)?.token?.takeIf { it == key }
                done = true
            }
            else -> cancel()
        }
    }
}

@Composable
private fun SwitchKeyDialog(
    existing: SwitchKey?, reserved: Set<Int>, close: () -> Unit, save: (SwitchKey?) -> Unit
) {
    val context = LocalContext.current
    val picker = remember { SwitchKeyPicker() }
    var done by remember { mutableStateOf(false) }
    val conflicts by rememberUpdatedState(reserved)
    LaunchedEffect(Unit) {
        delay(5000)
        if (!picker.done) close()
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.language_switch_key)) },
        text = {
            val view = LocalView.current
            DisposableEffect(view) {
                val window = generateSequence(view) { it.parent as? View }
                    .filterIsInstance<DialogWindowProvider>().firstOrNull()?.window
                val dialog = window?.callback as? Dialog
                val focus = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
                    if (!focused) {
                        picker.cancel()
                        close()
                    }
                }
                window?.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
                view.viewTreeObserver.addOnWindowFocusChangeListener(focus)
                SwitchKeyCapture.attach(view)
                dialog?.setOnKeyListener { _, code, event ->
                    if (!view.hasWindowFocus() || code == KeyEvent.KEYCODE_BACK || picker.done) false
                    else {
                        val key = if (code in conflicts || DirectBootStorage.isLocked(context)) null
                            else runCatching { SwitchKey.identify(context, event) }.getOrNull()
                        picker.handle(event, key)
                        done = picker.done
                        !event.isSystem
                    }
                }
                if (dialog == null) {
                    picker.cancel()
                    done = true
                }
                onDispose {
                    dialog?.setOnKeyListener(null)
                    SwitchKeyCapture.detach(view)
                    if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnWindowFocusChangeListener(focus)
                    picker.cancel()
                }
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(if (!done) stringResource(R.string.language_switch_prompt)
                    else picker.selection?.label() ?: stringResource(R.string.language_switch_rejected))
                Text(stringResource(R.string.language_switch_conflict))
                if (existing != null) TextButton(onClick = { save(null) }) { Text(stringResource(R.string.clear)) }
            }
        },
        confirmButton = {
            if (done) picker.selection?.let { key ->
                TextButton(enabled = key.code !in reserved, onClick = { save(key) }) {
                    Text(stringResource(R.string.language_switch_save))
                }
            }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } }
    )
}
