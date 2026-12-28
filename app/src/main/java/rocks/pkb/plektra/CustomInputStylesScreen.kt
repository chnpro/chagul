package rocks.pkb.plektra

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import kotlinx.coroutines.launch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rocks.pkb.plektra.inputmethod.subtype.AdditionalSubtypeUtils.localeString
import rocks.pkb.plektra.inputmethod.subtype.AdditionalSubtypeUtils.inputStyleLocaleKey
import rocks.pkb.plektra.inputmethod.DirectBootKeyboardConfig
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import rocks.pkb.plektra.data.layout.LayoutFileStore
import rocks.pkb.plektra.data.layout.LayoutMappingRepository
import rocks.pkb.plektra.inputmethod.subtype.AdditionalSubtypeUtils
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.core.writeSettingsFileAtomically
import rocks.pkb.plektra.R
import rocks.pkb.plektra.dictionaries.InstalledDictionariesActivity
import java.util.Locale
import android.content.res.AssetManager

/**
 * Data class representing a custom input style entry.
 */
internal data class CustomInputStyle(
    val locale: String,
    val layout: String,
    val displayName: String,
    val additionalSuggestionLocales: List<String> = emptyList(),
    val isSystemLocale: Boolean = false,  // True if this is a system-enabled locale
    val isHidden: Boolean = false
)

