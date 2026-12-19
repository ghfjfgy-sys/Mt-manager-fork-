package com.example.data

import android.util.Base64
import java.io.File
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.Adler32

data class DexDiagnostic(
    val fileName: String,
    val actualSize: Int,
    val magicValid: Boolean,
    val magicString: String,
    val version: String,
    val headerFileSize: Int,
    val headerSizeField: Int,
    val endianValid: Boolean,
    val checksumStored: Long,
    val checksumComputed: Long,
    val sha1StoredHex: String,
    val sha1ComputedHex: String,
    val stringIdsSize: Int,
    val typeIdsSize: Int,
    val methodIdsSize: Int,
    val classDefsSize: Int,
    val issues: List<String>
) {
    val isHealthy: Boolean get() = issues.isEmpty()
}

data class DexRepairReport(
    val outputFile: File,
    val fixesApplied: List<String>,
    val diagnosticAfter: DexDiagnostic
)

data class DexStringEntry(
    val index: Int,
    val value: String,
    val suspiciousObfuscation: Boolean,
    val looksEncoded: Boolean
)

data class AntiConfusionMapping(
    val original: String,
    val suggested: String,
    val reason: String
)

data class AntiConfusionReport(
    val totalTypes: Int,
    val obfuscatedCount: Int,
    val readabilityPercent: Int,
    val mappings: List<AntiConfusionMapping>,
    val mappingTxt: String
)

data class DexFieldInfo(
    val name: String,
    val typeDescriptor: String,
    val accessFlags: Int,
    val isStatic: Boolean
) {
    val readableType: String get() = DexToolkit.formatDescriptorShort(typeDescriptor)
    val accessText: String get() = DexToolkit.formatAccessFlags(accessFlags, isMethod = false)
}

data class DexMethodInfo(
    val name: String,
    val paramDescriptors: List<String>,
    val returnDescriptor: String,
    val accessFlags: Int,
    val isDirect: Boolean,
    val codeOff: Int,
    val registersSize: Int,
    val insnsSize: Int,
    val smaliCode: String
) {
    val readableSignature: String
        get() = "$name(${paramDescriptors.joinToString(", ") { DexToolkit.formatDescriptorShort(it) }}): ${DexToolkit.formatDescriptorShort(returnDescriptor)}"
    val accessText: String get() = DexToolkit.formatAccessFlags(accessFlags, isMethod = true)
}

data class DexClassInfo(
    val descriptor: String,
    val packagePath: String,
    val simpleName: String,
    val superClassDescriptor: String?,
    val accessFlags: Int,
    val sourceFile: String?,
    val fields: List<DexFieldInfo>,
    val methods: List<DexMethodInfo>
) {
    val fullName: String get() = descriptor.removePrefix("L").removeSuffix(";").replace('/', '.')
    val accessText: String get() = DexToolkit.formatAccessFlags(accessFlags, isMethod = false)
}

/**
 * Real binary DEX toolkit:
 * - Header diagnostics & repair (magic, file_size, header_size, endian_tag, SHA-1, Adler32)
 * - ULEB128 string pool extractor
 * - String decoder / decryption helpers (Base64, Hex, XOR, ROT13, URL, Unicode, Reverse)
 * - Anti-confusion analyzer generating a ProGuard-style rename mapping
 */
object DexToolkit {

    private const val DEX_HEADER_SIZE = 0x70
    private const val ENDIAN_CONSTANT = 0x12345678
    private val VALID_VERSIONS = setOf("035", "037", "038", "039", "040", "041")

