package com.example.model

import android.graphics.Bitmap
import android.net.Uri
import java.io.File

enum class PaneSide { LEFT, RIGHT }

enum class SplitMode { DUAL, FOCUS_LEFT, FOCUS_RIGHT }

enum class SortField { NAME, SIZE, DATE, TYPE }

enum class FileCategory {
    FOLDER,
    PARENT,
    APK,
    ARCHIVE,
    CODE,
    TEXT,
    IMAGE,
    AUDIO,
    VIDEO,
    DEX,
    BINARY,
    OTHER
}

sealed class VfsLocation {
    data class Local(val path: String) : VfsLocation()
    data class Archive(val archivePath: String, val innerPath: String = "") : VfsLocation()
    data class Saf(
        val treeUriString: String,
        val currentDocUriString: String,
        val displayPath: String,
        val rootLabel: String
    ) : VfsLocation()

    fun displayTitle(): String = when (this) {
        is Local -> path
        is Archive -> {
            val name = File(archivePath).name
            if (innerPath.isEmpty()) "zip://$name/" else "zip://$name/$innerPath"
        }
        is Saf -> displayPath
    }

    fun shortLabel(): String = when (this) {
        is Local -> {
            if (path == "/") "/" else File(path).name.ifEmpty { path }
        }
        is Archive -> {
            val name = File(archivePath).name
            if (innerPath.isEmpty()) name else innerPath.trimEnd('/').substringAfterLast('/')
        }
        is Saf -> displayPath.trimEnd('/').substringAfterLast('/').ifEmpty { rootLabel }
    }
}

data class FileEntry(
    val id: String,
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val category: FileCategory,
    val permissions: String = "",
    val octalMode: String = "",
    val ownerGroup: String = "",
    val itemCount: Int? = null,
    val isFromArchive: Boolean = false,
    val archivePath: String? = null,
    val archiveEntryPath: String? = null,
    val isSaf: Boolean = false,
    val safUriString: String? = null,
    val isParentLink: Boolean = false,
    val mimeType: String = "application/octet-stream",
    val isHidden: Boolean = false,
    val isReadable: Boolean = true,
    val isWritable: Boolean = true,
    val usedRoot: Boolean = false
)

data class PaneState(
    val side: PaneSide,
    val location: VfsLocation,
    val entries: List<FileEntry> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val lastSwipedId: String? = null,
    val sortField: SortField = SortField.NAME,
    val sortAscending: Boolean = true,
    val showHidden: Boolean = true,
    val filterQuery: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val historyBack: List<VfsLocation> = emptyList()
) {
    val isSelectionMode: Boolean get() = selectedIds.isNotEmpty()
    val selectedEntries: List<FileEntry>
        get() = entries.filter { !it.isParentLink && it.id in selectedIds }
}

data class StorageMount(
    val id: String,
    val label: String,
    val subtitle: String,
    val location: VfsLocation,
    val totalBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val isSafMount: Boolean = false
)

data class BookmarkItem(
    val label: String,
    val path: String,
    val addedAt: Long = System.currentTimeMillis()
)

data class RecentFileItem(
    val name: String,
    val path: String,
    val category: FileCategory,
    val openedAt: Long = System.currentTimeMillis()
)

data class EditorDocument(
    val title: String,
    val sourcePath: String,
    val isArchiveEntry: Boolean = false,
    val archivePath: String? = null,
    val archiveEntryPath: String? = null,
    val safUriString: String? = null,
    val isReadOnly: Boolean = false,
    val content: String = "",
    val originalContent: String = "",
    val language: CodeLanguage = CodeLanguage.PLAIN,
    val encoding: String = "UTF-8",
    val undoStack: List<String> = emptyList(),
    val redoStack: List<String> = emptyList(),
    val wordWrap: Boolean = false,
    val showLineNumbers: Boolean = true,
    val fontSizeSp: Float = 13f,
    val requiresRootSave: Boolean = false,
    val lastSavedAt: Long? = null
) {
    val isDirty: Boolean get() = content != originalContent && !isReadOnly
}

enum class CodeLanguage(val label: String) {
    PLAIN("TEXT"),
    JSON("JSON"),
    XML("XML"),
    KOTLIN("KT"),
    JAVA("JAVA"),
    SMALI("SMALI"),
    SHELL("SH"),
    PYTHON("PY"),
    MARKDOWN("MD"),
    PROPERTIES("PROP")
}

data class HexDocument(
    val title: String,
    val sourcePath: String,
    val totalSize: Long,
    val pageOffset: Long = 0L,
    val pageSize: Int = 512,
    val bytes: ByteArray = ByteArray(0),
    val modifiedOffsets: Map<Long, Byte> = emptyMap(),
    val isReadOnly: Boolean = false,
    val isArchiveEntry: Boolean = false,
    val archivePath: String? = null,
    val archiveEntryPath: String? = null,
    val selectedGlobalOffset: Long? = null,
    val searchHighlightOffsets: Set<Long> = emptySet(),
    val undoEdits: List<Map<Long, Byte>> = emptyList()
) {
    val isDirty: Boolean get() = modifiedOffsets.isNotEmpty() && !isReadOnly
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HexDocument) return false
        return sourcePath == other.sourcePath &&
            pageOffset == other.pageOffset &&
            totalSize == other.totalSize &&
            bytes.contentEquals(other.bytes) &&
            modifiedOffsets == other.modifiedOffsets &&
            selectedGlobalOffset == other.selectedGlobalOffset &&
            searchHighlightOffsets == other.searchHighlightOffsets &&
            undoEdits == other.undoEdits
    }

    override fun hashCode(): Int {
        var result = sourcePath.hashCode()
        result = 31 * result + pageOffset.hashCode()
        result = 31 * result + totalSize.hashCode()
        result = 31 * result + bytes.contentHashCode()
        result = 31 * result + modifiedOffsets.hashCode()
        return result
    }
}

