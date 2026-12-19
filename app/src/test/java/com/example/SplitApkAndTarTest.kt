package com.example

import com.example.data.FileRepository
import com.example.data.SplitApkConverter
import com.example.data.TarArchiveReader
import com.example.model.FileCategory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class SplitApkAndTarTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun writeTarEntry(out: ByteArrayOutputStream, name: String, data: ByteArray, isDir: Boolean = false) {
        val header = ByteArray(512)
        val nameBytes = name.toByteArray(StandardCharsets.UTF_8)
        System.arraycopy(nameBytes, 0, header, 0, minOf(nameBytes.size, 100))
        val mode = (if (isDir) "0000755\u0000" else "0000644\u0000").toByteArray(StandardCharsets.US_ASCII)
        System.arraycopy(mode, 0, header, 100, mode.size)
        val sizeOct = "%011o\u0000".format(if (isDir) 0L else data.size.toLong()).toByteArray(StandardCharsets.US_ASCII)
        System.arraycopy(sizeOct, 0, header, 124, sizeOct.size)
        header[156] = (if (isDir) '5' else '0').code.toByte()
        // ustar magic
        System.arraycopy("ustar\u0000".toByteArray(StandardCharsets.US_ASCII), 0, header, 257, 6)
        out.write(header)
        if (!isDir && data.isNotEmpty()) {
            out.write(data)
            val pad = (512 - (data.size % 512)) % 512
            if (pad > 0) out.write(ByteArray(pad))
        }
    }

    private fun buildTarBytes(entries: List<Triple<String, ByteArray, Boolean>>): ByteArray {
        val out = ByteArrayOutputStream()
        entries.forEach { (name, data, isDir) -> writeTarEntry(out, name, data, isDir) }
        out.write(ByteArray(1024)) // EOF blocks
        return out.toByteArray()
    }

    @Test
    fun tarGzListAndExtractAllWorks() {
        val tarBytes = buildTarBytes(
            listOf(
                Triple("dir/", ByteArray(0), true),
                Triple("dir/hello.txt", "Salam DualDex".toByteArray(), false),
                Triple("root.cfg", "mode=ok".toByteArray(), false)
            )
        )
        val tgz = File(tempFolder.root, "sample.tar.gz")
        GZIPOutputStream(FileOutputStream(tgz)).use { it.write(tarBytes) }

        val listed = TarArchiveReader.listEntries(tgz.absolutePath)
        assertEquals(3, listed.size)
        assertTrue(listed.any { it.name == "dir/hello.txt" && !it.isDirectory })

        val outDir = File(tempFolder.root, "out_tgz")
        val count = TarArchiveReader.extractAll(tgz.absolutePath, outDir)
        assertEquals(2, count)
        assertEquals("Salam DualDex", File(outDir, "dir/hello.txt").readText())
        assertEquals("mode=ok", File(outDir, "root.cfg").readText())
    }

    @Test(expected = SecurityException::class)
    fun tarExtractBlocksZipSlip() {
        val evilTar = buildTarBytes(
            listOf(Triple("../escaped.txt", "nope".toByteArray(), false))
        )
        val tarFile = File(tempFolder.root, "evil.tar")
        tarFile.writeBytes(evilTar)
        TarArchiveReader.extractAll(tarFile.absolutePath, File(tempFolder.root, "safe_out"))
    }

    @Test
    fun standaloneGzListAndExtractWorks() {
        val gz = File(tempFolder.root, "note.txt.gz")
        GZIPOutputStream(FileOutputStream(gz)).use { it.write("gzip payload".toByteArray()) }

        val listed = TarArchiveReader.listEntries(gz.absolutePath)
        assertEquals(1, listed.size)
        assertEquals("note.txt", listed[0].name)

        val outDir = File(tempFolder.root, "out_gz")
        assertEquals(1, TarArchiveReader.extractAll(gz.absolutePath, outDir))
        assertEquals("gzip payload", File(outDir, "note.txt").readText())
    }

    @Test
    fun splitBundleInspectAndMergeProducesSingleUnsignedApk() = runBlocking {
        val baseApk = File(tempFolder.root, "base.apk")
        ZipOutputStream(FileOutputStream(baseApk)).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write("BASE_MANIFEST".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("classes.dex"))
            zos.write("BASE_DEX".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("META-INF/CERT.RSA"))
            zos.write("OLD_SIG".toByteArray())
            zos.closeEntry()
        }

        val splitApk = File(tempFolder.root, "split_config.arm64_v8a.apk")
        ZipOutputStream(FileOutputStream(splitApk)).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write("SPLIT_MANIFEST".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("lib/arm64-v8a/libnative.so"))
            zos.write("NATIVE_SO".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
            zos.write("OLD_MF".toByteArray())
            zos.closeEntry()
        }

        val bundle = File(tempFolder.root, "demo.xapk")
        ZipOutputStream(FileOutputStream(bundle)).use { zos ->
            zos.putNextEntry(ZipEntry("base.apk"))
            zos.write(baseApk.readBytes())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("split_config.arm64_v8a.apk"))
            zos.write(splitApk.readBytes())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("Android/obb/com.demo/main.1.com.demo.obb"))
            zos.write("OBB_DATA".toByteArray())
            zos.closeEntry()
        }

        val report = SplitApkConverter.inspectBundle(bundle).getOrThrow()
        assertEquals("base.apk", report.baseApkEntry)
        assertEquals(listOf("split_config.arm64_v8a.apk"), report.splitApkEntries)
        assertEquals(1, report.obbEntries.size)

        val mergedApk = File(tempFolder.root, "demo_merged.apk")
        val obbOut = File(tempFolder.root, "obb_out")
        val res = SplitApkConverter.mergeToSingleApk(bundle, mergedApk, extractObbDir = obbOut).getOrThrow()
        assertEquals(2, res.mergedSplitsCount)
        assertEquals(1, res.extractedObbCount)
        assertTrue(File(obbOut, "main.1.com.demo.obb").exists())
        assertTrue(res.strippedSignatureEntries >= 2)

        ZipFile(mergedApk).use { zf ->
            assertEquals("BASE_MANIFEST", zf.getInputStream(zf.getEntry("AndroidManifest.xml")).readBytes().decodeToString())
            assertEquals("NATIVE_SO", zf.getInputStream(zf.getEntry("lib/arm64-v8a/libnative.so")).readBytes().decodeToString())
            assertFalse(zf.getEntry("META-INF/CERT.RSA") != null)
            assertFalse(zf.getEntry("META-INF/MANIFEST.MF") != null)
        }
    }

    @Test
    fun repositoryClassifiesNewFormats() {
        assertEquals(FileCategory.APK, FileRepository.classifyFile("app.apkm"))
        assertEquals(FileCategory.APK, FileRepository.classifyFile("game.xapk"))
        assertEquals(FileCategory.ARCHIVE, FileRepository.classifyFile("backup.tgz"))
        assertTrue(FileRepository.isArchive("backup.tar.gz"))
        assertTrue(FileRepository.isArchive("bundle.apks"))
        assertTrue(FileRepository.isArchive("dump.gz"))
    }
}
