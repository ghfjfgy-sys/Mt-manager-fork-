package com.example.data

import android.os.Process
import com.example.IShizukuShellService
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import kotlin.system.exitProcess

/**
 * Privileged UserService executed inside the Shizuku / Shizuku-Next daemon process.
 * Runs as ADB shell (uid=2000) when Shizuku is started via Wireless Debugging / ADB,
 * or as root (uid=0) if Shizuku itself was started with root.
 *
 * Uses safe chunked byte transfers to stay well under the Binder 1 MB transaction limit
 * and quotes all shell arguments with [RootShell.shellQuote].
 */
class ShizukuShellService : IShizukuShellService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun getUid(): Int {
        return runCatching { Process.myUid() }.getOrDefault(-1)
    }

    override fun exec(command: String): String {
        return runCatching {
            val proc = ProcessBuilder("sh", "-c", command).start()
            val out = proc.inputStream.readLimited(512 * 1024)
            val err = proc.errorStream.readLimited(64 * 1024)
            val code = proc.waitFor()
            val stdout = String(out, Charsets.UTF_8)
            val stderr = String(err, Charsets.UTF_8).trim()
            "$code\n$stdout\u0000$stderr"
        }.getOrElse { ex ->
            "-1\n\u0000${ex.message ?: "sh execution failed"}"
        }
    }

    override fun listDir(path: String, showHidden: Boolean): String {
        val flag = if (showHidden) "-la" else "-l"
        val qPath = RootShell.shellQuote(path)
        val res = runShell("ls $flag $qPath")
        if (res.isSuccess && res.stdout.isNotBlank()) {
            return "OK\n${res.stdout}"
        }
        // Fallback to direct Java File listing under privileged uid
        val dir = File(path)
        val children = dir.listFiles()
        if (children != null) {
            val sb = StringBuilder("JAVA\n")
            for (c in children) {
                if (!showHidden && c.name.startsWith(".")) continue
                val type = if (c.isDirectory) "d" else "-"
                val r = if (c.canRead()) "r" else "-"
                val w = if (c.canWrite()) "w" else "-"
                val x = if (c.canExecute()) "x" else "-"
                val perm = "$type$r$w$x$r-$x$r-$x"
                val size = if (c.isDirectory) 0L else c.length()
                sb.append("$perm\t$size\t${c.lastModified()}\t${c.name}\n")
            }
            return sb.toString()
        }
        return "ERR\n${res.stderr.ifEmpty { "Permission denied or directory unreadable: $path" }}"
    }

    override fun getFileSize(path: String): Long {
        val file = File(path)
        val direct = runCatching { if (file.exists()) file.length() else -1L }.getOrDefault(-1L)
        if (direct >= 0L) return direct
        val qPath = RootShell.shellQuote(path)
        val res = runShell("stat -c '%s' $qPath 2>/dev/null || wc -c < $qPath")
        return res.stdout.trim().toLongOrNull() ?: -1L
    }

    override fun readFileChunk(path: String, offset: Long, length: Int): ByteArray {
        val safeLen = length.coerceIn(1, MAX_CHUNK_BYTES)
        val safeOffset = offset.coerceAtLeast(0L)
        val direct = runCatching {
            RandomAccessFile(path, "r").use { raf ->
                if (safeOffset >= raf.length()) return ByteArray(0)
                raf.seek(safeOffset)
                val toRead = minOf(safeLen.toLong(), raf.length() - safeOffset).toInt()
                val buf = ByteArray(toRead)
                var read = 0
                while (read < toRead) {
                    val r = raf.read(buf, read, toRead - read)
                    if (r == -1) break
                    read += r
                }
                if (read == buf.size) buf else buf.copyOf(read)
            }
        }
        if (direct.isSuccess) return direct.getOrThrow()

        // Fallback via shell dd/tail/head
        val qPath = RootShell.shellQuote(path)
        val startOneBased = safeOffset + 1L
        val proc = runCatching {
            ProcessBuilder("sh", "-c", "tail -c +$startOneBased $qPath | head -c $safeLen").start()
        }.getOrNull() ?: return ByteArray(0)
        val bytes = proc.inputStream.readLimited(safeLen)
        proc.waitFor()
        return bytes
    }

    override fun writeFileChunk(path: String, data: ByteArray, append: Boolean): String {
        val direct = runCatching {
            val target = File(path)
            target.parentFile?.let { if (!it.exists()) it.mkdirs() }
            FileOutputStream(target, append).use { out ->
                out.write(data)
                out.flush()
            }
        }
        if (direct.isSuccess) return ""
        return direct.exceptionOrNull()?.message ?: "Shizuku write failed for $path"
    }

    override fun chmodPath(path: String, octalMode: String, recursive: Boolean): String {
        val clean = octalMode.trim().trimStart('0').padStart(3, '0')
        if (!clean.matches(Regex("[0-7]{3,4}"))) {
            return "Invalid permission code: $octalMode"
        }
        val flag = if (recursive) "-R " else ""
        val res = runShell("chmod $flag$clean ${RootShell.shellQuote(path)}")
        return if (res.isSuccess) "" else res.stderr.ifEmpty { "chmod failed (exit ${res.exitCode})" }
    }

    override fun deletePath(path: String): String {
        val target = File(path)
        if (target.exists()) {
            val ok = runCatching {
                clearReadOnlyRecursive(target)
                target.deleteRecursively()
            }.getOrDefault(false)
            if (ok && !target.exists()) return ""
        }
        val res = runShell("rm -rf ${RootShell.shellQuote(path)}")
        return if (res.isSuccess && !target.exists()) {
            ""
        } else {
            res.stderr.ifEmpty { "Delete failed for $path (exit ${res.exitCode})" }
        }
    }

    override fun copyPath(src: String, dst: String): String {
        val srcFile = File(src)
        val dstFile = File(dst)
        val direct = runCatching {
            if (srcFile.isDirectory) {
                dstFile.mkdirs()
                if (!srcFile.copyRecursively(dstFile, overwrite = true)) {
                    throw IllegalStateException("Recursive copy failed")
                }
            } else {
                dstFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
                srcFile.inputStream().use { input ->
                    FileOutputStream(dstFile).use { output -> input.copyTo(output) }
                }
            }
        }
        if (direct.isSuccess) return ""
        val res = runShell("cp -af ${RootShell.shellQuote(src)} ${RootShell.shellQuote(dst)}")
        return if (res.isSuccess) "" else res.stderr.ifEmpty {
            direct.exceptionOrNull()?.message ?: "Copy failed (exit ${res.exitCode})"
        }
    }

    override fun movePath(src: String, dst: String): String {
        val srcFile = File(src)
        val dstFile = File(dst)
        if (srcFile.exists() && srcFile.renameTo(dstFile)) return ""
        val res = runShell("mv ${RootShell.shellQuote(src)} ${RootShell.shellQuote(dst)}")
        return if (res.isSuccess) "" else res.stderr.ifEmpty { "Move failed (exit ${res.exitCode})" }
    }

    override fun mkdirPath(path: String): String {
        val dir = File(path)
        if (dir.exists() && dir.isDirectory) return ""
        if (dir.mkdirs()) return ""
        val res = runShell("mkdir -p ${RootShell.shellQuote(path)}")
        return if (res.isSuccess) "" else res.stderr.ifEmpty { "mkdir failed (exit ${res.exitCode})" }
    }

    override fun touchPath(path: String): String {
        val file = File(path)
        val direct = runCatching {
            file.parentFile?.let { if (!it.exists()) it.mkdirs() }
            if (file.exists()) file.setLastModified(System.currentTimeMillis())
            else file.createNewFile()
        }
        if (direct.getOrDefault(false)) return ""
        val res = runShell("touch ${RootShell.shellQuote(path)}")
        return if (res.isSuccess) "" else res.stderr.ifEmpty { "touch failed (exit ${res.exitCode})" }
    }

    override fun exists(path: String): Boolean {
        if (runCatching { File(path).exists() }.getOrDefault(false)) return true
        return runShell("test -e ${RootShell.shellQuote(path)}").isSuccess
    }

    override fun isDirectory(path: String): Boolean {
        if (runCatching { File(path).isDirectory }.getOrDefault(false)) return true
        return runShell("test -d ${RootShell.shellQuote(path)}").isSuccess
    }

    private fun clearReadOnlyRecursive(file: File) {
        runCatching { file.setWritable(true, false) }
        if (file.isDirectory) {
            file.listFiles()?.forEach { clearReadOnlyRecursive(it) }
        }
    }

    private fun runShell(command: String): ShellResult {
        return runCatching {
            val proc = ProcessBuilder("sh", "-c", command).start()
            val out = proc.inputStream.readLimited(2 * 1024 * 1024)
            val err = proc.errorStream.readLimited(128 * 1024)
            val code = proc.waitFor()
            ShellResult(
                exitCode = code,
                stdout = String(out, Charsets.UTF_8),
                stderr = String(err, Charsets.UTF_8).trim()
            )
        }.getOrElse { ex ->
            ShellResult(exitCode = -1, stdout = "", stderr = ex.message ?: "sh failed")
        }
    }

    private fun InputStream.readLimited(limit: Int): ByteArray {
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

    companion object {
        const val MAX_CHUNK_BYTES = 256 * 1024
    }
}
