package rocks.pkb.plektra

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.res.stringResource
import android.view.ViewGroup
import android.widget.ImageView
import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import rocks.pkb.plektra.commands.CommandRegistry
import rocks.pkb.plektra.commands.CommandSourceId
import rocks.pkb.plektra.commands.CommandTarget

/** Closed and background pickers must not reload a list in response to package changes. */
@Composable
internal fun activeAppRevision(): Long? {
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    return if (state.isAtLeast(Lifecycle.State.RESUMED)) AppListHelper.revisions.collectAsState().value else null
}

/** Validate just the selected targets, including a package change racing the tap. */
internal fun canPickApps(context: Context, revision: Long?, packages: List<String>): Boolean =
    revision == AppListHelper.revision && packages.isNotEmpty() &&
        packages.all { AppListHelper.isLaunchable(context, it) } && revision == AppListHelper.revision

internal fun canPickCommand(context: Context, revision: Long?, command: CommandTarget): Boolean {
    if (command.source != CommandSourceId.Apps && command.source != CommandSourceId.AppActions) return true
    if (revision != AppListHelper.revision) return false
    val current = CommandRegistry(context).resolve(command.id) ?: return false
    return current.launch == command.launch && current.label == command.label && revision == AppListHelper.revision
}

/**
 * Dialog per selezionare un'app installata.
 */
@Composable
fun AppPickerDialog(
    onAppSelected: (InstalledApp) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    
    val revision = activeAppRevision()
    val installedApps = remember(context, revision) {
        if (revision == null) emptyList() else AppListHelper.getInstalledApps(context)
    }
    
    var searchQuery by remember { mutableStateOf("") }
    
    // Filtra le app in base alla query di ricerca
    val filteredApps = remember(installedApps, searchQuery) {
        if (searchQuery.isBlank()) {
            installedApps
        } else {
            installedApps.filter {
                it.appName.contains(searchQuery, ignoreCase = true) ||
                it.packageName.contains(searchQuery, ignoreCase = true)
            }
        }
    }
    
    Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false
        )
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f),
            shape = MaterialTheme.shapes.medium
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.app_picker_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.app_picker_cancel))
                    }
                }
                
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                
                // Campo di ricerca
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    placeholder = { Text(stringResource(R.string.app_picker_search_placeholder)) },
                    singleLine = true
                )
                
                // Lista delle app
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(filteredApps, key = { it.packageName }) { app ->
                        AppListItem(
                            app = app,
                            onClick = {
                                if (canPickApps(context, revision, listOf(app.packageName))) {
                                    onAppSelected(app)
                                }
                                onDismiss()
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Item della lista per un'app.
 */
@Composable
private fun AppListItem(
    app: InstalledApp,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Icona app usando AndroidView per visualizzare direttamente il Drawable
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    factory = { ctx ->
                        ImageView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                        }
                    },
                    update = { it.setImageDrawable(app.icon) },
                    modifier = Modifier.size(48.dp)
                )
            }
            
            // Nome app e package
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = app.appName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

