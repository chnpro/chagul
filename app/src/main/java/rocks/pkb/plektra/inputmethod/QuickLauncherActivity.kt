package rocks.pkb.plektra.inputmethod

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.lifecycleScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import rocks.pkb.plektra.AppListHelper
import rocks.pkb.plektra.LocalizedComponentActivity
import rocks.pkb.plektra.R
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.commands.CommandExecutor
import rocks.pkb.plektra.commands.CommandIcon
import rocks.pkb.plektra.commands.CommandRegistry
import rocks.pkb.plektra.commands.CommandSourceId
import rocks.pkb.plektra.commands.CommandSurface
import rocks.pkb.plektra.commands.CommandTarget
import rocks.pkb.plektra.commands.PlektraCommandSource
import rocks.pkb.plektra.commands.displayName
import rocks.pkb.plektra.commands.displaySubtitle
import rocks.pkb.plektra.commands.displayTitle
import rocks.pkb.plektra.data.layout.LayoutMappingRepository
import rocks.pkb.plektra.ui.theme.PlektraTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.icu.text.BreakIterator

class QuickLauncherActivity : LocalizedComponentActivity() {
    private var commands: List<CommandTarget> = emptyList()
    private var query by mutableStateOf("")
    /** Inclusive start / exclusive end of the search-field selection (collapsed = caret). */
    private var querySelectionStart by mutableStateOf(0)
    private var querySelectionEnd by mutableStateOf(0)
    private var autoStartSingle by mutableStateOf(false)
    private var limitResults by mutableStateOf(false)
    private var widthPercent by mutableStateOf(100)
    private var pillMode by mutableStateOf(false)
    private var typoTolerantRanking by mutableStateOf(false)
    private var filteredCommands by mutableStateOf(emptyList<CommandTarget>())
    private var commandCustomizations: Map<String, SettingsManager.QuickLauncherCommandCustomization> = emptyMap()
    private var commandCustomizationRevision by mutableStateOf(0)
    private var highlightFavorites by mutableStateOf(true)
    private var favoriteColor by mutableStateOf(SettingsManager.QUICK_LAUNCHER_DYNAMIC_FAVORITE_COLOR)
    private var iconColors by mutableStateOf(false)
    private var showAliasFirst by mutableStateOf(true)
    private var staticTopHighlight by mutableStateOf(false)
    private var staticTopHighlightColor by mutableStateOf(0x7A4285F4)
    private var animationDurationMs by mutableStateOf(120)
    private var loadingApps by mutableStateOf(false)
    private var launchedAutomatically = false
    /**
     * True while the query comes from typing in the focused, running launcher. Auto-start runs only
     * then: pausing, losing focus or a canceled key-up disarms it until the next edit.
     */
    private var autoStartArmed = false
    private var resumed = false
    private var windowFocused = false
    private var registryLoad: Job? = null
    private var changeObserver: Job? = null
    private var requestedRevision = -1L
    private var resultRevision = -1L
    private var completeResults = true
    internal lateinit var keyboard: QuickLauncherKeyboard
    private val keyboardLayout get() = keyboard.layout
    private val hangul = QuickLauncherHangulSession()
    // Keep explicit-launch mode across commits, cursor moves, mixed text and late loads.
    private var directHangul = false
    private var selectionAnchor: Int? = null
    // Tests supply both sides before onCreate so no package query or real command is needed.
    internal var commandSource: (() -> List<CommandTarget>)? = null
    internal var executeCommand: (CommandTarget) -> Boolean = { CommandExecutor(this).execute(it).isSuccess }
    /**
     * Resolves long presses exactly as in an editor. The launcher has no editor, so the IME never
     * sees its keys as typing and the launcher runs the long press itself.
     */
    private val longPressResolver by lazy {
        AlternateCharacterManager(
            assets = assets,
            prefs = SettingsManager.getPreferences(this),
            context = this,
            activeLayoutNameProvider = { keyboard.name }
        ).apply {
            reloadSymMappings()
            reloadSymMappings2()
        }
    }
    private val longPressHandler = Handler(Looper.getMainLooper())
    private val pendingLongPresses = mutableMapOf<Int, PendingLongPress>()
    private var enterHandledOnKeyDown = false
    private var lastEnterDown: Long? = null
    private var pendingDismissKeyCode: Int? = null
    /**
     * Set once closing begins, by dismissal or a started command. From then on the launcher takes
     * no query, Enter or command input, and the activity finishes at once (see [requestAnimatedDismiss]).
     */
    private var closing = false
    private var quickLauncherPrefsListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        disableActivityAnimations()
        window.requestFeature(android.view.Window.FEATURE_NO_TITLE)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        )
        window.setBackgroundDrawableResource(android.R.color.transparent)
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        autoStartSingle = SettingsManager.getQuickLauncherAutoStartSingle(this)
        limitResults = SettingsManager.getQuickLauncherLimitResults(this)
        widthPercent = SettingsManager.getQuickLauncherWidthPercent(this)
        pillMode = SettingsManager.getQuickLauncherPillMode(this)
        typoTolerantRanking = SettingsManager.getQuickLauncherTypoTolerantRanking(this)
        commandCustomizations = SettingsManager.getQuickLauncherCommandCustomizations(this)
        highlightFavorites = SettingsManager.getQuickLauncherHighlightFavorites(this)
        favoriteColor = SettingsManager.getQuickLauncherFavoriteColor(this)
        iconColors = SettingsManager.getQuickLauncherIconColors(this)
        showAliasFirst = SettingsManager.getQuickLauncherShowAliasFirst(this)
        staticTopHighlight = SettingsManager.getQuickLauncherStaticTopHighlight(this)
        staticTopHighlightColor = SettingsManager.getQuickLauncherStaticTopHighlightColor(this)
        animationDurationMs = SettingsManager.getQuickLauncherAnimationDurationMs(this)
        if (!::keyboard.isInitialized) keyboard = QuickLauncherKeyboard(this)
        commands = commandSource?.invoke().orEmpty()
        resultRevision = AppListHelper.revision
        loadingApps = commandSource == null
        refreshFilteredCommands()
        registerQuickLauncherPreferencesListener()
        onBackPressedDispatcher.addCallback(this) { requestAnimatedDismiss() }

        setContent {
            PlektraTheme(applySystemBars = false) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // Let the launcher handle typing before a focused result interprets
                        // Space or Enter as a click. With no focused child Activity handles it.
                        .onPreviewKeyEvent { previewLauncherKey(it.nativeKeyEvent) }
                        .clickable { requestAnimatedDismiss() },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    QuickLauncherSheet(
                        query = query,
                        querySelectionStart = querySelectionStart,
                        querySelectionEnd = querySelectionEnd,
                        commands = filteredCommands,
                        loadingApps = loadingApps,
                        limitResults = limitResults,
                        widthPercent = widthPercent,
                        pillMode = pillMode,
                        customizations = commandCustomizations,
                        customizationRevision = commandCustomizationRevision,
                        highlightFavorites = highlightFavorites,
                        favoriteColor = favoriteColor,
                        iconColors = iconColors,
                        showAliasFirst = showAliasFirst,
                        staticTopHighlight = staticTopHighlight,
                        staticTopHighlightColor = staticTopHighlightColor,
                        animationDurationMs = animationDurationMs,
                        onCommandSelected = ::selectCommand,
                        onCustomizationChanged = { updateCommandCustomization(it) },
                        onCustomizationsReloadRequested = { reloadCommandCustomizations() },
                        onMoveFavorite = { commandId, direction -> moveFavorite(commandId, direction) },
                        onDismiss = { requestAnimatedDismiss() }
                    )
                }
            }
        }

    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_TOGGLE_REQUEST, false)) {
            requestAnimatedDismiss()
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (!closing && commandSource == null) {
            reloadCommandsFromRegistry()
            changeObserver = lifecycleScope.launch {
                AppListHelper.revisions.collect { revision ->
                    if (revision != requestedRevision) reloadCommandsFromRegistry()
                }
            }
        }
    }

    override fun onPause() {
        // Long presses must not fire, nor hold back or start an auto-start, behind another window.
        resumed = false
        stopRegistry()
        leaveInteraction()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        windowFocused = hasFocus
        if (!hasFocus) leaveInteraction()
    }

    /** Neither a pending long press nor a later command load may then start a command. */
    private fun leaveInteraction() {
        if (::keyboard.isInitialized) keyboard.reset()
        enterHandledOnKeyDown = false
        finishComposition()
        invalidatePendingLongPresses()
        autoStartArmed = false
    }

    private fun finishComposition() {
        if (!hangul.active) return
        hangul.finish()
        pendingLongPresses.values.forEach { if (it.hangulToken != null) invalidateLongPress(it) }
    }

    private fun switchLayout() {
        finishComposition()
        invalidatePendingLongPresses()
        autoStartArmed = false
    }

    override fun onDestroy() {
        leaveInteraction()
        cancelPendingLongPresses()
        quickLauncherPrefsListener?.let { listener ->
            SettingsManager.getPreferences(this).unregisterOnSharedPreferenceChangeListener(listener)
        }
        quickLauncherPrefsListener = null
        super.onDestroy()
    }

    private fun previewLauncherKey(event: KeyEvent): Boolean = when (event.action) {
        KeyEvent.ACTION_DOWN -> handleQuickLauncherKeyDown(event.keyCode, event)
        KeyEvent.ACTION_UP -> handleQuickLauncherKeyUp(event.keyCode, event)
        else -> false
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return handleQuickLauncherKeyDown(keyCode, event) || super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        return handleQuickLauncherKeyUp(keyCode, event) || super.onKeyUp(keyCode, event)
    }

    private fun handleQuickLauncherKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        // Keys that still reach the closing window must neither edit the query nor start a
        // command. Focus has already moved; only events queued before that land here.
        if (closing) return true
        hangul.checkSelection(query, querySelectionStart, querySelectionEnd)
        val koreanLetter = keyboard.dubeolsik && keyCode in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z &&
            event != null && HangulInputPolicy.plainHardwareEvent(event) &&
            !event.isAltPressed && !event.isCtrlPressed
        if (!koreanLetter || event?.repeatCount != 0) hangul.interruptPair()
        if (isSymQuickLauncherToggle(keyCode, event)) {
            return handleDismissKeyDown(keyCode, event)
        }
        if (event != null && resumed && windowFocused && pendingDismissKeyCode == null &&
            keyboard.down(event, ::switchLayout)) return true

        // Remapped Q25/Titan Ctrl arrives as KEYCODE_CTRL_* (often deviceId=-1,
        // scanCode=0) with META_CTRL_ON. Consume the modifier key itself; letter
        // shortcuts use isCtrlPressed on the following key. No IME bridge needed.
        if (keyCode == KeyEvent.KEYCODE_CTRL_LEFT || keyCode == KeyEvent.KEYCODE_CTRL_RIGHT) {
            return true
        }

        if (event?.isCtrlPressed == true) {
            return when (keyCode) {
                KeyEvent.KEYCODE_A -> {
                    finishComposition()
                    selectAllQuery()
                    true
                }
                KeyEvent.KEYCODE_C -> {
                    finishComposition()
                    copyQuerySelectionToClipboard()
                    true
                }
                KeyEvent.KEYCODE_X -> {
                    finishComposition()
                    if (copyQuerySelectionToClipboard()) {
                        replaceQuerySelection("")
                    }
                    true
                }
                KeyEvent.KEYCODE_V -> {
                    finishComposition()
                    pasteFromClipboard()
                    true
                }
                else -> false
            }
        }

        // Physical Back and Escape use the same down/up pair. A canceled up
        // must leave both the launcher and the current selection intact.
        if (isDismissKey(keyCode)) return handleDismissKeyDown(keyCode, event)

        when (keyCode) {
            KeyEvent.KEYCODE_ENTER -> {
                if (enterHandledOnKeyDown) return true
                enterHandledOnKeyDown = true
                if (event != null) {
                    if (event.repeatCount != 0 || event.isCanceled || lastEnterDown == event.downTime) return true
                    lastEnterDown = event.downTime
                }
                if (hangul.active) {
                    finishComposition()
                    autoStartArmed = false
                    // Rank the committed query now. Never queue Enter for a later registry load.
                    refreshFilteredCommands()
                }
                launchTopMatch()
                return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.KEYCODE_MOVE_END -> {
                if (event == null || event.isAltPressed || event.isSymPressed || event.isMetaPressed) return false
                moveCaret(keyCode, event.isShiftPressed)
                return true
            }
            KeyEvent.KEYCODE_DEL -> {
                if (hangul.active && event?.isShiftPressed != true && event?.isAltPressed != true) {
                    applyHangulEdit(hangul.backspace(query))
                    return true
                }
                finishComposition()
                if (hasQuerySelection()) {
                    replaceQuerySelection("")
                    return true
                }
                if (querySelectionStart > 0) {
                    querySelectionStart = previousCharacter(querySelectionStart)
                    replaceQuerySelection("")
                }
                return true
            }
        }

        // A held key with a long press gives its text once, as in an editor, not repeats.
        if ((event?.repeatCount ?: 0) > 0 && pendingLongPresses.containsKey(keyCode)) {
            return true
        }

        val text = resolveTypedText(keyCode, event)
        if (!text.isNullOrEmpty()) {
            val compose = koreanLetter && text.length == 1 && text[0] in 'ㄱ'..'ㅣ'
            if (compose && event != null) {
                if (event.isCanceled || event.repeatCount > 0 || !resumed || !windowFocused) return true
                val previous = pendingLongPresses[keyCode]
                if (previous?.hangulToken != null && previous.matches(event)) return true
            }
            val longPress = longPressFor(keyCode, event, text)
            cancelPendingLongPress(keyCode)
            if (compose && event != null) {
                val interval = if (SettingsManager.getHangulDoubleTapEnabled(this))
                    SettingsManager.getHangulDoubleTapIntervalMs(this) else 0L
                val alternate = if (interval > 0) HangulInputPolicy.doubleTapOutput(
                    keyCode, event, text, keyboardLayout[keyCode]
                ) else null
                val edit = hangul.input(querySelectionStart, querySelectionEnd, event, text.single(), alternate, interval)
                directHangul = true
                applyHangulEdit(edit)
                if (longPress != null) {
                    // A moved final still owns the key for repeat suppression, but can no
                    // longer be replaced by a hold. Its token must never match another edit.
                    longPress.hangulToken = hangul.lastInput ?: Any()
                    pendingLongPresses[keyCode] = longPress
                    scheduleLongPress(longPress)
                }
                return true
            }
            finishComposition()
            if (longPress != null) {
                // Registered before the text goes in, so auto-start waits for the long press.
                pendingLongPresses[keyCode] = longPress
            }
            replaceQuerySelection(text)
            pendingLongPresses[keyCode]?.let { pending ->
                pending.start = querySelectionStart - text.length
                scheduleLongPress(pending)
            }
            return true
        }

        return false
    }

    /** [longPressText] is null or [typedText] itself where the long press changes nothing. */
    private class PendingLongPress(val typedText: String, val longPressText: String?, event: KeyEvent) {
        var hangulToken: Any? = null
        val downTime = event.downTime
        val time = event.eventTime
        val device = event.deviceId
        val scan = event.scanCode
        fun matches(event: KeyEvent) = device == event.deviceId && scan == event.scanCode && downTime == event.downTime
        var threshold = Long.MAX_VALUE
        /** Index in the query where [typedText] went in; negative until it is in. */
        var start: Int = -1
        /** True until the long press fires, is invalidated or its key comes up. */
        var awaiting: Boolean = true
        var runnable: Runnable? = null
    }

    /**
     * The long press of a press that typed [typedText], or null when the key has none: then the
     * press neither waits nor swallows repeats. As in an editor, a key with a long press keeps it
     * even where it resolves to [typedText] itself.
     *
     * Resolves against the layout [resolveTypedText] typed with: none when the launcher ignores the
     * keyboard layout. [typedText] is the text the launcher actually inserted; the launcher does
     * no automatic capitalization, so only a held Shift makes it uppercase. Variations keep the
     * active layout's order either way, since that order follows the layout's language, not its
     * key positions.
     */
    private fun longPressFor(keyCode: Int, event: KeyEvent?, typedText: String): PendingLongPress? {
        if (event == null || event.repeatCount > 0) return null
        // Alt, SYM and Meta presses stay on the plain layout search, as before long presses existed.
        if (event.isAltPressed || event.isSymPressed || event.isMetaPressed) return null
        val longPressMode = SettingsManager.getLongPressModifier(this)
        if (longPressMode == "shift" && !AlternateCharacterManager.eventAllowsShiftLongPress(event)) {
            return null
        }
        val hasLongPress = longPressResolver.hasLongPressPath(
            keyCode = keyCode,
            typedText = typedText,
            wasShifted = event.isShiftPressed,
            layout = keyboardLayout,
            longPressMode = longPressMode
        )
        if (!hasLongPress) return null
        val longPressText = longPressResolver.resolveLongPressText(
            keyCode = keyCode,
            typedText = typedText,
            wasShifted = event.isShiftPressed,
            layout = keyboardLayout,
            longPressMode = longPressMode
        )
        return PendingLongPress(typedText, longPressText, event)
    }

    private fun scheduleLongPress(pending: PendingLongPress) {
        val runnable = Runnable {
            pending.awaiting = false
            pending.runnable = null
            applyLongPress(pending)
        }
        pending.runnable = runnable
        pending.threshold = SettingsManager.getLongPressThreshold(SettingsManager.getPreferences(this))
        longPressHandler.postDelayed(runnable, pending.threshold)
    }

    /** Puts the long-press text in place of the typed text, if the query still holds it there. */
    private fun applyLongPress(pending: PendingLongPress) {
        if (closing) return
        pending.hangulToken?.let { token ->
            hangul.checkSelection(query, querySelectionStart, querySelectionEnd)
            val replacement = pending.longPressText ?: return
            hangul.hold(token, replacement)?.let(::applyHangulEdit)
            return
        }
        val start = pending.start
        val end = start + pending.typedText.length
        val longPressText = pending.longPressText
        if (
            longPressText == null || longPressText == pending.typedText ||
            start < 0 || end > query.length || query.substring(start, end) != pending.typedText
        ) {
            maybeAutoLaunch()
            return
        }
        val delta = longPressText.length - pending.typedText.length
        query = query.substring(0, start) + longPressText + query.substring(end)
        if (querySelectionStart >= end) querySelectionStart += delta
        if (querySelectionEnd >= end) querySelectionEnd += delta
        pendingLongPresses.values.forEach { other ->
            if (other !== pending && other.start >= end) other.start += delta
        }
        onQueryEdited()
    }

    /** After the user changed the query: filters anew and may auto-start a single match. */
    private fun onQueryEdited() {
        // Keys that still reach a paused or unfocused launcher edit the query but never arm it.
        autoStartArmed = resumed && windowFocused
        launchedAutomatically = false
        refreshFilteredCommands()
    }

    private fun cancelPendingLongPress(keyCode: Int): PendingLongPress? {
        val pending = pendingLongPresses.remove(keyCode) ?: return null
        pending.runnable?.let(longPressHandler::removeCallbacks)
        pending.runnable = null
        return pending
    }

    private fun cancelPendingLongPresses() {
        pendingLongPresses.keys.toList().forEach(::cancelPendingLongPress)
    }

    /**
     * Stops [pending] from firing. The entry stays until its key comes up, so the key's repeats
     * still add nothing.
     */
    private fun invalidateLongPress(pending: PendingLongPress) {
        pending.runnable?.let(longPressHandler::removeCallbacks)
        pending.runnable = null
        pending.awaiting = false
    }

    private fun invalidatePendingLongPresses() {
        pendingLongPresses.values.forEach(::invalidateLongPress)
    }

    /**
     * Keeps pending long presses in step with an edit that replaced the query range [start, end)
     * with [replacementLength] characters: one the edit touches no longer fires, later ones move.
     */
    private fun onQueryRangeReplaced(start: Int, end: Int, replacementLength: Int) {
        val delta = replacementLength - (end - start)
        pendingLongPresses.values.forEach { pending ->
            if (pending.start < 0) return@forEach
            val pendingEnd = pending.start + pending.typedText.length
            when {
                pendingEnd <= start -> Unit
                pending.start >= end -> pending.start += delta
                else -> invalidateLongPress(pending)
            }
        }
    }

    private fun previousCharacter(offset: Int): Int {
        val iterator = BreakIterator.getCharacterInstance()
        iterator.setText(query)
        val start = iterator.preceding(offset)
        return if (start == BreakIterator.DONE) 0 else start
    }

    private fun moveCaret(key: Int, extend: Boolean) {
        finishComposition()
        autoStartArmed = false
        invalidatePendingLongPresses()
        val anchor = selectionAnchor ?: querySelectionStart
        val caret = if (anchor == querySelectionStart) querySelectionEnd else querySelectionStart
        val next = when (key) {
            KeyEvent.KEYCODE_MOVE_HOME -> 0
            KeyEvent.KEYCODE_MOVE_END -> query.length
            KeyEvent.KEYCODE_DPAD_LEFT -> if (!extend && hasQuerySelection()) querySelectionStart
                else previousCharacter(caret)
            else -> if (!extend && hasQuerySelection()) querySelectionEnd else {
                val iterator = BreakIterator.getCharacterInstance()
                iterator.setText(query)
                iterator.following(caret).takeUnless { it == BreakIterator.DONE } ?: query.length
            }
        }
        selectionAnchor = anchor.takeIf { extend }
        querySelectionStart = if (extend) minOf(anchor, next) else next
        querySelectionEnd = if (extend) maxOf(anchor, next) else next
    }

    internal fun debugQueryText(): String = query
    internal fun debugResults(): List<CommandTarget> = filteredCommands

    internal fun debugQuerySelectionStart(): Int = querySelectionStart

    internal fun debugQuerySelectionEnd(): Int = querySelectionEnd

    private fun hasQuerySelection(): Boolean =
        querySelectionEnd > querySelectionStart

    private fun selectAllQuery() {
        selectionAnchor = null
        querySelectionStart = 0
        querySelectionEnd = query.length
    }

    private fun replaceQuerySelection(replacement: String) {
        val start = querySelectionStart.coerceIn(0, query.length)
        val end = querySelectionEnd.coerceIn(0, query.length)
        if (start == 0 && end == query.length) directHangul = false
        replaceRange(start, end, replacement)
    }

    private fun applyHangulEdit(edit: QuickLauncherHangulSession.Edit) {
        invalidatePendingLongPresses()
        replaceRange(edit.start, edit.end, edit.text)
    }

    private fun replaceRange(start: Int, end: Int, replacement: String) {
        onQueryRangeReplaced(start, end, replacement.length)
        query = query.replaceRange(start, end, replacement)
        selectionAnchor = null
        querySelectionStart = start + replacement.length
        querySelectionEnd = querySelectionStart
        if (query.isEmpty()) directHangul = false
        onQueryEdited()
    }

    /** Copies only the active selection; returns false (clipboard untouched) without one. */
    private fun copyQuerySelectionToClipboard(): Boolean {
        val start = querySelectionStart.coerceIn(0, query.length)
        val end = querySelectionEnd.coerceIn(0, query.length)
        if (end <= start) return false
        return try {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                ?: return false
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("query", query.substring(start, end)))
            true
        } catch (_: Exception) {
            // Clipboard not available (e.g., in tests)
            false
        }
    }

    private fun pasteFromClipboard() {
        try {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            val clip = clipboard?.primaryClip
            if (clip != null && clip.itemCount > 0) {
                val text = clip.getItemAt(0).text
                if (text != null) {
                    replaceQuerySelection(text.toString())
                }
            }
        } catch (_: Exception) {
            // Clipboard not available (e.g., in tests)
        }
    }

    private fun handleQuickLauncherKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        // A canceled press, Back and Escape included, disarms auto-start until the next edit.
        if (event?.isCanceled == true) autoStartArmed = false
        if (closing) {
            pendingDismissKeyCode = null
            enterHandledOnKeyDown = false
            return true
        }
        if (pendingDismissKeyCode == keyCode) {
            return handleDismissKeyUp(keyCode, event)
        }

        if (isSymQuickLauncherToggle(keyCode, event)) {
            return true
        }

        if (event != null && resumed && windowFocused && keyboard.up(event, ::switchLayout)) return true
        if (keyCode == KeyEvent.KEYCODE_CTRL_LEFT || keyCode == KeyEvent.KEYCODE_CTRL_RIGHT) {
            return true
        }

        val held = pendingLongPresses[keyCode]
        if (event != null && held?.hangulToken != null && !held.matches(event)) return true
        if (event != null && hangul.active) {
            if (held != null && held.awaiting && held.hangulToken != null && !event.isCanceled &&
                event.eventTime - held.time >= held.threshold
            ) applyLongPress(held)
            hangul.release(event, held?.threshold ?: Long.MAX_VALUE)?.let(::applyHangulEdit)
        }
        cancelPendingLongPress(keyCode)?.let { pending ->
            // A short press ends here: auto-start, held back for the long press, may run now.
            if (pending.awaiting) maybeAutoLaunch()
        }

        if (keyCode == KeyEvent.KEYCODE_ENTER) {
            // Only DOWN can select a result. An UP can belong to a previous launcher window.
            enterHandledOnKeyDown = false
            return true
        }

        if (isDismissKey(keyCode)) {
            return handleDismissKeyUp(keyCode, event)
        }

        return false
    }

    override fun finish() {
        beginClosing()
        super.finish()
        disableActivityAnimations()
    }

    private fun refreshFilteredCommands() {
        filteredCommands = fuzzyFilterCommands(
            commands = commands,
            query = query,
            limitResults = limitResults,
            typoTolerantRanking = typoTolerantRanking,
            customizations = commandCustomizations
        )
        maybeAutoLaunch()
    }

    private fun maybeAutoLaunch() {
        if (closing || pendingDismissKeyCode != null || hangul.active || directHangul) return
        // While a long press may still change the query, the single match can still change.
        if (pendingLongPresses.values.any { it.awaiting }) return
        // Only typing in the running, focused launcher starts a command by itself.
        if (!autoStartArmed || !resumed || !windowFocused) return
        if (completeResults && autoStartSingle && query.isNotBlank() && filteredCommands.size == 1 && !launchedAutomatically) {
            launchedAutomatically = true
            launchCommand(filteredCommands.first())
        }
    }

    private fun launchTopMatch() {
        // A failed source could have omitted a higher ranked target. Explicit row taps remain available.
        if (!completeResults) return
        filteredCommands.firstOrNull()?.let(::selectCommand)
    }

    internal fun selectCommand(command: CommandTarget) {
        if (closing || !resumed || !windowFocused || pendingDismissKeyCode != null) return
        val current = filteredCommands.firstOrNull {
            it.id == command.id && it.launch == command.launch && it.label == command.label
        } ?: return
        autoStartArmed = false
        finishComposition()
        launchCommand(current)
    }

    private fun launchCommand(command: CommandTarget) {
        if (closing || resultRevision != AppListHelper.revision) return
        if (executeCommand(command)) {
            beginClosing()
            finish()
        } else {
            Log.w(TAG, "Command unavailable")
        }
    }

    private fun handleDismissKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        autoStartArmed = false
        invalidatePendingLongPresses()
        keyboard.reset()
        if (event == null || event.repeatCount == 0) {
            pendingDismissKeyCode = keyCode
        }
        return true
    }

    private fun handleDismissKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        val shouldDismiss = pendingDismissKeyCode == keyCode && event?.isCanceled != true
        pendingDismissKeyCode = null
        if (shouldDismiss) {
            requestAnimatedDismiss()
        }
        return true
    }

    /**
     * Finishes the activity at once. Only a finished activity hands the activity focus back: the
     * window manager keeps the focus with the top focusable activity, whatever its window flags.
     * The editor below and its IME therefore return without waiting for an animation, and
     * without an editor the IME stays hidden.
     *
     * The launcher runs as a task of its own above the editor's app, so closing it is a task
     * switch. Activity transition overrides do not apply to task switches, and no public API sets
     * one, so the launcher plays no exit animation of its own: the system's task transition, which
     * follows the system animation setting, is what remains visible. The animation setting
     * governs the sheet's entry only.
     */
    private fun requestAnimatedDismiss() {
        if (closing) return
        beginClosing()
        finish()
    }

    /** Ends the interactive part of the launcher. No input connection is restored or written to. */
    private fun beginClosing() {
        if (closing) return
        closing = true
        stopRegistry()
        leaveInteraction()
        cancelPendingLongPresses()
        pendingDismissKeyCode = null
        enterHandledOnKeyDown = false
    }


    internal fun debugIsClosing(): Boolean = closing

    internal fun debugIsLoadingCommands(): Boolean = registryLoad?.isActive == true

    internal fun debugSetCommands(commands: List<CommandTarget>) {
        this.commands = commands
        resultRevision = AppListHelper.revision
        completeResults = true
        loadingApps = false
        launchedAutomatically = false
        refreshFilteredCommands()
    }

    private fun isDismissKey(keyCode: Int): Boolean {
        return keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE
    }

    private fun isSymQuickLauncherToggle(keyCode: Int, event: KeyEvent?): Boolean {
        return SettingsManager.isQuickLauncherShortcut(this, keyCode) &&
            event?.isSymPressed == true
    }

    private fun updateCommandCustomization(customization: SettingsManager.QuickLauncherCommandCustomization) {
        SettingsManager.setQuickLauncherCommandCustomization(this, customization)
        reloadCommandCustomizations()
    }

    private fun reloadCommandCustomizations() {
        commandCustomizations = SettingsManager.getQuickLauncherCommandCustomizations(this)
        commandCustomizationRevision += 1
        launchedAutomatically = false
        refreshFilteredCommands()
    }

    private fun registerQuickLauncherPreferencesListener() {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == SettingsManager.KEY_HANGUL_DOUBLE_TAP || key == SettingsManager.KEY_HANGUL_DOUBLE_TAP_INTERVAL) {
                hangul.interruptPair()
            }
            if (key == PREF_COMMAND_SURFACE_SOURCES) {
                reloadCommandsFromRegistry()
            }
        }
        SettingsManager.getPreferences(this).registerOnSharedPreferenceChangeListener(listener)
        quickLauncherPrefsListener = listener
    }

    private fun stopRegistry() {
        changeObserver?.cancel()
        registryLoad?.cancel()
        changeObserver = null
        registryLoad = null
        if (commandSource == null) {
            resultRevision = -1L
            commands = emptyList()
            filteredCommands = emptyList()
        }
    }

    private fun reloadCommandsFromRegistry() {
        if (!resumed || closing || commandSource != null) return
        registryLoad?.cancel()
        val version = AppListHelper.revision
        requestedRevision = version
        resultRevision = -1L
        autoStartArmed = false
        launchedAutomatically = false
        loadingApps = true
        commands = emptyList()
        filteredCommands = emptyList()
        registryLoad = lifecycleScope.launch {
            var complete = true
            val loaded = withContext(Dispatchers.IO) {
                CommandRegistry(this@QuickLauncherActivity).getCommands(
                    CommandSurface.QuickLauncher,
                    active = { isActive && version == AppListHelper.revision },
                    incomplete = { complete = false }
                )
            }
            if (!isActive || closing || !resumed || version != AppListHelper.revision) return@launch
            resultRevision = version
            completeResults = complete
            commands = loaded
            loadingApps = false
            refreshFilteredCommands()
        }
    }

    private fun moveFavorite(commandId: String, direction: Int) {
        val favorites = commandCustomizations.values
            .filter { it.favorite }
            .sortedWith(compareBy<SettingsManager.QuickLauncherCommandCustomization> { it.favoriteOrder }.thenBy { it.commandId })
        val index = favorites.indexOfFirst { it.commandId == commandId }
        val targetIndex = (index + direction).takeIf { index >= 0 && it in favorites.indices } ?: return
        val current = favorites[index]
        val target = favorites[targetIndex]
        val currentOrder = current.favoriteOrder.takeIf { it != Int.MAX_VALUE } ?: index
        val targetOrder = target.favoriteOrder.takeIf { it != Int.MAX_VALUE } ?: targetIndex
        updateCommandCustomization(current.copy(favoriteOrder = targetOrder))
        updateCommandCustomization(target.copy(favoriteOrder = currentOrder))
    }

    private fun resolveTypedText(keyCode: Int, event: KeyEvent?): String? {
        if (keyboardLayout.isNotEmpty()) {
            keyboardLayout[keyCode]
                ?.let { mapping ->
                    // A multi-tap key types its first tap, as the first tap in an editor does; the
                    // launcher does not cycle through the further taps.
                    val mappedText = LayoutMappingRepository.resolveText(
                        mapping,
                        event?.isShiftPressed == true,
                        tapIndex = 0
                    )
                    if (!mappedText.isNullOrEmpty()) {
                        return mappedText
                    }
                }
        }

        val unicode = event?.unicodeChar ?: 0
        if (unicode <= 0) {
            return null
        }
        val char = unicode.toChar()
        return if (char.isISOControl()) null else char.toString()
    }

    private fun disableActivityAnimations() {
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA_TOGGLE_REQUEST = "rocks.pkb.plektra.inputmethod.extra.TOGGLE_QUICK_LAUNCHER"
        private const val TAG = "QuickLauncher"
        private const val PREF_COMMAND_SURFACE_SOURCES = "command_surface_sources"

        fun createToggleIntent(context: Context): Intent {
            return Intent(context, QuickLauncherActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
                putExtra(EXTRA_TOGGLE_REQUEST, true)
            }
        }

        fun createOpenIntent(context: Context): Intent {
            return Intent(context, QuickLauncherActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
        }
    }
}

