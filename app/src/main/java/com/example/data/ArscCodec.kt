package com.example.data

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class ResStringPool(
    val strings: List<String>,
    val isUtf8: Boolean,
    val flags: Int,
    val chunkOffset: Int,
    val chunkSize: Int,
    val styleCount: Int,
    val stylesRaw: ByteArray
)

data class ArscDocument(
    val rawBytes: ByteArray,
    val tableHeaderSize: Int,
    val packageCount: Int,
    val packageNames: List<String>,
    val globalPool: ResStringPool,
    val trailingBytes: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ArscDocument) return false
        return packageCount == other.packageCount &&
            packageNames == other.packageNames &&
            globalPool == other.globalPool &&
            rawBytes.contentEquals(other.rawBytes)
    }

    override fun hashCode(): Int = rawBytes.contentHashCode()
}

/**
 * Real binary Android `resources.arsc` parser & string-pool editor (`RES_TABLE_TYPE` 0x0002).
 * Supports both UTF-8 and UTF-16LE string pools and cleanly rebuilds valid ARSC chunks
 * after editing resource strings.
 */
object ArscCodec {

    private const val RES_STRING_POOL_TYPE: Int = 0x0001
    private const val RES_TABLE_TYPE: Int = 0x0002
    private const val RES_TABLE_PACKAGE_TYPE: Int = 0x0200
    private const val FLAG_UTF8 = 1 shl 8

    fun parse(bytes: ByteArray): Result<ArscDocument> = runCatching {
        require(bytes.size >= 12) { "File too small for resources.arsc (${bytes.size} bytes)" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val type = buf.getShort(0).toInt() and 0xFFFF
        require(type == RES_TABLE_TYPE) { "Invalid ARSC header type: 0x${type.toString(16)} (expected 0x0002)" }
        val tableHeaderSize = buf.getShort(2).toInt() and 0xFFFF
        val packageCount = buf.getInt(8)

        val pool = parseStringPool(bytes, tableHeaderSize)
            ?: throw IllegalStateException("Global string pool chunk missing or corrupted")

        val trailingStart = (pool.chunkOffset + pool.chunkSize).coerceAtMost(bytes.size)
        val trailing = bytes.copyOfRange(trailingStart, bytes.size)

        // Scan package chunk names for display
        val pkgNames = mutableListOf<String>()
        var cursor = trailingStart
        while (cursor + 268 <= bytes.size && pkgNames.size < packageCount.coerceAtLeast(1)) {
            val cType = buf.getShort(cursor).toInt() and 0xFFFF
            val cSize = buf.getInt(cursor + 4)
            if (cSize <= 0 || cursor + cSize > bytes.size) break
            if (cType == RES_TABLE_PACKAGE_TYPE) {
                val nameBytes = bytes.copyOfRange(cursor + 12, cursor + 12 + 256)
                val name = String(nameBytes, Charsets.UTF_16LE).substringBefore('\u0000').trim()
                if (name.isNotEmpty()) pkgNames.add(name)
            }
            cursor += cSize
        }

        ArscDocument(
            rawBytes = bytes,
            tableHeaderSize = tableHeaderSize,
            packageCount = packageCount,
            packageNames = pkgNames,
            globalPool = pool,
            trailingBytes = trailing
        )
    }

    fun rebuild(doc: ArscDocument, updatedStrings: List<String>): ByteArray {
        val rebuiltPool = encodeStringPool(
            strings = updatedStrings,
            isUtf8 = doc.globalPool.isUtf8,
            flags = doc.globalPool.flags,
            stylesRaw = doc.globalPool.stylesRaw
        )
        val totalSize = doc.tableHeaderSize + rebuiltPool.size + doc.trailingBytes.size
        val out = ByteArray(totalSize)
        System.arraycopy(doc.rawBytes, 0, out, 0, doc.tableHeaderSize)
        val buf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(4, totalSize)
        System.arraycopy(rebuiltPool, 0, out, doc.tableHeaderSize, rebuiltPool.size)
        System.arraycopy(doc.trailingBytes, 0, out, doc.tableHeaderSize + rebuiltPool.size, doc.trailingBytes.size)
        return out
    }

    internal fun parseStringPool(bytes: ByteArray, offset: Int): ResStringPool? {
        if (offset + 28 > bytes.size) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val chunkType = buf.getShort(offset).toInt() and 0xFFFF
        if (chunkType != RES_STRING_POOL_TYPE) return null
        val headerSize = buf.getShort(offset + 2).toInt() and 0xFFFF
        val chunkSize = buf.getInt(offset + 4)
        if (chunkSize < 28 || offset + chunkSize > bytes.size) return null

        val stringCount = buf.getInt(offset + 8).coerceAtLeast(0)
        val styleCount = buf.getInt(offset + 12).coerceAtLeast(0)
        val flags = buf.getInt(offset + 16)
        val stringsStart = buf.getInt(offset + 20)
        val stylesStart = buf.getInt(offset + 24)
        val isUtf8 = (flags and FLAG_UTF8) != 0

        val poolBase = offset + stringsStart
        val list = ArrayList<String>(stringCount)
        for (i in 0 until stringCount) {
            val offPos = offset + headerSize + i * 4
            if (offPos + 4 > bytes.size) break
            val strRelOff = buf.getInt(offPos)
            val strAbs = poolBase + strRelOff
            if (strAbs < 0 || strAbs >= offset + chunkSize) {
                list.add("")
                continue
            }
            val decoded = if (isUtf8) readPoolUtf8(bytes, strAbs) else readPoolUtf16(bytes, strAbs)
            list.add(decoded)
        }
        val stylesRaw = if (styleCount > 0 && stylesStart > 0 && offset + stylesStart < offset + chunkSize) {
            bytes.copyOfRange(offset + stylesStart, offset + chunkSize)
        } else {
            ByteArray(0)
        }
        return ResStringPool(
            strings = list,
            isUtf8 = isUtf8,
            flags = flags,
            chunkOffset = offset,
            chunkSize = chunkSize,
            styleCount = styleCount,
            stylesRaw = stylesRaw
        )
    }

    internal fun encodeStringPool(
        strings: List<String>,
        isUtf8: Boolean,
        flags: Int,
        stylesRaw: ByteArray = ByteArray(0)
    ): ByteArray {
        val headerSize = 28
        val offsets = IntArray(strings.size)
        val dataOut = ByteArrayOutputStream()

        for (i in strings.indices) {
            offsets[i] = dataOut.size()
            val s = strings[i]
            if (isUtf8) {
                writeLengthUtf8(dataOut, s.length)
                val utf8 = s.toByteArray(Charsets.UTF_8)
                writeLengthUtf8(dataOut, utf8.size)
                dataOut.write(utf8)
                dataOut.write(0)
            } else {
                val utf16 = s.toByteArray(Charsets.UTF_16LE)
                val charCount = utf16.size / 2
                writeLengthUtf16(dataOut, charCount)
                dataOut.write(utf16)
                dataOut.write(0)
                dataOut.write(0)
            }
        }
        // Pad string data to 4-byte boundary
        while (dataOut.size() % 4 != 0) dataOut.write(0)

        val stringData = dataOut.toByteArray()
        val stringsStart = headerSize + strings.size * 4
        val stylesStart = if (stylesRaw.isNotEmpty()) stringsStart + stringData.size else 0
        val totalSize = stringsStart + stringData.size + stylesRaw.size

        val out = ByteArray(totalSize)
        val buf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0, RES_STRING_POOL_TYPE.toShort())
        buf.putShort(2, headerSize.toShort())
        buf.putInt(4, totalSize)
        buf.putInt(8, strings.size)
        buf.putInt(12, 0) // styles preserved raw if present
        buf.putInt(16, flags)
        buf.putInt(20, stringsStart)
        buf.putInt(24, stylesStart)

        for (i in offsets.indices) {
            buf.putInt(headerSize + i * 4, offsets[i])
        }
        System.arraycopy(stringData, 0, out, stringsStart, stringData.size)
        if (stylesRaw.isNotEmpty()) {
            System.arraycopy(stylesRaw, 0, out, stylesStart, stylesRaw.size)
        }
        return out
    }