/**
 * Settings screen for managing custom input styles (additional subtypes).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomInputStylesScreen(
    modifier: Modifier = Modifier,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    // Load custom input styles
    val dictionaries = rememberStyleDictionaries()
    var inputStyles by remember(context) {
        mutableStateOf(loadCustomInputStyles(context))
    }

    // Dialog state
    var showAddDialog by remember { mutableStateOf(false) }
    var deleteConfirmStyle by remember { mutableStateOf<CustomInputStyle?>(null) }
    var editStyle by remember { mutableStateOf<CustomInputStyle?>(null) }
    // Preserve dialog selections across layout screen
    var lastDialogLocale by remember { mutableStateOf<String?>(null) }
    var lastDialogLayout by remember { mutableStateOf<String?>(null) }
    var lastDialogSuggestionLocales by remember { mutableStateOf<List<String>?>(null) }

    // Snackbar host state
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    // Handle system back button

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            PlektraSettingsHeader(title = stringResource(R.string.custom_input_styles_title), onBack = onBack) {
                IconButton(
                    onClick = {
                        context.startActivity(
                            Intent(context, InstalledDictionariesActivity::class.java)
                        )
                    }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                        contentDescription = stringResource(R.string.custom_input_styles_installed_dictionaries)
                    )
                }
                IconButton(
                    onClick = {
                        editStyle = null
                        lastDialogLocale = null
                        lastDialogLayout = null
                        lastDialogSuggestionLocales = null
                        showAddDialog = true
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.custom_input_styles_add)
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            item {
                LanguageLayoutModeCard()
            }

            item {
                LayoutSwitchShortcutsCard(inputStyles)
            }

            item {
                SettingsSectionDivider(stringResource(R.string.custom_input_styles_list_title))
            }

            if (inputStyles.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.custom_input_styles_empty),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(inputStyles, key = { "${it.locale}:${it.layout}" }) { style ->
                    CustomInputStyleItem(
                        dictionaries = dictionaries,
                        style = style,
                        onClick = {
                            // Allow editing both custom styles and system locales (locale can't be changed for system locales)
                            editStyle = style
                            showAddDialog = true
                        },
                        onDelete = {
                            // Only allow deleting custom styles, not system locales
                            if (!style.isSystemLocale) {
                                deleteConfirmStyle = style
                            }
                        },
                        onHideSystemLocale = {
                            if (style.isHidden) {
                                SettingsManager.showSystemInputStyle(context, style.locale, style.layout)
                            } else {
                                val visibleCount = inputStyles.count { !it.isHidden }
                                if (visibleCount <= 1) {
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(
                                            context.getString(R.string.custom_input_styles_cannot_hide_last)
                                        )
                                    }
                                    return@CustomInputStyleItem
                                }
                                SettingsManager.hideSystemInputStyle(context, style.locale, style.layout)
                            }
                            inputStyles = loadCustomInputStyles(context)
                            AdditionalSubtypeUtils.registerAdditionalSubtypes(context.applicationContext)
                        }
                    )
                }
            }
        }
    }

    val layoutPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        result.data?.getStringExtra("locale")?.let { lastDialogLocale = it }
        result.data?.getStringExtra("layout")?.let { lastDialogLayout = it }
        showAddDialog = true
    }

    // Add dialog
    if (showAddDialog) {
        AddCustomInputStyleDialog(
            initialLocale = lastDialogLocale ?: editStyle?.locale,
            initialLayout = lastDialogLayout ?: editStyle?.layout,
            initialSuggestionLocales = lastDialogSuggestionLocales ?: editStyle?.additionalSuggestionLocales ?: emptyList(),
            isSystemLocale = editStyle?.isSystemLocale ?: false,
            onDismiss = {
                showAddDialog = false
                editStyle = null
                lastDialogLocale = null
                lastDialogLayout = null
                lastDialogSuggestionLocales = null
            },
            onOpenLayoutSettings = { locale, layout, additionalSuggestionLocales ->
                // Preserve current selections before opening layout picker
                lastDialogLocale = locale
                lastDialogLayout = layout ?: AdditionalSubtypeUtils.getLayoutForLocale(context.assets, locale, context)
                lastDialogSuggestionLocales = additionalSuggestionLocales
                layoutPicker.launch(Intent(context, KeyboardLayoutActivity::class.java).apply {
                    putExtra("locale", locale)
                    putExtra("layout", lastDialogLayout ?: editStyle?.layout)
                })
                showAddDialog = false
            },
            onSave = { locale, layout, additionalSuggestionLocales ->
                val duplicateErrorMsg = context.getString(R.string.custom_input_styles_duplicate_error)
                val targetOld = editStyle

                // A registered style has an explicit KeyboardLayoutSet. Editing the mapping
                // alone would leave Android on the old layout and retain automatic ownership.
                val autoAdded = targetOld != null &&
                    "${targetOld.locale}:${targetOld.layout}" in SettingsManager.autoAddedInputStyles(context)
                if (targetOld?.isSystemLocale == true && !autoAdded && inputStyleLocaleKey(locale) != "ko") {
                    val savedLayout = updateLocaleLayoutMapping(context, locale, layout, targetOld.layout)
                        ?: return@AddCustomInputStyleDialog context.getString(R.string.ordinary_error)
                    // An untouched legacy style may already have separate QWERTZ suggestions.
                    if (savedLayout == layout || additionalSuggestionLocales != targetOld.additionalSuggestionLocales) {
                        SettingsManager.setAdditionalSuggestionLocalesForInputStyle(
                            context, locale, savedLayout, additionalSuggestionLocales
                        )
                    }
                    inputStyles = loadCustomInputStyles(context)
                    showAddDialog = false
                    editStyle = null
                    lastDialogLocale = null
                    lastDialogLayout = null
                    lastDialogSuggestionLocales = null
                    coroutineScope.launch {
                        val message = context.getString(
                            R.string.custom_input_styles_layout_mapping_updated,
                            styleLanguageName(context, locale), styleLayoutName(context, savedLayout)
                        )
                        snackbarHostState.showSnackbar(message)
                    }
                    null
                } else {
                    // For custom styles, update preferences
                    // Guard: prevent duplicate locale+layout (including system entries)
                    val isDuplicateCombo = inputStyles.any { existing ->
                        existing != targetOld && existing.layout == layout &&
                            inputStyleLocaleKey(existing.locale) == inputStyleLocaleKey(locale)
                    }
                    if (isDuplicateCombo) {
                        return@AddCustomInputStyleDialog duplicateErrorMsg
                    }

                    val success = if (targetOld != null) {
                        updateCustomInputStyle(context, targetOld, locale, layout, additionalSuggestionLocales)
                    } else {
                        addCustomInputStyle(context, locale, layout, additionalSuggestionLocales)
                    }

                    if (success) {
                        inputStyles = loadCustomInputStyles(context)
                        showAddDialog = false
                        editStyle = null
                        lastDialogLocale = null
                        lastDialogLayout = null
                        lastDialogSuggestionLocales = null
                        val msg = styleSavedMessage(context, locale, layout, updated = targetOld != null)
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(msg)
                        }
                        null
                    } else {
                        duplicateErrorMsg
                    }
                }
            }
        )
    }

    // Delete confirmation dialog
    deleteConfirmStyle?.let { style ->
        AlertDialog(
            onDismissRequest = { deleteConfirmStyle = null },
            title = { Text(stringResource(R.string.custom_input_styles_delete_confirm_title)) },
            text = { Text(stringResource(R.string.custom_input_styles_delete_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        removeCustomInputStyle(context, style.locale, style.layout)
                        ensureAtLeastOneVisibleInputStyle(context)
                        inputStyles = loadCustomInputStyles(context)
                        deleteConfirmStyle = null
                        // Immediately re-register subtypes to remove deleted one from Android
                        AdditionalSubtypeUtils.registerAdditionalSubtypes(context.applicationContext)
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(context.getString(R.string.custom_input_styles_input_style_deleted))
                        }
                    }
                ) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmStyle = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun LayoutSwitchShortcutsCard(inputStyles: List<CustomInputStyle>) {
    val context = LocalContext.current
    var altShiftLayoutSwitch by remember {
        mutableStateOf(SettingsManager.isAltShiftLayoutSwitchEnabled(context))
    }
    var altEnterLayoutSwitch by remember {
        mutableStateOf(SettingsManager.isAltEnterLayoutSwitchEnabled(context))
    }
    var ctrlSpaceLayoutSwitch by remember {
        mutableStateOf(SettingsManager.isCtrlSpaceLayoutSwitchEnabled(context))
    }
    var altSpacePrevious by remember { mutableStateOf(SettingsManager.isAltSpacePreviousLanguageEnabled(context)) }
    var ctrlLanguagePrevious by remember { mutableStateOf(SettingsManager.isCtrlLanguagePreviousEnabled(context)) }
    DisposableEffect(context) {
        val prefs = SettingsManager.getPreferences(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            altSpacePrevious = SettingsManager.isAltSpacePreviousLanguageEnabled(context)
            ctrlLanguagePrevious = SettingsManager.isCtrlLanguagePreviousEnabled(context)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var toastOnLayoutSwitch by remember {
        mutableStateOf(SettingsManager.isToastOnLayoutSwitchEnabled(context))
    }

    SettingsSectionDivider(stringResource(R.string.layout_switch_shortcuts_title))
    LanguageSwitchSettingsRows(inputStyles)
    LayoutSwitchShortcutRow(
        title = stringResource(R.string.alt_shift_layout_switch_title),
        description = stringResource(R.string.alt_shift_layout_switch_description),
        checked = altShiftLayoutSwitch,
        linkId = SettingLinkIds.CUSTOM_INPUT_STYLES_ALT_SHIFT_LAYOUT_SWITCH,
        onCheckedChange = { enabled ->
            altShiftLayoutSwitch = enabled
            SettingsManager.setAltShiftLayoutSwitchEnabled(context, enabled)
        }
    )

    LayoutSwitchShortcutRow(
        title = stringResource(R.string.alt_enter_layout_switch_title),
        description = stringResource(R.string.alt_enter_layout_switch_description),
        checked = altEnterLayoutSwitch,
        linkId = SettingLinkIds.CUSTOM_INPUT_STYLES_ALT_ENTER_LAYOUT_SWITCH,
        onCheckedChange = { enabled ->
            altEnterLayoutSwitch = enabled
            SettingsManager.setAltEnterLayoutSwitchEnabled(context, enabled)
        }
    )

    LayoutSwitchShortcutRow(
        title = stringResource(R.string.ctrl_space_layout_switch_title),
        description = stringResource(R.string.ctrl_space_layout_switch_description),
        checked = ctrlSpaceLayoutSwitch,
        linkId = SettingLinkIds.CUSTOM_INPUT_STYLES_CTRL_SPACE_LAYOUT_SWITCH,
        onCheckedChange = { enabled ->
            ctrlSpaceLayoutSwitch = enabled
            SettingsManager.setCtrlSpaceLayoutSwitchEnabled(context, enabled)
        }
    )

    LayoutSwitchShortcutRow(
        title = stringResource(R.string.alt_space_previous_language_title),
        description = stringResource(R.string.alt_space_previous_language_description),
        checked = altSpacePrevious,
        linkId = "custom_input_styles.alt_space_previous_language",
        onCheckedChange = { enabled -> SettingsManager.setAltSpacePreviousLanguageEnabled(context, enabled) }
    )
    LayoutSwitchShortcutRow(
        title = stringResource(R.string.ctrl_language_previous_title),
        description = stringResource(R.string.ctrl_language_previous_description),
        checked = ctrlLanguagePrevious,
        linkId = "custom_input_styles.ctrl_language_previous",
        onCheckedChange = { enabled -> SettingsManager.setCtrlLanguagePreviousEnabled(context, enabled) }
    )

    LayoutSwitchShortcutRow(
        title = stringResource(R.string.toast_on_layout_switch_title),
        description = stringResource(R.string.toast_on_layout_switch_description),
        checked = toastOnLayoutSwitch,
        linkId = SettingLinkIds.CUSTOM_INPUT_STYLES_LAYOUT_SWITCH_TOAST,
        onCheckedChange = { enabled ->
            toastOnLayoutSwitch = enabled
            SettingsManager.setToastOnLayoutSwitchEnabled(context, enabled)
        }
    )

}

@Composable
private fun LayoutSwitchShortcutRow(
    title: String,
    description: String,
    checked: Boolean,
    linkId: String? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    SettingsToggleRow(title = title, description = description, checked = checked,
        onCheckedChange = onCheckedChange, linkId = linkId)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppLanguageSelectorCard() {
    val context = LocalContext.current
    var selectedTag by remember { mutableStateOf(getCurrentAppLanguageTag(context)) }

    val selectedLanguage = selectedTag?.let { Locale.forLanguageTag(it).language }
    val uiLocale = context.resources.configuration.locales[0]
    Column(Modifier.fillMaxWidth().selectableGroup().settingRow(SettingLinkIds.MAIN_APP_LANGUAGE)) {
        AppLocaleManager.choices.forEach { tag ->
            val (title, subtitle) = appLanguageChoiceLabels(context, tag, uiLocale)
            SettingsRadioChoice(
                label = title,
                description = subtitle,
                selected = selectedLanguage == tag,
                leading = { LanguageMark(tag) },
                onSelect = {
                    setApplicationLanguage(context, tag)
                    selectedTag = tag
                }
            )
        }
    }
}

/**
 * Item in the list of custom input styles.
 */
