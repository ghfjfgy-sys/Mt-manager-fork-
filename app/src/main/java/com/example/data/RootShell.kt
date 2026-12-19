package com.example.data

import com.example.model.FileCategory
import com.example.model.FileEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
) {
    val isSuccess: Boolean get() = exitCode == 0
}

data class PartitionMountInfo(
    val mountPoint: String,
    val device: String,
    val fsType: String,
    val isReadWrite: Boolean
)

/**
 * Real superuser (`su`) shell utility with safe single-quote escaping.
 * Allows DualDex to browse hidden/restricted folders, read/write system files
 * (such as /vendor/build.prop), change POSIX permissions (chmod), and remount
 * partitions RW/RO on rooted devices — while cleanly detecting non-rooted devices.
 */
object RootShell {

    private val suCandidates = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/vendor/bin/su",
        "/su/bin/su",
        "/magisk/.core/bin/su",
        "/data/local/su",
        "/data/local/bin/su",
        "/data/local/xbin/su"
    )

    @Volatile
    private var cachedSuPath: String? = null

    fun shellQuote(arg: String): String = "'" + arg.replace("'", "'\\''") + "'"

    fun findSuBinary(): String? {
        cachedSuPath?.let { if (File(it).exists()) return it }
        suCandidates.firstOrNull { File(it).exists() }?.let {
            cachedSuPath = it
            return it
        }
        val which = runCatching {
            val proc = ProcessBuilder("which", "su").start()
            val out = proc.inputStream.bufferedReader().readText().trim()
            proc.waitFor()
            out.takeIf { it.isNotEmpty() && File(it).exists() }
        }.getOrNull()
        cachedSuPath = which
        return which
    }

    suspend fun checkRootAccess(): Boolean = withContext(Dispatchers.IO) {
        val su = findSuBinary() ?: return@withContext false
        val res = execRaw(su, "id")
        res.isSuccess && res.stdout.contains("uid=0")
    }

    suspend fun exec(command: String): ShellResult = withContext(Dispatchers.IO) {
        val su = findSuBinary()
            ?: return@withContext ShellResult(
                exitCode = 127,
                stdout = "",
                stderr = "No root (su) binary found on this device. Android blocks direct access to protected system partitions without root."
            )
        execRaw(su, command)
    }

    private fun execRaw(suPath: String, command: String): ShellResult {
        return runCatching {
            val proc = ProcessBuilder(suPath, "-c", command).start()
            val outBytes = proc.inputStream.readAllBytesCompat(4 * 1024 * 1024)
            val errBytes = proc.errorStream.readAllBytesCompat(256 * 1024)
            val code = proc.waitFor()
            ShellResult(
                exitCode = code,
                stdout = String(outBytes, Charsets.UTF_8),
                stderr = String(errBytes, Charsets.UTF_8).trim()
            )
        }.getOrElse { ex ->
            ShellResult(exitCode = -1, stdout = "", stderr = ex.message ?: "su execution failed")
        }
    }

    suspend fun readBytes(path: String, maxBytes: Int = 512 * 1024): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            val su = findSuBinary()
                ?: return@withContext Result.failure(
                    SecurityException("Permission denied (EACCES) — Root (su) is required to read $path")
                )
            runCatching {
                val cmd = "head -c $maxBytes ${shellQuote(path)}"
                val proc = ProcessBuilder(su, "-c", cmd).start()
                val data = proc.inputStream.readAllBytesCompat(maxBytes)
                val err = proc.errorStream.bufferedReader().readText().trim()
                val code = proc.waitFor()
                if (code != 0 && data.isEmpty()) {
                    throw SecurityException(err.ifEmpty { "Root read failed (exit $code) for $path" })
                }
                data
            }
        }

    suspend fun readPage(path: String, offset: Long, length: Int): Result<Pair<Long, ByteArray>> =
        withContext(Dispatchers.IO) {
            val su = findSuBinary()
                ?: return@withContext Result.failure(
                    SecurityException("Permission denied (EACCES) — Root (su) is required to inspect $path")
                )
            runCatching {
                val qPath = shellQuote(path)
                val sizeRes = execRaw(su, "stat -c '%s' $qPath 2>/dev/null || wc -c < $qPath")
                val totalSize = sizeRes.stdout.trim().toLongOrNull() ?: 0L
                val startOneBased = offset + 1L
                val cmd = "tail -c +$startOneBased $qPath | head -c $length"
                val proc = ProcessBuilder(su, "-c", cmd).start()
                val bytes = proc.inputStream.readAllBytesCompat(length)
                val err = proc.errorStream.bufferedReader().readText().trim()
                val code = proc.waitFor()
                if (code != 0 && bytes.isEmpty() && totalSize == 0L) {
                    throw SecurityException(err.ifEmpty { "Root hex read failed for $path" })
                }
                maxOf(totalSize, offset + bytes.size) to bytes
            }
        }

    suspend fun getMountInfo(path: String): PartitionMountInfo? = withContext(Dispatchers.IO) {
        val mounts = runCatching { File("/proc/mounts").readLines() }.getOrNull() ?: return@withContext null
        val target = File(path).absolutePath
        var best: PartitionMountInfo? = null
        for (line in mounts) {
            val parts = line.split(' ')
            if (parts.size < 4) continue
            val device = parts[0]
            val mp = parts[1]
            val fsType = parts[2]
            val opts = parts[3].split(',')
            val matches = target == mp || target.startsWith(if (mp == "/") "/" else "$mp/")
            if (matches) {
                if (best == null || mp.length > best.mountPoint.length) {
                    best = PartitionMountInfo(
                        mountPoint = mp,
                        device = device,
                        fsType = fsType,
                        isReadWrite = opts.contains("rw") && !opts.contains("ro")
                    )
                }
            }
        }
        best
    }

    suspend fun remount(path: String, readWrite: Boolean): Result<PartitionMountInfo> =
        withContext(Dispatchers.IO) {
            val info = getMountInfo(path)
                ?: return@withContext Result.failure(IllegalStateException("Could not determine mount point for $path"))
            val mode = if (readWrite) "rw" else "ro"
            val qMp = shellQuote(info.mountPoint)
            val res = exec("mount -o remount,$mode $qMp || mount -o $mode,remount $qMp")
            if (!res.isSuccess) {
                val hint = if (res.stderr.contains("read-only", ignoreCase = true) ||
                    res.stderr.contains("erofs", ignoreCase = true) ||
                    res.stderr.contains("squashfs", ignoreCase = true)
                ) {
                    " (${info.fsType} partition may be locked by dm-verity / EROFS)"
                } else ""
                return@withContext Result.failure(
                    IllegalStateException("Remount $mode failed on ${info.mountPoint}: ${res.stderr.ifEmpty { "exit ${res.exitCode}" }}$hint")
                )
            }
            Result.success(info.copy(isReadWrite = readWrite))
        }

    suspend fun writeBytes(
        targetPath: String,
        stagingFile: File,
        createBackup: Boolean = true
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val qTarget = shellQuote(targetPath)
        val qStage = shellQuote(stagingFile.absolutePath)
        val origMode = exec("stat -c '%a' $qTarget 2>/dev/null").stdout.trim().takeIf { it.matches(Regex("[0-7]{3,4}")) }

        val mountInfo = getMountInfo(targetPath)
        if (mountInfo != null && !mountInfo.isReadWrite) {
            remount(targetPath, readWrite = true)
                .onFailure { return@withContext Result.failure(it) }
        }

        val backupCmd = if (createBackup) "cp -pf $qTarget ${shellQuote("$targetPath.bak")} 2>/dev/null; " else ""
        val chmodCmd = if (origMode != null) " && chmod $origMode $qTarget" else ""
        val cmd = "${backupCmd}cp -f $qStage $qTarget$chmodCmd"
        val res = exec(cmd)
        if (!res.isSuccess) {
            Result.failure(IllegalStateException(res.stderr.ifEmpty { "Root write failed (exit ${res.exitCode})" }))
        } else {
            Result.success(Unit)
        }
    }

    suspend fun chmod(path: String, octalMode: String, recursive: Boolean = false): Result<Unit> =
        withContext(Dispatchers.IO) {
            val clean = octalMode.trim().trimStart('0').padStart(3, '0')
            if (!clean.matches(Regex("[0-7]{3,4}"))) {
                return@withContext Result.failure(IllegalArgumentException("Invalid permission code: $octalMode"))
            }
            val flag = if (recursive) "-R " else ""
            val res = exec("chmod $flag$clean ${shellQuote(path)}")
            if (!res.isSuccess) {
                // Attempt remount RW if read-only filesystem error
                if (res.stderr.contains("Read-only", ignoreCase = true)) {
                    remount(path, readWrite = true).getOrElse { return@withContext Result.failure(it) }
                    val retry = exec("chmod $flag$clean ${shellQuote(path)}")
                    if (retry.isSuccess) return@withContext Result.success(Unit)
                    return@withContext Result.failure(IllegalStateException(retry.stderr.ifEmpty { "chmod failed" }))
                }
                Result.failure(IllegalStateException(res.stderr.ifEmpty { "chmod failed (exit ${res.exitCode})" }))
            } else {
                Result.success(Unit)
            }
        }

    suspend fun delete(path: String): Result<Unit> = withContext(Dispatchers.IO) {
        val res = exec("rm -rf ${shellQuote(path)}")
        if (res.isSuccess) Result.success(Unit)
        else Result.failure(IllegalStateException(res.stderr.ifEmpty { "rm failed (exit ${res.exitCode})" }))
    }

    suspend fun rename(src: String, dst: String): Result<Unit> = withContext(Dispatchers.IO) {
        val res = exec("mv ${shellQuote(src)} ${shellQuote(dst)}")
        if (res.isSuccess) Result.success(Unit)
        else Result.failure(IllegalStateException(res.stderr.ifEmpty { "mv failed (exit ${res.exitCode})" }))
    }

    suspend fun copy(src: String, dst: String): Result<Unit> = withContext(Dispatchers.IO) {
        val res = exec("cp -af ${shellQuote(src)} ${shellQuote(dst)}")
        if (res.isSuccess) Result.success(Unit)
        else Result.failure(IllegalStateException(res.stderr.ifEmpty { "cp failed (exit ${res.exitCode})" }))
    }

    suspend fun mkdir(path: String): Result<Unit> = withContext(Dispatchers.IO) {
        val res = exec("mkdir -p ${shellQuote(path)}")
        if (res.isSuccess) Result.success(Unit)
        else Result.failure(IllegalStateException(res.stderr.ifEmpty { "mkdir failed (exit ${res.exitCode})" }))
    }

    suspend fun touch(path: String): Result<Unit> = withContext(Dispatchers.IO) {
        val res = exec("touch ${shellQuote(path)}")
        if (res.isSuccess) Result.success(Unit)
        else Result.failure(IllegalStateException(res.stderr.ifEmpty { "touch failed (exit ${res.exitCode})" }))
    }

    suspend fun listDirectory(dirPath: String, showHidden: Boolean): Result<List<FileEntry>> =
        withContext(Dispatchers.IO) {
            val flag = if (showHidden) "-la" else "-l"
            val res = exec("ls $flag ${shellQuote(dirPath)}")
            if (!res.isSuccess) {
                return@withContext Result.failure(
                    SecurityException(res.stderr.ifEmpty { "Cannot list $dirPath (exit ${res.exitCode})" })
                )
            }
            val list = mutableListOf<FileEntry>()
            val parent = File(dirPath).parent
            if (parent != null) {
                list.add(
                    FileEntry(
                        id = "parent::$parent",
                        name = "..",
                        path = parent,
                        isDirectory = true,
                        sizeBytes = 0L,
                        lastModified = 0L,
                        category = FileCategory.PARENT,
                        isParentLink = true
                    )
                )
            }
            val lines = res.stdout.lines()
            val normalizedDir = if (dirPath == "/") "/" else "${dirPath.trimEnd('/')}/"
            // Standard toybox/toolbox `ls -la` line format:
            // drwxr-xr-x 2 root root 4096 2026-01-01 12:00 dirname
            // lrwxrwxrwx 1 root root   11 2026-01-01 12:00 bin -> /system/bin
            val lineRegex = Regex("""^([dlcbps\-][rwxstST\-]{9})\s+\d+\s+(\S+)\s+(\S+)\s+(\d+)\s+\S+\s+\S+\s+(.+)$""")
            for (rawLine in lines) {
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("total ")) continue
                val m = lineRegex.matchEntire(line) ?: continue
                val perm = m.groupValues[1]
                val owner = m.groupValues[2]
                val group = m.groupValues[3]
                val size = m.groupValues[4].toLongOrNull() ?: 0L
                val rawName = m.groupValues[5]
                val name = if (perm.startsWith('l') && rawName.contains(" -> ")) {
                    rawName.substringBefore(" -> ")
                } else {
                    rawName
                }
                if (name == "." || name == "..") continue
                if (!showHidden && name.startsWith(".")) continue
                val isDir = perm.startsWith('d') || (perm.startsWith('l') && !name.contains('.'))
                val fullPath = "$normalizedDir$name"
                list.add(
                    FileEntry(
                        id = fullPath,
                        name = name,
                        path = fullPath,
                        isDirectory = isDir,
                        sizeBytes = if (isDir) 0L else size,
                        lastModified = 0L,
                        category = if (isDir) FileCategory.FOLDER else FileRepository.classifyFile(name),
                        permissions = perm,
                        octalMode = permStringToOctal(perm),
                        ownerGroup = "$owner:$group",
                        mimeType = FileRepository.guessMimeType(name),
                        isHidden = name.startsWith("."),
                        isReadable = true,
                        isWritable = true,
                        usedRoot = true
                    )
                )
            }
            Result.success(list)
        }

    fun permStringToOctal(perm: String): String {
        if (perm.length < 10) return "0644"
        fun triad(offset: Int): Int {
            var v = 0
            if (perm[offset] == 'r') v += 4
            if (perm[offset + 1] == 'w') v += 2
            if (perm[offset + 2] == 'x' || perm[offset + 2] == 's' || perm[offset + 2] == 't') v += 1
            return v
        }
        return "0${triad(1)}${triad(4)}${triad(7)}"
    }

    fun modeIntToPermString(isDir: Boolean, mode: Int): String {
        val typeChar = if (isDir) 'd' else '-'
        fun bit(mask: Int, ch: Char) = if ((mode and mask) != 0) ch else '-'
        return buildString {
            append(typeChar)
            append(bit(0b100_000_000, 'r'))
            append(bit(0b010_000_000, 'w'))
            append(bit(0b001_000_000, 'x'))
            append(bit(0b000_100_000, 'r'))
            append(bit(0b000_010_000, 'w'))
            append(bit(0b000_001_000, 'x'))
            append(bit(0b000_000_100, 'r'))
            append(bit(0b000_000_010, 'w'))
            append(bit(0b000_000_001, 'x'))
        }
    }

    private fun InputStream.readAllBytesCompat(limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (total < limit) {
            val r = read(buf, 0, minOf(buf.size, limit - total))
            if (r == -1) break
            out.write(buf, 0, r)
            total += r
        }
        return out.toByteArray()
    }
}
