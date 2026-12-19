package com.example.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.X509EncodedKeySpec
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Pure-Kotlin implementation of Android **APK Signature Scheme v2** (block ID `0x7109871a`)
 * and **APK Signature Scheme v3** (block ID `0xf05368c0`), plus exact offset-aware 4-byte
 * (and 4096-byte page alignment for `.so` / `resources.arsc`) zipalign.
 *
 * Produces real cryptographically verifiable APK Signing Blocks accepted by Android 7–17.
 */
object ApkV2V3Signer {

    const val APK_SIG_BLOCK_V2_ID: Int = 0x7109871a
    const val APK_SIG_BLOCK_V3_ID: Int = 0xf05368c0.toInt()
    private val APK_SIG_BLOCK_MAGIC = "APK Sig Block 42".toByteArray(Charsets.US_ASCII)

    private const val CHUNK_SIZE_BYTES = 1024 * 1024 // 1 MB official AOSP chunk size
    private const val CONTENT_DIGEST_CHUNKED_SHA256 = 0x0103 // RSASSA-PKCS1-v1_5 with SHA-256
    private const val SIG_ECDSA_WITH_SHA256 = 0x0201
    private const val SIG_DSA_WITH_SHA256 = 0x0301
    private const val V3_MIN_SDK = 28
    private const val V3_MAX_SDK = Int.MAX_VALUE

    data class V2V3Verification(
        val hasSigningBlock: Boolean,
        val hasV2: Boolean,
        val hasV3: Boolean,
        val v2SignatureValid: Boolean,
        val v3SignatureValid: Boolean,
        val certificateSubject: String?,
        val error: String? = null
    )