    fun inspect(bytes: ByteArray, fileName: String = "classes.dex"): DexDiagnostic {
        if (bytes.size < DEX_HEADER_SIZE) {
            return DexDiagnostic(
                fileName = fileName,
                actualSize = bytes.size,
                magicValid = false,
                magicString = "TOO_SHORT",
                version = "???",
                headerFileSize = 0,
                headerSizeField = 0,
                endianValid = false,
                checksumStored = 0L,
                checksumComputed = 0L,
                sha1StoredHex = "",
                sha1ComputedHex = "",
                stringIdsSize = 0,
                typeIdsSize = 0,
                methodIdsSize = 0,
                classDefsSize = 0,
                issues = listOf("File is smaller than 112-byte DEX header (${bytes.size} bytes)")
            )
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magicBytes = bytes.copyOfRange(0, 8)
        val magicOkPrefix = magicBytes[0] == 'd'.code.toByte() &&
            magicBytes[1] == 'e'.code.toByte() &&
            magicBytes[2] == 'x'.code.toByte() &&
            magicBytes[3] == '\n'.code.toByte() &&
            magicBytes[7] == 0.toByte()
        val version = String(magicBytes, 4, 3, Charsets.US_ASCII)
        val magicValid = magicOkPrefix && version in VALID_VERSIONS
        val magicStr = String(magicBytes, 0, 7, Charsets.US_ASCII).replace('\n', ' ')

        val storedChecksum = buf.getInt(8).toLong() and 0xFFFFFFFFL
        val computedChecksum = computeAdler32(bytes)

        val storedSha1 = bytes.copyOfRange(12, 32).toHex()
        val computedSha1 = computeSha1(bytes).toHex()

        val headerFileSize = buf.getInt(32)
        val headerSizeField = buf.getInt(36)
        val endianTag = buf.getInt(40)
        val endianValid = endianTag == ENDIAN_CONSTANT

        val stringIdsSize = buf.getInt(56).coerceAtLeast(0)
        val typeIdsSize = buf.getInt(64).coerceAtLeast(0)
        val methodIdsSize = buf.getInt(88).coerceAtLeast(0)
        val classDefsSize = buf.getInt(96).coerceAtLeast(0)

        val issues = mutableListOf<String>()
        if (!magicValid) issues.add("Invalid DEX magic/version: '$magicStr'")
        if (headerFileSize != bytes.size) issues.add("Header file_size ($headerFileSize) != actual size (${bytes.size})")
        if (headerSizeField != DEX_HEADER_SIZE) issues.add("Header size (0x${headerSizeField.toString(16)}) != 0x70")
        if (!endianValid) issues.add("Endian tag mismatch: 0x${endianTag.toString(16)}")
        if (storedSha1 != computedSha1) issues.add("SHA-1 signature mismatch")
        if (storedChecksum != computedChecksum) issues.add("Adler32 checksum mismatch")

        return DexDiagnostic(
            fileName = fileName,
            actualSize = bytes.size,
            magicValid = magicValid,
            magicString = magicStr,
            version = version,
            headerFileSize = headerFileSize,
            headerSizeField = headerSizeField,
            endianValid = endianValid,
            checksumStored = storedChecksum,
            checksumComputed = computedChecksum,
            sha1StoredHex = storedSha1,
            sha1ComputedHex = computedSha1,
            stringIdsSize = stringIdsSize,
            typeIdsSize = typeIdsSize,
            methodIdsSize = methodIdsSize,
            classDefsSize = classDefsSize,
            issues = issues
        )
    }

    fun repair(inputFile: File, outputFile: File = File(inputFile.parentFile, "${inputFile.nameWithoutExtension}_repaired.dex")): DexRepairReport {
        val original = inputFile.readBytes()
        val (fixed, fixes) = repairBytes(original, inputFile.name)
        outputFile.writeBytes(fixed)
        return DexRepairReport(outputFile, fixes, inspect(fixed, outputFile.name))
    }

    fun repairBytes(source: ByteArray, fileName: String = "classes.dex"): Pair<ByteArray, List<String>> {
        require(source.size >= DEX_HEADER_SIZE) { "DEX file too small to repair (${source.size} bytes)" }
        val before = inspect(source, fileName)
        val out = source.copyOf()
        val buf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        val fixes = mutableListOf<String>()

        if (!before.magicValid) {
            val fixedMagic = byteArrayOf('d'.code.toByte(), 'e'.code.toByte(), 'x'.code.toByte(), '\n'.code.toByte(), '0'.code.toByte(), '3'.code.toByte(), '5'.code.toByte(), 0.toByte())
            System.arraycopy(fixedMagic, 0, out, 0, 8)
            fixes.add("Restored DEX magic header to dex\\n035\\0")
        }
        if (before.headerFileSize != out.size) {
            buf.putInt(32, out.size)
            fixes.add("Fixed file_size: ${before.headerFileSize} → ${out.size}")
        }
        if (before.headerSizeField != DEX_HEADER_SIZE) {
            buf.putInt(36, DEX_HEADER_SIZE)
            fixes.add("Fixed header_size → 0x70")
        }
        if (!before.endianValid) {
            buf.putInt(40, ENDIAN_CONSTANT)
            fixes.add("Fixed endian_tag → 0x12345678")
        }
        val sha1 = computeSha1(out)
        if (before.sha1StoredHex != sha1.toHex()) {
            System.arraycopy(sha1, 0, out, 12, 20)
            fixes.add("Recomputed SHA-1 signature")
        }
        val adler = computeAdler32(out)
        if (before.checksumStored != adler) {
            buf.putInt(8, adler.toInt())
            fixes.add("Recomputed Adler32 checksum (0x${adler.toString(16).uppercase()})")
        }
        return out to fixes
    }

    fun extractStrings(bytes: ByteArray, limit: Int = 1500): List<DexStringEntry> {
        if (bytes.size < DEX_HEADER_SIZE) return emptyList()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val stringCount = buf.getInt(56).coerceAtLeast(0)
        val stringOff = buf.getInt(60)
        if (stringOff < DEX_HEADER_SIZE || stringOff >= bytes.size) return emptyList()

        val count = minOf(stringCount, limit)
        val results = ArrayList<DexStringEntry>(count)
        for (i in 0 until count) {
            val tablePos = stringOff + i * 4
            if (tablePos + 4 > bytes.size) break
            val dataOff = buf.getInt(tablePos)
            if (dataOff <= 0 || dataOff >= bytes.size) continue
            val value = readMutf8String(bytes, dataOff) ?: continue
            val susp = isObfuscatedName(value)
            val enc = looksEncoded(value)
            results.add(DexStringEntry(i, value, susp, enc))
        }
        return results
    }

    fun analyzeAntiConfusion(bytes: ByteArray, maxMappings: Int = 300): AntiConfusionReport {
        val strings = extractStrings(bytes, limit = 5000).map { it.value }
        val buf = if (bytes.size >= DEX_HEADER_SIZE) ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN) else null
        val typeCount = buf?.getInt(64)?.coerceAtLeast(0) ?: 0
        val typeOff = buf?.getInt(68) ?: 0

        val typeDescriptors = mutableListOf<String>()
        if (buf != null && typeOff >= DEX_HEADER_SIZE && typeOff < bytes.size) {
            val safeTypes = minOf(typeCount, 2000)
            for (i in 0 until safeTypes) {
                val pos = typeOff + i * 4
                if (pos + 4 > bytes.size) break
                val strIdx = buf.getInt(pos)
                if (strIdx in strings.indices) {
                    val desc = strings[strIdx]
                    if (desc.startsWith("L") && desc.endsWith(";")) {
                        typeDescriptors.add(desc)
                    }
                }
            }
        }
        // Fallback: collect class-like descriptors from string pool if type table truncated
        if (typeDescriptors.isEmpty()) {
            typeDescriptors.addAll(strings.filter { it.startsWith("L") && it.endsWith(";") && it.contains("/") }.take(500))
        }

        val mappings = mutableListOf<AntiConfusionMapping>()
        var counter = 1
        var obfCount = 0
        for (desc in typeDescriptors.distinct()) {
            val body = desc.removePrefix("L").removeSuffix(";")
            val pkgParts = body.split('/')
            val clsName = pkgParts.lastOrNull() ?: body
            val reason = when {
                clsName.length == 1 && clsName[0].isLetter() -> "Single-letter class name"
                pkgParts.size >= 2 && pkgParts.all { it.length <= 2 } -> "Flattened short package"
                clsName.any { it.code < 0x20 || it.code > 0x7E } -> "Non-ASCII / control identifier"
                Regex("""^[oOlI10]{4,}$""").matches(clsName) -> "Confusable O/l/1/0 pattern"
                else -> null
            }
            if (reason != null) {
                obfCount++
                if (mappings.size < maxMappings) {
                    val suggestedPkg = if (pkgParts.size > 1) "deobf/pkg${(counter - 1) / 25 + 1}" else "deobf"
                    val clean = "$suggestedPkg/Class_${counter.toString().padStart(3, '0')}"
                    mappings.add(
                        AntiConfusionMapping(
                            original = body.replace('/', '.'),
                            suggested = clean.replace('/', '.'),
                            reason = reason
                        )
                    )
                    counter++
                }
            }
        }
        val total = typeDescriptors.distinct().size.coerceAtLeast(1)
        val readability = (((total - obfCount).toFloat() / total.toFloat()) * 100f).toInt().coerceIn(0, 100)
        val mappingTxt = buildString {
            appendLine("# DualDex Anti-Confusion Mapping")
            appendLine("# Total Types: $total | Obfuscated: $obfCount | Readability: $readability%")
            mappings.forEach { m ->
                appendLine("${m.original} -> ${m.suggested}: # ${m.reason}")
            }
        }
        return AntiConfusionReport(total, obfCount, readability, mappings, mappingTxt)
    }

