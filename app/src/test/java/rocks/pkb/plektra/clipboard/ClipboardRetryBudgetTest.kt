package rocks.pkb.plektra.clipboard

import android.database.sqlite.SQLiteBlobTooBigException
import android.os.OperationCanceledException
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsManager

/** Real SQLite rows, synthetic size failures. No subscription to the system clipboard. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ClipboardRetryBudgetTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val slice = 4096
    private val mib = 1024 * 1024
    private val retries = mutableMapOf<Long, Int>()
    private val primary = mutableListOf<Long>()
    private val publisher = QueueExecutor()
    private lateinit var store: ClipboardTestStore
    private lateinit var manager: ClipboardHistoryManager
    private var unlocked = true
    private var onRetry: (Long, Long) -> Unit = { _, _ -> }

    @Before fun prepare() {
        SettingsManager.setClipboardRetentionTime(app, 0)
        store = ClipboardTestStore(app, "retry-budget.db")
        val dao = ClipboardDao(store.database, beforeSlice = { id, offset, count ->
            if (count == 256 * 1024) {
                assertEquals(1L, offset)
                primary += id
                throw SQLiteBlobTooBigException()
            }
            assertEquals(slice, count)
            val seen = retries[id] ?: 0
            assertEquals(1L + seen * slice, offset)
            retries[id] = seen + 1
            onRetry(id, offset)
        })
        val history = ClipboardHistory(dao, store.worker, publisher) { store.now }
        manager = ClipboardHistoryManager(app, { unlocked }, history) { store.now }
    }

    @After fun close() = store.close()

    private fun add(text: String, age: Int, pinned: Boolean = false): ClipboardHistoryEntry {
        val time = store.now - age
        return ClipboardHistoryEntry(store.store(text, time, pinned), time, pinned, text)
    }

    private fun open() {
        primary.clear()
        retries.clear()
        manager.onHistoryOpened()
        settle()
    }

    private fun settle() {
        store.worker.runAll()
        publisher.runAll()
    }

    private fun visible(expected: List<ClipboardHistoryEntry>, partial: Boolean) {
        val ui = manager.uiState()
        assertEquals(ClipboardHistoryManager.Status.READY, ui.status)
        assertEquals(partial, ui.hasUnreadable)
        assertEquals(expected.map { it.id }, ui.entries.map { it.id })
        assertTrue(expected == ui.entries)
    }

    /** Independently compare each BLOB, including every hidden row, after closing the helper. */
    private fun stored(expected: List<ClipboardHistoryEntry>) {
        store.restart()
        val dao = ClipboardDao(store.database)
        store.database.readableDatabase.rawQuery(
            "SELECT ID, TIMESTAMP, PINNED, SENSITIVE FROM CLIPBOARD ORDER BY ID", null
        ).use { cursor ->
            for (entry in expected.sortedBy { it.id }) {
                assertTrue(cursor.moveToNext())
                assertEquals(entry.id, cursor.getLong(0))
                assertEquals(entry.timeStamp, cursor.getLong(1))
                assertEquals(entry.isPinned, cursor.getInt(2) != 0)
                assertEquals(entry.isSensitive, cursor.getInt(3) != 0)
            }
            assertFalse(cursor.moveToNext())
        }
        assertTrue(expected.all { dao.matches(it.id, it.text) })
    }

    @Test fun oneSliceRemainsAcrossRows() = boundary(mib - slice, 255)

    @Test fun finalSliceConsumesExactlySixteenMiB() = boundary(mib, 256)

    @Test fun oneByteOverSkipsTheRowWithoutSpendingTheBalance() = boundary(mib + 1, 0)

    private fun boundary(lastSize: Int, lastRetries: Int) {
        // The first 15 rows consume 3,840 retries. SQLite scan order is observed
        // separately from presentation order, which gives pins and recency priority.
        val prefix = List(15) { add(('a' + it).toString().repeat(mib), 10 + it) }
        val last = add("x".repeat(lastSize), 50, pinned = true)
        val next = add("y".repeat(mib), 6)
        val older = add("한글", 5)
        val pinned = add("고정", 40, pinned = true)
        val recent = add("new", 1)
        val all = prefix + listOf(last, next, older, pinned, recent)
        val hidden = if (lastRetries == 0) last else next
        fun checkBoundary() {
            open()
            assertEquals((prefix + last + next).map { it.id }, primary)
            assertTrue(prefix.all { retries[it.id] == 256 })
            assertEquals(lastRetries, retries[last.id] ?: 0)
            assertEquals(if (lastRetries == 0) 256 else 0, retries[next.id] ?: 0)
            val total = retries.values.sum()
            assertEquals(if (lastRetries == 255) 4095 else 4096, total)
            visible(all.filterNot { it.id == hidden.id }.sorted(), partial = true)
            assertNull(manager.getHistoryEntryContent(hidden.id))
            println("R6_BUDGET lastBytes=$lastSize lastRetries=$lastRetries total=$total hiddenPin=${hidden.isPinned}")
        }
        checkBoundary()
        if (lastRetries != 0) {
            stored(all)
            return
        }

        // The same pinned row is hidden again if scan order and budget are unchanged.
        unlocked = false
        assertTrue(manager.getHistoryEntries().isEmpty())
        manager.removeEntry(older.id)
        manager.onHistoryOpened()
        assertEquals(0, store.worker.pending)
        unlocked = true
        checkBoundary()

        // Deleting two visible rows in this fixture frees 512 retry slices.
        prefix.take(2).forEach { manager.removeEntry(it.id) }
        settle()
        val remaining = all.drop(2)
        open()
        assertEquals(257, retries[last.id])
        assertEquals(256, retries[next.id])
        assertEquals(3841, retries.values.sum())
        visible(remaining.sorted(), partial = false)
        stored(remaining)
    }

    @Test fun failedReservationKeepsItsShortTailAndCancellationPreservesAllBodies() {
        // Reserving 15 MiB minus one byte still costs 3,840 slices, even if
        // the second slice fails. Only the 256-slice row fits after it.
        val failed = add("f".repeat(15 * mib - 1), 5)
        val skipped = add("s".repeat(mib + 1), 4)
        val fits = add("t".repeat(mib), 3)
        val pinned = add("pin", 2, pinned = true)
        val tail = add("tail", 1)
        var cancel = true
        onRetry = { id, offset ->
            if (id == failed.id && offset == 4097L) throw SQLiteBlobTooBigException()
            if (id == fits.id && offset == 4097L && cancel) throw OperationCanceledException()
        }
        open()
        assertEquals(ClipboardHistoryManager.Status.ERROR, manager.uiState().status)
        assertTrue(manager.getHistoryEntries().isEmpty())
        assertEquals(mapOf(failed.id to 2, fits.id to 2), retries)
        cancel = false
        open()
        assertEquals(mapOf(failed.id to 2, fits.id to 256), retries)
        visible(listOf(pinned, tail, fits), partial = true)
        stored(listOf(failed, skipped, fits, pinned, tail))
    }
}
