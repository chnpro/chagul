package rocks.pkb.plektra

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val licenses = listOf("GPL-3.0", "Apache-2.0", "OFL-1.1", "Unicode-3.0", "Unicode-3.0-CLDR")

// Only packaged files. Render text without a browser, network loader or link handlers.
@Composable
internal fun AboutDocuments() {
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    val privacy = stringResource(R.string.about_privacy_guide)
    val notices = stringResource(R.string.about_licenses)
    SettingsNavigationRow(title = privacy, icon = Icons.Filled.Description, onClick = { page = "privacy" })
    SettingsNavigationRow(title = notices, icon = Icons.Filled.Description, onClick = { page = "notices" })

    val current = page ?: return
    val korean = LocalConfiguration.current.locales[0].language == "ko"
    val path = when (current) {
        "privacy" -> if (korean) "common/privacy-ko.md" else "common/privacy.md"
        "notices" -> "common/third_party_notices.md"
        in licenses -> "common/licenses/$current.txt"
        else -> return
    }
    val title = when (current) {
        "privacy" -> privacy
        "notices" -> notices
        else -> current
    }
    val close = { page = if (current in licenses) "notices" else null }
    val assets = LocalContext.current.assets
    val error = stringResource(R.string.about_document_error)
    key(path) {
        val paragraphs by produceState<List<String>?>(null, assets) {
            value = withContext(Dispatchers.IO) {
                try {
                    assets.open(path).bufferedReader().use { it.readText() }
                        .split("\n\n").filter { it.isNotBlank() }
                } catch (_: IOException) {
                    listOf(error)
                }
            }
        }
        Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(vertical = 16.dp)) {
                        if (current == "notices") {
                            items(licenses) { id ->
                                SettingsNavigationRow(title = id, onClick = { page = id })
                            }
                        }
                        if (paragraphs == null) item { CircularProgressIndicator() }
                        items(paragraphs.orEmpty()) { text ->
                            if (current !in licenses && text.startsWith("#")) {
                                Text(text.trimStart('#', ' '), style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.semantics { heading() })
                            } else {
                                Text(text, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    TextButton(onClick = close) {
                        Text(stringResource(android.R.string.ok))
                    }
                }
            }
        }
    }
}