@Composable
private fun QuickLauncherSheet(
    query: String,
    querySelectionStart: Int = 0,
    querySelectionEnd: Int = 0,
    commands: List<CommandTarget>,
    loadingApps: Boolean,
    limitResults: Boolean,
    widthPercent: Int,
    pillMode: Boolean,
    customizations: Map<String, SettingsManager.QuickLauncherCommandCustomization>,
    customizationRevision: Int,
    highlightFavorites: Boolean,
    favoriteColor: Int,
    iconColors: Boolean,
    showAliasFirst: Boolean,
    staticTopHighlight: Boolean,
    staticTopHighlightColor: Int,
    animationDurationMs: Int,
    onCommandSelected: (CommandTarget) -> Unit,
    onCustomizationChanged: (SettingsManager.QuickLauncherCommandCustomization) -> Unit,
    onCustomizationsReloadRequested: () -> Unit,
    onMoveFavorite: (String, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val maxSheetHeight = LocalConfiguration.current.screenHeightDp.dp * 0.78f
    val visible = remember { MutableTransitionState(false) }
    LaunchedEffect(Unit) {
        visible.targetState = true
    }
    val isCollapsedPill = pillMode && query.isBlank()
    val widthFraction = if (isCollapsedPill) 0.72f else widthPercent.coerceIn(50, 100) / 100f
    val entries = remember(commands, query, customizations, customizationRevision) {
        if (query.isNotBlank()) {
            commands.map { QuickLauncherEntry.Command(it) }
        } else {
            commands
                .groupBy { it.source }
                .flatMap { (source, sourceCommands) ->
                    if (commands.size <= 4) {
                        sourceCommands.map { QuickLauncherEntry.Command(it) }
                    } else {
                        listOf(QuickLauncherEntry.Header(source)) +
                            sourceCommands.map { QuickLauncherEntry.Command(it) }
                    }
                }
        }
    }
    val listState = rememberLazyListState()
    val entryScrollKey = remember(entries) {
        entries.joinToString("|") { entry ->
            when (entry) {
                is QuickLauncherEntry.Header -> "h:${entry.source.displayLabel}"
                is QuickLauncherEntry.Command -> "c:${entry.command.id}"
            }
        }
    }
    LaunchedEffect(query, entryScrollKey) {
        listState.scrollToItem(0)
    }

    AnimatedVisibility(
        visibleState = visible,
        enter = slideInVertically(
            initialOffsetY = { it },
            animationSpec = tween(durationMillis = animationDurationMs)
        ) + fadeIn(animationSpec = tween(durationMillis = (animationDurationMs / 2).coerceAtLeast(0))),
        // Closing finishes the activity at once, see requestAnimatedDismiss().
        exit = ExitTransition.None
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(widthFraction)
                .heightIn(max = maxSheetHeight),
            shape = if (isCollapsedPill) RoundedCornerShape(28.dp) else MaterialTheme.shapes.large,
            color = if (isCollapsedPill) Color.Transparent else MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (isCollapsedPill) 0.dp else 14.dp,
                        vertical = if (isCollapsedPill) 0.dp else 8.dp
                    ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (!isCollapsedPill) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = stringResource(R.string.quick_launcher_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 14.dp,
                                end = if (isCollapsedPill) 14.dp else 4.dp,
                                top = if (isCollapsedPill) 9.dp else 6.dp,
                                bottom = if (isCollapsedPill) 9.dp else 6.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (isCollapsedPill) {
                            Arrangement.Center
                        } else {
                            Arrangement.Start
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                        if (isCollapsedPill) {
                            Text(
                                text = stringResource(R.string.quick_launcher_search_placeholder),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 10.dp)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .padding(start = 10.dp)
                                    .weight(1f)
                            ) {
                                if (query.isBlank()) {
                                    Text(
                                        text = stringResource(R.string.quick_launcher_search_placeholder),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                } else {
                                    val selectionHighlight = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    val start = querySelectionStart.coerceIn(0, query.length)
                                    val end = querySelectionEnd.coerceIn(0, query.length)
                                    val annotated = buildAnnotatedString {
                                        if (end > start) {
                                            append(query.substring(0, start))
                                            withStyle(
                                                SpanStyle(
                                                    background = selectionHighlight,
                                                    color = textColor
                                                )
                                            ) {
                                                append(query.substring(start, end))
                                            }
                                            append(query.substring(end))
                                        } else {
                                            append(query)
                                        }
                                    }
                                    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
                                    Text(
                                        text = annotated,
                                        onTextLayout = { textLayout = it },
                                        modifier = Modifier.drawBehind {
                                            // Only a moved insertion point needs an indicator in this read-only Text.
                                            if (start != end || start == query.length) return@drawBehind
                                            val layout = textLayout ?: return@drawBehind
                                            if (layout.layoutInput.text.text != query) return@drawBehind
                                            val caret = layout.getCursorRect(start)
                                            drawLine(textColor, caret.topLeft, caret.bottomLeft, 1.dp.toPx())
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = textColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IconButton(onClick = onDismiss) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.quick_launcher_close)
                                )
                            }
                        }
                    }
                }

                if (!isCollapsedPill) {
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (!isCollapsedPill && (commands.isEmpty() || loadingApps)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (query.isBlank()) {
                                if (loadingApps) {
                                    stringResource(R.string.quick_launcher_loading_apps)
                                } else if (limitResults) {
                                    stringResource(R.string.quick_launcher_type_to_search)
                                } else {
                                    stringResource(R.string.quick_launcher_no_apps)
                                }
                            } else {
                                stringResource(R.string.quick_launcher_no_results, query)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else if (!isCollapsedPill) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(entries, key = { _, entry ->
                            when (entry) {
                                is QuickLauncherEntry.Header -> "header:${entry.source.displayLabel}"
                                is QuickLauncherEntry.Command -> "${entry.command.id}:$customizationRevision"
                            }
                        }) { index, entry ->
                            when (entry) {
                                is QuickLauncherEntry.Header -> QuickLauncherSectionHeader(entry.source.displayName(LocalContext.current))
                                is QuickLauncherEntry.Command -> QuickLauncherCommandRow(
                                    command = entry.command,
                                    customization = customizations[entry.command.id],
                                    isTopMatch = entries.take(index).none { it is QuickLauncherEntry.Command },
                                    highlightFavorites = highlightFavorites,
                                    favoriteColor = favoriteColor,
                                    iconColors = iconColors,
                                    showAliasFirst = showAliasFirst,
                                    staticTopHighlight = staticTopHighlight,
                                    staticTopHighlightColor = staticTopHighlightColor,
                                    nextFavoriteOrder = nextFavoriteOrder(customizations),
                                    onClick = { onCommandSelected(entry.command) },
                                    onCustomizationChanged = onCustomizationChanged,
                                    onCustomizationsReloadRequested = onCustomizationsReloadRequested,
                                    onMoveFavorite = onMoveFavorite
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private sealed class QuickLauncherEntry {
    data class Header(val source: CommandSourceId) : QuickLauncherEntry()
    data class Command(val command: CommandTarget) : QuickLauncherEntry()
}

@Composable
private fun QuickLauncherSectionHeader(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
    )
}

internal fun selectedCommandSubtitleColor(highlight: Color, sheet: Color): Color {
    // The row tint may be translucent. Compare contrast after blending it onto the sheet.
    val luminance = highlight.compositeOver(sheet).luminance()
    val whiteContrast = 1.05f / (luminance + 0.05f)
    val blackContrast = (luminance + 0.05f) / 0.05f
    return if (whiteContrast >= blackContrast) Color.White else Color.Black
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuickLauncherCommandRow(
    command: CommandTarget,
    customization: SettingsManager.QuickLauncherCommandCustomization?,
    isTopMatch: Boolean,
    highlightFavorites: Boolean,
    favoriteColor: Int,
    iconColors: Boolean,
    showAliasFirst: Boolean,
    staticTopHighlight: Boolean,
    staticTopHighlightColor: Int,
    nextFavoriteOrder: Int,
    onClick: () -> Unit,
    onCustomizationChanged: (SettingsManager.QuickLauncherCommandCustomization) -> Unit,
    onCustomizationsReloadRequested: () -> Unit,
    onMoveFavorite: (String, Int) -> Unit
) {
    val customColor = customization?.color
    val isFavorite = customization?.favorite == true
    var menuExpanded by remember { mutableStateOf(false) }
    val effectiveCustomization = customization ?: SettingsManager.QuickLauncherCommandCustomization(command.id)
    val sheetColor = MaterialTheme.colorScheme.surface
    val rowColor = when {
        isTopMatch && staticTopHighlight -> Color(staticTopHighlightColor)
        customColor != null -> Color(customColor)
        isTopMatch -> commandIconDerivedColor(command, alpha = 0.58f)
        isFavorite || iconColors -> commandIconDerivedColor(command)
        else -> sheetColor
    }
    Box {
        Surface(
            color = rowColor,
            contentColor = if (isTopMatch) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            shape = MaterialTheme.shapes.medium,
            border = if (highlightFavorites && isFavorite) {
                val borderColor = if (favoriteColor == SettingsManager.QUICK_LAUNCHER_DYNAMIC_FAVORITE_COLOR) {
                    commandIconDerivedColor(command, alpha = 0.95f)
                } else {
                    Color(favoriteColor).copy(alpha = 0.95f)
                }
                BorderStroke(2.dp, borderColor)
            } else {
                null
            },
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuExpanded = true }
                )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CommandRowIcon(command)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp)
                ) {
                    Text(
                        text = commandDisplayLabel(command.displayTitle(LocalContext.current), customization, showAliasFirst),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isTopMatch) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.basicMarquee()
                    )
                    Text(
                        text = command.displaySubtitle(LocalContext.current),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isTopMatch) {
                            selectedCommandSubtitleColor(rowColor, sheetColor)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.basicMarquee()
                    )
                }
                if (isTopMatch) {
                    Text(
                        text = stringResource(R.string.quick_launcher_enter_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
        QuickLauncherEntryContextMenu(
            modifier = Modifier.align(Alignment.TopEnd),
            expanded = menuExpanded,
            command = command,
            customization = effectiveCustomization,
            nextFavoriteOrder = nextFavoriteOrder,
            onDismiss = {
                menuExpanded = false
                onCustomizationsReloadRequested()
            },
            onCustomizationChanged = {
                menuExpanded = false
                onCustomizationChanged(it)
            },
            onMoveFavorite = {
                menuExpanded = false
                onMoveFavorite(command.id, it)
            }
        )
    }
}

@Composable
private fun QuickLauncherEntryContextMenu(
    modifier: Modifier = Modifier,
    expanded: Boolean,
    command: CommandTarget,
    customization: SettingsManager.QuickLauncherCommandCustomization,
    nextFavoriteOrder: Int,
    onDismiss: () -> Unit,
    onCustomizationChanged: (SettingsManager.QuickLauncherCommandCustomization) -> Unit,
    onMoveFavorite: (Int) -> Unit
) {
    var aliasText by remember(customization.commandId, customization.customSearch, expanded) {
        mutableStateOf(customization.customSearch)
    }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 260.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = command.displayTitle(LocalContext.current),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                modifier = Modifier.basicMarquee()
            )
            OutlinedTextField(
                value = aliasText,
                onValueChange = { aliasText = it },
                singleLine = true,
                label = { Text(stringResource(R.string.quick_launcher_search_alias)) },
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = {
                        aliasText = ""
                        onCustomizationChanged(customization.copy(customSearch = ""))
                    }
                ) {
                    Text(stringResource(R.string.clear))
                }
                TextButton(
                    onClick = {
                        onCustomizationChanged(customization.copy(customSearch = aliasText))
                    }
                ) {
                    Text(stringResource(R.string.save))
                }
            }
        }
        DropdownMenuItem(
            text = { Text(if (customization.favorite) stringResource(R.string.quick_launcher_unfavorite) else stringResource(R.string.quick_launcher_favorite)) },
            leadingIcon = {
                Icon(
                    imageVector = if (customization.favorite) Icons.Filled.StarBorder else Icons.Filled.Star,
                    contentDescription = null
                )
            },
            onClick = {
                onCustomizationChanged(
                    customization.copy(
                        favorite = !customization.favorite,
                        favoriteOrder = if (customization.favorite) {
                            Int.MAX_VALUE
                        } else {
                            nextFavoriteOrder
                        }
                    )
                )
            }
        )
        if (customization.favorite) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.sym_move_up)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowUp,
                        contentDescription = null
                    )
                },
                onClick = { onMoveFavorite(-1) }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.sym_move_down)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = null
                    )
                },
                onClick = { onMoveFavorite(1) }
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.quick_launcher_hide)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.VisibilityOff,
                    contentDescription = null
                )
            },
            onClick = {
                onCustomizationChanged(customization.copy(hidden = true))
            }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.quick_launcher_dynamic_entry_color)) },
            onClick = {
                onCustomizationChanged(customization.copy(color = null))
            }
        )
        Text(
            text = stringResource(R.string.quick_launcher_choose_color),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        quickLauncherContextSwatches().forEach { swatch ->
            DropdownMenuItem(
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            modifier = Modifier.size(22.dp),
                            shape = MaterialTheme.shapes.extraSmall,
                            color = Color(swatch)
                        ) {}
                        Text("#${swatch.toUInt().toString(16).uppercase().takeLast(6)}")
                    }
                },
                onClick = {
                    onCustomizationChanged(customization.copy(color = swatch))
                }
            )
        }
    }
}