@Composable
private fun CustomInputStyleItem(
    dictionaries: StyleDictionaries,
    style: CustomInputStyle,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onHideSystemLocale: () -> Unit
) {
    val context = LocalContext.current
    val details = stringResource(R.string.custom_input_styles_system_badge).takeIf { style.isSystemLocale }
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        SettingsRow(
            title = style.displayName,
            description = details,
            enabled = !style.isHidden,
            trailing = {
                if (!style.isSystemLocale) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.custom_input_styles_delete) + ", " + style.displayName
                        )
                    }
                } else {
                    IconButton(onClick = onHideSystemLocale) {
                        Icon(
                            imageVector = if (style.isHidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = stringResource(
                                if (style.isHidden) R.string.custom_input_styles_show_system_locale
                                else R.string.custom_input_styles_hide_system_locale
                            ) + ", " + style.displayName
                        )
                    }
                }
            }
        )
        for (tag in listOf(style.locale) + style.additionalSuggestionLocales) {
            val state = dictionaries.status(tag)
            val notice = state.notice(context, tag, detailed = false) ?: continue
            val includesName = state == StyleDictionaryStatus.UNLISTED && languageOfLocale(tag) != "ko"
            Text(
                if (tag == style.locale || includesName) notice else "${styleLanguageName(context, tag)} · $notice",
                style = SettingsTypography.rowDescription(),
                color = if (state == StyleDictionaryStatus.INVALID) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = SettingsSpace.edge, end = SettingsSpace.edge, bottom = SettingsSpace.rowVertical)
            )
        }
    }
}

