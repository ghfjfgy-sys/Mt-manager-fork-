package com.example.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.X509Certificate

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

/**
 * Real Keystore / Signature Key manager backed by Java Security APIs (`KeyStore`, `MessageDigest`).
 * Inspects `.jks`, `.keystore`, `.p12`, and `.pfx` files with user-supplied passwords
 * (never hardcodes passwords or stores plaintext credentials) and manages keys in app-private storage.
 */
object KeystoreManager {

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
}