private fun nextFavoriteOrder(
    customizations: Map<String, SettingsManager.QuickLauncherCommandCustomization>
): Int {
    return customizations.values
        .filter { it.favorite }
        .map { it.favoriteOrder }
        .filter { it != Int.MAX_VALUE }
        .maxOrNull()
        ?.plus(1)
        ?: 0
}

private fun quickLauncherContextSwatches(): List<Int> {
    return listOf(
        0x7A4285F4,
        0x7A34A853,
        0x7AFABB05,
        0x7AEA4335,
        0x7AA142F4,
        0x7A00ACC1,
        0x7AFF7043,
        0x7A888888
    )
}

private fun fuzzyFilterCommands(
    commands: List<CommandTarget>,
    query: String,
    limitResults: Boolean,
    typoTolerantRanking: Boolean,
    customizations: Map<String, SettingsManager.QuickLauncherCommandCustomization>
): List<CommandTarget> {
    val visibleCommands = commands.filter { command ->
        customizations[command.id]?.hidden != true
    }
    val normalizedQuery = normalizeForQuickLauncher(query)
    if (normalizedQuery.isBlank()) {
        val favorites = visibleCommands
            .filter { customizations[it.id]?.favorite == true }
            .sortedWith(compareBy<CommandTarget> { customizations[it.id]?.favoriteOrder ?: Int.MAX_VALUE }.thenBy { it.label.lowercase() })
        return if (limitResults) {
            favorites
        } else {
            favorites + visibleCommands
                .filter { customizations[it.id]?.favorite != true }
                .sortedBy { it.label.lowercase() }
        }
    }

    val matches = visibleCommands
        .mapNotNull { command ->
            val score = fuzzyScore(
                command = command,
                normalizedQuery = normalizedQuery,
                typoTolerantRanking = typoTolerantRanking,
                customization = customizations[command.id]
            ) ?: return@mapNotNull null
            command to score
        }
        .sortedWith(compareBy<Pair<CommandTarget, Int>> { it.second }.thenBy { it.first.label.lowercase() })
        .map { it.first }
    return if (limitResults) matches.take(3) else matches
}