    fun decodeBase64(input: String): String? = runCatching {
        val raw = Base64.decode(input.trim(), Base64.DEFAULT)
        val text = String(raw, Charsets.UTF_8)
        text.takeIf { it.isNotEmpty() && isMostlyPrintable(it) }
    }.getOrNull()

    fun decodeHex(input: String): String? = runCatching {
        val clean = input.replace(Regex("[^0-9a-fA-F]"), "")
        if (clean.length < 2 || clean.length % 2 != 0) return null
        val bytes = ByteArray(clean.length / 2) { i -> clean.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        val text = String(bytes, Charsets.UTF_8)
        text.takeIf { isMostlyPrintable(it) }
    }.getOrNull()

    fun decodeXor(input: String, key: String): String {
        if (key.isEmpty()) return input
        val bytes = input.toByteArray(Charsets.UTF_8)
        val keyBytes = key.toByteArray(Charsets.UTF_8)
        val out = ByteArray(bytes.size) { i -> (bytes[i].toInt() xor keyBytes[i % keyBytes.size].toInt()).toByte() }
        return String(out, Charsets.UTF_8)
    }

    fun bruteXorSingleByte(rawBytes: ByteArray): List<Pair<Int, String>> {
        val hits = mutableListOf<Pair<Int, String>>()
        for (k in 1..255) {
            val out = ByteArray(rawBytes.size) { i -> (rawBytes[i].toInt() xor k).toByte() }
            val text = String(out, Charsets.UTF_8)
            if (text.length >= 3 && isStrictlyPrintableAscii(text)) {
                hits.add(k to text)
                if (hits.size >= 12) break
            }
        }
        return hits
    }

    fun decodeRot13(input: String): String = buildString {
        for (ch in input) {
            when (ch) {
                in 'a'..'z' -> append('a' + (ch - 'a' + 13) % 26)
                in 'A'..'Z' -> append('A' + (ch - 'A' + 13) % 26)
                else -> append(ch)
            }
        }
    }

    fun decodeUnicodeEscapes(input: String): String {
        return Regex("""\\u([0-9a-fA-F]{4})""").replace(input) { m ->
            m.groupValues[1].toInt(16).toChar().toString()
        }
    }

    fun decodeUrl(input: String): String = runCatching {
        URLDecoder.decode(input, "UTF-8")
    }.getOrDefault(input)

    fun decodeAllCandidates(input: String, xorKey: String = ""): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        decodeBase64(input)?.let { if (it != input) out.add("Base64" to it) }
        decodeHex(input)?.let { if (it != input) out.add("Hex → UTF-8" to it) }
        if (input.contains("\\u")) {
            val u = decodeUnicodeEscapes(input)
            if (u != input) out.add("Unicode Unescape" to u)
        }
        if (input.contains('%')) {
            val url = decodeUrl(input)
            if (url != input) out.add("URL Decode" to url)
        }
        val rot = decodeRot13(input)
        if (rot != input) out.add("ROT13" to rot)
        out.add("Reversed" to input.reversed())
        if (xorKey.isNotEmpty()) {
            out.add("XOR ('$xorKey')" to decodeXor(input, xorKey))
        }
        return out
    }

