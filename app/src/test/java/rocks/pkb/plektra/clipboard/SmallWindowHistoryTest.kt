package rocks.pkb.plektra.clipboard

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.SettingsManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SmallWindowHistoryTest {
    @Test fun multiMegabyteUnicodeAndNulSurviveQueuedWriteAndRestart() {
        val app = RuntimeEnvironment.getApplication()
        val store = ClipboardTestStore(app, "small-window.db")
        val retention = ClipboardRetention(0, 30)
        val pinned = "\u0000" + "x😀ä".repeat(600_000) + "\u0000end"
        val copied = "€".repeat(1_500_000) + "😀"
        try {
            SettingsManager.setClipboardHistoryEnabled(app, true)
            store.store(pinned, store.now, pinned = true)
            val first = store.restart(chunkBytes = 4096)
            first.start(retention)
            store.settle()
            assertEquals(ClipboardHistory.LoadState.READY, first.snapshot.loadState)
            assertTrue(first.snapshot.entries.single().text == pinned)
            first.addClip(copied, store.now + 1, false, retention) {
                SettingsManager.getClipboardHistoryEnabled(app)
            }
            assertEquals(1, first.snapshot.entries.size)
            store.settle()
            assertEquals(2, first.snapshot.entries.size)
            val restarted = store.restart(chunkBytes = 4096)
            restarted.start(retention)
            store.settle()
            val entries = restarted.snapshot.entries
            assertEquals(2, entries.size)
            assertTrue(entries.single { it.isPinned }.text == pinned)
            assertTrue(entries.single { !it.isPinned }.text == copied)
        } finally {
            SettingsManager.setClipboardHistoryEnabled(app, false)
            store.close()
        }
    }
}
