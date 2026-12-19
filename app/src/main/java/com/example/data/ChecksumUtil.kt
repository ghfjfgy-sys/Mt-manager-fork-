package com.example.data

import android.content.Context
import android.net.Uri
import com.example.model.ChecksumReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipFile

object ChecksumUtil {

    suspend fun computeForLocalFile(file: File): ChecksumReport = withContext(Dispatchers.IO) {
        FileInputStream(file).use { computeFromStream(it) }
    }

    suspend fun computeForArchiveEntry(archivePath: String, entryPath: String): ChecksumReport =
        withContext(Dispatchers.IO) {
            ZipFile(archivePath).use { zip ->
                val entry = zip.getEntry(entryPath)
                    ?: throw IllegalArgumentException("Entry not found in archive: $entryPath")
                zip.getInputStream(entry).use { computeFromStream(it) }
            }
        }

    suspend fun computeForUri(context: Context, uriString: String): ChecksumReport =
        withContext(Dispatchers.IO) {
            val stream = context.contentResolver.openInputStream(Uri.parse(uriString))
                ?: throw IllegalStateException("Cannot open URI stream")
            stream.use { computeFromStream(it) }
        }

    private fun computeFromStream(stream: InputStream): ChecksumReport {
        val crc = CRC32()
        val md5 = MessageDigest.getInstance("MD5")
        val sha1 = MessageDigest.getInstance("SHA-1")
        val sha256 = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        var read: Int
        while (stream.read(buffer).also { read = it } != -1) {
            crc.update(buffer, 0, read)
            md5.update(buffer, 0, read)
            sha1.update(buffer, 0, read)
            sha256.update(buffer, 0, read)
        }
        return ChecksumReport(
            crc32 = crc.value.toString(16).uppercase().padStart(8, '0'),
            md5 = md5.digest().toHex(),
            sha1 = sha1.digest().toHex(),
            sha256 = sha256.digest().toHex()
        )
    }

    fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
