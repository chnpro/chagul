package rocks.pkb.plektra.core

import rocks.pkb.plektra.inputmethod.DirectBootKeyboardConfig
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

private const val STAGING_PREFIX = "settings-"
private const val STAGING_SUFFIX = ".tmp"
private val preparedStagingDirectories = mutableSetOf<File>()

/** Publishes a complete file or throws before replacing the previous file. */
internal fun File.writeSettingsFileAtomically(write: (OutputStream) -> Unit) {
    val staging = prepareSettingsStagingDirectory()
    // The settings writer may sweep its own prefix concurrently in the shared sibling.
    val prefix = if (staging.parentFile == parentFile?.canonicalFile) STAGING_PREFIX else "restore-"
    val staged = File.createTempFile(prefix, STAGING_SUFFIX, staging)
    try {
        FileOutputStream(staged).use { output ->
            write(output)
            output.fd.sync()
        }
        Files.move(staged.toPath(), toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
        staged.delete()
    }
}

private fun File.prepareSettingsStagingDirectory(): File {
    val parent = requireNotNull(absoluteFile.parentFile).canonicalFile
    // Restore and rollback also write these files. Never sweep user directories
    // or stage under the recursively backed-up layout tree.
    if (parent.name == "keyboard_layouts" ||
        (parent.name == "custom" && parent.parentFile?.name == "dictionaries_serialized")) {
        val staging = File(requireNotNull(parent.parentFile), "settings-staging")
        check(staging.canonicalFile == staging && (staging.mkdir() || staging.isDirectory))
        return staging
    }
    val staging = File(parent, "settings-staging")
    synchronized(preparedStagingDirectories) {
        // All settings writers share the app process. Sweep before any writer can stage a file.
        if (staging !in preparedStagingDirectories) {
            if (!staging.mkdir() && !staging.isDirectory) {
                throw IOException("Could not create settings staging directory: $staging")
            }
            // Older builds staged directly in the parent directory.
            for (directory in listOf(staging, parent)) {
                directory.listFiles { file ->
                    file.isFile && file.name.startsWith(STAGING_PREFIX) && file.name.endsWith(STAGING_SUFFIX)
                }?.forEach { it.delete() }
            }
            preparedStagingDirectories += staging
        }
    }
    return staging
}

internal fun File.writeSettingsFileAtomically(text: String) =
    writeSettingsFileAtomically { it.write(text.toByteArray(Charsets.UTF_8)) }

internal fun initializeUserDefaultsFile(
    file: File,
    useEmptyFallback: Boolean = false,
    openAsset: () -> InputStream
) {
    // User words are not projected to Direct Boot, but restore shares this lock.
    synchronized(DirectBootKeyboardConfig.SOURCE_LOCK) {
        if (file.exists()) return
        val asset = try {
            openAsset()
        } catch (missing: FileNotFoundException) {
            if (!useEmptyFallback) throw missing
            file.writeSettingsFileAtomically("[]")
            return
        }
        asset.use { input ->
            file.writeSettingsFileAtomically { output -> input.copyTo(output) }
        }
    }
}