/**
 * Dialog for adding a new custom input style or editing an existing one (including system locales).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddCustomInputStyleDialog(
    initialLocale: String? = null,
    initialLayout: String? = null,
    initialSuggestionLocales: List<String> = emptyList(),
    isSystemLocale: Boolean = false,
    onDismiss: () -> Unit,
    onOpenLayoutSettings: (String, String?, List<String>) -> Unit,
    onSave: (String, String, List<String>) -> String?
) {
    val context = LocalContext.current

    var selectedLocale by remember { mutableStateOf<String?>(initialLocale) }
    var showCustomLocaleDialog by remember { mutableStateOf(false) }
    var customLocaleInput by remember { mutableStateOf("") }
    var customLocaleError by remember { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var selectedLayout by remember(initialLocale, initialLayout) {
        mutableStateOf(initialLayout)
    }
    var selectedSuggestionLocales by remember(initialLocale, initialLayout) {
        mutableStateOf(initialSuggestionLocales.map { normalizeLocaleTag(it) }.distinct())
    }

    val dictionaries = rememberStyleDictionaries()

    LaunchedEffect(selectedLocale) {
        saveError = null
        selectedLayout = selectedLocale?.let { locale ->
            if (locale == initialLocale && initialLayout != null) {
                initialLayout
            } else {
                AdditionalSubtypeUtils.getLayoutForLocale(context.assets, locale, context)
            }
        }
    }

    // Input languages can have a bundled layout without a dictionary.
    val availableLocales = remember(context, dictionaries) {
        getAvailableInputStyleLocales(context, dictionaries)
    }
    val languageNames = remember(context, availableLocales) {
        styleLanguageNames(context, availableLocales)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    when {
                        isSystemLocale -> stringResource(R.string.custom_input_styles_edit_system_locale_title)
                        initialLocale != null -> stringResource(R.string.custom_input_styles_edit_dialog_title)
                        else -> stringResource(R.string.custom_input_styles_add_dialog_title)
                    }
                )
                saveError?.let { message ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Locale selection (disabled for system locales)
                Text(
                    text = stringResource(R.string.custom_input_styles_select_locale),
                    style = MaterialTheme.typography.labelLarge
                )
                var expandedLocale by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = expandedLocale && !isSystemLocale, // Disable expansion for system locales
                    onExpandedChange = { if (!isSystemLocale) expandedLocale = it }
                ) {
                    OutlinedTextField(
                        value = selectedLocale?.let { languageNames[it] ?: styleLanguageName(context, it) }.orEmpty(),
                        onValueChange = {},
                        readOnly = true,
                        enabled = !isSystemLocale, // Disable editing for system locales
                        label = { Text(stringResource(R.string.custom_input_styles_language_label)) },
                        trailingIcon = {
                            if (!isSystemLocale) {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedLocale)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (!isSystemLocale) Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable) else Modifier)
                    )
                    if (!isSystemLocale) {
                        ExposedDropdownMenu(
                            expanded = expandedLocale,
                            onDismissRequest = { expandedLocale = false }
                        ) {
                            availableLocales.forEach { locale ->
                                DropdownMenuItem(
                                    text = { Text(languageNames.getValue(locale)) },
                                    onClick = {
                                        selectedLocale = locale
                                        expandedLocale = false
                                    }
                                )
                            }
                            // Add custom locale option
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(stringResource(R.string.custom_input_styles_add_custom_locale))
                                    }
                                },
                                onClick = {
                                    expandedLocale = false
                                    showCustomLocaleDialog = true
                                }
                            )
                        }
                    }
                }
                if (isSystemLocale) {
                    Text(
                        text = stringResource(R.string.custom_input_styles_system_locale_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                val state = selectedLocale?.let { dictionaries.status(it) }
                val notice = selectedLocale?.let { state?.notice(context, it, detailed = true) }
                if (notice != null) {
                    val invalid = state == StyleDictionaryStatus.INVALID
                    Surface(
                        color = if (invalid) MaterialTheme.colorScheme.errorContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (invalid) MaterialTheme.colorScheme.onErrorContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(20.dp))
                            Text(text = notice, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    TextButton(onClick = {
                        context.startActivity(Intent(context, InstalledDictionariesActivity::class.java))
                    }) { Text(stringResource(R.string.dictionary_download_manage)) }
                }

                if (selectedLocale != null) {
                    Text(
                        text = stringResource(R.string.custom_input_styles_select_layout),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onOpenLayoutSettings(selectedLocale!!, selectedLayout, selectedSuggestionLocales)
                            },
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = selectedLayout
                                        ?.let { getLayoutDisplayName(context, it) }
                                        ?: stringResource(R.string.custom_input_styles_default_layout),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = stringResource(R.string.custom_input_styles_change_layout_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    SuggestionDictionariesSelector(
                        primaryLocale = selectedLocale!!,
                        dictionaries = dictionaries,
                        selectedLocales = selectedSuggestionLocales,
                        onSelectedLocalesChanged = { selectedSuggestionLocales = it }
                    )
                }

            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val locale = selectedLocale
                    val layout = selectedLayout
                    if (locale != null && layout != null) {
                        saveError = onSave(locale, layout, selectedSuggestionLocales)
                    }
                },
                enabled = selectedLocale != null && selectedLayout != null
            ) {
                Text(stringResource(R.string.custom_input_styles_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.custom_input_styles_cancel))
            }
        }
    )

    // Custom locale input dialog
    if (showCustomLocaleDialog) {
        AlertDialog(
            onDismissRequest = {
                showCustomLocaleDialog = false
                customLocaleInput = ""
                customLocaleError = null
            },
            title = { Text(stringResource(R.string.custom_input_styles_custom_locale_title)) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = customLocaleInput,
                        onValueChange = {
                            customLocaleInput = it.trim()
                            customLocaleError = null
                        },
                        label = { Text(stringResource(R.string.custom_input_styles_custom_locale_label)) },
                        placeholder = { Text(stringResource(R.string.custom_input_styles_custom_locale_placeholder)) },
                        isError = customLocaleError != null,
                        supportingText = {
                            if (customLocaleError != null) {
                                Text(customLocaleError!!, color = MaterialTheme.colorScheme.error)
                            } else {
                                Text(stringResource(R.string.custom_input_styles_custom_locale_hint))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Uri
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val localeCode = customLocaleInput.trim()
                        if (localeCode.isEmpty()) {
                            customLocaleError = context.getString(R.string.custom_input_styles_custom_locale_empty_error)
                        } else if (!isValidLocaleCode(localeCode)) {
                            customLocaleError = context.getString(R.string.custom_input_styles_custom_locale_invalid_error)
                        } else {
                            selectedLocale = localeCode
                            showCustomLocaleDialog = false
                            customLocaleInput = ""
                            customLocaleError = null
                        }
                    },
                    enabled = customLocaleInput.isNotBlank()
                ) {
                    Text(stringResource(R.string.custom_input_styles_save))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showCustomLocaleDialog = false
                        customLocaleInput = ""
                        customLocaleError = null
                    }
                ) {
                    Text(stringResource(R.string.custom_input_styles_cancel))
                }
            }
        )
    }
}

@Composable
private fun SuggestionDictionariesSelector(
    primaryLocale: String,
    dictionaries: StyleDictionaries,
    selectedLocales: List<String>,
    onSelectedLocalesChanged: (List<String>) -> Unit
) {
    val context = LocalContext.current
    val primaryLanguage = normalizeLocaleTag(primaryLocale).substringBefore('-')
    val candidates = dictionaries.locales
        .map { normalizeLocaleTag(it) }
        .distinct()
        .filter { it.substringBefore('-') != primaryLanguage }
        .sorted()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.custom_input_styles_suggestion_dictionaries),
            style = MaterialTheme.typography.labelLarge
        )
        Text(
            text = stringResource(
                R.string.custom_input_styles_primary_suggestion_dictionary,
                styleLanguageName(context, primaryLocale)
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (candidates.isEmpty()) {
            Text(
                text = stringResource(R.string.custom_input_styles_no_extra_suggestion_dictionaries),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return
        }
        candidates.forEach { locale ->
            val checked = selectedLocales.contains(locale)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onSelectedLocalesChanged(toggleLocale(selectedLocales, locale))
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = styleLanguageName(context, locale),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    val state = dictionaries.status(locale)
                    state.notice(context, locale, detailed = false)?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state == StyleDictionaryStatus.INVALID) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = checked,
                    onCheckedChange = {
                        onSelectedLocalesChanged(toggleLocale(selectedLocales, locale))
                    }
                )
            }
        }
    }
}

private fun toggleLocale(current: List<String>, locale: String): List<String> {
    return if (current.contains(locale)) {
        current.filterNot { it == locale }
    } else {
        (current + locale).distinct()
    }
}

private fun getLayoutDisplayName(context: Context, layoutName: String): String {
    return LayoutFileStore.displayMetadata(context, layoutName)?.name
        ?: layoutName
}

internal fun getCurrentAppLanguageTag(context: Context): String? {
    return SettingsManager.getAppLanguageTag(context)
}

/** Decorative mark of an app language; regional flags stand for the language's main region. */
@Composable
private fun LanguageMark(tag: String?) {
    val mark = when (tag) {
        null -> "🌐"
        "en" -> "🇬🇧"
        "it" -> "🇮🇹"
        "de" -> "🇩🇪"
        "es" -> "🇪🇸"
        "pl" -> "🇵🇱"
        "ru" -> "🇷🇺"
        "uk" -> "🇺🇦"
        "vi" -> "🇻🇳"
        "hy" -> "🇦🇲"
        "ko" -> "🇰🇷"
        else -> "🌐"
    }
    Text(mark, fontSize = 24.sp)
}

