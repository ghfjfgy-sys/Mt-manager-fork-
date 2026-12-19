package com.example.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.nio.charset.StandardCharsets
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipFile

data class KeystoreInfo(
    val fileName: String,
    val filePath: String,
    val format: String,
    val aliases: List<KeyAliasDetail>
)

data class KeyAliasDetail(
    val alias: String,
    val subjectDn: String,
    val issuerDn: String,
    val validFrom: String,
    val validUntil: String,
    val sha1: String,
    val sha256: String,
    val algorithm: String
)

data class ExtractedAppCert(
    val sourceEntry: String,
    val subjectDn: String,
    val issuerDn: String,
    val validUntil: String,
    val sha1: String,
    val sha256: String,
    val algorithm: String,
    val pem: String
)

/**
 * Smart Keystore / Signature Key manager backed by Java Security APIs (`KeyStore`, `KeyPairGenerator`,
 * `Signature`, `CertificateFactory`, `MessageDigest`):
 * - Import & inspect `.jks`, `.keystore`, `.p12`, `.pfx`, `.bks` files
 * - Generate real RSA-2048 self-signed PKCS12 keystores (`.p12`) with zero external dependencies
 * - One-tap disposable test/temp key (`temp_test.p12`)
 * - Extract & save public X.509 signing certificates (`.pem`) from any APK for inspection
 */
object KeystoreManager {

    const val TEMP_KEY_FILENAME = "temp_test.p12"
    const val TEMP_KEY_PASSWORD = "dualdex"
    const val TEMP_KEY_ALIAS = "temp"

    fun keysDir(context: Context): File = DualDexDirs.keysDir(context)

    fun listSavedKeys(context: Context): List<File> {
        val exts = setOf("jks", "keystore", "p12", "pfx", "bks")
        val primary = keysDir(context).listFiles()
            ?.filter { it.isFile && it.extension.lowercase() in exts }
            .orEmpty()
        val legacyDir = File(context.filesDir, "signing_keys")
        val legacy = if (legacyDir.exists() && legacyDir.absolutePath != keysDir(context).absolutePath) {
            legacyDir.listFiles()?.filter { it.isFile && it.extension.lowercase() in exts }.orEmpty()
        } else emptyList()
        return (primary + legacy).distinctBy { it.name }.sortedBy { it.name.lowercase() }
    }

