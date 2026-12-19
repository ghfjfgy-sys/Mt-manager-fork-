package com.example

import com.example.data.ApkToolkit
import com.example.data.FileRepository
import com.example.data.KeystoreManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class KeysAndBackupTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun singleBakBackupUpdatesInPlaceAndNeverMultiplies() {
        val file = File(tempFolder.root, "config.xml")
        file.writeText("<v1/>")

        val bak1 = FileRepository.ensureSingleBakBackup(file)
        assertNotNull(bak1)
        assertEquals("config.xml.bak", bak1!!.name)
        assertEquals("<v1/>", bak1.readText())

        file.writeText("<v2/>")
        val bak2 = FileRepository.ensureSingleBakBackup(file)
        assertEquals(bak1.absolutePath, bak2!!.absolutePath)
        assertEquals("<v2/>", bak2.readText())

        // No .bak1 or .bak2 files created
        val allNames = tempFolder.root.listFiles()!!.map { it.name }.sorted()
        assertEquals(listOf("config.xml", "config.xml.bak"), allNames)

        // Never creates .bak.bak
        assertNull(FileRepository.ensureSingleBakBackup(bak2))
    }

    @Test
    fun generateRsaKeystoreAndSignApkRoundTrip() = runBlocking {
        val ksFile = File(tempFolder.root, "custom_test.p12")
        KeystoreManager.generateKeystore(
            destFile = ksFile,
            alias = "mykey",
            password = "secretpassword",
            commonName = "DualDex Test",
            organization = "TestOrg",
            country = "US",
            validityYears = 10
        ).getOrThrow()

        assertTrue(ksFile.exists())
        val info = KeystoreManager.inspectKeystore(ksFile, "secretpassword").getOrThrow()
        assertEquals("PKCS12", info.format)
        assertEquals(1, info.aliases.size)
        assertEquals("mykey", info.aliases[0].alias)
        assertTrue(info.aliases[0].subjectDn.contains("DualDex Test"))
        assertTrue(info.aliases[0].sha256.isNotEmpty())

        // Build a minimal APK and sign it with the generated keystore
        val unsignedApk = File(tempFolder.root, "sample.apk")
        ZipOutputStream(FileOutputStream(unsignedApk)).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write("MANIFEST".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("classes.dex"))
            zos.write("DEX".toByteArray())
            zos.closeEntry()
        }
        val signedApk = File(tempFolder.root, "sample_signed.apk")
        val rep = ApkToolkit.signApkV1WithKeystore(
            apkPath = unsignedApk.absolutePath,
            keystoreFile = ksFile,
            storePassword = "secretpassword",
            alias = "mykey",
            destFile = signedApk
        ).getOrThrow()
        assertEquals("mykey", rep.aliasUsed)
        ZipFile(signedApk).use { zf ->
            assertNotNull(zf.getEntry("META-INF/MANIFEST.MF"))
            assertNotNull(zf.getEntry("META-INF/CERT.SF"))
            assertNotNull(zf.getEntry("META-INF/CERT.SIG"))
        }
    }
}