/**
 * Title and subtitle of an app language choice: the language in its own words,
 * then in the current app language. System default names the language it follows.
 */
internal fun appLanguageChoiceLabels(context: Context, tag: String?, uiLocale: Locale): Pair<String, String?> {
    fun nameIn(locale: Locale, display: Locale) =
        locale.getDisplayLanguage(display).replaceFirstChar { it.titlecase(display) }
    if (tag == null) {
        val device = android.content.res.Resources.getSystem().configuration.locales[0]
        return context.getString(R.string.app_language_system_default) to nameIn(device, device)
    }
    val locale = Locale.forLanguageTag(tag)
    val native = nameIn(locale, locale)
    val inUi = nameIn(locale, uiLocale)
    return native to inUi.takeUnless { it.equals(native, ignoreCase = true) }
}

internal fun setApplicationLanguage(context: Context, languageTag: String?) {
    SettingsManager.setAppLanguageTag(context, languageTag)
    (context.settingsActivity() as? LocalizedComponentActivity)?.refreshAppLanguage()
}

internal fun loadCustomInputStyles(context: Context): List<CustomInputStyle> {
    val entries = AdditionalSubtypeUtils.styleEntries(context, SettingsManager.getCustomInputStyles(context))
    val tracked = SettingsManager.autoAddedInputStyles(context)
    val styles = mutableListOf<CustomInputStyle>()
    fun addStyle(locale: String, layout: String, system: Boolean) {
        val hidden = (system || inputStyleLocaleKey(locale) == "ko") &&
            SettingsManager.isSystemInputStyleHidden(context, locale, layout)
        val label = styleLayoutName(context, layout)
        styles.add(CustomInputStyle(
            locale, layout, "${styleLanguageName(context, locale)} · $label",
            additionalSuggestionLocales = SettingsManager.getAdditionalSuggestionLocalesForInputStyle(context, locale, layout),
            isSystemLocale = system,
            isHidden = hidden
        ))
    }

    getSystemEnabledLocales(context).distinctBy { inputStyleLocaleKey(it) }.forEach { locale ->
        if (inputStyleLocaleKey(locale) == "ko") {
            // Legacy/restored rows may represent the system language in the UI without being
            // eligible for automatic deletion. Never synthesize an unregistered default row.
            val korean = entries.filter { inputStyleLocaleKey(it.locale) == "ko" }
            val system = korean.firstOrNull { it.pair in tracked } ?: korean.firstOrNull()
            if (system != null) addStyle(system.locale, system.layout, true)
        } else {
            addStyle(locale, AdditionalSubtypeUtils.getLayoutForLocale(context.assets, locale, context), true)
        }
    }
    entries.forEach { addStyle(it.locale, it.layout, false) }
    val distinct = styles.distinctBy { it.locale to it.layout }
    val counts = distinct.groupingBy { it.displayName }.eachCount()
    return distinct.map {
        if (counts[it.displayName] == 1) it
        else it.copy(displayName = "${it.displayName} (${it.locale} / ${it.layout})")
    }
}

