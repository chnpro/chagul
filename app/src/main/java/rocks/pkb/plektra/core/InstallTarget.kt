package rocks.pkb.plektra.core

import rocks.pkb.plektra.inputmethod.DirectBootKeyboardConfig.Companion.SOURCE_LOCK
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime
import java.security.MessageDigest

internal class TargetChanged : IOException()

/** Short local transactions share the restore lock. No network or UI wait holds it.
 * A generation catches even remove/recreate with identical bytes and a reused inode.
 */
internal data class InstallTarget private constructor(
    val file: File,
    private val generation: Long,
    private val key: Any?,
    private val modified: FileTime?,
    private val digest: String?
) {
    val exists get() = digest != null

    fun verify(destination: File) {
        check(Thread.holdsLock(SOURCE_LOCK))
        if (this != capture(destination)) throw TargetChanged()
    }

    companion object {
        private val generations = mutableMapOf<File, Long>()

        fun changed(file: File) = synchronized(SOURCE_LOCK) {
            val path = file.absoluteFile
            generations[path] = (generations[path] ?: 0L) + 1
        }

        fun capture(file: File): InstallTarget = synchronized(SOURCE_LOCK) {
            val path = File(requireNotNull(file.absoluteFile.parentFile).canonicalFile, file.name)
            require(file.canonicalFile == path)
            val revision = generations[path] ?: 0L
            val attrs = try {
                Files.readAttributes(path.toPath(), BasicFileAttributes::class.java, NOFOLLOW_LINKS)
            } catch (_: NoSuchFileException) {
                return@synchronized InstallTarget(path, revision, null, null, null)
            }
            require(attrs.isRegularFile)
            InstallTarget(path, revision, attrs.fileKey(), attrs.lastModifiedTime(), sha256(path))
        }

        fun sha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    md.update(buffer, 0, count)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }

        fun validName(name: String) = name.isNotBlank() && name != "." && name != ".." &&
            name.none { it == '/' || it == '\\' || it.isISOControl() ||
                it.category in setOf(CharCategory.FORMAT, CharCategory.LINE_SEPARATOR, CharCategory.PARAGRAPH_SEPARATOR) }

        fun directory(root: File, relative: String): File {
            val dir = File(root.canonicalFile, relative)
            require(dir.canonicalFile == dir && (dir.mkdirs() || dir.isDirectory))
            return dir
        }
    }
}
