package rocks.pkb.plektra.inputmethod

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.inputmethodservice.InputMethodService
import android.os.Binder
import android.os.IBinder
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.descendants
import java.time.Duration
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.util.ReflectionHelpers
import rocks.pkb.plektra.KeyboardBarConfiguration
import rocks.pkb.plektra.R
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.SettingsManager.SoftwareKeyboardLayoutStyle
import rocks.pkb.plektra.SettingsManager.SoftwareKeyboardMode
import rocks.pkb.plektra.SettingsManager.StatusBarPresentationMode
import rocks.pkb.plektra.inputmethod.aospkeyboard.AospKeyboardView
import rocks.pkb.plektra.keyboardOverrideShortcutLabel

/** Exercise the whole IME window, including the bar, transition and touch region. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h600dp-320dpi")
class SoftwareKeyboardVisibilityTest : HangulInputFixture() {
    private val bar get() = field("candidatesBarController").get(service) as CandidatesBarController
    private val root get() = bar.getInputView()
    private val decor get() = service.window.window!!.decorView
    private val toggleId = R.string.status_bar_button_software_keyboard_mode_description
    private val minimalId = R.string.status_bar_button_minimal_ui_description

    @Before
    fun showTitanBar() {
        DeviceSpecific.setBuildFingerprintForTests(
            "Unihertz", "Unihertz", "Titan 2", "titan2", "titan2",
            board = "G72BoardV1", display = "Titan 2 Elite"
        )
        assertTrue(DeviceSpecific.isTitan2EliteDevice())
        assertTrue(SettingsManager.isKeyboardLayoutAutoByLocale(app))
        SettingsManager.setSoftwareKeyboardMode(app, SoftwareKeyboardMode.AUTO)
        SettingsManager.setStatusBarPresentationMode(app, StatusBarPresentationMode.SLIM)
        assertEquals(SoftwareKeyboardMode.FORCE_HARDWARE, SoftwareKeyboardAutoDetector.resolve(app))
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        showWindow()
    }

    private fun showWindow() {
        // Supply the framework start/token/visibility callbacks missing from Robolectric.
        field("mInputStarted").setBoolean(service, true)
        service.window.javaClass.getDeclaredMethod("setToken", IBinder::class.java)
            .apply { isAccessible = true }.invoke(service.window, Binder())
        service.showWindow(true)
        shadowOf(Looper.getMainLooper()).idleFor(32, TimeUnit.MILLISECONDS)
        val info = ReflectionHelpers.getField<Any>(decor, "mAttachInfo")
        ReflectionHelpers.setField(info, "mWindowVisibility", View.VISIBLE)
        dispatchImeInsets(root as ImeChromeLayout, captionVisible = false, radius = 84)
        settle()
    }

    private fun settle() {
        // Only constrain the window. The IME must measure and place the keys itself.
        fun layoutWindow() {
            root.requestLayout()
            decor.measure(
                View.MeasureSpec.makeMeasureSpec(1076, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.AT_MOST)
            )
            decor.layout(0, 0, decor.measuredWidth, decor.measuredHeight)
            decor.viewTreeObserver.dispatchOnGlobalLayout()
        }
        shadowOf(Looper.getMainLooper()).idleFor(64, TimeUnit.MILLISECONDS)
        layoutWindow()
        repeat(16) { shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS) }
        layoutWindow()
        assertTrue(bar.isInputViewActuallyRendered())
        assertFalse(bar.isCandidatesViewActuallyRendered())
    }

    private fun button(id: Int) = root.descendants.singleOrNull {
        it.isShown && it.contentDescription == service.getString(id) && it.getGlobalVisibleRect(Rect())
    }

    private fun click(id: Int) {
        val target = requireNotNull(button(id)) { service.getString(id) }
        assertTrue(target.performClick())
        settle()
    }

    private fun menu() {
        if (button(toggleId) == null) click(R.string.status_bar_button_hamburger_description)
    }

    private fun chord() {
        press(KeyEvent.KEYCODE_CTRL_LEFT) { press(KeyEvent.KEYCODE_B, KeyEvent.META_CTRL_ON) }
        settle()
    }

    private fun hardware() {
        assertEquals(SoftwareKeyboardMode.FORCE_HARDWARE, SettingsManager.resolveEffectiveSoftwareKeyboardMode(app))
        assertFalse(root.descendants.filterIsInstance<AospKeyboardView>().any { it.isShown })
    }

    private fun keyboard(label: String = "ㄱ"): AospKeyboardView {
        assertEquals(SoftwareKeyboardMode.FORCE_VIRTUAL, SettingsManager.resolveEffectiveSoftwareKeyboardMode(app))
        val keys = root.descendants.filterIsInstance<AospKeyboardView>().single { it.isShown }
        assertTrue(keys.isAttachedToWindow)
        val bounds = Rect()
        assertTrue(keys.getGlobalVisibleRect(bounds))
        assertTrue(bounds.width() > 0 && bounds.height() > 0)
        assertEquals(keys.height, bounds.height())
        assertTrue(root.height >= keys.height && root.height <= 1200)
        val key = requireNotNull(keys.accessibilitySnapshotForResourceName("plektra_key_r"))
        assertEquals(label, key.label)
        val origin = IntArray(2)
        keys.getLocationInWindow(origin)
        val x = origin[0] + key.bounds.centerX()
        val y = origin[1] + key.bounds.centerY()
        val insets = InputMethodService.Insets()
        service.onComputeInsets(insets)
        assertTrue(insets.touchableRegion.contains(x, y))
        assertEquals(bar.visibleBoundsInWindow()!!.top, insets.contentTopInsets)
        val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
        try {
            decor.draw(Canvas(bitmap))
            val pixels = IntArray(key.bounds.width() * key.bounds.height())
            bitmap.getPixels(pixels, 0, key.bounds.width(), origin[0] + key.bounds.left,
                origin[1] + key.bounds.top, key.bounds.width(), key.bounds.height())
            assertTrue("Key area must contain drawn content", pixels.distinct().size > 2)
        } finally {
            bitmap.recycle()
        }
        return keys
    }

    @Test
    fun slimAndKeyboardButtonsOperateIndependently() {
        hardware()
        menu()
        assertEquals(180f, button(minimalId)!!.rotation)
        click(minimalId)
        hardware()
        assertFalse(bar.isSlimModeActive())
        assertNull(SettingsManager.getSoftwareKeyboardModeRuntimeOverride(app))
        menu()
        click(minimalId)
        assertTrue(bar.isSlimModeActive())
        hardware()
        menu()
        val before = root.height
        val toggle = requireNotNull(button(toggleId))
        assertTrue(toggle.performClick())
        // The preference changes synchronously, before the two-frame window transition.
        assertEquals(SoftwareKeyboardMode.FORCE_VIRTUAL, SettingsManager.resolveEffectiveSoftwareKeyboardMode(app))
        assertFalse(toggle.isActivated)
        settle()
        keyboard()
        assertTrue(root.height > before)
        assertTrue(bar.isSlimModeActive())
        menu()
        click(toggleId)
        hardware()
        assertEquals(before, root.height)
        assertEquals(SoftwareKeyboardMode.AUTO, SettingsManager.getSoftwareKeyboardMode(app))
    }

    @Test
    fun heldCtrlBDefaultsToTheEditorWhileOneShotBUsesTheMapping() {
        var forwarded = 0
        start(object : HangulTestEditor() {
            override fun sendKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_B && event.isCtrlPressed) {
                    if (event.action == KeyEvent.ACTION_DOWN) forwarded++
                    return true
                }
                return super.sendKeyEvent(event)
            }
        })
        chord()
        assertEquals(1, forwarded)
        hardware()
        assertNull(SettingsManager.getSoftwareKeyboardModeRuntimeOverride(app))
        press(KeyEvent.KEYCODE_CTRL_LEFT)
        press(KeyEvent.KEYCODE_B)
        settle()
        keyboard()
        assertEquals(1, forwarded)
    }

    @Test
    fun heldCtrlBWithNavigationAndMenuToggleTheSameWindow() {
        SettingsManager.setNavModeCtrlHoldEnabled(app, true)
        menu()
        click(toggleId)
        keyboard()
        chord()
        hardware()
        chord()
        keyboard()
        chord()
        hardware()
        editor.expect("")
    }

    @Test
    fun bothLanguagesUseTheAvailableWindowInAllBarAndKeyLayouts() {
        SettingsManager.setNavModeCtrlHoldEnabled(app, true)
        for (presentation in StatusBarPresentationMode.entries) {
            SettingsManager.setStatusBarPresentationMode(app, presentation)
            for (shape in SoftwareKeyboardLayoutStyle.entries) {
                SettingsManager.setSoftwareKeyboardLayoutStyle(app, shape)
                switchTo(style("ko_KR", layout))
                chord()
                assertEquals(presentation == StatusBarPresentationMode.SLIM, bar.isSlimModeActive())
                assertEquals(shape.name, keyboard().layoutStyle.name)
                switchTo(englishQwerty())
                settle()
                assertEquals(shape.name, keyboard("r").layoutStyle.name)
                chord()
                hardware()
            }
        }
    }

    @Test
    fun resizingTheSameInputViewKeepsTheComposingSpan() {
        type("gk")
        editor.expect("하", "하")
        menu()
        click(toggleId)
        editor.expect("하", "하")
        keyboard().touchKey("s")
        editor.expect("한", "한")
        menu()
        click(toggleId)
        hardware()
        editor.expect("한", "한")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("하", "하")
    }

    @Test
    fun forcedModesAndAutoSurviveEditorAndServiceLifecycle() {
        SettingsManager.setSoftwareKeyboardMode(app, SoftwareKeyboardMode.FORCE_VIRTUAL)
        settle()
        keyboard().touchKey("r")
        editor.expect("ㄱ", "ㄱ")
        start(editor, restarting = true)
        service.onStartInputView(service.currentInputEditorInfo, true)
        settle()
        keyboard()
        service.onFinishInputView(true)
        service.onFinishInput()
        start()
        service.onStartInputView(service.currentInputEditorInfo, false)
        settle()
        keyboard()
        editor.expect("")
        service.onUnbindInput()
        controller.destroy()
        createService()
        showWindow()
        keyboard()
        SettingsManager.setSoftwareKeyboardMode(app, SoftwareKeyboardMode.FORCE_HARDWARE)
        settle()
        hardware()
        SettingsManager.setSoftwareKeyboardMode(app, SoftwareKeyboardMode.AUTO)
        settle()
        hardware()
    }

    @Test
    fun normalMenuAndPhysicalTypingPreserveTheRequestedSurface() {
        SettingsManager.setStatusBarPresentationMode(app, StatusBarPresentationMode.FULL_STATUS_BAR)
        settle()
        menu()
        click(toggleId)
        keyboard()
        type("rk")
        settle()
        editor.expect("가", "가")
        keyboard()
        menu()
        assertTrue(button(toggleId)!!.isActivated)
        click(toggleId)
        hardware()
        editor.expect("가", "가")
    }

    @Test
    fun bothButtonBackgroundsFollowTheirOwnStateInEitherOrder() {
        menu()
        val inactive = buttonBackground(toggleId)
        val active = buttonBackground(minimalId)
        assertNotEquals(inactive, active)
        fun checkButtons(slim: Boolean, shown: Boolean) {
            if (shown) keyboard() else hardware()
            menu()
            assertEquals(slim, bar.isSlimModeActive())
            assertEquals(shown, button(toggleId)!!.isActivated)
            assertEquals("Slim at $slim/$shown", if (slim) active else inactive, buttonBackground(minimalId))
            assertEquals("Keyboard at $slim/$shown", if (shown) active else inactive, buttonBackground(toggleId))
        }
        checkButtons(true, false)
        click(toggleId)
        checkButtons(true, true)
        click(minimalId)
        checkButtons(false, true)
        click(toggleId)
        checkButtons(false, false)
        click(toggleId)
        checkButtons(false, true)
        click(minimalId)
        checkButtons(true, true)
        click(toggleId)
        checkButtons(true, false)
    }

    @Test
    fun hidingAndRestoringTheMenuNeverRequiresClosingTheKeyboardOrEnablingSuggestions() {
        val config = KeyboardBarConfiguration.read(app)
        KeyboardBarConfiguration.setSlimProfile(app, config.slimProfile.copy(suggestions = false))
        press(KeyEvent.KEYCODE_CTRL_LEFT)
        press(KeyEvent.KEYCODE_B)
        settle()
        keyboard()
        menu()
        click(R.string.status_bar_button_close_menu_description)
        assertNull(button(toggleId))
        keyboard()
        click(R.string.status_bar_button_hamburger_description)
        assertTrue(button(toggleId)!!.isActivated)
        assertFalse(KeyboardBarConfiguration.read(app).slimProfile.suggestions)
    }

    @Test
    fun slimQuickActionsRemainReachableWhenOpeningByShortcutWithTheMenuClosed() {
        SettingsManager.setNavModeCtrlHoldEnabled(app, true)
        for (english in listOf(false, true)) {
            if (english) switchTo(englishQwerty())
            settle()
            chord()
            keyboard(if (english) "r" else "ㄱ")
            click(R.string.status_bar_button_hamburger_description)
            assertTrue(button(toggleId)!!.isActivated)
            click(toggleId)
            hardware()
            if (button(toggleId) != null) click(R.string.status_bar_button_close_menu_description)
        }
    }

    private fun buttonBackground(id: Int = toggleId): Int {
        val button = requireNotNull(button(id))
        val bitmap = Bitmap.createBitmap(button.width, button.height, Bitmap.Config.ARGB_8888)
        try {
            // Background bounds are assigned lazily by View.draw on the first frame.
            button.background.setBounds(0, 0, button.width, button.height)
            button.background.draw(Canvas(bitmap))
            return bitmap.getPixel(button.width / 2, button.height / 2)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun modeButtonReportsTheVisibleKeyboardIndependentlyOfSlim() {
        menu()
        assertFalse(button(toggleId)!!.isActivated)
        val inactive = buttonBackground()
        click(toggleId)
        val view = keyboard()
        menu()
        assertNotEquals(inactive, buttonBackground())
        assertTrue(button(toggleId)!!.isActivated)
        assertEquals(service.getString(R.string.status_bar_state_on), ViewCompat.getStateDescription(button(toggleId)!!))
        view.visibility = View.INVISIBLE
        settle()
        assertFalse(button(toggleId)!!.isActivated)
        assertEquals(SoftwareKeyboardMode.FORCE_VIRTUAL, SettingsManager.resolveEffectiveSoftwareKeyboardMode(app))
        view.visibility = View.VISIBLE
        settle()
        assertTrue(button(toggleId)!!.isActivated)
        click(toggleId)
        hardware()
        menu()
        assertFalse(button(toggleId)!!.isActivated)
        assertEquals(inactive, buttonBackground())
        assertEquals(service.getString(R.string.status_bar_state_off), ViewCompat.getStateDescription(button(toggleId)!!))
    }

    @Test
    fun keyboardOverrideHintOnlyAdvertisesAHeldChordWhenEnabled() {
        val nav = app.getString(R.string.nav_mode_title)
        assertEquals("$nav · B", keyboardOverrideShortcutLabel(KeyEvent.KEYCODE_B, false, nav))
        assertEquals("Ctrl+B", keyboardOverrideShortcutLabel(KeyEvent.KEYCODE_B, true, nav))
        assertEquals("Ctrl+J", keyboardOverrideShortcutLabel(KeyEvent.KEYCODE_J, true, nav))
        assertFalse(app.getString(toggleId).contains("Ctrl+B"))
    }
}