    private fun readMutf8String(bytes: ByteArray, start: Int): String? {
        var pos = start
        // Skip ULEB128 utf16_size
        var shift = 0
        while (pos < bytes.size && shift < 35) {
            val b = bytes[pos++].toInt() and 0xFF
            if ((b and 0x80) == 0) break
            shift += 7
        }
        val end = run {
            var e = pos
            while (e < bytes.size && bytes[e] != 0.toByte() && e - pos < 1024) e++
            e
        }
        if (end <= pos) return ""
        return runCatching { String(bytes, pos, end - pos, Charsets.UTF_8) }.getOrNull()
    }

    private fun isObfuscatedName(s: String): Boolean {
        if (s.length == 1 && s[0].isLetter()) return false // too noisy for plain strings
        if (Regex("""^L([a-zA-Z]/[a-zA-Z]);$""").matches(s)) return true
        if (Regex("""^[oOlI10]{5,}$""").matches(s)) return true
        if (s.any { it.code in 0x200B..0x200F || it.code == 0xFEFF }) return true
        return false
    }

    private fun looksEncoded(s: String): Boolean {
        if (s.length < 8) return false
        if (s.length % 4 == 0 && Regex("""^[A-Za-z0-9+/]+={0,2}$""").matches(s)) return true
        if (s.length % 2 == 0 && s.length >= 10 && Regex("""^[0-9a-fA-F]+$""").matches(s)) return true
        if (s.contains("\\u")) return true
        return false
    }

