package rocks.pkb.plektra

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.PlatformImeOptions
import androidx.compose.ui.text.input.TextFieldValue
import rocks.pkb.plektra.core.InputContextState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Id of the settings row that is currently highlighted (deep link or search
 * result target), or null. Rows opt in via [settingRow].
 */
val LocalSettingHighlightId = compositionLocalOf<String?> { null }

/**
 * Invoked with a setting link id when the user long-presses an addressable row.
 * Null when the surrounding screen does not support sharing (e.g. previews).
 */
val LocalSettingLinkLongPress = compositionLocalOf<((String) -> Unit)?> { null }

/**
 * Makes a settings row addressable: long-press asks the surrounding app to show
 * the share/copy sheet, and while its id matches [LocalSettingHighlightId] the
 * row scrolls into view and its outline blinks a few times (no persistent
 * highlight). The outline is drawn on top of the row content so it works even
 * when the row root is a Surface that paints its own background.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.settingRow(
    linkId: String?,
    onClick: (() -> Unit)? = null
): Modifier {
    if (linkId == null) {
        return if (onClick != null) clickable(onClick = onClick) else this
    }
    val highlightId = LocalSettingHighlightId.current
    val longPressHandler = LocalSettingLinkLongPress.current
    val hapticFeedback = LocalHapticFeedback.current
    val highlighted = highlightId == linkId

    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val outlineColor = MaterialTheme.colorScheme.tertiary
    val outlineAlpha = remember { Animatable(0f) }
    LaunchedEffect(highlighted) {
        if (highlighted) {
            bringIntoViewRequester.bringIntoView()
            // ~3 blinks over ~1.65 s; the screen clears the highlight after
            // 1.8 s, which fades the remaining outline out gently.
            outlineAlpha.snapTo(0f)
            outlineAlpha.animateTo(1f, tween(durationMillis = 150))
            repeat(3) {
                outlineAlpha.animateTo(0.15f, tween(durationMillis = 250))
                outlineAlpha.animateTo(1f, tween(durationMillis = 250))
            }
        } else {
            outlineAlpha.animateTo(0f, tween(durationMillis = 300))
        }
    }

    val onLongClick = longPressHandler?.let { handler ->
        {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
            handler(linkId)
        }
    }

    val base = this
        .bringIntoViewRequester(bringIntoViewRequester)
        .drawWithContent {
            drawContent()
            if (outlineAlpha.value > 0.01f) {
                val stroke = 2.dp.toPx()
                drawRoundRect(
                    color = outlineColor.copy(alpha = outlineAlpha.value),
                    topLeft = Offset(stroke / 2f, stroke / 2f),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(8.dp.toPx()),
                    style = Stroke(width = stroke)
                )
            }
        }
    return when {
        onClick != null && onLongClick != null ->
            base.combinedClickable(onClick = onClick, onLongClick = onLongClick)
        onClick != null ->
            base.clickable(onClick = onClick)
        onLongClick != null ->
            base.pointerInput(linkId, onLongClick) {
                detectTapGestures(onLongPress = { onLongClick() })
            }
        else -> base
    }
}

/**
 * Breadcrumb like "Settings › Text input" for a settings entry.
 */
@Composable
fun settingEntryBreadcrumb(entry: SettingEntry): String {
    val context = LocalContext.current
    return SettingLinkRegistry.breadcrumbTitles(entry.route)
        .joinToString(" › ", transform = context::getString)
}