private fun ensureAtLeastOneVisibleInputStyle(context: Context) {
    val styles = loadCustomInputStyles(context)
    if (styles.any { !it.isHidden }) return
    val first = styles.firstOrNull { it.isSystemLocale } ?: return
    SettingsManager.showSystemInputStyle(context, first.locale, first.layout)
}

private const val GERMAN_MIGRATED = "legacy_german_qwertz_default_migrated"
private const val LEGACY_GERMAN = "german_multitap_qwertz"
private val germanSystemLocales = setOf("de", "de_DE", "de_AT", "de_CH", "de_LU")

/**
 * Gets the list of system-enabled locales.
 * Returns locales in format "en_US", "it_IT", etc.
 */
private fun getSystemEnabledLocales(context: Context): List<String> {
    val locales = mutableListOf<String>()

    try {
            val config = context.applicationContext.resources.configuration
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            // Android N+ (API 24+)
            val localeList = config.locales
            for (i in 0 until localeList.size()) {
                val locale = localeList[i]
                val localeStr = formatLocaleString(locale)
                if (localeStr.isNotEmpty() && !locales.contains(localeStr)) {
                    locales.add(localeStr)
                }
            }
        } else {
            // Pre-Android N
            @Suppress("DEPRECATION")
            val locale = config.locale
            val localeStr = formatLocaleString(locale)
            if (localeStr.isNotEmpty()) {
                locales.add(localeStr)
            }
        }
    } catch (e: Exception) {
        android.util.Log.e("CustomInputStyles", "Error getting system locales", e)
    }

    return locales.filterNot(AppLocaleManager::isFrench)
}

