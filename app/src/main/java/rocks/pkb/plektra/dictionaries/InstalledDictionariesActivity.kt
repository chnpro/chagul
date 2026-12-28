package rocks.pkb.plektra.dictionaries

import rocks.pkb.plektra.rememberInstallConfirmation
import rocks.pkb.plektra.core.InstallTarget
import rocks.pkb.plektra.core.TargetChanged
import rocks.pkb.plektra.inputmethod.DirectBootKeyboardConfig.Companion.SOURCE_LOCK

import rocks.pkb.plektra.PlektraSettingsHeader
import rocks.pkb.plektra.ExternalAccess
import rocks.pkb.plektra.PublicAccess
import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import rocks.pkb.plektra.LocalizedComponentActivity
import rocks.pkb.plektra.R
import rocks.pkb.plektra.ui.theme.PlektraTheme
import java.io.File
import java.util.Locale
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.provider.OpenableColumns
import kotlinx.serialization.SerializationException

/**
 * Activity that shows the list of serialized dictionaries bundled with the app
 * and available for download from the online repository.
 */
class InstalledDictionariesActivity : LocalizedComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PlektraTheme(settingsWindow = true) {
                InstalledDictionariesScreen(
                    modifier = androidx.compose.ui.Modifier.fillMaxSize(),
                    onBack = { finish() }
                )
            }
        }
    }
}

/**
 * Unified dictionary item that can represent both installed and available online dictionaries.
 */
internal data class UnifiedDictionaryItem(
    val languageCode: String,
    val displayName: String,
    val fileName: String,
    val isInstalled: Boolean,
    val source: DictionarySource,
    val onlineItem: DictionaryItem? = null,
    val downloadProgress: Pair<Long, Long>? = null,
    val isDownloading: Boolean = false
)

internal enum class DictionarySource {
    Asset,
    Imported,
    Online
}

