package rocks.pkb.plektra

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal object SbomExport {
    const val FILE_NAME = "plektra-sbom.cdx.json"

    fun available(context: Context): Boolean =
        BuildConfig.SBOM_ENABLED && runCatching { context.assets.open(FILE_NAME).use { it.read() >= 0 } }
            .getOrDefault(false)

    fun prepare(context: Context): Intent {
        check(BuildConfig.SBOM_ENABLED)
        val bytes = context.assets.open(FILE_NAME).use { it.readBytes() }
        return shareIntent(context, writeVerified(context.cacheDir, bytes))
    }

    // Never share a previous cache entry or reserialize the signed package's JSON.
    internal fun writeVerified(cache: File, bytes: ByteArray): File {
        val bom = Json.parseToJsonElement(bytes.decodeToString(throwOnInvalidSequence = true)).jsonObject
        require(bom["bomFormat"] == JsonPrimitive("CycloneDX") && bom["specVersion"] == JsonPrimitive("1.6"))
        require(bom["version"] == JsonPrimitive(1))
        val app = bom.getValue("metadata").jsonObject.getValue("component").jsonObject
        val ref = "pkg:generic/${BuildConfig.APPLICATION_ID}@${BuildConfig.VERSION_NAME.replace("+", "%2B")}"
        require(app["name"] == JsonPrimitive(BuildConfig.PRODUCT_NAME) && app["type"] == JsonPrimitive("application"))
        require(app["version"] == JsonPrimitive(BuildConfig.VERSION_NAME))
        require(app["bom-ref"] == JsonPrimitive(ref) && app["purl"] == JsonPrimitive(ref))
        val properties = app.getValue("properties").jsonArray
        val actual = properties.associate {
            it.jsonObject.getValue("name").jsonPrimitive.content to it.jsonObject.getValue("value")
        }
        require(properties.size == actual.size && actual == BuildInfo.sbomProperties.mapValues { JsonPrimitive(it.value) })
        val components = bom.getValue("components").jsonArray
        val ids = components.map { it.jsonObject.getValue("bom-ref").jsonPrimitive.content }.toSet()
        require(ids.isNotEmpty() && ids.size == components.size && ref !in ids)
        val edges = bom.getValue("dependencies").jsonArray
        require(edges.size == ids.size + 1 && edges.map { it.jsonObject.getValue("ref").jsonPrimitive.content }
            .toSet() == ids + ref)
        for (edge in edges) {
            require(edge.jsonObject.getValue("dependsOn").jsonArray.all { it.jsonPrimitive.content in ids })
        }

        // A receiver may open an older URI after an app update. Never reuse it for new bytes.
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val dir = File(cache, "sbom/$hash")
        check(dir.mkdirs() || dir.isDirectory)
        val target = File(dir, FILE_NAME)
        val temp = File.createTempFile("sbom-", ".tmp", cache)
        try {
            temp.writeBytes(bytes)
            check(temp.readBytes().contentEquals(bytes))
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            return target
        } finally {
            temp.delete()
        }
    }

    internal fun shareIntent(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(FILE_NAME, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
