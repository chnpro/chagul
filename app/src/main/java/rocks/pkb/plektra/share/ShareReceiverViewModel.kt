package rocks.pkb.plektra.share

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ShareAction {
    data class CopyToClipboard(val itemId: Int) : ShareAction
    data class SaveFiles(val forceDownloads: Boolean = false) : ShareAction
    data object SaveToGallery : ShareAction
}

data class ShareProgress(val action: ShareAction, val done: Int, val total: Int)

/** Keep the destination from this operation even if settings change before the toast. */
data class ShareCompletion(val action: ShareAction, val count: Int, val location: String?)

data class ShareUiState(
    val loading: Boolean = true,
    val payload: SharePayload = SharePayload(emptyList(), 0),
    val folder: ShareSettings.SaveFolder = ShareSettings.SaveFolder.Downloads,
    val galleryPath: String = "Pictures",
    val progress: ShareProgress? = null,
    val results: Map<Int, ShareItemResult> = emptyMap(),
    /** Set when the last run stopped early; already handled items keep their result. */
    val cancelled: Boolean = false,
    val completion: ShareCompletion? = null
) {
    internal fun targets(action: ShareAction): List<SharedItem> = when (action) {
        is ShareAction.CopyToClipboard -> payload.items.filter { it.id == action.itemId }
        is ShareAction.SaveFiles -> if (action.forceDownloads) {
            // Retrying in Downloads must not duplicate items that already reached the folder.
            payload.items.filter { results[it.id] !is ShareItemResult.Saved }
        } else {
            payload.items
        }
        ShareAction.SaveToGallery -> payload.items.filter { it is SharedItem.Stream && it.isImage }
    }

    internal fun completed(action: ShareAction, outcomes: List<ShareItemResult>): ShareUiState {
        val success = outcomes.isNotEmpty() && outcomes.none { it is ShareItemResult.Failed }
        return copy(
            progress = null,
            completion = if (success) ShareCompletion(
                action, outcomes.size, (outcomes.first() as? ShareItemResult.Saved)?.location
            ) else null
        )
    }

    val busy: Boolean get() = progress != null
    /** The chosen folder cannot take files right now, so Downloads is offered as a fallback. */
    val folderUnusable: Boolean get() =
        results.values.any {
            it is ShareItemResult.Failed &&
                (it.reason == ShareFailure.FolderAccessRevoked || it.reason == ShareFailure.FolderUnavailable)
        } || (folder as? ShareSettings.SaveFolder.Tree)?.usable == false
}

class ShareReceiverViewModel(application: Application) : AndroidViewModel(application) {
    var state by mutableStateOf(ShareUiState())
        private set

    private var loaded = false
    private var job: Job? = null
    private val context get() = getApplication<Application>()

    fun load(intent: Intent) {
        if (loaded) return
        loaded = true
        // Leftovers of a process that ended mid-save; runs beside the new share, never before it.
        viewModelScope.launch(Dispatchers.IO) { runCatching { ShareCleanupWorker.cleanUp(context) } }
        viewModelScope.launch {
            val payload = withContext(Dispatchers.IO) { ShareIntentParser.parse(context, intent) }
            state = state.copy(loading = false, payload = payload)
            refreshDestinations()
        }
    }

    /** Destinations may change in settings while this screen is open. */
    fun refreshDestinations() {
        viewModelScope.launch {
            val folder = withContext(Dispatchers.IO) { ShareSettings.saveFolder(context) }
            state = state.copy(
                folder = folder,
                galleryPath = ShareSettings.galleryRelativePath(context).trimEnd('/')
            )
        }
    }

    fun run(action: ShareAction) {
        if (state.busy || state.loading || state.completion != null) return
        val targets = state.targets(action)
        if (targets.isEmpty()) return
        state = state.copy(
            progress = ShareProgress(action, 0, targets.size),
            results = state.results - targets.map { it.id }.toSet(),
            cancelled = false
        )
        job = viewModelScope.launch {
            try {
                val folder = withContext(Dispatchers.IO) { ShareSettings.saveFolder(context) }
                state = state.copy(folder = folder)
                val outcomes = mutableListOf<ShareItemResult>()
                for ((index, item) in targets.withIndex()) {
                    val result = withContext(Dispatchers.IO) { perform(action, item, folder) }
                    outcomes += result
                    state = state.copy(
                        results = state.results + (item.id to result),
                        progress = ShareProgress(action, index + 1, targets.size)
                    )
                }
                state = state.completed(action, outcomes)
            } finally {
                if (state.busy) state = state.copy(progress = null, cancelled = true)
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    private suspend fun perform(
        action: ShareAction,
        item: SharedItem,
        folder: ShareSettings.SaveFolder
    ): ShareItemResult = when (action) {
        is ShareAction.CopyToClipboard -> ShareOperations.copyToClipboard(context, item)
        ShareAction.SaveToGallery -> ShareOperations.saveToGallery(context, item)
        is ShareAction.SaveFiles -> when {
            action.forceDownloads || folder is ShareSettings.SaveFolder.Downloads ->
                ShareOperations.saveToDownloads(context, item)
            folder is ShareSettings.SaveFolder.Tree -> ShareOperations.saveToFolder(
                context,
                item,
                folder.uri,
                folder.label
            )
            else -> ShareOperations.saveToDownloads(context, item)
        }
    }

    /** The main-thread UI consumes success before showing the toast and closing. */
    fun takeCompletion(): ShareCompletion? {
        val completion = state.completion ?: return null
        state = state.copy(completion = null)
        return completion
    }
}