    private fun isMostlyPrintable(s: String): Boolean {
        if (s.isEmpty()) return false
        val printable = s.count { it == '\n' || it == '\r' || it == '\t' || it.code in 0x20..0x7E || it.code > 0xA0 }
        return printable.toFloat() / s.length >= 0.8f
    }

    private fun isStrictlyPrintableAscii(s: String): Boolean {
        return s.all { it.code in 0x20..0x7E }
    }

    fun parseClassTree(bytes: ByteArray, limit: Int = 2500): List<DexClassInfo> {
        if (bytes.size < DEX_HEADER_SIZE) return emptyList()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        val stringCount = buf.getInt(56).coerceAtLeast(0)
        val stringOff = buf.getInt(60)
        val typeCount = buf.getInt(64).coerceAtLeast(0)
        val typeOff = buf.getInt(68)
        val protoCount = buf.getInt(72).coerceAtLeast(0)
        val protoOff = buf.getInt(76)
        val fieldCount = buf.getInt(80).coerceAtLeast(0)
        val fieldOff = buf.getInt(84)
        val methodCount = buf.getInt(88).coerceAtLeast(0)
        val methodOff = buf.getInt(92)
        val classCount = buf.getInt(96).coerceAtLeast(0)
        val classOff = buf.getInt(100)

        if (classCount == 0 || classOff < DEX_HEADER_SIZE || classOff >= bytes.size) {
            return emptyList()
        }

        fun getString(idx: Int): String {
            if (idx < 0 || idx >= stringCount || stringOff < DEX_HEADER_SIZE) return ""
            val pos = stringOff + idx * 4
            if (pos + 4 > bytes.size) return ""
            val dataOff = buf.getInt(pos)
            if (dataOff <= 0 || dataOff >= bytes.size) return ""
            return readMutf8String(bytes, dataOff) ?: ""
        }

        fun getType(idx: Int): String {
            if (idx < 0 || idx >= typeCount || typeOff < DEX_HEADER_SIZE) return "V"
            val pos = typeOff + idx * 4
            if (pos + 4 > bytes.size) return "V"
            val strIdx = buf.getInt(pos)
            return getString(strIdx).ifEmpty { "V" }
        }

        fun getProto(idx: Int): Pair<List<String>, String> {
            if (idx < 0 || idx >= protoCount || protoOff < DEX_HEADER_SIZE) return emptyList<String>() to "V"
            val pos = protoOff + idx * 12
            if (pos + 12 > bytes.size) return emptyList<String>() to "V"
            val retIdx = buf.getInt(pos + 4)
            val paramsOff = buf.getInt(pos + 8)
            val params = mutableListOf<String>()
            if (paramsOff in DEX_HEADER_SIZE until bytes.size - 4) {
                val pSize = buf.getInt(paramsOff).coerceIn(0, 64)
                for (p in 0 until pSize) {
                    val pPos = paramsOff + 4 + p * 2
                    if (pPos + 2 > bytes.size) break
                    val tIdx = buf.getShort(pPos).toInt() and 0xFFFF
                    params.add(getType(tIdx))
                }
            }
            return params to getType(retIdx)
        }

        val results = ArrayList<DexClassInfo>(minOf(classCount, limit))
        val safeClasses = minOf(classCount, limit)

        for (c in 0 until safeClasses) {
            val cPos = classOff + c * 32
            if (cPos + 32 > bytes.size) break

            val classIdx = buf.getInt(cPos)
            val accessFlags = buf.getInt(cPos + 4)
            val superIdx = buf.getInt(cPos + 8)
            val sourceIdx = buf.getInt(cPos + 16)
            val classDataOff = buf.getInt(cPos + 24)

            val descriptor = getType(classIdx)
            if (!descriptor.startsWith("L") || !descriptor.endsWith(";")) continue
            val internalName = descriptor.removePrefix("L").removeSuffix(";")
            val pkgPath = if (internalName.contains('/')) internalName.substringBeforeLast('/') else ""
            val simpleName = internalName.substringAfterLast('/')
            val superDesc = if (superIdx >= 0 && superIdx < typeCount) getType(superIdx) else null
            val sourceName = if (sourceIdx >= 0 && sourceIdx < stringCount) getString(sourceIdx).takeIf { it.isNotBlank() } else null

            val fields = mutableListOf<DexFieldInfo>()
            val methods = mutableListOf<DexMethodInfo>()

            if (classDataOff in DEX_HEADER_SIZE until bytes.size) {
                val cursor = IntArray(1) { classDataOff }
                val staticFieldsSize = readUleb128(bytes, cursor).coerceIn(0, 4096)
                val instanceFieldsSize = readUleb128(bytes, cursor).coerceIn(0, 4096)
                val directMethodsSize = readUleb128(bytes, cursor).coerceIn(0, 4096)
                val virtualMethodsSize = readUleb128(bytes, cursor).coerceIn(0, 4096)

                var fIdx = 0
                repeat(staticFieldsSize) {
                    fIdx += readUleb128(bytes, cursor)
                    val fAccess = readUleb128(bytes, cursor)
                    if (fIdx in 0 until fieldCount && fieldOff + fIdx * 8 + 8 <= bytes.size) {
                        val fp = fieldOff + fIdx * 8
                        val fTypeIdx = buf.getShort(fp + 2).toInt() and 0xFFFF
                        val fNameIdx = buf.getInt(fp + 4)
                        fields.add(DexFieldInfo(getString(fNameIdx), getType(fTypeIdx), fAccess, isStatic = true))
                    }
                }
                fIdx = 0
                repeat(instanceFieldsSize) {
                    fIdx += readUleb128(bytes, cursor)
                    val fAccess = readUleb128(bytes, cursor)
                    if (fIdx in 0 until fieldCount && fieldOff + fIdx * 8 + 8 <= bytes.size) {
                        val fp = fieldOff + fIdx * 8
                        val fTypeIdx = buf.getShort(fp + 2).toInt() and 0xFFFF
                        val fNameIdx = buf.getInt(fp + 4)
                        fields.add(DexFieldInfo(getString(fNameIdx), getType(fTypeIdx), fAccess, isStatic = false))
                    }
                }

                fun readMethodList(count: Int, isDirect: Boolean) {
                    var mIdx = 0
                    repeat(count) {
                        mIdx += readUleb128(bytes, cursor)
                        val mAccess = readUleb128(bytes, cursor)
                        val codeOff = readUleb128(bytes, cursor)
                        if (mIdx in 0 until methodCount && methodOff + mIdx * 8 + 8 <= bytes.size) {
                            val mp = methodOff + mIdx * 8
                            val protoIdx = buf.getShort(mp + 2).toInt() and 0xFFFF
                            val mNameIdx = buf.getInt(mp + 4)
                            val (params, ret) = getProto(protoIdx)
                            var regSize = 0
                            var insnsSize = 0
                            if (codeOff in DEX_HEADER_SIZE until bytes.size - 16) {
                                regSize = buf.getShort(codeOff).toInt() and 0xFFFF
                                insnsSize = buf.getInt(codeOff + 12).coerceAtLeast(0)
                            }
                            val mName = getString(mNameIdx)
                            val smali = buildMethodSmali(
                                classDesc = descriptor,
                                superDesc = superDesc,
                                sourceFile = sourceName,
                                methodName = mName,
                                params = params,
                                ret = ret,
                                accessFlags = mAccess,
                                codeOff = codeOff,
                                registersSize = regSize,
                                insnsSize = insnsSize,
                                bytes = bytes,
                                buf = buf
                            )
                            methods.add(
                                DexMethodInfo(
                                    name = mName,
                                    paramDescriptors = params,
                                    returnDescriptor = ret,
                                    accessFlags = mAccess,
                                    isDirect = isDirect,
                                    codeOff = codeOff,
                                    registersSize = regSize,
                                    insnsSize = insnsSize,
                                    smaliCode = smali
                                )
                            )
                        }
                    }
                }

                readMethodList(directMethodsSize, isDirect = true)
                readMethodList(virtualMethodsSize, isDirect = false)
            }

            results.add(
                DexClassInfo(
                    descriptor = descriptor,
                    packagePath = pkgPath,
                    simpleName = simpleName,
                    superClassDescriptor = superDesc,
                    accessFlags = accessFlags,
                    sourceFile = sourceName,
                    fields = fields,
                    methods = methods
                )
            )
        }
        return results.sortedBy { it.fullName.lowercase() }
    }

