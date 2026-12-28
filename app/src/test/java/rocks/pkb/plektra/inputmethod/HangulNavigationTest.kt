package rocks.pkb.plektra.inputmethod

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.core.ModifierStateController
import rocks.pkb.plektra.core.NavModeController
import rocks.pkb.plektra.data.mappings.KeyMappingLoader

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HangulNavigationTest : HangulInputFixture() {
    private val modifiers get() = field("modifierStateController").get(service) as ModifierStateController
    private val nav get() = field("navModeController").get(service) as NavModeController

    private class NavigationEditor(initial: String = "") : HangulTestEditor(initial) {
        val downs = mutableListOf<KeyEvent>()

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_DEL) return super.sendKeyEvent(event)
            assertEquals(-1, spanStart)
            if (event.action == KeyEvent.ACTION_DOWN) downs += event
            return true
        }

        override fun performContextMenuAction(id: Int): Boolean {
            assertEquals(-1, spanStart)
            return super.performContextMenuAction(id)
        }
    }

    private fun shortcut(key: Int) {
        press(KeyEvent.KEYCODE_CTRL_LEFT)
        press(key)
    }

    @Test
    fun outsideEditorNavSuspendsForHangulThenRestoresAndExitsOnCtrl() {
        val target = NavigationEditor()
        start(target, type = InputType.TYPE_NULL)
        press(KeyEvent.KEYCODE_CTRL_LEFT)
        assertFalse(nav.isNavModeActive())
        press(KeyEvent.KEYCODE_CTRL_LEFT)
        assertTrue(nav.isNavModeActive())
        press(KeyEvent.KEYCODE_S)
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_CENTER), target.downs.map { it.keyCode })
        target.expect("")

        start(target)
        assertFalse(nav.isNavModeActive())
        type("rksk")
        editor.expect("가나", "나")
        service.onFinishInput()
        assertTrue(nav.isNavModeActive())
        start(target, type = InputType.TYPE_NULL)
        press(KeyEvent.KEYCODE_CTRL_LEFT)
        assertFalse(nav.isNavModeActive())
        start(target)
        type("rk")
        editor.expect("가나가", "가")
    }

    @Test
    fun heldCtrlKeepsRoutingWithoutMetaAfterFirstKeyAndAllowsNavigationRepeats() {
        SettingsManager.setNavModeCtrlHoldEnabled(app, true)
        val target = NavigationEditor()
        start(target)
        type("ekfr")
        press(KeyEvent.KEYCODE_CTRL_LEFT, hold = true) {
            press(KeyEvent.KEYCODE_S)
            assertFalse(modifiers.ctrlOneShot)
            press(KeyEvent.KEYCODE_E)
            press(KeyEvent.KEYCODE_D)
            press(KeyEvent.KEYCODE_F) {
                val repeat = KeyEvent(time, time + 10, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F, 1)
                assertTrue(service.onKeyDown(repeat.keyCode, repeat))
            }
        }
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT), target.downs.map { it.keyCode })
        assertTrue(target.downs.none { it.isCtrlPressed })
        assertFalse(modifiers.ctrlPhysicallyPressed)
        assertFalse(modifiers.ctrlOneShot)
        editor.expect("닭")
        type("k")
        editor.expect("닭ㅏ", "ㅏ")
    }

    @Test
    fun releasingShiftBeforeHeldCtrlDoesNotRestoreTheConsumedShortcut() {
        SettingsManager.setNavModeCtrlHoldEnabled(app, true)
        val target = NavigationEditor()
        start(target)
        type("rk")
        press(KeyEvent.KEYCODE_CTRL_LEFT, hold = true) {
            press(KeyEvent.KEYCODE_SHIFT_LEFT) {
                press(KeyEvent.KEYCODE_S)
            }
        }
        assertEquals(KeyEvent.KEYCODE_DPAD_LEFT, target.downs.single().keyCode)
        assertTrue(target.downs.single().isShiftPressed)
        assertFalse(modifiers.ctrlOneShot || modifiers.shiftOneShot)
        type("rk")
        editor.expect("가가", "가")
    }

    @Test
    fun doubleCtrlInEditorLatchesTheGridWithoutChangingTheOutsideNavState() {
        val target = NavigationEditor()
        start(target)
        type("ekfr")
        repeat(2) { press(KeyEvent.KEYCODE_CTRL_LEFT) }
        assertTrue(modifiers.ctrlLatchActive)
        assertFalse(nav.isNavModeActive())
        press(KeyEvent.KEYCODE_J)
        press(KeyEvent.KEYCODE_L)
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT), target.downs.map { it.keyCode })
        press(KeyEvent.KEYCODE_CTRL_LEFT)
        assertFalse(modifiers.ctrlLatchActive)
        type("sk")
        editor.expect("닭나", "나")
    }

    @Test
    fun customMappingsRespectShiftAndFinishBeforeLineDocumentAndForwardDeleteKeys() {
        @Suppress("UNCHECKED_CAST")
        val mappings = field("ctrlKeyMap").get(service) as MutableMap<Int, KeyMappingLoader.CtrlMapping>
        val target = NavigationEditor()
        start(target)
        for ((value, code) in listOf(
            "MOVE_HOME" to KeyEvent.KEYCODE_MOVE_HOME, "MOVE_END" to KeyEvent.KEYCODE_MOVE_END,
            "PAGE_UP" to KeyEvent.KEYCODE_PAGE_UP, "PAGE_DOWN" to KeyEvent.KEYCODE_PAGE_DOWN,
            "page_start" to KeyEvent.KEYCODE_MOVE_HOME, "page_end" to KeyEvent.KEYCODE_MOVE_END,
            "FORWARD_DEL" to KeyEvent.KEYCODE_FORWARD_DEL
        )) {
            val document = value.startsWith("page_")
            mappings[KeyEvent.KEYCODE_G] = KeyMappingLoader.CtrlMapping(if (document) "action" else "keycode", value)
            type("rk")
            press(KeyEvent.KEYCODE_CTRL_LEFT)
            press(KeyEvent.KEYCODE_G, KeyEvent.META_SHIFT_ON)
            val emitted = target.downs.last()
            assertEquals(code, emitted.keyCode)
            assertEquals(document, emitted.isCtrlPressed)
            assertEquals(code != KeyEvent.KEYCODE_FORWARD_DEL, emitted.isShiftPressed)
            assertEquals(-1, target.spanStart)
        }
        target.expect("가".repeat(7))
        assertEquals(7, target.downs.size)
    }

    @Test
    fun selectionReplacesOnlyTheClusterAndWordMovementDropsReopenedHistory() {
        val target = NavigationEditor("앞 ")
        val remote = BatchedHangulConnection(target)
        start(target, connection = remote)
        type("rhkekfr")
        editor.expect("앞 과닭", "닭")
        shortcut(KeyEvent.KEYCODE_W)
        assertEquals("닭", editor.getSelectedText(0).toString())
        editor.expect("앞 과닭")
        type("sk")
        editor.expect("앞 과나", "나")
        // An old selection arrives after its replacement.
        service.onUpdateSelection(4, 4, 3, 4, -1, -1)
        type("ek")
        repeat(2) { press(KeyEvent.KEYCODE_DEL) }
        editor.expect("앞 과나", "나")
        shortcut(KeyEvent.KEYCODE_N)
        assertEquals(2, editor.caret)
        shortcut(KeyEvent.KEYCODE_M)
        assertEquals(4, editor.caret)
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("앞 과")
        assertEquals(1, editor.ordinaryDeletes)
        assertEquals(0, remote.readsWithPendingEdits)
    }

    @Test
    fun shiftWordSelectionConsumesTheTapAndDoesNotDoubleTheNextConsonant() {
        start(NavigationEditor("앞 "))
        type("rhk")
        press(KeyEvent.KEYCODE_SHIFT_LEFT)
        shortcut(KeyEvent.KEYCODE_N)
        assertEquals("과", editor.getSelectedText(0).toString())
        assertFalse(modifiers.shiftOneShot)
        type("rk")
        editor.expect("앞 가", "가")
        shortcut(KeyEvent.KEYCODE_U)
        assertEquals("가", editor.getSelectedText(0).toString())
        shortcut(KeyEvent.KEYCODE_DEL)
        editor.expect("앞 ")
        type("sk")
        shortcut(KeyEvent.KEYCODE_DEL)
        editor.expect("앞 ")
    }

    @Test
    fun menuShortcutsAndUnassignedCtrlNeverCommitOrScheduleTheKeyAsJamo() {
        start(NavigationEditor())
        for ((key, action) in listOf(
            KeyEvent.KEYCODE_A to android.R.id.selectAll, KeyEvent.KEYCODE_C to android.R.id.copy,
            KeyEvent.KEYCODE_X to android.R.id.cut, KeyEvent.KEYCODE_V to android.R.id.paste,
            KeyEvent.KEYCODE_Z to android.R.id.undo
        )) {
            type("rk")
            shortcut(key)
            assertEquals(action, editor.menuActions.last())
            assertEquals(-1, editor.spanStart)
        }
        press(KeyEvent.KEYCODE_CTRL_LEFT)
        press(KeyEvent.KEYCODE_G, hold = true)
        editor.expect("가".repeat(5))
        assertEquals(5, editor.menuActions.size)
        type("sk")
        editor.expect("가".repeat(5) + "나", "나")
    }

    @Test
    fun oneShotAndReleasedChordRepeatsCannotStartNewCompositionOrLongPress() {
        SettingsManager.setNavModeCtrlHoldEnabled(app, true)
        val target = NavigationEditor()
        start(target)
        type("rk")
        press(KeyEvent.KEYCODE_CTRL_LEFT)
        press(KeyEvent.KEYCODE_Z, hold = true) {
            assertTrue(service.onKeyDown(KeyEvent.KEYCODE_Z, KeyEvent(time, time + 10, KeyEvent.ACTION_DOWN,
                KeyEvent.KEYCODE_Z, 1)))
        }
        assertEquals(listOf(android.R.id.undo), editor.menuActions)
        val start = time + 500
        fun edge(key: Int, action: Int, offset: Long, count: Int = 0) {
            val event = KeyEvent(start, start + offset, action, key, count)
            if (action == KeyEvent.ACTION_DOWN) service.onKeyDown(key, event) else service.onKeyUp(key, event)
        }
        edge(KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.ACTION_DOWN, 0)
        edge(KeyEvent.KEYCODE_S, KeyEvent.ACTION_DOWN, 10)
        edge(KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.ACTION_UP, 20)
        edge(KeyEvent.KEYCODE_S, KeyEvent.ACTION_DOWN, 400, 1)
        edge(KeyEvent.KEYCODE_S, KeyEvent.ACTION_UP, 410)
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_LEFT), target.downs.map { it.keyCode })
        editor.expect("가")
        time = start + 500
        type("sk")
        editor.expect("가나", "나")
    }

    @Test
    fun repeatedVowelThatMovedAClusterIsOwnedUntilReleaseWithoutRewritingThePrefix() {
        SettingsManager.setLongPressModifier(app, "shift")
        type("ekfr")
        press(KeyEvent.KEYCODE_K, hold = true) {
            val repeat = KeyEvent(time, time + 300, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_K, 1)
            assertTrue(service.onKeyDown(repeat.keyCode, repeat))
        }
        editor.expect("달가", "가")
        press(KeyEvent.KEYCODE_DEL)
        type("k")
        editor.expect("달가", "가")
    }

    @Test
    fun fieldReplacementWithoutKeyUpClearsPressedAndLatchedStateOnBothPaths() {
        for (key in listOf(KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_SHIFT_LEFT)) {
            service.onKeyDown(key, KeyEvent(time, time, KeyEvent.ACTION_DOWN, key, 0))
            start()
            assertFalse(modifiers.ctrlPhysicallyPressed || modifiers.altPhysicallyPressed || modifiers.shiftPhysicallyPressed)
            assertFalse(modifiers.ctrlPressed || modifiers.altPressed || modifiers.shiftPressed)
            assertFalse(modifiers.ctrlOneShot || modifiers.altOneShot || modifiers.shiftOneShot)
            type("rk")
            editor.expect("가", "가")
            service.onKeyUp(key, KeyEvent(time, time, KeyEvent.ACTION_UP, key, 0))
            type("s")
            editor.expect("간", "간")
        }
    }

    @Test
    fun subtypeChangeDropsTapsButHonorsLocksAndEnterAfterNavigation() {
        start(action = EditorInfo.IME_ACTION_SEND)
        press(KeyEvent.KEYCODE_CTRL_LEFT)
        switchTo(englishQwerty())
        assertFalse(modifiers.ctrlOneShot)
        press(KeyEvent.KEYCODE_ALT_LEFT)
        switchTo(style("ko_KR", layout))
        assertFalse(modifiers.altOneShot)
        type("rksk")
        shortcut(KeyEvent.KEYCODE_S)
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals(listOf(EditorInfo.IME_ACTION_SEND), editor.actions)
        type("rk")
        editor.expect("가나가", "가")
        modifiers.capsLockEnabled = true
        switchTo(englishQwerty())
        assertTrue(modifiers.capsLockEnabled)
    }

    @Test fun pasteCommandConsumesRepeatAndUpEvenWhenTheEditorReturnsFalse() {
        val target = object : HangulTestEditor() {
            override fun performContextMenuAction(id: Int): Boolean {
                assertEquals(-1, spanStart)
                super.performContextMenuAction(id)
                return false
            }
        }
        start(target)
        type("rk")
        repeat(2) {
            press(KeyEvent.KEYCODE_CTRL_LEFT)
            press(KeyEvent.KEYCODE_V) {
                val held = KeyEvent(time, time + 10, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_V, 1)
                assertTrue(service.onKeyDown(held.keyCode, held))
            }
        }
        target.expect("가")
        assertEquals(listOf(android.R.id.paste, android.R.id.paste), target.menuActions)
    }

    @Test fun nativeCtrlVPastesOncePerPhysicalPressEvenAfterCtrlIsReleased() {
        SettingsManager.setNavModeCtrlHoldEnabled(app, false)
        start()
        type("rk")
        repeat(2) {
            press(KeyEvent.KEYCODE_V, KeyEvent.META_CTRL_ON) {
                val held = KeyEvent(time, time + 5, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_V, 1)
                assertTrue(service.onKeyDown(held.keyCode, held))
            }
        }
        editor.expect("가pastepaste")
        assertTrue(editor.menuActions.isEmpty())
    }

    @Test fun restartAndCancelledReleasesDropTransientModifiers() {
        for (key in listOf(KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_ALT_LEFT)) {
            time += 500
            val down = KeyEvent(time, time, KeyEvent.ACTION_DOWN, key, 0)
            service.onKeyDown(key, down)
            start(editor, restarting = true)
            assertTrue(service.onKeyUp(key, KeyEvent.changeAction(down, KeyEvent.ACTION_UP)))
            assertFalse(modifiers.shiftPhysicallyPressed || modifiers.ctrlPhysicallyPressed || modifiers.altPhysicallyPressed)
            assertFalse(modifiers.shiftOneShot || modifiers.ctrlOneShot || modifiers.altOneShot)
            time += 500
            val retry = KeyEvent(time, time, KeyEvent.ACTION_DOWN, key, 0)
            service.onKeyDown(key, retry)
            service.onKeyUp(key, KeyEvent.changeFlags(KeyEvent.changeAction(retry, KeyEvent.ACTION_UP), KeyEvent.FLAG_CANCELED))
            assertFalse(modifiers.shiftPressed || modifiers.ctrlPressed || modifiers.altPressed)
            assertFalse(modifiers.shiftOneShot || modifiers.ctrlOneShot || modifiers.altOneShot)
        }
    }

    @Test fun navPasteHasOneOwnerWithoutBlockingRepeatedMovement() {
        val target = NavigationEditor()
        start(target)
        val v = KeyEvent.KEYCODE_V
        val down = KeyEvent(90, 90, KeyEvent.ACTION_DOWN, v, 0)
        val held = KeyEvent(90, 100, KeyEvent.ACTION_DOWN, v, 1)
        val up = KeyEvent.changeAction(down, KeyEvent.ACTION_UP)
        for (event in listOf(down, held, up, down)) assertTrue(nav.executeMapping("action", "paste", event, target))
        assertEquals(listOf(android.R.id.paste, android.R.id.paste), target.menuActions)
        for (event in listOf(down, held)) assertTrue(nav.executeMapping("keycode", "DPAD_LEFT", event, target))
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_LEFT), target.downs.map { it.keyCode })
    }

    @Test fun pressIdentitySeparatesDevicesReleasesAndLateEvents() {
        val presses = CommandPress()
        fun down(device: Int, time: Long) =
            KeyEvent(time, time, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_V, 0, 0, device, 0)
        val first = down(1, 10)
        val other = down(2, 10)
        val second = down(1, 11)
        assertTrue(presses.claim(first))
        assertFalse(presses.claim(first))
        assertTrue(presses.claim(other))
        presses.editorChanged()
        assertTrue(presses.claim(second))
        assertTrue(presses.consumeUp(KeyEvent.changeAction(first, KeyEvent.ACTION_UP)))
        assertFalse(presses.claim(second))
        assertTrue(presses.consumeUp(KeyEvent.changeAction(other, KeyEvent.ACTION_UP)))
        assertTrue(presses.consumeUp(KeyEvent.changeAction(second, KeyEvent.ACTION_UP)))
        assertTrue(presses.claim(down(1, 12)))
    }
}
