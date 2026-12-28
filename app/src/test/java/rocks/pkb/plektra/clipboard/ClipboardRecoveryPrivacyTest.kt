package rocks.pkb.plektra.clipboard

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.database.sqlite.SQLiteBlobTooBigException
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.BaseInputConnection
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import org.robolectric.util.ReflectionHelpers
import rocks.pkb.plektra.EditorSession
import rocks.pkb.plektra.R
import rocks.pkb.plektra.SettingsManager

/** Control the read, publication and editor transitions independently. All copy events are mocks. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ClipboardRecoveryPrivacyTest {
    private val clipboard = Mockito.mock(ClipboardManager::class.java)
    private lateinit var context: Context
    private lateinit var store: ClipboardTestStore
    private lateinit var manager: ClipboardHistoryManager
    private lateinit var history: ClipboardHistory
    private val publisher = QueueExecutor()
    private var unlocked = true
    private val body = "한😀\u0000".repeat(33_000)
    private val commits = mutableListOf<String>()
    private lateinit var input: BaseInputConnection
    private var largeId = -1L
    private var recoveries = 0
    private val visibleAtDelivery = mutableListOf<List<Long>>()

    @Before fun prepare() {
        context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun getSystemService(name: String): Any? =
                if (name == Context.CLIPBOARD_SERVICE) clipboard else super.getSystemService(name)
        }
        SettingsManager.setClipboardHistoryEnabled(context, true)
        SettingsManager.setClipboardRetentionTime(context, 0)
        SettingsManager.setSensitiveClipboardRetentionTime(context, 1)
        store = ClipboardTestStore(context, "recovery-privacy.db")
        input = object : BaseInputConnection(View(context), true) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                commits += text.toString()
                return true
            }
        }
        ShadowLog.clear()
    }

    @After fun close() {
        if (::manager.isInitialized) manager.onDestroy()
        EditorSession.active = null
        store.close()
        SettingsManager.setClipboardHistoryEnabled(context, false)
    }

    private fun bind(allowed: Boolean = true): EditorSession {
        val session = EditorSession(input, { true }, { allowed })
        EditorSession.active = session
        manager.editorChanged(session::canRecord)
        return session
    }

    private fun start(sensitive: Boolean = false, duringRetry: () -> Unit = {}) {
        largeId = store.store(body, store.now, sensitive = sensitive)
        val dao = ClipboardDao(store.database, beforeSlice = { id, offset, size ->
            if (id == largeId && offset == 1L) {
                if (size == 256 * 1024) throw SQLiteBlobTooBigException("synthetic size limit")
                assertEquals(4096, size)
                recoveries++
                duringRetry()
            }
        })
        history = ClipboardHistory(dao, store.worker, publisher) { store.now }
        manager = ClipboardHistoryManager(context, { unlocked }, history) { store.now }
        history.addListener { visibleAtDelivery += manager.getHistoryEntries().map { it.id } }
        bind()
        manager.onCreate()
    }

    private fun copy(text: String) {
        val clip = ClipData.newPlainText("fixture", text)
        store.now++
        ReflectionHelpers.callInstanceMethod<Unit>(
            clip.description, "setTimestamp",
            ReflectionHelpers.ClassParameter.from(Long::class.javaPrimitiveType, store.now)
        )
        Mockito.doReturn(clip).`when`(clipboard).primaryClip
        manager.onPrimaryClipChanged()
    }

    private fun finishWork() {
        store.worker.runAll()
        publisher.runAll()
        assertEquals(1, recoveries)
    }

    private fun verifyHidden() {
        assertTrue(visibleAtDelivery.isNotEmpty())
        assertTrue(visibleAtDelivery.all { largeId !in it })
        assertNull(manager.getHistoryEntryContent(largeId))
        manager.pasteEntry(largeId, input)
        assertTrue(commits.isEmpty())
    }

    private fun displays(view: View, value: String): Boolean {
        if (view.visibility != View.VISIBLE) return false
        if (view.contentDescription?.contains(value) == true || (view is TextView && view.text.contains(value))) return true
        return view is ViewGroup && (0 until view.childCount).any { displays(view.getChildAt(it), value) }
    }

    @Test fun lockDuringRecoveryHidesDelayedPublicationAndKeepsSensitivePreviewMasked() {
        start(sensitive = true) {
            unlocked = false
            manager.refreshAccessState()
        }
        copy("queued before lock")
        store.worker.runAll()
        assertTrue(visibleAtDelivery.isEmpty())
        publisher.runAll()
        verifyHidden()
        assertEquals(ClipboardHistoryManager.Status.LOCKED, manager.uiState().status)
        unlocked = true
        manager.refreshAccessState()
        finishWork()
        val recovered = manager.getHistoryEntries().single()
        assertTrue(recovered.text == body && recovered.isSensitive && !recovered.isPinned)
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible()
        val popup = ClipboardHistoryPopupView(activity.get(), manager)
        try {
            popup.show()
            val view = ReflectionHelpers.getField<View>(popup, "contentView")
            assertTrue(displays(view, context.getString(R.string.clipboard_sensitive_preview)))
            assertFalse(displays(view, body.take(20)))
            assertFalse(ShadowLog.getLogs().any { it.msg.contains(body.take(20)) })
        } finally {
            popup.dismiss()
            activity.pause().stop().destroy()
        }
    }

    @Test fun recoveryDoesNotExposeRowsOrCarryACopyIntoAProtectedOrEndedEditor() {
        start { bind(allowed = false) }
        copy("queued before editor switch")
        finishWork()
        verifyHidden()
        EditorSession.active = null
        manager.editorChanged { false }
        manager.onHistoryOpened()
        finishWork()
        verifyHidden()
        val session = bind()
        manager.onHistoryOpened()
        finishWork()
        assertTrue(manager.getHistoryEntries().single().text == body)
        session.beforePaste = { bind() }
        manager.pasteEntry(largeId, input)
        assertTrue(commits.isEmpty())
        manager.pasteEntry(largeId, input)
        assertTrue(commits.single() == body)
    }

    @Test fun consentChangeDuringRetryDropsWaitingCopiesWithoutDeletingHistoryOrBlockingExplicitPaste() {
        start {
            SettingsManager.setClipboardHistoryEnabled(context, false)
            SettingsManager.setClipboardHistoryEnabled(context, true)
        }
        copy("queued before opt-out")
        finishWork()
        assertTrue(manager.getHistoryEntries().single().text == body)
        SettingsManager.setClipboardHistoryEnabled(context, false)
        copy("while off")
        manager.pasteText("manual", input)
        finishWork()
        assertTrue(commits.single() == "manual")
        assertTrue(manager.getHistoryEntries().single().text == body)
        SettingsManager.setClipboardHistoryEnabled(context, true)
        copy("fresh after opt-in")
        finishWork()
        assertTrue(manager.getHistoryEntries().map { it.text } == listOf("fresh after opt-in", body))
    }

    @Test fun expiryDuringRetryNeverExposesTheRecoveredBodyEvenOnTheFirstDelivery() {
        val normal = store.store("ordinary", store.now - 1)
        start(sensitive = true) { store.now += 60_000 }
        finishWork()
        verifyHidden()
        assertEquals(normal, manager.getHistoryEntries().single().id)
        manager.onHistoryOpened()
        finishWork()
        assertEquals(normal, ClipboardDao(store.database, 4096).loadAll().single().id)
    }

    @Test fun aRecoveredItemExpiringDuringCompositionIsNotPasted() {
        start(sensitive = true)
        finishWork()
        assertTrue(manager.getHistoryEntryContent(largeId)?.text == body)
        EditorSession.active!!.beforePaste = { store.now += 60_000 }
        manager.pasteEntry(largeId, input)
        assertTrue(commits.isEmpty())
        assertNull(manager.getHistoryEntryContent(largeId))
    }

    @Test fun aDeletedItemCannotBePastedEvenIfTheNextInsertReusesItsId() {
        start()
        finishWork()
        EditorSession.active!!.beforePaste = {
            manager.removeEntry(largeId, force = true)
            copy("new value")
            finishWork()
        }
        manager.pasteEntry(largeId, input)
        assertTrue(commits.isEmpty())
        assertTrue(manager.getHistoryEntryContent(largeId)?.text == "new value")
        EditorSession.active!!.beforePaste = {}
        manager.pasteEntry(largeId, input)
        assertTrue(commits.single() == "new value")
    }
}