/**
 * Formats a Locale object to "en_US" format.
 */
private fun formatLocaleString(locale: Locale): String {
    val language = locale.language
    val country = locale.country

    return if (country.isNotEmpty()) {
        "${language}_$country"
    } else {
        language
    }
}

private fun storedStyles(context: Context) = SettingsManager.getCustomInputStyles(context)
    .split(';').map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()

private fun String.stylePair() = split(':', limit = 3).take(2).joinToString(":") { it.trim() }

// Aliases are equivalent for adding styles, but only the exact stored pair is editable.
private fun String.matchesStyle(locale: String, layout: String): Boolean =
    inputStyleLocaleKey(substringBefore(':').trim()) == inputStyleLocaleKey(locale) &&
        substringAfter(':', "").substringBefore(':').trim() == layout

private fun removeUnusedSuggestions(context: Context, entries: List<String>, locale: String, layout: String) {
    // ko-KR shares a key with ko_KR and can also inherit the language-only ko setting.
    if (entries.none { it.matchesStyle(locale, layout) }) {
        SettingsManager.removeAdditionalSuggestionLocalesForInputStyle(context, locale, layout)
    }
}

internal fun addCustomInputStyle(
    context: Context,
    locale: String,
    layout: String,
    additionalSuggestionLocales: List<String>
): Boolean = synchronized(DirectBootKeyboardConfig.SOURCE_LOCK) {
    if (AppLocaleManager.isFrench(locale)) return false
    val entries = storedStyles(context)
    if (entries.any { it.matchesStyle(locale, layout) }) return false

    val newEntry = "$locale:$layout"
    entries.add(newEntry)
    SettingsManager.saveInputStyles(context, entries.joinToString(";"), userEdited = newEntry)
    SettingsManager.setAdditionalSuggestionLocalesForInputStyle(context, locale, layout, additionalSuggestionLocales)
    true
}

internal fun updateCustomInputStyle(
    context: Context,
    oldStyle: CustomInputStyle,
    newLocale: String,
    newLayout: String,
    additionalSuggestionLocales: List<String>
): Boolean = DirectBootKeyboardConfig.changeSources(context) {
    val entries = storedStyles(context)
    if (AppLocaleManager.isFrench(oldStyle.locale) || AppLocaleManager.isFrench(newLocale)) return@changeSources false
    val oldKey = "${oldStyle.locale}:${oldStyle.layout}"
    val newKey = "$newLocale:$newLayout"
    val index = entries.indexOfFirst { it.stylePair() == oldKey }
    if (index < 0) return@changeSources false
    val duplicate = entries.indices.any { it != index && entries[it].matchesStyle(newLocale, newLayout) }
    if (oldKey != newKey && duplicate) return@changeSources false

    val extra = entries[index].split(':', limit = 3).getOrNull(2)
    entries[index] = if (extra == null) newKey else "$newKey:$extra"
    SettingsManager.saveInputStyles(context, entries.joinToString(";"), userEdited = oldKey)
    if (oldStyle.isSystemLocale) updateLocaleLayoutMapping(context, newLocale, newLayout)
    if (oldKey != newKey) {
        removeUnusedSuggestions(context, entries, oldStyle.locale, oldStyle.layout)
    }
    SettingsManager.setAdditionalSuggestionLocalesForInputStyle(context, newLocale, newLayout, additionalSuggestionLocales)
    true
}

internal fun removeCustomInputStyle(context: Context, locale: String, layout: String) {
    if (AppLocaleManager.isFrench(locale)) return
    synchronized(DirectBootKeyboardConfig.SOURCE_LOCK) {
        val entries = storedStyles(context)
        val index = entries.indexOfFirst { it.stylePair() == "$locale:$layout" }
        if (index < 0) return
        entries.removeAt(index)
        SettingsManager.setCustomInputStyles(context, entries.joinToString(";"))
        removeUnusedSuggestions(context, entries, locale, layout)
    }
}

/**
 * Gets display name for a locale.
 */
internal fun inputLocaleDisplayName(context: Context, locale: String): String {
    return try {
        val localeObj = Locale.forLanguageTag(locale.replace('_', '-'))
        localeObj.getDisplayName(context.resources.configuration.locales[0])
    } catch (e: Exception) {
        locale
    }
}

private fun normalizeLocaleTag(locale: String): String {
    return locale.trim().replace('_', '-')
}

/**
 * Input languages offered in the add dialog: every dictionary locale plus each
 * language with a bundled layout (e.g. Uyghur), which needs no dictionary.
 */
