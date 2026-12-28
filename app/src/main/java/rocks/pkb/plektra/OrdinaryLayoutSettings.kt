package rocks.pkb.plektra

import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import rocks.pkb.plektra.data.layout.JsonLayoutLoader
import rocks.pkb.plektra.data.layout.LayoutFileStore
import rocks.pkb.plektra.inputmethod.OrdinaryChoice
import rocks.pkb.plektra.inputmethod.OrdinaryLayout
import rocks.pkb.plektra.inputmethod.subtype.AdditionalSubtypeUtils.languageCode

private enum class Step { MODE, LAYOUT, CONFIRM }

internal fun ordinaryPreview(context: Context, choice: OrdinaryChoice?, current: Boolean = true): String {
    val subtype = runCatching {
        if (isPlektraCurrentDefaultIme(context)) context.getSystemService(InputMethodManager::class.java)
            .currentInputMethodSubtype else null
    }.getOrNull()
    val language = subtype?.languageCode()?.uppercase()
    if (subtype == null || language.isNullOrBlank()) return context.getString(R.string.ordinary_unknown)
    val plane = OrdinaryLayout.resolve(context, subtype, choice)
    val physical = OrdinaryLayout.label(context, plane.physical, plane.hardwareMap)
    val screen = OrdinaryLayout.label(context, plane.screen, plane.screenMap)
    val summary = context.getString(R.string.language_switch_manual, physical, screen)
    return if (current) context.getString(R.string.ordinary_current, language, summary) else "$language · $summary"
}

@Composable
internal fun LanguageLayoutModeCard() {
    val context = LocalContext.current
    var step by remember { mutableStateOf<Step?>(null) }
    var draft by remember { mutableStateOf<OrdinaryChoice?>(null) }
    var legacyDraft by remember { mutableStateOf<Boolean?>(null) }
    var error by remember { mutableStateOf(false) }
    var revision by remember { mutableStateOf(0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        revision++
        onPauseOrDispose { }
    }
    val choice = remember(context, revision) { OrdinaryChoice.read(context) }
    val automatic = SettingsManager.isKeyboardLayoutAutoByLocale(context)
    val preview = remember(context, revision, step) { ordinaryPreview(context, choice) }
    val status = when (choice) {
        OrdinaryChoice.Follow -> stringResource(R.string.ordinary_follow)
        is OrdinaryChoice.Fixed -> remember(context, choice, revision) {
            val map = JsonLayoutLoader.loadWithSource(context.assets, choice.id, context, preview = true)
            if (map?.bundled != choice.bundled) context.getString(R.string.ordinary_unavailable, choice.id)
            else context.getString(R.string.ordinary_pinned, OrdinaryLayout.label(context, choice.id, map))
        }
        null -> stringResource(if (automatic) R.string.ordinary_inherited else R.string.ordinary_legacy)
    }
    fun close() {
        draft = null
        legacyDraft = null
        step = null
        error = false
    }
    fun propose(value: OrdinaryChoice?) {
        draft = value
        error = false
        step = Step.CONFIRM
    }
    SettingsNavigationRow(
        title = stringResource(R.string.ordinary_title),
        description = "$status\n$preview",
        alwaysInlineDescription = true,
        linkId = SettingLinkIds.CUSTOM_INPUT_STYLES_LAYOUT_MODE,
        onClick = { revision++; step = Step.MODE }
    )
    val page = step ?: return
    AlertDialog(
        onDismissRequest = ::close,
        title = { Text(stringResource(if (page == Step.LAYOUT) R.string.ordinary_fix else R.string.ordinary_title)) },
        text = {
            if (page == Step.LAYOUT) {
                val ids = remember(context) {
                    (LayoutFileStore.listCustomLayouts(context, migrate = false) +
                        JsonLayoutLoader.getAvailableLayouts(context.assets)).distinct().sorted()
                }
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(ids, key = { it }) { id ->
                        val loaded = remember(id) {
                            JsonLayoutLoader.loadWithSource(context.assets, id, context, preview = true)
                        }
                        val name = remember(id) { OrdinaryLayout.label(context, id, loaded) }
                        TextButton(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = loaded != null,
                            onClick = { loaded?.let { propose(OrdinaryChoice.Fixed(id, it.bundled)) } }
                        ) {
                            Text(if (name == id) id else "$name · $id")
                        }
                    }
                }
            } else {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (page == Step.MODE) {
                        Text(status)
                        Text(preview)
                        Text(stringResource(R.string.ordinary_scope))
                        TextButton(onClick = { propose(OrdinaryChoice.Follow) }) {
                            Text(stringResource(R.string.ordinary_follow))
                        }
                        Text(stringResource(R.string.ordinary_follow_info))
                        TextButton(onClick = { step = Step.LAYOUT }) { Text(stringResource(R.string.ordinary_fix)) }
                        Text(stringResource(R.string.ordinary_fix_info))
                        if (choice != null) {
                            TextButton(onClick = { propose(null) }) { Text(stringResource(R.string.ordinary_previous)) }
                        } else {
                            // The old switch owns legacy behaviour only. No implicit change on mode selection.
                            SettingsToggleRow(title = stringResource(R.string.ordinary_compat), checked = automatic,
                                onCheckedChange = {
                                    legacyDraft = it
                                    propose(null)
                                })
                        }
                    } else {
                        val fixed = draft as? OrdinaryChoice.Fixed
                        if (fixed != null) {
                            val name = remember(fixed) {
                                val map = JsonLayoutLoader.loadWithSource(context.assets, fixed.id, context, preview = true)
                                OrdinaryLayout.label(context, fixed.id, map)
                            }
                            Text(stringResource(R.string.ordinary_pinned, name))
                            Text(fixed.id)
                            val example = when {
                                !fixed.bundled -> R.string.ordinary_custom
                                fixed.id == LayoutFileStore.DUBEOLSIK -> R.string.ordinary_jamo
                                fixed.id == "qwerty" -> R.string.ordinary_latin
                                else -> R.string.ordinary_fix_info
                            }
                            Text(stringResource(example))
                        } else if (legacyDraft != null) {
                            Text(stringResource(R.string.ordinary_compat))
                            Text(stringResource(if (legacyDraft == true) R.string.keyboard_layout_mode_auto_description
                                else R.string.keyboard_layout_mode_manual_description))
                        } else {
                            Text(stringResource(if (draft == null) R.string.ordinary_previous else R.string.ordinary_follow_info))
                        }
                        if (legacyDraft == null) {
                            val result = remember(context, draft) { ordinaryPreview(context, draft, current = false) }
                            Text(stringResource(R.string.ordinary_preview, result))
                        }
                        Text(stringResource(R.string.ordinary_scope))
                        if (error) Text(stringResource(R.string.ordinary_error))
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = ::close) { Text(stringResource(android.R.string.cancel)) }
        },
        confirmButton = {
            if (page == Step.CONFIRM) {
                TextButton(onClick = {
                    val legacy = legacyDraft
                    if (legacy != null) SettingsManager.setKeyboardLayoutAutoByLocale(context, legacy)
                    if (legacy != null || OrdinaryChoice.save(context, draft)) {
                        revision++
                        close()
                    } else error = true
                }) { Text(stringResource(android.R.string.ok)) }
            }
        }
    )
}
