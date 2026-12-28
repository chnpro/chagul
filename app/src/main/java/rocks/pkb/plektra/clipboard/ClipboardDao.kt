package rocks.pkb.plektra.clipboard

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.database.sqlite.SQLiteBlobTooBigException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

/**
 * SQL access for clipboard history. Holds no history state; [ClipboardHistory] calls it
 * exclusively from its worker thread.
 *
 * @param textChunkBytes Largest text slice read through one cursor row. Keeps big clips
 *   below Android's CursorWindow limit without limiting how much text a clip may hold.
 */
internal class ClipboardDao(
    private val helper: SQLiteOpenHelper,
    private val textChunkBytes: Int = TEXT_CHUNK_BYTES,
    private val beforeSlice: ((id: Long, offset: Long, size: Int) -> Unit)? = null
) {
    private val db: SQLiteDatabase get() = helper.writableDatabase

    init { require(textChunkBytes > 0) }

    /**
     * Only complete rows are returned. The history worker keeps the separate metadata
     * of unavailable rows for retention and duplicate protection, never for display.
     * The transaction pins one SQLite connection and snapshot across all slices.
     */
    fun loadAll(unavailable: MutableList<ClipboardHistoryEntry> = ArrayList()): List<ClipboardHistoryEntry> =
        transaction {
            val db = db
            val charset = textCharset(db)
            val entries = ArrayList<ClipboardHistoryEntry>()
            val large = ArrayList<LargeRow>()
            try {
                scan(db, charset, entries, large, inline = true)
            } catch (_: SQLiteBlobTooBigException) {
                // A window may be smaller than even the inline threshold. Only then
                // repeat the scan without payloads and read each body separately.
                entries.clear()
                large.clear()
                scan(db, charset, entries, large, inline = false)
            }
            var remaining = MAX_RETRY_SLICES
            var changed = false
            for (original in large) {
                // Refresh later metadata only after a reentrant write.
                val row = if (changed) currentRow(db, original.metadata.id) ?: continue else original
                val text = try {
                    readLargeText(db, row, charset, textChunkBytes)
                } catch (_: SQLiteBlobTooBigException) {
                    // At most one restart, from byte one. Reserve the entire retry
                    // up front, including the last short slice, even on failure.
                    val count = (row.byteLength + RETRY_BYTES - 1) / RETRY_BYTES
                    if (textChunkBytes <= RETRY_BYTES || count > remaining) null
                    else {
                        remaining -= count.toInt()
                        try {
                            readLargeText(db, row, charset, RETRY_BYTES)
                        } catch (_: SQLiteBlobTooBigException) {
                            null
                        }
                    }
                }
                if (text != null) {
                    entries += row.metadata.copy(text = text)
                } else {
                    // A missing row must not mask a later insert reusing its ID.
                    val current = currentRow(db, row.metadata.id)
                    if (current?.changes != row.changes) changed = true
                    if (current != null) unavailable += current.metadata
                }
            }
            entries
        }

    private fun currentRow(db: SQLiteDatabase, id: Long): LargeRow? =
        db.rawQuery(
            "SELECT $COLUMN_TIMESTAMP, $COLUMN_PINNED, $COLUMN_SENSITIVE, length(CAST($COLUMN_TEXT AS BLOB)), " +
                "total_changes() FROM $TABLE WHERE $COLUMN_ID = ? AND $COLUMN_TEXT IS NOT NULL",
            arrayOf(id.toString())
        ).use {
            if (!it.moveToFirst()) null else LargeRow(
                ClipboardHistoryEntry(id, it.getLong(0), it.getInt(1) != 0, "", it.getInt(2) != 0),
                it.getLong(3), it.getLong(4)
            )
        }

    private fun scan(
        db: SQLiteDatabase,
        charset: Charset,
        entries: MutableList<ClipboardHistoryEntry>,
        large: MutableList<LargeRow>,
        inline: Boolean
    ) {
        val bytes = "CAST($COLUMN_TEXT AS BLOB)"
        val payload = if (inline) "CASE WHEN length($bytes) <= $textChunkBytes THEN $bytes END" else "NULL"
        db.rawQuery(
            "SELECT $COLUMN_ID, $COLUMN_TIMESTAMP, $COLUMN_PINNED, $COLUMN_SENSITIVE, " +
                "length($bytes), $payload, total_changes() FROM $TABLE WHERE $COLUMN_TEXT IS NOT NULL",
            null
        ).use {
            while (it.moveToNext()) {
                val metadata = ClipboardHistoryEntry(it.getLong(0), it.getLong(1), it.getInt(2) != 0, "", it.getInt(3) != 0)
                val length = it.getLong(4)
                val text = if (it.isNull(5)) null else decode(it.getBlob(5), length, charset)
                if (text == null) large += LargeRow(metadata, length, it.getLong(6))
                else entries += metadata.copy(text = text)
            }
        }
    }

    private fun readLargeText(db: SQLiteDatabase, row: LargeRow, charset: Charset, chunk: Int): String? {
        if (row.byteLength !in 0..Int.MAX_VALUE.toLong()) return null
        var bytes: ByteArray? = null
        var offset = 1L // substr() on a BLOB counts bytes and preserves embedded NULs.
        while (offset <= row.byteLength) {
            if (Thread.currentThread().isInterrupted) throw android.os.OperationCanceledException()
            val expected = minOf(chunk.toLong(), row.byteLength - offset + 1).toInt()
            beforeSlice?.invoke(row.metadata.id, offset, chunk)
            db.rawQuery(
                "SELECT substr(CAST($COLUMN_TEXT AS BLOB), $offset, $chunk), total_changes() " +
                    "FROM $TABLE WHERE $COLUMN_ID = ${row.metadata.id}",
                null
            ).use {
                // Other writers cannot interleave in this transaction. Reject a
                // reentrant write on our own connection, even for the same ID/size.
                if (!it.moveToFirst() || it.getLong(1) != row.changes || it.isNull(0)) return null
                val part = it.getBlob(0)
                if (part.size != expected) return null
                if (bytes == null) bytes = ByteArray(row.byteLength.toInt())
                part.copyInto(checkNotNull(bytes), (offset - 1).toInt())
            }
            offset += expected
        }
        return decode(bytes ?: ByteArray(0), row.byteLength, charset)
    }

    private fun decode(bytes: ByteArray, expected: Long, charset: Charset): String? {
        if (bytes.size.toLong() != expected) return null
        return try {
            charset.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }

    /** Compare in SQLite without returning a large value or embedding text in SQL. */
    fun matches(id: Long, text: String): Boolean {
        val db = db
        db.compileStatement(
            "SELECT count(*) FROM $TABLE WHERE $COLUMN_ID = ? AND CAST($COLUMN_TEXT AS BLOB) = ?"
        ).use {
            it.bindLong(1, id)
            it.bindBlob(2, text.toByteArray(textCharset(db)))
            return it.simpleQueryForLong() == 1L
        }
    }

    fun <T> transaction(block: () -> T): T {
        val db = db
        db.beginTransaction()
        try {
            val result = block()
            db.setTransactionSuccessful()
            return result
        } finally {
            db.endTransaction()
        }
    }

    fun insert(timestamp: Long, pinned: Boolean, text: String, sensitive: Boolean): Long {
        val cv = ContentValues().apply {
            put(COLUMN_TIMESTAMP, timestamp)
            put(COLUMN_PINNED, pinned)
            put(COLUMN_TEXT, text)
            put(COLUMN_SENSITIVE, sensitive)
        }
        return db.insertOrThrow(TABLE, null, cv)
    }

    fun updateFlags(entry: ClipboardHistoryEntry) {
        val cv = ContentValues().apply {
            put(COLUMN_TIMESTAMP, entry.timeStamp)
            put(COLUMN_PINNED, entry.isPinned)
            put(COLUMN_SENSITIVE, entry.isSensitive)
        }
        db.update(TABLE, cv, "$COLUMN_ID = ?", arrayOf(entry.id.toString()))
    }

    fun delete(id: Long) {
        db.delete(TABLE, "$COLUMN_ID = ?", arrayOf(id.toString()))
    }

    fun deleteAll() {
        db.delete(TABLE, null, null)
    }

    fun deleteNonPinned() {
        db.delete(TABLE, "$COLUMN_PINNED = 0", null)
    }

    fun deleteExpired(normalCutoff: Long, sensitiveCutoff: Long) {
        db.delete(
            TABLE,
            "($COLUMN_SENSITIVE != 0 AND $COLUMN_TIMESTAMP <= ?) OR " +
                "($COLUMN_SENSITIVE = 0 AND $COLUMN_PINNED = 0 AND $COLUMN_TIMESTAMP <= ?)",
            arrayOf(sensitiveCutoff.toString(), normalCutoff.toString())
        )
    }

    private fun textCharset(db: SQLiteDatabase): Charset {
        val encoding = db.rawQuery("PRAGMA encoding", null).use { if (it.moveToFirst()) it.getString(0) else null }
        return when (encoding?.uppercase()) {
            "UTF-16LE" -> Charsets.UTF_16LE
            "UTF-16BE" -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
    }

    private class LargeRow(val metadata: ClipboardHistoryEntry, val byteLength: Long, val changes: Long)

    companion object {
        const val TABLE = "CLIPBOARD"
        private const val COLUMN_ID = "ID"
        private const val COLUMN_TIMESTAMP = "TIMESTAMP"
        private const val COLUMN_PINNED = "PINNED"
        private const val COLUMN_TEXT = "TEXT"
        private const val COLUMN_SENSITIVE = "SENSITIVE"

        // Well below the default 2 MB CursorWindow, also when several rows share a window.
        const val TEXT_CHUNK_BYTES = 256 * 1024
        private const val RETRY_BYTES = 4096
        private const val MAX_RETRY_SLICES = 4096 // At most 16 MiB of additional payload per load.

        const val CREATE_TABLE = """
            CREATE TABLE $TABLE (
                $COLUMN_ID INTEGER PRIMARY KEY,
                $COLUMN_TIMESTAMP INTEGER NOT NULL,
                $COLUMN_PINNED TINYINT NOT NULL,
                $COLUMN_TEXT TEXT,
                $COLUMN_SENSITIVE TINYINT NOT NULL DEFAULT 0
            )
        """
    }
}
