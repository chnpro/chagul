package rocks.pkb.plektra

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One pending operation per dialog. The caller retains its original file revision. */
@Composable
internal fun rememberInstallConfirmation(): suspend (String) -> Boolean {
    val mutex = remember { Mutex() }
    var pending by remember { mutableStateOf<Pair<String, CompletableDeferred<Boolean>>?>(null) }
    pending?.let { (name, answer) ->
        AlertDialog(
            onDismissRequest = { answer.complete(false) },
            text = {
                Text(stringResource(R.string.install_replace_question, name),
                    Modifier.verticalScroll(rememberScrollState()))
            },
            confirmButton = {
                TextButton(onClick = { answer.complete(true) }) { Text(stringResource(R.string.install_replace)) }
            },
            dismissButton = {
                TextButton(onClick = { answer.complete(false) }) { Text(stringResource(android.R.string.cancel)) }
            }
        )
    }
    return { name ->
        mutex.withLock {
            val answer = CompletableDeferred<Boolean>()
            pending = name to answer
            try { answer.await() } finally { pending = null }
        }
    }
}
