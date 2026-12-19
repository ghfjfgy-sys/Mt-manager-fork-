package com.example.data

import java.nio.ByteBuffer
import java.nio.ByteOrder

data class AxmlDocument(
    val rawBytes: ByteArray,
    val headerSize: Int,
    val stringPool: ResStringPool,
    val trailingBytes: ByteArray,
    val decodedXml: String
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AxmlDocument) return false
        return rawBytes.contentEquals(other.rawBytes)
    }

    override fun hashCode(): Int = rawBytes.contentHashCode()
}

/**
 * Real Android Binary XML (AXML) decoder & string-pool editor (`RES_XML_TYPE` 0x0003).
 * Decodes compiled `AndroidManifest.xml` / layout `.xml` chunks into readable indented XML
 * and cleanly rebuilds valid binary AXML after editing string table entries.
 */
object AxmlCodec {

    private const val RES_XML_TYPE = 0x0003
    private const val RES_XML_START_NAMESPACE = 0x0100
    private const val RES_XML_END_NAMESPACE = 0x0101
    private const val RES_XML_START_ELEMENT = 0x0102
    private const val RES_XML_END_ELEMENT = 0x0103
    private const val RES_XML_CDATA = 0x0104

    fun isBinaryXml(bytes: ByteArray): Boolean {
        if (bytes.size < 8) return false
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return (buf.getShort(0).toInt() and 0xFFFF) == RES_XML_TYPE
    }

    fun parse(bytes: ByteArray): Result<AxmlDocument> = runCatching {
        require(isBinaryXml(bytes)) { "File is not Android Binary XML (expected chunk header 0x0003)" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val headerSize = buf.getShort(2).toInt() and 0xFFFF
        val pool = ArscCodec.parseStringPool(bytes, headerSize)
            ?: throw IllegalStateException("AXML string pool missing or malformed")
        val trailingStart = (pool.chunkOffset + pool.chunkSize).coerceAtMost(bytes.size)
        val trailing = bytes.copyOfRange(trailingStart, bytes.size)
        val xml = decodeChunksToXml(bytes, trailingStart, pool.strings)
        AxmlDocument(bytes, headerSize, pool, trailing, xml)
    }

    fun rebuild(doc: AxmlDocument, updatedStrings: List<String>): Pair<ByteArray, String> {
        val rebuiltPool = ArscCodec.encodeStringPool(
            strings = updatedStrings,
            isUtf8 = doc.stringPool.isUtf8,
            flags = doc.stringPool.flags,
            stylesRaw = doc.stringPool.stylesRaw
        )
        val total = doc.headerSize + rebuiltPool.size + doc.trailingBytes.size
        val out = ByteArray(total)
        System.arraycopy(doc.rawBytes, 0, out, 0, doc.headerSize)
        ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).putInt(4, total)
        System.arraycopy(rebuiltPool, 0, out, doc.headerSize, rebuiltPool.size)
        System.arraycopy(doc.trailingBytes, 0, out, doc.headerSize + rebuiltPool.size, doc.trailingBytes.size)
        val xml = decodeChunksToXml(out, doc.headerSize + rebuiltPool.size, updatedStrings)
        return out to xml
    }

    private fun decodeChunksToXml(bytes: ByteArray, startOffset: Int, strings: List<String>): String {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val sb = StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        val nsMap = mutableMapOf<String, String>()
        var pendingNsDecl = mutableListOf<Pair<String, String>>()
        var indent = 0
        var pos = startOffset

        fun getStr(idx: Int): String = if (idx in strings.indices) strings[idx] else ""
        fun pad() = "  ".repeat(indent.coerceAtLeast(0))

        while (pos + 8 <= bytes.size) {
            val cType = buf.getShort(pos).toInt() and 0xFFFF
            val cHeaderSize = buf.getShort(pos + 2).toInt() and 0xFFFF
            val cSize = buf.getInt(pos + 4)
            if (cSize < 8 || pos + cSize > bytes.size) break

            when (cType) {
                RES_XML_START_NAMESPACE -> {
                    if (pos + 24 <= bytes.size) {
                        val prefix = getStr(buf.getInt(pos + 16))
                        val uri = getStr(buf.getInt(pos + 20))
                        if (prefix.isNotEmpty() && uri.isNotEmpty()) {
                            nsMap[uri] = prefix
                            pendingNsDecl.add(prefix to uri)
                        }
                    }
                }
                RES_XML_END_NAMESPACE -> { /* tracked implicitly */ }
                RES_XML_START_ELEMENT -> {
                    if (pos + 36 <= bytes.size) {
                        val nsIdx = buf.getInt(pos + 16)
                        val name = getStr(buf.getInt(pos + 20))
                        val attrStart = buf.getShort(pos + 24).toInt() and 0xFFFF
                        val attrSize = buf.getShort(pos + 26).toInt() and 0xFFFF
                        val attrCount = buf.getShort(pos + 28).toInt() and 0xFFFF
                        val nsPrefix = nsMap[getStr(nsIdx)]?.let { "$it:" } ?: ""
                        sb.append(pad()).append("<$nsPrefix$name")

                        if (pendingNsDecl.isNotEmpty()) {
                            pendingNsDecl.forEach { (p, u) -> sb.append(" xmlns:$p=\"$u\"") }
                            pendingNsDecl.clear()
                        }

                        var attrPos = pos + 16 + attrStart
                        for (a in 0 until attrCount) {
                            if (attrPos + attrSize > bytes.size || attrSize < 20) break
                            val aNs = getStr(buf.getInt(attrPos))
                            val aName = getStr(buf.getInt(attrPos + 4))
                            val aRawVal = buf.getInt(attrPos + 8)
                            val aType = (buf.getInt(attrPos + 12) ushr 24) and 0xFF
                            val aData = buf.getInt(attrPos + 16)
                            val prefix = nsMap[aNs]?.let { "$it:" } ?: ""
                            val valueStr = formatTypedValue(aType, aData, aRawVal, strings)
                            sb.append("\n").append(pad()).append("  $prefix$aName=\"$valueStr\"")
                            attrPos += attrSize
                        }
                        sb.append(">\n")
                        indent++
                    }
                }
                RES_XML_END_ELEMENT -> {
                    indent = (indent - 1).coerceAtLeast(0)
                    if (pos + 24 <= bytes.size) {
                        val nsIdx = buf.getInt(pos + 16)
                        val name = getStr(buf.getInt(pos + 20))
                        val nsPrefix = nsMap[getStr(nsIdx)]?.let { "$it:" } ?: ""
                        sb.append(pad()).append("</$nsPrefix$name>\n")
                    }
                }
                RES_XML_CDATA -> {
                    if (pos + cHeaderSize + 4 <= bytes.size) {
                        val txt = getStr(buf.getInt(pos + 16))
                        if (txt.isNotBlank()) sb.append(pad()).append(txt.trim()).append("\n")
                    }
                }
            }
            pos += cSize
        }
        return sb.toString().trimEnd()
    }