private fun fuzzyScore(
    command: CommandTarget,
    normalizedQuery: String,
    typoTolerantRanking: Boolean,
    customization: SettingsManager.QuickLauncherCommandCustomization?
): Int? {
    val customSearch = normalizeForQuickLauncher(customization?.customSearch.orEmpty())
    val customScore = if (customSearch.isNotBlank()) {
        customSearchScore(customSearch, normalizedQuery)
    } else {
        null
    }
    val name = normalizeForQuickLauncher(command.label)
    val subtitle = normalizeForQuickLauncher(command.subtitle.orEmpty())
    val tokens = normalizeForQuickLauncher(command.searchTokens.joinToString(" "))
    val baseScore = when {
        name == normalizedQuery -> 0
        name.startsWith(normalizedQuery) -> 10 + name.length
        name.split(' ').any { it.startsWith(normalizedQuery) } -> 40 + name.length
        subtitle.contains(normalizedQuery) -> 200 + subtitle.indexOf(normalizedQuery)
        tokens.contains(normalizedQuery) -> 220 + tokens.indexOf(normalizedQuery)
        else -> null
    }

    val fuzzyNameScore = subsequenceScore(name, normalizedQuery)
    val typoScore = if (typoTolerantRanking) typoTolerantScore(name, normalizedQuery) else null
    val fuzzySubtitleScore = subsequenceScore(subtitle, normalizedQuery)?.plus(240)
    val normalScore = listOfNotNull(baseScore, fuzzyNameScore, typoScore, fuzzySubtitleScore).minOrNull()
    return when {
        customScore != null -> customScore
        normalScore != null && customization?.favorite == true -> (normalScore - 25).coerceAtLeast(0)
        else -> normalScore
    }
}

