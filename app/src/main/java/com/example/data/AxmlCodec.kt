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

    data class AxmlAttrEntry(
        val elementIndex: Int,
        val elementName: String,
        val attrName: String,
        val displayValue: String,
        val dataType: Int,
        val rawStringIndex: Int,
        val dataInt: Int
    )

    fun parseAttributes(bytes: ByteArray): List<AxmlAttrEntry> {
        if (!isBinaryXml(bytes)) return emptyList()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val headerSize = buf.getShort(2).toInt() and 0xFFFF
        val pool = ArscCodec.parseStringPool(bytes, headerSize) ?: return emptyList()
        val strings = pool.strings
        fun getStr(idx: Int): String = if (idx in strings.indices) strings[idx] else ""

        val nsMap = mutableMapOf<String, String>()
        val result = mutableListOf<AxmlAttrEntry>()
        var elementIdx = 0
        var pos = (pool.chunkOffset + pool.chunkSize).coerceAtMost(bytes.size)

        while (pos + 8 <= bytes.size) {
            val cType = buf.getShort(pos).toInt() and 0xFFFF
            val cSize = buf.getInt(pos + 4)
            if (cSize < 8 || pos + cSize > bytes.size) break
            when (cType) {
                RES_XML_START_NAMESPACE -> {
                    if (pos + 24 <= bytes.size) {
                        val prefix = getStr(buf.getInt(pos + 16))
                        val uri = getStr(buf.getInt(pos + 20))
                        if (prefix.isNotEmpty() && uri.isNotEmpty()) nsMap[uri] = prefix
                    }
                }
                RES_XML_START_ELEMENT -> {
                    if (pos + 36 <= bytes.size) {
                        val elemName = getStr(buf.getInt(pos + 20))
                        val attrStart = buf.getShort(pos + 24).toInt() and 0xFFFF
                        val attrSize = buf.getShort(pos + 26).toInt() and 0xFFFF
                        val attrCount = buf.getShort(pos + 28).toInt() and 0xFFFF
                        var attrPos = pos + 16 + attrStart
                        for (a in 0 until attrCount) {
                            if (attrPos + attrSize > bytes.size || attrSize < 20) break
                            val aNs = getStr(buf.getInt(attrPos))
                            val aName = getStr(buf.getInt(attrPos + 4))
                            val aRawVal = buf.getInt(attrPos + 8)
                            val aType = (buf.getInt(attrPos + 12) ushr 24) and 0xFF
                            val aData = buf.getInt(attrPos + 16)
                            val prefix = nsMap[aNs]?.let { "$it:" } ?: ""
                            result.add(
                                AxmlAttrEntry(
                                    elementIndex = elementIdx,
                                    elementName = elemName,
                                    attrName = "$prefix$aName",
                                    displayValue = formatRawTypedValue(aType, aData, aRawVal, strings),
                                    dataType = aType,
                                    rawStringIndex = aRawVal,
                                    dataInt = aData
                                )
                            )
                            attrPos += attrSize
                        }
                        elementIdx++
                    }
                }
            }
            pos += cSize
        }
        return result
    }

    fun patchAttributeValue(
        bytes: ByteArray,
        targetElementIndex: Int,
        targetAttrName: String,
        newValue: String
    ): Result<ByteArray> = runCatching {
        require(isBinaryXml(bytes)) { "File is not Android Binary XML" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val headerSize = buf.getShort(2).toInt() and 0xFFFF
        val pool = ArscCodec.parseStringPool(bytes, headerSize)
            ?: throw IllegalStateException("AXML string pool missing")
        val trailingStart = (pool.chunkOffset + pool.chunkSize).coerceAtMost(bytes.size)
        val trailing = bytes.copyOfRange(trailingStart, bytes.size)
        val tBuf = ByteBuffer.wrap(trailing).order(ByteOrder.LITTLE_ENDIAN)
        val mutableStrings = pool.strings.toMutableList()
        fun getStr(idx: Int): String = if (idx in mutableStrings.indices) mutableStrings[idx] else ""
        val nsMap = mutableMapOf<String, String>()
        val targetLeaf = targetAttrName.substringAfterLast(':')

        var elemIdx = 0
        var pos = 0
        var patched = false
        while (pos + 8 <= trailing.size) {
            val cType = tBuf.getShort(pos).toInt() and 0xFFFF
            val cSize = tBuf.getInt(pos + 4)
            if (cSize < 8 || pos + cSize > trailing.size) break
            when (cType) {
                RES_XML_START_NAMESPACE -> {
                    if (pos + 24 <= trailing.size) {
                        val prefix = getStr(tBuf.getInt(pos + 16))
                        val uri = getStr(tBuf.getInt(pos + 20))
                        if (prefix.isNotEmpty() && uri.isNotEmpty()) nsMap[uri] = prefix
                    }
                }
                RES_XML_START_ELEMENT -> {
                    if (elemIdx == targetElementIndex && pos + 36 <= trailing.size) {
                        val attrStart = tBuf.getShort(pos + 24).toInt() and 0xFFFF
                        val attrSize = tBuf.getShort(pos + 26).toInt() and 0xFFFF
                        val attrCount = tBuf.getShort(pos + 28).toInt() and 0xFFFF
                        var attrPos = pos + 16 + attrStart
                        for (a in 0 until attrCount) {
                            if (attrPos + attrSize > trailing.size || attrSize < 20) break
                            val aNs = getStr(tBuf.getInt(attrPos))
                            val aName = getStr(tBuf.getInt(attrPos + 4))
                            val fullAttrName = (nsMap[aNs]?.let { "$it:" } ?: "") + aName
                            if (fullAttrName == targetAttrName || aName == targetLeaf) {
                                applySingleAttrMutation(tBuf, attrPos, aName, newValue, mutableStrings, pool.strings.size)
                                patched = true
                                break
                            }
                            attrPos += attrSize
                        }
                    }
                    elemIdx++
                }
            }
            if (patched) break
            pos += cSize
        }
        rebuildWithPoolAndTrailing(bytes, headerSize, pool, mutableStrings, trailing)
    }

    /**
     * Compiles edits made in the decoded XML text back into valid binary AXML bytes.
     * Supports modifying string values, booleans (`true`/`false`), decimals, and hex values.
     */
    fun applyXmlEdits(bytes: ByteArray, editedXml: String): Result<ByteArray> = runCatching {
        require(isBinaryXml(bytes)) { "File is not Android Binary XML" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val headerSize = buf.getShort(2).toInt() and 0xFFFF
        val pool = ArscCodec.parseStringPool(bytes, headerSize)
            ?: throw IllegalStateException("AXML string pool missing")
        val trailingStart = (pool.chunkOffset + pool.chunkSize).coerceAtMost(bytes.size)
        val trailing = bytes.copyOfRange(trailingStart, bytes.size)
        val tBuf = ByteBuffer.wrap(trailing).order(ByteOrder.LITTLE_ENDIAN)
        val mutableStrings = pool.strings.toMutableList()
        val origPoolSize = pool.strings.size
        fun getStr(idx: Int): String = if (idx in mutableStrings.indices) mutableStrings[idx] else ""

        val parsedXmlTags = parseEditedXmlTags(editedXml)
        require(parsedXmlTags.isNotEmpty()) { "Edited XML has no valid <tag> elements" }

        val nsMap = mutableMapOf<String, String>()
        var pos = 0
        var xmlCursor = 0

        while (pos + 8 <= trailing.size) {
            val cType = tBuf.getShort(pos).toInt() and 0xFFFF
            val cSize = tBuf.getInt(pos + 4)
            if (cSize < 8 || pos + cSize > trailing.size) break
            when (cType) {
                RES_XML_START_NAMESPACE -> {
                    if (pos + 24 <= trailing.size) {
                        val prefix = getStr(tBuf.getInt(pos + 16))
                        val uri = getStr(tBuf.getInt(pos + 20))
                        if (prefix.isNotEmpty() && uri.isNotEmpty()) nsMap[uri] = prefix
                    }
                }
                RES_XML_START_ELEMENT -> {
                    if (pos + 36 <= trailing.size) {
                        val nsPrefix = nsMap[getStr(tBuf.getInt(pos + 16))]?.let { "$it:" } ?: ""
                        val elemName = getStr(tBuf.getInt(pos + 20))
                        val fullTagName = "$nsPrefix$elemName"
                        val matchedIdx = findMatchingTagIndex(parsedXmlTags, xmlCursor, fullTagName, elemName)
                        if (matchedIdx != -1) {
                            val tagAttrs = parsedXmlTags[matchedIdx].second
                            xmlCursor = matchedIdx + 1
                            val attrStart = tBuf.getShort(pos + 24).toInt() and 0xFFFF
                            val attrSize = tBuf.getShort(pos + 26).toInt() and 0xFFFF
                            val attrCount = tBuf.getShort(pos + 28).toInt() and 0xFFFF
                            var attrPos = pos + 16 + attrStart
                            for (a in 0 until attrCount) {
                                if (attrPos + attrSize > trailing.size || attrSize < 20) break
                                val aNs = getStr(tBuf.getInt(attrPos))
                                val aName = getStr(tBuf.getInt(attrPos + 4))
                                val aRawVal = tBuf.getInt(attrPos + 8)
                                val aType = (tBuf.getInt(attrPos + 12) ushr 24) and 0xFF
                                val aData = tBuf.getInt(attrPos + 16)
                                val fullAttr = (nsMap[aNs]?.let { "$it:" } ?: "") + aName
                                val candidate = tagAttrs[fullAttr] ?: tagAttrs[aName]
                                if (candidate != null) {
                                    val oldFormatted = formatRawTypedValue(aType, aData, aRawVal, mutableStrings)
                                    if (candidate != oldFormatted) {
                                        applySingleAttrMutation(tBuf, attrPos, aName, candidate, mutableStrings, origPoolSize)
                                    }
                                }
                                attrPos += attrSize
                            }
                        }
                    }
                }
            }
            pos += cSize
        }

        rebuildWithPoolAndTrailing(bytes, headerSize, pool, mutableStrings, trailing)
    }

    private fun applySingleAttrMutation(
        tBuf: ByteBuffer,
        attrPos: Int,
        attrLeafName: String,
        newValue: String,
        mutableStrings: MutableList<String>,
        origPoolSize: Int
    ) {
        val currentType = (tBuf.getInt(attrPos + 12) ushr 24) and 0xFF
        val lower = newValue.trim().lowercase()
        val isBoolAttr = currentType == 0x12 || attrLeafName in setOf(
            "debuggable", "allowBackup", "exported", "usesCleartextTraffic",
            "testOnly", "extractNativeLibs", "enabled", "largeHeap"
        )
        when {
            isBoolAttr && (lower == "true" || lower == "false") -> {
                tBuf.putInt(attrPos + 8, -1)
                tBuf.putInt(attrPos + 12, (0x12 shl 24) or 0x08)
                tBuf.putInt(attrPos + 16, if (lower == "true") -1 else 0)
            }
            (currentType == 0x10 || currentType == 0x11) && parseIntOrHex(newValue.trim()) != null -> {
                val parsed = parseIntOrHex(newValue.trim())!!
                tBuf.putInt(attrPos + 8, -1)
                tBuf.putInt(attrPos + 16, parsed)
            }
            newValue.startsWith("@0x") && newValue.removePrefix("@0x").toLongOrNull(16) != null -> {
                tBuf.putInt(attrPos + 8, -1)
                tBuf.putInt(attrPos + 12, (0x01 shl 24) or 0x08)
                tBuf.putInt(attrPos + 16, newValue.removePrefix("@0x").toLong(16).toInt())
            }
            newValue.startsWith("?0x") && newValue.removePrefix("?0x").toLongOrNull(16) != null -> {
                tBuf.putInt(attrPos + 8, -1)
                tBuf.putInt(attrPos + 12, (0x02 shl 24) or 0x08)
                tBuf.putInt(attrPos + 16, newValue.removePrefix("?0x").toLong(16).toInt())
            }
            else -> {
                val existingAppendedIdx = (origPoolSize until mutableStrings.size)
                    .firstOrNull { mutableStrings[it] == newValue }
                val strIdx = existingAppendedIdx ?: run {
                    mutableStrings.add(newValue)
                    mutableStrings.size - 1
                }
                tBuf.putInt(attrPos + 8, strIdx)
                tBuf.putInt(attrPos + 12, (0x03 shl 24) or 0x08)
                tBuf.putInt(attrPos + 16, strIdx)
            }
        }
    }

    private fun parseIntOrHex(text: String): Int? {
        if (text.startsWith("0x", ignoreCase = true)) {
            return text.substring(2).toLongOrNull(16)?.toInt()
        }
        return text.toIntOrNull()
    }

    private fun rebuildWithPoolAndTrailing(
        origBytes: ByteArray,
        headerSize: Int,
        pool: ResStringPool,
        updatedStrings: List<String>,
        trailing: ByteArray
    ): ByteArray {
        val rebuiltPool = ArscCodec.encodeStringPool(
            strings = updatedStrings,
            isUtf8 = pool.isUtf8,
            flags = pool.flags,
            stylesRaw = pool.stylesRaw
        )
        val total = headerSize + rebuiltPool.size + trailing.size
        val out = ByteArray(total)
        System.arraycopy(origBytes, 0, out, 0, headerSize)
        ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).putInt(4, total)
        System.arraycopy(rebuiltPool, 0, out, headerSize, rebuiltPool.size)
        System.arraycopy(trailing, 0, out, headerSize + rebuiltPool.size, trailing.size)
        return out
    }

    private fun formatRawTypedValue(type: Int, data: Int, rawStrIdx: Int, strings: List<String>): String {
        if (rawStrIdx in strings.indices) return strings[rawStrIdx]
        return when (type) {
            0x03 -> if (data in strings.indices) strings[data] else ""
            0x01 -> "@0x${data.toUInt().toString(16).padStart(8, '0')}"
            0x02 -> "?0x${data.toUInt().toString(16).padStart(8, '0')}"
            0x10 -> data.toString()
            0x11 -> "0x${data.toUInt().toString(16)}"
            0x12 -> if (data != 0) "true" else "false"
            0x1C, 0x1D, 0x1E, 0x1F -> "#${data.toUInt().toString(16).padStart(8, '0')}"
            else -> "0x${data.toUInt().toString(16)}"
        }
    }

    private fun findMatchingTagIndex(
        tags: List<Pair<String, Map<String, String>>>,
        startFrom: Int,
        fullTag: String,
        leafTag: String
    ): Int {
        for (i in startFrom until tags.size) {
            val t = tags[i].first
            if (t == fullTag || t.substringAfterLast(':') == leafTag) return i
        }
        return -1
    }

    private fun parseEditedXmlTags(xml: String): List<Pair<String, Map<String, String>>> {
        val result = mutableListOf<Pair<String, Map<String, String>>>()
        var i = 0
        val n = xml.length
        while (i < n) {
            val lt = xml.indexOf('<', i)
            if (lt < 0 || lt + 1 >= n) break
            val next = xml[lt + 1]
            if (next == '?' || next == '!' || next == '/') {
                val skipEnd = if (xml.startsWith("<!--", lt)) {
                    xml.indexOf("-->", lt + 4).let { if (it < 0) n else it + 3 }
                } else {
                    xml.indexOf('>', lt + 1).let { if (it < 0) n else it + 1 }
                }
                i = skipEnd
                continue
            }
            // Scan until closing '>' outside quotes
            var quote: Char? = null
            var gt = lt + 1
            while (gt < n) {
                val ch = xml[gt]
                if (quote != null) {
                    if (ch == quote) quote = null
                } else {
                    if (ch == '"' || ch == '\'') quote = ch
                    else if (ch == '>') break
                }
                gt++
            }
            if (gt >= n) break
            val inner = xml.substring(lt + 1, gt).trim().removeSuffix("/").trim()
            if (inner.isNotEmpty()) {
                var k = 0
                while (k < inner.length && !inner[k].isWhitespace()) k++
                val tagName = inner.substring(0, k)
                val attrs = linkedMapOf<String, String>()
                while (k < inner.length) {
                    while (k < inner.length && inner[k].isWhitespace()) k++
                    if (k >= inner.length) break
                    val eq = inner.indexOf('=', k)
                    if (eq < 0) break
                    val attrName = inner.substring(k, eq).trim()
                    k = eq + 1
                    while (k < inner.length && inner[k].isWhitespace()) k++
                    if (k >= inner.length) break
                    val q = inner[k]
                    if (q == '"' || q == '\'') {
                        k++
                        val endQ = inner.indexOf(q, k)
                        if (endQ < 0) break
                        val rawVal = inner.substring(k, endQ)
                        if (!attrName.startsWith("xmlns")) {
                            attrs[attrName] = unescapeXml(rawVal)
                        }
                        k = endQ + 1
                    } else {
                        val endWs = (k until inner.length).firstOrNull { inner[it].isWhitespace() } ?: inner.length
                        attrs[attrName] = unescapeXml(inner.substring(k, endWs))
                        k = endWs
                    }
                }
                result.add(tagName to attrs)
            }
            i = gt + 1
        }
        return result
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

    private fun unescapeXml(s: String): String =
        s.replace("&quot;", "\"").replace("&gt;", ">").replace("&lt;", "<").replace("&amp;", "&")
}