    private fun formatTypedValue(type: Int, data: Int, rawStrIdx: Int, strings: List<String>): String {
        if (rawStrIdx in strings.indices) return escapeXml(strings[rawStrIdx])
        return when (type) {
            0x03 -> if (data in strings.indices) escapeXml(strings[data]) else ""
            0x01 -> "@0x${data.toUInt().toString(16).padStart(8, '0')}"
            0x02 -> "?0x${data.toUInt().toString(16).padStart(8, '0')}"
            0x10 -> data.toString()
            0x11 -> "0x${data.toUInt().toString(16)}"
            0x12 -> if (data != 0) "true" else "false"
            0x1C, 0x1D, 0x1E, 0x1F -> "#${data.toUInt().toString(16).padStart(8, '0')}"
            else -> "0x${data.toUInt().toString(16)}"
        }
    }

    /**
     * Patches integer `minSdkVersion` and/or `targetSdkVersion` attributes inside a compiled
     * binary `AndroidManifest.xml` (`<uses-sdk ...>`). Returns patched bytes and a summary map
     * of attribute changes (`attribute -> "old -> new"`).
     */
    fun patchSdkVersions(
        bytes: ByteArray,
        newMinSdk: Int? = null,
        newTargetSdk: Int? = null
    ): Result<Pair<ByteArray, Map<String, String>>> = runCatching {
        require(isBinaryXml(bytes)) { "AndroidManifest.xml is not binary AXML" }
        val copy = bytes.copyOf()
        val buf = ByteBuffer.wrap(copy).order(ByteOrder.LITTLE_ENDIAN)
        val headerSize = buf.getShort(2).toInt() and 0xFFFF
        val pool = ArscCodec.parseStringPool(copy, headerSize)
            ?: throw IllegalStateException("AXML string pool missing")
        val strings = pool.strings
        fun getStr(idx: Int): String = if (idx in strings.indices) strings[idx] else ""

        val changes = linkedMapOf<String, String>()
        var pos = (pool.chunkOffset + pool.chunkSize).coerceAtMost(copy.size)
        while (pos + 8 <= copy.size) {
            val cType = buf.getShort(pos).toInt() and 0xFFFF
            val cSize = buf.getInt(pos + 4)
            if (cSize < 8 || pos + cSize > copy.size) break
            if (cType == RES_XML_START_ELEMENT && pos + 36 <= copy.size) {
                val elemName = getStr(buf.getInt(pos + 20))
                if (elemName == "uses-sdk") {
                    val attrStart = buf.getShort(pos + 24).toInt() and 0xFFFF
                    val attrSize = buf.getShort(pos + 26).toInt() and 0xFFFF
                    val attrCount = buf.getShort(pos + 28).toInt() and 0xFFFF
                    var attrPos = pos + 16 + attrStart
                    for (a in 0 until attrCount) {
                        if (attrPos + attrSize > copy.size || attrSize < 20) break
                        val aName = getStr(buf.getInt(attrPos + 4))
                        val aType = (buf.getInt(attrPos + 12) ushr 24) and 0xFF
                        val oldData = buf.getInt(attrPos + 16)
                        if ((aType == 0x10 || aType == 0x11)) {
                            if (aName == "minSdkVersion" && newMinSdk != null) {
                                buf.putInt(attrPos + 16, newMinSdk)
                                changes["minSdkVersion"] = "$oldData -> $newMinSdk"
                            } else if (aName == "targetSdkVersion" && newTargetSdk != null) {
                                buf.putInt(attrPos + 16, newTargetSdk)
                                changes["targetSdkVersion"] = "$oldData -> $newTargetSdk"
                            }
                        }
                        attrPos += attrSize
                    }
                }
            }
            pos += cSize
        }
        copy to changes
    }

    private fun escapeXml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