private fun customSearchScore(customSearch: String, query: String): Int? {
    return when {
        customSearch == query -> 0
        customSearch.startsWith(query) -> 2 + customSearch.length
        customSearch.split(' ').any { it.startsWith(query) } -> 12 + customSearch.length
        customSearch.contains(query) -> 30 + customSearch.indexOf(query)
        else -> subsequenceScore(customSearch, query)?.plus(50)
    }
}

@Composable
private fun CommandRowIcon(command: CommandTarget) {
    val drawable = (command.icon as? CommandIcon.DrawableIcon)?.drawable
    if (drawable != null) {
        // The monochrome keyboard-mode vector follows the same Surface as its title.
        val tint = if (command.id == PlektraCommandSource.COMMAND_TOGGLE_SOFTWARE_KEYBOARD_MODE) {
            ColorStateList.valueOf(LocalContentColor.current.toArgb())
        } else null
        AndroidView(
            factory = { context ->
                ImageView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
            },
            update = { imageView ->
                imageView.imageTintList = tint
                imageView.setImageDrawable(drawable.constantState?.newDrawable() ?: drawable)
            },
            modifier = Modifier.size(40.dp)
        )
    } else {
        Icon(
            imageVector = commandMaterialIcon(command),
            contentDescription = null,
            modifier = Modifier.size(32.dp),
            tint = MaterialTheme.colorScheme.primary
        )
    }
}

