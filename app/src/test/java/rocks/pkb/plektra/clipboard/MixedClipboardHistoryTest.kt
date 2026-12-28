package rocks.pkb.plektra.clipboard

import android.database.sqlite.SQLiteBlobTooBigException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Persistence checks only. ClipboardHistoryTest independently requires successful default reads.
 * Open the history without subscribing to, reading or clearing the system clipboard.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MixedClipboardHistoryTest {
    @Test fun mixedRowsSurvivePinnedReadAndRetry() {
        checkPersistence("020", "\u0000" + "x😀ä".repeat(600_000) + "\u0000end", 4_200_005, true)
    }

    @Test fun mixedRowsSurviveQueuedCopyReadAndRetry() {
        // A three-byte code point crosses both 4096 and 262144 byte boundaries.
        checkPersistence("021", "€".repeat(1_500_000) + "😀", 4_500_004, false)
    }

    private fun checkPersistence(tag: String, big: String, size: Int, pinned: Boolean) {
        val app = RuntimeEnvironment.getApplication()
        val store = ClipboardTestStore(app, "mixed-history-$tag.db")
        fun manager() = ClipboardHistoryManager(app, { true }, store.history) { store.now }
        fun openHistory(manager: ClipboardHistoryManager) {
            manager.onHistoryOpened()
            store.settle()
        }
        fun checkVisible(manager: ClipboardHistoryManager, expected: List<ClipboardHistoryEntry>) {
            assertEquals(ClipboardHistoryManager.Status.READY, manager.uiState().status)
            // Keep values out of assertion messages even on a mismatch.
            assertTrue(manager.getHistoryEntries() == expected)
            assertTrue(expected.all { manager.getHistoryEntryContent(it.id) == it })
        }
        fun small(text: String, time: Long) =
            ClipboardHistoryEntry(store.store(text, time), time, false, text)
        try {
            val now = store.now
            val older = small("a\u0000한", now - 3)
            val recent = small("✓😀".repeat(300) + "\u0000", now - 1)
            val initial = manager()
            openHistory(initial)
            checkVisible(initial, listOf(recent, older))
            val id = if (pinned) {
                store.store(big, now - 2, pinned = true)
            } else {
                store.history.addClip(big, now - 2, false, ClipboardRetention.fromSettings(app))
                assertEquals(2, initial.getHistorySize())
                store.settle()
                initial.getHistoryEntries().single { it.text == big }.id
            }
            val large = ClipboardHistoryEntry(id, now - 2, pinned, big)
            val expected = if (pinned) listOf(large, recent, older) else listOf(recent, large, older)
            if (!pinned) checkVisible(initial, expected)
            assertEquals(size, big.toByteArray().size)
            fun checkStored() {
                store.database.readableDatabase.rawQuery(
                    "SELECT ID, length(CAST(TEXT AS BLOB)) FROM CLIPBOARD", null
                ).use { cursor ->
                    val sizes = mutableMapOf<Long, Int>()
                    while (cursor.moveToNext()) sizes[cursor.getLong(0)] = cursor.getInt(1)
                    assertEquals(expected.associate { it.id to it.text.toByteArray().size }, sizes)
                }
            }
            checkStored()
            println("R4_CLIP $tag stored bytes=$size pinned=$pinned normalVisibleBefore=2")
            val states = mutableListOf<ClipboardHistory.LoadState>()
            store.restart().addListener { states.add(it.loadState) }
            checkStored()
            val reopened = manager()
            val readable = probeDefault(tag, store.database, large, expected)
            repeat(2) { attempt ->
                states.clear()
                openHistory(reopened)
                val found = expected.count { reopened.getHistoryEntryContent(it.id) != null }
                println("R4_CLIP $tag attempt=$attempt states=$states list=${reopened.getHistorySize()} byId=$found")
                if (readable) {
                    checkVisible(reopened, expected)
                } else {
                    assertEquals(ClipboardHistoryManager.Status.ERROR, reopened.uiState().status)
                    assertEquals(0, reopened.getHistorySize())
                    assertEquals(0, found)
                    if (attempt == 1) assertEquals(ClipboardHistory.LoadState.LOADING, states.first())
                }
                checkStored()
            }
            store.restart(chunkBytes = 4096)
            val control = manager()
            openHistory(control)
            checkVisible(control, expected)
            println("R4_CLIP $tag control=4096 list=3 byId=3 bytes/order/flags/content=exact")
        } finally {
            store.close()
        }
    }

    private fun probeDefault(
        tag: String,
        database: ClipboardDatabase,
        large: ClipboardHistoryEntry,
        expected: List<ClipboardHistoryEntry>
    ): Boolean {
        val chunk = ClipboardDao.TEXT_CHUNK_BYTES
        assertEquals(262_144, chunk)
        try {
            val loaded = ClipboardDao(database).loadAll()
            assertTrue(loaded.sorted() == expected)
            println("R4_CLIP $tag chunk=$chunk dao=exact")
            return true
        } catch (failure: SQLiteBlobTooBigException) {
            val frame = failure.stackTrace.first { it.className == ClipboardDao::class.java.name }
            assertEquals("readLargeText", frame.methodName)
            // Probe the offset separately. The DAO above ran with its production default.
            database.readableDatabase.rawQuery(
                "SELECT substr(CAST(TEXT AS BLOB), 1, $chunk) FROM CLIPBOARD WHERE ID = ${large.id}", null
            ).use { cursor ->
                try {
                    cursor.moveToFirst()
                    throw AssertionError("First slice did not reproduce the DAO overflow")
                } catch (_: SQLiteBlobTooBigException) {
                    println("R4_CLIP $tag chunk=$chunk dao=$frame firstOffset=1 moveToFirst=SQLiteBlobTooBigException")
                }
            }
            return false
        }
    }
}