internal fun getAvailableInputStyleLocales(
    context: Context,
    dictionaries: StyleDictionaries = StyleDictionaries.read(context)
): List<String> {
    val dictionaryLocales = dictionaries.locales
    val coveredLanguages = dictionaryLocales.map { languageOfLocale(it) }.toSet()
    val layoutLanguages = getBundledLayoutLanguages(context).filterNot { it in coveredLanguages }
    return (dictionaryLocales + layoutLanguages).filterNot(AppLocaleManager::isFrench).distinct().sorted()
}

private fun languageOfLocale(locale: String): String =
    normalizeLocaleTag(locale).substringBefore('-').lowercase()

private fun getBundledLayoutLanguages(context: Context): Set<String> = try {
    val json = context.assets.open("common/locale_layout_mapping.json").bufferedReader().use { org.json.JSONObject(it.readText()) }
    json.keys().asSequence().map(::languageOfLocale).filter { it.isNotEmpty() }.toSet()
} catch (e: Exception) {
    android.util.Log.w("CustomInputStyles", "Error reading bundled locale-layout mapping", e)
    emptySet()
}

@Composable
private fun rememberStyleDictionaries(): StyleDictionaries {
    val context = LocalContext.current
    val revision = rememberDictionaryRevision()
    return remember(context, revision) { StyleDictionaries.read(context) }
}

/**
 * Validates a locale code format.
 * Accepts formats like "en", "en_US", "en-US", etc.
 */
private fun isValidLocaleCode(localeCode: String): Boolean {
    if (localeCode.isEmpty() || AppLocaleManager.isFrench(localeCode)) return false

    // Basic validation: should contain only letters, numbers, underscores, or hyphens
    // Format: 2-3 letter language code, optionally followed by underscore/hyphen and 2-3 letter country code
    val pattern = "^[a-zA-Z]{2,3}([_-][a-zA-Z]{2,3})?$".toRegex()
    return pattern.matches(localeCode)
}

/**
 * Updates the locale-layout mapping in the JSON file.
 * Reads from assets first, then merges with custom file, and saves to custom file.
 * If the locale being updated is currently active in the IME, immediately applies the layout change.
 */
internal fun updateLocaleLayoutMapping(
    context: Context,
    locale: String,
    layout: String,
    previousSystemLayout: String? = null
): String? {
    try {
        val json = context.assets.open("common/locale_layout_mapping.json").bufferedReader().use {
            org.json.JSONObject(it.readText())
        }
        // Do not mask an existing "ko" or "ko-KR" override with the bundled regional default.
        json.remove("ko_KR")

        val savedLayout = DirectBootKeyboardConfig.changeSources(context) {
            val file = java.io.File(context.filesDir, "locale_layout_mapping.json")
            if (file.exists()) {
                val overrides = org.json.JSONObject(file.readText())
                overrides.keys().forEach { key -> json.put(key, overrides.get(key)) }
            }

            // Only an explicit save of a system style can migrate the old bundled default.
            // A user file with either ID makes the source ambiguous. Leave it intact.
            val prefs = SettingsManager.getPreferences(context)
            val migrate = previousSystemLayout != null && locale in germanSystemLocales &&
                !prefs.getBoolean(GERMAN_MIGRATED, false) &&
                LayoutFileStore.findExistingLayoutFile(context, LEGACY_GERMAN) == null &&
                LayoutFileStore.findExistingLayoutFile(context, "qwertz") == null
            val selected = if (migrate && layout == previousSystemLayout && layout == LEGACY_GERMAN) {
                "qwertz"
            } else layout
            if (migrate) {
                for (key in germanSystemLocales) {
                    if (json.optString(key) == LEGACY_GERMAN) json.put(key, "qwertz")
                }
            }
            // The actual user selection wins. Publish once, before marking the migration complete.
            json.put(locale, selected)
            file.writeSettingsFileAtomically(json.toString(2))
            if (migrate) prefs.edit().putBoolean(GERMAN_MIGRATED, true).apply()
            selected
        }

        android.util.Log.d("CustomInputStyles", "Updated locale-layout mapping: $locale -> $savedLayout")

        // Check if the locale being updated is currently active in the IME
        try {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            val currentSubtype = imm?.currentInputMethodSubtype
            val currentLocale = currentSubtype?.localeString()

            if (currentLocale != null && inputStyleLocaleKey(currentLocale) == inputStyleLocaleKey(locale) &&
                (SettingsManager.isKeyboardLayoutAutoByLocale(context) ||
                    rocks.pkb.plektra.inputmethod.OrdinaryChoice.read(context) == rocks.pkb.plektra.inputmethod.OrdinaryChoice.Follow)
            ) {
                // The locale being updated is currently active, immediately apply the layout change
                android.util.Log.d("CustomInputStyles", "Locale $locale is currently active, applying layout change immediately")
                SettingsManager.notifyKeyboardLayoutAutoMappingUpdated(context)
            }
        } catch (e: Exception) {
            android.util.Log.w("CustomInputStyles", "Error checking current IME locale")
        }
        return savedLayout
    } catch (e: Exception) {
        android.util.Log.e("CustomInputStyles", "Error updating locale-layout mapping")
        return null
    }
}

@Composable
private fun rememberDictionaryRevision(): Int {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) revision++
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return revision
}
