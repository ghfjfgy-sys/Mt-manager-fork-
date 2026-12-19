package com.example.data

import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.GZIPInputStream

data class TarEntryInfo(
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedMs: Long,
    val octalMode: String
)

/**
 * Pure-Kotlin POSIX/USTAR archive reader for `.tar`, `.tar.gz`, `.tgz`, and standalone `.gz`.
 * Includes canonical path traversal (Zip Slip) protection on extraction.
 */
object TarArchiveReader {

    private const val BLOCK_SIZE = 512

    fun isTarOrGzip(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower.endsWith(".tar") ||
            lower.endsWith(".tar.gz") ||
            lower.endsWith(".tgz") ||
            lower.endsWith(".gz")
    }

    fun isTarStream(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower.endsWith(".tar") ||
            lower.endsWith(".tar.gz") ||
            lower.endsWith(".tgz")
    }

    fun isGzipWrapped(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower.endsWith(".tar.gz") ||
            lower.endsWith(".tgz") ||
            lower.endsWith(".gz")
    }

    private fun openStream(archiveFile: File): InputStream {
        val raw = BufferedInputStream(FileInputStream(archiveFile))
        return if (isGzipWrapped(archiveFile.name)) {
            GZIPInputStream(raw)
        } else {
            raw
        }
    }

    fun listEntries(archivePath: String): List<TarEntryInfo> {
        val file = File(archivePath)
        if (!file.exists()) throw IllegalArgumentException("Archive not found: $archivePath")

        if (!isTarStream(file.name)) {
            // Standalone .gz file — exposes a single inner decompressed file entry
            val innerName = file.name.removeSuffix(".gz").removeSuffix(".GZ").ifBlank { "data.bin" }
            return listOf(
                TarEntryInfo(
                    name = innerName,
                    isDirectory = false,
                    sizeBytes = maxOf(0L, file.length()),
                    modifiedMs = file.lastModified(),
                    octalMode = "0644"
                )
            )
        }

        val entries = mutableListOf<TarEntryInfo>()
        openStream(file).use { input ->
            val header = ByteArray(BLOCK_SIZE)
            var pendingLongName: String? = null
            while (readFully(input, header) == BLOCK_SIZE) {
                if (header.all { it == 0.toByte() }) break
                val rawName = readAscii(header, 0, 100)
                val prefix = readAscii(header, 345, 155)
                val modeVal = parseOctal(header, 100, 8)
                val size = parseOctal(header, 124, 12)
                val mtimeSec = parseOctal(header, 136, 12)
                val typeFlag = header[156].toInt().toChar()

                // GNU long name extension ('L')
                if (typeFlag == 'L' && size in 1..65536) {
                    val nameBytes = ByteArray(size.toInt())
                    readFully(input, nameBytes)
                    skipPadding(input, size)
                    pendingLongName = nameBytes.toString(StandardCharsets.UTF_8).trimEnd('\u0000', '\n')
                    continue
                }

                // Skip PAX extended headers ('x' / 'g')
                if (typeFlag == 'x' || typeFlag == 'g') {
                    skipFully(input, size)
                    skipPadding(input, size)
                    continue
                }

                val fullName = (pendingLongName ?: if (prefix.isNotEmpty()) "$prefix/$rawName" else rawName)
                    .replace('\\', '/')
                    .removePrefix("./")
                    .trimStart('/')
                pendingLongName = null

                val isDir = typeFlag == '5' || fullName.endsWith('/')
                if (fullName.isNotEmpty() && fullName != ".") {
                    entries.add(
                        TarEntryInfo(
                            name = if (isDir) "${fullName.trimEnd('/')}/" else fullName,
                            isDirectory = isDir,
                            sizeBytes = if (isDir) 0L else maxOf(0L, size),
                            modifiedMs = maxOf(0L, mtimeSec * 1000L),
                            octalMode = "%04o".format(modeVal and 0xFFF)
                        )
                    )
                }

                if (size > 0L) {
                    skipFully(input, size)
                    skipPadding(input, size)
                }
            }
        }
        return entries
    }

