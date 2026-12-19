package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class SamsungCscStatus(
    val activeSalesCode: String,
    val bootSalesCode: String,
    val omcCode: String,
    val countryCode: String,
    val omcBuildId: String,
    val pdaVersion: String,
    val rilSalesCode: String,
    val mpsFilePath: String,
    val mpsFileValue: String?,
    val mpsReadable: Boolean,
    val accessSource: String,
    val shizukuStatus: ShizukuStatus,
    val rootAvailable: Boolean,
    val selinuxMode: String,
    val modemNodes: List<String>,
    val errorNote: String?
)

/**
 * Samsung EFS / CSC inspector covering all real access paths:
 * 1. Public system properties (`getprop`) — works on every device without permissions.
 * 2. Wireless Debugging / ADB Shell (`uid=2000`) via Shizuku / Shizuku-Next — reads extended
 *    properties, tests `/efs` access, and surfaces real SELinux status.
 * 3. Direct `/efs/imei/mps_code.dat` edit with automatic `.bak` backup when Root (`su`) or
 *    writable `/efs` is available.
 * 4. Desktop/PC AT Modem diagnostics (`/dev/ttyACM*`, `/dev/ttyUSB*`, etc.) & copyable
 *    SamFW-style `AT+PRECONFG` / `adb shell` commands.
 */
object SamsungCscHelper {

    val EFS_CSC_PATHS = listOf(
        "/efs/imei/mps_code.dat",
        "/efs/imei/omcnw_code.dat",
        "/efs/imei/omcnw_code2.dat",
        "/efs/imei/sales_code.dat",
        "/efs/imei/mps_code.c"
    )

    private val MODEM_NODE_PREFIXES = listOf("ttyACM", "ttyUSB", "umts_boot", "smd", "modem")

    fun buildAtCommands(cscCode: String): List<Pair<String, String>> {
        val code = cscCode.trim().uppercase().take(3).ifBlank { "EUX" }
        return listOf(
            "Read current CSC" to "AT+PRECONFG=1,0",
            "List supported CSCs" to "AT+PRECONFG=1,1",
            "Write CSC → $code" to "AT+PRECONFG=2,$code",
            "Restart modem" to "AT+CFUN=1,1"
        )
    }

    fun buildWirelessAdbCommands(): List<Pair<String, String>> = listOf(
        "Read CSC props" to "adb shell getprop | grep -iE 'csc|sales_code|carrierid|omc'",
        "Test /efs access" to "adb shell ls -la /efs/imei/mps_code.dat",
        "Check SELinux" to "adb shell getenforce",
        "Open Wireless Debug pair" to "adb pair <IP>:<PAIR_PORT> <6-DIGIT-CODE>",
        "Connect Wireless ADB" to "adb connect <IP>:<PORT>"
    )

    suspend fun inspect(useRoot: Boolean = true, useShizuku: Boolean = true): SamsungCscStatus =
        withContext(Dispatchers.IO) {
            val shizukuSt = ShizukuManager.status.value
            val rootAvail = RootShell.findSuBinary() != null

            val active = getProp("ro.csc.sales_code")
                .ifEmpty { getProp("persist.sys.csc_sales_code") }
                .ifEmpty { getProp("ril.sales_code") }
            val boot = getProp("ro.boot.sales_code")
            val omc = getProp("ro.csc.omcnw_code").ifEmpty { getProp("ro.boot.carrierid") }
            val country = getProp("ro.csc.country_code")
            val omcBuild = getProp("ro.omc.build.id")
            val pda = getProp("ro.build.PDA")
            val rilSales = getProp("persist.ril.sales_code").ifEmpty { getProp("ril.sales_code") }
            val selinux = runCmd("getenforce").ifBlank { "Unknown" }

            val modemNodes = scanModemNodes()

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
                        source = if (ShizukuManager.isRunningAsRoot()) "Shizuku (Root)" else "Shizuku (ADB Shell)"
                        break
                    }
                }
                if (useRoot && rootAvail) {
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
                val wirelessHint = if (shizukuSt == ShizukuStatus.CONNECTED_SHELL) {
                    "Wireless Debugging / Shizuku ADB Shell (uid=2000) is connected, but SELinux ($selinux) still blocks direct /efs file reads on unrooted Samsung devices."
                } else {
                    "Connect Wireless Debugging via Shizuku/Shizuku-Next below to test ADB shell access (uid=2000), or use Root (su) for direct /efs edits."
                }
                errNote = "Direct read of /efs/imei/mps_code.dat was blocked (SELinux: $selinux). $wirelessHint PC tools like SamFW send AT+PRECONFG modem commands over USB CDC/ACM instead of reading /efs via an app."
            }

            SamsungCscStatus(
                activeSalesCode = active.ifEmpty { "Unknown" },
                bootSalesCode = boot.ifEmpty { "—" },
                omcCode = omc.ifEmpty { "—" },
                countryCode = country.ifEmpty { "—" },
                omcBuildId = omcBuild.ifEmpty { "—" },
                pdaVersion = pda.ifEmpty { "—" },
                rilSalesCode = rilSales.ifEmpty { "—" },
                mpsFilePath = foundPath,
                mpsFileValue = foundValue,
                mpsReadable = foundValue != null,
                accessSource = source,
                shizukuStatus = shizukuSt,
                rootAvailable = rootAvail,
                selinuxMode = selinux,
                modemNodes = modemNodes,
                errorNote = errNote
            )
        }

    private fun scanModemNodes(): List<String> = runCatching {
        File("/dev").listFiles()
            ?.filter { f -> MODEM_NODE_PREFIXES.any { f.name.startsWith(it) } }
            ?.sortedBy { it.name }
            ?.take(12)
            ?.map { "${it.absolutePath} (${if (it.canRead()) "R" else "-"}${if (it.canWrite()) "W" else "-"})" }
            .orEmpty()
    }.getOrDefault(emptyList())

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
            throw SecurityException("Permission denied writing $path — Root (su) or a PC AT-command tool (SamFW) is required to change CSC on locked SELinux devices.")
        }
    }

    private fun getProp(key: String): String = runCmd("getprop", key)

    private fun runCmd(vararg cmd: String): String = runCatching {
        val proc = ProcessBuilder(*cmd).start()
        val out = proc.inputStream.bufferedReader().readText().trim()
        proc.waitFor()
        out
    }.getOrDefault("")
}
