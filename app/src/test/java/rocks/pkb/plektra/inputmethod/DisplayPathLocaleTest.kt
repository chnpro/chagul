package rocks.pkb.plektra.inputmethod

import android.database.sqlite.SQLiteBlobTooBigException
import android.net.Uri
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.core.view.descendants
import androidx.recyclerview.widget.RecyclerView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.AppLocaleManager
import rocks.pkb.plektra.Privacy
import rocks.pkb.plektra.R
import rocks.pkb.plektra.SettingLinkIds
import rocks.pkb.plektra.SettingLinkRegistry
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.clipboard.ClipboardDao
import rocks.pkb.plektra.clipboard.ClipboardHistory
import rocks.pkb.plektra.clipboard.ClipboardHistoryManager
import rocks.pkb.plektra.clipboard.ClipboardTestStore
import rocks.pkb.plektra.clipboard.QueueExecutor
import rocks.pkb.plektra.commands.CommandSourceId
import rocks.pkb.plektra.commands.DeviceControlCommandSource
import rocks.pkb.plektra.ctrlPreviewDescriptionRes
import rocks.pkb.plektra.data.mappings.KeyMappingLoader.CtrlMapping
import rocks.pkb.plektra.koreanResultTitleRes
import rocks.pkb.plektra.navPreviewLabel
import rocks.pkb.plektra.inputmethod.aospkeyboard.AospKeyboardView
import rocks.pkb.plektra.inputmethod.ui.ClipboardHistoryView

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-rUS-w574dp-h640dp-300dpi")
class DisplayPathLocaleTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var ime: PhysicalKeyboardInputMethodService

    @Before fun setup() {
        RuntimeEnvironment.setFontScale(1.3f)
        SettingsManager.getPreferences(app).edit().clear().commit()
        Privacy.local(app).edit().clear().commit()
        ime = Robolectric.buildService(PhysicalKeyboardInputMethodService::class.java).create().get()
    }

    @After fun close() {
        ime.onDestroy()
        RuntimeEnvironment.setFontScale(1f)
    }

    private fun select(tag: String) {
        SettingsManager.setAppLanguageTag(app, tag)
        assertEquals(tag, ime.imeStrings.configuration.locales[0].language)
    }

    @Test fun localizedSearchReturnsTheSameDestinationsAfterBothLanguageChanges() {
        val entries = listOf(
            Triple(SettingLinkIds.KEYBOARD_THEME_TOGGLE_SHOW_LEDS, "LED 표시", "Show LEDs"),
            Triple(SettingLinkIds.TEXT_INPUT_HANGUL_DOUBLE_TAP, "쌍 자·모음 더블탭 입력", "Double-tap Korean keys"),
            Triple(SettingLinkIds.MAIN_NAV_MODE, "네비게이션(Nav) 모드", "Nav Mode"),
            Triple(SettingLinkIds.TEXT_INPUT_TEXT_EXPANSION, "문구 확장", "Text expansion"),
            Triple("text_expansion.snippets.manage", "단축문자 관리", "Manage snippets")
        )
        val registry = SettingLinkRegistry
        for (tag in listOf("ko", "en", "ko")) {
            select(tag)
            val context = AppLocaleManager.wrapContext(app)
            for ((id, ko, en) in entries) {
                val title = if (tag == "ko") ko else en
                val entry = registry.search(context, title).single { it.id == id }
                assertEquals(title, context.getString(entry.displayTitleRes(context)))
                val rendered = entry.koreanResultTitleRes(context) ?: entry.displayTitleRes(context)
                val expected = if (tag == "ko" && id == SettingLinkIds.MAIN_NAV_MODE) "설정 열기 · $ko" else title
                assertEquals(expected, context.getString(rendered))
                assertEquals(entry.route, registry.visibleTarget(context, entry).route)
                assertEquals(id, registry.parseSettingLinkUri(Uri.parse(registry.buildLink(id))))
                if (tag == "en") assertFalse(registry.search(context, ko).any { it.id == id })
            }
            if (tag == "ko") {
                for (query in listOf("쌍자음", "ㅒ", "ㅖ")) {
                    assertTrue(query, registry.search(context, query).any { it.id == SettingLinkIds.TEXT_INPUT_HANGUL_DOUBLE_TAP })
                }
            }
            for (query in listOf("Show LEDs", "lights", "Double-tap Korean keys")) {
                val id = if (query.startsWith("Double")) SettingLinkIds.TEXT_INPUT_HANGUL_DOUBLE_TAP
                    else SettingLinkIds.KEYBOARD_THEME_TOGGLE_SHOW_LEDS
                assertTrue(query, registry.search(context, query).any { it.id == id })
            }
        }
    }

    @Test fun navPreviewAndCtrlDescriptionShareTheLocalizedBuiltInTitleOnly() {
        val command = DeviceControlCommandSource().getCommands(app).single { it.id == "device.home" }
        val external = command.copy(source = CommandSourceId.Apps, label = "Home screen")
        val resource = requireNotNull(ctrlPreviewDescriptionRes(CtrlMapping("command", command.id)))
        assertNull(ctrlPreviewDescriptionRes(CtrlMapping("command", "app:device.home")))
        for (tag in listOf("ko", "en", "ko")) {
            select(tag)
            val context = AppLocaleManager.wrapContext(app)
            val title = if (tag == "ko") "홈 화면" else "Home screen"
            assertEquals(title, command.navPreviewLabel(context))
            assertEquals(title, context.getString(resource))
            assertEquals("Home screen", external.navPreviewLabel(context))
            assertEquals("Home screen", command.label)
            assertEquals("Home screen", command.searchTokens.first())
        }
    }

    private fun measure(view: View, height: Int) {
        view.measure(View.MeasureSpec.makeMeasureSpec(1076, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, 1076, height)
    }

    @Test fun ctrlDescriptionsFollowResolvedActionsWithoutTranslatingKeycapsOrCustomLabels() {
        val a = KeyEvent.KEYCODE_A
        val b = KeyEvent.KEYCODE_B
        val c = KeyEvent.KEYCODE_C
        val actions = mapOf(
            a to CtrlMapping("action", "expand_selection_word_left"),
            b to CtrlMapping("command", "custom.local"),
            c to CtrlMapping("action", "copy")
        )
        val preview = CtrlPreviewLabels.build(actions.keys, actions::get) {
            when (it.value) {
                "copy" -> "Copy"
                "expand_selection_word_left" -> "Sel word ←"
                else -> "Copy"
            }
        }
        val view = AospKeyboardView(ime).apply {
            ctrlPreviewActive = true
            ctrlPreviewLabels = preview.labels
            ctrlDescriptionRes = preview.descriptions
        }
        measure(view, 460)
        fun spoken(key: String) = requireNotNull(view.accessibilitySnapshotForResourceName("plektra_key_$key")).label
        for (mode in SettingsManager.SoftwareCtrlShortcutDisplay.entries) {
            view.ctrlShortcutDisplay = mode
            for (tag in listOf("en", "ko", "en")) {
                select(tag)
                view.refreshDisplayLanguage()
                assertEquals(if (tag == "ko") "a · 이전 단어 선택" else "a · Sel word ←", spoken("a"))
                assertEquals("b · Copy", spoken("b"))
                assertEquals(if (tag == "ko") "c · 복사" else "c · Copy", spoken("c"))
                assertEquals("Sel word ←", view.ctrlPreviewLabels[a])
                assertEquals("Copy", view.ctrlPreviewLabels[c])
            }
        }
    }

    @Test fun skipAfterLanguageChangesKeepsExistingHistoryWithoutEnablingCapture() = verifyConsent(false)

    @Test fun enableAfterLanguageChangesRequiresAnUnlockedExplicitClick() = verifyConsent(true)

    private fun verifyConsent(enable: Boolean) {
        val store = ClipboardTestStore(ime, "consent-labels.db")
        try {
            val id = store.store("기존 항목 42", store.now, pinned = true)
            var unlocked = true
            val manager = ClipboardHistoryManager(ime, { unlocked }, store.history) { store.now }
            manager.onHistoryOpened()
            store.settle()
            val panel = ClipboardHistoryView(ime, manager)
            val buttons = panel.descendants.filterIsInstance<Button>().toList()
            val notice = panel.descendants.filterIsInstance<TextView>().single { it.text.toString() == manager.notice() }
            assertEquals(2, buttons.size)
            for (tag in listOf("ko", "en", "ko")) {
                select(tag)
                panel.refreshDisplayLanguage()
                val labels = if (tag == "ko") listOf("기록 켜기", "건너뛰고 꺼 두기")
                    else listOf("Enable history", "Skip and leave off")
                assertEquals(labels, buttons.map { it.text.toString() })
                assertEquals(manager.notice(), notice.text.toString())
                assertTrue(notice.text.startsWith(ime.imeStrings.getString(R.string.history_notice)))
                assertTrue(manager.needsConsent())
                assertFalse(manager.getClipboardHistoryEnabled())
            }
            val button = buttons[if (enable) 0 else 1]
            unlocked = false
            button.performClick()
            assertTrue(manager.needsConsent())
            unlocked = true
            button.performClick()
            assertFalse(manager.needsConsent())
            assertEquals(enable, manager.getClipboardHistoryEnabled())
            assertEquals(id, manager.getHistoryEntries().single().id)
            assertEquals("기존 항목 42", store.rows().single().text)
        } finally {
            store.close()
        }
    }

    @Test fun partialNoticeReflowsInPlaceWithoutRetryingOrLosingHistory() {
        SettingsManager.setClipboardHistoryEnabled(app, false)
        val store = ClipboardTestStore(ime, "partial-labels.db")
        try {
            val readable = store.store("표시 항목", store.now, pinned = true)
            val body = "x".repeat(270_000)
            val hidden = store.store(body, store.now - 1)
            var attempts = 0
            val dao = ClipboardDao(store.database, beforeSlice = { id, _, _ ->
                if (id == hidden) {
                    attempts++
                    throw SQLiteBlobTooBigException()
                }
            })
            val publish = QueueExecutor()
            val history = ClipboardHistory(dao, store.worker, publish) { store.now }
            val manager = ClipboardHistoryManager(ime, { true }, history) { store.now }
            manager.onHistoryOpened()
            store.worker.runAll()
            publish.runAll()
            val panel = ClipboardHistoryView(ime, manager)
            val list = panel.descendants.filterIsInstance<RecyclerView>().single()
            val initial = attempts
            assertTrue(initial >= 2)
            assertEquals(300, ime.resources.displayMetrics.densityDpi)
            assertEquals(1.3f, ime.resources.configuration.fontScale, 0.01f)
            for (tag in listOf("ko", "en", "ko")) {
                select(tag)
                panel.refreshDisplayLanguage()
                measure(panel, (177 * ime.resources.displayMetrics.density).toInt())
                val text = if (tag == "ko") "읽지 못한 항목이 있습니다. 기록을 다시 열어 보세요."
                    else "Some items could not load. Reopen to retry."
                val notice = panel.descendants.filterIsInstance<TextView>().single {
                    it.visibility == View.VISIBLE && it.text.toString() == text
                }
                fun bounds(view: View) = android.graphics.Rect(0, 0, view.width, view.height).also {
                    panel.offsetDescendantRectToMyCoords(view, it)
                }
                val gap = bounds(list).top - bounds(notice).bottom
                assertTrue(list.visibility == View.VISIBLE && list.height > 0 && notice.height > 0 && gap >= 0)
                assertEquals(initial, attempts)
                assertEquals(0, store.worker.pending)
                assertEquals(readable, manager.getHistoryEntries().single().id)
                println("R6_CLIP tag=$tag width=${panel.width} height=${panel.height} gap=$gap list=${list.height}")
            }
            // Compare contents inside SQLite. Returning the whole 270 KB value would itself
            // exceed the small cursor window being simulated here.
            val ids = store.database.readableDatabase.rawQuery("SELECT ID FROM CLIPBOARD ORDER BY ID", null).use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getLong(0)) }
            }
            assertEquals(listOf(readable, hidden), ids)
            assertTrue(dao.matches(readable, "표시 항목"))
            assertTrue(dao.matches(hidden, body))
        } finally {
            store.close()
        }
    }
}