    /**
     * Exact-offset zipalign write helper: writes entries to [outFile] ensuring uncompressed
     * (`STORED`) entries have their **actual data payload offset** aligned to 4 bytes
     * (and uncompressed `.so` native libraries aligned to 4096-byte page boundaries).
     */
    fun writeAlignedZip(
        sourceFile: File,
        outFile: File,
        extraEntries: List<Pair<String, ByteArray>> = emptyList(),
        skipEntry: (String) -> Boolean = { false },
        replaceEntries: Map<String, ByteArray> = emptyMap()
    ): Int {
        outFile.parentFile?.mkdirs()
        var written = 0
        var runningOffset = 0L
        val seenNames = HashSet<String>()

        // Track exact offset using a CountingOutputStream around FileOutputStream
        val rawFos = outFile.outputStream().buffered(64 * 1024)
        val counting = CountingOutputStream(rawFos)
        ZipOutputStream(counting).use { zos ->
            zos.setLevel(6)
            ZipFile(sourceFile).use { zf ->
                for (entry in zf.entries().toList()) {
                    if (entry.isDirectory || skipEntry(entry.name)) continue
                    seenNames.add(entry.name)
                    val data = replaceEntries[entry.name] ?: zf.getInputStream(entry).use { it.readBytes() }
                    val isSo = entry.name.lowercase(Locale.ROOT).endsWith(".so")
                    val isArsc = entry.name.equals("resources.arsc", ignoreCase = true)
                    val shouldStore = entry.method == ZipEntry.STORED || isArsc || isSo
                    val alignTo = if (isSo && shouldStore) 4096 else if (shouldStore) 4 else 1

                    zos.flush()
                    runningOffset = counting.count
                    val nameBytes = entry.name.toByteArray(Charsets.UTF_8)
                    val outEntry = ZipEntry(entry.name).apply {
                        time = entry.time
                        if (shouldStore) {
                            method = ZipEntry.STORED
                            size = data.size.toLong()
                            compressedSize = data.size.toLong()
                            crc = crc32(data)
                            val payloadWithoutExtra = runningOffset + 30L + nameBytes.size
                            val rem = (payloadWithoutExtra % alignTo).toInt()
                            if (rem != 0) {
                                val pad = alignTo - rem
                                extra = ByteArray(pad)
                            }
                        } else {
                            method = ZipEntry.DEFLATED
                        }
                    }
                    zos.putNextEntry(outEntry)
                    zos.write(data)
                    zos.closeEntry()
                    written++
                }
            }

            for ((name, bytes) in replaceEntries) {
                if (name in seenNames || skipEntry(name)) continue
                val isSo = name.lowercase(Locale.ROOT).endsWith(".so")
                val isArsc = name.equals("resources.arsc", ignoreCase = true)
                val shouldStore = isArsc || isSo
                val alignTo = if (isSo) 4096 else if (shouldStore) 4 else 1
                zos.flush()
                runningOffset = counting.count
                val nameBytes = name.toByteArray(Charsets.UTF_8)
                val outEntry = ZipEntry(name).apply {
                    time = System.currentTimeMillis()
                    if (shouldStore) {
                        method = ZipEntry.STORED
                        size = bytes.size.toLong()
                        compressedSize = bytes.size.toLong()
                        crc = crc32(bytes)
                        val payloadWithoutExtra = runningOffset + 30L + nameBytes.size
                        val rem = (payloadWithoutExtra % alignTo).toInt()
                        if (rem != 0) {
                            extra = ByteArray(alignTo - rem)
                        }
                    } else {
                        method = ZipEntry.DEFLATED
                    }
                }
                zos.putNextEntry(outEntry)
                zos.write(bytes)
                zos.closeEntry()
                written++
            }

            for ((name, bytes) in extraEntries) {
                val outEntry = ZipEntry(name).apply {
                    method = ZipEntry.DEFLATED
                    time = 0L
                }
                zos.putNextEntry(outEntry)
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return written
    }

    /**
     * Injects a genuine APK Signature Scheme v2 + v3 Signing Block into an already-zipped APK file.
     * Mutates [apkFile] atomically via a sibling `.v2tmp` file.
     */
    fun signApkWithV2AndV3(
        apkFile: File,
        privateKey: PrivateKey,
        certChain: List<X509Certificate>
    ): Pair<Int, Int> {
        require(apkFile.exists()) { "APK file missing: ${apkFile.absolutePath}" }
        require(certChain.isNotEmpty()) { "Certificate chain cannot be empty" }

        val sigAlgId = when (privateKey.algorithm.uppercase(Locale.ROOT)) {
            "EC", "ECDSA" -> SIG_ECDSA_WITH_SHA256
            "DSA" -> SIG_DSA_WITH_SHA256
            else -> CONTENT_DIGEST_CHUNKED_SHA256
        }
        val jcaSigName = when (sigAlgId) {
            SIG_ECDSA_WITH_SHA256 -> "SHA256withECDSA"
            SIG_DSA_WITH_SHA256 -> "SHA256withDSA"
            else -> "SHA256withRSA"
        }

        // Locate existing ZIP sections (strip any pre-existing APK Signing Block)
        val sections = parseZipSections(apkFile)
        val entriesEndOffset = sections.entriesEndOffset
        val cdBytes = sections.centralDirectoryBytes
        val eocdBytes = sections.eocdBytes.copyOf()

        // Per AOSP APK Signature Scheme v2/v3 spec, EOCD's central directory offset field
        // is set to the start of the APK Signing Block (= entriesEndOffset) when computing digests.
        val eocdForDigest = eocdBytes.copyOf()
        ByteBuffer.wrap(eocdForDigest).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(16, entriesEndOffset.toInt())

        val contentDigest = computeChunkedSha256Digest(
            apkFile = apkFile,
            section1End = entriesEndOffset,
            section2 = cdBytes,
            section3 = eocdForDigest
        )

        val certBytesList = certChain.map { it.encoded }
        val pubKeyEncoded = certChain.first().publicKey.encoded

        // Build v2 signer block
        val v2SignedData = buildV2SignedData(sigAlgId, contentDigest, certBytesList)
        val v2Sig = signBytes(jcaSigName, privateKey, v2SignedData)
        val v2Signer = buildV2Signer(v2SignedData, sigAlgId, v2Sig, pubKeyEncoded)
        val v2BlockValue = lengthPrefixed(lengthPrefixed(v2Signer))

        // Build v3 signer block
        val v3SignedData = buildV3SignedData(sigAlgId, contentDigest, certBytesList, V3_MIN_SDK, V3_MAX_SDK)
        val v3Sig = signBytes(jcaSigName, privateKey, v3SignedData)
        val v3Signer = buildV3Signer(v3SignedData, V3_MIN_SDK, V3_MAX_SDK, sigAlgId, v3Sig, pubKeyEncoded)
        val v3BlockValue = lengthPrefixed(lengthPrefixed(v3Signer))

        val signingBlock = buildApkSigningBlock(
            listOf(
                APK_SIG_BLOCK_V2_ID to v2BlockValue,
                APK_SIG_BLOCK_V3_ID to v3BlockValue
            )
        )

        val newCdOffset = entriesEndOffset + signingBlock.size.toLong()
        ByteBuffer.wrap(eocdBytes).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(16, newCdOffset.toInt())

        val tmpFile = File(apkFile.parentFile, "${apkFile.name}.v2tmp")
        RandomAccessFile(apkFile, "r").use { raf ->
            tmpFile.outputStream().buffered(64 * 1024).use { out ->
                // Copy ZIP entries (section 1)
                copyRange(raf, 0L, entriesEndOffset, out)
                // Write APK Signing Block (v2 + v3)
                out.write(signingBlock)
                // Write Central Directory (section 2)
                out.write(cdBytes)
                // Write updated EOCD (section 3)
                out.write(eocdBytes)
            }
        }
        if (apkFile.exists()) apkFile.delete()
        if (!tmpFile.renameTo(apkFile)) {
            tmpFile.copyTo(apkFile, overwrite = true)
            tmpFile.delete()
        }
        return APK_SIG_BLOCK_V2_ID to APK_SIG_BLOCK_V3_ID
    }

    /**
     * Parses and cryptographically verifies the APK Signature Scheme v2 & v3 blocks
     * inside [apkFile]. Used by tests and APK inspection.
     */
    fun verifyV2V3Block(apkFile: File): V2V3Verification {
        return runCatching {
            val sections = parseZipSections(apkFile)
            val blockBytes = sections.signingBlockBytes
                ?: return V2V3Verification(false, false, false, false, false, null, "No APK Signing Block")

            val pairs = parseSigningBlockPairs(blockBytes)
            val v2Bytes = pairs[APK_SIG_BLOCK_V2_ID]
            val v3Bytes = pairs[APK_SIG_BLOCK_V3_ID]

            val eocdForDigest = sections.eocdBytes.copyOf()
            ByteBuffer.wrap(eocdForDigest).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(16, sections.entriesEndOffset.toInt())
            val expectedDigest = computeChunkedSha256Digest(
                apkFile = apkFile,
                section1End = sections.entriesEndOffset,
                section2 = sections.centralDirectoryBytes,
                section3 = eocdForDigest
            )

            var v2Ok = false
            var v3Ok = false
            var subject: String? = null

            if (v2Bytes != null) {
                val (valid, subj) = verifySignerBlock(v2Bytes, expectedDigest, isV3 = false)
                v2Ok = valid
                if (subj != null) subject = subj
            }
            if (v3Bytes != null) {
                val (valid, subj) = verifySignerBlock(v3Bytes, expectedDigest, isV3 = true)
                v3Ok = valid
                if (subject == null && subj != null) subject = subj
            }

            V2V3Verification(
                hasSigningBlock = true,
                hasV2 = v2Bytes != null,
                hasV3 = v3Bytes != null,
                v2SignatureValid = v2Ok,
                v3SignatureValid = v3Ok,
                certificateSubject = subject
            )
        }.getOrElse {
            V2V3Verification(false, false, false, false, false, null, it.message)
        }
    }

    private fun verifySignerBlock(blockValue: ByteArray, expectedDigest: ByteArray, isV3: Boolean): Pair<Boolean, String?> {
        val signersBuf = readLenPrefixed(ByteBuffer.wrap(blockValue).order(ByteOrder.LITTLE_ENDIAN))
        val signerBuf = readLenPrefixed(signersBuf)
        val signedDataBytes = readLenPrefixedBytes(signerBuf)
        if (isV3) {
            signerBuf.int // minSdk
            signerBuf.int // maxSdk
        }
        val sigsBuf = readLenPrefixed(signerBuf)
        val firstSigEntry = readLenPrefixed(sigsBuf)
        val sigAlgId = firstSigEntry.int
        val sigBytes = readLenPrefixedBytes(firstSigEntry)
        val pubKeyBytes = readLenPrefixedBytes(signerBuf)

        // Parse signedData
        val sdBuf = ByteBuffer.wrap(signedDataBytes).order(ByteOrder.LITTLE_ENDIAN)
        val digestsBuf = readLenPrefixed(sdBuf)
        val firstDigest = readLenPrefixed(digestsBuf)
        firstDigest.int // algId
        val actualDigest = readLenPrefixedBytes(firstDigest)
        val certsBuf = readLenPrefixed(sdBuf)
        val firstCertBytes = readLenPrefixedBytes(certsBuf)

        if (!actualDigest.contentEquals(expectedDigest)) return false to null

        val certFactory = CertificateFactory.getInstance("X.509")
        val cert = certFactory.generateCertificate(firstCertBytes.inputStream()) as X509Certificate
        val keyAlg = cert.publicKey.algorithm
        val pubKey = KeyFactory.getInstance(keyAlg).generatePublic(X509EncodedKeySpec(pubKeyBytes))
        val jcaSigName = when (sigAlgId) {
            SIG_ECDSA_WITH_SHA256 -> "SHA256withECDSA"
            SIG_DSA_WITH_SHA256 -> "SHA256withDSA"
            else -> "SHA256withRSA"
        }
        val verifier = Signature.getInstance(jcaSigName).apply {
            initVerify(pubKey)
            update(signedDataBytes)
        }
        return verifier.verify(sigBytes) to cert.subjectX500Principal.name
    }

    // --- Binary encoding helpers ---

    private fun buildV2SignedData(sigAlgId: Int, digest: ByteArray, certs: List<ByteArray>): ByteArray {
        val digestsSeq = lengthPrefixed(
            concat(leInt(sigAlgId), lengthPrefixed(digest))
        )
        val certsSeq = concat(*certs.map { lengthPrefixed(it) }.toTypedArray())
        val attrs = ByteArray(0)
        return concat(
            lengthPrefixed(digestsSeq),
            lengthPrefixed(certsSeq),
            lengthPrefixed(attrs)
        )
    }

    private fun buildV3SignedData(
        sigAlgId: Int,
        digest: ByteArray,
        certs: List<ByteArray>,
        minSdk: Int,
        maxSdk: Int
    ): ByteArray {
        val digestsSeq = lengthPrefixed(
            concat(leInt(sigAlgId), lengthPrefixed(digest))
        )
        val certsSeq = concat(*certs.map { lengthPrefixed(it) }.toTypedArray())
        val attrs = ByteArray(0)
        return concat(
            lengthPrefixed(digestsSeq),
            lengthPrefixed(certsSeq),
            leInt(minSdk),
            leInt(maxSdk),
            lengthPrefixed(attrs)
        )
    }

    private fun buildV2Signer(
        signedData: ByteArray,
        sigAlgId: Int,
        signature: ByteArray,
        publicKeyEncoded: ByteArray
    ): ByteArray {
        val sigEntry = lengthPrefixed(concat(leInt(sigAlgId), lengthPrefixed(signature)))
        return concat(
            lengthPrefixed(signedData),
            lengthPrefixed(sigEntry),
            lengthPrefixed(publicKeyEncoded)
        )
    }

    private fun buildV3Signer(
        signedData: ByteArray,
        minSdk: Int,
        maxSdk: Int,
        sigAlgId: Int,
        signature: ByteArray,
        publicKeyEncoded: ByteArray
    ): ByteArray {
        val sigEntry = lengthPrefixed(concat(leInt(sigAlgId), lengthPrefixed(signature)))
        return concat(
            lengthPrefixed(signedData),
            leInt(minSdk),
            leInt(maxSdk),
            lengthPrefixed(sigEntry),
            lengthPrefixed(publicKeyEncoded)
        )
    }

    private fun buildApkSigningBlock(pairs: List<Pair<Int, ByteArray>>): ByteArray {
        val pairsOut = ByteArrayOutputStream()
        for ((id, value) in pairs) {
            val entrySize = 4L + value.size.toLong()
            pairsOut.write(leLong(entrySize))
            pairsOut.write(leInt(id))
            pairsOut.write(value)
        }
        val pairsBytes = pairsOut.toByteArray()
        val sizeOfBlock = pairsBytes.size.toLong() + 8L + 16L // pairs + trailing uint64 + 16-byte magic
        return concat(
            leLong(sizeOfBlock),
            pairsBytes,
            leLong(sizeOfBlock),
            APK_SIG_BLOCK_MAGIC
        )
    }

    private fun parseSigningBlockPairs(blockBytes: ByteArray): Map<Int, ByteArray> {
        val buf = ByteBuffer.wrap(blockBytes).order(ByteOrder.LITTLE_ENDIAN)
        val sizeTop = buf.getLong(0)
        val pairsEnd = blockBytes.size - 24
        val result = linkedMapOf<Int, ByteArray>()
        var pos = 8
        while (pos < pairsEnd && sizeTop > 0) {
            val len = buf.getLong(pos).toInt()
            pos += 8
            val id = buf.getInt(pos)
            val valLen = len - 4
            val value = blockBytes.copyOfRange(pos + 4, pos + 4 + valLen)
            result[id] = value
            pos += len
        }
        return result
    }

    private fun computeChunkedSha256Digest(
        apkFile: File,
        section1End: Long,
        section2: ByteArray,
        section3: ByteArray
    ): ByteArray {
        val chunkDigests = mutableListOf<ByteArray>()
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(CHUNK_SIZE_BYTES)

        fun digestChunk(data: ByteArray, offset: Int, len: Int) {
            md.reset()
            md.update(0xa5.toByte())
            md.update(leInt(len))
            md.update(data, offset, len)
            chunkDigests.add(md.digest())
        }

        // Section 1: ZIP entries (streamed in 1 MB chunks)
        RandomAccessFile(apkFile, "r").use { raf ->
            var remaining = section1End
            while (remaining > 0L) {
                val want = minOf(remaining, CHUNK_SIZE_BYTES.toLong()).toInt()
                var filled = 0
                while (filled < want) {
                    val r = raf.read(buf, filled, want - filled)
                    if (r <= 0) break
                    filled += r
                }
                if (filled <= 0) break
                digestChunk(buf, 0, filled)
                remaining -= filled
            }
        }

        // Section 2: Central Directory
        var off2 = 0
        while (off2 < section2.size) {
            val len = minOf(CHUNK_SIZE_BYTES, section2.size - off2)
            digestChunk(section2, off2, len)
            off2 += len
        }

        // Section 3: EOCD (with cdOffset patched to entriesEndOffset)
        var off3 = 0
        while (off3 < section3.size) {
            val len = minOf(CHUNK_SIZE_BYTES, section3.size - off3)
            digestChunk(section3, off3, len)
            off3 += len
        }

        // Top-level digest
        md.reset()
        md.update(0x5a.toByte())
        md.update(leInt(chunkDigests.size))
        for (cd in chunkDigests) {
            md.update(cd)
        }
        return md.digest()
    }

    private data class ZipSections(
        val entriesEndOffset: Long,
        val signingBlockBytes: ByteArray?,
        val centralDirectoryBytes: ByteArray,
        val eocdBytes: ByteArray
    )

    private fun parseZipSections(file: File): ZipSections {
        RandomAccessFile(file, "r").use { raf ->
            val fileLen = raf.length()
            val maxSearch = minOf(fileLen, 65_535L + 22L).toInt()
            val tail = ByteArray(maxSearch)
            raf.seek(fileLen - maxSearch)
            raf.readFully(tail)

            var eocdRel = -1
            for (i in tail.size - 22 downTo 0) {
                if (tail[i] == 0x50.toByte() && tail[i + 1] == 0x4b.toByte() &&
                    tail[i + 2] == 0x05.toByte() && tail[i + 3] == 0x06.toByte()
                ) {
                    val commentLen = (tail[i + 20].toInt() and 0xFF) or
                        ((tail[i + 21].toInt() and 0xFF) shl 8)
                    if (i + 22 + commentLen == tail.size) {
                        eocdRel = i
                        break
                    }
                }
            }
            require(eocdRel >= 0) { "ZIP End of Central Directory not found" }

            val eocdBytes = tail.copyOfRange(eocdRel, tail.size)
            val eocdBuf = ByteBuffer.wrap(eocdBytes).order(ByteOrder.LITTLE_ENDIAN)
            val cdSize = eocdBuf.getInt(12).toLong() and 0xFFFFFFFFL
            val cdOffset = eocdBuf.getInt(16).toLong() and 0xFFFFFFFFL

            val cdBytes = ByteArray(cdSize.toInt())
            raf.seek(cdOffset)
            raf.readFully(cdBytes)

            // Check if an APK Signing Block sits immediately before the Central Directory
            var entriesEnd = cdOffset
            var existingBlock: ByteArray? = null
            if (cdOffset >= 32L) {
                val footer = ByteArray(24)
                raf.seek(cdOffset - 24L)
                raf.readFully(footer)
                val magic = footer.copyOfRange(8, 24)
                if (magic.contentEquals(APK_SIG_BLOCK_MAGIC)) {
                    val footerSize = ByteBuffer.wrap(footer).order(ByteOrder.LITTLE_ENDIAN).getLong(0)
                    val totalSize = footerSize + 8L
                    if (totalSize in 32L..cdOffset) {
                        entriesEnd = cdOffset - totalSize
                        val rawBlock = ByteArray(totalSize.toInt())
                        raf.seek(entriesEnd)
                        raf.readFully(rawBlock)
                        val headerSize = ByteBuffer.wrap(rawBlock).order(ByteOrder.LITTLE_ENDIAN).getLong(0)
                        if (headerSize == footerSize) {
                            existingBlock = rawBlock
                        } else {
                            entriesEnd = cdOffset
                        }
                    }
                }
            }

            return ZipSections(entriesEnd, existingBlock, cdBytes, eocdBytes)
        }
    }

    private fun copyRange(raf: RandomAccessFile, start: Long, length: Long, out: java.io.OutputStream) {
        raf.seek(start)
        val buf = ByteArray(64 * 1024)
        var rem = length
        while (rem > 0L) {
            val read = raf.read(buf, 0, minOf(rem, buf.size.toLong()).toInt())
            if (read <= 0) break
            out.write(buf, 0, read)
            rem -= read
        }
    }

    private fun signBytes(jcaSigName: String, privateKey: PrivateKey, data: ByteArray): ByteArray {
        return Signature.getInstance(jcaSigName).run {
            initSign(privateKey)
            update(data)
            sign()
        }
    }

    private fun crc32(data: ByteArray): Long {
        val c = CRC32()
        c.update(data)
        return c.value
    }

    private fun leInt(v: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()

    private fun leLong(v: Long): ByteArray =
        ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array()

    private fun lengthPrefixed(data: ByteArray): ByteArray = concat(leInt(data.size), data)

    private fun readLenPrefixedBytes(buf: ByteBuffer): ByteArray {
        val len = buf.int
        require(len >= 0 && len <= buf.remaining()) { "Invalid length prefix: $len" }
        val out = ByteArray(len)
        buf.get(out)
        return out
    }

    private fun readLenPrefixed(buf: ByteBuffer): ByteBuffer {
        val bytes = readLenPrefixedBytes(buf)
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    }

    private fun concat(vararg parts: ByteArray): ByteArray {
        val total = parts.sumOf { it.size }
        val out = ByteArray(total)
        var pos = 0
        for (p in parts) {
            System.arraycopy(p, 0, out, pos, p.size)
            pos += p.size
        }
        return out
    }

    private class CountingOutputStream(private val delegate: java.io.OutputStream) : java.io.OutputStream() {
        var count: Long = 0L
            private set

        override fun write(b: Int) {
            delegate.write(b)
            count++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            delegate.write(b, off, len)
            count += len
        }

        override fun flush() {
            delegate.flush()
        }

        override fun close() {
            delegate.close()
        }
    }
}
