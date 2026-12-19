package com.example.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import com.example.model.ApkDetails
import com.example.model.ApkEntryStats
import com.example.model.DexFileInfo
import com.example.model.InstalledAppSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.ZipFile

object ApkInspector {

    @Suppress("DEPRECATION")
    suspend fun inspectApkFile(context: Context, apkPath: String, isInstalled: Boolean = false): ApkDetails =
        withContext(Dispatchers.IO) {
            val file = File(apkPath)
            val pm = context.packageManager
            val flags = PackageManager.GET_PERMISSIONS or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    PackageManager.GET_SIGNING_CERTIFICATES
                } else {
                    PackageManager.GET_SIGNATURES
                }

            val pkgInfo: PackageInfo? = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(flags.toLong()))
                } else {
                    pm.getPackageArchiveInfo(apkPath, flags)
                }
            }.getOrNull()

            var appLabel = file.nameWithoutExtension
            var packageName = "unknown.package"
            var versionName = "—"
            var versionCode = 0L
            var minSdk = 0
            var targetSdk = 0
            var icon: Bitmap? = null
            var permissions: List<String> = emptyList()
            var signatures: List<String> = emptyList()

            if (pkgInfo != null) {
                packageName = pkgInfo.packageName ?: packageName
                versionName = pkgInfo.versionName ?: "—"
                versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    pkgInfo.longVersionCode
                } else {
                    pkgInfo.versionCode.toLong()
                }
                val appInfo = pkgInfo.applicationInfo
                if (appInfo != null) {
                    appInfo.sourceDir = apkPath
                    appInfo.publicSourceDir = apkPath
                    appLabel = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(appLabel)
                    minSdk = appInfo.minSdkVersion
                    targetSdk = appInfo.targetSdkVersion
                    icon = runCatching { appInfo.loadIcon(pm).toBitmapSafe(128) }.getOrNull()
                        ?: runCatching { pm.getApplicationIcon(appInfo).toBitmapSafe(128) }.getOrNull()
                }
                permissions = pkgInfo.requestedPermissions?.toList()?.sorted() ?: emptyList()
                signatures = extractSignatureDigests(pkgInfo)
            }

            val entryStats = parseZipStats(apkPath)
            val manifestStrings = parseAxmlStrings(apkPath).take(80)

            ApkDetails(
                appLabel = appLabel,
                packageName = packageName,
                versionName = versionName,
                versionCode = versionCode,
                minSdk = minSdk,
                targetSdk = targetSdk,
                apkPath = apkPath,
                apkSize = file.length(),
                icon = icon,
                permissions = permissions,
                signaturesSha256 = signatures,
                entryStats = entryStats,
                manifestPreviewStrings = manifestStrings,
                isInstalledApp = isInstalled
            )
        }

    @Suppress("DEPRECATION")
    suspend fun loadInstalledApps(context: Context): List<InstalledAppSummary> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val packages = linkedMapOf<String, InstalledAppSummary>()

            // Always include DualDex itself
            runCatching {
                val selfInfo = pm.getPackageInfo(context.packageName, 0)
                val selfApp = selfInfo.applicationInfo
                if (selfApp != null) {
                    packages[context.packageName] = InstalledAppSummary(
                        label = pm.getApplicationLabel(selfApp).toString(),
                        packageName = selfInfo.packageName,
                        versionName = selfInfo.versionName ?: "1.0",
                        apkPath = selfApp.sourceDir,
                        apkSize = File(selfApp.sourceDir).length(),
                        icon = runCatching { selfApp.loadIcon(pm).toBitmapSafe(96) }.getOrNull()
                            ?: runCatching { pm.getApplicationIcon(selfApp).toBitmapSafe(96) }.getOrNull(),
                        isSystem = false
                    )
                }
            }

            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                pm.queryIntentActivities(launcherIntent, 0)
            }

            resolved.forEach { ri ->
                val pkg = ri.activityInfo?.packageName ?: return@forEach
                if (pkg in packages) return@forEach
                runCatching {
                    val info = pm.getPackageInfo(pkg, 0)
                    val appInfo = info.applicationInfo ?: return@runCatching
                    val apkFile = File(appInfo.sourceDir)
                    if (apkFile.exists()) {
                        packages[pkg] = InstalledAppSummary(
                            label = pm.getApplicationLabel(appInfo).toString(),
                            packageName = pkg,
                            versionName = info.versionName ?: "—",
                            apkPath = appInfo.sourceDir,
                            apkSize = apkFile.length(),
                            icon = runCatching { ri.loadIcon(pm).toBitmapSafe(96) }.getOrNull()
                                ?: runCatching { appInfo.loadIcon(pm).toBitmapSafe(96) }.getOrNull()
                                ?: runCatching { pm.getApplicationIcon(appInfo).toBitmapSafe(96) }.getOrNull(),
                            isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                        )
                    }
                }
            }

            packages.values.sortedWith(compareBy<InstalledAppSummary> { it.isSystem }.thenBy { it.label.lowercase() })
        }

    @Suppress("DEPRECATION")
    private fun extractSignatureDigests(pkgInfo: PackageInfo): List<String> {
        val certs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pkgInfo.signingInfo ?: return emptyList()
            if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
        } else {
            pkgInfo.signatures
        } ?: return emptyList()

        val md = MessageDigest.getInstance("SHA-256")
        return certs.map { sig ->
            md.digest(sig.toByteArray()).joinToString(":") { "%02X".format(it) }
        }
    }

    private fun parseZipStats(apkPath: String): ApkEntryStats {
        var dex = 0
        var res = 0
        var lib = 0
        var assets = 0
        var metaInf = 0
        var other = 0
        var total = 0
        var uncompressed = 0L
        val abis = sortedSetOf<String>()
        val dexInfos = mutableListOf<DexFileInfo>()

        runCatching {
            ZipFile(apkPath).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    if (e.isDirectory) continue
                    total++
                    if (e.size > 0) uncompressed += e.size
                    val name = e.name
                    when {
                        name.endsWith(".dex") && !name.contains('/') -> {
                            dex++
                            readDexHeader(zip, e.name, e.size)?.let { dexInfos.add(it) }
                        }
                        name.startsWith("res/") || name == "resources.arsc" -> res++
                        name.startsWith("lib/") -> {
                            lib++
                            name.split('/').getOrNull(1)?.let { abis.add(it) }
                        }
                        name.startsWith("assets/") -> assets++
                        name.startsWith("META-INF/") -> metaInf++
                        else -> other++
                    }
                }
            }
        }

        return ApkEntryStats(
            dexCount = dex,
            resCount = res,
            libCount = lib,
            assetCount = assets,
            metaInfCount = metaInf,
            otherCount = other,
            totalEntries = total,
            uncompressedSize = uncompressed,
            nativeAbis = abis.toList(),
            dexSummary = dexInfos.sortedBy { it.name }
        )
    }

    /** Reads the standard 112-byte DEX header from classes*.dex */
    private fun readDexHeader(zip: ZipFile, entryName: String, entrySize: Long): DexFileInfo? {
        return runCatching {
            val entry = zip.getEntry(entryName) ?: return null
            val header = ByteArray(112)
            zip.getInputStream(entry).use { input ->
                var totalRead = 0
                while (totalRead < header.size) {
                    val r = input.read(header, totalRead, header.size - totalRead)
                    if (r <= 0) break
                    totalRead += r
                }
                if (totalRead < 112) return null
            }
            if (header[0] != 'd'.code.toByte() || header[1] != 'e'.code.toByte() || header[2] != 'x'.code.toByte()) {
                return null
            }
            val version = String(header, 4, 3, Charsets.US_ASCII)
            val buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            val checksum = buf.getInt(8).toUInt().toString(16).uppercase().padStart(8, '0')
            val fileSizeHeader = buf.getInt(32).toUInt().toLong()
            val stringIdsSize = buf.getInt(56)
            val typeIdsSize = buf.getInt(64)
            val methodIdsSize = buf.getInt(88)
            val classDefsSize = buf.getInt(96)
            DexFileInfo(
                name = entryName,
                version = version,
                sizeBytes = entrySize,
                fileSizeHeader = fileSizeHeader,
                checksumHex = checksum,
                stringIdsSize = stringIdsSize,
                typeIdsSize = typeIdsSize,
                methodIdsSize = methodIdsSize,
                classDefsSize = classDefsSize
            )
        }.getOrNull()
    }

    /**
     * Parses the string pool chunk of a binary AndroidManifest.xml (AXML) inside an APK
     * so users can inspect real decoded identifiers, permissions, components, and strings.
     */
    private fun parseAxmlStrings(apkPath: String): List<String> {
        return runCatching {
            ZipFile(apkPath).use { zip ->
                val entry = zip.getEntry("AndroidManifest.xml") ?: return emptyList()
                val data = zip.getInputStream(entry).use { it.readBytes() }
                if (data.size < 36) return emptyList()
                val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
                val fileType = buf.getShort(0).toInt() and 0xFFFF
                if (fileType != 0x0003) {
                    // Might already be plain XML
                    val text = String(data, Charsets.UTF_8)
                    return text.lines().take(80)
                }
                val chunkOffset = 8
                val chunkType = buf.getShort(chunkOffset).toInt() and 0xFFFF
                if (chunkType != 0x0001) return emptyList()
                val stringCount = buf.getInt(chunkOffset + 8)
                val flags = buf.getInt(chunkOffset + 16)
                val stringsStart = buf.getInt(chunkOffset + 20)
                val isUtf8 = (flags and (1 shl 8)) != 0

                val offsetsBase = chunkOffset + 28
                val dataBase = chunkOffset + stringsStart
                val results = mutableListOf<String>()

                for (i in 0 until minOf(stringCount, 200)) {
                    val strOffset = dataBase + buf.getInt(offsetsBase + i * 4)
                    if (strOffset < 0 || strOffset >= data.size - 2) continue
                    val s = if (isUtf8) {
                        var pos = strOffset
                        // skip utf16 length
                        if ((data[pos].toInt() and 0x80) != 0) pos += 2 else pos += 1
                        if (pos >= data.size) continue
                        val byteLen = if ((data[pos].toInt() and 0x80) != 0) {
                            val hi = data[pos].toInt() and 0x7F
                            val lo = data[pos + 1].toInt() and 0xFF
                            pos += 2
                            (hi shl 8) or lo
                        } else {
                            val l = data[pos].toInt() and 0x7F
                            pos += 1
                            l
                        }
                        if (pos + byteLen > data.size) continue
                        String(data, pos, byteLen, Charsets.UTF_8)
                    } else {
                        val charLen = buf.getShort(strOffset).toInt() and 0xFFFF
                        val start = strOffset + 2
                        val byteLen = charLen * 2
                        if (start + byteLen > data.size) continue
                        String(data, start, byteLen, Charsets.UTF_16LE)
                    }
                    if (s.isNotBlank()) results.add(s)
                }
                results
            }
        }.getOrDefault(emptyList())
    }

    private fun Drawable.toBitmapSafe(size: Int): Bitmap {
        if (this is BitmapDrawable && bitmap != null) {
            return Bitmap.createScaledBitmap(bitmap, size, size, true)
        }
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        setBounds(0, 0, canvas.width, canvas.height)
        draw(canvas)
        return bmp
    }
}