    fun extractAll(archivePath: String, destDir: File): Int {
        val file = File(archivePath)
        if (!file.exists()) throw IllegalArgumentException("Archive not found: $archivePath")
        destDir.mkdirs()
        val canonicalDest = destDir.canonicalPath + File.separator

        if (!isTarStream(file.name)) {
            val innerName = file.name.removeSuffix(".gz").removeSuffix(".GZ").ifBlank { "data.bin" }
            val outFile = File(destDir, innerName)
            if (!outFile.canonicalPath.startsWith(canonicalDest)) {
                throw SecurityException("Blocked unsafe gzip entry: $innerName")
            }
            openStream(file).use { input ->
                FileOutputStream(outFile).use { output -> input.copyTo(output) }
            }
            return 1
        }

        var count = 0
        openStream(file).use { input ->
            val header = ByteArray(BLOCK_SIZE)
            var pendingLongName: String? = null
            while (readFully(input, header) == BLOCK_SIZE) {
                if (header.all { it == 0.toByte() }) break
                val rawName = readAscii(header, 0, 100)
                val prefix = readAscii(header, 345, 155)
                val size = parseOctal(header, 124, 12)
                val typeFlag = header[156].toInt().toChar()

                if (typeFlag == 'L' && size in 1..65536) {
                    val nameBytes = ByteArray(size.toInt())
                    readFully(input, nameBytes)
                    skipPadding(input, size)
                    pendingLongName = nameBytes.toString(StandardCharsets.UTF_8).trimEnd('\u0000', '\n')
                    continue
                }
                if (typeFlag == 'x' || typeFlag == 'g') {
                    skipFully(input, size)
                    skipPadding(input, size)
                    continue
                }

                val fullName = (pendingLongName ?: if (prefix.isNotEmpty()) "$prefix/$rawName" else rawName)
                    .replace('\\', '/')
                    .removePrefix("./")
                    .trimStart('/')
                pendingLongName = null

                val isDir = typeFlag == '5' || fullName.endsWith('/')
                if (fullName.isEmpty() || fullName == ".") {
                    if (size > 0L) {
                        skipFully(input, size)
                        skipPadding(input, size)
                    }
                    continue
                }

                val outFile = File(destDir, fullName)
                if (!outFile.canonicalPath.startsWith(canonicalDest)) {
                    throw SecurityException("Blocked unsafe tar entry: $fullName")
                }

                if (isDir) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { output ->
                        copyExact(input, output, size)
                    }
                    skipPadding(input, size)
                    count++
                }
            }
        }
        return count
    }

    fun extractEntry(archivePath: String, entryPath: String, destDir: File): Int {
        val file = File(archivePath)
        if (!file.exists()) throw IllegalArgumentException("Archive not found: $archivePath")
        destDir.mkdirs()
        val canonicalDest = destDir.canonicalPath + File.separator
        val target = entryPath.trimStart('/')

        if (!isTarStream(file.name)) {
            return extractAll(archivePath, destDir)
        }

        val isPrefix = target.endsWith("/")
        var count = 0
        openStream(file).use { input ->
            val header = ByteArray(BLOCK_SIZE)
            var pendingLongName: String? = null
            while (readFully(input, header) == BLOCK_SIZE) {
                if (header.all { it == 0.toByte() }) break
                val rawName = readAscii(header, 0, 100)
                val prefix = readAscii(header, 345, 155)
                val size = parseOctal(header, 124, 12)
                val typeFlag = header[156].toInt().toChar()

                if (typeFlag == 'L' && size in 1..65536) {
                    val nameBytes = ByteArray(size.toInt())
                    readFully(input, nameBytes)
                    skipPadding(input, size)
                    pendingLongName = nameBytes.toString(StandardCharsets.UTF_8).trimEnd('\u0000', '\n')
                    continue
                }
                if (typeFlag == 'x' || typeFlag == 'g') {
                    skipFully(input, size)
                    skipPadding(input, size)
                    continue
                }

                val fullName = (pendingLongName ?: if (prefix.isNotEmpty()) "$prefix/$rawName" else rawName)
                    .replace('\\', '/')
                    .removePrefix("./")
                    .trimStart('/')
                pendingLongName = null

                val matches = if (isPrefix) fullName.startsWith(target) else fullName == target
                if (!matches) {
                    if (size > 0L) {
                        skipFully(input, size)
                        skipPadding(input, size)
                    }
                    continue
                }

                val isDir = typeFlag == '5' || fullName.endsWith('/')
                val relName = if (isPrefix) {
                    val dirLeaf = target.trimEnd('/').substringAfterLast('/')
                    "$dirLeaf/${fullName.removePrefix(target)}"
                } else {
                    fullName.substringAfterLast('/')
                }
                val outFile = File(destDir, relName)
                if (!outFile.canonicalPath.startsWith(canonicalDest)) {
                    throw SecurityException("Blocked unsafe tar entry: $fullName")
                }
                if (isDir) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { output ->
                        copyExact(input, output, size)
                    }
                    skipPadding(input, size)
                    count++
                    if (!isPrefix) break
                }
            }
        }
        return count
    }

    private fun readFully(input: InputStream, buf: ByteArray): Int {
        var total = 0
        while (total < buf.size) {
            val n = input.read(buf, total, buf.size - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun copyExact(input: InputStream, out: FileOutputStream, count: Long) {
        val buf = ByteArray(16 * 1024)
        var remaining = count
        while (remaining > 0L) {
            val toRead = minOf(buf.size.toLong(), remaining).toInt()
            val n = input.read(buf, 0, toRead)
            if (n <= 0) break
            out.write(buf, 0, n)
            remaining -= n
        }
    }

    private fun skipFully(input: InputStream, count: Long) {
        val buf = ByteArray(8192)
        var remaining = count
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                if (n <= 0) break
                remaining -= n
            }
        }
    }

    private fun skipPadding(input: InputStream, size: Long) {
        val rem = (size % BLOCK_SIZE).toInt()
        if (rem != 0) {
            skipFully(input, (BLOCK_SIZE - rem).toLong())
        }
    }

    private fun readAscii(buf: ByteArray, offset: Int, len: Int): String {
        var end = offset
        val max = minOf(buf.size, offset + len)
        while (end < max && buf[end] != 0.toByte()) end++
        return String(buf, offset, end - offset, StandardCharsets.UTF_8).trim()
    }

    private fun parseOctal(buf: ByteArray, offset: Int, len: Int): Long {
        val s = readAscii(buf, offset, len)
        if (s.isEmpty()) return 0L
        return s.toLongOrNull(8) ?: 0L
    }
}
