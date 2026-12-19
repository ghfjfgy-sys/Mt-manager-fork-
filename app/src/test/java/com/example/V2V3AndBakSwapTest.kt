package com.example

import com.example.data.ApkToolkit
import com.example.data.ApkV2V3Signer
import com.example.data.FileRepository
import com.example.data.KeystoreManager
import com.example.data.RemoteProtocol
import com.example.data.defaultPort
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class V2V3AndBakSwapTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun v1V2V3SigningProducesValidCryptographicSigningBlock() = runBlocking {
        val ksFile = File(tempFolder.root, "v23_test.p12")
        KeystoreManager.generateKeystore(
            destFile = ksFile,
            alias = "release",
            password = "password123",
            commonName = "DualDex V2V3",
            organization = "TestLab",
            country = "US",
            validityYears = 10
        ).getOrThrow()

        val rawApk = File(tempFolder.root, "unsigned.apk")
        ZipOutputStream(FileOutputStream(rawApk)).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write("BINARY_MANIFEST_DATA".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("classes.dex"))
            zos.write("dex\n039\u0000PAYLOAD".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("resources.arsc"))
            zos.write("ARSC_TABLE_BYTES_1234".toByteArray())
            zos.closeEntry()
        }

        val signedApk = File(tempFolder.root, "signed_v23.apk")
        val report = ApkToolkit.signApkV1WithKeystore(
            apkPath = rawApk.absolutePath,
            keystoreFile = ksFile,
            storePassword = "password123",
            alias = "release",
            destFile = signedApk
        ).getOrThrow()

        assertTrue(report.algorithm.contains("v1+v2+v3"))
        val verification = ApkV2V3Signer.verifyV2V3Block(signedApk)
        assertTrue("Expected Signing Block present: $verification", verification.hasSigningBlock)
        assertTrue("Expected v2 block present", verification.hasV2)
        assertTrue("Expected v3 block present", verification.hasV3)
        assertTrue("Expected v2 signature valid: $verification", verification.v2SignatureValid)
        assertTrue("Expected v3 signature valid: $verification", verification.v3SignatureValid)
        assertTrue(verification.certificateSubject?.contains("DualDex V2V3") == true)
    }

    @Test
    fun bakSwapAndRestoreExchangeFilesCleanly() {
        val apk = File(tempFolder.root, "sample.apk")
        val bak = File(tempFolder.root, "sample.apk.bak")
        apk.writeText("MODIFIED_APK_BYTES")
        bak.writeText("ORIGINAL_APK_BYTES")

        assertTrue(FileRepository.isBakFile(bak.name))
        assertFalse(FileRepository.isBakFile(apk.name))
        assertEquals(apk.absolutePath, FileRepository.bakTargetFor(bak).absolutePath)

        // Swap: sample.apk <-> sample.apk.bak
        val (origAfterSwap, bakAfterSwap) = FileRepository.swapWithBak(bak).getOrThrow()
        assertEquals("ORIGINAL_APK_BYTES", origAfterSwap.readText())
        assertEquals("MODIFIED_APK_BYTES", bakAfterSwap.readText())

        // Swap again from the regular file side
        FileRepository.swapWithBak(apk).getOrThrow()
        assertEquals("MODIFIED_APK_BYTES", apk.readText())
        assertEquals("ORIGINAL_APK_BYTES", bak.readText())

        // Restore overwrites active file with .bak
        FileRepository.restoreFromBak(bak).getOrThrow()
        assertEquals("ORIGINAL_APK_BYTES", apk.readText())
        assertEquals("ORIGINAL_APK_BYTES", bak.readText())
    }

    @Test
    fun remoteProtocolsAndSevenZipRecognition() {
        assertEquals(443, RemoteProtocol.WEBDAV.defaultPort())
        assertEquals(22, RemoteProtocol.SFTP.defaultPort())
        assertEquals(21, RemoteProtocol.FTP.defaultPort())
        assertEquals(445, RemoteProtocol.SMB.defaultPort())
        assertTrue(FileRepository.isArchive("backup.7z"))
        assertTrue(FileRepository.isArchive("data.tar.gz"))
    }
}
