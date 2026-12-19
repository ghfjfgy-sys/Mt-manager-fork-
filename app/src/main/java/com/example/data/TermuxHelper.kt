package com.example.data

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

enum class ShellBackend(val label: String) {
    LOCAL_SH("sh"),
    SHIZUKU("Shizuku"),
    ROOT_SU("Root (su)")
}

data class ShellOutput(
    val command: String,
    val backend: ShellBackend,
    val stdout: String,
    val stderr: String,
    val exitCode: Int,
    val durationMs: Long
) {
    val isSuccess: Boolean get() = exitCode == 0
}

/**
 * Real Termux launcher & multi-backend shell command runner (`sh`, `Shizuku`, `su`).
 * Uses standard Android Intents and ProcessBuilder / Shizuku / RootShell without
 * adding restricted permissions or fabricating terminal output.
 */
object TermuxHelper {

    const val TERMUX_PACKAGE = "com.termux"
    const val TERMUX_FDROID_URL = "https://f-droid.org/packages/com.termux/"
    const val TERMUX_GITHUB_URL = "https://github.com/termux/termux-app/releases/latest"

    fun isTermuxInstalled(context: Context): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(TERMUX_PACKAGE, 0)
            true
        }.getOrElse {
            context.packageManager.getLaunchIntentForPackage(TERMUX_PACKAGE) != null
        }
    }

    fun getTermuxVersion(context: Context): String? {
        return runCatching {
            val info = context.packageManager.getPackageInfo(TERMUX_PACKAGE, 0)
            info.versionName
        }.getOrNull()
    }

    fun openTermux(context: Context, pathToCopy: String? = null): Result<String> {
        val launch = context.packageManager.getLaunchIntentForPackage(TERMUX_PACKAGE)
            ?: return Result.failure(IllegalStateException("Termux is not installed. Use Install (F-Droid or GitHub)."))

        if (!pathToCopy.isNullOrBlank()) {
            val cmd = "cd ${RootShell.shellQuote(pathToCopy)} && ls -la"
            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cb?.setPrimaryClip(ClipData.newPlainText("Termux cd command", cmd))
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(launch)
            if (!pathToCopy.isNullOrBlank()) {
                "Opened Termux — paste clipboard to jump to folder"
            } else {
                "Opened Termux"
            }
        }
    }

    fun openInstallPage(context: Context, useGithub: Boolean): Result<Unit> {
        val url = if (useGithub) TERMUX_GITHUB_URL else TERMUX_FDROID_URL
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }
    }

    suspend fun runCommand(
        command: String,
        workingDir: String,
        backend: ShellBackend,
        timeoutSec: Long = 20L
    ): ShellOutput = withContext(Dispatchers.IO) {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) {
            return@withContext ShellOutput(command, backend, "", "Empty command", -1, 0L)
        }
        val start = System.currentTimeMillis()
        when (backend) {
            ShellBackend.SHIZUKU -> {
                if (!ShizukuManager.isReady()) {
                    return@withContext ShellOutput(trimmed, backend, "", "Shizuku service is not connected.", -1, 0L)
                }
                val wrapped = "cd ${RootShell.shellQuote(workingDir)} 2>/dev/null; $trimmed"
                val res = ShizukuManager.exec(wrapped)
                ShellOutput(
                    command = trimmed,
                    backend = backend,
                    stdout = res.stdout,
                    stderr = res.stderr,
                    exitCode = res.exitCode,
                    durationMs = System.currentTimeMillis() - start
                )
            }
            ShellBackend.ROOT_SU -> {
                val wrapped = "cd ${RootShell.shellQuote(workingDir)} 2>/dev/null; $trimmed"
                val res = RootShell.exec(wrapped)
                ShellOutput(
                    command = trimmed,
                    backend = backend,
                    stdout = res.stdout,
                    stderr = res.stderr,
                    exitCode = res.exitCode,
                    durationMs = System.currentTimeMillis() - start
                )
            }
            ShellBackend.LOCAL_SH -> {
                runCatching {
                    val dir = File(workingDir).takeIf { it.exists() && it.isDirectory }
                    val pb = ProcessBuilder("sh", "-c", trimmed)
                    if (dir != null) pb.directory(dir)
                    pb.redirectErrorStream(false)
                    val proc = pb.start()
                    val finished = proc.waitFor(timeoutSec, TimeUnit.SECONDS)
                    if (!finished) {
                        proc.destroyForcibly()
                        return@withContext ShellOutput(
                            command = trimmed,
                            backend = backend,
                            stdout = "",
                            stderr = "Timed out after ${timeoutSec}s",
                            exitCode = 124,
                            durationMs = System.currentTimeMillis() - start
                        )
                    }
                    val stdout = proc.inputStream.bufferedReader().use { it.readText() }.take(32_000)
                    val stderr = proc.errorStream.bufferedReader().use { it.readText() }.take(16_000)
                    ShellOutput(
                        command = trimmed,
                        backend = backend,
                        stdout = stdout,
                        stderr = stderr,
                        exitCode = proc.exitValue(),
                        durationMs = System.currentTimeMillis() - start
                    )
                }.getOrElse { err ->
                    ShellOutput(
                        command = trimmed,
                        backend = backend,
                        stdout = "",
                        stderr = err.message ?: "Command failed",
                        exitCode = -1,
                        durationMs = System.currentTimeMillis() - start
                    )
                }
            }
        }
    }
}