    private fun buildMethodSmali(
        classDesc: String,
        superDesc: String?,
        sourceFile: String?,
        methodName: String,
        params: List<String>,
        ret: String,
        accessFlags: Int,
        codeOff: Int,
        registersSize: Int,
        insnsSize: Int,
        bytes: ByteArray,
        buf: ByteBuffer
    ): String = buildString {
        appendLine(".class ${formatAccessFlags(accessFlags, isMethod = false)} $classDesc".replace("  ", " "))
        if (!superDesc.isNullOrBlank()) appendLine(".super $superDesc")
        if (!sourceFile.isNullOrBlank()) appendLine(".source \"$sourceFile\"")
        appendLine()
        val acc = formatAccessFlags(accessFlags, isMethod = true)
        val sig = "$methodName(${params.joinToString("")})$ret"
        appendLine(".method ${if (acc.isNotEmpty()) "$acc " else ""}$sig")
        if (codeOff <= 0 || insnsSize <= 0) {
            appendLine("    # abstract / native method (no code_item)")
        } else {
            appendLine("    .registers $registersSize")
            appendLine("    # Bytecode summary: $insnsSize code unit(s) @ 0x${codeOff.toString(16).uppercase()}")
            val insnsStart = codeOff + 16
            var u = 0
            var emitted = 0
            while (u < insnsSize && emitted < 48 && insnsStart + u * 2 + 1 < bytes.size) {
                val word = buf.getShort(insnsStart + u * 2).toInt() and 0xFFFF
                val op = word and 0xFF
                val (mnemonic, width) = dalvikOpcodeSummary(op)
                appendLine("    ${"0x%04x".format(u)}: $mnemonic")
                u += width.coerceAtLeast(1)
                emitted++
            }
            if (u < insnsSize) {
                appendLine("    # ... (${insnsSize - u} more code units)")
            }
        }
        appendLine(".end method")
    }

