package rocks.pkb.plektra.backup

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import rocks.pkb.plektra.SettingsManager
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.util.zip.CRC32
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BackupDestinationTest {
    private val app: Context get() = RuntimeEnvironment.getApplication()
    private val uri = Uri.parse("content://backup.test/document/synthetic")
    private lateinit var target: File
    private lateinit var provider: Destination
    private val longBody = (1..500).joinToString { "sample-$it" }

    @Before fun prepare() {
        SettingsManager.getPreferences(app).edit().clear().commit()
        SettingsManager.setAppLanguageTag(app, "ko")
        target = File.createTempFile("synthetic", ".zip", app.cacheDir)
        provider = Destination(target)
        provider.attachInfo(app, ProviderInfo().apply { authority = uri.authority })
        ShadowContentResolver.registerProviderInternal(requireNotNull(uri.authority), provider)
    }

    @After fun cleanup() {
        target.delete()
    }

    private fun save(destination: Uri = uri): BackupResult =
        runBlocking { BackupManager.createBackup(app, destination) }

    private fun verify(body: String) {
        // These small, comment-free archives must end at the one EOCD record.
        val bytes = target.readBytes()
        val ends = (0..bytes.size - 4).filter { i ->
            bytes[i] == 0x50.toByte() && bytes[i + 1] == 0x4b.toByte() &&
                bytes[i + 2] == 5.toByte() && bytes[i + 3] == 6.toByte()
        }
        assertEquals(listOf(bytes.size - 22), ends)
        ZipFile(target).use { index ->
            for (entry in index.entries()) {
                val data = index.getInputStream(entry).use { it.readBytes() }
                assertEquals(entry.size, data.size.toLong())
                assertEquals(entry.crc, CRC32().apply { update(data) }.value)
            }
            val prefs = index.getInputStream(index.getEntry("prefs/plektra_prefs.json")).bufferedReader().use { it.readText() }
            val snippet = JSONObject(prefs).getJSONObject("entries").getJSONObject(SettingsManager.KEY_SNIPPETS)
            assertEquals(body, JSONObject(snippet.getString("value")).getString("demo"))
        }
        assertTrue(runBlocking { RestoreManager.inspect(app, Uri.fromFile(target)) } is RestoreInspectionResult.Success)
    }

    private fun cycle(destination: Uri) {
        var previous = 0L
        for (body in listOf(longBody, "small", longBody, "short")) {
            SettingsManager.saveSnippets(app, mapOf("demo" to body))
            val result = save(destination)
            println("scheme=${destination.scheme} source=${body.length} old=$previous new=${target.length()} result=${result.javaClass.simpleName}")
            assertTrue(result is BackupResult.Success)
            verify(body)
            if (body == longBody) assertTrue(target.length() > previous)
            else assertTrue(target.length() < previous)
            previous = target.length()
        }
    }

    @Test fun localFileShrinksAndGrowsOnRepeatedWrites() = cycle(Uri.fromFile(target))

    @Test fun providerRequiresExplicitTruncationAndReturnsValidArchives() {
        cycle(uri)
        assertEquals(List(4) { "wt" }, provider.writes)
    }

    @Test fun providerIgnoringTruncationCannotLeaveASuccessfulStaleTail() {
        provider.ignoreTruncate = true
        SettingsManager.saveSnippets(app, mapOf("demo" to longBody))
        assertTrue(save() is BackupResult.Success)
        val oldSize = target.length()
        SettingsManager.saveSnippets(app, mapOf("demo" to "short"))
        val result = save()
        println("ignored truncate old=$oldSize new=${target.length()} result=${result.javaClass.simpleName}")
        assertEquals(oldSize, target.length())
        assertTrue(result is BackupResult.Failure)
        assertEquals("ko", SettingsManager.getAppLanguageTag(app))
    }

    @Test fun sameLengthCorruptionOnPublicationIsRejected() {
        provider.damageOnRead = true
        assertTrue(save() is BackupResult.Failure)
        assertTrue(provider.damaged)
    }

    @Test fun unreadableDestinationCannotBeReportedAsVerified() {
        provider.denyRead = true
        assertTrue(save() is BackupResult.Failure)
    }

    @Test fun silentlyShortenedDocumentIsRejected() {
        provider.shortenOnRead = true
        assertTrue(save() is BackupResult.Failure)
        assertTrue(provider.damaged)
    }

    @Test fun refusedTruncationDoesNotRetryOrDeletePreviousDocument() {
        target.writeText("previous")
        provider.refuseWrite = true
        assertTrue(save() is BackupResult.Failure)
        assertEquals(listOf("wt"), provider.writes)
        assertEquals("previous", target.readText())
    }

    @Test fun writeAndCloseErrorsFailWithoutLeakingProviderDetails() {
        for (onClose in listOf(false, true)) {
            var failed = false
            shadowOf(app.contentResolver).registerOutputStream(uri, object : OutputStream() {
                override fun write(b: Int) {
                    if (!onClose) failWrite()
                }
                override fun close() {
                    if (onClose) failWrite()
                }
                private fun failWrite(): Nothing {
                    failed = true
                    throw IOException("private destination")
                }
            })
            val result = save()
            assertTrue(failed)
            assertTrue(result is BackupResult.Failure)
            assertFalse(result.toString().contains("private destination"))
        }
    }

    @Test fun archiveCreationFailureDoesNotOpenExistingDocument() {
        target.writeText("previous")
        // Only direct children are portable. Nested staging files do not count.
        val layouts = File(app.filesDir, "keyboard_layouts")
        val generated = mutableListOf<File>()
        try {
            layouts.mkdirs()
            repeat(ZipHelper.DEFAULT_ARCHIVE_LIMITS.maxEntries + 1) {
                generated += File.createTempFile("export-limit-", ".json", layouts).apply { writeText("{}") }
            }
            assertTrue(save() is BackupResult.Failure)
            assertTrue(provider.writes.isEmpty())
            assertEquals("previous", target.readText())
        } finally {
            generated.forEach { it.delete() }
        }
    }

    private class Destination(val file: File) : ContentProvider() {
        val writes = mutableListOf<String>()
        var ignoreTruncate = false
        var refuseWrite = false
        var denyRead = false
        var damageOnRead = false
        var shortenOnRead = false
        var damaged = false

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            if ('w' in mode) {
                writes += mode
                if (refuseWrite) throw FileNotFoundException("unsupported mode")
            } else {
                if (denyRead) throw SecurityException("no read permission")
                if ((damageOnRead || shortenOnRead) && !damaged) {
                    RandomAccessFile(file, "rw").use {
                        if (shortenOnRead) it.setLength(it.length() - 1) else it.writeInt(0)
                    }
                    damaged = true
                }
            }
            val effective = if (ignoreTruncate && mode == "wt") "w" else mode
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(effective))
        }

        override fun onCreate() = true
        override fun getType(uri: Uri) = "application/zip"
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?): Int = error("No deletion allowed")
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    }
}
