package com.example

import com.example.data.ArscCodec
import com.example.data.AxmlCodec
import com.example.data.DexToolkit
import com.example.data.FileRepository
import com.example.data.SmaliNodeKind
import com.example.data.SmaliToolkit
import com.example.model.FileCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
class PowerToolkitTest {

    @Test
    fun samsungCscFiles_classifiedAsText() {
        assertEquals(FileCategory.TEXT, FileRepository.classifyFile("mps_code.dat"))
        assertEquals(FileCategory.TEXT, FileRepository.classifyFile("omcnw_code.dat"))
        assertEquals(FileCategory.TEXT, FileRepository.classifyFile("mps_code.c"))
        assertEquals(FileCategory.TEXT, FileRepository.classifyFile("sales_code.dat"))
    }

    @Test
    fun dexToolkit_repairsCorruptedHeaderAndDecodesStrings() {
        val fakeDex = ByteArray(140)
        // Corrupt magic, file_size, header_size, endian, checksum, sha1
        val before = DexToolkit.inspect(fakeDex, "broken.dex")
        assertFalse(before.isHealthy)
        assertTrue(before.issues.size >= 4)

        val (fixed, fixes) = DexToolkit.repairBytes(fakeDex, "broken.dex")
        assertTrue(fixes.isNotEmpty())
        val after = DexToolkit.inspect(fixed, "broken_repaired.dex")
        assertTrue(after.isHealthy)
        assertTrue(after.magicValid)
        assertTrue(after.endianValid)
        assertEquals(fixed.size, after.headerFileSize)

        // Check decoders
        val b64 = android.util.Base64.encodeToString("DualDexSecret".toByteArray(), android.util.Base64.NO_WRAP)
        assertEquals("DualDexSecret", DexToolkit.decodeBase64(b64))
        assertEquals("Hello", DexToolkit.decodeHex("48656c6c6f"))
        assertEquals("Hello", DexToolkit.decodeRot13(DexToolkit.decodeRot13("Hello")))
    }

    @Test
    fun arscCodec_roundTripEditStringPool() {
        val pool = ArscCodec.encodeStringPool(
            strings = listOf("DualDex", "Hello World", "EUX"),
            isUtf8 = true,
            flags = 1 shl 8
        )
        val table = ByteArray(12 + pool.size)
        val buf = ByteBuffer.wrap(table).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0, 0x0002)
        buf.putShort(2, 12)
        buf.putInt(4, table.size)
        buf.putInt(8, 1)
        System.arraycopy(pool, 0, table, 12, pool.size)

        val parsed = ArscCodec.parse(table).getOrThrow()
        assertEquals(listOf("DualDex", "Hello World", "EUX"), parsed.globalPool.strings)

        val rebuilt = ArscCodec.rebuild(parsed, listOf("DualDex Pro", "Edited", "XSG"))
        val reparsed = ArscCodec.parse(rebuilt).getOrThrow()
        assertEquals(listOf("DualDex Pro", "Edited", "XSG"), reparsed.globalPool.strings)
    }

    @Test
    fun axmlCodec_decodesAndRebuildsBinaryXml() {
        val pool = ArscCodec.encodeStringPool(
            strings = listOf("manifest", "package", "com.example.app"),
            isUtf8 = false,
            flags = 0
        )
        val startTag = ByteBuffer.allocate(36 + 20).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0102) // RES_XML_START_ELEMENT
            putShort(16)
            putInt(56)
            putInt(1) // line
            putInt(-1) // comment
            putInt(-1) // ns
            putInt(0) // name = "manifest"
            putShort(20) // attrStart
            putShort(20) // attrSize
            putShort(1) // attrCount
            putShort(0); putShort(0); putShort(0)
            // Attr
            putInt(-1) // ns
            putInt(1) // name = "package"
            putInt(2) // rawVal = "com.example.app"
            putInt(0x03 shl 24) // type string
            putInt(2) // data = "com.example.app"
        }.array()
        val endTag = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0103)
            putShort(16)
            putInt(24)
            putInt(2)
            putInt(-1)
            putInt(-1)
            putInt(0)
        }.array()

        val total = 8 + pool.size + startTag.size + endTag.size
        val axml = ByteArray(total)
        val hdr = ByteBuffer.wrap(axml).order(ByteOrder.LITTLE_ENDIAN)
        hdr.putShort(0, 0x0003)
        hdr.putShort(2, 8)
        hdr.putInt(4, total)
        System.arraycopy(pool, 0, axml, 8, pool.size)
        System.arraycopy(startTag, 0, axml, 8 + pool.size, startTag.size)
        System.arraycopy(endTag, 0, axml, 8 + pool.size + startTag.size, endTag.size)

        assertTrue(AxmlCodec.isBinaryXml(axml))
        val doc = AxmlCodec.parse(axml).getOrThrow()
        assertTrue(doc.decodedXml.contains("package=\"com.example.app\""))

        val (rebuilt, newXml) = AxmlCodec.rebuild(doc, listOf("manifest", "package", "com.modified.pkg"))
        assertTrue(newXml.contains("package=\"com.modified.pkg\""))
        assertTrue(AxmlCodec.isBinaryXml(rebuilt))

        val attrs = AxmlCodec.parseAttributes(axml)
        assertEquals(1, attrs.size)
        assertEquals("package", attrs.first().attrName)
        assertEquals("com.example.app", attrs.first().displayValue)

        val patchedAttrBytes = AxmlCodec.patchAttributeValue(axml, 0, "package", "com.patched.via.attr").getOrThrow()
        assertTrue(AxmlCodec.parse(patchedAttrBytes).getOrThrow().decodedXml.contains("package=\"com.patched.via.attr\""))

        val editedXmlText = doc.decodedXml.replace("com.example.app", "com.edited.from.xml")
        val compiledBytes = AxmlCodec.applyXmlEdits(axml, editedXmlText).getOrThrow()
        assertTrue(AxmlCodec.parse(compiledBytes).getOrThrow().decodedXml.contains("package=\"com.edited.from.xml\""))
    }

    @Test
    fun smaliToolkit_convertsAndBuildsFlowChart() {
        val java = SmaliToolkit.smaliToJava(SmaliToolkit.SAMPLE_SMALI)
        assertTrue(java.contains("class Demo"))
        assertTrue(java.contains("checkCode"))
        assertTrue(java.contains("if (v1 == 0)"))

        val smali = SmaliToolkit.javaToSmali("package com.test;\npublic class Calc {\npublic int add(int a, int b) {\nreturn 42;\n}\n}")
        assertTrue(smali.contains(".class public Lcom/test/Calc;"))
        assertTrue(smali.contains(".method public add(II)I"))
        assertTrue(smali.contains("return v0"))

        val cfg = SmaliToolkit.buildFlowChart(SmaliToolkit.SAMPLE_SMALI)
        assertTrue(cfg.nodes.size >= 3)
        assertEquals(SmaliNodeKind.ENTRY, cfg.nodes.first().kind)
        assertTrue(cfg.nodes.any { it.kind == SmaliNodeKind.RETURN })
    }
}
