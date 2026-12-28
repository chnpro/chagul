package rocks.pkb.plektra

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Insets
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.View
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.view.descendants
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import rocks.pkb.plektra.ui.theme.AppAppearancePreferences
import rocks.pkb.plektra.ui.theme.AppDarkSurfaceStyle
import rocks.pkb.plektra.ui.theme.AppThemeMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w411dp-h2400dp")
class SuggestionSettingsLayoutTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        SettingsManager.getPreferences(context).edit().clear().commit()
    }

    @Test
    fun startWordsHaveTheirOwnSwitchIndependentOfPersonalization() {
        SettingsManager.setSuggestionsPersonalizationEnabled(context, true)
        SettingsManager.setSuggestionStarterWordsEnabled(context, true)
        SettingsManager.setExperimentalSuggestionsEnabled(context, true)
        compose.setContent { AutoCorrectionCategoryScreen(onBack = {}) }
        val title = context.getString(R.string.auto_correct_starter_words_title)
        compose.onNodeWithText(title).performScrollTo().assertIsOn()
        compose.onNodeWithText(title).performClick()
        compose.waitForIdle()
        assertFalse(SettingsManager.getSuggestionStarterWordsEnabled(context))
        assertTrue(SettingsManager.getSuggestionsPersonalizationEnabled(context))
    }

    @Test
    fun spaceAfterSuggestionsIsASecondEntryForTheSameStoredSetting() {
        SettingsManager.setExperimentalSuggestionsEnabled(context, true)
        val before = SettingsManager.getAutoSpaceAfterSuggestion(context)
        compose.setContent { AutoCorrectionCategoryScreen(onBack = {}) }
        val title = context.getString(R.string.auto_space_after_suggestion_title)
        compose.onNodeWithText(title).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(!before, SettingsManager.getAutoSpaceAfterSuggestion(context))
        // Changed on its home page, the second entry follows.
        SettingsManager.setAutoSpaceAfterSuggestion(context, before)
        compose.waitForIdle()
        if (before) compose.onNodeWithText(title).assertIsOn() else compose.onNodeWithText(title).assertIsOff()
        assertEquals(1, compose.onAllNodesWithText(context.getString(R.string.status_bar_buttons_title)).fetchSemanticsNodes().size)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun autoCorrectionTextIsNeverCutAtLargeFontInGerman() {
        alignComposeFrameClock()
        SettingsManager.setExperimentalSuggestionsEnabled(context, true)
        val german = android.content.res.Configuration(context.resources.configuration).apply {
            setLocale(java.util.Locale.GERMAN)
        }
        val localized = context.createConfigurationContext(german)
        compose.setContent {
            val host = androidx.compose.ui.platform.LocalContext.current
            // Wraps the host activity, which the settings page navigates with.
            val germanHost = androidx.compose.runtime.remember(host) {
                android.view.ContextThemeWrapper(host, 0).apply { applyOverrideConfiguration(german) }
            }
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalContext provides germanHost,
                androidx.compose.ui.platform.LocalConfiguration provides german,
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 1.3f)
            ) { AutoCorrectionCategoryScreen(onBack = {}) }
        }
        assertNoTextOverflow(localized.getString(R.string.experimental_suggestions_title))
    }

    /** Every laid-out text keeps all its lines; [mustAppear] guards against an untranslated run. */
    private fun assertNoTextOverflow(mustAppear: String) {
        compose.onNodeWithText(mustAppear).assertExists()
        val nodes = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
            androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)).fetchSemanticsNodes()
        assertTrue(nodes.isNotEmpty())
        nodes.forEach { node ->
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            node.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            layouts.forEach { layout ->
                // Lines beyond maxLines or a too small height; the width flag misreports under Robolectric.
                val cut = layout.didOverflowHeight || (0 until layout.lineCount).any(layout::isLineEllipsized)
                assertFalse("Cut text: ${layout.layoutInput.text}", cut)
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun layoutAwareCtrlSummaryStaysWithinTwoLines() {
        alignComposeFrameClock()
        SettingsManager.setNavModeEnabled(context, true)
        compose.setContent { NavModeSettingsScreen(onBack = {}) }
        val summary = context.getString(R.string.layout_aware_ctrl_shortcuts_description)
        val node = compose.onNodeWithText(summary).fetchSemanticsNode()
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertTrue(layouts.single().lineCount <= 2)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [33], qualifiers = "de-w411dp-h2400dp")
    fun layoutAwareCtrlSummaryStaysWithinTwoLinesInGerman() = layoutAwareCtrlSummaryStaysWithinTwoLines()

    @Test
    fun navModeGuideOpensFromTheTopBarHelpAction() {
        compose.setContent { NavModeSettingsScreen(onBack = {}) }
        val guide = context.getString(R.string.nav_mode_guide_title)
        assertTrue(compose.onAllNodesWithText(guide).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithContentDescription(guide).performClick()
        compose.onNodeWithText(guide).assertExists()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [33], qualifiers = "w411dp-h1500dp-xhdpi")
    fun renderSettingsScreenshotsWhenRequested() {
        val outputPath = System.getenv("PLEKTRA_SETTINGS_SCREENSHOT_DIR")
        assumeNotNull("Set PLEKTRA_SETTINGS_SCREENSHOT_DIR to render PNG previews", outputPath)
        val outputDir = File(outputPath!!).apply { mkdirs() }

        fun capture(fileName: String, page: SettingsPage, dark: Boolean, fontScale: Float = 1f, localeTag: String? = null) {
            SettingsManager.getPreferences(context).edit().clear().commit()
            SettingsManager.setExperimentalSuggestionsEnabled(context, true)
            SettingsManager.setAppLanguageTag(context, localeTag)
            SettingsManager.setAppAppearancePreferences(
                context,
                AppAppearancePreferences(if (dark) AppThemeMode.DARK else AppThemeMode.LIGHT, AppDarkSurfaceStyle.OLED, dynamicColor = false)
            )
            val config = Configuration(context.resources.configuration).apply { this.fontScale = fontScale }
            @Suppress("DEPRECATION")
            context.resources.updateConfiguration(config, context.resources.displayMetrics)
            val scenario = ActivityScenario.launch<SettingsActivity>(Intent(context, SettingsActivity::class.java).putSettingsPage(page))
            try {
                compose.waitForIdle()
                scenario.onActivity { activity ->
                    val decor = activity.window.decorView
                    val dm = activity.resources.displayMetrics
                    decor.measure(
                        View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
                    )
                    decor.layout(0, 0, dm.widthPixels, dm.heightPixels)
                    val bitmap = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
                    decor.draw(Canvas(bitmap))
                    FileOutputStream(File(outputDir, fileName)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                }
            } finally {
                scenario.close()
            }
        }

        capture("auto-correction-light.png", SettingsPage(SettingsDestination.AutoCorrection), dark = false)
        capture("auto-correction-dark-large-font-de.png", SettingsPage(SettingsDestination.AutoCorrection), dark = true, fontScale = 1.3f, localeTag = "de")
        capture("smart-features-light.png", SettingsPage(SettingsDestination.TextInput), dark = false)
        capture("nav-mode-dark.png", SettingsPage(SettingsDestination.NavMode), dark = true)
    }

    private fun snippetLink(item: String) = Intent(context, SettingsActivity::class.java).apply {
        data = android.net.Uri.parse("${rocks.pkb.plektra.BuildConfig.APPLICATION_ID}://setting/text_expansion.snippets.$item")
    }

    @Test fun manageLinkOpensSnippetList() {
        ActivityScenario.launch<SettingsActivity>(snippetLink("manage")).use {
            compose.onNodeWithContentDescription(context.getString(R.string.snippets_add)).assertIsDisplayed()
        }
    }

    @Test fun manageFromLinkedExpansionRetainsParentPage() {
        ActivityScenario.launch<SettingsActivity>(snippetLink("prefixless")).use { scenario ->
            compose.onNodeWithText(context.getString(R.string.snippets_manage_title)).performScrollTo().performClick()
            lateinit var child: Intent
            scenario.onActivity { child = org.robolectric.Shadows.shadowOf(it).nextStartedActivity }
            ActivityScenario.launch<SettingsActivity>(child).use {
                compose.onNodeWithContentDescription(context.getString(R.string.snippets_add)).assertIsDisplayed()
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w411dp-h460dp-xhdpi")
    fun addSnippetAboveIme() = checkSnippetDialog(false, 1f)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w411dp-h460dp-xhdpi")
    fun editLongSnippetAboveImeAtLargeFont() = checkSnippetDialog(true, 1.5f)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w411dp-h460dp-xhdpi")
    fun addSnippetAboveImeAtLargeFont() = checkSnippetDialog(false, 1.5f)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w411dp-h460dp-xhdpi")
    fun editLongSnippetAboveIme() = checkSnippetDialog(true, 1f)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w411dp-h460dp-xhdpi")
    fun snippetSpacingIsConfigurableWithGlobalExpansionOff() =
        checkSnippetDialog(edit = true, scale = 1.5f, checkSpacing = true)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w574dp-h640dp-300dpi")
    fun addSnippetSaveWithShortcutFocused() = checkSnippetDialog(false, 1f, actionToTap = R.string.snippets_save)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w574dp-h640dp-300dpi")
    fun editSnippetSaveWithReplacementFocused() = checkSnippetDialog(true, 1f, actionToTap = R.string.snippets_save)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w411dp-h460dp-xhdpi")
    fun addSnippetCancelAtLargeFontWithIme() = checkSnippetDialog(false, 1.5f, actionToTap = android.R.string.cancel)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w411dp-h460dp-xhdpi")
    fun editSnippetCancelAtLargeFontWithIme() = checkSnippetDialog(true, 1.5f, actionToTap = android.R.string.cancel)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w574dp-h640dp-300dpi")
    fun addSnippetCancelWithShortcutFocused() = checkSnippetDialog(false, 1f, actionToTap = android.R.string.cancel)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w574dp-h640dp-300dpi")
    fun editSnippetCancelWithReplacementFocused() = checkSnippetDialog(true, 1f, actionToTap = android.R.string.cancel)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w411dp-h460dp-xhdpi")
    fun addSnippetSaveAtLargeFontWithIme() = checkSnippetDialog(false, 1.5f, actionToTap = R.string.snippets_save)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w411dp-h460dp-xhdpi")
    fun editSnippetSaveAtLargeFontWithIme() = checkSnippetDialog(true, 1.5f, actionToTap = R.string.snippets_save)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w574dp-h640dp-300dpi")
    fun addSnippetInOffsetWindow() = checkSnippetDialog(false, 1f, offsetWindow = true)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w574dp-h640dp-300dpi")
    fun editSnippetInOffsetWindow() = checkSnippetDialog(true, 1f, offsetWindow = true)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w574dp-h640dp-300dpi")
    fun addSnippetInOffsetWindowLargeFont() = checkSnippetDialog(false, 1.5f, offsetWindow = true)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w574dp-h640dp-300dpi")
    fun editSnippetInOffsetWindowLargeFont() = checkSnippetDialog(true, 1.5f, offsetWindow = true)

    // Replay a window which starts below the status bar. The display configuration
    // still describes the whole screen. Only the IME overlap reaches this window.
    private fun checkOffsetWindow(
        decor: View,
        root: RootForTest,
        edit: Boolean,
        settle: () -> Unit,
        capture: (Int, String) -> Unit
    ) {
        val width = decor.resources.displayMetrics.widthPixels
        val height = decor.resources.displayMetrics.heightPixels
        val origin = 123
        assertEquals(1200, height)
        fun exact(px: Int) = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY)
        fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
        fun all() = nodes(root.semanticsOwner.unmergedRootSemanticsNode)
        fun fields() = all().filter { it.config.contains(SemanticsActions.SetText) }
        fun label(id: Int) = all().single { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == context.getString(id) } == true
        }
        fun action(id: Int): SemanticsNode {
            var node = label(id)
            while (!node.config.contains(SemanticsActions.OnClick)) node = requireNotNull(node.parent)
            return node
        }
        fun set(index: Int, text: String) {
            assertTrue(fields()[index].config[SemanticsActions.SetText].action!!
                .invoke(androidx.compose.ui.text.AnnotatedString(text)))
            settle()
        }
        fun toggle(id: Int) {
            assertTrue(action(id).config[SemanticsActions.OnClick].action!!.invoke())
            settle()
        }
        val problems = mutableListOf<String>()
        val gap = (8 * root.density.density).toInt()
        fun measure(ime: Int, state: String, resized: Boolean = false): List<Rect> {
            val bottom = height - ime
            val windowBottom = if (resized) bottom else height
            val localIme = windowBottom - bottom
            // Keep the frame imposed by the parent through asynchronous scroll and
            // focus traversals as well as the explicit measure below.
            val content = decor.findViewById<View>(android.R.id.content)
            content.layoutParams = content.layoutParams.apply { this.height = windowBottom - origin }
            decor.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, localIme))
                .setVisible(WindowInsets.Type.ime(), localIme > 0).build())
            (root as View).requestLayout()
            settle()
            // WindowManager is absent in Robolectric. Supply its actual frame size
            // to the DecorView, without changing the device configuration.
            decor.measure(exact(width), exact(windowBottom - origin))
            decor.layout(0, 0, width, windowBottom - origin)
            val title = label(if (edit) R.string.snippets_edit else R.string.snippets_add)
            val card = requireNotNull(title.parent)
            val children = listOf(card, title, action(android.R.string.cancel), action(R.string.snippets_save))
            val bounds = children.map { node ->
                val rect = node.boundsInWindow.translate(0f, origin.toFloat())
                if (rect.width != node.size.width.toFloat() || rect.height != node.size.height.toFloat()) {
                    problems += "$state clipped $rect vs ${node.size}"
                }
                rect
            }
            val outer = bounds.first()
            val info = "edit=$edit scale=${root.density.fontScale} state=$state window=$origin..$windowBottom " +
                "ime=$bottom..$height safe=$origin..$bottom root=${root.height} bounds=$bounds"
            println(info)
            if (root.height != windowBottom - origin || outer.top < origin + gap || outer.bottom > bottom - gap || outer.left < 0 || outer.right > width ||
                bounds.drop(1).any { it.isEmpty || it.top < outer.top || it.bottom > outer.bottom ||
                    it.left < outer.left || it.right > outer.right } ||
                bounds.drop(2).any { it.height < 48 * root.density.density - 1 }) problems += info
            capture(ime, "offset-$state")
            return bounds
        }
        if (!edit) set(0, "fresh")
        set(1, "Short")
        measure(0, "allow-off")
        toggle(R.string.snippets_prefixless_allow)
        measure(0, "on-no-focus")
        assertTrue(fields()[0].config[SemanticsActions.RequestFocus].action!!.invoke())
        settle()
        measure(94, "on-shortcut")
        assertTrue(fields()[1].config[SemanticsActions.RequestFocus].action!!.invoke())
        settle()
        measure(94, "on-replacement")
        toggle(R.string.snippets_add_space)
        label(R.string.snippets_no_space_help)
        measure(94, "off")
        set(1, "Long line\n".repeat(20))
        measure(128, "bar")
        measure(560, "keyboard")
        val scroll = all().first { it.config.contains(SemanticsActions.ScrollBy) }
            .config[SemanticsActions.ScrollBy].action!!
        scroll(0f, -height * 10f)
        settle()
        val top = measure(560, "keyboard-top")
        assertFalse(fields()[0].boundsInWindow.isEmpty)
        scroll(0f, height * 10f)
        settle()
        assertEquals(top, measure(560, "keyboard-bottom"))
        val help = label(R.string.snippets_no_space_help)
        assertEquals(help.size.height.toFloat(), help.boundsInWindow.height, 1f)
        assertEquals(true, fields()[1].config[SemanticsProperties.Focused])
        val resized = measure(560, "resized", resized = true)
        if (resized != top) problems += "IME was accounted for differently in a resized window"
        measure(0, "hidden")
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
        val params = org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.attributes
        assertEquals(android.view.ViewGroup.LayoutParams.MATCH_PARENT, params.height)
        assertEquals(android.view.ViewGroup.LayoutParams.MATCH_PARENT, params.width)
        assertTrue(fields()[0].config[SemanticsActions.RequestFocus].action!!.invoke())
        settle()
        measure(560, "shortcut")
        scroll(0f, height * 10f)
        settle()
        assertTrue(fields()[0].config[SemanticsActions.InsertTextAtCursor].action!!
            .invoke(androidx.compose.ui.text.AnnotatedString("x")))
        settle()
        measure(560, "typing")
        assertTrue(fields()[0].config[SemanticsProperties.Focused])
        assertFalse(label(R.string.snippets_shortcut_label).boundsInWindow.isEmpty)
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    private fun checkSnippetDialog(
        edit: Boolean, scale: Float, checkSpacing: Boolean = false, actionToTap: Int? = null,
        offsetWindow: Boolean = false
    ) {
        val config = Configuration(context.resources.configuration).apply { fontScale = scale }
        @Suppress("DEPRECATION")
        context.resources.updateConfiguration(config, context.resources.displayMetrics)
        SettingsManager.saveSnippets(context, mapOf("addr" to "Line\n".repeat(16)))
        if (checkSpacing) {
            assertFalse(SettingsManager.getPrefixlessEnabled(context))
            assertTrue(SettingsManager.editSnippet(context, SettingsManager.getSnippets(context),
                "addr", "addr", "Line\n".repeat(16), allow = true))
        }
        val intent = Intent(context, SettingsActivity::class.java)
            .putSettingsPage(SettingsPage(SettingsDestination.TextInput))
            .putExtra("settings.child.text", "expansion")
            .putExtra("settings.child.snippets", "manage")
        ActivityScenario.launch<SettingsActivity>(intent).use {
            val trigger = if (edit) compose.onNodeWithText("addr")
                else compose.onNodeWithContentDescription(context.getString(R.string.snippets_add))
            compose.mainClock.autoAdvance = false
            trigger.performClick()
            fun settle() {
                repeat(22) {
                    compose.mainClock.advanceTimeByFrame()
                    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                }
            }
            settle()
            val decor = requireNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog().window).decorView
            // A focused dialog can keep Espresso busy. Advance frames explicitly and
            // inspect this window's nodes, independent of the activity behind it.
            val root = (decor as android.view.ViewGroup).descendants.filterIsInstance<RootForTest>().single()
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            fun all() = nodes(root.semanticsOwner.unmergedRootSemanticsNode)
            fun label(id: Int) = all().single { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == context.getString(id) } == true
            }
            if (!edit) {
                val shortcut = all().first { it.config.contains(SemanticsActions.SetText) }
                shortcut.config[SemanticsActions.SetText].action!!.invoke(androidx.compose.ui.text.AnnotatedString("ADDR"))
                settle()
                label(R.string.snippets_duplicate)
            }
            assertEquals(scale, root.density.fontScale)
            fun clickLabel(id: Int) {
                var node = label(id)
                while (!node.config.contains(SemanticsActions.OnClick)) node = requireNotNull(node.parent)
                assertTrue(node.config[SemanticsActions.OnClick].action!!.invoke())
                settle()
            }
            if (checkSpacing) {
                clickLabel(R.string.snippets_add_space)
                label(R.string.snippets_no_space_help)
                // Hiding and showing the dependent row must retain its unsaved choice.
                clickLabel(R.string.snippets_prefixless_allow)
                assertFalse(all().any { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any {
                        it.text == context.getString(R.string.snippets_add_space)
                    } == true
                })
                clickLabel(R.string.snippets_prefixless_allow)
                label(R.string.snippets_no_space_help)
            }
            fun capture(height: Int, position: String) {
                if (checkSpacing) return
                System.getenv("PLEKTRA_SNIPPET_SCREENSHOT_DIR")?.let { path ->
                    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
                    decor.draw(Canvas(bitmap))
                    File(path, "edit-$edit-$scale-$height-$position.png").outputStream().use {
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                    bitmap.recycle()
                }
            }
            if (offsetWindow) {
                checkOffsetWindow(decor, root, edit, ::settle, ::capture)
                compose.mainClock.autoAdvance = true
                return@use
            }
            if (actionToTap != null) {
                fun fields() = all().filter { it.config.contains(SemanticsActions.SetText) }
                fun action(id: Int): SemanticsNode {
                    var node = label(id)
                    while (!node.config.contains(SemanticsActions.OnClick)) node = requireNotNull(node.parent)
                    return node
                }
                val title = if (edit) R.string.snippets_edit else R.string.snippets_add
                val save = R.string.snippets_save
                val cancel = android.R.string.cancel
                val density = root.density.density
                val statusBar = (32 * density).toInt()
                val navigation = (16 * density).toInt()
                val screen = decor.resources.displayMetrics
                assertEquals(screen.heightPixels, decor.height)
                val mode = org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.attributes.softInputMode
                assertEquals(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING,
                    mode and android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST)
                fun resize(height: Int) {
                    val ime = (density * height).toInt()
                    decor.dispatchApplyWindowInsets(WindowInsets.Builder()
                        .setInsetsIgnoringVisibility(WindowInsets.Type.statusBars(), Insets.of(0, statusBar, 0, 0))
                        .setInsetsIgnoringVisibility(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, navigation))
                        .setVisible(WindowInsets.Type.systemBars(), true)
                        .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, statusBar, 0, 0))
                        .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, navigation))
                        .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, ime))
                        .setVisible(WindowInsets.Type.ime(), ime > 0).build())
                    // A synthetic dispatch on Robolectric doesn't schedule a window traversal.
                    (root as View).requestLayout()
                    settle()
                }
                // boundsInWindow alone can be already clipped. Compare the entire measured
                // node with the visible rectangle and with the window's safe area.
                fun checkFrame(height: Int): List<Rect> {
                    val bottom = minOf(screen.heightPixels, decor.height) - maxOf(navigation, (height * density).toInt())
                    return listOf(label(title), action(cancel), action(save)).mapIndexed { index, node ->
                        val rect = node.boundsInWindow
                        println("edit=$edit scale=$scale ime=$height node=$index size=${node.size} visible=$rect safe=$statusBar..$bottom")
                        assertEquals(node.size.width.toFloat(), rect.width, 1f)
                        assertEquals(node.size.height.toFloat(), rect.height, 1f)
                        assertTrue(rect.left >= 0 && rect.right <= decor.width && rect.top >= statusBar && rect.bottom <= bottom)
                        if (index != 0) assertTrue(rect.height >= 48 * density - 1)
                        rect
                    }.also { (heading, left, right) ->
                        assertTrue(heading.bottom < left.top && !left.overlaps(right))
                    }
                }
                resize(0)
                assertTrue(fields().none { it.config.getOrNull(SemanticsProperties.Focused) == true })
                checkFrame(0)
                val value = " Start\n" + "긴 문장 abc\n".repeat(16) + " End "
                fun setField(index: Int, text: String) {
                    assertTrue(fields()[index].config[SemanticsActions.SetText].action!!
                        .invoke(androidx.compose.ui.text.AnnotatedString(text)))
                    settle()
                }
                if (!edit) setField(0, "new")
                setField(1, "one\ntwo")
                val twoLines = fields()[1].size.height
                setField(1, value)
                assertEquals(twoLines, fields()[1].size.height)
                assertEquals(value, fields()[1].config[SemanticsProperties.EditableText].text)
                checkFrame(0)
                clickLabel(R.string.snippets_prefixless_allow)
                label(R.string.snippets_add_space)
                checkFrame(0)
                clickLabel(R.string.snippets_add_space)
                label(R.string.snippets_no_space_help)
                val fullKeyboard = if (scale == 1f) 300 else 200
                for (height in listOf(50, 68, fullKeyboard, 0, fullKeyboard)) {
                    resize(height)
                    // Exercise both fields. Finish on Replacement for Edit and Shortcut for Add.
                    val finalField = if (edit) 1 else 0
                    val focus = if (height == 50) 1 - finalField else finalField
                    assertTrue(fields()[focus].config[SemanticsActions.RequestFocus].action!!.invoke())
                    settle()
                    if (focus == 1) {
                        // Move the selection through text beyond the two visible lines.
                        for (offset in listOf(0, value.length)) {
                            assertTrue(fields()[1].config[SemanticsActions.SetSelection].action!!
                                .invoke(offset, offset, false))
                            settle()
                            assertEquals(offset, fields()[1].config[SemanticsProperties.TextSelectionRange].start)
                        }
                        // Enter and remove a multiline suffix after scrolling away from the editor.
                        val suffix = "\nlast"
                        assertTrue(fields()[1].config[SemanticsActions.InsertTextAtCursor].action!!
                            .invoke(androidx.compose.ui.text.AnnotatedString(suffix)))
                        settle()
                        assertEquals(value + suffix, fields()[1].config[SemanticsProperties.EditableText].text)
                        capture(height, "caret-end")
                        assertEquals(twoLines.toFloat(), fields()[1].boundsInWindow.height, 1f)
                        setField(1, value)
                    }
                    val frame = checkFrame(height)
                    val body = all().first { it.config.contains(SemanticsActions.ScrollBy) }
                    val scroll = requireNotNull(body.config[SemanticsActions.ScrollBy].action)
                    for (direction in listOf(-1, 1)) {
                        scroll(0f, direction * decor.height * 10f)
                        settle()
                        assertEquals(frame, checkFrame(height))
                        assertEquals(true, fields()[focus].config[SemanticsProperties.Focused])
                        val edge = if (direction < 0) fields().first() else label(R.string.snippets_no_space_help)
                        assertFalse(edge.boundsInWindow.isEmpty)
                        capture(height, if (direction < 0) "focused-top" else "focused-bottom")
                    }
                }
                // Send actual pointer events through the dialog near the bottom of the
                // action, without invoking its semantics click or clearing focus.
                val target = action(actionToTap).boundsInWindow
                val now = android.os.SystemClock.uptimeMillis()
                for (type in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(now, now + type * 16L, type,
                        target.center.x, target.bottom - 4 * density, 0)
                    try {
                        assertTrue(decor.dispatchTouchEvent(event))
                    } finally {
                        event.recycle()
                    }
                }
                settle()
                assertFalse(decor.isAttachedToWindow)
                val snippets = SettingsManager.getSnippets(context)
                if (actionToTap == save) {
                    val name = if (edit) "addr" else "new"
                    assertEquals(value, snippets[name])
                    assertEquals(setOf(name), SettingsManager.prefixlessNoSpace(context))
                } else {
                    assertEquals(mapOf("addr" to "Line\n".repeat(16)), snippets)
                    assertTrue(SettingsManager.prefixlessNoSpace(context).isEmpty())
                }
                compose.mainClock.autoAdvance = true
                return@use
            }
            val problems = mutableListOf<String>()
            for (height in listOf(0, 36, 68, 200)) {
                val inset = (height * decor.resources.displayMetrics.density).toInt()
                decor.dispatchApplyWindowInsets(android.view.WindowInsets.Builder()
                    .setInsets(android.view.WindowInsets.Type.ime(), android.graphics.Insets.of(0, 0, 0, inset))
                    .setVisible(android.view.WindowInsets.Type.ime(), inset > 0).build())
                settle()
                val body = all().first { it.config.contains(SemanticsActions.ScrollBy) }
                val scroll = requireNotNull(body.config[SemanticsActions.ScrollBy].action)
                scroll(0f, -decor.height * 10f)
                settle()
                capture(height, "top")
                scroll(0f, decor.height * 10f)
                settle()
                capture(height, "bottom")
                val option = if (checkSpacing) R.string.snippets_no_space_help else R.string.snippets_prefixless_allow
                for (id in listOf(R.string.snippets_save, android.R.string.cancel, option)) {
                    var node = label(id)
                    if (id != option) {
                        while (!node.config.contains(SemanticsActions.OnClick)) node = requireNotNull(node.parent)
                    }
                    val bounds = node.boundsInWindow
                    if (bounds.isEmpty || bounds.top < 0f || bounds.bottom > decor.height - inset) {
                        problems += "${context.getString(id)} IME $inset in window ${decor.height}, $bounds"
                    }
                }
            }
            if (checkSpacing) {
                clickLabel(R.string.snippets_save)
                assertEquals(setOf("addr"), SettingsManager.prefixlessNoSpace(context))
                assertFalse(SettingsManager.getPrefixlessEnabled(context))
            }
            compose.mainClock.autoAdvance = true
            assertTrue(problems.joinToString(), problems.isEmpty())
        }
    }
}
