package rocks.pkb.plektra.dictionaries

import android.content.Context
import rocks.pkb.plektra.core.InstallTarget
import rocks.pkb.plektra.inputmethod.DirectBootKeyboardConfig.Companion.SOURCE_LOCK

import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.io.File
import java.io.InputStream

/** Stage and validate before replacing a working file. Validation retains only
 * relevant personal-word keys, never a full expanded dictionary index.
 * [onReplaced] runs synchronously right after the replacement, without a
 * cancellation checkpoint in between, so the IME learns about every swap.
 */
internal object DictionaryFileInstaller {
    fun destination(context: Context, name: String): File {
        require(InstallTarget.validName(name) && name.endsWith(".dict", true))
        val dir = InstallTarget.directory(context.filesDir, "dictionaries_serialized/custom")
        return File(dir, name).also { require(it.canonicalFile == it) }
    }

    class IntegrityFailure : java.io.IOException()

    fun install(input: InputStream, target: File, personalKeys: Set<String>,
        checkpoint: () -> Unit = {},
        expected: InstallTarget = InstallTarget.capture(target),
        download: DictionaryItem? = null,
        progress: ((Long, Long) -> Unit)? = null,
        onReplaced: () -> Unit = {}): Set<String> {
        require(File(requireNotNull(target.absoluteFile.parentFile).canonicalFile, target.name) == expected.file)
        val staged = File.createTempFile("dictionary-import-", ".tmp", target.parentFile)
        try {
            FileOutputStream(staged).use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    checkpoint()
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (download != null) {
                        if (total > download.bytes) throw IntegrityFailure()
                        progress?.invoke(total, download.bytes)
                    }
                    output.write(buffer, 0, count)
                }
                output.fd.sync()
            }
            if (download != null && (staged.length() != download.bytes ||
                    !InstallTarget.sha256(staged).equals(download.sha256, true))) throw IntegrityFailure()
            checkpoint()
            val found = staged.inputStream().use { StreamingDictionaryValidator.validate(it, personalKeys, checkpoint = checkpoint) }
            synchronized(SOURCE_LOCK) {
                expected.verify(target)
                checkpoint()
                Files.move(staged.toPath(), expected.file.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                InstallTarget.changed(expected.file)
            }
            // Notification failures cannot undo an installed file.
            try { onReplaced() } catch (_: Exception) { android.util.Log.w("DictionaryInstall", "Refresh failed") }
            return found
        } finally {
            staged.delete()
        }
    }
}
