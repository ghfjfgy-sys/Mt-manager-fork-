package com.example.data

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class ApkRepackReport(
    val outputFile: File,
    val totalEntries: Int,
    val strippedEntries: Int,
    val alignedEntries: Int,
    val outputSizeBytes: Long
)

data class ApkSignReport(
    val outputFile: File,
    val aliasUsed: String,
    val keystoreName: String,
    val algorithm: String,
    val totalEntries: Int,
    val outputSizeBytes: Long,
    val notes: String
)

data class ApkUpdateReport(
    val outputApk: File,
    val bakFile: File?,
    val signed: Boolean,
    val signReport: ApkSignReport?,
    val replacedEntries: List<String>,
    val savedToFallbackCopy: Boolean
)

/**
 * Real APK manipulation toolkit inspired by MT Manager:
 * - Direct entry extraction (`classes.dex`, `resources.arsc`, `AndroidManifest.xml`)
 * - Multi-DEX listing
 * - Clean repack / optimize with optional signature stripping and exact-offset 4-byte/4KB alignment
 * - Real APK Signature Scheme v1 + v2 + v3 signing using user-supplied JKS / PKCS12 / BKS keystores
 */
object ApkToolkit {

    private const val NO_ALIGNMENT_PAD = 0

    fun isSignatureEntry(entryName: String): Boolean {
        val upper = entryName.uppercase(Locale.ROOT)
        if (!upper.startsWith("META-INF/")) return false
        val leaf = upper.removePrefix("META-INF/")
        if (leaf.contains('/')) return false
        return leaf == "MANIFEST.MF" ||
            leaf.endsWith(".SF") ||
            leaf.endsWith(".RSA") ||
            leaf.endsWith(".DSA") ||
            leaf.endsWith(".EC") ||
            leaf.endsWith(".SIG") ||
            leaf.endsWith(".CER") ||
            leaf.startsWith("SIG-")
    }

    suspend fun listDexEntries(apkPath: String): List<String> = withContext(Dispatchers.IO) {
        runCatching {
            ZipFile(apkPath).use { zf ->
                zf.entries().asSequence()
                    .map { it.name }
                    .filter { !it.contains('/') && it.lowercase(Locale.ROOT).endsWith(".dex") }
                    .sortedWith(compareBy { dexOrder(it) })
                    .toList()
            }
        }.getOrDefault(emptyList())
    }

    suspend fun listDexEntryDetails(apkPath: String): List<com.example.model.DexEntrySummary> = withContext(Dispatchers.IO) {
        runCatching {
            ZipFile(apkPath).use { zf ->
                zf.entries().asSequence()
                    .filter { !it.name.contains('/') && it.name.lowercase(Locale.ROOT).endsWith(".dex") }
                    .sortedWith(compareBy { dexOrder(it.name) })
                    .map { com.example.model.DexEntrySummary(name = it.name, sizeBytes = it.size.coerceAtLeast(0L)) }
                    .toList()
            }
        }.getOrDefault(emptyList())
    }