private fun commandDisplayLabel(
    title: String,
    customization: SettingsManager.QuickLauncherCommandCustomization?,
    showAliasFirst: Boolean
): String {
    val alias = customization?.customSearch?.trim().orEmpty()
    return if (showAliasFirst && alias.isNotBlank()) {
        "$alias | $title"
    } else {
        title
    }
}

private fun commandIconDerivedColor(command: CommandTarget, alpha: Float = 0.28f): Color {
    val drawable = (command.icon as? CommandIcon.DrawableIcon)?.drawable
    val dominant = drawable?.dominantIconColor()
    if (dominant != null) {
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(dominant, hsv)
        val saturation = hsv[1].coerceAtLeast(0.34f).coerceAtMost(0.72f)
        val value = hsv[2].coerceAtLeast(0.58f).coerceAtMost(0.92f)
        return Color.hsv(hsv[0], saturation, value, alpha = alpha)
    }

    val fallbackHue = when (command.source) {
        CommandSourceId.Apps -> 214f
        CommandSourceId.Plektra -> 145f
        CommandSourceId.AppActions -> 282f
        CommandSourceId.DeviceControl -> 28f
        CommandSourceId.NavActions -> 190f
    }
    return Color.hsv(fallbackHue, 0.28f, 0.92f, alpha = alpha)
}