    private fun dalvikOpcodeSummary(op: Int): Pair<String, Int> = when (op) {
        0x00 -> "nop" to 1
        0x01 -> "move vA, vB" to 1
        0x02 -> "move/from16" to 2
        0x04 -> "move-wide" to 1
        0x07 -> "move-object" to 1
        0x0A -> "move-result" to 1
        0x0B -> "move-result-wide" to 1
        0x0C -> "move-result-object" to 1
        0x0D -> "move-exception" to 1
        0x0E -> "return-void" to 1
        0x0F -> "return vAA" to 1
        0x10 -> "return-wide vAA" to 1
        0x11 -> "return-object vAA" to 1
        0x12 -> "const/4 vA, #+B" to 1
        0x13 -> "const/16 vAA, #+BBBB" to 2
        0x14 -> "const vAA, #+BBBBBBBB" to 3
        0x1A -> "const-string vAA, string@BBBB" to 2
        0x1B -> "const-string/jumbo" to 3
        0x1C -> "const-class" to 2
        0x21 -> "array-length" to 1
        0x22 -> "new-instance" to 2
        0x23 -> "new-array" to 2
        0x27 -> "throw vAA" to 1
        0x28 -> "goto +AA" to 1
        0x29 -> "goto/16 +AAAA" to 2
        0x32 -> "if-eq" to 2
        0x33 -> "if-ne" to 2
        0x34 -> "if-lt" to 2
        0x35 -> "if-ge" to 2
        0x36 -> "if-gt" to 2
        0x37 -> "if-le" to 2
        0x38 -> "if-eqz" to 2
        0x39 -> "if-nez" to 2
        0x3A -> "if-ltz" to 2
        0x3B -> "if-gez" to 2
        0x3C -> "if-gtz" to 2
        0x3D -> "if-lez" to 2
        in 0x44..0x4A -> "aget" to 2
        in 0x4B..0x51 -> "aput" to 2
        in 0x52..0x58 -> "iget" to 2
        in 0x59..0x5F -> "iput" to 2
        in 0x60..0x66 -> "sget" to 2
        in 0x67..0x6D -> "sput" to 2
        0x6E -> "invoke-virtual" to 3
        0x6F -> "invoke-super" to 3
        0x70 -> "invoke-direct" to 3
        0x71 -> "invoke-static" to 3
        0x72 -> "invoke-interface" to 3
        in 0x74..0x78 -> "invoke-range" to 3
        else -> "op_0x${op.toString(16).padStart(2, '0').uppercase()}" to 1
    }

