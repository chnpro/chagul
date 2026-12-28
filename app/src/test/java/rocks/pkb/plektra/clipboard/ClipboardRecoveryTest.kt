package rocks.pkb.plektra.clipboard

import android.database.sqlite.SQLiteBlobTooBigException
import android.database.sqlite.SQLiteException
import android.view.View
import android.view.inputmethod.BaseInputConnection
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ClipboardRecoveryTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var store: ClipboardTestStore
    private val keep = ClipboardRetention(0, 30)
    private val normal = 262_144
    private val small = 4096
    private val body = "a".repeat(4095) + "😀" + "\u1100\u1161\u11A8한😀\u0000".repeat(16_000) + "끝"
    private val publisher = QueueExecutor()
    private val calls = mutableListOf<Triple<Long, Long, Int>>()
    private var inject: (Long, Long, Int) -> Unit = { _, _, _ -> }
    private lateinit var history: ClipboardHistory
    private lateinit var manager: ClipboardHistoryManager

    @Before fun setup() {
        SettingsManager.setClipboardRetentionTime(app, 0)
        SettingsManager.setSensitiveClipboardRetentionTime(app, 30)
        store = ClipboardTestStore(app, "limited-history.db")
        assertEquals(normal, ClipboardDao.TEXT_CHUNK_BYTES)
        assertTrue(body.toByteArray().size > normal)
    }

    @After fun finish() { store.close() }

    private fun open() {
        val dao = ClipboardDao(store.database, beforeSlice = { id, offset, count ->
            calls += Triple(id, offset, count)
            inject(id, offset, count)
        })
        history = ClipboardHistory(dao, store.worker, publisher) { store.now }
        manager = ClipboardHistoryManager(app, { true }, history) { store.now }
        manager.onHistoryOpened()
        assertEquals(ClipboardHistoryManager.Status.LOADING, manager.uiState().status)
        assertTrue(calls.isEmpty())
        settle()
    }

    private fun settle() {
        store.worker.runAll()
        publisher.runAll()
    }

    private fun add(text: String, age: Long, pin: Boolean = false, secret: Boolean = false) =
        ClipboardHistoryEntry(store.store(text, store.now - age, pin, secret), store.now - age, pin, text, secret)

    private fun visible(vararg expected: ClipboardHistoryEntry, partial: Boolean = false) {
        assertEquals(ClipboardHistoryManager.Status.READY, manager.uiState().status)
        assertEquals(partial, manager.uiState().hasUnreadable)
        assertEquals(partial, history.snapshot.hasUnreadable)
        assertTrue(manager.getHistoryEntries() == expected.toList())
        assertTrue(history.snapshot.entries == expected.toList())
        expected.forEach { assertTrue(manager.getHistoryEntryContent(it.id) == it) }
    }

    private fun restart(vararg expected: ClipboardHistoryEntry) {
        val reopened = store.restart(small)
        reopened.start(keep)
        store.settle()
        assertEquals(ClipboardHistory.LoadState.READY, reopened.snapshot.loadState)
        assertFalse(reopened.snapshot.hasUnreadable)
        assertTrue(reopened.snapshot.entries == expected.toList())
    }

    private fun failBoth() {
        inject = { _, offset, size ->
            if (size == normal || offset > 1) throw SQLiteBlobTooBigException()
        }
    }

    @Test fun smallRowsNeverEnterTheSliceReader() {
        val a = add("first\u0000", 3, true)
        val b = add("한", 2)
        val c = add("😀", 1)
        open()
        visible(a, c, b)
        assertTrue(calls.isEmpty())
    }

    @Test fun actualReopenedByteCountsAndPaths() {
        val a = add("\u0000" + "x😀ä".repeat(600_000) + "\u0000end", 1, true)
        val b = add("€".repeat(1_500_000) + "😀", 0)
        store.restart()
        val start = System.nanoTime()
        open()
        visible(a, b)
        for ((entry, length) in listOf(a to 4_200_005, b to 4_500_004)) {
            assertEquals(length, entry.text.toByteArray().size)
            val slices = calls.filter { it.first == entry.id }
            assertEquals(1L to normal, slices.first().let { it.second to it.third })
            val retry = slices.filter { it.third == small }
            val primary = slices.filter { it.third == normal }
            val used = if (retry.isEmpty()) normal else small
            val completed = if (retry.isEmpty()) primary else retry
            assertEquals((1L..length.toLong() step used.toLong()).toList(), completed.map { it.second })
            assertEquals(slices.size, retry.size + primary.size)
            println("R5_READ bytes=$length primary=${primary.size} retry=${retry.size} tail=${length - completed.last().second + 1} exact=true")
        }
        println("R5_READ pairMs=${(System.nanoTime() - start) / 1_000_000}")
    }

    @Test fun oneRestartOnlyForBAndExactLastSlice() {
        val a = add("a\u0000", 3, true)
        val b = add(body, 2)
        val c = add("c😀", 1)
        inject = { _, _, size -> if (size == normal) throw SQLiteBlobTooBigException() }
        open()
        visible(a, c, b)
        assertEquals(Triple(b.id, 1L, normal), calls.first())
        val offsets = 1L..body.toByteArray().size.toLong() step small.toLong()
        assertEquals(offsets.map { Triple(b.id, it, small) }, calls.drop(1))
        val preview = b.copy(text = "a".repeat(511) + "😀").preview("mask")
        assertEquals("a".repeat(511) + "...", preview)
        assertEquals("mask", b.copy(isSensitive = true).preview("mask"))
    }

    @Test fun failedRetryHidesOnlyBThroughEditsAndRestart() {
        val a = add("a\u0000", 3, true)
        val b = add(body, 2)
        val c = add("c😀", 1)
        failBoth()
        open()
        visible(a, c, partial = true)
        assertEquals(listOf(Triple(b.id, 1L, normal), Triple(b.id, 1L, small), Triple(b.id, 4097L, small)), calls)
        assertNull(manager.getHistoryEntryContent(b.id))
        val commits = mutableListOf<String>()
        val input = object : BaseInputConnection(View(app), true) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                commits += text.toString()
                return true
            }
        }
        manager.pasteEntry(b.id, input)
        manager.pasteEntry(a.id, input)
        assertTrue(commits == listOf(a.text))
        manager.toggleClipPinned(c.id)
        history.addClip("new", store.now + 1, false, keep)
        manager.removeEntry(a.id, force = true)
        settle()
        val pinned = c.copy(timeStamp = store.now, isPinned = true)
        val fresh = manager.getHistoryEntries().single { it.text == "new" }
        assertEquals(store.now + 1, fresh.timeStamp)
        visible(pinned, fresh, partial = true)
        assertEquals(3, calls.size)
        restart(pinned, fresh, b)
    }

    @Test fun explicitReopenRecoversOnlyCommittedState() {
        val a = add("a", 3)
        val b = add(body, 2)
        val c = add("c", 1)
        failBoth()
        open()
        visible(c, a, partial = true)
        manager.removeEntry(a.id)
        settle()
        visible(c, partial = true)
        inject = { _, _, size -> if (size == normal) throw SQLiteBlobTooBigException() }
        manager.onHistoryOpened()
        settle()
        visible(c, b)
        restart(c, b)
    }

    @Test fun hiddenPinnedDuplicateBecomesSensitiveWithoutBeingRepublished() {
        val b = add(body, 3, pin = true)
        failBoth()
        open()
        visible(partial = true)
        history.addClip(body, store.now, true, keep)
        history.addClip(body, store.now + 1, false, keep)
        settle()
        visible(partial = true)
        restart(b.copy(isSensitive = true, isPinned = false, timeStamp = store.now + 1))
    }

    @Test fun hiddenOnlyNonPinnedIsStillCleared() {
        val a = add("a", 2, true)
        add(body, 1)
        failBoth()
        open()
        visible(a, partial = true)
        history.clearNonPinned(keep)
        settle()
        visible(a)
        restart(a)
    }

    @Test fun hiddenExpiryAndReusedIdDoNotHideAFreshCopy() {
        val b = add(body, 0, secret = true)
        failBoth()
        open()
        visible(partial = true)
        store.now += 30 * 60_000L
        assertEquals(store.now, history.snapshot.nextExpiry)
        history.addClip("new", store.now, false, keep)
        settle()
        val fresh = ClipboardHistoryEntry(b.id, store.now, false, "new")
        visible(fresh)
        restart(fresh)
    }

    @Test fun deletionDuringRetryNeverRecreatesTheRow() {
        val a = add("a", 2)
        val c = add("c", 0)
        val b = add(body, 1)
        inject = { id, offset, size ->
            if (size == normal) throw SQLiteBlobTooBigException()
            if (offset == 4097L) ClipboardDao(store.database).delete(id)
        }
        open()
        assertTrue(manager.getHistoryEntries() == listOf(c, a))
        assertNull(manager.getHistoryEntryContent(b.id))
        visible(c, a)
        history.addClip("fresh", store.now + 1, false, keep)
        settle()
        val fresh = ClipboardHistoryEntry(b.id, store.now + 1, false, "fresh")
        visible(fresh, c, a)
        restart(fresh, c, a)
    }

    @Test fun sameLengthWriteDuringRetryCannotSpliceVersions() {
        val b = add(body, 1)
        val replacement = "z" + body.drop(1).dropLast(1) + "별"
        assertEquals(body.toByteArray().size, replacement.toByteArray().size)
        inject = { id, offset, size ->
            if (size == normal) throw SQLiteBlobTooBigException()
            if (offset == 4097L) store.database.writableDatabase.execSQL(
                "UPDATE CLIPBOARD SET TEXT = ? WHERE ID = ?", arrayOf(replacement, id)
            )
        }
        open()
        visible(partial = true)
        restart(b.copy(text = replacement))
    }

    @Test fun malformedBytesAreNotDecodedWithReplacementCharacters() {
        val a = add("a", 1)
        val b = add("b", 0)
        store.database.writableDatabase.execSQL("UPDATE CLIPBOARD SET TEXT=CAST(x'F09F' AS TEXT) WHERE ID = ${b.id}")
        open()
        visible(a, partial = true)
        store.database.readableDatabase.rawQuery("SELECT hex(TEXT) FROM CLIPBOARD WHERE ID = ${b.id}", null).use {
            assertTrue(it.moveToFirst())
            assertEquals("F09F", it.getString(0))
        }
    }

    @Test fun unrelatedFailureKeepsTheErrorStateAndBlocksWrites() {
        val a = add("a", 2)
        val b = add(body, 1)
        inject = { _, _, _ -> throw SQLiteException("synthetic non-size failure") }
        open()
        assertEquals(ClipboardHistoryManager.Status.ERROR, manager.uiState().status)
        history.addClip("ignored", store.now, false, keep)
        history.clearAll(keep)
        settle()
        assertEquals(listOf(Triple(b.id, 1L, normal)), calls)
        restart(b, a)
    }

    @Test fun committedClearSupersedesRecoveryStillWaitingForDelivery() {
        add(body, 1)
        val delivered = mutableListOf<ClipboardHistory.Snapshot>()
        inject = { _, offset, size ->
            if (size == normal) throw SQLiteBlobTooBigException()
            if (offset == 1L) {
                history.addListener { delivered += it }
                history.clearAll(keep)
            }
        }
        open()
        visible()
        assertTrue(delivered.isNotEmpty() && delivered.all { it.entries.isEmpty() })
        restart()
    }

    @Test fun overBudgetRowDoesNotStartAnUnboundedRetryOrBlockLaterRows() {
        val a = add("ordinary", 3)
        val db = store.database.writableDatabase
        val length = 16 * 1024 * 1024 + 1
        db.execSQL("INSERT INTO CLIPBOARD (TIMESTAMP,PINNED,TEXT) VALUES (?,0,CAST(zeroblob($length) AS TEXT))",
            arrayOf(store.now - 2))
        val c = add(body, 1)
        inject = { _, _, size -> if (size == normal) throw SQLiteBlobTooBigException() }
        open()
        visible(c, a, partial = true)
        assertEquals(1, calls.count { it.first != c.id })
        assertEquals(normal, calls.first().third)
        db.rawQuery("SELECT max(length(CAST(TEXT AS BLOB))) FROM CLIPBOARD", null).use {
            assertTrue(it.moveToFirst())
            assertEquals(length, it.getInt(0))
        }
    }

    @Test fun listingOverflowStillKeepsBothNeighbors() {
        val a = add("a", 3)
        val b = add("한\u0000😀".repeat(16_000), 2)
        val c = add("c", 1)
        assertTrue(b.text.toByteArray().size < normal)
        open()
        visible(c, b, a)
        println("R5_SCAN inlineRequery=${calls.isNotEmpty()} primary=${calls.count { it.third == normal }} retry=${calls.count { it.third == small }}")
    }

    @Test fun interruptedRetryStopsBeforeTheNextQuery() {
        val b = add(body, 1)
        val failure = java.util.concurrent.atomic.AtomicReference<Throwable>()
        val reader = Thread {
            try {
                ClipboardDao(store.database, beforeSlice = { id, offset, size ->
                    calls += Triple(id, offset, size)
                    if (size == normal) throw SQLiteBlobTooBigException()
                    Thread.currentThread().interrupt()
                }).loadAll()
            } catch (e: Exception) {
                failure.set(e)
            }
        }
        reader.start()
        reader.join(10_000)
        assertFalse(reader.isAlive)
        assertTrue(failure.get() is android.os.OperationCanceledException)
        assertEquals(listOf(Triple(b.id, 1L, normal), Triple(b.id, 1L, small)), calls)
        restart(b)
    }

    @Test fun hiddenProtectionSurvivesFailedUpdateAndExplicitOpen() {
        val b = add(body, 2, pin = true)
        failBoth()
        open()
        val db = store.database.writableDatabase
        db.execSQL("CREATE TRIGGER reject_flag BEFORE UPDATE ON CLIPBOARD BEGIN SELECT RAISE(ABORT,'no'); END")
        val failed = mutableListOf<ClipboardHistory.Operation>()
        history.addFailureListener { failed += it }
        history.addClip(body, store.now, true, keep)
        settle()
        assertEquals(listOf(ClipboardHistory.Operation.SAVE), failed)
        db.execSQL("DROP TRIGGER reject_flag")
        inject = { _, _, size -> if (size == normal) throw SQLiteBlobTooBigException() }
        manager.onHistoryOpened()
        settle()
        visible(partial = true)
        manager.onHistoryOpened()
        settle()
        visible(b.copy(isPinned = false, isSensitive = true))
        restart(b.copy(isPinned = false, isSensitive = true))
    }

    @Test fun partialNoticeAndHeaderLeaveRoomForReadableRows() {
        val worker = store.worker
        val main = QueueExecutor()
        val activity = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().visible()
        try {
            rocks.pkb.plektra.SettingsManager.setClipboardHistoryEnabled(app, true)
            val a = store.store("row-a", store.now - 3)
            val b = store.store("x".repeat(270000), store.now - 2)
            val c = store.store("row-c", store.now - 1)
            val dao = ClipboardDao(store.database, beforeSlice = { id, _, _ -> if (id == b) throw SQLiteBlobTooBigException() })
            val history = ClipboardHistory(dao, worker, main) { store.now }
            val manager = ClipboardHistoryManager(app, { true }, history) { store.now }
            val root = rocks.pkb.plektra.inputmethod.ui.ClipboardHistoryView(activity.get(), manager)
            activity.get().setContentView(root)
            fun children(view: View): List<View> = if (view is android.view.ViewGroup)
                listOf(view) + (0 until view.childCount).flatMap { children(view.getChildAt(it)) } else listOf(view)
            val all = children(root)
            val recycler = all.filterIsInstance<androidx.recyclerview.widget.RecyclerView>().single()
            fun rect(view: View) = android.graphics.Rect(0, 0, view.width, view.height).also {
                root.offsetDescendantRectToMyCoords(view, it)
            }
            val density = app.resources.displayMetrics.density
            fun layout(width: Int) {
                repeat(3) {
                    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                    root.measure(android.view.View.MeasureSpec.makeMeasureSpec((width*density).toInt(), android.view.View.MeasureSpec.EXACTLY),
                        android.view.View.MeasureSpec.makeMeasureSpec((177*density).toInt(), android.view.View.MeasureSpec.EXACTLY))
                    root.layout(0, 0, root.measuredWidth, root.measuredHeight)
                }
            }
            layout(360)
            worker.runAll()
            main.runAll()
            root.refresh()
            assertEquals(listOf(c,a), manager.getHistoryEntries().map { it.id })
            val notice = all.filterIsInstance<android.widget.TextView>().single {
                it.isShown && it.text == activity.get().getString(rocks.pkb.plektra.R.string.clipboard_partial_state)
            }
            for (width in listOf(360,320,280)) {
                layout(width)
                val gap = rect(recycler).top - rect(notice).bottom
                assertTrue(notice.height > 0 && recycler.isShown && recycler.height > 0 && gap >= 0)
                println("R5_HEADER width=$width gap=$gap remaining=${recycler.height}")
            }
            history.clearAll(keep)
            worker.runAll()
            main.runAll()
            root.refresh()
            layout(360)
            assertFalse(notice.isShown)
            assertFalse(recycler.isShown)
        } finally {
            activity.pause().stop().destroy()
            rocks.pkb.plektra.SettingsManager.setClipboardHistoryEnabled(app, false)
        }
    }
}