data class ApkEntryStats(
    val dexCount: Int = 0,
    val resCount: Int = 0,
    val libCount: Int = 0,
    val assetCount: Int = 0,
    val metaInfCount: Int = 0,
    val otherCount: Int = 0,
    val totalEntries: Int = 0,
    val uncompressedSize: Long = 0L,
    val nativeAbis: List<String> = emptyList(),
    val dexSummary: List<DexFileInfo> = emptyList()
)

data class DexFileInfo(
    val name: String,
    val version: String,
    val sizeBytes: Long,
    val fileSizeHeader: Long,
    val checksumHex: String,
    val stringIdsSize: Int,
    val typeIdsSize: Int,
    val methodIdsSize: Int,
    val classDefsSize: Int
)

data class DexEntrySummary(
    val name: String,
    val sizeBytes: Long
)

data class DexSliceData(
    val name: String,
    val bytes: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DexSliceData) return false
        return name == other.name && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int = 31 * name.hashCode() + bytes.contentHashCode()
}

data class ApkDetails(
    val appLabel: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val apkPath: String,
    val apkSize: Long,
    val icon: Bitmap? = null,
    val permissions: List<String> = emptyList(),
    val signaturesSha256: List<String> = emptyList(),
    val entryStats: ApkEntryStats = ApkEntryStats(),
    val manifestPreviewStrings: List<String> = emptyList(),
    val isInstalledApp: Boolean = false
)

data class InstalledAppSummary(
    val label: String,
    val packageName: String,
    val versionName: String,
    val apkPath: String,
    val apkSize: Long,
    val icon: Bitmap? = null,
    val isSystem: Boolean = false
)

data class ChecksumReport(
    val crc32: String,
    val md5: String,
    val sha1: String,
    val sha256: String
)

data class FilePropertiesData(
    val entry: FileEntry,
    val checksums: ChecksumReport? = null,
    val isComputingChecksums: Boolean = false,
    val childFileCount: Int = 0,
    val childFolderCount: Int = 0,
    val totalFolderBytes: Long = 0L
)

data class SearchResultItem(
    val name: String,
    val path: String,
    val parentPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val matchLine: Int? = null,
    val matchPreview: String? = null,
    val isInsideArchive: Boolean = false,
    val archivePath: String? = null,
    val archiveEntryPath: String? = null,
    val matchKind: String? = null
)

enum class DiffType { SAME, ADDED, REMOVED }

data class DiffLine(
    val type: DiffType,
    val leftLineNum: Int?,
    val rightLineNum: Int?,
    val text: String
)

data class DiffReport(
    val leftTitle: String,
    val rightTitle: String,
    val leftPath: String,
    val rightPath: String,
    val lines: List<DiffLine>,
    val addedCount: Int,
    val removedCount: Int,
    val unchangedCount: Int
)

data class FolderDiffItem(
    val relativePath: String,
    val status: String, // "ONLY_LEFT", "ONLY_RIGHT", "DIFFERENT", "SAME"
    val leftSize: Long?,
    val rightSize: Long?
)

data class FolderDiffReport(
    val leftTitle: String,
    val rightTitle: String,
    val items: List<FolderDiffItem>
)

sealed class ActiveOverlay {
    data object None : ActiveOverlay()
    data class Editor(val doc: EditorDocument) : ActiveOverlay()
    data class Hex(val doc: HexDocument) : ActiveOverlay()
    data class Apk(val details: ApkDetails) : ActiveOverlay()
    data class Search(val rootLocation: VfsLocation) : ActiveOverlay()
    data class Diff(val report: DiffReport) : ActiveOverlay()
    data class FolderDiff(val report: FolderDiffReport) : ActiveOverlay()
    data class ImagePreview(
        val title: String,
        val path: String,
        val bitmap: Bitmap,
        val sizeBytes: Long,
        val width: Int,
        val height: Int
    ) : ActiveOverlay()
    data class InstalledApps(val apps: List<InstalledAppSummary>) : ActiveOverlay()
    data class DexTools(
        val sourcePath: String,
        val fileName: String,
        val bytes: ByteArray,
        val multiDexEntries: List<DexSliceData> = emptyList(),
        val availableApkDexNames: List<String> = emptyList(),
        val apkPath: String? = null
    ) : ActiveOverlay()
    data class ArscEditor(val sourcePath: String, val fileName: String, val bytes: ByteArray) : ActiveOverlay()
    data class AxmlEditor(val sourcePath: String, val fileName: String, val bytes: ByteArray) : ActiveOverlay()
    data class SmaliStudio(val title: String, val initialSmali: String, val sourcePath: String? = null) : ActiveOverlay()
    data object RemoteStorage : ActiveOverlay()
    data object KeystoreManager : ActiveOverlay()
    data object SamsungCsc : ActiveOverlay()
    data object Termux : ActiveOverlay()
    data object AiAssistant : ActiveOverlay()
    data object DeviceInfo : ActiveOverlay()
    data object LogObserver : ActiveOverlay()
    data object RecycleBin : ActiveOverlay()
    data object SecretCodes : ActiveOverlay()
}
