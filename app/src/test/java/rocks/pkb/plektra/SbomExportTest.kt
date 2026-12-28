package rocks.pkb.plektra

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.inputmethod.DirectBootKeyboardConfig

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SbomExportTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before fun resetProviderCache() {
        FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }
            .let { (it.get(null) as MutableMap<*, *>).clear() }
    }

    private fun fixture(properties: Map<String, String> = BuildInfo.sbomProperties): ByteArray {
        val ref = "pkg:generic/${BuildConfig.APPLICATION_ID}@${BuildConfig.VERSION_NAME.replace("+", "%2B")}"
        val props = JSONArray()
        properties.forEach { (name, value) -> props.put(JSONObject().put("name", name).put("value", value)) }
        val component = JSONObject().put("type", "application").put("name", BuildConfig.PRODUCT_NAME)
            .put("version", BuildConfig.VERSION_NAME).put("purl", ref).put("bom-ref", ref).put("properties", props)
        val sample = JSONObject().put("type", "data").put("name", "한글").put("bom-ref", "fixture")
        val edges = JSONArray().put(JSONObject().put("ref", ref).put("dependsOn", JSONArray().put("fixture")))
            .put(JSONObject().put("ref", "fixture").put("dependsOn", JSONArray()))
        val bom = JSONObject().put("bomFormat", "CycloneDX").put("version", 1).put("specVersion", "1.6")
            .put("metadata", JSONObject().put("component", component))
            .put("components", JSONArray().put(sample)).put("dependencies", edges)
        return (bom.toString(2) + "\r\n").toByteArray()
    }

    @Test fun enabledOnlyForPackagedAssetAndNoFallbackToCache() {
        SbomExport.writeVerified(context.cacheDir, fixture())
        assertEquals(BuildConfig.SBOM_ENABLED, SbomExport.available(context))
        if (BuildConfig.SBOM_ENABLED) {
            val original = context.assets.open(SbomExport.FILE_NAME).use { it.readBytes() }
            val uri = requireNotNull(SbomExport.prepare(context).clipData!!.getItemAt(0).uri)
            assertArrayEquals(original, context.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
        } else {
            assertFalse(context.assets.list("")!!.contains(SbomExport.FILE_NAME))
            assertThrows(IllegalStateException::class.java) { SbomExport.prepare(context) }
        }
    }

    @Test fun directBootAllowlistDoesNotAcquireBuildOrExportState() {
        val schema = DirectBootKeyboardConfig::class.java.getDeclaredField("SNAPSHOT_SCHEMA")
            .apply { isAccessible = true }.get(null) as Map<*, *>
        assertEquals(rocks.pkb.plektra.publicBootKeys, schema.keys)
        assertFalse(DirectBootKeyboardConfig.isSnapshotKey("clicks_meta_button_mode"))
        assertFalse(DirectBootKeyboardConfig.isSnapshotKey("clipboard_history_enabled"))
        assertFalse(DirectBootKeyboardConfig.isSnapshotKey("privacy_local"))
        for (key in BuildInfo.debugFields().keys + BuildInfo.sbomProperties.keys) {
            assertFalse(DirectBootKeyboardConfig.isSnapshotKey(key))
        }
    }

    @Test fun readOnlySharePreservesBytesAndRepairsStaleFile() {
        val bytes = fixture()
        val stale = SbomExport.writeVerified(context.cacheDir, bytes)
        stale.writeText("old")
        val file = SbomExport.writeVerified(context.cacheDir, bytes)
        assertArrayEquals(bytes, file.readBytes())
        val intent = SbomExport.shareIntent(context, file)
        val uri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("application/json", intent.type)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
        assertEquals("${context.packageName}.fileprovider", uri.authority)
        assertEquals("content", uri.scheme)
        assertEquals("sbom", uri.pathSegments.first())
        assertEquals("plektra-sbom.cdx.json", uri.lastPathSegment)
        assertEquals(uri, intent.clipData!!.getItemAt(0).uri)
        val other = SbomExport.writeVerified(context.cacheDir, bytes + 32.toByte())
        assertFalse(file == other)
        assertArrayEquals(bytes, file.readBytes())
    }

    @Test fun wrongVariantVersionOrPrivateFieldsCannotReplaceGoodCache() {
        val original = fixture()
        val file = SbomExport.writeVerified(context.cacheDir, original)
        for (field in BuildInfo.sbomProperties.keys + "gitCommit") {
            val invalid = fixture(BuildInfo.sbomProperties + (field to "foreign"))
            assertThrows(IllegalArgumentException::class.java) { SbomExport.writeVerified(context.cacheDir, invalid) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            SbomExport.writeVerified(context.cacheDir, "{".toByteArray())
        }
        val dangling = JSONObject(original.decodeToString())
        dangling.getJSONArray("dependencies").getJSONObject(0).getJSONArray("dependsOn").put("missing")
        assertThrows(IllegalArgumentException::class.java) {
            SbomExport.writeVerified(context.cacheDir, dangling.toString().toByteArray())
        }
        assertArrayEquals(original, file.readBytes())
    }

    @Test fun failedCopyDoesNotProduceShareablePath() {
        val blocked = File.createTempFile("blocked", ".tmp", context.cacheDir)
        assertThrows(IllegalStateException::class.java) { SbomExport.writeVerified(blocked, fixture()) }
        assertTrue(blocked.isFile)
        assertTrue(context.getString(R.string.about_sbom_error).isNotBlank())
    }
}
