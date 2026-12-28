package rocks.pkb.plektra.inputmethod

import android.content.Context
import android.content.Intent
import android.util.Log
import rocks.pkb.plektra.R
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.commands.CommandExecutor
import rocks.pkb.plektra.commands.CommandLaunchSpec
import rocks.pkb.plektra.commands.CommandKind
import rocks.pkb.plektra.commands.CommandRegistry
import rocks.pkb.plektra.commands.CommandSourceId
import rocks.pkb.plektra.commands.CommandTarget
import rocks.pkb.plektra.commands.PlektraCommandSource

/**
 * Controller for handling launcher shortcuts functionality.
 * Manages app launching, launcher detection, and shortcut assignment dialogs.
 */
class LauncherShortcutController(
    private val context: Context
) {
    companion object {
        private const val TAG = "PlektraInputMethod"
        private const val POWER_SHORTCUT_TIMEOUT_MS = 5000L // 5 secondi di timeout
    }

    
    // Stato per Power Shortcuts: SYM premuto per attivare shortcut
    private var powerShortcutSymPressed: Boolean = false
    private var powerShortcutTimeoutHandler: android.os.Handler? = null
    private var powerShortcutTimeoutRunnable: Runnable? = null
    private var powerShortcutToastRunnable: Runnable? = null
    
    // Stato per gestire nav mode durante power shortcuts
    private var navModeWasActive: Boolean = false
    private var exitNavModeCallback: (() -> Unit)? = null
    private var enterNavModeCallback: (() -> Unit)? = null

    /**
     * Verifica se il package corrente è un launcher.
     */
    fun isLauncher(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(packageName)
        return try {
            context.packageManager.queryIntentActivities(home, 0).any {
                it.activityInfo?.packageName == packageName
            }
        } catch (_: RuntimeException) {
            false
        }
    }

    private fun executeShortcutCommand(shortcut: SettingsManager.LauncherShortcut): Boolean {
        // Older saved forms contain one or several copies of the same package name.
        // Never fall back to a different target, or retry a rejected launch.
        val appId = shortcut.commandId?.takeIf { it.startsWith("app:") }?.removePrefix("app:")
        val spec = shortcut.commandLaunch as? CommandLaunchSpec.AppPackage
        if (spec != null || appId != null || shortcut.type == SettingsManager.LauncherShortcut.TYPE_APP) {
            if (shortcut.commandLaunch != null && spec == null) return false
            if (shortcut.commandId != null && appId == null) return false
            val name = spec?.packageName ?: appId ?: shortcut.packageName ?: return false
            if (listOfNotNull(spec?.packageName, appId, shortcut.packageName).any { it != name }) return false
            return CommandExecutor(context).execute(CommandLaunchSpec.AppPackage(name)).isSuccess
        }
        if (shortcut.commandId == PlektraCommandSource.COMMAND_QUICK_LAUNCHER) {
            return QuickLauncherOpener.open(context)
        }
        val command = shortcut.commandId?.let { CommandRegistry(context).resolve(it) }
            ?: shortcutToCommand(shortcut)
            ?: return false
        return CommandExecutor(context).execute(command).isSuccess
    }

    private fun shortcutToCommand(shortcut: SettingsManager.LauncherShortcut): CommandTarget? {
        val launch = shortcut.commandLaunch ?: return null
        return CommandTarget(
            id = shortcut.commandId ?: "legacy:${shortcut.type}:${shortcut.packageName ?: shortcut.action.orEmpty()}",
            source = shortcut.commandSource
                ?.let { CommandSourceId.fromStorageValue(it) }
                ?: CommandSourceId.Plektra,
            kind = runCatching {
                CommandKind.valueOf(shortcut.commandKind ?: "")
            }.getOrDefault(CommandKind.PlektraAction),
            label = shortcut.commandTitle ?: shortcut.appName ?: shortcut.packageName ?: "Shortcut",
            subtitle = shortcut.commandSubtitle,
            launch = launch
        )
    }
    
    /**
     * Handles launcher shortcuts when not in a text field.
     */
    fun handleLauncherShortcut(keyCode: Int): Boolean {
        val shortcut = SettingsManager.getLauncherShortcut(context, keyCode)
        if (shortcut == null) {
            showLauncherShortcutAssignmentDialog(keyCode)
            return true
        }
        return when (shortcut.type) {
            SettingsManager.LauncherShortcut.TYPE_APP,
            SettingsManager.LauncherShortcut.TYPE_COMMAND -> executeShortcutCommand(shortcut)
            SettingsManager.LauncherShortcut.TYPE_QUICK_LAUNCHER -> QuickLauncherOpener.open(context)
            else -> false
        }
    }

    /**
     * Mostra il dialog per assegnare un'app a un tasto.
     */
    private fun showLauncherShortcutAssignmentDialog(keyCode: Int) {
        try {
            val intent = Intent(context, LauncherShortcutAssignmentActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(LauncherShortcutAssignmentActivity.EXTRA_KEY_CODE, keyCode)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Errore nel mostrare il dialog di assegnazione")
        }
    }
    
    /**
     * Imposta i callback per gestire nav mode durante power shortcuts.
     */
    fun setNavModeCallbacks(
        exitNavMode: () -> Unit,
        enterNavMode: () -> Unit
    ) {
        exitNavModeCallback = exitNavMode
        enterNavModeCallback = enterNavMode
    }
    
    /**
     * Attiva o disattiva il Power Shortcut mode (SYM premuto).
     * Se già attivo, lo disattiva (edge case).
     * Restituisce true se il mode è stato attivato, false se disattivato.
     * @param isNavModeActive indica se nav mode è attivo quando SYM viene premuto
     */
    fun togglePowerShortcutMode(
        showToast: (String) -> Unit,
        isNavModeActive: Boolean = false
    ): Boolean {
        if (powerShortcutSymPressed) {
            // Edge case: se già attivo, disattivalo
            resetPowerShortcutMode()
            Log.d(TAG, "Power Shortcut mode disattivato da SYM")
            return false
        }
        
        // Salva se nav mode era attivo e disabilitalo se necessario
        navModeWasActive = isNavModeActive
        if (isNavModeActive) {
            exitNavModeCallback?.invoke()
            Log.d(TAG, "Nav mode disabilitato per attivare Power Shortcut")
        }
        
        // Attiva il mode
        powerShortcutSymPressed = true
        Log.d(TAG, "Power Shortcut mode attivato")
        
        // Cancella timeout precedente se esiste
        cancelPowerShortcutTimeout()
        
        // Imposta timeout per resettare automaticamente e mostra il toast solo se il chord non prosegue subito.
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val message = context.imeStrings.getString(R.string.power_shortcuts_press_key)
        powerShortcutToastRunnable = Runnable {
            if (powerShortcutSymPressed) {
                showToast(message)
            }
        }
        handler.postDelayed(powerShortcutToastRunnable!!, 500L)
        powerShortcutTimeoutRunnable = Runnable {
            resetPowerShortcutMode()
        }
        powerShortcutTimeoutHandler = handler
        handler.postDelayed(powerShortcutTimeoutRunnable!!, POWER_SHORTCUT_TIMEOUT_MS)
        
        return true
    }
    
    /**
     * Resetta il Power Shortcut mode.
     * Se nav mode era attivo prima, lo riabilita.
     */
    fun resetPowerShortcutMode() {
        if (powerShortcutSymPressed) {
            powerShortcutSymPressed = false
            cancelPowerShortcutTimeout()
            Log.d(TAG, "Power Shortcut mode resettato")
            
            // Se nav mode era attivo prima, riabilitalo
            if (navModeWasActive) {
                enterNavModeCallback?.invoke()
                navModeWasActive = false
                Log.d(TAG, "Nav mode riabilitato dopo Power Shortcut")
            }
        }
    }
    
    /**
     * Verifica se il Power Shortcut mode è attivo.
     */
    fun isPowerShortcutModeActive(): Boolean {
        return powerShortcutSymPressed
    }
    
    /**
     * Cancella il timeout del Power Shortcut mode.
     */
    private fun cancelPowerShortcutTimeout() {
        powerShortcutToastRunnable?.let { runnable ->
            powerShortcutTimeoutHandler?.removeCallbacks(runnable)
        }
        powerShortcutTimeoutRunnable?.let { runnable ->
            powerShortcutTimeoutHandler?.removeCallbacks(runnable)
        }
        powerShortcutToastRunnable = null
        powerShortcutTimeoutRunnable = null
        powerShortcutTimeoutHandler = null
    }

    /**
     * Handles power shortcuts when SYM was pressed first.
     * Riutilizza la logica esistente di handleLauncherShortcut.
     * Restituisce true se lo shortcut è stato gestito, false altrimenti.
     */
    fun handlePowerShortcut(keyCode: Int): Boolean {
        if (!isPowerShortcutModeActive()) {
            return false
        }
        
        // Reset del mode dopo l'uso
        resetPowerShortcutMode()
        
        // Riutilizza la logica esistente - stessa funzione, stesse assegnazioni
        return handleLauncherShortcut(keyCode)
    }
}
