package com.example

import com.example.data.FileRepository
import com.example.data.RootShell
import com.example.data.ShizukuManager
import com.example.data.ShizukuShellService
import com.example.data.ShizukuStatus
import com.example.data.SyntaxHighlighter
import com.example.model.CodeLanguage
import com.example.model.FileCategory
import com.example.model.FileEntry
import com.example.model.VfsLocation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class FileOperationsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun buildProp_classifiedAsCodeAndPropertiesLanguage() {
        assertEquals(FileCategory.CODE, FileRepository.classifyFile("build.prop"))
        assertEquals(FileCategory.CODE, FileRepository.classifyFile("vendor.prop"))
        assertEquals(FileCategory.CODE, FileRepository.classifyFile("hosts"))
        assertEquals(CodeLanguage.PROPERTIES, SyntaxHighlighter.detectLanguage("build.prop"))
        assertEquals(CodeLanguage.PROPERTIES, SyntaxHighlighter.detectLanguage("/vendor/build.prop"))
    }

    @Test
    fun fullCrud_createEditCopyMoveRenameDelete() = runTest {
        val ctx = RuntimeEnvironment.getApplication()
        val repo = FileRepository(ctx)
        val paneA = tempFolder.newFolder("paneA")
        val paneB = tempFolder.newFolder("paneB")

        // 1. Create file & folder
        val createdFile = repo.createLocalFile(paneA.absolutePath, "test.prop", useRoot = false).getOrThrow()
        assertTrue(createdFile.exists())
        val createdDir = repo.createLocalFolder(paneA.absolutePath, "sub", useRoot = false).getOrThrow()
        assertTrue(createdDir.isDirectory)

        // 2. Write & read text
        val content = "ro.test.flag=1\ndebug.enabled=true\n"
        repo.writeText(createdFile.absolutePath, null, content, useRoot = false).getOrThrow()
        val entry = FileEntry(
            id = createdFile.absolutePath,
            name = createdFile.name,
            path = createdFile.absolutePath,
            isDirectory = false,
            sizeBytes = createdFile.length(),
            lastModified = createdFile.lastModified(),
            category = FileRepository.classifyFile(createdFile.name)
        )
        assertEquals(content, repo.readText(entry, useRoot = false).getOrThrow())

        // 3. Copy to paneB
        val copiedCount = repo.copyOrMoveEntries(listOf(entry), VfsLocation.Local(paneB.absolutePath), move = false, useRoot = false).getOrThrow()
        assertEquals(1, copiedCount)
        val copiedFile = File(paneB, "test.prop")
        assertTrue(copiedFile.exists())
        assertTrue(createdFile.exists())

        // 4. Rename original
        repo.renameEntry(entry, "renamed.prop", useRoot = false).getOrThrow()
        val renamedFile = File(paneA, "renamed.prop")
        assertTrue(renamedFile.exists())
        assertFalse(createdFile.exists())

        // 5. Move renamed file into sub folder
        val renamedEntry = entry.copy(id = renamedFile.absolutePath, name = renamedFile.name, path = renamedFile.absolutePath)
        val movedCount = repo.copyOrMoveEntries(listOf(renamedEntry), VfsLocation.Local(createdDir.absolutePath), move = true, useRoot = false).getOrThrow()
        assertEquals(1, movedCount)
        val movedFile = File(createdDir, "renamed.prop")
        assertTrue(movedFile.exists())
        assertFalse(renamedFile.exists())

        // 6. Delete non-empty directory & copied file
        val subEntry = FileEntry(
            id = createdDir.absolutePath,
            name = createdDir.name,
            path = createdDir.absolutePath,
            isDirectory = true,
            sizeBytes = 0L,
            lastModified = 0L,
            category = FileCategory.FOLDER
        )
        val copiedEntry = entry.copy(id = copiedFile.absolutePath, name = copiedFile.name, path = copiedFile.absolutePath)
        val deletedCount = repo.deleteEntries(listOf(subEntry, copiedEntry), useRoot = false).getOrThrow()
        assertEquals(2, deletedCount)
        assertFalse(createdDir.exists())
        assertFalse(movedFile.exists())
        assertFalse(copiedFile.exists())
    }

    @Test
    fun deleteReadOnlyFile_succeeds() = runTest {
        val ctx = RuntimeEnvironment.getApplication()
        val repo = FileRepository(ctx)
        val dir = tempFolder.newFolder("roTest")
        val f = File(dir, "locked.txt").apply {
            writeText("locked")
            setWritable(false)
        }
        val entry = FileEntry(
            id = f.absolutePath,
            name = f.name,
            path = f.absolutePath,
            isDirectory = false,
            sizeBytes = f.length(),
            lastModified = f.lastModified(),
            category = FileCategory.TEXT
        )
        val count = repo.deleteEntries(listOf(entry), useRoot = false).getOrThrow()
        assertEquals(1, count)
        assertFalse(f.exists())
    }

    @Test
    fun hexReadAndPatch_persistsExactBytes() = runTest {
        val ctx = RuntimeEnvironment.getApplication()
        val repo = FileRepository(ctx)
        val dir = tempFolder.newFolder("hexTest")
        val f = File(dir, "data.bin").apply {
            writeBytes(byteArrayOf(0x01, 0x02, 0x03, 0x04))
        }
        val entry = FileEntry(
            id = f.absolutePath,
            name = f.name,
            path = f.absolutePath,
            isDirectory = false,
            sizeBytes = f.length(),
            lastModified = f.lastModified(),
            category = FileCategory.BINARY
        )
        val (size, bytes) = repo.readHexPage(entry, 0L, 16, useRoot = false).getOrThrow()
        assertEquals(4L, size)
        assertEquals(0x02.toByte(), bytes[1])

        repo.applyHexPatches(f.absolutePath, mapOf(1L to 0xFE.toByte(), 3L to 0xAB.toByte()), useRoot = false).getOrThrow()
        val (_, updated) = repo.readHexPage(entry, 0L, 16, useRoot = false).getOrThrow()
        assertEquals(0xFE.toByte(), updated[1])
        assertEquals(0xAB.toByte(), updated[3])
    }

    @Test
    fun shellQuote_escapesSingleQuotesSafely() {
        assertEquals("'/vendor/build.prop'", RootShell.shellQuote("/vendor/build.prop"))
        assertEquals("'/tmp/it'\\''s file.txt'", RootShell.shellQuote("/tmp/it's file.txt"))
        assertEquals("0644", RootShell.permStringToOctal("-rw-r--r--"))
        assertEquals("0755", RootShell.permStringToOctal("drwxr-xr-x"))
    }

    @Test
    fun shizukuShellService_chunkedFileOperationsAndValidation() {
        val svc = ShizukuShellService()
        val root = tempFolder.newFolder("shzRoot")
        val sub = File(root, "nested")
        assertEquals("", svc.mkdirPath(sub.absolutePath))
        assertTrue(svc.isDirectory(sub.absolutePath))

        val file = File(sub, "payload.bin")
        assertEquals("", svc.touchPath(file.absolutePath))
        assertTrue(svc.exists(file.absolutePath))

        val part1 = ByteArray(1024) { (it % 251).toByte() }
        val part2 = ByteArray(512) { ((it + 7) % 251).toByte() }
        assertEquals("", svc.writeFileChunk(file.absolutePath, part1, false))
        assertEquals("", svc.writeFileChunk(file.absolutePath, part2, true))
        assertEquals((part1.size + part2.size).toLong(), svc.getFileSize(file.absolutePath))

        val readTail = svc.readFileChunk(file.absolutePath, part1.size.toLong(), 512)
        assertEquals(part2.size, readTail.size)
        assertTrue(part2.contentEquals(readTail))

        val listOut = svc.listDir(sub.absolutePath, true)
        assertTrue(listOut.contains("payload.bin"))

        val copied = File(root, "copied.bin")
        assertEquals("", svc.copyPath(file.absolutePath, copied.absolutePath))
        assertTrue(copied.exists())

        val moved = File(root, "moved.bin")
        assertEquals("", svc.movePath(copied.absolutePath, moved.absolutePath))
        assertTrue(moved.exists())
        assertFalse(copied.exists())

        assertTrue(svc.chmodPath(moved.absolutePath, "999", false).isNotEmpty())
        assertEquals("", svc.deletePath(sub.absolutePath))
        assertEquals("", svc.deletePath(moved.absolutePath))
        assertFalse(sub.exists())
        assertFalse(moved.exists())
    }

    @Test
    fun shizukuManager_reportsNotRunningSafelyWithoutBinder() {
        ShizukuManager.refreshStatus(autoBind = false)
        assertFalse(ShizukuManager.isReady())
        assertEquals(ShizukuStatus.NOT_RUNNING, ShizukuManager.status.value)
    }

    @Test
    fun deepSearch_findsFileNamesCodeLinesAndInsideZipContent() = runTest {
        val ctx = RuntimeEnvironment.getApplication()
        val repo = FileRepository(ctx)
        val root = tempFolder.newFolder("deepSearch")

        // 1. Source file whose filename AND multiple lines match "token"
        val codeFile = File(root, "token_helper.kt").apply {
            writeText(
                "val firstToken = \"abc\"\n" +
                    "fun unrelated() = Unit\n" +
                    "val secondToken = \"xyz\"\n"
            )
        }
        assertTrue(codeFile.exists())

        // 2. Zip archive containing a nested file with matching line content
        val zipFile = File(root, "bundle.zip")
        java.util.zip.ZipOutputStream(zipFile.outputStream()).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("res/config.json"))
            zos.write("""{"apiToken":"live_secret_123"}""".toByteArray())
            zos.closeEntry()
        }

        var hits: List<com.example.model.SearchResultItem> = emptyList()
        repo.searchStreaming(
            roots = listOf(VfsLocation.Local(root.absolutePath)),
            query = "token",
            searchContent = true,
            useRegex = false,
            caseSensitive = false,
            includeArchives = true,
            includeDeepBinary = true
        ).collect { hits = it }

        assertTrue("Expected filename hit", hits.any { it.matchKind == "NAME" && it.name == "token_helper.kt" })
        assertEquals(
            "Expected multiple matching code lines even when filename matches",
            2,
            hits.count { !it.isInsideArchive && it.matchKind == "CONTENT" && it.name == "token_helper.kt" }
        )
        assertTrue(
            "Expected content match inside ZIP entry",
            hits.any { it.isInsideArchive && it.matchKind == "CONTENT" && it.path == "res/config.json" }
        )
    }
}
