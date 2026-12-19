package com.example.data

import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Real `.7z` archive reader and Zip-Slip-safe extractor backed by Apache Commons Compress + Tukaani XZ.
 */
object SevenZipReader {

    data class SevenZItem(
        val name: String,
        val isDirectory: Boolean,
        val sizeBytes: Long,
        val lastModified: Long
    )

    fun isSevenZip(pathOrName: String): Boolean {
        val lower = pathOrName.lowercase(Locale.ROOT)
        return lower.endsWith(".7z")
    }

    fun listEntries(archivePath: String): List<SevenZItem> {
        val file = File(archivePath)
        if (!file.exists()) return emptyList()
        val items = mutableListOf<SevenZItem>()
        SevenZFile.builder().setFile(file).get().use { sz ->
            var entry: SevenZArchiveEntry? = sz.nextEntry
            while (entry != null) {
                val cleanName = entry.name.replace('\\', '/')
                items.add(
                    SevenZItem(
                        name = cleanName,
                        isDirectory = entry.isDirectory,
                        sizeBytes = entry.size.coerceAtLeast(0L),
                        lastModified = if (entry.hasLastModifiedDate) entry.lastModifiedDate.time else 0L
                    )
                )
                entry = sz.nextEntry
            }
        }
        return items
    }

    fun extractAll(archivePath: String, destDir: File): Int {
        val file = File(archivePath)
        destDir.mkdirs()
        val canonicalDest = destDir.canonicalPath + File.separator
        var count = 0
        val buf = ByteArray(16 * 1024)
        SevenZFile.builder().setFile(file).get().use { sz ->
            var entry: SevenZArchiveEntry? = sz.nextEntry
            while (entry != null) {
                val cleanName = entry.name.replace('\\', '/')
                val outFile = File(destDir, cleanName)
                if (!outFile.canonicalPath.startsWith(canonicalDest)) {
                    throw SecurityException("Blocked unsafe 7z entry: $cleanName")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        while (true) {
                            val n = sz.read(buf)
                            if (n <= 0) break
                            fos.write(buf, 0, n)
                        }
                    }
                    count++
                }
                entry = sz.nextEntry
            }
        }
        return count
    }

    fun extractEntry(archivePath: String, entryPath: String, destDir: File) {
        val file = File(archivePath)
        destDir.mkdirs()
        val canonicalDest = destDir.canonicalPath + File.separator
        val isDirPrefix = entryPath.endsWith("/")
        val normalizedTarget = entryPath.replace('\\', '/')
        val buf = ByteArray(16 * 1024)
        SevenZFile.builder().setFile(file).get().use { sz ->
            var entry: SevenZArchiveEntry? = sz.nextEntry
            while (entry != null) {
                val cleanName = entry.name.replace('\\', '/')
                val match = if (isDirPrefix) {
                    cleanName.startsWith(normalizedTarget)
                } else {
                    cleanName == normalizedTarget
                }
                if (match) {
                    val outFile = if (isDirPrefix) {
                        val rel = cleanName.removePrefix(normalizedTarget)
                        if (rel.isEmpty()) {
                            entry = sz.nextEntry
                            continue
                        }
                        val folderName = normalizedTarget.trimEnd('/').substringAfterLast('/')
                        File(File(destDir, folderName), rel)
                    } else {
                        File(destDir, cleanName.substringAfterLast('/'))
                    }
                    if (!outFile.canonicalPath.startsWith(canonicalDest)) {
                        throw SecurityException("Blocked unsafe 7z entry: $cleanName")
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            while (true) {
                                val n = sz.read(buf)
                                if (n <= 0) break
                                fos.write(buf, 0, n)
                            }
                        }
                    }
                    if (!isDirPrefix) return
                }
                entry = sz.nextEntry
            }
        }
    }
}
