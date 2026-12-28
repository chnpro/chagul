package rocks.pkb.plektra

import android.os.Build
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import rocks.pkb.plektra.inputmethod.expansion.ExpansionActivationPolicy
import rocks.pkb.plektra.inputmethod.expansion.ExpansionPresentation
import rocks.pkb.plektra.inputmethod.expansion.TextExpansionEngine

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextExpansionSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var manageSnippets by rememberSaveable { mutableStateOf(settingsChild(context, "snippets") == "manage") }
    val settingHighlight = LocalSettingHighlightId.current
    androidx.compose.runtime.LaunchedEffect(settingHighlight) {
        if (settingHighlight?.startsWith("text_expansion.") == true) {
            manageSnippets = settingHighlight == "text_expansion.snippets.manage"
        }
    }

    if (manageSnippets) {
        SnippetsScreen(onBack = { context.settingsActivity().finish() })
        return
    }

    var enabled by remember { mutableStateOf(SettingsManager.getSnippetsEnabled(context)) }
    var prefixless by remember { mutableStateOf(SettingsManager.getPrefixlessEnabled(context)) }
    var prefix by remember { mutableStateOf(SettingsManager.getSnippetsPrefix(context)) }
    var prefixError by remember { mutableStateOf(false) }
    var presentation by remember { mutableStateOf(SettingsManager.getSnippetsPresentation(context)) }
    var policy by remember { mutableStateOf(SettingsManager.getSnippetsActivationPolicy(context)) }
    var presentationExpanded by remember { mutableStateOf(false) }
    var emojiEnabled by remember { mutableStateOf(SettingsManager.getEmojiShortcodesEnabled(context)) }
    var symbolsEnabled by remember { mutableStateOf(SettingsManager.getSymbolShortcodesEnabled(context)) }
    var emojiPresentation by remember { mutableStateOf(SettingsManager.getEmojiSymbolsPresentation(context)) }
    var emojiPolicy by remember { mutableStateOf(SettingsManager.getEmojiSymbolsActivationPolicy(context)) }
    var exactOnClose by remember { mutableStateOf(SettingsManager.getEmojiSymbolsExactOnClose(context)) }
    var emojiPresentationExpanded by remember { mutableStateOf(false) }

    SettingsScaffold(title = stringResource(R.string.text_expansion_title), onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            SettingsSectionDivider(stringResource(R.string.snippets_title))
            SwitchSettingRow(
                title = stringResource(R.string.snippets_enable_title),
                linkId = "text_expansion.snippets.enabled",
                description = stringResource(R.string.snippets_enable_description),
                checked = enabled,
                onCheckedChange = {
                    enabled = it
                    SettingsManager.setSnippetsEnabled(context, it)
                }
            )
            SwitchSettingRow(
                title = stringResource(R.string.snippets_prefixless_title),
                linkId = "text_expansion.snippets.prefixless",
                description = stringResource(R.string.snippets_prefixless_description),
                checked = prefixless,
                onCheckedChange = {
                    prefixless = it
                    SettingsManager.setPrefixlessEnabled(context, it)
                }
            )
            Surface(modifier = Modifier.fillMaxWidth().settingRow("text_expansion.snippets.prefix")) {
                OutlinedTextField(
                    value = prefix,
                    onValueChange = { candidate ->
                        val selected = candidate.takeLast(1)
                        prefix = selected
                        prefixError = selected.isNotEmpty() && !TextExpansionEngine.isValidSnippetPrefix(selected)
                        if (!prefixError && selected.isNotEmpty()) SettingsManager.setSnippetsPrefix(context, selected)
                    },
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    label = { Text(stringResource(R.string.snippets_prefix_title)) },
                    supportingText = {
                        Text(
                            if (prefixError) stringResource(R.string.snippets_prefix_error)
                            else stringResource(R.string.snippets_prefix_description)
                        )
                    },
                    isError = prefixError,
                    singleLine = true
                )
            }
            Surface(modifier = Modifier.fillMaxWidth().settingRow("text_expansion.snippets.presentation")) {
                ExposedDropdownMenuBox(
                    expanded = presentationExpanded,
                    onExpandedChange = { presentationExpanded = it },
                    modifier = Modifier.fillMaxWidth().padding(16.dp)
                ) {
                    OutlinedTextField(
                        value = presentationLabel(presentation),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.expansion_presentation_title)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(presentationExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = presentationExpanded,
                        onDismissRequest = { presentationExpanded = false }
                    ) {
                        ExpansionPresentation.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(presentationLabel(option)) },
                                onClick = {
                                    presentation = option
                                    SettingsManager.setSnippetsPresentation(context, option)
                                    presentationExpanded = false
                                }
                            )
                        }
                    }
                }
            }
            SwitchSettingRow(
                title = stringResource(R.string.expansion_tab_title),
                linkId = "text_expansion.snippets.tab",
                description = stringResource(R.string.expansion_tab_description),
                checked = policy.acceptWithTab,
                onCheckedChange = {
                    policy = policy.copy(acceptWithTab = it)
                    SettingsManager.setSnippetsActivationPolicy(context, policy)
                }
            )
            SwitchSettingRow(
                title = stringResource(R.string.expansion_enter_title),
                linkId = "text_expansion.snippets.enter",
                description = stringResource(R.string.expansion_enter_description),
                checked = policy.acceptWithEnter,
                onCheckedChange = {
                    policy = policy.copy(acceptWithEnter = it)
                    SettingsManager.setSnippetsActivationPolicy(context, policy)
                }
            )
            Surface(
                modifier = Modifier.fillMaxWidth().settingRow("text_expansion.snippets.manage") { openSettingsChild(context, "snippets", "manage") }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.snippets_manage_title), fontWeight = FontWeight.Medium)
                        Text(
                            stringResource(R.string.snippets_manage_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text("›", style = MaterialTheme.typography.headlineSmall)
                }
            }
            SwitchSettingRow(
                title = stringResource(R.string.expansion_space_title),
                linkId = "text_expansion.snippets.space",
                description = stringResource(R.string.expansion_space_description),
                checked = policy.exactOnSpace,
                onCheckedChange = {
                    policy = policy.copy(exactOnSpace = it)
                    SettingsManager.setSnippetsActivationPolicy(context, policy)
                }
            )
            SwitchSettingRow(
                title = stringResource(R.string.expansion_prefix_space_title),
                linkId = "text_expansion.snippets.prefix_space",
                description = stringResource(R.string.expansion_prefix_space_description),
                checked = policy.acceptPrefixWithSpace,
                onCheckedChange = {
                    policy = policy.copy(acceptPrefixWithSpace = it)
                    SettingsManager.setSnippetsActivationPolicy(context, policy)
                }
            )
            SettingsSectionDivider(stringResource(R.string.emoji_symbols_title))
            SwitchSettingRow(
                title = stringResource(R.string.emoji_shortcodes_enable_title),
                linkId = "text_expansion.emoji.enabled",
                description = stringResource(R.string.emoji_shortcodes_enable_description),
                checked = emojiEnabled,
                onCheckedChange = {
                    emojiEnabled = it
                    SettingsManager.setEmojiShortcodesEnabled(context, it)
                }
            )
            SwitchSettingRow(
                title = stringResource(R.string.symbol_shortcodes_enable_title),
                linkId = "text_expansion.symbols.enabled",
                description = stringResource(R.string.symbol_shortcodes_enable_description),
                checked = symbolsEnabled,
                onCheckedChange = {
                    symbolsEnabled = it
                    SettingsManager.setSymbolShortcodesEnabled(context, it)
                }
            )
            Surface(modifier = Modifier.fillMaxWidth().settingRow("text_expansion.emoji_symbols.presentation")) {
                ExposedDropdownMenuBox(
                    expanded = emojiPresentationExpanded,
                    onExpandedChange = { emojiPresentationExpanded = it },
                    modifier = Modifier.fillMaxWidth().padding(16.dp)
                ) {
                    OutlinedTextField(
                        value = presentationLabel(emojiPresentation),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.expansion_presentation_title)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(emojiPresentationExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = emojiPresentationExpanded,
                        onDismissRequest = { emojiPresentationExpanded = false }
                    ) {
                        ExpansionPresentation.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(presentationLabel(option)) },
                                onClick = {
                                    emojiPresentation = option
                                    SettingsManager.setEmojiSymbolsPresentation(context, option)
                                    emojiPresentationExpanded = false
                                }
                            )
                        }
                    }
                }
            }
            SwitchSettingRow(
                title = stringResource(R.string.expansion_tab_title),
                linkId = "text_expansion.emoji_symbols.tab",
                description = stringResource(R.string.expansion_tab_description),
                checked = emojiPolicy.acceptWithTab,
                onCheckedChange = {
                    emojiPolicy = emojiPolicy.copy(acceptWithTab = it)
                    SettingsManager.setEmojiSymbolsActivationPolicy(context, emojiPolicy)
                }
            )
            SwitchSettingRow(
                title = stringResource(R.string.expansion_enter_title),
                linkId = "text_expansion.emoji_symbols.enter",
                description = stringResource(R.string.expansion_enter_description),
                checked = emojiPolicy.acceptWithEnter,
                onCheckedChange = {
                    emojiPolicy = emojiPolicy.copy(acceptWithEnter = it)
                    SettingsManager.setEmojiSymbolsActivationPolicy(context, emojiPolicy)
                }
            )
            SwitchSettingRow(
                title = stringResource(R.string.emoji_symbols_close_title),
                linkId = "text_expansion.emoji_symbols.exact_close",
                description = stringResource(R.string.emoji_symbols_close_description),
                checked = exactOnClose,
                onCheckedChange = {
                    exactOnClose = it
                    SettingsManager.setEmojiSymbolsExactOnClose(context, it)
                }
            )
            SwitchSettingRow(
                title = stringResource(R.string.expansion_space_title),
                linkId = "text_expansion.emoji_symbols.space",
                description = stringResource(R.string.expansion_space_description),
                checked = emojiPolicy.exactOnSpace,
                onCheckedChange = {
                    emojiPolicy = emojiPolicy.copy(exactOnSpace = it)
                    SettingsManager.setEmojiSymbolsActivationPolicy(context, emojiPolicy)
                }
            )
            SwitchSettingRow(
                title = stringResource(R.string.expansion_prefix_space_title),
                linkId = "text_expansion.emoji_symbols.prefix_space",
                description = stringResource(R.string.expansion_prefix_space_description),
                checked = emojiPolicy.acceptPrefixWithSpace,
                onCheckedChange = {
                    emojiPolicy = emojiPolicy.copy(acceptPrefixWithSpace = it)
                    SettingsManager.setEmojiSymbolsActivationPolicy(context, emojiPolicy)
                }
            )
        }
    }
}