private fun Drawable.dominantIconColor(): Int? {
    val bitmap = toSmallBitmap() ?: return null
    var redTotal = 0L
    var greenTotal = 0L
    var blueTotal = 0L
    var weightTotal = 0L
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    pixels.forEach { pixel ->
        val alpha = AndroidColor.alpha(pixel)
        if (alpha < 48) return@forEach
        val red = AndroidColor.red(pixel)
        val green = AndroidColor.green(pixel)
        val blue = AndroidColor.blue(pixel)
        val max = maxOf(red, green, blue)
        val min = minOf(red, green, blue)
        val saturationWeight = (max - min).coerceAtLeast(18)
        val weight = alpha * saturationWeight
        redTotal += red.toLong() * weight
        greenTotal += green.toLong() * weight
        blueTotal += blue.toLong() * weight
        weightTotal += weight
    }
    if (weightTotal <= 0L) return null
    return AndroidColor.rgb(
        (redTotal / weightTotal).toInt().coerceIn(0, 255),
        (greenTotal / weightTotal).toInt().coerceIn(0, 255),
        (blueTotal / weightTotal).toInt().coerceIn(0, 255)
    )
}

private fun Drawable.toSmallBitmap(): Bitmap? {
    if (this is BitmapDrawable && bitmap != null) {
        return Bitmap.createScaledBitmap(bitmap, 32, 32, true)
    }
    val width = intrinsicWidth.takeIf { it > 0 } ?: 32
    val height = intrinsicHeight.takeIf { it > 0 } ?: 32
    return try {
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val oldBounds = copyBounds()
        setBounds(0, 0, 32, 32)
        draw(canvas)
        setBounds(oldBounds)
        bitmap
    } catch (error: Exception) {
        Log.w("QuickLauncher", "Icon color unavailable")
        null
    }
}

