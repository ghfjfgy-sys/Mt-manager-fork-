package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import android.system.Os
import android.webkit.MimeTypeMap
import com.example.model.FileCategory
import com.example.model.FileEntry
import com.example.model.FilePropertiesData
import com.example.model.SearchResultItem
import com.example.model.SortField
import com.example.model.StorageMount
import com.example.model.VfsLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class FileRepository(private val context: Context) {

    val workspaceDir: File get() = File(context.filesDir, "Workspace")
    val labDir: File get() = File(context.filesDir, "Lab")
    val externalAppDir: File? get() = context.getExternalFilesDir(null)
    val cacheRootDir: File get() = context.cacheDir

    /**
     * Seeds real inspectable files inside the app's private Workspace & Lab directories on first launch
     * so every tool (Dual-Pane Copy/Move, Code Editor, Hex Editor, Diff Compare, ZIP Browser)
     * operates on real files immediately.
     */
    suspend fun ensureStarterWorkspace() = withContext(Dispatchers.IO) {
        if (!workspaceDir.exists()) {
            workspaceDir.mkdirs()
            File(workspaceDir, "smali").mkdirs()
            File(workspaceDir, "res/values").mkdirs()
            File(workspaceDir, "scripts").mkdirs()

            File(workspaceDir, "README.md").writeText(
                """
                # DualDex Workspace

                Welcome to **DualDex** — a dual-pane Android file manager and power toolkit.

                ## Quick Workflow
                - Tap any **folder** to enter inside that pane.
                - Tap a **.zip / .jar / .apk** file to browse directly inside the archive.
                - Tap **code or text** files to edit with syntax highlighting, undo/redo, and find/replace.
                - Long-press any row to multi-select for **Copy ↔**, **Move ↔**, **Zip**, **Diff**, or **Delete**.
                - Open the **navigation drawer** to mount any device folder via Storage Access Framework or inspect installed APKs.
                """.trimIndent() + "\n"
            )

            File(workspaceDir, "app_config.json").writeText(
                """
                {
                  "appName": "DualDexSample",
                  "version": "1.2.0",
                  "minSdk": 24,
                  "targetSdk": 37,
                  "debuggable": true,
                  "features": {
                    "hexEditor": true,
                    "axmlDecoder": true,
                    "darkTheme": true,
                    "telemetry": false
                  },
                  "endpoints": {
                    "primary": "https://api.example.local/v1",
                    "timeoutMs": 15000
                  }
                }
                """.trimIndent() + "\n"
            )

            File(workspaceDir, "AndroidManifest.xml").writeText(
                """
                <?xml version="1.0" encoding="utf-8"?>
                <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                    package="com.example.sample">

                    <!-- Zero-permission SAF storage access -->
                    <application
                        android:allowBackup="true"
                        android:label="@string/app_name"
                        android:supportsRtl="true">

                        <activity
                            android:name=".MainActivity"
                            android:exported="true">
                            <intent-filter>
                                <action android:name="android.intent.action.MAIN" />
                                <category android:name="android.intent.category.LAUNCHER" />
                            </intent-filter>
                        </activity>
                    </application>
                </manifest>
                """.trimIndent() + "\n"
            )

            File(workspaceDir, "res/values/strings.xml").writeText(
                """
                <resources>
                    <string name="app_name">Sample Module</string>
                    <string name="status_ready">Workspace ready</string>
                </resources>
                """.trimIndent() + "\n"
            )

            File(workspaceDir, "smali/MainActivity.smali").writeText(
                """
                .class public final Lcom/example/sample/MainActivity;
                .super Ljava/lang/Object;
                .source "MainActivity.kt"

                # Sample Smali snippet for syntax highlighting inspection
                .method public static final computeChecksum(I)I
                    .registers 3
                    .prologue

                    const v0, 0x1024
                    const-string v1, "DualDex"
                    if-nez v0, :skip_branch
                    return v0

                    :skip_branch
                    return-void
                .end method
                """.trimIndent() + "\n"
            )

            File(workspaceDir, "scripts/inspect.sh").writeText(
                """
                #!/system/bin/sh
                # Quick workspace check script
                TARGET="${'$'}{1:-./Workspace}"
                echo "Scanning target: ${'$'}TARGET"
                for f in "${'$'}TARGET"/*; do
                    echo " -> ${'$'}f"
                done
                exit 0
                """.trimIndent() + "\n"
            )

            File(workspaceDir, "header_sample.bin").writeBytes(
                byteArrayOf(
                    0x64, 0x65, 0x78, 0x0A, 0x30, 0x33, 0x39, 0x00, // dex\n039\0
                    0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte(),
                    0x44, 0x75, 0x61, 0x6C, 0x44, 0x65, 0x78, 0x20, // "DualDex "
                    0x48, 0x65, 0x78, 0x20, 0x4C, 0x61, 0x62, 0x00, // "Hex Lab\0"
                    0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08,
                    0xCA.toByte(), 0xFE.toByte(), 0xBA.toByte(), 0xBE.toByte(),
                    0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x08, 0x00, // PK..
                    0x7F, 0x45, 0x4C, 0x46, 0x02, 0x01, 0x01, 0x00, // .ELF
                    0x00, 0x01, 0x02, 0x03, 0x10, 0x20, 0x30, 0x40
                )
            )

            File(workspaceDir, ".hidden_notes").writeText(
                "Dotfile visibility test: toggle Show Hidden from the pane menu.\n"
            )

            File(workspaceDir, "sample_build.prop").writeText(
                """
                # Sample Android build.prop for editor & syntax highlighting
                ro.product.brand=DualDex
                ro.product.model=PowerLab
                ro.build.version.release=15
                ro.build.version.sdk=35
                persist.sys.timezone=UTC
                debug.sf.hw=1
                """.trimIndent() + "\n"
            )
        }

        if (!labDir.exists()) {
            labDir.mkdirs()
            File(labDir, "exports").mkdirs()
            File(labDir, "app_config_v2.json").writeText(
                """
                {
                  "appName": "DualDexSample",
                  "version": "1.3.0-rc1",
                  "minSdk": 26,
                  "targetSdk": 37,
                  "debuggable": false,
                  "features": {
                    "hexEditor": true,
                    "axmlDecoder": true,
                    "darkTheme": true,
                    "diffEngine": true,
                    "telemetry": false
                  },
                  "endpoints": {
                    "primary": "https://api.example.local/v2",
                    "fallback": "https://cdn.example.local/v2",
                    "timeoutMs": 10000
                  }
                }
                """.trimIndent() + "\n"
            )

            File(labDir, "patch_notes.properties").writeText(
                """
                # Release metadata
                build.channel=stable
                archive.format=zip
                diff.algorithm=lcs
                checksum.algos=CRC32,MD5,SHA1,SHA256
                """.trimIndent() + "\n"
            )

            File(labDir, "notes.kt").writeText(
                """
                package com.example.lab

                data class PatchRecord(
                    val fileName: String,
                    val offset: Long,
                    val verified: Boolean = true
                )

                fun summarize(records: List<PatchRecord>): String {
                    val count = records.count { it.verified }
                    return "Verified ${'$'}count / ${'$'}{records.size} patches"
                }
                """.trimIndent() + "\n"
            )

            val bundleZip = File(labDir, "sample_bundle.zip")
            runCatching {
                createZipFromLocalFiles(
                    sources = listOf(
                        File(workspaceDir, "README.md"),
                        File(workspaceDir, "app_config.json"),
                        File(workspaceDir, "smali"),
                        File(workspaceDir, "res")
                    ),
                    destZip = bundleZip
                )
            }
        }
    }

    fun getStorageMounts(safMounts: List<SavedSafMount>): List<StorageMount> {
        val mounts = mutableListOf<StorageMount>()
        val internalPath = android.os.Environment.getExternalStorageDirectory()?.absolutePath
            ?.takeIf { it.isNotBlank() } ?: "/storage/emulated/0"
        val internalDir = File(internalPath)
        mounts.add(
            StorageMount(
                id = "internal_storage",
                label = "Internal Storage",
                subtitle = internalPath,
                location = VfsLocation.Local(internalPath),
                totalBytes = internalDir.totalSpace,
                freeBytes = internalDir.freeSpace
            )
        )
        mounts.add(
            StorageMount(
                id = "android_data",
                label = "Android/data (Shizuku)",
                subtitle = "/storage/emulated/0/Android/data",
                location = VfsLocation.Local("/storage/emulated/0/Android/data"),
                totalBytes = File("/storage/emulated/0").totalSpace,
                freeBytes = File("/storage/emulated/0").freeSpace
            )
        )
        mounts.add(
            StorageMount(
                id = "android_obb",
                label = "Android/obb (Shizuku)",
                subtitle = "/storage/emulated/0/Android/obb",
                location = VfsLocation.Local("/storage/emulated/0/Android/obb"),
                totalBytes = File("/storage/emulated/0").totalSpace,
                freeBytes = File("/storage/emulated/0").freeSpace
            )
        )
        mounts.add(
            StorageMount(
                id = "root_fs",
                label = "Root (/)",
                subtitle = "/",
                location = VfsLocation.Local("/"),
                totalBytes = File("/").totalSpace,
                freeBytes = File("/").freeSpace
            )
        )
        mounts.add(
            StorageMount(
                id = "system_ro",
                label = "System",
                subtitle = "/system",
                location = VfsLocation.Local("/system"),
                totalBytes = File("/system").totalSpace,
                freeBytes = File("/system").freeSpace
            )
        )
        mounts.add(
            StorageMount(
                id = "vendor_ro",
                label = "Vendor",
                subtitle = "/vendor",
                location = VfsLocation.Local("/vendor"),
                totalBytes = File("/vendor").totalSpace,
                freeBytes = File("/vendor").freeSpace
            )
        )
        mounts.add(
            StorageMount(
                id = "data_root",
                label = "Data",
                subtitle = "/data",
                location = VfsLocation.Local("/data"),
                totalBytes = File("/data").totalSpace,
                freeBytes = File("/data").freeSpace
            )
        )
        mounts.add(
            StorageMount(
                id = "samsung_efs",
                label = "EFS (Samsung)",
                subtitle = "/efs",
                location = VfsLocation.Local("/efs"),
                totalBytes = File("/efs").totalSpace,
                freeBytes = File("/efs").freeSpace
            )
        )
        mounts.add(
            StorageMount(
                id = "samsung_efs_imei",
                label = "EFS / imei (CSC)",
                subtitle = "/efs/imei",
                location = VfsLocation.Local("/efs/imei"),
                totalBytes = File("/efs/imei").totalSpace,
                freeBytes = File("/efs/imei").freeSpace
            )
        )
        safMounts.forEach { saf ->
            val treeUri = Uri.parse(saf.treeUriString)
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            val rootDocUri = rootDocId?.let { DocumentsContract.buildDocumentUriUsingTree(treeUri, it) }
            if (rootDocUri != null) {
                mounts.add(
                    StorageMount(
                        id = "saf_${saf.treeUriString.hashCode()}",
                        label = saf.label,
                        subtitle = "SAF Mounted Folder",
                        location = VfsLocation.Saf(
                            treeUriString = saf.treeUriString,
                            currentDocUriString = rootDocUri.toString(),
                            displayPath = "saf://${saf.label}/",
                            rootLabel = saf.label
                        ),
                        isSafMount = true
                    )
                )
            }
        }
        return mounts
    }

    suspend fun listLocation(
        location: VfsLocation,
        sortField: SortField,
        ascending: Boolean,
        showHidden: Boolean,
        filterQuery: String,
        useRoot: Boolean = true,
        useShizuku: Boolean = true
    ): Result<List<FileEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = when (location) {
                is VfsLocation.Local -> listLocal(location.path, showHidden, useRoot, useShizuku)
                is VfsLocation.Archive -> listArchive(location.archivePath, location.innerPath)
                is VfsLocation.Saf -> listSaf(location)
            }
            val q = filterQuery.trim().lowercase()
            val filtered = if (q.isEmpty()) raw else raw.filter { it.isParentLink || it.name.lowercase().contains(q) }
            val parent = filtered.filter { it.isParentLink }
            val items = filtered.filter { !it.isParentLink }
            val sorted = sortEntries(items, sortField, ascending)
            parent + sorted
        }
    }

    private fun isScopedAndroidRestricted(path: String): Boolean {
        val norm = path.replace('\\', '/')
        return norm.startsWith("/storage/emulated/0/Android/data") ||
            norm.startsWith("/storage/emulated/0/Android/obb") ||
            norm.startsWith("/sdcard/Android/data") ||
            norm.startsWith("/sdcard/Android/obb")
    }

    private suspend fun listLocal(
        path: String,
        showHidden: Boolean,
        useRoot: Boolean,
        useShizuku: Boolean
    ): List<FileEntry> {
        val shizukuReady = useShizuku && ShizukuManager.isReady()
        if (shizukuReady && isScopedAndroidRestricted(path)) {
            ShizukuManager.listDirectory(path, showHidden).onSuccess { return it }
        }
        val dir = File(path)
        val children = if (dir.exists() && dir.canRead()) dir.listFiles() else null
        if (children == null) {
            if (shizukuReady) {
                ShizukuManager.listDirectory(path, showHidden).onSuccess { return it }
            }
            if (useRoot && RootShell.findSuBinary() != null) {
                return RootShell.listDirectory(path, showHidden).getOrThrow()
            }
            throw IllegalStateException(
                if (!dir.exists()) "Directory does not exist: $path"
                else "Permission denied (EACCES): $path — connect Shizuku / Shizuku-Next (for Android/data, obb & ADB shell paths) or enable Root (su) on a rooted device."
            )
        }
        val list = mutableListOf<FileEntry>()
        val parentFile = dir.parentFile
        if (parentFile != null && (parentFile.canRead() || shizukuReady || (useRoot && RootShell.findSuBinary() != null))) {
            list.add(
                FileEntry(
                    id = "parent::${parentFile.absolutePath}",
                    name = "..",
                    path = parentFile.absolutePath,
                    isDirectory = true,
                    sizeBytes = 0L,
                    lastModified = 0L,
                    category = FileCategory.PARENT,
                    isParentLink = true
                )
            )
        }
        for (f in children) {
            if (!showHidden && f.name.startsWith(".")) continue
            val isDir = f.isDirectory
            val count = if (isDir) runCatching { f.list()?.size }.getOrNull() else null
            val posix = readPosixInfo(f)
            list.add(
                FileEntry(
                    id = f.absolutePath,
                    name = f.name,
                    path = f.absolutePath,
                    isDirectory = isDir,
                    sizeBytes = if (isDir) 0L else f.length(),
                    lastModified = f.lastModified(),
                    category = if (isDir) FileCategory.FOLDER else classifyFile(f.name),
                    permissions = posix.permString,
                    octalMode = posix.octal,
                    ownerGroup = posix.ownerGroup,
                    itemCount = count,
                    mimeType = guessMimeType(f.name),
                    isHidden = f.name.startsWith("."),
                    isReadable = f.canRead(),
                    isWritable = f.canWrite()
                )
            )
        }
        return list
    }

    private fun listArchive(archivePath: String, innerPath: String): List<FileEntry> {
        val normalizedPrefix = innerPath.trimStart('/').let {
            if (it.isEmpty() || it.endsWith('/')) it else "$it/"
        }
        val result = mutableListOf<FileEntry>()
        // Parent link always lets user exit nested dir or exit archive back to host folder
        result.add(
            FileEntry(
                id = "archive_parent::$archivePath::$normalizedPrefix",
                name = "..",
                path = if (normalizedPrefix.isEmpty()) File(archivePath).parent ?: "/" else normalizedPrefix,
                isDirectory = true,
                sizeBytes = 0L,
                lastModified = 0L,
                category = FileCategory.PARENT,
                isFromArchive = true,
                archivePath = archivePath,
                isParentLink = true
            )
        )

        val dirSeen = linkedMapOf<String, Long>()
        val files = mutableListOf<FileEntry>()

        ZipFile(archivePath).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val e = entries.nextElement()
                val name = e.name.trimStart('/')
                if (!name.startsWith(normalizedPrefix) || name == normalizedPrefix) continue
                val remainder = name.removePrefix(normalizedPrefix)
                val slashIdx = remainder.indexOf('/')
                if (slashIdx >= 0) {
                    val subDirName = remainder.substring(0, slashIdx)
                    val fullDir = "$normalizedPrefix$subDirName/"
                    if (subDirName.isNotEmpty() && fullDir !in dirSeen) {
                        dirSeen[fullDir] = e.time
                    }
                } else {
                    files.add(
                        FileEntry(
                            id = "zip::$archivePath::$name",
                            name = remainder,
                            path = name,
                            isDirectory = false,
                            sizeBytes = maxOf(0L, e.size),
                            lastModified = maxOf(0L, e.time),
                            category = classifyFile(remainder),
                            permissions = "-r--r--r--",
                            isFromArchive = true,
                            archivePath = archivePath,
                            archiveEntryPath = name,
                            mimeType = guessMimeType(remainder),
                            isReadable = true,
                            isWritable = false
                        )
                    )
                }
            }
        }

        dirSeen.forEach { (fullPath, time) ->
            val dirName = fullPath.trimEnd('/').substringAfterLast('/')
            result.add(
                FileEntry(
                    id = "zipdir::$archivePath::$fullPath",
                    name = dirName,
                    path = fullPath,
                    isDirectory = true,
                    sizeBytes = 0L,
                    lastModified = maxOf(0L, time),
                    category = FileCategory.FOLDER,
                    permissions = "dr-xr-xr-x",
                    isFromArchive = true,
                    archivePath = archivePath,
                    archiveEntryPath = fullPath,
                    isReadable = true,
                    isWritable = false
                )
            )
        }
        result.addAll(files)
        return result
    }

    private fun listSaf(location: VfsLocation.Saf): List<FileEntry> {
        val treeUri = Uri.parse(location.treeUriString)
        val docUri = Uri.parse(location.currentDocUriString)
        val docId = DocumentsContract.getDocumentId(docUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        val list = mutableListOf<FileEntry>()
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        if (docId != rootDocId) {
            list.add(
                FileEntry(
                    id = "saf_parent::$docId",
                    name = "..",
                    path = "",
                    isDirectory = true,
                    sizeBytes = 0L,
                    lastModified = 0L,
                    category = FileCategory.PARENT,
                    isSaf = true,
                    isParentLink = true
                )
            )
        }
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            while (cursor.moveToNext()) {
                val childId = cursor.getString(idIdx) ?: continue
                val childName = cursor.getString(nameIdx) ?: "unnamed"
                val mime = cursor.getString(mimeIdx) ?: "application/octet-stream"
                val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                val mod = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                list.add(
                    FileEntry(
                        id = childUri.toString(),
                        name = childName,
                        path = "${location.displayPath}$childName",
                        isDirectory = isDir,
                        sizeBytes = if (isDir) 0L else size,
                        lastModified = mod,
                        category = if (isDir) FileCategory.FOLDER else classifyFile(childName),
                        permissions = if (isDir) "drwxrwx---" else "-rw-rw----",
                        isSaf = true,
                        safUriString = childUri.toString(),
                        mimeType = mime,
                        isHidden = childName.startsWith(".")
                    )
                )
            }
        }
        return list
    }

    private fun sortEntries(
        items: List<FileEntry>,
        field: SortField,
        ascending: Boolean
    ): List<FileEntry> {
        val comparator = when (field) {
            SortField.NAME -> compareBy<FileEntry> { it.name.lowercase() }
            SortField.SIZE -> compareBy<FileEntry> { it.sizeBytes }.thenBy { it.name.lowercase() }
            SortField.DATE -> compareBy<FileEntry> { it.lastModified }.thenBy { it.name.lowercase() }
            SortField.TYPE -> compareBy<FileEntry> {
                it.name.substringAfterLast('.', "").lowercase()
            }.thenBy { it.name.lowercase() }
        }
        val finalComp = if (ascending) comparator else comparator.reversed()
        return items.sortedWith(compareByDescending<FileEntry> { it.isDirectory }.then(finalComp))
    }

    suspend fun createLocalFile(
        dirPath: String,
        name: String,
        useRoot: Boolean = true,
        useShizuku: Boolean = true
    ): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val target = File(dirPath, name.trim())
                if (target.exists()) throw IllegalStateException("File already exists: $name")
                target.parentFile?.mkdirs()
                val created = runCatching { target.createNewFile() }.getOrDefault(false)
                if (!created) {
                    if (useShizuku && ShizukuManager.isReady()) {
                        val shz = ShizukuManager.touch(target.absolutePath)
                        if (shz.isSuccess) return@runCatching target
                    }
                    if (useRoot && RootShell.findSuBinary() != null) {
                        RootShell.touch(target.absolutePath).getOrThrow()
                    } else {
                        throw IllegalStateException("Permission denied creating '$name' in $dirPath")
                    }
                }
                target
            }
        }

    suspend fun createLocalFolder(
        dirPath: String,
        name: String,
        useRoot: Boolean = true,
        useShizuku: Boolean = true
    ): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val target = File(dirPath, name.trim())
                if (target.exists()) throw IllegalStateException("Folder already exists: $name")
                if (!target.mkdirs()) {
                    if (useShizuku && ShizukuManager.isReady()) {
                        val shz = ShizukuManager.mkdir(target.absolutePath)
                        if (shz.isSuccess) return@runCatching target
                    }
                    if (useRoot && RootShell.findSuBinary() != null) {
                        RootShell.mkdir(target.absolutePath).getOrThrow()
                    } else {
                        throw IllegalStateException("Permission denied creating folder '$name' in $dirPath")
                    }
                }
                target
            }
        }

    suspend fun createSafEntry(parentDocUri: String, name: String, isDir: Boolean): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                val mime = if (isDir) DocumentsContract.Document.MIME_TYPE_DIR else guessMimeType(name)
                DocumentsContract.createDocument(context.contentResolver, Uri.parse(parentDocUri), mime, name)
                    ?: throw IllegalStateException("Failed to create SAF document")
            }
        }

    suspend fun renameEntry(
        entry: FileEntry,
        newName: String,
        useRoot: Boolean = true,
        useShizuku: Boolean = true
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                when {
                    entry.isSaf && entry.safUriString != null -> {
                        DocumentsContract.renameDocument(context.contentResolver, Uri.parse(entry.safUriString), newName)
                            ?: throw IllegalStateException("Rename failed")
                    }
                    !entry.isFromArchive -> {
                        val src = File(entry.path)
                        val dst = File(src.parentFile, newName.trim())
                        if (dst.exists()) throw IllegalStateException("Target name already exists")
                        if (!src.renameTo(dst)) {
                            var done = false
                            if (useShizuku && ShizukuManager.isReady()) {
                                done = ShizukuManager.rename(src.absolutePath, dst.absolutePath).isSuccess
                            }
                            if (!done) {
                                if (useRoot && RootShell.findSuBinary() != null) {
                                    RootShell.rename(src.absolutePath, dst.absolutePath).getOrThrow()
                                } else {
                                    throw IllegalStateException("Permission denied renaming ${src.name}")
                                }
                            }
                        }
                    }
                    else -> throw IllegalStateException("Cannot rename inside a read-only archive")
                }
                Unit
            }
        }

    suspend fun deleteEntries(
        entries: List<FileEntry>,
        useRoot: Boolean = true,
        useShizuku: Boolean = true
    ): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                var count = 0
                val errors = mutableListOf<String>()
                entries.forEach { entry ->
                    when {
                        entry.isSaf && entry.safUriString != null -> {
                            val ok = runCatching {
                                DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(entry.safUriString))
                            }.getOrDefault(false)
                            if (ok) count++ else errors.add(entry.name)
                        }
                        !entry.isFromArchive -> {
                            val file = File(entry.path)
                            val shizukuReady = useShizuku && ShizukuManager.isReady()
                            if (!file.exists() && !entry.usedRoot && !shizukuReady) {
                                errors.add("${entry.name} (not found)")
                            } else {
                                // Clear read-only flag on local files before deleting
                                val deletedDirect = runCatching {
                                    makeWritableRecursively(file)
                                    file.deleteRecursively()
                                }.getOrDefault(false)

                                if (deletedDirect || (!file.exists() && !shizukuReady)) {
                                    count++
                                } else {
                                    var handled = false
                                    if (shizukuReady) {
                                        ShizukuManager.delete(entry.path).onSuccess {
                                            count++
                                            handled = true
                                        }
                                    }
                                    if (!handled) {
                                        if (useRoot && RootShell.findSuBinary() != null) {
                                            RootShell.delete(entry.path)
                                                .onSuccess { count++ }
                                                .onFailure { errors.add("${entry.name}: ${it.message}") }
                                        } else {
                                            errors.add("${entry.name} (permission denied)")
                                        }
                                    }
                                }
                            }
                        }
                        else -> errors.add("${entry.name} (inside read-only archive)")
                    }
                }
                if (count == 0 && errors.isNotEmpty()) {
                    throw IllegalStateException("Delete failed: ${errors.joinToString("; ")}")
                }
                if (errors.isNotEmpty()) {
                    throw IllegalStateException("Deleted $count, failed: ${errors.joinToString("; ")}")
                }
                count
            }
        }

    private fun makeWritableRecursively(file: File) {
        runCatching {
            file.setWritable(true, false)
            if (file.isDirectory) {
                file.listFiles()?.forEach { makeWritableRecursively(it) }
            }
        }
    }

    suspend fun copyOrMoveEntries(
        sources: List<FileEntry>,
        destLocation: VfsLocation,
        move: Boolean,
        useRoot: Boolean = true,
        useShizuku: Boolean = true
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val destLocalDir = when (destLocation) {
                is VfsLocation.Local -> File(destLocation.path)
                else -> throw IllegalStateException("Destination must be a local folder")
            }
            val destWritable = (destLocalDir.exists() || destLocalDir.mkdirs()) && destLocalDir.canWrite()
            val canUseShizuku = useShizuku && ShizukuManager.isReady()
            val canUseRoot = useRoot && RootShell.findSuBinary() != null
            if (!destWritable && !canUseShizuku && !canUseRoot) {
                throw IllegalStateException("Destination folder is read-only: ${destLocalDir.absolutePath}")
            }

            var processed = 0
            for (src in sources) {
                when {
                    src.isFromArchive && src.archivePath != null && src.archiveEntryPath != null -> {
                        if (!destWritable) throw IllegalStateException("Destination must be writable to extract")
                        extractArchiveEntry(src.archivePath, src.archiveEntryPath, destLocalDir)
                        processed++
                    }
                    src.isSaf && src.safUriString != null -> {
                        if (!destWritable) throw IllegalStateException("Destination must be writable to import")
                        val dst = uniqueFile(destLocalDir, src.name)
                        context.contentResolver.openInputStream(Uri.parse(src.safUriString))?.use { input ->
                            FileOutputStream(dst).use { output -> input.copyTo(output) }
                        } ?: throw IllegalStateException("Cannot read SAF source: ${src.name}")
                        if (move) {
                            DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(src.safUriString))
                        }
                        processed++
                    }
                    else -> {
                        val srcFile = File(src.path)
                        val target = uniqueFile(destLocalDir, srcFile.name)
                        if (srcFile.absolutePath == destLocalDir.absolutePath) {
                            throw IllegalStateException("Cannot copy/move folder into itself")
                        }
                        val normalOk = if (destWritable && srcFile.exists() && srcFile.canRead()) {
                            runCatching {
                                if (move) {
                                    if (!srcFile.renameTo(target)) {
                                        srcFile.copyRecursively(target, overwrite = false)
                                        makeWritableRecursively(srcFile)
                                        if (!srcFile.deleteRecursively()) {
                                            throw IllegalStateException("Copied but failed to remove original ${src.name}")
                                        }
                                    }
                                } else {
                                    srcFile.copyRecursively(target, overwrite = false)
                                }
                                true
                            }.getOrDefault(false)
                        } else {
                            false
                        }
                        if (normalOk) {
                            processed++
                        } else {
                            var done = false
                            if (canUseShizuku) {
                                val shzOp = if (move) {
                                    ShizukuManager.rename(src.path, target.absolutePath)
                                } else {
                                    ShizukuManager.copy(src.path, target.absolutePath)
                                }
                                if (shzOp.isSuccess) {
                                    processed++
                                    done = true
                                }
                            }
                            if (!done) {
                                if (canUseRoot) {
                                    val rootOp = if (move) {
                                        RootShell.rename(src.path, target.absolutePath)
                                    } else {
                                        RootShell.copy(src.path, target.absolutePath)
                                    }
                                    rootOp.getOrThrow()
                                    processed++
                                } else {
                                    throw IllegalStateException("Permission denied transferring '${src.name}'")
                                }
                            }
                        }
                    }
                }
            }
            processed
        }
    }

    suspend fun changePermissions(
        entry: FileEntry,
        octalMode: String,
        recursive: Boolean,
        useRoot: Boolean = true,
        useShizuku: Boolean = true
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (entry.isFromArchive || entry.isSaf) {
                throw IllegalStateException("Cannot change POSIX permissions on archive/SAF items")
            }
            val clean = octalMode.trim().trimStart('0').padStart(3, '0')
            if (!clean.matches(Regex("[0-7]{3,4}"))) {
                throw IllegalArgumentException("Invalid octal mode: $octalMode")
            }
            val modeInt = clean.toInt(8)
            val directOk = runCatching {
                applyOsChmod(File(entry.path), modeInt, recursive)
                true
            }.getOrDefault(false)
            if (!directOk) {
                var done = false
                if (useShizuku && ShizukuManager.isReady()) {
                    done = ShizukuManager.chmod(entry.path, clean, recursive).isSuccess
                }
                if (!done) {
                    if (useRoot && RootShell.findSuBinary() != null) {
                        RootShell.chmod(entry.path, clean, recursive).getOrThrow()
                    } else {
                        throw IllegalStateException("Permission denied running chmod $clean on ${entry.name} (Shizuku or Root required)")
                    }
                }
            }
        }
    }

    private fun applyOsChmod(file: File, modeInt: Int, recursive: Boolean) {
        Os.chmod(file.absolutePath, modeInt)
        if (recursive && file.isDirectory) {
            file.listFiles()?.forEach { child -> applyOsChmod(child, modeInt, true) }
        }
    }

    suspend fun compressToZip(sources: List<FileEntry>, destZipPath: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val localFiles = sources.filter { !it.isFromArchive && !it.isSaf }.map { File(it.path) }
                if (localFiles.isEmpty()) throw IllegalStateException("Select local files to compress")
                val outFile = File(destZipPath)
                createZipFromLocalFiles(localFiles, outFile)
                outFile
            }
        }

    private fun createZipFromLocalFiles(sources: List<File>, destZip: File) {
        ZipOutputStream(BufferedOutputStream(FileOutputStream(destZip))).use { zos ->
            sources.forEach { file ->
                addToZip(zos, file, file.name)
            }
        }
    }

    private fun addToZip(zos: ZipOutputStream, file: File, entryName: String) {
        if (file.isDirectory) {
            val dirEntry = if (entryName.endsWith("/")) entryName else "$entryName/"
            zos.putNextEntry(ZipEntry(dirEntry))
            zos.closeEntry()
            file.listFiles()?.forEach { child ->
                addToZip(zos, child, "$dirEntry${child.name}")
            }
        } else {
            val buffer = ByteArray(8192)
            BufferedInputStream(FileInputStream(file)).use { bis ->
                zos.putNextEntry(ZipEntry(entryName))
                var len: Int
                while (bis.read(buffer).also { len = it } != -1) {
                    zos.write(buffer, 0, len)
                }
                zos.closeEntry()
            }
        }
    }

    suspend fun extractFullArchive(archivePath: String, destDir: File): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val canonicalDest = destDir.canonicalPath + File.separator
                var count = 0
                ZipFile(archivePath).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val e = entries.nextElement()
                        val outFile = File(destDir, e.name)
                        // Zip Slip path traversal guard
                        if (!outFile.canonicalPath.startsWith(canonicalDest)) {
                            throw SecurityException("Blocked unsafe zip entry: ${e.name}")
                        }
                        if (e.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            zip.getInputStream(e).use { input ->
                                FileOutputStream(outFile).use { output -> input.copyTo(output) }
                            }
                            count++
                        }
                    }
                }
                count
            }
        }

    private fun extractArchiveEntry(archivePath: String, entryPath: String, destDir: File) {
        val canonicalDest = destDir.canonicalPath + File.separator
        ZipFile(archivePath).use { zip ->
            val isDirPrefix = entryPath.endsWith("/")
            if (!isDirPrefix) {
                val e = zip.getEntry(entryPath) ?: return
                val outFile = uniqueFile(destDir, entryPath.substringAfterLast('/'))
                if (!outFile.canonicalPath.startsWith(canonicalDest)) {
                    throw SecurityException("Blocked unsafe zip entry: $entryPath")
                }
                zip.getInputStream(e).use { input ->
                    FileOutputStream(outFile).use { output -> input.copyTo(output) }
                }
            } else {
                val folderName = entryPath.trimEnd('/').substringAfterLast('/')
                val targetRoot = File(destDir, folderName)
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    if (!e.name.startsWith(entryPath)) continue
                    val rel = e.name.removePrefix(entryPath)
                    if (rel.isEmpty()) continue
                    val outFile = File(targetRoot, rel)
                    if (!outFile.canonicalPath.startsWith(canonicalDest)) {
                        throw SecurityException("Blocked unsafe zip entry: ${e.name}")
                    }
                    if (e.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        zip.getInputStream(e).use { input ->
                            FileOutputStream(outFile).use { output -> input.copyTo(output) }
                        }
                    }
                }
            }
        }
    }

    suspend fun copyExternalApkToDir(sourceApkPath: String, fileName: String, destDir: File): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val src = File(sourceApkPath)
                if (!destDir.exists()) destDir.mkdirs()
                val dst = uniqueFile(destDir, fileName)
                src.copyTo(dst, overwrite = false)
                dst
            }
        }

    suspend fun importUriToDir(uri: Uri, displayName: String, destDir: File): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!destDir.exists()) destDir.mkdirs()
                val dst = uniqueFile(destDir, displayName)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dst).use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Could not open selected file")
                dst
            }
        }

    suspend fun readText(
        entry: FileEntry,
        maxBytes: Int = 512 * 1024,
        useRoot: Boolean = true,
        useShizuku: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = when {
                entry.isFromArchive && entry.archivePath != null && entry.archiveEntryPath != null -> {
                    ZipFile(entry.archivePath).use { zip ->
                        val e = zip.getEntry(entry.archiveEntryPath)
                            ?: throw IllegalStateException("Archive entry missing")
                        zip.getInputStream(e).use { it.readBytesLimited(maxBytes) }
                    }
                }
                entry.isSaf && entry.safUriString != null -> {
                    context.contentResolver.openInputStream(Uri.parse(entry.safUriString))
                        ?.use { it.readBytesLimited(maxBytes) }
                        ?: throw IllegalStateException("Unable to read SAF document")
                }
                else -> {
                    val file = File(entry.path)
                    try {
                        FileInputStream(file).use { it.readBytesLimited(maxBytes) }
                    } catch (e: Exception) {
                        var shzBytes: ByteArray? = null
                        if (useShizuku && ShizukuManager.isReady()) {
                            shzBytes = ShizukuManager.readBytes(entry.path, maxBytes).getOrNull()
                        }
                        when {
                            shzBytes != null -> shzBytes
                            useRoot && RootShell.findSuBinary() != null -> {
                                RootShell.readBytes(entry.path, maxBytes).getOrThrow()
                            }
                            else -> {
                                throw SecurityException(
                                    "Permission denied (EACCES): ${entry.path}. Connect Shizuku / Shizuku-Next for broader file access, or grant Root (su) on a rooted device."
                                )
                            }
                        }
                    }
                }
            }
            String(bytes, Charsets.UTF_8)
        }
    }

    suspend fun writeText(
        path: String,
        safUriString: String?,
        content: String,
        useRoot: Boolean = true,
        useShizuku: Boolean = true
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = content.toByteArray(Charsets.UTF_8)
            if (safUriString != null) {
                context.contentResolver.openOutputStream(Uri.parse(safUriString), "wt")
                    ?.use { it.write(bytes) }
                    ?: throw IllegalStateException("Unable to write SAF document")
            } else {
                val file = File(path)
                try {
                    file.writeBytes(bytes)
                } catch (e: Exception) {
                    var written = false
                    if (useShizuku && ShizukuManager.isReady()) {
                        written = ShizukuManager.writeBytes(path, bytes).isSuccess
                    }
                    if (!written) {
                        if (useRoot && RootShell.findSuBinary() != null) {
                            val stage = File(context.cacheDir, "dualdex_stage_${System.currentTimeMillis()}.tmp")
                            try {
                                stage.writeBytes(bytes)
                                RootShell.writeBytes(path, stage, createBackup = true).getOrThrow()
                            } finally {
                                stage.delete()
                            }
                        } else {
                            throw SecurityException("Permission denied writing $path (Shizuku / Root / RW mount required)")
                        }
                    }
                }
            }
        }
    }

    suspend fun readHexPage(
        entry: FileEntry,
        offset: Long,
        length: Int,
        useRoot: Boolean = true,
        useShizuku: Boolean = true
    ): Result<Pair<Long, ByteArray>> = withContext(Dispatchers.IO) {
        runCatching {
            when {
                entry.isFromArchive && entry.archivePath != null && entry.archiveEntryPath != null -> {
                    ZipFile(entry.archivePath).use { zip ->
                        val e = zip.getEntry(entry.archiveEntryPath)
                            ?: throw IllegalStateException("Archive entry missing")
                        val all = zip.getInputStream(e).use { it.readBytesLimited(1024 * 1024) }
                        val start = offset.toInt().coerceIn(0, all.size)
                        val end = (start + length).coerceAtMost(all.size)
                        all.size.toLong() to all.copyOfRange(start, end)
                    }
                }
                else -> {
                    val file = File(entry.path)
                    try {
                        RandomAccessFile(file, "r").use { raf ->
                            val total = raf.length()
                            val safeOffset = offset.coerceIn(0L, total)
                            raf.seek(safeOffset)
                            val toRead = minOf(length.toLong(), total - safeOffset).toInt()
                            val buf = ByteArray(maxOf(0, toRead))
                            if (toRead > 0) raf.readFully(buf)
                            total to buf
                        }
                    } catch (e: Exception) {
                        var shzPage: Pair<Long, ByteArray>? = null
                        if (useShizuku && ShizukuManager.isReady()) {
                            shzPage = ShizukuManager.readPage(entry.path, offset, length).getOrNull()
                        }
                        when {
                            shzPage != null -> shzPage
                            useRoot && RootShell.findSuBinary() != null -> {
                                RootShell.readPage(entry.path, offset, length).getOrThrow()
                            }
                            else -> {
                                throw SecurityException(
                                    "Permission denied (EACCES): ${entry.path}. Connect Shizuku / Shizuku-Next or grant Root (su) to inspect protected files."
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    suspend fun applyHexPatches(
        path: String,
        patches: Map<Long, Byte>,
        useRoot: Boolean = true,
        useShizuku: Boolean = true
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(path)
            try {
                RandomAccessFile(file, "rw").use { raf ->
                    patches.forEach { (offset, value) ->
                        if (offset in 0 until raf.length()) {
                            raf.seek(offset)
                            raf.writeByte(value.toInt() and 0xFF)
                        }
                    }
                }
            } catch (e: Exception) {
                var patched = false
                if (useShizuku && ShizukuManager.isReady()) {
                    val base = ShizukuManager.readBytes(path, 8 * 1024 * 1024).getOrNull()
                    if (base != null) {
                        val copy = base.copyOf()
                        patches.forEach { (offset, value) ->
                            val idx = offset.toInt()
                            if (idx in copy.indices) copy[idx] = value
                        }
                        patched = ShizukuManager.writeBytes(path, copy).isSuccess
                    }
                }
                if (!patched) {
                    if (useRoot && RootShell.findSuBinary() != null) {
                        val allBytes = RootShell.readBytes(path, 8 * 1024 * 1024).getOrThrow().copyOf()
                        patches.forEach { (offset, value) ->
                            val idx = offset.toInt()
                            if (idx in allBytes.indices) allBytes[idx] = value
                        }
                        val stage = File(context.cacheDir, "dualdex_hex_${System.currentTimeMillis()}.tmp")
                        try {
                            stage.writeBytes(allBytes)
                            RootShell.writeBytes(path, stage, createBackup = true).getOrThrow()
                        } finally {
                            stage.delete()
                        }
                    } else {
                        throw SecurityException("Permission denied patching $path (Shizuku / Root / RW mount required)")
                    }
                }
            }
        }
    }

    suspend fun decodeImage(entry: FileEntry): Result<Triple<Bitmap, Int, Int>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val bytes = when {
                    entry.isFromArchive && entry.archivePath != null && entry.archiveEntryPath != null -> {
                        ZipFile(entry.archivePath).use { zip ->
                            val e = zip.getEntry(entry.archiveEntryPath)
                                ?: throw IllegalStateException("Image entry not found")
                            zip.getInputStream(e).use { it.readBytes() }
                        }
                    }
                    entry.isSaf && entry.safUriString != null -> {
                        context.contentResolver.openInputStream(Uri.parse(entry.safUriString))
                            ?.use { it.readBytes() }
                            ?: throw IllegalStateException("Cannot open image URI")
                    }
                    else -> File(entry.path).readBytes()
                }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val fullW = bounds.outWidth
                val fullH = bounds.outHeight
                var sample = 1
                while (fullW / sample > 1600 || fullH / sample > 1600) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    ?: throw IllegalStateException("Unsupported image format")
                Triple(bmp, fullW, fullH)
            }
        }

    suspend fun computeProperties(entry: FileEntry): FilePropertiesData =
        withContext(Dispatchers.IO) {
            var fileCount = 0
            var folderCount = 0
            var totalBytes = entry.sizeBytes
            if (!entry.isFromArchive && !entry.isSaf && entry.isDirectory) {
                totalBytes = 0L
                val root = File(entry.path)
                root.walkTopDown().maxDepth(6).forEach { f ->
                    if (f == root) return@forEach
                    if (f.isDirectory) folderCount++
                    else {
                        fileCount++
                        totalBytes += f.length()
                    }
                }
            }
            FilePropertiesData(
                entry = entry,
                isComputingChecksums = !entry.isDirectory,
                childFileCount = fileCount,
                childFolderCount = folderCount,
                totalFolderBytes = totalBytes
            )
        }

    suspend fun search(
        rootLocation: VfsLocation,
        query: String,
        searchContent: Boolean,
        useRegex: Boolean,
        caseSensitive: Boolean,
        includeArchives: Boolean
    ): Result<List<SearchResultItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@runCatching emptyList()
            val regex = if (useRegex) {
                val opts: Set<RegexOption> = if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
                Regex(trimmed, opts)
            } else {
                null
            }
            val needle = if (caseSensitive) trimmed else trimmed.lowercase()
            val matcher: (String) -> Boolean = { text ->
                if (regex != null) {
                    regex.containsMatchIn(text)
                } else {
                    (if (caseSensitive) text else text.lowercase()).contains(needle)
                }
            }

            val results = mutableListOf<SearchResultItem>()
            val maxResults = 150

            if (rootLocation is VfsLocation.Local) {
                val root = File(rootLocation.path)
                root.walkTopDown().maxDepth(8).forEach { f ->
                    if (results.size >= maxResults) return@forEach
                    if (f == root) return@forEach
                    if (matcher(f.name)) {
                        results.add(
                            SearchResultItem(
                                name = f.name,
                                path = f.absolutePath,
                                parentPath = f.parent ?: root.absolutePath,
                                isDirectory = f.isDirectory,
                                sizeBytes = if (f.isDirectory) 0L else f.length()
                            )
                        )
                    } else if (searchContent && f.isFile && f.length() < 256 * 1024 && isLikelyText(f.name)) {
                        runCatching {
                            f.useLines { seq ->
                                seq.forEachIndexed { idx, line ->
                                    if (results.size < maxResults && matcher(line)) {
                                        results.add(
                                            SearchResultItem(
                                                name = f.name,
                                                path = f.absolutePath,
                                                parentPath = f.parent ?: root.absolutePath,
                                                isDirectory = false,
                                                sizeBytes = f.length(),
                                                matchLine = idx + 1,
                                                matchPreview = line.trim().take(110)
                                            )
                                        )
                                        return@useLines
                                    }
                                }
                            }
                        }
                    }

                    if (includeArchives && f.isFile && isArchive(f.name) && f.length() < 30 * 1024 * 1024) {
                        runCatching {
                            ZipFile(f).use { zip ->
                                val entries = zip.entries()
                                while (entries.hasMoreElements() && results.size < maxResults) {
                                    val e = entries.nextElement()
                                    val base = e.name.trimEnd('/').substringAfterLast('/')
                                    if (matcher(base)) {
                                        results.add(
                                            SearchResultItem(
                                                name = base,
                                                path = e.name,
                                                parentPath = f.absolutePath,
                                                isDirectory = e.isDirectory,
                                                sizeBytes = maxOf(0L, e.size),
                                                isInsideArchive = true,
                                                archivePath = f.absolutePath,
                                                archiveEntryPath = e.name
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (rootLocation is VfsLocation.Archive) {
                ZipFile(rootLocation.archivePath).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements() && results.size < maxResults) {
                        val e = entries.nextElement()
                        val base = e.name.trimEnd('/').substringAfterLast('/')
                        if (matcher(base)) {
                            results.add(
                                SearchResultItem(
                                    name = base,
                                    path = e.name,
                                    parentPath = rootLocation.archivePath,
                                    isDirectory = e.isDirectory,
                                    sizeBytes = maxOf(0L, e.size),
                                    isInsideArchive = true,
                                    archivePath = rootLocation.archivePath,
                                    archiveEntryPath = e.name
                                )
                            )
                        }
                    }
                }
            }
            results
        }
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_$i$ext")
            i++
        }
        return candidate
    }

    private fun java.io.InputStream.readBytesLimited(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (total < limit) {
            val r = read(buf, 0, minOf(buf.size, limit - total))
            if (r == -1) break
            out.write(buf, 0, r)
            total += r
        }
        return out.toByteArray()
    }

    data class PosixInfo(val permString: String, val octal: String, val ownerGroup: String)

    private fun readPosixInfo(f: File): PosixInfo {
        return runCatching {
            val st = Os.lstat(f.absolutePath)
            val mode = st.st_mode and 0xFFF
            val octal = "0" + (mode and 0x1FF).toString(8).padStart(3, '0')
            val perm = RootShell.modeIntToPermString(f.isDirectory, mode)
            PosixInfo(perm, octal, "${st.st_uid}:${st.st_gid}")
        }.getOrElse {
            val d = if (f.isDirectory) "d" else "-"
            val r = if (f.canRead()) "r" else "-"
            val w = if (f.canWrite()) "w" else "-"
            val x = if (f.canExecute()) "x" else "-"
            val perm = "$d$r$w$x------"
            val octal = RootShell.permStringToOctal(perm)
            PosixInfo(perm, octal, "")
        }
    }

    companion object {
        fun classifyFile(name: String): FileCategory {
            val lower = name.lowercase()
            val ext = lower.substringAfterLast('.', "")
            if (lower == "build.prop" || lower == "default.prop" || lower == "hosts" ||
                lower.startsWith("fstab") || lower.startsWith("ueventd") || lower == "makefile"
            ) return FileCategory.CODE
            if (lower == "mps_code.dat" || lower == "omcnw_code.dat" || lower == "omcnw_code2.dat" ||
                lower == "mps_code.c" || lower == "sales_code.dat" || lower == "cscversion.txt"
            ) return FileCategory.TEXT
            return when (ext) {
                "apk", "apks", "xapk", "aab" -> FileCategory.APK
                "zip", "jar", "tar", "gz", "7z", "rar", "aar" -> FileCategory.ARCHIVE
                "dex", "odex", "vdex", "arsc" -> FileCategory.DEX
                "kt", "kts", "java", "smali", "xml", "json", "sh", "py", "js", "ts",
                "c", "cpp", "h", "gradle", "pro", "prop", "properties", "ini", "toml",
                "yaml", "yml", "sql", "env", "gitignore", "te", "cil" -> FileCategory.CODE
                "txt", "md", "log", "csv", "cfg", "conf", "rc", "bak" -> FileCategory.TEXT
                "png", "jpg", "jpeg", "webp", "gif", "bmp" -> FileCategory.IMAGE
                "mp3", "wav", "ogg", "m4a", "flac" -> FileCategory.AUDIO
                "mp4", "mkv", "webm", "mov" -> FileCategory.VIDEO
                "so", "bin", "elf", "dat", "db", "sqlite" -> FileCategory.BINARY
                else -> FileCategory.OTHER
            }
        }

        fun isArchive(name: String): Boolean {
            val ext = name.substringAfterLast('.', "").lowercase()
            return ext in setOf("zip", "jar", "apk", "aar")
        }

        fun isLikelyText(name: String): Boolean {
            val cat = classifyFile(name)
            return cat == FileCategory.CODE || cat == FileCategory.TEXT || !name.contains('.')
        }

        fun guessMimeType(name: String): String {
            val ext = name.substringAfterLast('.', "").lowercase()
            return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }

        fun formatPermissions(f: File): String {
            val d = if (f.isDirectory) "d" else "-"
            val r = if (f.canRead()) "r" else "-"
            val w = if (f.canWrite()) "w" else "-"
            val x = if (f.canExecute()) "x" else "-"
            return "$d$r$w$x------"
        }

        fun formatSize(bytes: Long): String {
            if (bytes < 1024) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
            val mb = kb / 1024.0
            if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
            val gb = mb / 1024.0
            return String.format(Locale.US, "%.2f GB", gb)
        }

        fun formatDate(millis: Long): String {
            if (millis <= 0L) return "—"
            val fmt = SimpleDateFormat("yy-MM-dd HH:mm", Locale.US)
            return fmt.format(Date(millis))
        }
    }
}
