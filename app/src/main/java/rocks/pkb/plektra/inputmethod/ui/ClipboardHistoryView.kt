package rocks.pkb.plektra.inputmethod.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.Rect
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputConnection
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import rocks.pkb.plektra.R
import rocks.pkb.plektra.clipboard.ClipboardHistoryEntry
import rocks.pkb.plektra.clipboard.ClipboardHistoryManager
import rocks.pkb.plektra.inputmethod.imeStrings

/**
 * Lightweight clipboard history UI that runs inside the SYM layout page.
 * Header + RecyclerView so we keep the fixed height + scrollable behavior.
 */
class ClipboardHistoryView(
    context: Context,
    private val clipboardHistoryManager: ClipboardHistoryManager,
    private val onCloseRequested: (() -> Unit)? = null
) : FrameLayout(context) {

    private val noticeText = TextView(context)
    private val consent = android.widget.ScrollView(context)
    private val consentLabels = mutableMapOf<android.widget.Button, Int>()
    private val adapter = ClipboardHistoryAdapter()
    private val recyclerView: RecyclerView
    private val emptyStateView: TextView
    private var emptyMessage = R.string.clipboard_empty_state
    private val clearButton: TextView
    private val titleText: TextView
    private val partialText = TextView(context)
    private var closeButton: ImageView? = null
    private var activeContextMenu: PopupMenu? = null
    private var currentInputConnection: InputConnection? = null
    private var pendingPinChange: Pair<Long, Boolean>? = null
    private val historyChangeListener: () -> Unit = { if (isAttachedToWindow) refresh() }
    private val accessStateListener: (Boolean) -> Unit = {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            refresh()
        } else {
            post { refresh() }
        }
    }
    var themeOverride: KeyboardThemeColors? = null
        set(value) {
            if (field == value) {
                return
            }
            field = value
            applyTheme()
        }

        init {
        // Only the close control and consent overlay float above the column.
        setBackgroundColor(Color.TRANSPARENT)
        
        // Fixed height for the entire view - anchored to bottom above LEDs
        val fixedHeight = dpToPx(177f)
        setPadding(0, 0, 0, 0)

        val smallPadding = dpToPx(8f)

        // Measure the list against the current header and notice on every layout.
        // Either can grow after a delayed publication or a language change.
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            // Minimal padding
            setPadding(smallPadding, dpToPx(8f), smallPadding, dpToPx(4f))
            isClickable = false
            isFocusable = false
            isFocusableInTouchMode = false
        }

        titleText = TextView(context).apply {
            text = context.imeStrings.getString(R.string.clipboard_history_title)
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        }

        clearButton = TextView(context).apply {
            text = context.imeStrings.getString(R.string.clipboard_clear_all)
            textSize = 12f
            isClickable = true
            isFocusable = true
            val padding = dpToPx(8f)
            setPadding(padding, padding / 2, padding, padding / 2)
            setOnClickListener {
                clipboardHistoryManager.clearHistory()
                refresh()
            }
        }

        header.addView(titleText)
        header.addView(clearButton)
        column.addView(header)
        partialText.textSize = 12f
        partialText.setPadding(smallPadding, 0, smallPadding, dpToPx(4f))
        column.addView(partialText, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        val scrollContainer = FrameLayout(context)

        emptyStateView = TextView(context).apply {
            text = context.imeStrings.getString(R.string.clipboard_empty_state)
            textSize = 14f
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        recyclerView = RecyclerView(context).apply {
            layoutManager = GridLayoutManager(context, 3, RecyclerView.VERTICAL, false)
            adapter = this@ClipboardHistoryView.adapter
            clipToPadding = false  // Important: allows scrolling into padding area
            overScrollMode = View.OVER_SCROLL_ALWAYS
            setHasFixedSize(false)
            // Keep only the clearance needed by the overlaid close control.
            setPadding(smallPadding, smallPadding, smallPadding, dpToPx(32f) + smallPadding)
            isNestedScrollingEnabled = true
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // Spacing between items (no outer left/right padding)
        val spanCount = 3
        val spacingPx = dpToPx(4f)
        recyclerView.addItemDecoration(object : RecyclerView.ItemDecoration() {
            override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
                val pos = parent.getChildAdapterPosition(view)
                if (pos == RecyclerView.NO_POSITION) return

                val column = pos % spanCount

                // Inner spacing only, no outer edge padding
                outRect.left = if (column == 0) 0 else spacingPx / 2
                outRect.right = if (column == spanCount - 1) 0 else spacingPx / 2
                outRect.top = spacingPx / 2
                outRect.bottom = spacingPx / 2
                
                // No special handling for last row - padding is handled by RecyclerView padding
            }
        })

        scrollContainer.addView(emptyStateView)
        scrollContainer.addView(recyclerView)
        column.addView(scrollContainer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(createCloseButton())

        // Set fixed height for the entire view to anchor it above LEDs
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            fixedHeight
        )

        val choices = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(smallPadding, smallPadding, smallPadding, smallPadding)
            addView(noticeText)
            fun choice(label: Int, enable: Boolean) {
                addView(android.widget.Button(context).apply {
                    consentLabels[this] = label
                    text = context.imeStrings.getString(label)
                    setOnClickListener {
                        if (!clipboardHistoryManager.isHistoryAccessible() || rocks.pkb.plektra.Privacy.restoring) return@setOnClickListener
                        clipboardHistoryManager.chooseHistory(enable)
                        refresh()
                    }
                })
            }
            choice(R.string.history_enable, true)
            choice(R.string.history_skip, false)
        }
        consent.addView(choices)
        consent.setBackgroundColor(android.graphics.Color.rgb(245, 245, 245))
        noticeText.setTextColor(android.graphics.Color.BLACK)
        addView(consent, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        applyTheme()
        refresh()
    }

    private var boundEditor: rocks.pkb.plektra.EditorSession? = null

    fun setInputConnection(connection: InputConnection?) {
        val editor = rocks.pkb.plektra.EditorSession.active
        if (editor === boundEditor && currentInputConnection === connection) return
        boundEditor = editor
        currentInputConnection = connection
        adapter.notifyDataSetChanged()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        clipboardHistoryManager.addAccessStateListener(accessStateListener)
        clipboardHistoryManager.addHistoryChangeListener(historyChangeListener)
        clipboardHistoryManager.onHistoryOpened()
        refresh()
    }

    override fun onDetachedFromWindow() {
        clipboardHistoryManager.removeAccessStateListener(accessStateListener)
        clipboardHistoryManager.removeHistoryChangeListener(historyChangeListener)
        activeContextMenu?.dismiss()
        activeContextMenu = null
        pendingPinChange = null
        super.onDetachedFromWindow()
    }

    fun useHostCloseControl() {
        closeButton?.visibility = View.GONE
    }

    fun configureSoftwareKeyboardMode(heightPx: Int?) {
        val targetHeight = heightPx?.takeIf { it > 0 } ?: dpToPx(177f)
        updateHeight(targetHeight)
    }

    private fun updateHeight(heightPx: Int) {
        (layoutParams ?: ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, heightPx)).also {
            it.height = heightPx
            layoutParams = it
        }
    }

    internal fun refreshDisplayLanguage() {
        val strings = context.imeStrings
        refresh()
        consentLabels.forEach { (button, label) -> button.text = strings.getString(label) }
        clearButton.text = strings.getString(R.string.clipboard_clear_all)
        closeButton?.contentDescription = strings.getString(R.string.close)
        emptyStateView.text = strings.getString(emptyMessage)
        activeContextMenu?.menu?.let { menu ->
            for (index in 0 until menu.size()) {
                val item = menu.getItem(index)
                item.title = strings.getString(item.itemId)
            }
        }
        // Rebind only the masked placeholders, with the same access check as a normal bind.
        adapter.currentList.forEachIndexed { index, entry ->
            if (entry.isSensitive) adapter.notifyItemChanged(index)
        }
    }

    fun refresh() {
        val state = clipboardHistoryManager.uiState()
        val ask = state.status != ClipboardHistoryManager.Status.LOCKED &&
            clipboardHistoryManager.needsConsent()
        consent.visibility = if (ask) View.VISIBLE else View.GONE
        titleText.visibility = if (ask) View.GONE else View.VISIBLE
        val partial = !ask && state.hasUnreadable && state.entries.isNotEmpty()
        partialText.visibility = if (partial) View.VISIBLE else View.GONE
        if (partial) partialText.text = context.imeStrings.getString(R.string.clipboard_partial_state)
        if (ask) {
            noticeText.text = clipboardHistoryManager.notice()
            recyclerView.visibility = View.GONE
            clearButton.visibility = View.GONE
            emptyStateView.visibility = View.GONE
            return
        }
        val heading = if (state.status == ClipboardHistoryManager.Status.READY &&
            !clipboardHistoryManager.getClipboardHistoryEnabled()) R.string.history_off else R.string.clipboard_history_title
        titleText.text = context.imeStrings.getString(heading)
        if (state.status != ClipboardHistoryManager.Status.READY) {
            activeContextMenu?.dismiss()
            activeContextMenu = null
            adapter.submitList(emptyList())
            recyclerView.visibility = View.GONE
            recyclerView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            clearButton.visibility = View.GONE
            clearButton.isEnabled = false
            emptyMessage = when (state.status) {
                ClipboardHistoryManager.Status.LOADING -> R.string.clipboard_loading_state
                ClipboardHistoryManager.Status.ERROR -> R.string.clipboard_error_state
                else -> R.string.clipboard_locked_state
            }
            emptyStateView.text = context.imeStrings.getString(emptyMessage)
            emptyStateView.visibility = View.VISIBLE
            return
        }

        val entries = state.entries
        recyclerView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        clearButton.visibility = View.VISIBLE
        emptyMessage = if (state.hasUnreadable) R.string.clipboard_partial_state else R.string.clipboard_empty_state
        emptyStateView.text = context.imeStrings.getString(emptyMessage)
        
        // Save current scroll position before updating the list
        val layoutManager = recyclerView.layoutManager as? GridLayoutManager
        val firstVisiblePosition = layoutManager?.findFirstVisibleItemPosition() ?: RecyclerView.NO_POSITION
        val firstVisibleView = layoutManager?.findViewByPosition(firstVisiblePosition)
        val offset = firstVisibleView?.let { 
            it.top - recyclerView.paddingTop 
        } ?: 0
        
        adapter.submitList(entries) {
            // Recalculate item decorations so spacing is correct after insertions
            recyclerView.invalidateItemDecorations()
            val requestedPin = pendingPinChange
            val pinApplied = requestedPin != null && entries.any {
                it.id == requestedPin.first && it.isPinned == requestedPin.second
            }
            if (requestedPin != null && (pinApplied || entries.none { it.id == requestedPin.first && !it.isSensitive })) {
                pendingPinChange = null
            }
            if (pinApplied) {
                recyclerView.post {
                    recyclerView.scrollToPosition(0)
                }
            } else if (firstVisiblePosition != RecyclerView.NO_POSITION && firstVisiblePosition < entries.size) {
                // Restore scroll position after list update to prevent unwanted scrolling
                recyclerView.post {
                    layoutManager?.scrollToPositionWithOffset(firstVisiblePosition, offset)
                }
            }
        }
        val hasEntries = entries.isNotEmpty()
        emptyStateView.visibility = if (hasEntries) View.GONE else View.VISIBLE
        recyclerView.visibility = if (hasEntries) View.VISIBLE else View.GONE
        clearButton.isEnabled = hasEntries || state.hasUnreadable
    }

    private fun createCloseButton(): View {
        val width = dpToPx(36f)
        val height = dpToPx(32f)
        val padding = dpToPx(4f)
        return ImageView(context).apply {
            setImageResource(R.drawable.ic_close_24)
            contentDescription = context.imeStrings.getString(R.string.close)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(padding, padding, padding, padding)
            isClickable = true
            isFocusable = true
            layoutParams = FrameLayout.LayoutParams(width, height).apply {
                gravity = Gravity.BOTTOM or Gravity.END
            }
            setOnClickListener {
                onCloseRequested?.invoke()
            }
            closeButton = this
            applyCloseButtonTheme(this)
        }
    }

    private fun createCloseButtonBackground(): GradientDrawable {
        val theme = themeOverride
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(theme?.statusBarButton ?: Color.argb(95, 220, 38, 38))
            if (theme != null) {
                setStroke(dpToPx(1f), theme.divider)
            }
            cornerRadius = dpToPx(6f).toFloat()
        }
    }

    private fun showClipboardContextMenu(view: View, entry: ClipboardHistoryEntry) {
        if (clipboardHistoryManager.getHistoryEntryContent(entry.id) != entry) return
        val editor = boundEditor
        activeContextMenu?.dismiss()
        val menu = PopupMenu(context, view)
        activeContextMenu = menu
        fun addAction(id: Int) {
            menu.menu.add(0, id, 0, context.imeStrings.getString(id))
        }
        if (!entry.isSensitive) addAction(if (entry.isPinned) R.string.clipboard_unpin else R.string.clipboard_pin)
        addAction(R.string.clipboard_delete)

        menu.setOnMenuItemClickListener { item ->
            if (editor !== rocks.pkb.plektra.EditorSession.active ||
                clipboardHistoryManager.getHistoryEntryContent(entry.id) != entry) {
                activeContextMenu = null
                return@setOnMenuItemClickListener true
            }
            when (item.itemId) {
                R.string.clipboard_pin, R.string.clipboard_unpin -> {
                    // The list refreshes when the change has been stored.
                    pendingPinChange = entry.id to !entry.isPinned
                    clipboardHistoryManager.toggleClipPinned(entry.id)
                    true
                }
                R.string.clipboard_delete -> {
                    clipboardHistoryManager.removeEntry(entry.id, force = true)
                    true
                }
                else -> false
            }
        }
        menu.setOnDismissListener { activeContextMenu = null }
        menu.show()
    }

    private fun onEntryClicked(entry: ClipboardHistoryEntry) {
        if (boundEditor !== rocks.pkb.plektra.EditorSession.active) return
        if (clipboardHistoryManager.getHistoryEntryContent(entry.id) == entry) {
            clipboardHistoryManager.pasteEntry(entry.id, currentInputConnection)
        }
    }

    private fun createRoundedBackground(isPinned: Boolean = false): GradientDrawable {
        val theme = themeOverride
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            val color = if (theme != null) {
                if (isPinned) colorWithAlpha(theme.accent, 95) else theme.suggestion
            } else if (isPinned) {
                Color.argb(60, 7, 7, 212)
            } else {
                Color.argb(40, 255, 255, 255)
            }
            setColor(color)
            if (theme != null) {
                setStroke(dpToPx(1f), theme.divider)
            }
            cornerRadius = dpToPx(6f).toFloat()
        }
    }

    private fun applyTheme() {
        val theme = themeOverride
        val image = theme?.textures?.get("background")
        val background = if (image != null) Color.TRANSPARENT else theme?.background ?: Color.TRANSPARENT
        rocks.pkb.plektra.ThemeTextureBackground.set(this, theme?.background ?: Color.TRANSPARENT, image)
        recyclerView.setBackgroundColor(background)
        titleText.setTextColor(colorWithAlpha(theme?.textAndIcons ?: Color.WHITE, 180))
        partialText.setTextColor(theme?.textAndIcons ?: Color.WHITE)
        clearButton.setTextColor(theme?.accent ?: Color.parseColor("#FF6B6B"))
        emptyStateView.setTextColor(colorWithAlpha(theme?.textAndIcons ?: Color.WHITE, 128))
        closeButton?.let { applyCloseButtonTheme(it) }
        adapter.notifyDataSetChanged()
    }

    private fun applyCloseButtonTheme(button: ImageView) {
        val theme = themeOverride
        button.setColorFilter(theme?.textAndIcons ?: Color.WHITE)
        button.background = createCloseButtonBackground()
    }

    private fun colorWithAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun dpToPx(dp: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            context.resources.displayMetrics
        ).toInt()
    }

    private inner class ClipboardHistoryViewHolder(
        itemView: View,
        val textView: TextView
    ) : RecyclerView.ViewHolder(itemView)

    private inner class ClipboardHistoryAdapter :
        ListAdapter<ClipboardHistoryEntry, ClipboardHistoryViewHolder>(DiffCallback) {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ClipboardHistoryViewHolder {
            val container = FrameLayout(context).apply {
                // Default background, will be updated in onBindViewHolder based on isPinned
                background = createRoundedBackground(false)
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                // Keep the original touch target and let two scaled lines grow the grid row.
                minimumHeight = dpToPx(64f)
                val padding = dpToPx(12f)
                setPadding(padding, padding, padding, padding)
                isClickable = true
                isFocusable = true
                isLongClickable = true
            }

            val textView = TextView(context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                textSize = 14f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(themeOverride?.textAndIcons ?: Color.WHITE)
            }

            container.addView(textView)

            return ClipboardHistoryViewHolder(container, textView)
        }

        override fun onBindViewHolder(holder: ClipboardHistoryViewHolder, position: Int) {
            val entry = getItem(position)
            if (clipboardHistoryManager.getHistoryEntryContent(entry.id) != entry) {
                holder.textView.text = ""
                holder.itemView.contentDescription = null
                holder.itemView.isClickable = false
                holder.itemView.isLongClickable = false
                holder.itemView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                holder.itemView.setOnClickListener(null)
                holder.itemView.setOnLongClickListener(null)
                return
            }
            val preview = entry.preview(context.imeStrings.getString(R.string.clipboard_sensitive_preview))
            holder.textView.text = preview
            holder.itemView.contentDescription = preview
            holder.itemView.isClickable = true
            holder.itemView.isLongClickable = true
            holder.itemView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            
            // Update background color based on pinned status
            holder.itemView.background = createRoundedBackground(entry.isPinned)

            val bound = boundEditor
            val target = currentInputConnection
            holder.itemView.setOnClickListener {
                if (bound === boundEditor && target === currentInputConnection) onEntryClicked(entry)
            }

            holder.itemView.setOnLongClickListener { view ->
                showClipboardContextMenu(view, entry)
                true
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<ClipboardHistoryEntry>() {
        override fun areItemsTheSame(oldItem: ClipboardHistoryEntry, newItem: ClipboardHistoryEntry): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: ClipboardHistoryEntry, newItem: ClipboardHistoryEntry): Boolean {
            return oldItem.timeStamp == newItem.timeStamp &&
                oldItem.isPinned == newItem.isPinned &&
                oldItem.text == newItem.text && oldItem.isSensitive == newItem.isSensitive
        }
    }
}
