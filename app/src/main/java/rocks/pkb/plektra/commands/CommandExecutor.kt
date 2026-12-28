package rocks.pkb.plektra.commands

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import android.widget.Toast
import androidx.annotation.StringRes
import rocks.pkb.plektra.AppListHelper
import rocks.pkb.plektra.MainActivity
import rocks.pkb.plektra.R
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.SoftwareKeyboardModeActions
import rocks.pkb.plektra.core.NavModeController
import rocks.pkb.plektra.inputmethod.QuickLauncherActivity
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuRemoteProcess
import rocks.pkb.plektra.inputmethod.imeStrings

class CommandExecutor(
    private val context: Context,
    private val navModeController: NavModeController? = null,
    private val inputConnectionProvider: (() -> InputConnection?)? = null,
    private val showToast: Boolean = true
) {
    fun execute(command: CommandTarget): CommandExecutionResult {
        return execute(command.launch)
    }

    fun execute(launch: CommandLaunchSpec): CommandExecutionResult {
        return when (launch) {
            is CommandLaunchSpec.AppPackage -> launchPackage(launch.packageName)
            is CommandLaunchSpec.IntentUri -> startIntent(launch)
            is CommandLaunchSpec.InternalAction -> executeInternalAction(launch.actionId)
            is CommandLaunchSpec.NavAction -> executeNavAction(launch)
        }
    }

    private fun launchPackage(packageName: String): CommandExecutionResult {
        return try {
            val intent = AppListHelper.launchIntent(context, packageName)
                ?: return fail("Package not available", R.string.command_error_package)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            CommandExecutionResult.Success
        } catch (error: Exception) {
            Log.e(TAG, "App launch unavailable")
            fail("Could not open app", R.string.command_error_open_app)
        }
    }

    private fun startIntent(spec: CommandLaunchSpec.IntentUri): CommandExecutionResult {
        return try {
            val intent = Intent(spec.action, spec.data?.let(Uri::parse)).apply {
                spec.packageName?.let(::setPackage)
                spec.componentName?.let { component ->
                    val target = ComponentName.unflattenFromString(component)
                        ?: return fail("Invalid target", R.string.command_error_unavailable)
                    if (spec.packageName != null && spec.packageName != target.packageName) {
                        return fail("Invalid target", R.string.command_error_unavailable)
                    }
                    setComponent(target)
                }
                spec.categories.forEach(::addCategory)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (spec.flags.contains("clear_top")) addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                spec.flags
                    .mapNotNull { flag -> flag.split("=", limit = 2).takeIf { it.size == 2 } }
                    .forEach { (key, value) -> putExtra(key, value) }
            }
            if (intent.resolveActivity(context.packageManager) == null) {
                return fail("Command not available", R.string.command_error_unavailable)
            }
            context.startActivity(intent)
            CommandExecutionResult.Success
        } catch (error: SecurityException) {
            Log.e(TAG, "Security error starting command intent")
            fail("Command blocked", R.string.command_error_blocked)
        } catch (error: Exception) {
            Log.e(TAG, "Failed to start command intent")
            fail("Command failed", R.string.command_error_failed)
        }
    }

    private fun executeInternalAction(actionId: String): CommandExecutionResult {
        return when (actionId) {
            PlektraCommandSource.ACTION_OPEN_QUICK_LAUNCHER -> {
                try {
                    val intent = QuickLauncherActivity.createOpenIntent(context)
                    context.startActivity(intent)
                    CommandExecutionResult.Success
                } catch (error: Exception) {
                    Log.e(TAG, "Failed to open QuickLauncher")
                    fail("Could not open QuickLauncher", R.string.command_error_quick_launcher)
                }
            }
            PlektraCommandSource.ACTION_OPEN_MAIN_ACTIVITY -> {
                try {
                    val intent = Intent(context, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    CommandExecutionResult.Success
                } catch (error: Exception) {
                    Log.e(TAG, "Failed to open Plektra")
                    fail("Could not open ${rocks.pkb.plektra.BuildConfig.PRODUCT_NAME}", R.string.command_error_plektra)
                }
            }
            PlektraCommandSource.ACTION_TOGGLE_SOFTWARE_KEYBOARD_MODE -> toggleSoftwareKeyboardMode()
            DeviceControlCommandSource.ACTION_HOME_SCREEN -> goHome()
            DeviceControlCommandSource.ACTION_MEDIA_PLAY_PAUSE -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            DeviceControlCommandSource.ACTION_MEDIA_PREVIOUS -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            DeviceControlCommandSource.ACTION_MEDIA_NEXT -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
            DeviceControlCommandSource.ACTION_VOLUME_UP -> adjustVolume(AudioManager.ADJUST_RAISE)
            DeviceControlCommandSource.ACTION_VOLUME_DOWN -> adjustVolume(AudioManager.ADJUST_LOWER)
            DeviceControlCommandSource.ACTION_VOLUME_MUTE -> adjustVolume(AudioManager.ADJUST_TOGGLE_MUTE)
            DeviceControlCommandSource.ACTION_BRIGHTNESS_UP -> sendShellKeyEvent(KeyEvent.KEYCODE_BRIGHTNESS_UP)
            DeviceControlCommandSource.ACTION_BRIGHTNESS_DOWN -> sendShellKeyEvent(KeyEvent.KEYCODE_BRIGHTNESS_DOWN)
            DeviceControlCommandSource.ACTION_EXPAND_NOTIFICATIONS -> expandShade(quickSettings = false)
            DeviceControlCommandSource.ACTION_EXPAND_QUICK_SETTINGS -> expandShade(quickSettings = true)
            else -> fail("Unknown action", R.string.command_error_unknown)
        }
    }

    private fun goHome(): CommandExecutionResult {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            CommandExecutionResult.Success
        } catch (error: Exception) {
            Log.e(TAG, "Failed to go home")
            fail("Could not go home", R.string.command_error_home)
        }
    }

    private fun toggleSoftwareKeyboardMode(): CommandExecutionResult {
        val next = SoftwareKeyboardModeActions.toggleTemporaryMode(context)
        if (showToast && SettingsManager.getSoftwareKeyboardModeToggleToastsEnabled(context)) {
            val message = SoftwareKeyboardModeActions.labelFor(context, next)
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
        return CommandExecutionResult.Success
    }

    private fun dispatchMediaKey(keyCode: Int): CommandExecutionResult {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return fail("Audio unavailable", R.string.command_error_audio)
        val eventTime = SystemClock.uptimeMillis()
        audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0))
        audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0))
        return CommandExecutionResult.Success
    }

    private fun adjustVolume(direction: Int): CommandExecutionResult {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return fail("Audio unavailable", R.string.command_error_audio)
        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return CommandExecutionResult.Success
    }

    /**
     * Pull the shade down from a key. StatusBarManager's expand calls are hidden but reachable
     * with the EXPAND_STATUS_BAR permission, which is a normal one; when the platform refuses
     * the reflection, Shizuku's `cmd statusbar` does the same thing.
     */
    private fun expandShade(quickSettings: Boolean): CommandExecutionResult {
        val method = if (quickSettings) "expandSettingsPanel" else "expandNotificationsPanel"
        val direct = runCatching {
            val manager = context.getSystemService("statusbar") ?: return@runCatching false
            manager.javaClass.getMethod(method).invoke(manager)
            true
        }.getOrDefault(false)
        if (direct) return CommandExecutionResult.Success
        val verb = if (quickSettings) "expand-settings" else "expand-notifications"
        return runShizukuCommand(arrayOf("cmd", "statusbar", verb), unavailableReason = "Shade unavailable", unavailableMessage = R.string.command_error_shade)
    }

    private fun sendShellKeyEvent(keyCode: Int): CommandExecutionResult {
        return runShizukuCommand(
            arrayOf("input", "keyevent", keyCode.toString()),
            unavailableReason = "Shizuku required", unavailableMessage = R.string.command_error_shizuku
        )
    }

    /**
     * Runs a command through Shizuku. The process is spawned and awaited off the calling
     * thread (5 s limit, then the process is destroyed and its streams closed), so Success
     * only means the command was dispatched; a timeout or non-zero exit is logged rather
     * than reported to the caller.
     */
    private fun runShizukuCommand(command: Array<String>, unavailableReason: String, @StringRes unavailableMessage: Int): CommandExecutionResult {
        val shizukuAvailable = runCatching {
            Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (!shizukuAvailable) {
            return fail(unavailableReason, unavailableMessage)
        }
        shellExecutor.execute {
            try {
                val newProcessMethod = Shizuku::class.java.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java
                )
                newProcessMethod.isAccessible = true
                val process = newProcessMethod.invoke(null, command, null, null) as ShizukuRemoteProcess
                try {
                    // A hung process must not block every later command queued behind it.
                    if (process.waitForTimeout(SHELL_TIMEOUT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)) {
                        val exitCode = process.exitValue()
                        if (exitCode != 0) {
                            Log.w(TAG, "Shizuku command exited with $exitCode")
                        }
                    } else {
                        Log.w(TAG, "Shizuku command timed out after ${SHELL_TIMEOUT_SECONDS}s")
                    }
                } finally {
                    process.destroy()
                    runCatching { process.inputStream.close() }
                    runCatching { process.errorStream.close() }
                    runCatching { process.outputStream.close() }
                }
            } catch (error: Exception) {
                Log.e(TAG, "Shizuku command unavailable")
            }
        }
        return CommandExecutionResult.Success
    }

    private fun executeNavAction(launch: CommandLaunchSpec.NavAction): CommandExecutionResult {
        val controller = navModeController ?: return fail("Nav mode unavailable", R.string.command_error_nav)
        val inputConnection = inputConnectionProvider?.invoke() ?: return fail("No input context", R.string.command_error_input)
        return if (controller.executeMapping(launch.mappingType, launch.value, null, inputConnection)) {
            CommandExecutionResult.Success
        } else {
            fail("Nav action failed", R.string.command_error_nav_action)
        }
    }

    private fun fail(reason: String, @StringRes message: Int): CommandExecutionResult.Failed {
        if (showToast) {
            Toast.makeText(context, context.imeStrings.getString(message), Toast.LENGTH_SHORT).show()
        }
        return CommandExecutionResult.Failed(reason)
    }

    companion object {
        private val shellExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
        private const val SHELL_TIMEOUT_SECONDS = 5L
        private const val TAG = "CommandExecutor"
    }
}
