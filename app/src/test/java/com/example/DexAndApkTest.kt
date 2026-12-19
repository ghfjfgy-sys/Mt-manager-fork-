package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.data.ApkToolkit
import com.example.data.ApkV2V3Signer
import com.example.data.DexToolkit
import com.example.model.FileCategory
import com.example.model.FileEntry
import com.example.ui.DualDexViewModel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class DexAndApkTest {

    @Test
    fun dexToolkit_parseClassTreeExtractsPackageClassFieldMethodAndSmali() {
        val dex = buildMinimalDex()
        val classes = DexToolkit.parseClassTree(dex)
        assertEquals(1, classes.size)
        val cls = classes.first()
        assertEquals("com/example", cls.packagePath)
        assertEquals("Demo", cls.simpleName)
        assertEquals("com.example.Demo", cls.fullName)
        assertEquals("Demo.java", cls.sourceFile)
        assertEquals(1, cls.fields.size)
        assertEquals("version", cls.fields.first().name)
        assertEquals("int", cls.fields.first().readableType)
        assertTrue(cls.fields.first().isStatic)
        assertEquals(1, cls.methods.size)
        val method = cls.methods.first()
        assertEquals("greet", method.name)
        assertEquals("greet(String): void", method.readableSignature)
        assertEquals(2, method.registersSize)
        assertEquals(1, method.insnsSize)
        assertTrue(method.smaliCode.contains(".method public greet(Ljava/lang/String;)V"))
        assertTrue(method.smaliCode.contains("return-void"))
    }

    @Test
    fun apkToolkit_optimizeAndStripSignaturesWorks() = runTest {
        val tmpDir = File(System.getProperty("java.io.tmpdir"), "dualdex_apk_test_${System.nanoTime()}").apply { mkdirs() }
        try {
            val srcApk = File(tmpDir, "input.apk")
            val outApk = File(tmpDir, "stripped.apk")
            ZipOutputStream(FileOutputStream(srcApk)).use { zos ->
                zos.putNextEntry(ZipEntry("AndroidManifest.xml")); zos.write(byteArrayOf(3, 0, 8, 0)); zos.closeEntry()
                zos.putNextEntry(ZipEntry("classes.dex")); zos.write(byteArrayOf(0x64, 0x65, 0x78)); zos.closeEntry()
                zos.putNextEntry(ZipEntry("classes2.dex")); zos.write(byteArrayOf(0x64, 0x65, 0x78)); zos.closeEntry()
                zos.putNextEntry(ZipEntry("META-INF/MANIFEST.MF")); zos.write("Manifest-Version: 1.0".toByteArray()); zos.closeEntry()
                zos.putNextEntry(ZipEntry("META-INF/CERT.SF")); zos.write("sig".toByteArray()); zos.closeEntry()
                zos.putNextEntry(ZipEntry("META-INF/CERT.RSA")); zos.write(byteArrayOf(1, 2, 3)); zos.closeEntry()
            }

            assertEquals(listOf("classes.dex", "classes2.dex"), ApkToolkit.listDexEntries(srcApk.absolutePath))
            val extracted = ApkToolkit.extractEntry(srcApk.absolutePath, "classes.dex").getOrThrow()
            assertEquals(3, extracted.size)

            val report = ApkToolkit.optimizeAndRepack(srcApk.absolutePath, stripSignatures = true, destFile = outApk).getOrThrow()
            assertEquals(3, report.strippedEntries)
            assertEquals(3, report.totalEntries)

            ZipFile(outApk).use { zf ->
                assertNull(zf.getEntry("META-INF/CERT.SF"))
                assertNull(zf.getEntry("META-INF/CERT.RSA"))
                assertNull(zf.getEntry("META-INF/MANIFEST.MF"))
                assertTrue(zf.getEntry("classes.dex") != null)
            }
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun swipeToSelect_selectsSingleThenContinuousRangeAndTogglesOff() {
        val entries = (0..5).map { i ->
            FileEntry(
                id = if (i == 0) "parent" else "file_$i",
                name = if (i == 0) ".." else "file_$i.txt",
                path = "/tmp/$i",
                isDirectory = i == 0,
                sizeBytes = 10L,
                lastModified = 0L,
                category = if (i == 0) FileCategory.PARENT else FileCategory.TEXT,
                isParentLink = i == 0
            )
        }

        // First swipe selects file_1 and sets anchor
        val (sel1, anchor1) = DualDexViewModel.computeSwipeSelection(entries, emptySet(), null, "file_1")
        assertEquals(setOf("file_1"), sel1)
        assertEquals("file_1", anchor1)

        // Second swipe on file_4 selects continuous range file_1..file_4
        val (sel2, anchor2) = DualDexViewModel.computeSwipeSelection(entries, sel1, anchor1, "file_4")
        assertEquals(setOf("file_1", "file_2", "file_3", "file_4"), sel2)
        assertEquals("file_4", anchor2)

        // Swiping already selected file_2 deselects it
        val (sel3, _) = DualDexViewModel.computeSwipeSelection(entries, sel2, anchor2, "file_2")
        assertFalse("file_2" in sel3)
        assertTrue("file_1" in sel3 && "file_4" in sel3)
    }

    private fun buildMinimalDex(): ByteArray {
        val strings = listOf(
            "Lcom/example/Demo;",   // 0
            "Ljava/lang/Object;",   // 1
            "Ljava/lang/String;",   // 2
            "V",                    // 3
            "I",                    // 4
            "version",              // 5
            "greet",                // 6
            "Demo.java"             // 7
        )
        // types: 0=Demo, 1=Object, 2=String, 3=V, 4=I
        val typeToStr = intArrayOf(0, 1, 2, 3, 4)
        // proto 0: (String)V
        val dataOut = ByteArrayOutputStream()
        val dataBase = 0x70 + strings.size * 4 + typeToStr.size * 4 + 12 + 8 + 8 + 32

        fun align4() {
            while ((dataBase + dataOut.size()) % 4 != 0) dataOut.write(0)
        }

        // Write strings
        val stringOffs = IntArray(strings.size)
        for ((i, s) in strings.withIndex()) {
            stringOffs[i] = dataBase + dataOut.size()
            val utf8 = s.toByteArray(Charsets.UTF_8)
            dataOut.write(utf8.size) // ULEB128 < 128
            dataOut.write(utf8)
            dataOut.write(0)
        }
        align4()

        // Write type_list for proto params (String)
        val paramsOff = dataBase + dataOut.size()
        dataOut.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(1).putShort(2).putShort(0).array())

        // Write code_item for greet (2 regs, 1 ins, 0 outs, 0 tries, 0 debug, 1 insn = return-void 0x000e)
        align4()
        val codeOff = dataBase + dataOut.size()
        dataOut.write(
            ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
                .putShort(2).putShort(2).putShort(0).putShort(0)
                .putInt(0)
                .putInt(1)
                .putShort(0x000E)
                .putShort(0)
                .array()
        )

        // Write class_data_item: 1 static field (idx 0, public|static = 0x09), 0 instance, 0 direct, 1 virtual (idx 0, public = 0x01, codeOff)
        val classDataOff = dataBase + dataOut.size()
        dataOut.write(1) // static_fields_size
        dataOut.write(0) // instance_fields_size
        dataOut.write(0) // direct_methods_size
        dataOut.write(1) // virtual_methods_size
        dataOut.write(0) // field_idx_diff
        dataOut.write(0x09) // access_flags
        dataOut.write(0) // method_idx_diff
        dataOut.write(0x01) // access_flags
        // encode codeOff as ULEB128
        var v = codeOff
        do {
            var b = v and 0x7F
            v = v ushr 7
            if (v != 0) b = b or 0x80
            dataOut.write(b)
        } while (v != 0)

        val dataBytes = dataOut.toByteArray()
        val total = dataBase + dataBytes.size
        val dex = ByteArray(total)
        val buf = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN)

        // Magic + header
        System.arraycopy("dex\n035\u0000".toByteArray(Charsets.US_ASCII), 0, dex, 0, 8)
        buf.putInt(32, total)
        buf.putInt(36, 0x70)
        buf.putInt(40, 0x12345678)

        var pos = 0x70
        buf.putInt(56, strings.size); buf.putInt(60, pos)
        for (o in stringOffs) { buf.putInt(pos, o); pos += 4 }

        buf.putInt(64, typeToStr.size); buf.putInt(68, pos)
        for (sIdx in typeToStr) { buf.putInt(pos, sIdx); pos += 4 }

        buf.putInt(72, 1); buf.putInt(76, pos)
        buf.putInt(pos, 3); buf.putInt(pos + 4, 3); buf.putInt(pos + 8, paramsOff); pos += 12

        buf.putInt(80, 1); buf.putInt(84, pos)
        buf.putShort(pos, 0); buf.putShort(pos + 2, 4); buf.putInt(pos + 4, 5); pos += 8

        buf.putInt(88, 1); buf.putInt(92, pos)
        buf.putShort(pos, 0); buf.putShort(pos + 2, 0); buf.putInt(pos + 4, 6); pos += 8

        buf.putInt(96, 1); buf.putInt(100, pos)
        buf.putInt(pos, 0)       // class_idx = Demo
        buf.putInt(pos + 4, 1)   // access_flags = public
        buf.putInt(pos + 8, 1)   // superclass_idx = Object
        buf.putInt(pos + 12, 0)  // interfaces_off
        buf.putInt(pos + 16, 7)  // source_file_idx = Demo.java
        buf.putInt(pos + 20, 0)  // annotations_off
        buf.putInt(pos + 24, classDataOff)
        buf.putInt(pos + 28, 0)

        System.arraycopy(dataBytes, 0, dex, dataBase, dataBytes.size)
        return DexToolkit.repairBytes(dex, "classes.dex").first
    }

    @Test
    fun apkToolkit_multiDexListsAndExtractsOrderedSelection() = runTest {
        val dexBytes = buildMinimalDex()
        val apk = File.createTempFile("multidex_sample", ".apk")
        try {
            ZipOutputStream(FileOutputStream(apk)).use { zos ->
                // Write out of order to ensure numeric DEX sorting
                listOf("classes7.dex", "classes2.dex", "classes10.dex", "classes.dex", "classes3.dex").forEach { name ->
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(dexBytes)
                    zos.closeEntry()
                }
                zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
                zos.write("manifest".toByteArray())
                zos.closeEntry()
            }

            val details = ApkToolkit.listDexEntryDetails(apk.absolutePath)
            assertEquals(
                listOf("classes.dex", "classes2.dex", "classes3.dex", "classes7.dex", "classes10.dex"),
                details.map { it.name }
            )
            assertTrue(details.all { it.sizeBytes == dexBytes.size.toLong() })

            val subset = ApkToolkit.extractDexEntries(apk.absolutePath, listOf("classes7.dex", "classes2.dex")).getOrThrow()
            assertEquals(listOf("classes2.dex", "classes7.dex"), subset.map { it.name })
            assertEquals(2, subset.size)

            val single = ApkToolkit.extractDexEntries(apk.absolutePath, listOf("classes3.dex")).getOrThrow()
            assertEquals(listOf("classes3.dex"), single.map { it.name })
        } finally {
            apk.delete()
        }
    }

    @Test
    fun apkToolkit_updateApkInPlaceCreatesSingleBakAndSignsV1V2V3() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val tmpDir = File(System.getProperty("java.io.tmpdir"), "dualdex_apk_edit_${System.nanoTime()}").apply { mkdirs() }
        val fallbackDir = File(tmpDir, "fallback").apply { mkdirs() }
        try {
            val apk = File(tmpDir, "system_demo.apk")
            ZipOutputStream(FileOutputStream(apk)).use { zos ->
                zos.putNextEntry(ZipEntry("AndroidManifest.xml")); zos.write(byteArrayOf(3, 0, 8, 0)); zos.closeEntry()
                zos.putNextEntry(ZipEntry("assets/config.json")); zos.write("{\"v\":1}".toByteArray()); zos.closeEntry()
                zos.putNextEntry(ZipEntry("classes.dex")); zos.write(buildMinimalDex()); zos.closeEntry()
            }

            // First edit: Save & Sign
            val report1 = ApkToolkit.updateApkEntriesInPlace(
                context = ctx,
                archivePath = apk.absolutePath,
                replacements = mapOf("assets/config.json" to "{\"v\":2}".toByteArray()),
                signApk = true,
                fallbackDir = fallbackDir
            ).getOrThrow()

            assertTrue(report1.signed)
            assertFalse(report1.savedToFallbackCopy)
            val bakFile = File(tmpDir, "system_demo.apk.bak")
            assertTrue("Expected single .apk.bak file", bakFile.exists())
            assertEquals("{\"v\":2}", String(ApkToolkit.extractEntry(apk.absolutePath, "assets/config.json").getOrThrow()))

            // Second edit updates cleanly without creating .bak1 / .bak2
            val report2 = ApkToolkit.updateApkEntriesInPlace(
                context = ctx,
                archivePath = apk.absolutePath,
                replacements = mapOf("assets/config.json" to "{\"v\":3}".toByteArray()),
                signApk = true,
                fallbackDir = fallbackDir
            ).getOrThrow()

            assertTrue(report2.signed)
            assertFalse(File(tmpDir, "system_demo.apk.bak1").exists())
            assertFalse(File(tmpDir, "system_demo.apk.bak2").exists())
            // Second edit updates existing single .bak in-place (holds pre-edit v:2) with no .bak1/.bak2
            assertEquals("{\"v\":2}", String(ApkToolkit.extractEntry(bakFile.absolutePath, "assets/config.json").getOrThrow()))
            assertEquals("{\"v\":3}", String(ApkToolkit.extractEntry(apk.absolutePath, "assets/config.json").getOrThrow()))

            val sigVerify = ApkV2V3Signer.verifyV2V3Block(apk)
            assertTrue("Modified APK should have Signing Block", sigVerify.hasSigningBlock)
            assertTrue("Modified APK should have v2 scheme", sigVerify.hasV2)
            assertTrue("Modified APK should have v3 scheme", sigVerify.hasV3)
            assertTrue("Signed APK v2 verification should pass", sigVerify.v2SignatureValid)
            assertTrue("Signed APK v3 verification should pass", sigVerify.v3SignatureValid)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun apkToolkit_updateNestedApkManifestInsideApksBundle() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val tmpDir = File(System.getProperty("java.io.tmpdir"), "dualdex_apks_edit_${System.nanoTime()}").apply { mkdirs() }
        val fallbackDir = File(tmpDir, "fallback").apply { mkdirs() }
        try {
            val baseApkBytes = ByteArrayOutputStream().apply {
                ZipOutputStream(this).use { zos ->
                    zos.putNextEntry(ZipEntry("AndroidManifest.xml")); zos.write("<manifest package=\"old\"/>".toByteArray()); zos.closeEntry()
                    zos.putNextEntry(ZipEntry("classes.dex")); zos.write(buildMinimalDex()); zos.closeEntry()
                }
            }.toByteArray()

            val apksBundle = File(tmpDir, "demo.apks")
            ZipOutputStream(FileOutputStream(apksBundle)).use { zos ->
                zos.putNextEntry(ZipEntry("base.apk")); zos.write(baseApkBytes); zos.closeEntry()
            }

            val extractedBefore = ApkToolkit.extractEntry("${apksBundle.absolutePath}!/base.apk", "AndroidManifest.xml").getOrThrow()
            assertEquals("<manifest package=\"old\"/>", String(extractedBefore))

            val rep = ApkToolkit.updateApkEntriesInPlace(
                context = ctx,
                archivePath = apksBundle.absolutePath,
                replacements = mapOf("base.apk!/AndroidManifest.xml" to "<manifest package=\"new.mod\"/>".toByteArray()),
                signApk = true,
                fallbackDir = fallbackDir
            ).getOrThrow()

            assertTrue(rep.signed)
            assertTrue(File(tmpDir, "demo.apks.bak").exists())
            val extractedAfter = ApkToolkit.extractEntry("${apksBundle.absolutePath}!/base.apk", "AndroidManifest.xml").getOrThrow()
            assertEquals("<manifest package=\"new.mod\"/>", String(extractedAfter))
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