/** Share a readable path. Internal URIs are only for explicit SettingsActivity intents. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingLinkSheet(entry: SettingEntry, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val title = stringResource(entry.displayTitleRes(context))
    val text = SettingLinkRegistry.shareText(stringResource(R.string.app_name), settingEntryBreadcrumb(entry), title)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(text, style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = {
                clipboard.setText(AnnotatedString(text))
                onDismiss()
            }) { Text(stringResource(R.string.nav_mode_action_copy)) }
            Button(onClick = {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                context.startActivity(Intent.createChooser(send, null))
                onDismiss()
            }) { Text(stringResource(R.string.settings_link_share)) }
        }
    }
}

// A native selection shortcut can use the frame rendered before finishComposingText.
// Keep the new selection without restoring the composing span that just ended.
internal fun resolveSearchEdit(
    current: TextFieldValue,
    proposed: TextFieldValue,
    rendered: TextFieldValue
): TextFieldValue {
    val staleSpan = current.composition == null && rendered.composition != null &&
        proposed.composition == rendered.composition && proposed.selection != current.selection &&
        proposed.text == current.text && proposed.text == rendered.text
    return if (staleSpan) proposed.copy(composition = null) else proposed
}

/**
 * Search field for the settings main screen.
 */
@Composable
fun SettingsSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(TextFieldValue(value)) }
    // A parent clear or replacement starts with no inherited selection or composition.
    val fieldValue = if (edit.text == value) edit else TextFieldValue(value)
    if (fieldValue != edit) {
        androidx.compose.runtime.SideEffect { edit = fieldValue }
    }
    Surface(
        modifier = modifier.height(48.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(
            width = if (focused) 2.dp else 1.dp,
            color = if (focused) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outline
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_search_hint),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = fieldValue,
                    onValueChange = { proposed ->
                        val previous = edit
                        edit = resolveSearchEdit(previous, proposed, fieldValue)
                        if (previous.text != edit.text) onValueChange(edit.text)
                    },
                    keyboardOptions = KeyboardOptions(
                        platformImeOptions = PlatformImeOptions(
                            privateImeOptions = InputContextState.SEARCH_IME_OPTION
                        )
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focused = it.isFocused },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    singleLine = true,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary)
                )
            }
            if (value.isNotEmpty()) {
                IconButton(
                    onClick = { onValueChange("") },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Clear,
                        contentDescription = stringResource(R.string.auto_correct_clear_search)
                    )
                }
            }
        }
    }
}

// Deliberately separate from displayTitleRes, which also feeds scoring and shared links.
internal fun SettingEntry.koreanResultTitleRes(context: android.content.Context): Int? {
    if (context.resources.configuration.locales[0].language != "ko") return null
    return when (id) {
        SettingLinkIds.MAIN_NAV_MODE -> R.string.search_result_main_nav_mode
        "nav_mode.enabled" -> R.string.search_result_nav_mode_enabled
        "text_expansion.snippets.tab" -> R.string.search_result_snippets_tab
        "text_expansion.emoji_symbols.tab" -> R.string.search_result_emoji_symbols_tab
        "text_expansion.snippets.enter" -> R.string.search_result_snippets_enter
        "text_expansion.emoji_symbols.enter" -> R.string.search_result_emoji_symbols_enter
        "text_expansion.snippets.space" -> R.string.search_result_snippets_space
        "text_expansion.emoji_symbols.space" -> R.string.search_result_emoji_symbols_space
        "text_expansion.snippets.prefix_space" -> R.string.search_result_snippets_prefix_space
        "text_expansion.emoji_symbols.prefix_space" -> R.string.search_result_emoji_symbols_prefix_space
        "text_expansion.snippets.presentation" -> R.string.search_result_snippets_presentation
        "text_expansion.emoji_symbols.presentation" -> R.string.search_result_emoji_symbols_presentation
        else -> null
    }
}

/**
 * One search result row: entry title with its screen breadcrumb.
 */
@Composable
fun SettingSearchResultRow(
    entry: SettingEntry,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            val context = LocalContext.current
            val resultTitle = entry.koreanResultTitleRes(context)
            Text(
                text = stringResource(resultTitle ?: entry.displayTitleRes(context)),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                maxLines = if (resultTitle == null) 1 else Int.MAX_VALUE
            )
            Text(
                text = settingEntryBreadcrumb(entry),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