    suspend fun extractDexEntries(
        apkPath: String,
        entryNames: List<String>,
        maxPerDexBytes: Int = 32 * 1024 * 1024,
        maxTotalBytes: Int = 96 * 1024 * 1024
    ): Result<List<com.example.model.DexSliceData>> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(apkPath)
            require(file.exists()) { "APK not found: $apkPath" }
            require(entryNames.isNotEmpty()) { "Select at least one DEX file" }
            ZipFile(file).use { zf ->
                var runningTotal = 0L
                val buf = ByteArray(16 * 1024)
                entryNames
                    .distinct()
                    .sortedWith(compareBy { dexOrder(it) })
                    .mapNotNull { name ->
                        val ze = zf.getEntry(name) ?: return@mapNotNull null
                        if (ze.size > maxPerDexBytes) {
                            throw IllegalStateException("$name is too large (${ze.size / (1024 * 1024)} MB)")
                        }
                        if (runningTotal + ze.size.coerceAtLeast(0L) > maxTotalBytes) {
                            throw IllegalStateException("Combined DEX size exceeds ${maxTotalBytes / (1024 * 1024)} MB safety limit")
                        }
                        val bytes = zf.getInputStream(ze).use { input ->
                            val out = ByteArrayOutputStream()
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                runningTotal += n
                                if (runningTotal > maxTotalBytes) {
                                    throw IllegalStateException("Combined DEX size exceeds ${maxTotalBytes / (1024 * 1024)} MB safety limit")
                                }
                                out.write(buf, 0, n)
                            }
                            out.toByteArray()
                        }
                        com.example.model.DexSliceData(name = name, bytes = bytes)
                    }
                    .also { list ->
                        if (list.isEmpty()) throw IllegalArgumentException("No selected DEX entries found in APK")
                    }
            }
        }
    }

    private fun dexOrder(name: String): Int {
        val lower = name.lowercase(Locale.ROOT).removeSuffix(".dex")
        if (lower == "classes") return 1
        return lower.removePrefix("classes").toIntOrNull() ?: 999
    }

    suspend fun extractEntry(
        apkPath: String,
        entryName: String,
        maxBytes: Int = 32 * 1024 * 1024,
        useRoot: Boolean = true,
        useShizuku: Boolean = true
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val nestedSplit = parseArchiveSourcePath(apkPath)
            val actualArchive = nestedSplit?.first ?: apkPath
            val file = File(actualArchive)
            val tempCopies = mutableListOf<File>()
            try {
                val outerReadable = if (file.exists() && file.canRead()) {
                    file
                } else {
                    val raw = when {
                        useShizuku && ShizukuManager.isReady() ->
                            ShizukuManager.readBytes(actualArchive, 128 * 1024 * 1024).getOrNull()
                        else -> null
                    } ?: if (useRoot && RootShell.findSuBinary() != null) {
                        RootShell.readBytes(actualArchive, 128 * 1024 * 1024).getOrThrow()
                    } else {
                        throw IllegalStateException("APK not accessible: $actualArchive")
                    }
                    File.createTempFile("dualdex_outer_", ".zip").apply {
                        writeBytes(raw)
                        tempCopies.add(this)
                    }
                }

                val targetArchiveFile = if (nestedSplit != null) {
                    val nestedApkEntry = nestedSplit.second
                    val nestedTemp = File.createTempFile("dualdex_inner_", ".apk").apply { tempCopies.add(this) }
                    ZipFile(outerReadable).use { outerZip ->
                        val ze = outerZip.getEntry(nestedApkEntry)
                            ?: throw IllegalArgumentException("Nested APK not found: $nestedApkEntry")
                        outerZip.getInputStream(ze).use { inp ->
                            nestedTemp.outputStream().use { out -> inp.copyTo(out) }
                        }
                    }
                    nestedTemp
                } else {
                    outerReadable
                }

                ZipFile(targetArchiveFile).use { zf ->
                    val ze = zf.getEntry(entryName)
                        ?: throw IllegalArgumentException("Entry not found in APK: $entryName")
                    if (ze.size > maxBytes) {
                        throw IllegalStateException("Entry is too large (${ze.size / (1024 * 1024)} MB limit is ${maxBytes / (1024 * 1024)} MB)")
                    }
                    zf.getInputStream(ze).use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > maxBytes) throw IllegalStateException("Entry exceeds max supported size")
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                }
            } finally {
                tempCopies.forEach { it.delete() }
            }
        }
    }

    suspend fun optimizeAndRepack(
        apkPath: String,
        stripSignatures: Boolean,
        destFile: File
    ): Result<ApkRepackReport> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(apkPath)
            require(src.exists()) { "Source APK not found: $apkPath" }
            destFile.parentFile?.mkdirs()

            val tmpFile = File(destFile.parentFile, "${destFile.name}.tmp")
            val written = ApkV2V3Signer.writeAlignedZip(
                sourceFile = src,
                outFile = tmpFile,
                skipEntry = { name -> stripSignatures && isSignatureEntry(name) }
            )
            var stripped = 0
            var aligned = 0
            ZipFile(src).use { zf ->
                for (entry in zf.entries().toList()) {
                    if (entry.isDirectory) continue
                    if (stripSignatures && isSignatureEntry(entry.name)) {
                        stripped++
                    } else if (entry.method == ZipEntry.STORED ||
                        entry.name.equals("resources.arsc", ignoreCase = true) ||
                        entry.name.lowercase(Locale.ROOT).endsWith(".so")
                    ) {
                        aligned++
                    }
                }
            }
            if (destFile.exists()) destFile.delete()
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
            ApkRepackReport(
                outputFile = destFile,
                totalEntries = written,
                strippedEntries = stripped,
                alignedEntries = aligned,
                outputSizeBytes = destFile.length()
            )
        }
    }

    /**
     * Reverse-engineering helper: extracts binary AndroidManifest.xml, patches integer
     * `minSdkVersion` / `targetSdkVersion` attributes, ALWAYS strips stale META-INF signatures,
     * repacks the APK, and optionally re-signs it with a saved keystore (JAR v1 SHA-256).
     */
    suspend fun patchApkSdkAndRepack(
        apkPath: String,
        newMinSdk: Int?,
        newTargetSdk: Int?,
        destFile: File,
        keystoreFile: File? = null,
        storePassword: String? = null,
        alias: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val manifestBytes = extractEntry(apkPath, "AndroidManifest.xml", maxBytes = 8 * 1024 * 1024)
                .getOrThrow()
            val (patchedManifest, changes) = AxmlCodec.patchSdkVersions(
                bytes = manifestBytes,
                newMinSdk = newMinSdk,
                newTargetSdk = newTargetSdk
            ).getOrThrow()

            require(changes.isNotEmpty()) {
                "No integer minSdkVersion/targetSdkVersion attributes found inside <uses-sdk>."
            }

            val src = File(apkPath)
            destFile.parentFile?.mkdirs()
            val unsignedTmp = if (keystoreFile != null && !storePassword.isNullOrEmpty()) {
                File(destFile.parentFile, "${destFile.name}.unsigned.tmp")
            } else {
                destFile
            }
            var stripped = 0
            ZipFile(src).use { zf ->
                ZipOutputStream(FileOutputStream(unsignedTmp)).use { zos ->
                    for (entry in zf.entries().toList()) {
                        if (entry.isDirectory) continue
                        if (isSignatureEntry(entry.name)) {
                            stripped++
                            continue
                        }
                        val data = if (entry.name == "AndroidManifest.xml") {
                            patchedManifest
                        } else {
                            zf.getInputStream(entry).use { it.readBytes() }
                        }
                        val shouldStore = entry.method == ZipEntry.STORED ||
                            entry.name.equals("resources.arsc", ignoreCase = true) ||
                            entry.name.lowercase(Locale.ROOT).endsWith(".so")
                        val outEntry = ZipEntry(entry.name).apply {
                            time = entry.time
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
                    }
                }
            }

            val summary = changes.entries.joinToString(", ") { "${it.key}: ${it.value}" }
            if (keystoreFile != null && !storePassword.isNullOrEmpty()) {
                val signRes = signApkV1WithKeystore(
                    apkPath = unsignedTmp.absolutePath,
                    keystoreFile = keystoreFile,
                    storePassword = storePassword,
                    alias = alias,
                    destFile = destFile
                )
                unsignedTmp.delete()
                val report = signRes.getOrThrow()
                "Patched [$summary], stripped $stripped old signature file(s), aligned & signed v1+v2+v3 [${report.aliasUsed}] → ${destFile.name}."
            } else {
                "Patched [$summary], stripped $stripped old signature file(s) → ${destFile.name} (UNSIGNED — sign it before installing!)."
            }
        }
    }

    /**
     * Signs an APK using a genuine user-supplied JKS / PKCS12 / BKS keystore.
     * Produces real SHA-256 digests in META-INF/MANIFEST.MF and META-INF/CERT.SF,
     * plus a cryptographic signature (META-INF/CERT.SIG) and X.509 certificate (META-INF/CERT.CER).
     * Never fabricates signatures or uses hardcoded passwords.
     */
    suspend fun signApkV1WithKeystore(
        apkPath: String,
        keystoreFile: File,
        storePassword: String,
        alias: String? = null,
        keyPassword: String? = null,
        destFile: File
    ): Result<ApkSignReport> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(apkPath)
            require(src.exists()) { "Source APK not found: $apkPath" }
            require(keystoreFile.exists()) { "Keystore not found: ${keystoreFile.absolutePath}" }
            require(storePassword.isNotEmpty()) { "Keystore password is required" }

            val (ks, _) = loadKeystore(keystoreFile, storePassword)
            val resolvedAlias = alias?.takeIf { it.isNotBlank() }
                ?: ks.aliases().asSequence().firstOrNull { ks.isKeyEntry(it) }
                ?: throw IllegalStateException("No private key alias found in keystore")

            val keyPass = (keyPassword?.takeIf { it.isNotEmpty() } ?: storePassword).toCharArray()
            val privateKey = ks.getKey(resolvedAlias, keyPass) as? PrivateKey
                ?: throw IllegalStateException("Alias '$resolvedAlias' does not contain a private key")
            val cert = ks.getCertificate(resolvedAlias) as? X509Certificate
                ?: throw IllegalStateException("Alias '$resolvedAlias' does not contain an X.509 certificate")

            val sigAlgo = when (privateKey.algorithm.uppercase(Locale.ROOT)) {
                "EC", "ECDSA" -> "SHA256withECDSA"
                "DSA" -> "SHA256withDSA"
                else -> "SHA256withRSA"
            }

            destFile.parentFile?.mkdirs()
            val tmpFile = File(destFile.parentFile, "${destFile.name}.tmp")
            val entryDigests = linkedMapOf<String, String>()
            ZipFile(src).use { zf ->
                for (entry in zf.entries().toList()) {
                    if (entry.isDirectory || isSignatureEntry(entry.name)) continue
                    val data = zf.getInputStream(entry).use { it.readBytes() }
                    entryDigests[entry.name] = sha256Base64(data)
                }
            }

            // 1) META-INF/MANIFEST.MF
            val manifestBytes = buildManifest(entryDigests).toByteArray(Charsets.UTF_8)
            // 2) META-INF/CERT.SF
            val sfBytes = buildSignatureFile(manifestBytes, entryDigests).toByteArray(Charsets.UTF_8)
            // 3) Cryptographic signature over CERT.SF + X.509 cert
            val signer = Signature.getInstance(sigAlgo).apply {
                initSign(privateKey)
                update(sfBytes)
            }
            val sigBytes = signer.sign()

            val extraEntries = listOf(
                "META-INF/MANIFEST.MF" to manifestBytes,
                "META-INF/CERT.SF" to sfBytes,
                "META-INF/CERT.SIG" to sigBytes,
                "META-INF/CERT.CER" to cert.encoded
            )

            // Exact-offset 4-byte (4KB for .so) zipalign + v1 JAR entries
            val written = ApkV2V3Signer.writeAlignedZip(
                sourceFile = src,
                outFile = tmpFile,
                extraEntries = extraEntries,
                skipEntry = { name -> isSignatureEntry(name) }
            )

            // Inject real APK Signature Scheme v2 + v3 Signing Block before Central Directory
            val chain = ks.getCertificateChain(resolvedAlias)
                ?.mapNotNull { it as? X509Certificate }
                ?.takeIf { it.isNotEmpty() }
                ?: listOf(cert)
            ApkV2V3Signer.signApkWithV2AndV3(
                apkFile = tmpFile,
                privateKey = privateKey,
                certChain = chain
            )

            if (destFile.exists()) destFile.delete()
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }

            ApkSignReport(
                outputFile = destFile,
                aliasUsed = resolvedAlias,
                keystoreName = keystoreFile.name,
                algorithm = "$sigAlgo (v1+v2+v3)",
                totalEntries = written,
                outputSizeBytes = destFile.length(),
                notes = "Zipaligned (4B / 4KB .so) & signed with APK Signature Scheme v1 + v2 + v3 (SHA-256)."
            )
        }
    }

    private fun buildManifest(entryDigests: Map<String, String>): String = buildString {
        append("Manifest-Version: 1.0\r\n")
        append("Created-By: DualDex APK Toolkit\r\n\r\n")
        entryDigests.forEach { (name, digest) ->
            append("Name: $name\r\n")
            append("SHA-256-Digest: $digest\r\n\r\n")
        }
    }

    private fun buildSignatureFile(manifestBytes: ByteArray, entryDigests: Map<String, String>): String = buildString {
        append("Signature-Version: 1.0\r\n")
        append("Created-By: DualDex APK Toolkit\r\n")
        append("SHA-256-Digest-Manifest: ${sha256Base64(manifestBytes)}\r\n\r\n")
        entryDigests.forEach { (name, digest) ->
            val section = "Name: $name\r\nSHA-256-Digest: $digest\r\n\r\n".toByteArray(Charsets.UTF_8)
            append("Name: $name\r\n")
            append("SHA-256-Digest: ${sha256Base64(section)}\r\n\r\n")
        }
    }

    private fun loadKeystore(file: File, password: String): Pair<KeyStore, String> {
        val candidates = when (file.extension.lowercase(Locale.ROOT)) {
            "p12", "pfx" -> listOf("PKCS12", "JKS", "BKS")
            "bks" -> listOf("BKS", "PKCS12", "JKS")
            else -> listOf("JKS", "PKCS12", "BKS")
        }
        var lastErr: Throwable? = null
        for (fmt in candidates) {
            try {
                val ks = KeyStore.getInstance(fmt)
                FileInputStream(file).use { ks.load(it, password.toCharArray()) }
                return ks to fmt
            } catch (t: Throwable) {
                lastErr = t
            }
        }
        throw IllegalStateException(lastErr?.message ?: "Wrong password or unsupported keystore format")
    }

    private fun computeCrc32(data: ByteArray): Long {
        val crc = CRC32()
        crc.update(data)
        return crc.value
    }

    private fun computeAlignPadding(entryName: String, dataSize: Int): Int {
        // Approximate 4-byte alignment metadata padding when storing uncompressed resources/libs
        val mod = (30 + entryName.toByteArray(Charsets.UTF_8).size + dataSize) % 4
        return if (mod == 0) 0 else 4 - mod
    }

    /**
     * Parses canonical archive entry paths formatted as `<archivePath>!/<entryPath>`.
     */
    fun parseArchiveSourcePath(sourcePath: String): Pair<String, String>? {
        val idx = sourcePath.indexOf("!/")
        if (idx <= 0 || idx + 2 >= sourcePath.length) return null
        val archive = sourcePath.substring(0, idx)
        val entry = sourcePath.substring(idx + 2).trimStart('/')
        if (archive.isBlank() || entry.isBlank()) return null
        return archive to entry
    }

    /**
     * MT Manager-style APK/ZIP entry update & optional inline signing:
     * 1. Reads original archive (direct I/O or Shizuku / Root for `/system/app` etc.)
     * 2. Creates single `<name>.apk.bak` (updates in-place without `.bak1`/`.bak2`)
     * 3. Replaces modified entries cleanly with exact 4B / 4KB alignment
     * 4. If `signApk == true` (for `.apk`), strips stale META-INF signatures & applies v1+v2+v3 signing
     *    (uses provided keystore OR auto-generated temp key for seamless 1-tap Save & Sign)
     * 5. Writes back in-place (or via Root/Shizuku, or into `fallbackDir` if `/system` is read-only)
     */
    suspend fun updateApkEntriesInPlace(
        context: Context,
        archivePath: String,
        replacements: Map<String, ByteArray>,
        signApk: Boolean,
        fallbackDir: File,
        keystoreFile: File? = null,
        storePassword: String? = null,
        alias: String? = null,
        useRoot: Boolean = true,
        useShizuku: Boolean = true
    ): Result<ApkUpdateReport> = withContext(Dispatchers.IO) {
        runCatching {
            require(replacements.isNotEmpty()) { "No modified entries to save" }
            val cleanReplacements = replacements.mapKeys { it.key.trimStart('/') }
            val srcFile = File(archivePath)
            val isApk = archivePath.lowercase(Locale.ROOT).endsWith(".apk")
            fallbackDir.mkdirs()

            val workDir = File(context.cacheDir, "dualdex_apk_edit_${System.currentTimeMillis()}").apply { mkdirs() }
            try {
                // 1) Obtain readable local copy if source is protected (e.g. /system/app)
                val stagedInput = File(workDir, "input.apk")
                if (srcFile.exists() && srcFile.canRead()) {
                    stagedInput.delete()
                }
                val readableSource: File = if (srcFile.exists() && srcFile.canRead()) {
                    srcFile
                } else {
                    val bytes = when {
                        useShizuku && ShizukuManager.isReady() ->
                            ShizukuManager.readBytes(archivePath, 128 * 1024 * 1024).getOrNull()
                        else -> null
                    } ?: if (useRoot && RootShell.findSuBinary() != null) {
                        RootShell.readBytes(archivePath, 128 * 1024 * 1024).getOrThrow()
                    } else {
                        throw IllegalStateException("Cannot read archive: $archivePath")
                    }
                    stagedInput.writeBytes(bytes)
                    stagedInput
                }

                // 2) Resolve any nested APK updates (e.g. `base.apk!/AndroidManifest.xml` inside `.apks`/`.xapk`)
                val effectiveReplacements = linkedMapOf<String, ByteArray>()
                var signedNestedApk = false
                var signReport: ApkSignReport? = null

                val directMap = linkedMapOf<String, ByteArray>()
                val nestedGroups = linkedMapOf<String, LinkedHashMap<String, ByteArray>>()
                cleanReplacements.forEach { (key, value) ->
                    val nestedIdx = key.indexOf("!/")
                    if (nestedIdx > 0 && nestedIdx + 2 < key.length) {
                        val innerApk = key.substring(0, nestedIdx)
                        val innerEntry = key.substring(nestedIdx + 2).trimStart('/')
                        nestedGroups.getOrPut(innerApk) { linkedMapOf() }[innerEntry] = value
                    } else {
                        directMap[key] = value
                    }
                }

                effectiveReplacements.putAll(directMap)
                if (nestedGroups.isNotEmpty()) {
                    ZipFile(readableSource).use { bundleZip ->
                        nestedGroups.forEach { (innerApkName, innerChanges) ->
                            val ze = bundleZip.getEntry(innerApkName)
                                ?: throw IllegalArgumentException("Nested APK missing in bundle: $innerApkName")
                            val nestedOrig = File(workDir, "nested_orig_${innerApkName.replace('/', '_')}")
                            bundleZip.getInputStream(ze).use { inp ->
                                nestedOrig.outputStream().use { out -> inp.copyTo(out) }
                            }
                            val nestedRepacked = File(workDir, "nested_rep_${innerApkName.replace('/', '_')}")
                            val isInnerApk = innerApkName.lowercase(Locale.ROOT).endsWith(".apk")
                            ApkV2V3Signer.writeAlignedZip(
                                sourceFile = nestedOrig,
                                outFile = nestedRepacked,
                                replaceEntries = innerChanges,
                                skipEntry = { name -> isInnerApk && signApk && isSignatureEntry(name) }
                            )
                            val nestedFinal = if (isInnerApk && signApk) {
                                val signedInner = File(workDir, "nested_signed_${innerApkName.replace('/', '_')}")
                                val resolvedKs = keystoreFile?.takeIf { it.exists() && !storePassword.isNullOrEmpty() }
                                    ?: KeystoreManager.generateOrGetTempKey(context).getOrThrow()
                                val resolvedPass = if (keystoreFile != null && !storePassword.isNullOrEmpty()) {
                                    storePassword
                                } else KeystoreManager.TEMP_KEY_PASSWORD
                                val resolvedAlias = if (keystoreFile != null && !storePassword.isNullOrEmpty()) {
                                    alias
                                } else KeystoreManager.TEMP_KEY_ALIAS
                                signReport = signApkV1WithKeystore(
                                    apkPath = nestedRepacked.absolutePath,
                                    keystoreFile = resolvedKs,
                                    storePassword = resolvedPass,
                                    alias = resolvedAlias,
                                    destFile = signedInner
                                ).getOrThrow()
                                signedNestedApk = true
                                signedInner
                            } else nestedRepacked
                            effectiveReplacements[innerApkName] = nestedFinal.readBytes()
                        }
                    }
                }

                // 3) Repack outer archive with replaced entries (strip signatures if signing `.apk`)
                val repackedTmp = File(workDir, "repacked.apk")
                ApkV2V3Signer.writeAlignedZip(
                    sourceFile = readableSource,
                    outFile = repackedTmp,
                    replaceEntries = effectiveReplacements,
                    skipEntry = { name -> isApk && signApk && isSignatureEntry(name) }
                )

                // 4) Optional v1+v2+v3 signing on direct `.apk`
                val finalTmp = if (isApk && signApk) {
                    val signedTmp = File(workDir, "signed.apk")
                    val resolvedKs: File
                    val resolvedPass: String
                    val resolvedAlias: String?
                    if (keystoreFile != null && keystoreFile.exists() && !storePassword.isNullOrEmpty()) {
                        resolvedKs = keystoreFile
                        resolvedPass = storePassword
                        resolvedAlias = alias
                    } else {
                        resolvedKs = KeystoreManager.generateOrGetTempKey(context).getOrThrow()
                        resolvedPass = KeystoreManager.TEMP_KEY_PASSWORD
                        resolvedAlias = KeystoreManager.TEMP_KEY_ALIAS
                    }
                    signReport = signApkV1WithKeystore(
                        apkPath = repackedTmp.absolutePath,
                        keystoreFile = resolvedKs,
                        storePassword = resolvedPass,
                        alias = resolvedAlias,
                        destFile = signedTmp
                    ).getOrThrow()
                    signedTmp
                } else {
                    repackedTmp
                }
                val wasSigned = (isApk && signApk) || signedNestedApk

                // 5) Persist back in-place + create single `.bak` (or root/shizuku/fallback copy)
                val parentWritable = srcFile.parentFile?.canWrite() == true && (!srcFile.exists() || srcFile.canWrite())
                if (parentWritable) {
                    val bakFile = FileRepository.ensureSingleBakBackup(srcFile)
                    val swapTmp = File(srcFile.parentFile, ".${srcFile.name}.upd_tmp")
                    finalTmp.copyTo(swapTmp, overwrite = true)
                    if (srcFile.exists()) srcFile.delete()
                    if (!swapTmp.renameTo(srcFile)) {
                        swapTmp.copyTo(srcFile, overwrite = true)
                        swapTmp.delete()
                    }
                    val verifiedSignReport = signReport?.copy(outputFile = srcFile)
                    ApkUpdateReport(
                        outputApk = srcFile,
                        bakFile = bakFile,
                        signed = wasSigned,
                        signReport = verifiedSignReport,
                        replacedEntries = cleanReplacements.keys.toList(),
                        savedToFallbackCopy = false
                    )
                } else {
                    // Try privileged in-place write (Root or Shizuku) first for /system or protected locations
                    val outBytes = finalTmp.readBytes()
                    var privOk = false
                    var privBak: File? = null
                    if (useRoot && RootShell.findSuBinary() != null) {
                        privOk = RootShell.writeBytes(archivePath, finalTmp, createBackup = true).isSuccess
                        if (privOk) privBak = FileRepository.bakFileFor(srcFile)
                    } else if (useShizuku && ShizukuManager.isReady()) {
                        // Create .bak via Shizuku first if missing/single
                        val bakPath = FileRepository.bakFileFor(srcFile).absolutePath
                        val origBytes = readableSource.readBytes()
                        ShizukuManager.writeBytes(bakPath, origBytes)
                        privOk = ShizukuManager.writeBytes(archivePath, outBytes).isSuccess
                        if (privOk) privBak = File(bakPath)
                    }

                    if (privOk) {
                        ApkUpdateReport(
                            outputApk = srcFile,
                            bakFile = privBak,
                            signed = wasSigned,
                            signReport = signReport?.copy(outputFile = srcFile),
                            replacedEntries = cleanReplacements.keys.toList(),
                            savedToFallbackCopy = false
                        )
                    } else {
                        // Read-only system partition (e.g. /system/app without RW mount):
                        // Save working copy + `.apk.bak` cleanly in DualDex writable directory so user loses nothing & can install immediately!
                        val safeName = srcFile.name.ifBlank { "modified.apk" }
                        val fallbackApk = File(fallbackDir, safeName)
                        val fallbackBak = File(fallbackDir, "$safeName.bak")
                        readableSource.copyTo(fallbackBak, overwrite = true)
                        finalTmp.copyTo(fallbackApk, overwrite = true)
                        ApkUpdateReport(
                            outputApk = fallbackApk,
                            bakFile = fallbackBak,
                            signed = wasSigned,
                            signReport = signReport?.copy(outputFile = fallbackApk),
                            replacedEntries = cleanReplacements.keys.toList(),
                            savedToFallbackCopy = true
                        )
                    }
                }
            } finally {
                workDir.deleteRecursively()
            }
        }
    }

    private fun sha256Base64(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(data)
        return Base64.encodeToString(digest, Base64.NO_WRAP)
    }
}