    private fun readUleb128(bytes: ByteArray, cursor: IntArray): Int {
        var result = 0
        var shift = 0
        while (cursor[0] < bytes.size && shift < 35) {
            val b = bytes[cursor[0]++].toInt() and 0xFF
            result = result or ((b and 0x7F) shl shift)
            if ((b and 0x80) == 0) break
            shift += 7
        }
        return result
    }

    fun formatDescriptorShort(desc: String): String {
        if (desc.isEmpty()) return "void"
        var arr = 0
        var d = desc
        while (d.startsWith("[")) {
            arr++
            d = d.substring(1)
        }
        val base = when (d) {
            "V" -> "void"
            "Z" -> "boolean"
            "B" -> "byte"
            "S" -> "short"
            "C" -> "char"
            "I" -> "int"
            "J" -> "long"
            "F" -> "float"
            "D" -> "double"
            else -> if (d.startsWith("L") && d.endsWith(";")) {
                d.removePrefix("L").removeSuffix(";").substringAfterLast('/')
            } else d
        }
        return base + "[]".repeat(arr)
    }

    fun formatAccessFlags(flags: Int, isMethod: Boolean): String {
        val parts = mutableListOf<String>()
        if ((flags and 0x0001) != 0) parts.add("public")
        if ((flags and 0x0002) != 0) parts.add("private")
        if ((flags and 0x0004) != 0) parts.add("protected")
        if ((flags and 0x0008) != 0) parts.add("static")
        if ((flags and 0x0010) != 0) parts.add("final")
        if (isMethod && (flags and 0x0020) != 0) parts.add("synchronized")
        if (isMethod && (flags and 0x0100) != 0) parts.add("native")
        if (!isMethod && (flags and 0x0200) != 0) parts.add("interface")
        if ((flags and 0x0400) != 0) parts.add("abstract")
        if (isMethod && (flags and 0x10000) != 0) parts.add("constructor")
        return parts.joinToString(" ")
    }

    private fun computeAdler32(bytes: ByteArray): Long {
        val adler = Adler32()
        adler.update(bytes, 12, bytes.size - 12)
        return adler.value
    }

    private fun computeSha1(bytes: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-1")
        md.update(bytes, 32, bytes.size - 32)
        return md.digest()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}
