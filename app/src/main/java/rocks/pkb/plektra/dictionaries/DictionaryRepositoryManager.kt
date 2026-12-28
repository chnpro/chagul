package rocks.pkb.plektra.dictionaries

import rocks.pkb.plektra.AppLocaleManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import rocks.pkb.plektra.core.InstallTarget
import rocks.pkb.plektra.core.TargetChanged

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.cbor.Cbor
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import rocks.pkb.plektra.ExternalAccess
import rocks.pkb.plektra.PublicAccess
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStream
import rocks.pkb.plektra.core.suggestions.DictionaryIndex

private const val TAG = "DictionaryRepositoryManager"
private const val MANIFEST_URL = "https://pkb.rocks/plektra-dict/dicts-manifest.json"
private val client by lazy { OkHttpClient() }

@Serializable
data class DictionaryManifest(
    @SerialName("schemaVersion") val schemaVersion: Int,
    @SerialName("generatedAt") val generatedAt: String,
    @SerialName("releaseTag") val releaseTag: String,
    @SerialName("items") val items: List<DictionaryItem>
)

@Serializable
data class DictionaryItem(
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

sealed class DownloadResult {
    data class Success(val fileName: String) : DownloadResult()
    object Conflict : DownloadResult()
    object Cancelled : DownloadResult()
    object NetworkError : DownloadResult()
    object InvalidFormat : DownloadResult()
    object HashMismatch : DownloadResult()
    object CopyError : DownloadResult()
}

object DictionaryRepositoryManager {
    val ACTION_DICTIONARIES_CHANGED = "${rocks.pkb.plektra.BuildConfig.APPLICATION_ID}.ACTION_DICTIONARIES_CHANGED"

    fun notifyDictionariesChanged(context: Context) {
        context.sendBroadcast(android.content.Intent(ACTION_DICTIONARIES_CHANGED).setPackage(context.packageName))
    }

    internal fun offered(item: DictionaryItem): Boolean =
        !AppLocaleManager.isFrench(item.languageTag) && !AppLocaleManager.isFrench(item.id) &&
            !AppLocaleManager.isFrench(item.filename.removeSuffix(".dict"))

    private fun DictionaryManifest.available() = copy(items = items.filter(::offered))

    fun offlineCatalog(context: Context): DictionaryManifest =
        context.assets.open("common/dictionary_catalog.json").bufferedReader().use {
            Json { ignoreUnknownKeys = true }.decodeFromString<DictionaryManifest>(it.readText()).available()
        }

    
    /**
     * Fetches the dictionary manifest from the online repository.
     */
    internal suspend fun fetchManifest(
        access: ExternalAccess = PublicAccess,
        calls: () -> okhttp3.Call.Factory = { client }
    ): Result<DictionaryManifest> = withContext(Dispatchers.IO) {
        if (!access.repositories) return@withContext Result.failure(IllegalStateException("Online catalogs unavailable"))
        try {
            Log.d(TAG, "Fetching manifest from: $MANIFEST_URL")
            val request = Request.Builder()
                .url(MANIFEST_URL)
                .header("Accept", "application/json")
                .build()
            
            check(access.repositories)
            val response = calls().newCall(request).execute()
            
            if (!response.isSuccessful) {
                Log.e(TAG, "Failed to fetch manifest: HTTP ${response.code}")
                return@withContext Result.failure(Exception("HTTP ${response.code}"))
            }
            
            val body = response.body?.string()
            if (body.isNullOrBlank()) {
                Log.e(TAG, "Empty manifest response")
                return@withContext Result.failure(Exception("Empty response"))
            }
            
            Log.d(TAG, "Manifest response received, size: ${body.length} bytes")
            val manifest = Json { ignoreUnknownKeys = true }.decodeFromString<DictionaryManifest>(body).available()
            Log.d(TAG, "Manifest parsed successfully. Found ${manifest.items.size} dictionaries: ${manifest.items.map { it.filename }.joinToString(", ")}")
            Result.success(manifest)
        } catch (e: SerializationException) {
            Log.e(TAG, "Failed to parse manifest", e)
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching manifest", e)
            Result.failure(e)
        }
    }
    
    /**
     * Downloads a dictionary from the repository and validates it.
     */
    internal suspend fun downloadDictionary(
        context: Context,
        item: DictionaryItem,
        confirm: suspend (String) -> Boolean = { false },
        access: ExternalAccess = PublicAccess,
        calls: () -> okhttp3.Call.Factory = { client },
        onProgress: ((Long, Long) -> Unit)? = null
    ): DownloadResult {
        if (!access.repositories) return DownloadResult.Cancelled
        if (!offered(item)) return DownloadResult.InvalidFormat
        var installed = false
        return try {
            if (!Regex("[a-z]{2,3}_base\\.dict").matches(item.filename)) return DownloadResult.InvalidFormat
            val target = withContext(Dispatchers.IO) {
                InstallTarget.capture(DictionaryFileInstaller.destination(context, item.filename))
            }
            if (target.exists && !confirm(item.filename)) return DownloadResult.Cancelled
            withContext(Dispatchers.IO) {
                val job = currentCoroutineContext()
                check(access.repositories)
                calls().newCall(Request.Builder().url(item.url).build()).execute().use { response ->
                    if (!response.isSuccessful) return@withContext DownloadResult.NetworkError
                    val body = response.body ?: return@withContext DownloadResult.NetworkError
                    DictionaryFileInstaller.install(body.byteStream(), target.file, emptySet(),
                        checkpoint = { job.ensureActive() }, expected = target, download = item,
                        progress = onProgress, onReplaced = {
                            installed = true
                            notifyDictionariesChanged(context.applicationContext)
                        })
                }
                DownloadResult.Success(item.filename)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            when {
                installed -> DownloadResult.Success(item.filename)
                e is TargetChanged -> DownloadResult.Conflict
                e is DictionaryFileInstaller.IntegrityFailure -> DownloadResult.HashMismatch
                e is SerializationException -> DownloadResult.InvalidFormat
                else -> DownloadResult.CopyError
            }
        }
    }

    /**
     * Validates that the stream contains a valid dictionary format.
     */
    @OptIn(ExperimentalSerializationApi::class)
    internal fun validateDictionaryStream(input: InputStream) {
        val bytes = input.readBytes()
        val isJson = bytes.isNotEmpty() && bytes[0] == '{'.code.toByte()
        if (isJson) {
            val json = Json { ignoreUnknownKeys = true }
            json.decodeFromString<DictionaryIndex>(bytes.decodeToString())
        } else {
            Cbor.decodeFromByteArray<DictionaryIndex>(bytes)
        }
    }
    
    /**
     * Formats file size in human-readable format.
     */
    fun formatFileSize(bytes: Long): String {
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1 -> "%.1f MB".format(mb)
            kb >= 1 -> "%.1f KB".format(kb)
            else -> "$bytes B"
        }
    }
    
    /**
     * Extracts language code from filename (e.g., "en_base.dict" -> "en").
     */
    fun extractLanguageCode(filename: String): String {
        return filename.removeSuffix("_base.dict").removeSuffix(".dict")
    }
}
