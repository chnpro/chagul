package rocks.pkb.plektra.backup

import android.media.MediaFormat
import android.net.Uri
import rocks.pkb.plektra.SettingsManager
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaExtractor
import org.robolectric.shadows.util.DataSource
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import rocks.pkb.plektra.Privacy

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SyntheticArchiveTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val prefs get() = SettingsManager.getPreferences(app)
    private val layouts get() = File(app.filesDir, "keyboard_layouts/settings-staging")

    @Before fun reset() {
        prefs.edit().clear().commit()
        Privacy.local(app).edit().clear().commit()
    }

    @After fun clean() {
        ShadowMediaExtractor.reset()
        DataSource.reset()
    }

    @Test fun minimalRoundTripHasOnlyPortableEntries() = runBlocking {
        prefs.edit().putString("custom_input_styles", "en:qwerty").commit()
        SettingsManager.setAutoSpaceAfterSuggestion(app, false)
        Privacy.local(app).edit().putBoolean("synthetic", true).commit()
        val staging = File(layouts, "transient.json").apply { parentFile!!.mkdirs(); writeText("{}") }
        val file = File.createTempFile("minimal", ".zip", app.cacheDir)
        val uri = Uri.fromFile(file)
        try {
            assertTrue(BackupManager.createBackup(app, uri) is BackupResult.Success)
            ZipFile(file).use { index ->
                val names = index.entries().asSequence().map { it.name }.toList()
                assertEquals(names.size, names.toSet().size)
                assertTrue("backup_meta.json" in names)
                assertTrue("prefs/plektra_prefs.json" in names)
                // The selected language exports a catalog reference, never a bundled dictionary.
                val manifest = "files/${DictionaryPackageBackup.MANIFEST}"
                assertTrue(manifest in names)
                val packs = index.getInputStream(index.getEntry(manifest)).bufferedReader().use {
                    JSONObject(it.readText()).getJSONArray("packs")
                }
                assertEquals(1, packs.length())
                assertEquals("en_base.dict", packs.getJSONObject(0).getString("filename"))
                val images = "theme-images/manifest.json"
                assertTrue(images in names)
                index.getInputStream(index.getEntry(images)).bufferedReader().use {
                    assertEquals(0, JSONObject(it.readText()).getJSONArray("images").length())
                }
                assertTrue(names.all { it == "backup_meta.json" || it == manifest || it == images ||
                    (it.startsWith("prefs/") && it.endsWith(".json") &&
                        BackupPreferenceContract.shouldExportPreferenceFile(it.removePrefix("prefs/").removeSuffix(".json"))) })
                assertFalse("prefs/privacy_local.json" in names)
            }
            SettingsManager.setAutoSpaceAfterSuggestion(app, true)
            val check = RestoreManager.inspect(app, uri) as RestoreInspectionResult.Success
            assertTrue(SettingsManager.getAutoSpaceAfterSuggestion(app))
            assertTrue(RestoreManager.restore(app, uri, inspection = check) is RestoreResult.Success)
            assertFalse(SettingsManager.getAutoSpaceAfterSuggestion(app))
            assertTrue(Privacy.local(app).getBoolean("synthetic", false))
        } finally {
            staging.delete()
            file.delete()
        }
    }

    @Test fun independentZipAndTruncationKeepConsentAndSelection() = runBlocking {
        val file = File.createTempFile("direct", ".zip", app.cacheDir)
        val uri = Uri.fromFile(file)
        try {
            val entries = JSONObject().put(Privacy.HISTORY, PreferenceValue.fromAny(true)!!.toJson())
                .put("long_press_threshold", PreferenceValue.fromAny(400L)!!.toJson())
            ZipOutputStream(file.outputStream()).use {
                it.putNextEntry(ZipEntry("prefs/plektra_prefs.json"))
                it.write(JSONObject().put("entries", entries).toString().toByteArray())
                it.closeEntry()
            }
            val inspected = RestoreManager.inspect(app, uri) as RestoreInspectionResult.Success
            assertTrue(RestoreManager.restore(app, uri, inspection = inspected) is RestoreResult.Success)
            assertEquals(400L, prefs.getLong("long_press_threshold", -1L))
            assertFalse(SettingsManager.getClipboardHistoryEnabled(app))
            prefs.edit().putString("keyboard_layout", "qwerty").commit()
            val original = prefs.all
            java.io.RandomAccessFile(file, "rw").use { it.setLength(it.length() - 22) }
            assertFalse(RestoreManager.inspect(app, uri) is RestoreInspectionResult.Success)
            assertFalse(RestoreManager.restore(app, uri) is RestoreResult.Success)
            assertEquals(original, prefs.all)
            assertFalse(SettingsManager.getClipboardHistoryEnabled(app))
        } finally { file.delete() }
    }

    @Test fun syntheticDictionarySurvivesRealZipWithoutBundledBase() = runBlocking {
        val source = File(app.filesDir, "${DictionaryPackageBackup.DIRECTORY}/zz_base.dict")
        val file = File.createTempFile("dictionary", ".zip", app.cacheDir)
        val uri = Uri.fromFile(file)
        try {
            source.parentFile!!.mkdirs()
            source.writeText("""{"normalizedIndex":{"test":[{"word":"Test","frequency":100,"source":0}]},"prefixCache":{}}""")
            val hash = DictionaryPackageBackup.hash(source)
            assertTrue(BackupManager.createBackup(app, uri) is BackupResult.Success)
            source.delete()
            val inspected = RestoreManager.inspect(app, uri) as RestoreInspectionResult.Success
            assertTrue(RestoreManager.restore(app, uri, inspection = inspected) is RestoreResult.Success)
            assertEquals(hash, DictionaryPackageBackup.hash(source))
        } finally { file.delete(); source.delete() }
    }

    @Test fun syntheticPcmPackRestoresAndFailedInstallRollsBack() {
        val folder = "typing_sounds/custom_pack"
        val input = File(app.cacheDir, "fixture")
        val target = File(app.filesDir, folder)
        val old = File(target, "normal/old.wav")
        val next = File(input, "$folder/normal/001.wav")
        val pcm = ByteArray(320)
        val wav = ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(16000).putInt(32000).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(pcm.size).put(pcm).array()
        try {
            old.parentFile!!.mkdirs()
            old.writeText("original")
            next.parentFile!!.mkdirs()
            next.writeBytes(wav)
            DataSource.setFileDescriptorTransform { _, _ -> "test://synthetic-pcm" }
            ShadowMediaExtractor.addTrack(DataSource.toDataSource("test://synthetic-pcm"),
                MediaFormat.createAudioFormat("audio/raw", 16000, 1), pcm)
            assertThrows(IOException::class.java) {
                FileBackupHelper.replaceTypingSoundPack(app.filesDir, app.cacheDir, input,
                    installStagedPack = { _, _ -> throw IOException("simulated") })
            }
            assertEquals("original", old.readText())
            assertFalse(File(target, "normal/001.wav").exists())
            FileBackupHelper.restoreFiles(app, input)
            assertFalse(old.exists())
            assertArrayEquals(wav, File(target, "normal/001.wav").readBytes())
        } finally {
            input.deleteRecursively()
            target.deleteRecursively()
        }
    }
}