    private fun readPoolUtf8(bytes: ByteArray, start: Int): String {
        var pos = start
        // skip char len
        val (_, p1) = decodeLenUtf8(bytes, pos)
        val (byteLen, p2) = decodeLenUtf8(bytes, p1)
        pos = p2
        val end = (pos + byteLen).coerceAtMost(bytes.size)
        if (end <= pos) return ""
        return String(bytes, pos, end - pos, Charsets.UTF_8)
    }

    private fun decodeLenUtf8(bytes: ByteArray, pos: Int): Pair<Int, Int> {
        if (pos >= bytes.size) return 0 to pos
        val first = bytes[pos].toInt() and 0xFF
        return if ((first and 0x80) != 0 && pos + 1 < bytes.size) {
            (((first and 0x7F) shl 8) or (bytes[pos + 1].toInt() and 0xFF)) to (pos + 2)
        } else {
            first to (pos + 1)
        }
    }

    private fun writeLengthUtf8(out: ByteArrayOutputStream, len: Int) {
        if (len >= 0x80) {
            out.write(((len shr 8) and 0x7F) or 0x80)
            out.write(len and 0xFF)
        } else {
            out.write(len and 0x7F)
        }
    }

    private fun readPoolUtf16(bytes: ByteArray, start: Int): String {
        if (start + 2 > bytes.size) return ""
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var pos = start
        var charLen = buf.getShort(pos).toInt() and 0xFFFF
        pos += 2
        if ((charLen and 0x8000) != 0 && pos + 2 <= bytes.size) {
            val low = buf.getShort(pos).toInt() and 0xFFFF
            pos += 2
            charLen = ((charLen and 0x7FFF) shl 16) or low
        }
        val end = (pos + charLen * 2).coerceAtMost(bytes.size)
        if (end <= pos) return ""
        return String(bytes, pos, end - pos, Charsets.UTF_16LE)
    }

    private fun writeLengthUtf16(out: ByteArrayOutputStream, len: Int) {
        if (len >= 0x8000) {
            val high = ((len shr 16) and 0x7FFF) or 0x8000
            val low = len and 0xFFFF
            out.write(high and 0xFF); out.write((high shr 8) and 0xFF)
            out.write(low and 0xFF); out.write((low shr 8) and 0xFF)
        } else {
            out.write(len and 0xFF); out.write((len shr 8) and 0xFF)
        }
    }
}
