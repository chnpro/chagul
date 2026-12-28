package rocks.pkb.plektra.backup

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object ZipHelper {
    // Private dictionary packs are embedded, while known repository packs remain references.
    internal val DEFAULT_ARCHIVE_LIMITS = ArchiveLimits(
        maxEntries = 1_024,
        maxEntryBytes = 64L * 1024L * 1024L,
        maxTotalBytes = 512L * 1024L * 1024L
    )

    internal data class ArchiveLimits(
        val maxEntries: Int,
        val maxEntryBytes: Long,
        val maxTotalBytes: Long
    )

    fun zip(sourceDir: File, outputStream: OutputStream) {
        zipWithLimits(sourceDir, outputStream, DEFAULT_ARCHIVE_LIMITS)
    }

    internal fun zipWithLimits(
        sourceDir: File,
        outputStream: OutputStream,
        limits: ArchiveLimits
    ) {
        ZipOutputStream(BufferedOutputStream(outputStream)).use { zipOut ->
            val basePath = sourceDir.toPath()
            var entryCount = 0
            var totalBytes = 0L
            sourceDir.walkTopDown()
                .filter { it.isFile }
                .forEach { file ->
                    entryCount += 1
                    if (entryCount > limits.maxEntries) {
                        throw IllegalStateException("Refusing to create archive with too many entries")
                    }
                    val relative = basePath.relativize(file.toPath()).toString().replace("\\", "/")
                    val entry = ZipEntry(relative)
                    zipOut.putNextEntry(entry)
                    file.inputStream().use { input ->
                        totalBytes = copyWithLimits(
                            input = input,
                            output = zipOut,
                            initialTotalBytes = totalBytes,
                            limits = limits,
                            entryLimitMessage = "Refusing to create archive entry above size limit",
                            totalLimitMessage = "Refusing to create archive above total size limit"
                        )
                    }
                    zipOut.closeEntry()
                }
        }
    }

    fun unzip(inputStream: InputStream, targetDir: File) {
        extractChecked(inputStream, targetDir)
    }

    internal fun unzipWithLimits(
        inputStream: InputStream,
        targetDir: File,
        limits: ArchiveLimits
    ) {
        extractChecked(inputStream, targetDir, limits)
    }

    // A ZipInputStream alone treats EOF between members as a successful partial archive.
    // Stage once in the private working directory and require agreement with the central index.
    internal fun extractChecked(
        input: InputStream, targetDir: File, limits: ArchiveLimits = DEFAULT_ARCHIVE_LIMITS
    ): String {
        val parent = requireNotNull(targetDir.absoluteFile.parentFile)
        parent.mkdirs()
        val archive = File.createTempFile("import-", ".zip", parent)
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            // Also bound compressed input, including headers and comments.
            val maxBytes = limits.maxTotalBytes + 32L * 1024 * 1024
            archive.outputStream().buffered().use { out ->
                copyWithLimits(DigestInputStream(input, digest), out, 0,
                    limits.copy(maxEntryBytes = maxBytes, maxTotalBytes = maxBytes),
                    "Archive too large", "Archive too large")
            }
            ZipFile(archive).use { index ->
                check(index.size() in 1..limits.maxEntries)
                ZipInputStream(archive.inputStream().buffered()).use { stream ->
                    extractEntries(stream, index, targetDir, limits)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        } finally {
            archive.delete()
        }
    }

    private fun extractEntries(zipIn: ZipInputStream, index: ZipFile, targetDir: File, limits: ArchiveLimits) {
        var entry = zipIn.nextEntry
        val canonicalTargetRoot = targetDir.canonicalFile
        val canonicalTargetPath = canonicalTargetRoot.toPath()
        val seen = mutableSetOf<File>()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var entryCount = 0
        var totalBytes = 0L

        while (entry != null) {
            entryCount += 1
            if (entryCount > limits.maxEntries) {
                throw IllegalStateException("Refusing to unzip archive with too many entries")
            }
            val indexed = checkNotNull(index.getEntry(entry.name))
            check(indexed.name == entry.name && indexed.method == entry.method)
            val entryName = entry.name.removePrefix("./")
            check(entryName.split('/').none { it == ".." })
            if (File(entryName).isAbsolute) {
                throw IllegalStateException("Refusing to unzip absolute entry: $entryName")
            }
            val outFile = File(targetDir, entryName)
            val canonicalOutFile = outFile.canonicalFile
            if (!canonicalOutFile.toPath().startsWith(canonicalTargetPath)) {
                throw IllegalStateException("Refusing to unzip entry outside target dir: $entryName")
            }

            check(seen.add(canonicalOutFile)) { "Duplicate archive path" }
            if (entry.isDirectory) {
                check(zipIn.read() == -1)
                canonicalOutFile.mkdirs()
            } else {
                canonicalOutFile.parentFile?.mkdirs()
                FileOutputStream(canonicalOutFile).use { output ->
                    totalBytes = copyWithLimits(
                        input = zipIn,
                        output = output,
                        initialTotalBytes = totalBytes,
                        limits = limits,
                        entryLimitMessage = "Refusing to unzip entry above size limit",
                        totalLimitMessage = "Refusing to unzip archive above total size limit"
                    )
                }
            }

            zipIn.closeEntry()
            check(entry.size == indexed.size && entry.crc == indexed.crc &&
                entry.compressedSize == indexed.compressedSize)
            // An intact local stream can still have a broken offset in the index.
            // Read via that offset too, bounded by the size already verified above.
            index.getInputStream(indexed).use { input ->
                var count = 0L
                val crc = CRC32()
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    count += n
                    check(count <= indexed.size)
                    crc.update(buffer, 0, n)
                }
                check(count == indexed.size && crc.value == indexed.crc)
            }
            entry = zipIn.nextEntry
        }
        check(entryCount == index.size())
    }

    private fun copyWithLimits(
        input: InputStream,
        output: OutputStream,
        initialTotalBytes: Long,
        limits: ArchiveLimits,
        entryLimitMessage: String,
        totalLimitMessage: String
    ): Long {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var entryBytes = 0L
        var totalBytes = initialTotalBytes
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            if (read == 0) continue
            if (read.toLong() > limits.maxEntryBytes - entryBytes) {
                throw IllegalStateException(entryLimitMessage)
            }
            if (read.toLong() > limits.maxTotalBytes - totalBytes) {
                throw IllegalStateException(totalLimitMessage)
            }
            output.write(buffer, 0, read)
            entryBytes += read
            totalBytes += read
        }
        return totalBytes
    }
}