@Composable
internal fun InstalledDictionariesScreen(
    modifier: Modifier = Modifier,
    access: ExternalAccess = PublicAccess,
    fetchCatalog: suspend () -> Result<DictionaryManifest> = { DictionaryRepositoryManager.fetchManifest() },
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var installedDictionaries by remember { mutableStateOf(loadSerializedDictionaries(context)) }
    var onlineManifest by remember { mutableStateOf<DictionaryManifest?>(runCatching { DictionaryRepositoryManager.offlineCatalog(context) }.getOrNull()) }
    var isLoadingManifest by remember { mutableStateOf(false) }
    var manifestError by remember { mutableStateOf<String?>(null) }
    var downloadingItems by remember { mutableStateOf<Set<String>>(emptySet()) }
    var downloadProgress by remember { mutableStateOf<Map<String, Pair<Long, Long>>>(emptyMap()) }
    var dictionaryToDelete by remember { mutableStateOf<Pair<UnifiedDictionaryItem, InstallTarget>?>(null) }
    
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    
    // Merge installed and online dictionaries
    val unifiedDictionaries = remember(installedDictionaries, onlineManifest, downloadingItems, downloadProgress, access) {
        // Keep the offline catalog for validation. A catalog entry is not an installed file.
        mergeDictionaries(installedDictionaries, onlineManifest.takeIf { access.repositories }, downloadingItems, downloadProgress)
    }
    
    val confirm = rememberInstallConfirmation()
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val result = importDictionaryFromSaf(context, uri, confirm)
                val message = when (result) {
                    is ImportResult.Success -> {
                        installedDictionaries = loadSerializedDictionaries(context)
                        context.getString(
                            R.string.installed_dictionaries_import_success,
                            result.fileName
                        )
                    }
                    ImportResult.Cancelled -> return@launch
                    ImportResult.Conflict -> context.getString(R.string.install_conflict)
                    is ImportResult.InvalidName -> context.getString(R.string.installed_dictionaries_import_invalid_name)
                    is ImportResult.InvalidFormat -> context.getString(R.string.installed_dictionaries_import_invalid_format)
                    is ImportResult.CopyError -> context.getString(R.string.installed_dictionaries_import_failed)
                    ImportResult.UnsupportedUri -> context.getString(R.string.installed_dictionaries_import_failed)
                }
                snackbarHostState.showSnackbar(message)
            }
        }
    }
    
    fun refreshManifest() {
        if (!access.repositories) return
        if (isLoadingManifest) return
        Log.d("InstalledDictionaries", "Refreshing manifest...")
        isLoadingManifest = true
        coroutineScope.launch {
            manifestError = null
            if (!access.repositories) return@launch
            fetchCatalog()
                .onSuccess { manifest ->
                    Log.d("InstalledDictionaries", "Manifest refreshed: ${manifest.items.size} items")
                    onlineManifest = manifest
                    isLoadingManifest = false
                }
                .onFailure { error ->
                    manifestError = error.message
                    isLoadingManifest = false
                    Log.e("InstalledDictionaries", "Failed to refresh manifest: ${error.message}", error)
                }
        }
    }
    
    fun downloadDictionary(item: DictionaryItem) {
        if (!access.repositories) return
        if (downloadingItems.contains(item.id)) return
        
        coroutineScope.launch {
            downloadingItems = downloadingItems + item.id
            downloadProgress = downloadProgress - item.id
            
            val result = DictionaryRepositoryManager.downloadDictionary(
                context = context,
                item = item,
                confirm = confirm,
                onProgress = { downloaded, total ->
                    downloadProgress = downloadProgress + (item.id to (downloaded to total))
                }
            )
            
            downloadingItems = downloadingItems - item.id
            downloadProgress = downloadProgress - item.id
            
            val message = when (result) {
                is DownloadResult.Success -> {
                    installedDictionaries = loadSerializedDictionaries(context)
                    context.getString(R.string.installed_dictionaries_download_success, item.name)
                }
                DownloadResult.Cancelled -> return@launch
                DownloadResult.Conflict -> context.getString(R.string.install_conflict)
                DownloadResult.NetworkError -> context.getString(R.string.installed_dictionaries_download_network_error)
                DownloadResult.InvalidFormat -> context.getString(R.string.installed_dictionaries_download_invalid_format)
                DownloadResult.HashMismatch -> context.getString(R.string.installed_dictionaries_download_hash_mismatch)
                DownloadResult.CopyError -> context.getString(R.string.installed_dictionaries_download_failed)
            }
            
            snackbarHostState.showSnackbar(message)
        }
    }
    
    fun uninstallDictionary(dictionary: UnifiedDictionaryItem, expected: InstallTarget) {
        coroutineScope.launch {
            val result = withContext(Dispatchers.IO) { deleteDictionaryFile(context, dictionary, expected) }
            val message = when (result) {
                is UninstallResult.Success -> {
                    installedDictionaries = loadSerializedDictionaries(context)
                    context.getString(R.string.installed_dictionaries_uninstall_success, dictionary.displayName)
                }
                UninstallResult.Conflict -> context.getString(R.string.install_conflict)
                UninstallResult.NotFound -> context.getString(R.string.installed_dictionaries_uninstall_not_found)
                UninstallResult.CannotDeleteAsset -> context.getString(R.string.installed_dictionaries_uninstall_cannot_delete_asset)
                UninstallResult.DeleteError -> context.getString(R.string.installed_dictionaries_uninstall_failed)
            }
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            PlektraSettingsHeader(
                title = stringResource(R.string.installed_dictionaries_title),
                onBack = onBack
            ) {
                if (isLoadingManifest) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.dp
                    )
                } else if (access.repositories) {
                    IconButton(onClick = { refreshManifest() }) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.installed_dictionaries_refresh)
                        )
                    }
                }
                IconButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = stringResource(R.string.installed_dictionaries_import)
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        if (unifiedDictionaries.isEmpty() && !isLoadingManifest) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.dictionary_offline),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (manifestError != null) {
                        Text(
                            text = stringResource(R.string.installed_dictionaries_manifest_error),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                item { Text(stringResource(if (installedDictionaries.isEmpty()) R.string.dictionary_offline else R.string.lookup_notice)) }
                items(unifiedDictionaries, key = { it.fileName }) { dictionary ->
                    UnifiedDictionaryItem(
                        dictionary = dictionary,
                        onDownload = { onlineItem ->
                            if (onlineItem != null) {
                                downloadDictionary(onlineItem)
                            }
                        },
                        onUninstall = { dict ->
                            coroutineScope.launch {
                                val plan = withContext(Dispatchers.IO) {
                                    runCatching {
                                        InstallTarget.capture(DictionaryFileInstaller.destination(context, dict.fileName))
                                    }.getOrNull()
                                }
                                if (plan?.exists == true) dictionaryToDelete = dict to plan
                                else snackbarHostState.showSnackbar(context.getString(R.string.install_conflict))
                            }
                        }
                    )
                }
            }
        }
    }
    
    // Uninstall confirmation dialog
    dictionaryToDelete?.let { (dictionary, expected) ->
        AlertDialog(
            onDismissRequest = { dictionaryToDelete = null },
            title = {
                Text(stringResource(R.string.installed_dictionaries_uninstall_confirm_title))
            },
            text = {
                Text(stringResource(R.string.installed_dictionaries_uninstall_confirm_message, dictionary.fileName))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        uninstallDictionary(dictionary, expected)
                        dictionaryToDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(stringResource(R.string.installed_dictionaries_uninstall))
                }
            },
            dismissButton = {
                TextButton(onClick = { dictionaryToDelete = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun UnifiedDictionaryItem(
    dictionary: UnifiedDictionaryItem,
    onDownload: (DictionaryItem?) -> Unit,
    onUninstall: (UnifiedDictionaryItem) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        tonalElevation = 2.dp,
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = dictionary.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                    Text(
                        text = stringResource(
                            R.string.installed_dictionaries_language_code,
                            dictionary.languageCode.uppercase(Locale.getDefault())
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    if (dictionary.onlineItem != null) {
                        Text(
                            text = stringResource(
                                R.string.installed_dictionaries_size,
                                DictionaryRepositoryManager.formatFileSize(dictionary.onlineItem.bytes)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (dictionary.isInstalled) {
                            Text(
                                text = stringResource(R.string.installed_dictionaries_installed_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (dictionary.source == DictionarySource.Imported) {
                            Text(
                                text = stringResource(R.string.installed_dictionaries_imported_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        if (dictionary.onlineItem != null && !dictionary.isInstalled) {
                            Text(
                                text = stringResource(R.string.installed_dictionaries_available_online),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                }

                if (dictionary.isDownloading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    // Uninstall button (only for imported/downloaded dictionaries, not assets)
                    if (dictionary.isInstalled && dictionary.source != DictionarySource.Asset) {
                        IconButton(
                            onClick = { onUninstall(dictionary) }
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.installed_dictionaries_uninstall),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    // Existing local files require confirmation against the captured revision.
                    if (dictionary.onlineItem != null) {
                        IconButton(onClick = { onDownload(dictionary.onlineItem) }) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = stringResource(R.string.installed_dictionaries_download)
                            )
                        }
                    }
                }
            }

            if (dictionary.isDownloading && dictionary.downloadProgress != null) {
                val (downloaded, total) = dictionary.downloadProgress
                val progress = if (total > 0) downloaded.toFloat() / total.toFloat() else 0f
                LinearProgressIndicator(progress = { progress })
            }
        }
    }
}

/**
 * Merges installed dictionaries with online available dictionaries.
 */
private fun mergeDictionaries(
    installed: List<InstalledDictionary>,
    onlineManifest: DictionaryManifest?,
    downloadingItems: Set<String>,
    downloadProgress: Map<String, Pair<Long, Long>>
): List<UnifiedDictionaryItem> {
    Log.d("InstalledDictionaries", "Merging dictionaries - Installed: ${installed.size}, Online: ${onlineManifest?.items?.size ?: 0}")
    val installedMap = installed.associateBy { it.fileName }
    val onlineMap = onlineManifest?.items?.associateBy { it.filename } ?: emptyMap()
    
    
    val allFileNames = (installedMap.keys + onlineMap.keys).distinct()
    
    return allFileNames.map { fileName ->
        val installed = installedMap[fileName]
        val online = onlineMap[fileName]
        
        val languageCode = installed?.languageCode 
            ?: online?.let { DictionaryRepositoryManager.extractLanguageCode(it.filename) }
            ?: fileName.removeSuffix("_base.dict").removeSuffix(".dict")
        
        val displayName = installed?.displayName
            ?: online?.name
            ?: getLanguageDisplayName(languageCode)
        
        UnifiedDictionaryItem(
            languageCode = languageCode,
            displayName = displayName,
            fileName = online?.filename ?: installed?.fileName ?: fileName,
            isInstalled = installed != null,
            source = installed?.source ?: DictionarySource.Online,
            onlineItem = online,
            downloadProgress = downloadProgress[online?.id],
            isDownloading = online?.id in downloadingItems
        )
    }.sortedBy { it.displayName.lowercase(Locale.getDefault()) }
}

private data class InstalledDictionary(
    val languageCode: String,
    val displayName: String,
    val fileName: String,
    val source: DictionarySource
)

private fun loadSerializedDictionaries(context: Context): List<InstalledDictionary> {
    return try {
        Log.d("InstalledDictionaries", "Loading installed dictionaries...")
        val assetFiles = context.assets
            .list("common/dictionaries_serialized")
            ?.filter { it.endsWith("_base.dict") }
            ?: emptyList()

        val importedDir = File(context.filesDir, "dictionaries_serialized/custom")
        val importedFiles = importedDir.listFiles { file ->
            file.isFile && file.name.endsWith(".dict", true)
        }?.map { it.name } ?: emptyList()

        val allFiles = (importedFiles.map { DictionarySource.Imported to it } +
                assetFiles.map { DictionarySource.Asset to it })
            .distinctBy { it.second }

        val result = allFiles.map { (source, fileName) ->
            val languageCode = fileName.removeSuffix("_base.dict").removeSuffix(".dict")
            InstalledDictionary(
                languageCode = languageCode,
                displayName = getLanguageDisplayName(languageCode),
                fileName = fileName,
                source = source
            )
        }.sortedBy { it.displayName.lowercase(Locale.getDefault()) }
        
        result
    } catch (e: Exception) {
        Log.e("InstalledDictionaries", "Error reading serialized dictionaries")
        emptyList()
    }
}

private sealed interface ImportResult {
    data class Success(val fileName: String) : ImportResult
    object Conflict : ImportResult
    object Cancelled : ImportResult
    object InvalidName : ImportResult
    object InvalidFormat : ImportResult
    object CopyError : ImportResult
    object UnsupportedUri : ImportResult
}

private sealed interface UninstallResult {
    data class Success(val fileName: String) : UninstallResult
    object Conflict : UninstallResult
    object NotFound : UninstallResult
    object CannotDeleteAsset : UninstallResult
    object DeleteError : UninstallResult
}

private suspend fun importDictionaryFromSaf(
    context: Context, uri: android.net.Uri, confirm: suspend (String) -> Boolean
): ImportResult {
    var installed: String? = null
    return try {
        val name = withContext(Dispatchers.IO) {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                val column = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (column >= 0 && it.moveToFirst()) it.getString(column) else null
            }
        } ?: return ImportResult.InvalidName
        if (!InstallTarget.validName(name) || !name.endsWith(".dict", true) || !name.contains("_base", true)) {
            return ImportResult.InvalidName
        }
        val target = withContext(Dispatchers.IO) {
            InstallTarget.capture(DictionaryFileInstaller.destination(context, name))
        }
        if (target.exists && !confirm(name)) return ImportResult.Cancelled
        withContext(Dispatchers.IO) {
            val job = currentCoroutineContext()
            context.contentResolver.openInputStream(uri)?.use { input ->
                DictionaryFileInstaller.install(input, target.file, emptySet(),
                    checkpoint = { job.ensureActive() }, expected = target, onReplaced = {
                        installed = name
                        DictionaryRepositoryManager.notifyDictionariesChanged(context.applicationContext)
                    })
            } ?: return@withContext ImportResult.CopyError
            ImportResult.Success(name)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        installed?.let { ImportResult.Success(it) } ?: when (e) {
            is TargetChanged -> ImportResult.Conflict
            is SerializationException -> ImportResult.InvalidFormat
            else -> ImportResult.CopyError
        }
    }
}

private fun deleteDictionaryFile(context: Context, dictionary: UnifiedDictionaryItem, expected: InstallTarget): UninstallResult {
    return try {
        // Cannot delete asset dictionaries
        if (dictionary.source == DictionarySource.Asset) {
            Log.w("InstalledDictionaries", "Cannot delete asset dictionary")
            return UninstallResult.CannotDeleteAsset
        }
        
        val dictFile = DictionaryFileInstaller.destination(context, dictionary.fileName)
        val deleted = synchronized(SOURCE_LOCK) {
            expected.verify(dictFile)
            if (!dictFile.isFile) return UninstallResult.NotFound
            dictFile.delete().also { if (it) InstallTarget.changed(dictFile) }
        }
        if (deleted) {
            runCatching { DictionaryRepositoryManager.notifyDictionariesChanged(context) }
            UninstallResult.Success(dictionary.fileName)
        } else {
            Log.e("InstalledDictionaries", "Failed to delete dictionary file")
            UninstallResult.DeleteError
        }
    } catch (_: TargetChanged) {
        UninstallResult.Conflict
    } catch (e: Exception) {
        Log.e("InstalledDictionaries", "Error deleting dictionary")
        UninstallResult.DeleteError
    }
}

private fun getLanguageDisplayName(languageCode: String): String {
    return try {
        val locale = Locale.forLanguageTag(languageCode)
        locale.getDisplayLanguage(locale).replaceFirstChar { char ->
            if (char.isLowerCase()) {
                char.titlecase(locale)
            } else {
                char.toString()
            }
        }
    } catch (e: Exception) {
        languageCode.uppercase(Locale.getDefault())
    }
}
