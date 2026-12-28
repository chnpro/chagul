package rocks.pkb.plektra.data.layout

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import rocks.pkb.plektra.core.InstallTarget

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString
import rocks.pkb.plektra.ExternalAccess
import rocks.pkb.plektra.PublicAccess
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

private const val TAG = "LayoutRepositoryManager"
private const val MANIFEST_URL = "https://pkb.rocks/plektra-dict/layouts-manifest.json"
private val httpClient by lazy { OkHttpClient() }

@Serializable
data class LayoutManifest(
    @SerialName("schemaVersion") val schemaVersion: Int,
    @SerialName("generatedAt") val generatedAt: String,
    @SerialName("releaseTag") val releaseTag: String,
    @SerialName("items") val items: List<LayoutItem>
)

@Serializable
data class LayoutItem(
    @SerialName("id") val id: String,
    @SerialName("filename") val filename: String,
    @SerialName("url") val url: String,
    @SerialName("bytes") val bytes: Long,
    @SerialName("sha256") val sha256: String,
    @SerialName("updatedAt") val updatedAt: String,
    @SerialName("name") val name: String,
    @SerialName("shortDescription") val shortDescription: String,
    @SerialName("languageTag") val languageTag: String
)

sealed class LayoutDownloadResult {
    data class Success(val layoutName: String) : LayoutDownloadResult()
    object Conflict : LayoutDownloadResult()
    object Cancelled : LayoutDownloadResult()
    object NetworkError : LayoutDownloadResult()
    object InvalidFormat : LayoutDownloadResult()
    object HashMismatch : LayoutDownloadResult()
    object CopyError : LayoutDownloadResult()
}

object LayoutRepositoryManager {
    internal suspend fun fetchManifest(
        access: ExternalAccess = PublicAccess,
        calls: () -> okhttp3.Call.Factory = { httpClient }
    ): Result<LayoutManifest> = withContext(Dispatchers.IO) {
        if (!access.repositories) return@withContext Result.failure(IllegalStateException("Online catalogs unavailable"))
        try {
            val request = Request.Builder()
                .url(MANIFEST_URL)
                .header("Accept", "application/json")
                .build()

            Log.d(TAG, "Fetching layout manifest from $MANIFEST_URL")
            check(access.repositories)
            val response = calls().newCall(request).execute()
            if (!response.isSuccessful) {
                Log.e(TAG, "Layout manifest request failed: HTTP ${response.code}")
                return@withContext Result.failure(Exception("HTTP ${response.code}"))
            }

            val body = response.body?.string()
            if (body.isNullOrBlank()) {
                Log.e(TAG, "Empty layout manifest response")
                return@withContext Result.failure(Exception("Empty response"))
            }

            val manifest = Json { ignoreUnknownKeys = true }.decodeFromString<LayoutManifest>(body)
            Log.d(TAG, "Parsed ${manifest.items.size} layout entries")
            Result.success(manifest)
        } catch (e: SerializationException) {
            Log.e(TAG, "Failed to parse layout manifest", e)
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching layout manifest", e)
            Result.failure(e)
        }
    }

    internal suspend fun downloadLayout(
        context: Context,
        item: LayoutItem,
        confirm: suspend (String) -> Boolean = { false },
        access: ExternalAccess = PublicAccess,
        calls: () -> okhttp3.Call.Factory = { httpClient },
        onProgress: ((Long, Long) -> Unit)? = null
    ): LayoutDownloadResult {
        if (!access.repositories) return LayoutDownloadResult.Cancelled
        val name = layoutNameFromFilename(item.filename)
        if (!item.filename.endsWith(".json") || !InstallTarget.validName(name)) {
            return LayoutDownloadResult.InvalidFormat
        }
        return try {
            val expected = withContext(Dispatchers.IO) { LayoutFileStore.installTarget(context, name) }
            if (expected.exists && !confirm(item.filename)) return LayoutDownloadResult.Cancelled
            withContext(Dispatchers.IO) {
                val job = currentCoroutineContext()
                val cache = InstallTarget.directory(context.cacheDir, "layout_downloads")
                withDownloadTempFile(cache) { temp ->
                    check(access.repositories)
                    calls().newCall(Request.Builder().url(item.url).build()).execute().use { response ->
                        if (!response.isSuccessful) return@withDownloadTempFile LayoutDownloadResult.NetworkError
                        val input = response.body?.byteStream()
                            ?: return@withDownloadTempFile LayoutDownloadResult.NetworkError
                        temp.outputStream().use { out ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            var total = 0L
                            while (true) {
                                job.ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                total += count
                                if (total > item.bytes) return@withDownloadTempFile LayoutDownloadResult.HashMismatch
                                out.write(buffer, 0, count)
                                onProgress?.invoke(total, item.bytes)
                            }
                        }
                    }
                    if (temp.length() != item.bytes || !calculateSHA256(temp).equals(item.sha256, true)) {
                        return@withDownloadTempFile LayoutDownloadResult.HashMismatch
                    }
                    job.ensureActive()
                    val result = LayoutFileStore.install(context, name, temp.readText(),
                        LayoutFileStore.LayoutConflictPolicy.REPLACE, expected) { job.ensureActive() }
                    when (result) {
                        is LayoutFileStore.LayoutImportResult.Success -> LayoutDownloadResult.Success(name)
                        is LayoutFileStore.LayoutImportResult.Failure -> when (result.error) {
                            LayoutFileStore.LayoutImportError.WRITE_FAILED -> LayoutDownloadResult.CopyError
                            LayoutFileStore.LayoutImportError.NAME_CONFLICT -> LayoutDownloadResult.Conflict
                            else -> LayoutDownloadResult.InvalidFormat
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            LayoutDownloadResult.CopyError
        }
    }

    internal fun <T> withDownloadTempFile(cacheDir: File, block: (File) -> T): T {
        val tempFile = File.createTempFile("layout-download-", ".tmp", cacheDir)
        return try {
            block(tempFile)
        } finally {
            if (tempFile.exists() && !tempFile.delete()) {
                Log.w(TAG, "Unable to delete layout download temp file: ${tempFile.name}")
            }
        }
    }

    fun calculateSHA256(file: File): String = InstallTarget.sha256(file)

    fun layoutNameFromFilename(filename: String): String {
        return filename.removeSuffix(".json")
    }

    fun formatFileSize(bytes: Long): String {
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1 -> "%.1f MB".format(mb)
            kb >= 1 -> "%.1f KB".format(kb)
            else -> "$bytes B"
        }
    }
}