private fun subsequenceScore(candidate: String, query: String): Int? {
    var lastIndex = -1
    var score = 80
    for (char in query) {
        val nextIndex = candidate.indexOf(char, startIndex = lastIndex + 1)
        if (nextIndex == -1) return null
        score += (nextIndex - lastIndex - 1)
        lastIndex = nextIndex
    }
    return score + candidate.length
}

private fun typoTolerantScore(name: String, query: String): Int? {
    val maxDistance = when (query.length) {
        0, 1, 2 -> return null
        in 3..5 -> 1
        else -> 2
    }
    val candidates = name.split(' ')
        .filter { it.isNotBlank() } +
        listOf(name.filterNot { it.isWhitespace() })

    return candidates
        .flatMap { candidate -> typoCandidateWindows(candidate, query, maxDistance) }
        .mapNotNull { window ->
            val distance = boundedDamerauLevenshtein(window, query, maxDistance) ?: return@mapNotNull null
            180 + distance * 25 + kotlin.math.abs(window.length - query.length)
        }
        .minOrNull()
}

private fun typoCandidateWindows(candidate: String, query: String, maxDistance: Int): List<String> {
    if (candidate.isBlank()) return emptyList()
    val windows = linkedSetOf<String>()
    val minLength = (query.length - maxDistance).coerceAtLeast(1)
    val maxLength = (query.length + maxDistance).coerceAtMost(candidate.length)
    for (length in minLength..maxLength) {
        windows.add(candidate.take(length))
    }
    if (candidate.length <= query.length + maxDistance) {
        windows.add(candidate)
    }
    return windows.toList()
}

private fun boundedDamerauLevenshtein(source: String, target: String, maxDistance: Int): Int? {
    if (kotlin.math.abs(source.length - target.length) > maxDistance) {
        return null
    }

    val matrix = Array(source.length + 1) { IntArray(target.length + 1) }
    for (i in 0..source.length) matrix[i][0] = i
    for (j in 0..target.length) matrix[0][j] = j

    for (i in 1..source.length) {
        var rowMin = Int.MAX_VALUE
        for (j in 1..target.length) {
            val substitutionCost = if (source[i - 1] == target[j - 1]) 0 else 1
            var value = minOf(
                matrix[i - 1][j] + 1,
                matrix[i][j - 1] + 1,
                matrix[i - 1][j - 1] + substitutionCost
            )
            if (
                i > 1 &&
                j > 1 &&
                source[i - 1] == target[j - 2] &&
                source[i - 2] == target[j - 1]
            ) {
                value = minOf(value, matrix[i - 2][j - 2] + 1)
            }
            matrix[i][j] = value
            rowMin = minOf(rowMin, value)
        }
        if (rowMin > maxDistance) return null
    }

    return matrix[source.length][target.length].takeIf { it <= maxDistance }
}

private fun normalizeForQuickLauncher(value: String): String {
    return value.lowercase().trim()
}