@Composable
private fun SnippetSwitch(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(
            value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange
        ).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, enabled = enabled, onCheckedChange = null)
    }
}

@Composable
private fun SnippetEditorDialog(
    title: String,
    onDismiss: () -> Unit,
    saveEnabled: Boolean,
    onSave: () -> Unit,
    content: @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        // Compose 1.7 measures against screenHeightDp and writes the child size back
        // to the window when usePlatformDefaultWidth is false. Keep parent specs
        // and let WindowManager size this dialog to its actual frame instead.
        properties = DialogProperties(usePlatformDefaultWidth = true, decorFitsSystemWindows = false)
    ) {
        val window = (LocalView.current.parent as DialogWindowProvider).window
        DisposableEffect(window) {
            val previous = window.attributes.softInputMode
            window.setLayout(MATCH_PARENT, MATCH_PARENT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                window.setSoftInputMode(
                    (previous and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or
                        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                )
            }
            onDispose { window.setSoftInputMode(previous) }
        }
        Box(Modifier.fillMaxSize()) {
            Spacer(Modifier.matchParentSize().pointerInput(onDismiss) { detectTapGestures { onDismiss() } })
            // Insets belong to this window. Center and constrain the entire rounded
            // surface inside the remaining space, including an outside gutter.
            Box(
                modifier = Modifier.fillMaxSize().safeDrawingPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                        Text(
                            title,
                            modifier = Modifier.padding(top = 2.dp),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Column(
                            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                                .padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) { content() }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                        ) {
                            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(android.R.string.cancel))
                            }
                            Button(onClick = onSave, enabled = saveEnabled, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.snippets_save))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun snippetFieldModifier(value: String): Modifier {
    // Each field can remain focused while the user scrolls down to the switches.
    val editor = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focused, value) {
        if (focused) editor.bringIntoView()
    }
    return Modifier.fillMaxWidth().bringIntoViewRequester(editor)
        .onFocusChanged { focused = it.isFocused }
}

@Composable
private fun SnippetReplacementField(replacement: String, onValueChange: (String) -> Unit) {
    Column {
        OutlinedTextField(
            modifier = snippetFieldModifier(replacement),
            value = replacement,
            keyboardOptions = SnippetKeyboardOptions,
            onValueChange = onValueChange,
            label = { Text(stringResource(R.string.snippets_value_label)) },
            minLines = 2,
            maxLines = 2
        )
        Text(
            stringResource(R.string.snippets_placeholders_help),
            modifier = Modifier.padding(horizontal = 16.dp).padding(top = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SnippetsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var snippets by remember { mutableStateOf(SettingsManager.getSnippets(context)) }
    fun update(
        original: String?, shortcut: String?, text: String = "", allow: Boolean = false,
        addSpace: Boolean? = null, displayedOptions: SettingsManager.SnippetOptions? = null
    ): Boolean {
        if (!SettingsManager.editSnippet(context, snippets, original, shortcut, text, allow, addSpace, displayedOptions)) {
            android.widget.Toast.makeText(context, R.string.snippets_update_failed, android.widget.Toast.LENGTH_LONG).show()
            return false
        }
        snippets = SettingsManager.getSnippets(context)
        return true
    }
    var editingShortcut by remember { mutableStateOf<String?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    SettingsScaffold(
        title = stringResource(R.string.snippets_manage_title),
        onBack = onBack,
        action = {
            IconButton(onClick = {
                editingShortcut = null
                showEditor = true
            }) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.snippets_add))
            }
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (snippets.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.snippets_empty),
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(snippets.entries.toList(), key = { it.key }) { entry ->
                Row(
                    modifier = Modifier.fillMaxWidth().clickable {
                        editingShortcut = entry.key
                        showEditor = true
                    }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.key, fontWeight = FontWeight.Medium)
                        Text(
                            entry.value.replace("\n", " ↵ "),
                            maxLines = 2,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = {
                        update(entry.key, null)
                    }) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.snippets_delete))
                    }
                }
                HorizontalDivider()
            }
        }
    }

    if (showEditor) {
        val originalShortcut = editingShortcut
        var shortcut by remember(originalShortcut) { mutableStateOf(originalShortcut.orEmpty()) }
        var replacement by remember(originalShortcut, snippets) {
            mutableStateOf(originalShortcut?.let(snippets::get).orEmpty())
        }
        val options = remember(originalShortcut) { SettingsManager.snippetOptions(context, originalShortcut) }
        var allow by remember(options) { mutableStateOf(options.allow) }
        var addSpace by remember(options) { mutableStateOf(options.addSpace) }
        val key = TextExpansionEngine.snippetKey(shortcut)
        val duplicate = key != null && key != originalShortcut && key in snippets
        val shortcutValid = key != null && !duplicate
        val clipboard = "{clipboard}" in replacement
        SnippetEditorDialog(
            title = stringResource(if (originalShortcut == null) R.string.snippets_add else R.string.snippets_edit),
            onDismiss = { showEditor = false },
            saveEnabled = shortcutValid && !replacement.isBlank(),
            onSave = {
                if (update(originalShortcut, shortcut, replacement, allow, addSpace, options)) showEditor = false
            }
        ) {
            OutlinedTextField(
                modifier = snippetFieldModifier(shortcut),
                value = shortcut,
                keyboardOptions = SnippetKeyboardOptions,
                onValueChange = { shortcut = it },
                label = { Text(stringResource(R.string.snippets_shortcut_label)) },
                isError = shortcut.isNotEmpty() && !shortcutValid,
                supportingText = {
                    Text(stringResource(if (duplicate) R.string.snippets_duplicate else R.string.snippets_shortcut_help))
                },
                singleLine = true
            )
            SnippetReplacementField(replacement) { replacement = it }
            SnippetSwitch(
                label = stringResource(if (clipboard) R.string.snippets_prefixless_clipboard else R.string.snippets_prefixless_allow),
                checked = allow && !clipboard, enabled = !clipboard
            ) { allow = it }
            if (allow && !clipboard) {
                Column {
                    SnippetSwitch(stringResource(R.string.snippets_add_space), addSpace) { addSpace = it }
                    if (!addSpace) {
                        Text(
                            stringResource(R.string.snippets_no_space_help),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScaffold(
    title: String,
    onBack: () -> Unit,
    action: @Composable () -> Unit = {},
    content: @Composable (androidx.compose.foundation.layout.PaddingValues) -> Unit
) {
    Scaffold(
        topBar = {
            PlektraSettingsHeader(title = title, onBack = onBack) { action() }
        },
        content = content
    )
}

@Composable
private fun SwitchSettingRow(
    title: String,
    linkId: String? = null,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    SettingsToggleRow(title = title, description = description, checked = checked,
        onCheckedChange = onCheckedChange, linkId = linkId)
}

@Composable
private fun presentationLabel(value: ExpansionPresentation): String = when (value) {
    ExpansionPresentation.OFF -> stringResource(R.string.expansion_presentation_off)
    ExpansionPresentation.FLOATING_POPUP -> stringResource(R.string.expansion_presentation_popup)
    ExpansionPresentation.SUGGESTION_BAR -> stringResource(R.string.expansion_presentation_bar)
}
