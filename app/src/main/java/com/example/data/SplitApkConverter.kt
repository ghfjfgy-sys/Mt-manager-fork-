package com.example.data

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class SplitBundleReport(
    val sourceFile: File,
    val baseApkEntry: String?,
    val splitApkEntries: List<String>,
    val obbEntries: List<String>,
    val totalApkSizeBytes: Long
)

data class SplitMergeResult(
    val outputFile: File,
    val mergedSplitsCount: Int,
    val totalEntriesWritten: Int,
    val skippedDuplicateEntries: Int,
    val extractedObbCount: Int,
    val strippedSignatureEntries: Int,
    val outputSizeBytes: Long
)

/**
 * Real Split APK bundle utility for `.apks`, `.xapk`, `.apkm`, and split ZIP bundles:
 * - Inspects base APK, config/ABI/density/language splits, and embedded OBB files
 * - Converts/merges splits into a single aligned `.apk` (stripping old `META-INF` signatures)
 * - Supports direct multi-APK installation via Android's official `PackageInstaller.Session`
 */
object SplitApkConverter {

    fun isSplitBundle(name: String): Boolean {
        val ext = name.lowercase(Locale.ROOT).substringAfterLast('.', "")
        return ext in setOf("apks", "xapk", "apkm")
    }

    suspend fun inspectBundle(bundleFile: File): Result<SplitBundleReport> = withContext(Dispatchers.IO) {
        runCatching {
            require(bundleFile.exists()) { "Bundle not found: ${bundleFile.name}" }
            var baseEntry: String? = null
            val splits = mutableListOf<String>()
            val obbs = mutableListOf<String>()
            var totalApkBytes = 0L

            ZipFile(bundleFile).use { zf ->
                val entries = zf.entries().toList().sortedBy { it.name.lowercase(Locale.ROOT) }
                for (e in entries) {
                    if (e.isDirectory) continue
                    val lower = e.name.lowercase(Locale.ROOT)
                    when {
                        lower.endsWith(".apk") -> {
                            totalApkBytes += maxOf(0L, e.size)
                            val leaf = lower.substringAfterLast('/')
                            if (baseEntry == null && (leaf == "base.apk" || leaf.startsWith("base-") || !leaf.contains("config"))) {
                                baseEntry = e.name
                            } else {
                                splits.add(e.name)
                            }
                        }
                        lower.endsWith(".obb") -> obbs.add(e.name)
                    }
                }
                if (baseEntry == null && splits.isNotEmpty()) {
                    baseEntry = splits.removeAt(0)
                }
            }

            SplitBundleReport(
                sourceFile = bundleFile,
                baseApkEntry = baseEntry,
                splitApkEntries = splits,
                obbEntries = obbs,
                totalApkSizeBytes = totalApkBytes
            )
        }
    }

