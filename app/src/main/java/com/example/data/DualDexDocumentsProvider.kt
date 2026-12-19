package com.example.data

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.webkit.MimeTypeMap
import com.example.R
import java.io.File
import java.io.FileNotFoundException

/**
 * Exposes DualDex's workspace (`DualDex/apks`, `DualDex/keys`, `DualDex/.recycle`) and
 * Internal Storage (when All Files Access is granted) to the Android system file picker,
 * Termux, and other apps through the official `DocumentsProvider` API.
 */
class DualDexDocumentsProvider : DocumentsProvider() {

    private val defaultRootProjection = arrayOf(
        Root.COLUMN_ROOT_ID,
        Root.COLUMN_MIME_TYPES,
        Root.COLUMN_FLAGS,
        Root.COLUMN_ICON,
        Root.COLUMN_TITLE,
        Root.COLUMN_SUMMARY,
        Root.COLUMN_DOCUMENT_ID,
        Root.COLUMN_AVAILABLE_BYTES
    )

    private val defaultDocumentProjection = arrayOf(
        Document.COLUMN_DOCUMENT_ID,
        Document.COLUMN_MIME_TYPE,
        Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_LAST_MODIFIED,
        Document.COLUMN_FLAGS,
        Document.COLUMN_SIZE
    )

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val ctx = context ?: return MatrixCursor(projection ?: defaultRootProjection)
        val result = MatrixCursor(projection ?: defaultRootProjection)

        val dualDexDir = DualDexDirs.ensureStructure(ctx)
        result.newRow().apply {
            add(Root.COLUMN_ROOT_ID, ROOT_DUALDEX)
            add(Root.COLUMN_DOCUMENT_ID, dualDexDir.absolutePath)
            add(Root.COLUMN_TITLE, "DualDex")
            add(Root.COLUMN_SUMMARY, "apks · keys · .recycle")
            add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE or Root.FLAG_LOCAL_ONLY)
            add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
            add(Root.COLUMN_MIME_TYPES, "*/*")
            add(Root.COLUMN_AVAILABLE_BYTES, runCatching { dualDexDir.usableSpace }.getOrDefault(0L))
        }

        if (StorageAccessHelper.hasAllFilesAccess()) {
            val storage = Environment.getExternalStorageDirectory()
            if (storage != null && storage.canRead()) {
                result.newRow().apply {
                    add(Root.COLUMN_ROOT_ID, ROOT_STORAGE)
                    add(Root.COLUMN_DOCUMENT_ID, storage.absolutePath)
                    add(Root.COLUMN_TITLE, "DualDex Storage")
                    add(Root.COLUMN_SUMMARY, storage.absolutePath)
                    add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE or Root.FLAG_LOCAL_ONLY)
                    add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
                    add(Root.COLUMN_MIME_TYPES, "*/*")
                    add(Root.COLUMN_AVAILABLE_BYTES, runCatching { storage.usableSpace }.getOrDefault(0L))
                }
            }
        }
        return result
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val result = MatrixCursor(projection ?: defaultDocumentProjection)
        val file = resolveSafeFile(documentId)
        includeFile(result, file)
        return result
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val result = MatrixCursor(projection ?: defaultDocumentProjection)
        val parent = resolveSafeFile(parentDocumentId)
        val children = parent.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
            ?: return result
        children.forEach { includeFile(result, it) }
        return result
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?
    ): ParcelFileDescriptor {
        val file = resolveSafeFile(documentId)
        val accessMode = ParcelFileDescriptor.parseMode(mode)
        return ParcelFileDescriptor.open(file, accessMode)
    }

    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
        val parent = resolveSafeFile(parentDocumentId)
        val safeName = displayName.replace("/", "_").replace("\\", "_")
        val target = File(parent, safeName)
        if (mimeType == Document.MIME_TYPE_DIR) {
            if (!target.mkdirs() && !target.isDirectory) {
                throw FileNotFoundException("Failed to create folder: $safeName")
            }
        } else {
            if (!target.createNewFile() && !target.exists()) {
                throw FileNotFoundException("Failed to create file: $safeName")
            }
        }
        return target.absolutePath
    }

    override fun deleteDocument(documentId: String) {
        val file = resolveSafeFile(documentId)
        if (!file.deleteRecursively()) {
            throw FileNotFoundException("Failed to delete: ${file.name}")
        }
    }

    override fun renameDocument(documentId: String, displayName: String): String {
        val file = resolveSafeFile(documentId)
        val safeName = displayName.replace("/", "_").replace("\\", "_")
        val target = File(file.parentFile, safeName)
        if (!file.renameTo(target)) {
            throw FileNotFoundException("Failed to rename: ${file.name}")
        }
        return target.absolutePath
    }

    private fun includeFile(cursor: MatrixCursor, file: File) {
        var flags = 0
        if (file.isDirectory) {
            if (file.canWrite()) flags = flags or Document.FLAG_DIR_SUPPORTS_CREATE
        } else if (file.canWrite()) {
            flags = flags or Document.FLAG_SUPPORTS_WRITE
        }
        if (file.canWrite()) {
            flags = flags or Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME
        }
        val mime = if (file.isDirectory) {
            Document.MIME_TYPE_DIR
        } else {
            val ext = file.extension.lowercase()
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
        cursor.newRow().apply {
            add(Document.COLUMN_DOCUMENT_ID, file.absolutePath)
            add(Document.COLUMN_DISPLAY_NAME, file.name.ifBlank { file.absolutePath })
            add(Document.COLUMN_SIZE, if (file.isDirectory) 0L else file.length())
            add(Document.COLUMN_MIME_TYPE, mime)
            add(Document.COLUMN_LAST_MODIFIED, file.lastModified())
            add(Document.COLUMN_FLAGS, flags)
        }
    }

    private fun resolveSafeFile(documentId: String): File {
        val ctx = context ?: throw FileNotFoundException("No provider context")
        val f = File(documentId).canonicalFile
        val allowedRoots = buildList {
            add(DualDexDirs.ensureStructure(ctx).canonicalFile)
            Environment.getExternalStorageDirectory()?.canonicalFile?.let { add(it) }
            add(ctx.filesDir.canonicalFile)
        }
        val allowed = allowedRoots.any { root ->
            f.path == root.path || f.path.startsWith(root.path + File.separator)
        }
        if (!allowed || !f.exists()) {
            throw FileNotFoundException("Document not accessible: $documentId")
        }
        return f
    }

    companion object {
        private const val ROOT_DUALDEX = "dualdex_workspace"
        private const val ROOT_STORAGE = "dualdex_storage"
    }
}