    suspend fun importKeystore(context: Context, sourceFile: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dest = File(keysDir(context), sourceFile.name)
            sourceFile.copyTo(dest, overwrite = true)
            dest
        }
    }

    /**
     * Generates a real RSA-2048 self-signed X.509 v3 certificate and saves it as a standard
     * PKCS12 keystore (`.p12`) inside `DualDex/keys/`.
     */
    suspend fun generateKeystore(
        destFile: File,
        alias: String,
        password: String,
        commonName: String,
        organization: String = "DualDex",
        country: String = "US",
        validityYears: Int = 25
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanAlias = alias.trim().ifBlank { "key" }
            require(password.length >= 6) { "Password must be at least 6 characters" }
            val years = validityYears.coerceIn(1, 50)
            destFile.parentFile?.mkdirs()

            val kpg = KeyPairGenerator.getInstance("RSA")
            kpg.initialize(2048, SecureRandom())
            val keyPair = kpg.generateKeyPair()

            val nowMs = System.currentTimeMillis()
            val notBefore = Date(nowMs - 60_000L)
            val notAfter = Date(nowMs + years.toLong() * 365L * 24L * 60L * 60L * 1000L)
            val cert = buildSelfSignedX509Certificate(
                publicKey = keyPair.public,
                privateKey = keyPair.private,
                cn = commonName.trim().ifBlank { "DualDex User" },
                org = organization.trim().ifBlank { "DualDex" },
                country = country.trim().uppercase(Locale.ROOT).take(2).ifBlank { "US" },
                notBefore = notBefore,
                notAfter = notAfter
            )

            val ks = KeyStore.getInstance("PKCS12")
            ks.load(null, null)
            ks.setKeyEntry(cleanAlias, keyPair.private, password.toCharArray(), arrayOf(cert))
            FileOutputStream(destFile).use { out ->
                ks.store(out, password.toCharArray())
            }
            destFile
        }
    }

    suspend fun generateOrGetTempKey(context: Context): Result<File> = withContext(Dispatchers.IO) {
        val target = File(keysDir(context), TEMP_KEY_FILENAME)
        if (target.exists() && target.length() > 0L) {
            return@withContext Result.success(target)
        }
        generateKeystore(
            destFile = target,
            alias = TEMP_KEY_ALIAS,
            password = TEMP_KEY_PASSWORD,
            commonName = "DualDex Temp Key",
            organization = "Temporary",
            country = "US",
            validityYears = 2
        )
    }

    /**
     * Extracts the public X.509 signing certificate(s) embedded inside an APK (`META-INF` or
     * PackageManager). Note: private signing keys are NEVER stored inside APKs.
     */
    suspend fun extractAppPublicCertificates(context: Context, apkPath: String): Result<List<ExtractedAppCert>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val apkFile = File(apkPath)
                require(apkFile.exists()) { "APK not found: $apkPath" }

                val certs = mutableListOf<Pair<String, X509Certificate>>()
                val cf = CertificateFactory.getInstance("X.509")

                // 1) Try PackageManager (handles v2/v3-only APKs too)
                runCatching {
                    val pm = context.packageManager
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        @Suppress("DEPRECATION")
                        val info = pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES)
                        val sigs = info?.signingInfo?.let {
                            if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory
                        }.orEmpty()
                        sigs.forEachIndexed { idx, sig ->
                            val c = cf.generateCertificate(ByteArrayInputStream(sig.toByteArray())) as? X509Certificate
                            if (c != null) certs.add("v2/v3 signer #$idx" to c)
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        val info = pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)
                        @Suppress("DEPRECATION")
                        info?.signatures.orEmpty().forEachIndexed { idx, sig ->
                            val c = cf.generateCertificate(ByteArrayInputStream(sig.toByteArray())) as? X509Certificate
                            if (c != null) certs.add("signer #$idx" to c)
                        }
                    }
                }

                // 2) Also scan META-INF/*.RSA / .DSA / .EC / .CER inside the ZIP (handles JAR v1)
                if (certs.isEmpty()) {
                    ZipFile(apkFile).use { zf ->
                        for (e in zf.entries().toList()) {
                            val upper = e.name.uppercase(Locale.ROOT)
                            if (!upper.startsWith("META-INF/")) continue
                            if (upper.endsWith(".RSA") || upper.endsWith(".DSA") || upper.endsWith(".EC") || upper.endsWith(".CER")) {
                                runCatching {
                                    zf.getInputStream(e).use { input ->
                                        cf.generateCertificates(input).forEach { cert ->
                                            if (cert is X509Certificate) certs.add(e.name to cert)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                certs.map { (src, c) ->
                    val enc = c.encoded
                    val b64 = Base64.encodeToString(enc, Base64.NO_WRAP).chunked(64).joinToString("\n")
                    val pem = "-----BEGIN CERTIFICATE-----\n$b64\n-----END CERTIFICATE-----\n"
                    ExtractedAppCert(
                        sourceEntry = src,
                        subjectDn = c.subjectX500Principal.name,
                        issuerDn = c.issuerX500Principal.name,
                        validUntil = c.notAfter.toString(),
                        sha1 = digestHex(enc, "SHA-1"),
                        sha256 = digestHex(enc, "SHA-256"),
                        algorithm = "${c.sigAlgName} (${c.publicKey.algorithm})",
                        pem = pem
                    )
                }.distinctBy { it.sha256 }
            }
        }

    suspend fun savePublicCertPem(context: Context, nameHint: String, pem: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val safe = nameHint.replace(Regex("[^a-zA-Z0-9._-]"), "_").trim('_').ifBlank { "app" }
                val file = File(keysDir(context), "${safe}_cert.pem")
                file.writeText(pem, StandardCharsets.UTF_8)
                file
            }
        }

    suspend fun inspectKeystore(file: File, password: String): Result<KeystoreInfo> = withContext(Dispatchers.IO) {
        runCatching {
            require(file.exists()) { "Keystore file not found: ${file.absolutePath}" }
            val candidates = when (file.extension.lowercase()) {
                "p12", "pfx" -> listOf("PKCS12", "JKS", "BKS")
                "bks" -> listOf("BKS", "PKCS12", "JKS")
                else -> listOf("JKS", "PKCS12", "BKS")
            }
            var loaded: Pair<String, KeyStore>? = null
            var lastErr: Throwable? = null
            for (fmt in candidates) {
                try {
                    val ks = KeyStore.getInstance(fmt)
                    FileInputStream(file).use { ks.load(it, password.toCharArray()) }
                    loaded = fmt to ks
                    break
                } catch (t: Throwable) {
                    lastErr = t
                }
            }
            val (format, ks) = loaded ?: throw IllegalStateException(
                lastErr?.message ?: "Could not open keystore (wrong password or unsupported format)"
            )
            val details = mutableListOf<KeyAliasDetail>()
            val aliases = ks.aliases()
            while (aliases.hasMoreElements()) {
                val alias = aliases.nextElement()
                val cert = ks.getCertificate(alias) as? X509Certificate
                if (cert != null) {
                    val enc = cert.encoded
                    details.add(
                        KeyAliasDetail(
                            alias = alias,
                            subjectDn = cert.subjectX500Principal.name,
                            issuerDn = cert.issuerX500Principal.name,
                            validFrom = cert.notBefore.toString(),
                            validUntil = cert.notAfter.toString(),
                            sha1 = digestHex(enc, "SHA-1"),
                            sha256 = digestHex(enc, "SHA-256"),
                            algorithm = "${cert.sigAlgName} (${cert.publicKey.algorithm})"
                        )
                    )
                } else {
                    details.add(
                        KeyAliasDetail(
                            alias = alias,
                            subjectDn = "(no X.509 certificate)",
                            issuerDn = "",
                            validFrom = "",
                            validUntil = "",
                            sha1 = "",
                            sha256 = "",
                            algorithm = ""
                        )
                    )
                }
            }
            KeystoreInfo(file.name, file.absolutePath, format, details)
        }
    }

    suspend fun deleteKeystore(file: File): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (file.exists() && !file.delete()) {
                throw IllegalStateException("Could not delete ${file.name}")
            }
        }
    }

    private fun digestHex(bytes: ByteArray, algo: String): String {
        val md = MessageDigest.getInstance(algo).digest(bytes)
        return md.joinToString(":") { "%02X".format(it.toInt() and 0xFF) }
    }

    // --- Minimal Pure-Kotlin DER X.509 v3 Self-Signed Certificate Builder ---

    private val OID_SHA256_WITH_RSA = intArrayOf(1, 2, 840, 113549, 1, 1, 11)
    private val OID_CN = intArrayOf(2, 5, 4, 3)
    private val OID_O = intArrayOf(2, 5, 4, 10)
    private val OID_C = intArrayOf(2, 5, 4, 6)

    private fun buildSelfSignedX509Certificate(
        publicKey: PublicKey,
        privateKey: PrivateKey,
        cn: String,
        org: String,
        country: String,
        notBefore: Date,
        notAfter: Date
    ): X509Certificate {
        val sigAlgId = derSeq(derOid(OID_SHA256_WITH_RSA), derNull())
        val name = derSeq(
            derRdn(OID_C, country, printable = true),
            derRdn(OID_O, org, printable = false),
            derRdn(OID_CN, cn, printable = false)
        )
        val serial = BigInteger(63, SecureRandom()).add(BigInteger.ONE)
        val validity = derSeq(derUtcOrGenTime(notBefore), derUtcOrGenTime(notAfter))
        val version = derTag(0xA0, derInt(BigInteger.valueOf(2))) // v3

        val tbs = derSeq(
            version,
            derInt(serial),
            sigAlgId,
            name,
            validity,
            name,
            publicKey.encoded
        )

        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(privateKey)
        signer.update(tbs)
        val sigBytes = signer.sign()

        val fullCertDer = derSeq(
            tbs,
            sigAlgId,
            derBitString(sigBytes)
        )
        val cf = CertificateFactory.getInstance("X.509")
        return cf.generateCertificate(ByteArrayInputStream(fullCertDer)) as X509Certificate
    }

    private fun derRdn(oid: IntArray, value: String, printable: Boolean): ByteArray {
        val valTag = if (printable) 0x13 else 0x0C // PrintableString / UTF8String
        val valDer = derTag(valTag, value.toByteArray(StandardCharsets.UTF_8))
        return derTag(0x31, derSeq(derOid(oid), valDer))
    }

    private fun derUtcOrGenTime(date: Date): ByteArray {
        val yearFormat = SimpleDateFormat("yyyy", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val year = yearFormat.format(date).toInt()
        return if (year in 1950..2049) {
            val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            derTag(0x17, fmt.format(date).toByteArray(StandardCharsets.US_ASCII))
        } else {
            val fmt = SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            derTag(0x18, fmt.format(date).toByteArray(StandardCharsets.US_ASCII))
        }
    }

    private fun derSeq(vararg parts: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        parts.forEach { out.write(it) }
        return derTag(0x30, out.toByteArray())
    }

    private fun derInt(v: BigInteger): ByteArray = derTag(0x02, v.toByteArray())

    private fun derNull(): ByteArray = byteArrayOf(0x05, 0x00)

    private fun derBitString(bytes: ByteArray): ByteArray {
        val out = ByteArray(bytes.size + 1)
        out[0] = 0
        System.arraycopy(bytes, 0, out, 1, bytes.size)
        return derTag(0x03, out)
    }

    private fun derOid(arcs: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(arcs[0] * 40 + arcs[1])
        for (i in 2 until arcs.size) {
            writeBase128(out, arcs[i])
        }
        return derTag(0x06, out.toByteArray())
    }

    private fun writeBase128(out: ByteArrayOutputStream, value: Int) {
        if (value == 0) {
            out.write(0)
            return
        }
        val stack = IntArray(5)
        var n = value
        var idx = 0
        while (n > 0) {
            stack[idx++] = n and 0x7F
            n = n ushr 7
        }
        for (i in idx - 1 downTo 0) {
            val b = if (i > 0) stack[i] or 0x80 else stack[i]
            out.write(b)
        }
    }

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        val len = content.size
        if (len < 128) {
            out.write(len)
        } else {
            val lenBytes = mutableListOf<Byte>()
            var n = len
            while (n > 0) {
                lenBytes.add(0, (n and 0xFF).toByte())
                n = n ushr 8
            }
            out.write(0x80 or lenBytes.size)
            lenBytes.forEach { out.write(it.toInt() and 0xFF) }
        }
        out.write(content)
        return out.toByteArray()
    }
}
