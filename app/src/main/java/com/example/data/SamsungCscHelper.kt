package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class SamsungCscStatus(
    val activeSalesCode: String,
    val bootSalesCode: String,
    val omcCode: String,
    val mpsFilePath: String,
    val mpsFileValue: String?,
    val mpsReadable: Boolean,
    val accessSource: String,
    val errorNote: String?
)

/**
 * Safe Samsung EFS / CSC inspector and backup-first editor.
 *
 * Reads public Android CSC properties (`getprop`) without root, and attempts to read
 * `/efs/imei/mps_code.dat` (and fallback CSC files) via Direct -> Shizuku -> Root (`su`).
 * Note: On non-rooted Samsung phones SELinux blocks direct app access to `/efs`; desktop tools
 * like SamFW send USB AT modem commands instead of reading `/efs` through Android app APIs.
 */
object SamsungCscHelper {

    val EFS_CSC_PATHS = listOf(
        "/efs/imei/mps_code.dat",
        "/efs/imei/omcnw_code.dat",
        "/efs/imei/omcnw_code2.dat",
        "/efs/imei/sales_code.dat",
        "/efs/imei/mps_code.c"
    )

    suspend fun inspect(useRoot: Boolean = true, useShizuku: Boolean = true): SamsungCscStatus =
        withContext(Dispatchers.IO) {
            val active = getProp("ro.csc.sales_code").ifEmpty { getProp("persist.sys.csc_sales_code") }
            val boot = getProp("ro.boot.sales_code")
            val omc = getProp("ro.csc.omcnw_code").ifEmpty { getProp("ro.boot.carrierid") }

            var foundPath = "/efs/imei/mps_code.dat"
            var foundValue: String? = null
            var source = "System Props"
            var errNote: String? = null

            for (path in EFS_CSC_PATHS) {
                val f = File(path)
                val direct = runCatching { if (f.exists() && f.canRead()) f.readText().trim() else null }.getOrNull()
                if (direct != null) {
                    foundPath = path
                    foundValue = direct
                    source = "Direct FS"
                    break
                }
                if (useShizuku && ShizukuManager.isReady()) {
                    val shz = ShizukuManager.readBytes(path, 256).getOrNull()
                        ?.let { String(it, Charsets.UTF_8).trim() }
                    if (!shz.isNullOrEmpty()) {
                        foundPath = path
                        foundValue = shz
                        source = if (ShizukuManager.isRunningAsRoot()) "Shizuku (Root)" else "Shizuku (Shell)"
                        break
                    }
                }
                if (useRoot && RootShell.findSuBinary() != null) {
                    val rt = RootShell.readBytes(path, 256).getOrNull()
                        ?.let { String(it, Charsets.UTF_8).trim() }
                    if (!rt.isNullOrEmpty()) {
                        foundPath = path
                        foundValue = rt
                        source = "Root (su)"
                        break
                    }
                }
            }

            if (foundValue == null) {
                errNote = "Android SELinux blocked direct access to /efs/imei/mps_code.dat. Root (su) is required on-device. Desktop tools like SamFW use USB AT modem commands from a PC, which Android apps cannot issue."
            }

            SamsungCscStatus(
                activeSalesCode = active.ifEmpty { "Unknown" },
                bootSalesCode = boot.ifEmpty { "—" },
                omcCode = omc.ifEmpty { "—" },
                mpsFilePath = foundPath,
                mpsFileValue = foundValue,
                mpsReadable = foundValue != null,
                accessSource = source,
                errorNote = errNote
            )
        }

    suspend fun writeCscCode(
        path: String,
        newCode: String,
        cacheDir: File,
        useRoot: Boolean = true,
        useShizuku: Boolean = true
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = newCode.trim().uppercase()
            require(clean.matches(Regex("^[A-Z0-9]{3}$"))) {
                "CSC code must be exactly 3 uppercase letters/digits (e.g. EUX, XSG, KSA, TUR)"
            }
            val data = clean.toByteArray(Charsets.US_ASCII)
            val target = File(path)
            val directOk = runCatching {
                if (target.exists()) target.copyTo(File("$path.bak"), overwrite = true)
                target.writeBytes(data)
                true
            }.getOrDefault(false)
            if (directOk) return@runCatching

            if (useShizuku && ShizukuManager.isReady()) {
                val shz = ShizukuManager.writeBytes(path, data)
                if (shz.isSuccess) return@runCatching
            }
            if (useRoot && RootShell.findSuBinary() != null) {
                val stage = File(cacheDir, "csc_stage_${System.currentTimeMillis()}.dat")
                try {
                    stage.writeBytes(data)
                    RootShell.writeBytes(path, stage, createBackup = true).getOrThrow()
                } finally {
                    stage.delete()
                }
                return@runCatching
            }
            throw SecurityException("Permission denied writing $path — Root (su) is required to modify /efs/imei CSC files on device.")
        }
    }

    private fun getProp(key: String): String {
        return runCatching {
            val proc = ProcessBuilder("getprop", key).start()
            val out = proc.inputStream.bufferedReader().readText().trim()
            proc.waitFor()
            out
        }.getOrDefault("")
    }
}