    /**
     * Merges a `.apks` / `.xapk` / `.apkm` bundle into a single standalone `.apk`.
     * Strips old `META-INF` signatures so the merged APK can be signed cleanly before installation.
     */
    suspend fun mergeToSingleApk(
        bundleFile: File,
        destApkFile: File,
        extractObbDir: File? = null
    ): Result<SplitMergeResult> = withContext(Dispatchers.IO) {
        runCatching {
            val report = inspectBundle(bundleFile).getOrThrow()
            val baseEntryName = report.baseApkEntry
                ?: throw IllegalStateException("No base .apk found inside ${bundleFile.name}")

            destApkFile.parentFile?.mkdirs()
            val tmpWorkDir = File(destApkFile.parentFile, ".split_merge_${System.currentTimeMillis()}").apply {
                mkdirs()
            }
            try {
                val extractedApks = mutableListOf<File>()
                var extractedObbs = 0

                ZipFile(bundleFile).use { bundleZip ->
                    val orderedApkEntries = listOf(baseEntryName) + report.splitApkEntries
                    orderedApkEntries.forEachIndexed { idx, entryName ->
                        val ze = bundleZip.getEntry(entryName) ?: return@forEachIndexed
                        val out = File(tmpWorkDir, "part_$idx.apk")
                        bundleZip.getInputStream(ze).use { input ->
                            FileOutputStream(out).use { output -> input.copyTo(output) }
                        }
                        extractedApks.add(out)
                    }

                    if (extractObbDir != null && report.obbEntries.isNotEmpty()) {
                        extractObbDir.mkdirs()
                        val canonicalObb = extractObbDir.canonicalPath + File.separator
                        report.obbEntries.forEach { obbEntryName ->
                            val ze = bundleZip.getEntry(obbEntryName) ?: return@forEach
                            val leaf = obbEntryName.substringAfterLast('/')
                            val outObb = File(extractObbDir, leaf)
                            if (outObb.canonicalPath.startsWith(canonicalObb)) {
                                bundleZip.getInputStream(ze).use { input ->
                                    FileOutputStream(outObb).use { output -> input.copyTo(output) }
                                }
                                extractedObbs++
                            }
                        }
                    }
                }

                val writtenNames = HashSet<String>(4096)
                var totalWritten = 0
                var skippedDuplicates = 0
                var strippedSigs = 0
                val tmpOutApk = File(destApkFile.parentFile, "${destApkFile.name}.tmp")

                ZipOutputStream(FileOutputStream(tmpOutApk)).use { zos ->
                    extractedApks.forEachIndexed { apkIdx, partFile ->
                        val isBase = apkIdx == 0
                        ZipFile(partFile).use { partZip ->
                            for (e in partZip.entries().toList()) {
                                if (e.isDirectory) continue
                                val name = e.name
                                if (ApkToolkit.isSignatureEntry(name)) {
                                    strippedSigs++
                                    continue
                                }
                                // Keep base AndroidManifest.xml and resources.arsc intact
                                if (!isBase && (name == "AndroidManifest.xml" || name == "resources.arsc")) {
                                    skippedDuplicates++
                                    continue
                                }
                                if (name == "stamp-cert-sha256" || name == "META-INF/BNDLTOOL.RSA" || name == "META-INF/BNDLTOOL.SF") {
                                    strippedSigs++
                                    continue
                                }
                                if (!writtenNames.add(name)) {
                                    skippedDuplicates++
                                    continue
                                }

                                val data = partZip.getInputStream(e).use { it.readBytes() }
                                val shouldStore = e.method == ZipEntry.STORED ||
                                    name.equals("resources.arsc", ignoreCase = true) ||
                                    name.lowercase(Locale.ROOT).endsWith(".so")

                                val outEntry = ZipEntry(name).apply {
                                    time = e.time
                                    if (shouldStore) {
                                        method = ZipEntry.STORED
                                        size = data.size.toLong()
                                        compressedSize = data.size.toLong()
                                        crc = computeCrc32(data)
                                    } else {
                                        method = ZipEntry.DEFLATED
                                    }
                                }
                                zos.putNextEntry(outEntry)
                                zos.write(data)
                                zos.closeEntry()
                                totalWritten++
                            }
                        }
                    }
                }

                if (destApkFile.exists()) destApkFile.delete()
                if (!tmpOutApk.renameTo(destApkFile)) {
                    tmpOutApk.copyTo(destApkFile, overwrite = true)
                    tmpOutApk.delete()
                }

                SplitMergeResult(
                    outputFile = destApkFile,
                    mergedSplitsCount = extractedApks.size,
                    totalEntriesWritten = totalWritten,
                    skippedDuplicateEntries = skippedDuplicates,
                    extractedObbCount = extractedObbs,
                    strippedSignatureEntries = strippedSigs,
                    outputSizeBytes = destApkFile.length()
                )
            } finally {
                tmpWorkDir.deleteRecursively()
            }
        }
    }

    /**
     * Installs all split APKs inside a `.apks` / `.xapk` / `.apkm` bundle natively using
     * Android's official `PackageInstaller.Session` multi-APK API (zero signature modification).
     */
    suspend fun installSplitBundle(context: Context, bundleFile: File): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val report = inspectBundle(bundleFile).getOrThrow()
            val allApkEntries = listOfNotNull(report.baseApkEntry) + report.splitApkEntries
            require(allApkEntries.isNotEmpty()) { "No APK files found in ${bundleFile.name}" }

            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            val sessionId = installer.createSession(params)
            val session = installer.openSession(sessionId)

            var written = 0
            try {
                ZipFile(bundleFile).use { bundleZip ->
                    allApkEntries.forEachIndexed { idx, entryName ->
                        val ze = bundleZip.getEntry(entryName) ?: return@forEachIndexed
                        val safeName = "split_${idx}_${entryName.substringAfterLast('/')}"
                            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                        val sizeBytes = if (ze.size > 0L) ze.size else -1L
                        session.openWrite(safeName, 0L, sizeBytes).use { out ->
                            bundleZip.getInputStream(ze).use { input ->
                                input.copyTo(out)
                            }
                            session.fsync(out)
                        }
                        written++
                    }
                }
                val callbackIntent = Intent(context, context.javaClass).apply {
                    action = "${context.packageName}.SPLIT_INSTALL_STATUS"
                }
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val sender = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags).intentSender
                session.commit(sender)
                written
            } catch (e: Throwable) {
                runCatching { session.abandon() }
                throw e
            } finally {
                session.close()
            }
        }
    }

    private fun computeCrc32(data: ByteArray): Long {
        val crc = CRC32()
        crc.update(data)
        return crc.value
    }
}
