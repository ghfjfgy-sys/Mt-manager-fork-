package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiAssistant
import com.example.data.AiChatMessage
import com.example.data.AiProposedAction
import com.example.data.ApkInspector
import com.example.data.ApkToolkit
import com.example.data.ChecksumUtil
import com.example.data.DiffEngine
import com.example.data.DualDexDirs
import com.example.data.FileRepository
import com.example.data.KeystoreManager
import com.example.data.PreferencesStore
import com.example.data.RootShell
import com.example.data.SavedSafMount
import com.example.data.ShellBackend
import com.example.data.ShizukuManager
import com.example.data.ShizukuStatus
import com.example.data.SyntaxHighlighter
import com.example.data.TermuxHelper
import com.example.model.ActiveOverlay
import com.example.model.CodeLanguage
import com.example.model.BookmarkItem
import com.example.model.EditorDocument
import com.example.model.FileCategory
import com.example.model.FileEntry
import com.example.model.FilePropertiesData
import com.example.model.FolderDiffItem
import com.example.model.FolderDiffReport
import com.example.model.HexDocument
import com.example.model.InstalledAppSummary
import com.example.model.PaneSide
import com.example.model.PaneState
import com.example.model.RecentFileItem
import com.example.model.SearchResultItem
import com.example.model.SortField
import com.example.model.SplitMode
import com.example.model.StorageMount
import com.example.model.VfsLocation
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

sealed class ActiveDialog {
    data object None : ActiveDialog()
    data object CreateItem : ActiveDialog()
    data class Rename(val entry: FileEntry) : ActiveDialog()
    data class DeleteConfirm(val entries: List<FileEntry>) : ActiveDialog()
    data class CompressZip(val entries: List<FileEntry>) : ActiveDialog()
    data class FileActions(val entry: FileEntry) : ActiveDialog()
    data class BatchActions(val entries: List<FileEntry>) : ActiveDialog()
    data class ApkChoice(val entry: FileEntry) : ActiveDialog()
    data class ApkSign(val apkPath: String, val apkName: String, val keystores: List<File>) : ActiveDialog()
    data class Properties(val data: FilePropertiesData) : ActiveDialog()
    data class Permissions(
        val entry: FileEntry,
        val mountPoint: String?,
        val mountIsRw: Boolean
    ) : ActiveDialog()
    data class GoToPath(val currentPath: String) : ActiveDialog()
    data object SortOptions : ActiveDialog()
    data object ToolsMenu : ActiveDialog()
}

data class DualDexUiState(
    val leftPane: PaneState,
    val rightPane: PaneState,
    val activePane: PaneSide = PaneSide.LEFT,
    val splitMode: SplitMode = SplitMode.DUAL,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val mounts: List<StorageMount> = emptyList(),
    val bookmarks: List<BookmarkItem> = emptyList(),
    val recentFiles: List<RecentFileItem> = emptyList(),
    val safMounts: List<SavedSafMount> = emptyList(),
    val activeOverlay: ActiveOverlay = ActiveOverlay.None,
    val activeDialog: ActiveDialog = ActiveDialog.None,
    val searchResults: List<SearchResultItem> = emptyList(),
    val isSearching: Boolean = false,
    val isBusy: Boolean = false,
    val busyMessage: String? = null,
    val pendingCompareEntry: FileEntry? = null,
    val rootAvailable: Boolean = false,
    val rootModeEnabled: Boolean = true,
    val shizukuStatus: ShizukuStatus = ShizukuStatus.NOT_RUNNING,
    val shizukuUid: Int? = null,
    val shizukuModeEnabled: Boolean = true,
    val activeMountPoint: String? = null,
    val activeMountIsRw: Boolean = true,
    val aiMessages: List<AiChatMessage> = emptyList(),
    val aiStreamingText: String? = null,
    val aiIsBusy: Boolean = false,
    val aiContextLabel: String? = null,
    val aiContextBody: String? = null
) {
    val focusedPane: PaneState get() = if (activePane == PaneSide.LEFT) leftPane else rightPane
    val oppositePane: PaneState get() = if (activePane == PaneSide.LEFT) rightPane else leftPane
}

class DualDexViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = FileRepository(application)
    private val prefs = PreferencesStore(application)

    private val initialStoragePath: String = android.os.Environment.getExternalStorageDirectory()?.absolutePath
        ?.takeIf { it.isNotBlank() } ?: "/storage/emulated/0"

    private val _uiState = MutableStateFlow(
        DualDexUiState(
            leftPane = PaneState(
                side = PaneSide.LEFT,
                location = VfsLocation.Local(initialStoragePath),
                sortField = prefs.loadSortField(),
                showHidden = prefs.loadShowHidden()
            ),
            rightPane = PaneState(
                side = PaneSide.RIGHT,
                location = VfsLocation.Local(initialStoragePath),
                sortField = prefs.loadSortField(),
                showHidden = prefs.loadShowHidden()
            ),
            themeMode = prefs.loadThemeMode(),
            bookmarks = prefs.loadBookmarks(),
            recentFiles = prefs.loadRecentFiles(),
            safMounts = prefs.loadSafMounts(),
            rootModeEnabled = prefs.loadRootMode(),
            shizukuModeEnabled = prefs.loadShizukuMode()
        )
    )
    val uiState: StateFlow<DualDexUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    init {
        ShizukuManager.registerListeners()
        viewModelScope.launch {
            ShizukuManager.status.collect { st ->
                val prev = _uiState.value.shizukuStatus
                _uiState.update { it.copy(shizukuStatus = st) }
                if (prev != st && (st == ShizukuStatus.CONNECTED_SHELL || st == ShizukuStatus.CONNECTED_ROOT)) {
                    val label = if (st == ShizukuStatus.CONNECTED_ROOT) "Root (uid=0)" else "ADB Shell (uid=2000)"
                    toast("Shizuku connected: $label")
                    refreshBoth()
                }
            }
        }
        viewModelScope.launch {
            ShizukuManager.uid.collect { uid ->
                _uiState.update { it.copy(shizukuUid = uid) }
            }
        }
        viewModelScope.launch {
            repo.ensureStarterWorkspace()
            DualDexDirs.ensureStructure(getApplication())
            val purged = DualDexDirs.purgeExpiredRecycle(getApplication())
            if (purged > 0) {
                toast("Auto-cleaned $purged expired item(s) from .recycle")
            }
            val hasRoot = RootShell.checkRootAccess()
            val savedSaf = prefs.loadSafMounts()
            val mounts = repo.getStorageMounts(savedSaf)
            val savedBookmarks = prefs.loadBookmarks().ifEmpty {
                listOf(
                    BookmarkItem("Internal Storage", initialStoragePath),
                    BookmarkItem("Download", File(initialStoragePath, "Download").absolutePath)
                ).also { prefs.saveBookmarks(it) }
            }
            _uiState.update {
                it.copy(
                    mounts = mounts,
                    bookmarks = savedBookmarks,
                    rootAvailable = hasRoot
                )
            }
            refreshPane(PaneSide.LEFT)
            refreshPane(PaneSide.RIGHT)
            updateActiveMountInfo()
        }
    }

    private fun toast(msg: String) {
        _messages.tryEmit(msg)
    }

    fun setActivePane(side: PaneSide) {
        _uiState.update { it.copy(activePane = side) }
        updateActiveMountInfo()
    }

    private fun updateActiveMountInfo() {
        val loc = _uiState.value.focusedPane.location
        if (loc is VfsLocation.Local) {
            viewModelScope.launch {
                val info = RootShell.getMountInfo(loc.path)
                _uiState.update {
                    it.copy(
                        activeMountPoint = info?.mountPoint,
                        activeMountIsRw = info?.isReadWrite ?: true
                    )
                }
            }
        } else {
            _uiState.update { it.copy(activeMountPoint = null, activeMountIsRw = false) }
        }
    }

    fun toggleRootMode() {
        val next = !_uiState.value.rootModeEnabled
        prefs.saveRootMode(next)
        _uiState.update { it.copy(rootModeEnabled = next) }
        viewModelScope.launch {
            if (next) {
                val ok = RootShell.checkRootAccess()
                _uiState.update { it.copy(rootAvailable = ok) }
                toast(if (ok) "Root (su) access enabled" else "Root mode ON — no su binary detected on device")
            } else {
                toast("Root mode disabled")
            }
            refreshBoth()
        }
    }

    fun toggleShizukuMode() {
        val next = !_uiState.value.shizukuModeEnabled
        prefs.saveShizukuMode(next)
        _uiState.update { it.copy(shizukuModeEnabled = next) }
        if (next) {
            ShizukuManager.refreshStatus(autoBind = true)
            toast("Shizuku mode enabled")
        } else {
            toast("Shizuku mode disabled")
        }
        refreshBoth()
    }

    fun onShizukuAction() {
        val st = _uiState.value.shizukuStatus
        when (st) {
            ShizukuStatus.NOT_RUNNING -> {
                ShizukuManager.refreshStatus(autoBind = true)
                if (_uiState.value.shizukuStatus == ShizukuStatus.NOT_RUNNING) {
                    val launched = ShizukuManager.launchShizukuApp(getApplication())
                    if (!launched) {
                        toast("Start Shizuku or Shizuku-Next first (Wireless Debugging or Root)")
                    }
                }
            }
            ShizukuStatus.PERMISSION_REQUIRED -> {
                ShizukuManager.requestPermission()
            }
            ShizukuStatus.ERROR -> {
                ShizukuManager.refreshStatus(autoBind = true)
                if (_uiState.value.shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
                    ShizukuManager.requestPermission()
                }
            }
            ShizukuStatus.CONNECTED_SHELL, ShizukuStatus.CONNECTED_ROOT -> {
                toggleShizukuMode()
            }
            ShizukuStatus.CONNECTING -> {
                toast("Connecting to Shizuku...")
            }
        }
    }

    fun toggleActivePartitionRw() {
        val loc = _uiState.value.focusedPane.location
        if (loc !is VfsLocation.Local) {
            toast("Switch to a local partition to remount RW/RO")
            return
        }
        val targetRw = !_uiState.value.activeMountIsRw
        remountPartition(loc.path, targetRw)
    }

    fun remountPartition(path: String, readWrite: Boolean) {
        viewModelScope.launch {
            setBusy(true, "Remounting ${if (readWrite) "RW" else "RO"}...")
            val mode = if (readWrite) "rw" else "ro"
            if (_uiState.value.shizukuModeEnabled && ShizukuManager.isRunningAsRoot() && RootShell.findSuBinary() == null) {
                val info = RootShell.getMountInfo(path)
                if (info != null) {
                    val qMp = RootShell.shellQuote(info.mountPoint)
                    val res = ShizukuManager.exec("mount -o remount,$mode $qMp || mount -o $mode,remount $qMp")
                    if (res.isSuccess) {
                        toast("Mounted ${info.mountPoint} as ${if (readWrite) "RW" else "RO"} (via Shizuku)")
                        updateActiveMountInfo()
                        refreshBoth()
                    } else {
                        toast("Remount failed: ${res.stderr.ifEmpty { "exit ${res.exitCode}" }}")
                    }
                    setBusy(false)
                    return@launch
                }
            }
            RootShell.remount(path, readWrite)
                .onSuccess { info ->
                    toast("Mounted ${info.mountPoint} as ${if (info.isReadWrite) "RW" else "RO"}")
                    updateActiveMountInfo()
                    refreshBoth()
                }
                .onFailure { toast(it.message ?: "Remount failed") }
            setBusy(false)
        }
    }

    fun openPermissionsDialog(entry: FileEntry) {
        dismissDialog()
        if (entry.isFromArchive || entry.isSaf) {
            toast("Permissions apply to local filesystem items only")
            return
        }
        viewModelScope.launch {
            val info = RootShell.getMountInfo(entry.path)
            _uiState.update {
                it.copy(
                    activeDialog = ActiveDialog.Permissions(
                        entry = entry,
                        mountPoint = info?.mountPoint,
                        mountIsRw = info?.isReadWrite ?: true
                    )
                )
            }
        }
    }

    fun applyPermissions(entry: FileEntry, octalMode: String, recursive: Boolean) {
        dismissDialog()
        viewModelScope.launch {
            setBusy(true, "Applying chmod $octalMode...")
            repo.changePermissions(
                entry,
                octalMode,
                recursive,
                useRoot = _uiState.value.rootModeEnabled,
                useShizuku = _uiState.value.shizukuModeEnabled
            )
                .onSuccess {
                    toast("Updated permissions of ${entry.name} → $octalMode")
                    refreshBoth()
                }
                .onFailure { toast(it.message ?: "chmod failed") }
            setBusy(false)
        }
    }

    fun cycleSplitMode() {
        _uiState.update { state ->
            val next = when (state.splitMode) {
                SplitMode.DUAL -> if (state.activePane == PaneSide.LEFT) SplitMode.FOCUS_LEFT else SplitMode.FOCUS_RIGHT
                SplitMode.FOCUS_LEFT -> SplitMode.FOCUS_RIGHT
                SplitMode.FOCUS_RIGHT -> SplitMode.DUAL
            }
            val nextActive = when (next) {
                SplitMode.FOCUS_LEFT -> PaneSide.LEFT
                SplitMode.FOCUS_RIGHT -> PaneSide.RIGHT
                SplitMode.DUAL -> state.activePane
            }
            state.copy(splitMode = next, activePane = nextActive)
        }
    }

    fun setSplitMode(mode: SplitMode) {
        _uiState.update { state ->
            val nextActive = when (mode) {
                SplitMode.FOCUS_LEFT -> PaneSide.LEFT
                SplitMode.FOCUS_RIGHT -> PaneSide.RIGHT
                SplitMode.DUAL -> state.activePane
            }
            state.copy(splitMode = mode, activePane = nextActive)
        }
    }

    fun cycleThemeMode() {
        val next = when (_uiState.value.themeMode) {
            ThemeMode.DARK -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.SYSTEM
            ThemeMode.SYSTEM -> ThemeMode.DARK
        }
        prefs.saveThemeMode(next)
        _uiState.update { it.copy(themeMode = next) }
        toast("Theme: ${next.name.lowercase().replaceFirstChar { it.uppercase() }}")
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.saveThemeMode(mode)
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun refreshPane(side: PaneSide) {
        val pane = if (side == PaneSide.LEFT) _uiState.value.leftPane else _uiState.value.rightPane
        updatePane(side) { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            val result = repo.listLocation(
                location = pane.location,
                sortField = pane.sortField,
                ascending = pane.sortAscending,
                showHidden = pane.showHidden,
                filterQuery = pane.filterQuery,
                useRoot = _uiState.value.rootModeEnabled,
                useShizuku = _uiState.value.shizukuModeEnabled
            )
            result.onSuccess { entries ->
                updatePane(side) {
                    it.copy(
                        entries = entries,
                        isLoading = false,
                        errorMessage = null,
                        selectedIds = it.selectedIds.intersect(entries.map { e -> e.id }.toSet())
                    )
                }
            }.onFailure { err ->
                updatePane(side) {
                    it.copy(isLoading = false, errorMessage = err.message ?: "Failed to read folder")
                }
            }
        }
    }

    fun refreshBoth() {
        refreshPane(PaneSide.LEFT)
        refreshPane(PaneSide.RIGHT)
    }

    fun navigateTo(side: PaneSide, location: VfsLocation, pushHistory: Boolean = true) {
        updatePane(side) { pane ->
            val newHistory = if (pushHistory && pane.location != location) {
                (pane.historyBack + pane.location).takeLast(20)
            } else {
                pane.historyBack
            }
            pane.copy(
                location = location,
                selectedIds = emptySet(),
                lastSwipedId = null,
                filterQuery = "",
                historyBack = newHistory
            )
        }
        setActivePane(side)
        refreshPane(side)
    }

    fun navigateUp(side: PaneSide): Boolean {
        val pane = if (side == PaneSide.LEFT) _uiState.value.leftPane else _uiState.value.rightPane
        return when (val loc = pane.location) {
            is VfsLocation.Local -> {
                val parent = File(loc.path).parentFile
                val canAscend = parent != null && (
                    parent.canRead() ||
                        (_uiState.value.shizukuModeEnabled && ShizukuManager.isReady()) ||
                        (_uiState.value.rootModeEnabled && _uiState.value.rootAvailable)
                    )
                if (canAscend && parent != null) {
                    navigateTo(side, VfsLocation.Local(parent.absolutePath))
                    true
                } else {
                    false
                }
            }
            is VfsLocation.Archive -> {
                val trimmed = loc.innerPath.trimEnd('/')
                if (trimmed.isEmpty()) {
                    val hostParent = File(loc.archivePath).parent ?: repo.workspaceDir.absolutePath
                    navigateTo(side, VfsLocation.Local(hostParent))
                } else {
                    val nextInner = if (trimmed.contains('/')) {
                        trimmed.substringBeforeLast('/') + "/"
                    } else {
                        ""
                    }
                    navigateTo(side, VfsLocation.Archive(loc.archivePath, nextInner))
                }
                true
            }
            is VfsLocation.Saf -> {
                val back = pane.historyBack.lastOrNull()
                if (back != null) {
                    updatePane(side) { it.copy(historyBack = it.historyBack.dropLast(1)) }
                    navigateTo(side, back, pushHistory = false)
                    true
                } else {
                    false
                }
            }
        }
    }

    fun onEntryTap(side: PaneSide, entry: FileEntry) {
        setActivePane(side)
        val pane = if (side == PaneSide.LEFT) _uiState.value.leftPane else _uiState.value.rightPane

        if (entry.isParentLink) {
            navigateUp(side)
            return
        }

        if (pane.isSelectionMode) {
            toggleSelection(side, entry)
            return
        }

        if (entry.isDirectory) {
            when {
                entry.isFromArchive && entry.archivePath != null -> {
                    navigateTo(side, VfsLocation.Archive(entry.archivePath, entry.archiveEntryPath ?: ""))
                }
                entry.isSaf && entry.safUriString != null && pane.location is VfsLocation.Saf -> {
                    val cur = pane.location
                    navigateTo(
                        side,
                        cur.copy(
                            currentDocUriString = entry.safUriString,
                            displayPath = "${cur.displayPath.trimEnd('/')}/${entry.name}/"
                        )
                    )
                }
                else -> navigateTo(side, VfsLocation.Local(entry.path))
            }
            return
        }

        // File tap behaviors (MT Manager signature actions!)
        when (entry.category) {
            FileCategory.APK -> {
                if (!entry.isFromArchive && !entry.isSaf) {
                    _uiState.update { it.copy(activeDialog = ActiveDialog.ApkChoice(entry)) }
                } else {
                    openInHexEditor(entry)
                }
            }
            FileCategory.ARCHIVE -> {
                if (!entry.isFromArchive && !entry.isSaf && FileRepository.isArchive(entry.name)) {
                    navigateTo(side, VfsLocation.Archive(entry.path, ""))
                } else {
                    openInHexEditor(entry)
                }
            }
            FileCategory.IMAGE -> openImagePreview(entry)
            FileCategory.DEX -> {
                if (entry.name.endsWith(".arsc", ignoreCase = true)) openArscEditor(entry)
                else openDexTools(entry)
            }
            FileCategory.BINARY -> openInHexEditor(entry)
            FileCategory.CODE, FileCategory.TEXT -> {
                if (entry.name.endsWith(".smali", ignoreCase = true)) openSmaliStudio(entry)
                else if (entry.name.endsWith(".xml", ignoreCase = true)) openXmlOrAxml(entry)
                else openInCodeEditor(entry)
            }
            else -> {
                if (entry.sizeBytes <= 256 * 1024 && FileRepository.isLikelyText(entry.name)) {
                    openInCodeEditor(entry)
                } else {
                    _uiState.update { it.copy(activeDialog = ActiveDialog.FileActions(entry)) }
                }
            }
        }
    }

    fun onEntryLongPress(side: PaneSide, entry: FileEntry) {
        if (entry.isParentLink) return
        setActivePane(side)
        val pane = if (side == PaneSide.LEFT) _uiState.value.leftPane else _uiState.value.rightPane
        if (!pane.isSelectionMode) {
            _uiState.update { it.copy(activeDialog = ActiveDialog.FileActions(entry)) }
        } else if (pane.selectedIds.size >= 2) {
            val targets = if (entry.id in pane.selectedIds) pane.selectedEntries else pane.selectedEntries + entry
            if (entry.id !in pane.selectedIds) {
                updatePane(side) { it.copy(selectedIds = it.selectedIds + entry.id, lastSwipedId = entry.id) }
            }
            _uiState.update { it.copy(activeDialog = ActiveDialog.BatchActions(targets)) }
        } else {
            if (entry.id in pane.selectedIds) {
                _uiState.update { it.copy(activeDialog = ActiveDialog.FileActions(entry)) }
            } else {
                val combined = pane.selectedEntries + entry
                updatePane(side) { it.copy(selectedIds = it.selectedIds + entry.id, lastSwipedId = entry.id) }
                _uiState.update { it.copy(activeDialog = ActiveDialog.BatchActions(combined)) }
            }
        }
    }

    fun toggleSelection(side: PaneSide, entry: FileEntry) {
        if (entry.isParentLink) return
        setActivePane(side)
        updatePane(side) { pane ->
            val next = if (entry.id in pane.selectedIds) {
                pane.selectedIds - entry.id
            } else {
                pane.selectedIds + entry.id
            }
            pane.copy(selectedIds = next, lastSwipedId = if (entry.id in next) entry.id else null)
        }
    }

    /**
     * MT Manager-style swipe-to-select:
     * - First swipe toggles the row and remembers it as the anchor (`lastSwipedId`).
     * - Swiping a second unselected row selects the continuous range between anchor and target.
     */
    fun onSwipeSelect(side: PaneSide, entry: FileEntry) {
        if (entry.isParentLink) return
        setActivePane(side)
        updatePane(side) { pane ->
            val (nextSelected, nextAnchor) = computeSwipeSelection(
                entries = pane.entries,
                currentSelected = pane.selectedIds,
                lastSwipedId = pane.lastSwipedId,
                swipedEntryId = entry.id
            )
            pane.copy(selectedIds = nextSelected, lastSwipedId = nextAnchor)
        }
    }

    fun selectAll(side: PaneSide) {
        updatePane(side) { pane ->
            pane.copy(selectedIds = pane.entries.filter { !it.isParentLink }.map { it.id }.toSet())
        }
    }

    fun invertSelection(side: PaneSide) {
        updatePane(side) { pane ->
            val allIds = pane.entries.filter { !it.isParentLink }.map { it.id }.toSet()
            pane.copy(selectedIds = allIds - pane.selectedIds)
        }
    }

    fun clearSelection(side: PaneSide) {
        updatePane(side) { it.copy(selectedIds = emptySet(), lastSwipedId = null) }
    }

    fun setFilterQuery(side: PaneSide, query: String) {
        updatePane(side) { it.copy(filterQuery = query) }
        refreshPane(side)
    }

    fun setSort(field: SortField, ascending: Boolean) {
        val side = _uiState.value.activePane
        prefs.saveSortField(field)
        updatePane(side) { it.copy(sortField = field, sortAscending = ascending) }
        refreshPane(side)
    }

    fun toggleShowHidden() {
        val side = _uiState.value.activePane
        val pane = _uiState.value.focusedPane
        val next = !pane.showHidden
        prefs.saveShowHidden(next)
        updatePane(side) { it.copy(showHidden = next) }
        refreshPane(side)
        toast(if (next) "Showing hidden dotfiles" else "Hiding dotfiles")
    }

    fun toggleBookmarkForActivePane() {
        val loc = _uiState.value.focusedPane.location
        if (loc !is VfsLocation.Local) {
            toast("Only local folders can be bookmarked")
            return
        }
        val current = _uiState.value.bookmarks
        val exists = current.any { it.path == loc.path }
        val updated = if (exists) {
            current.filterNot { it.path == loc.path }
        } else {
            current + BookmarkItem(label = loc.shortLabel(), path = loc.path)
        }
        prefs.saveBookmarks(updated)
        _uiState.update { it.copy(bookmarks = updated) }
        toast(if (exists) "Removed bookmark" else "Bookmarked ${loc.shortLabel()}")
    }

    fun removeBookmark(path: String) {
        val updated = _uiState.value.bookmarks.filterNot { it.path == path }
        prefs.saveBookmarks(updated)
        _uiState.update { it.copy(bookmarks = updated) }
    }

    fun registerSafTree(uri: Uri) {
        val ctx = getApplication<Application>()
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            ctx.contentResolver.takePersistableUriPermission(uri, flags)
        }
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: "Storage"
        val label = docId.substringAfterLast(':').ifEmpty { docId }
        val newMount = SavedSafMount(treeUriString = uri.toString(), label = label)
        val updatedSaf = (_uiState.value.safMounts.filterNot { it.treeUriString == uri.toString() } + newMount)
        prefs.saveSafMounts(updatedSaf)
        val mounts = repo.getStorageMounts(updatedSaf)
        _uiState.update { it.copy(safMounts = updatedSaf, mounts = mounts) }
        mounts.firstOrNull { it.location is VfsLocation.Saf && it.location.treeUriString == uri.toString() }?.let {
            navigateTo(_uiState.value.activePane, it.location)
        }
        toast("Mounted folder: $label")
    }

    fun importExternalFile(uri: Uri) {
        val destLoc = _uiState.value.focusedPane.location
        if (destLoc !is VfsLocation.Local) {
            toast("Switch active pane to a local folder to import files")
            return
        }
        val ctx = getApplication<Application>()
        val name = queryDisplayName(uri) ?: "imported_${System.currentTimeMillis()}"
        viewModelScope.launch {
            repo.importUriToDir(uri, name, File(destLoc.path))
                .onSuccess { file ->
                    toast("Imported ${file.name}")
                    refreshPane(_uiState.value.activePane)
                }
                .onFailure { toast("Import failed: ${it.message}") }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return getApplication<Application>().contentResolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
        )?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }

    // --- File Operations ---

    fun createNewItem(name: String, isFolder: Boolean) {
        val side = _uiState.value.activePane
        val loc = _uiState.value.focusedPane.location
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            toast("Enter a valid name")
            return
        }
        val useRoot = _uiState.value.rootModeEnabled
        val useShizuku = _uiState.value.shizukuModeEnabled
        viewModelScope.launch {
            val result: Result<Any> = when (loc) {
                is VfsLocation.Local -> if (isFolder) repo.createLocalFolder(loc.path, trimmed, useRoot, useShizuku) else repo.createLocalFile(loc.path, trimmed, useRoot, useShizuku)
                is VfsLocation.Saf -> repo.createSafEntry(loc.currentDocUriString, trimmed, isFolder)
                is VfsLocation.Archive -> Result.failure(IllegalStateException("Archives are read-only"))
            }
            result.onSuccess {
                dismissDialog()
                toast("Created ${if (isFolder) "folder" else "file"}: $trimmed")
                refreshPane(side)
            }.onFailure { toast(it.message ?: "Creation failed") }
        }
    }

    fun renameItem(entry: FileEntry, newName: String) {
        val side = _uiState.value.activePane
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed == entry.name) {
            dismissDialog()
            return
        }
        viewModelScope.launch {
            repo.renameEntry(
                entry,
                trimmed,
                useRoot = _uiState.value.rootModeEnabled,
                useShizuku = _uiState.value.shizukuModeEnabled
            )
                .onSuccess {
                    dismissDialog()
                    toast("Renamed to $trimmed")
                    refreshPane(side)
                }
                .onFailure { toast(it.message ?: "Rename failed") }
        }
    }

    fun deleteEntriesConfirmed(entries: List<FileEntry>, permanent: Boolean = false) {
        val side = _uiState.value.activePane
        dismissDialog()
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            setBusy(true, if (permanent) "Deleting ${entries.size} item(s)..." else "Moving ${entries.size} item(s) to .recycle...")
            val toRecycle = mutableListOf<FileEntry>()
            val toPermanent = mutableListOf<FileEntry>()
            for (e in entries) {
                val eligibleForRecycle = !permanent &&
                    !e.isFromArchive &&
                    !e.isSaf &&
                    !DualDexDirs.isInsideRecycle(ctx, e.path) &&
                    File(e.path).let { it.exists() && it.canWrite() }
                if (eligibleForRecycle) toRecycle.add(e) else toPermanent.add(e)
            }

            var recycledCount = 0
            var deletedCount = 0
            val errors = mutableListOf<String>()

            for (e in toRecycle) {
                DualDexDirs.moveToRecycle(ctx, File(e.path))
                    .onSuccess { recycledCount++ }
                    .onFailure {
                        // Fall back to permanent only if move failed? Better report error clearly.
                        errors.add("${e.name}: ${it.message}")
                    }
            }

            if (toPermanent.isNotEmpty()) {
                repo.deleteEntries(
                    toPermanent,
                    useRoot = _uiState.value.rootModeEnabled,
                    useShizuku = _uiState.value.shizukuModeEnabled
                )
                    .onSuccess { deletedCount += it }
                    .onFailure { errors.add(it.message ?: "Delete failed") }
            }

            when {
                errors.isNotEmpty() && recycledCount == 0 && deletedCount == 0 -> toast(errors.first())
                recycledCount > 0 && deletedCount > 0 -> toast("Recycled $recycledCount · Deleted $deletedCount item(s)")
                recycledCount > 0 -> toast("Moved $recycledCount item(s) to DualDex/.recycle (7d)")
                else -> toast("Deleted $deletedCount item(s)")
            }
            clearSelection(side)
            refreshBoth()
            setBusy(false)
        }
    }

    fun copySelectedToOpposite(move: Boolean) {
        val srcPane = _uiState.value.focusedPane
        val dstPane = _uiState.value.oppositePane
        val selected = srcPane.selectedEntries
        if (selected.isEmpty()) {
            toast("Long-press or check items to ${if (move) "move" else "copy"}")
            return
        }
        copyOrMoveExplicit(selected, dstPane.location, move)
    }

    fun copyOrMoveExplicit(entries: List<FileEntry>, destLocation: VfsLocation, move: Boolean) {
        val srcSide = _uiState.value.activePane
        viewModelScope.launch {
            setBusy(true, if (move) "Moving ${entries.size} item(s)..." else "Copying ${entries.size} item(s)...")
            repo.copyOrMoveEntries(
                entries,
                destLocation,
                move,
                useRoot = _uiState.value.rootModeEnabled,
                useShizuku = _uiState.value.shizukuModeEnabled
            )
                .onSuccess { count ->
                    toast("${if (move) "Moved" else "Copied"} $count item(s) → ${destLocation.shortLabel()}")
                    clearSelection(srcSide)
                    refreshBoth()
                }
                .onFailure { toast(it.message ?: "Transfer failed") }
            setBusy(false)
        }
    }

    fun compressEntries(entries: List<FileEntry>, zipName: String) {
        val loc = _uiState.value.focusedPane.location
        if (loc !is VfsLocation.Local) {
            toast("Switch to a local folder to create archives")
            return
        }
        val finalName = if (zipName.endsWith(".zip", ignoreCase = true)) zipName.trim() else "${zipName.trim()}.zip"
        val destPath = File(loc.path, finalName).absolutePath
        dismissDialog()
        viewModelScope.launch {
            setBusy(true, "Compressing $finalName...")
            repo.compressToZip(entries, destPath)
                .onSuccess {
                    toast("Created archive: ${it.name}")
                    clearSelection(_uiState.value.activePane)
                    refreshBoth()
                }
                .onFailure { toast(it.message ?: "Compression failed") }
            setBusy(false)
        }
    }

    fun extractArchive(entry: FileEntry, toOpposite: Boolean) {
        val targetLoc = if (toOpposite) _uiState.value.oppositePane.location else _uiState.value.focusedPane.location
        if (targetLoc !is VfsLocation.Local) {
            toast("Extract destination must be a local folder")
            return
        }
        val baseDir = File(targetLoc.path, File(entry.path).nameWithoutExtension)
        dismissDialog()
        viewModelScope.launch {
            setBusy(true, "Extracting ${entry.name}...")
            repo.extractFullArchive(entry.path, baseDir)
                .onSuccess { count ->
                    toast("Extracted $count files to ${baseDir.name}/")
                    refreshBoth()
                }
                .onFailure { toast(it.message ?: "Extraction failed") }
            setBusy(false)
        }
    }

    fun shareEntry(entry: FileEntry) {
        if (entry.isFromArchive || entry.isDirectory || entry.isSaf) {
            toast("Extract or pick a local file to share")
            return
        }
        val ctx = getApplication<Application>()
        runCatching {
            val file = File(entry.path)
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = entry.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(Intent.createChooser(intent, "Share ${entry.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { toast("Cannot share file outside app storage") }
    }

    // --- Overlays: Code Editor ---

    fun openInCodeEditor(entry: FileEntry) {
        dismissDialog()
        val useRoot = _uiState.value.rootModeEnabled
        val rootAvail = _uiState.value.rootAvailable
        val useShizuku = _uiState.value.shizukuModeEnabled
        val shizukuReady = useShizuku && ShizukuManager.isReady()
        viewModelScope.launch {
            setBusy(true, "Opening ${entry.name}...")
            repo.readText(entry, useRoot = useRoot, useShizuku = useShizuku)
                .onSuccess { text ->
                    recordRecentFile(entry)
                    val lang = SyntaxHighlighter.detectLanguage(entry.name)
                    val needsPriv = !entry.isFromArchive && !entry.isSaf && !entry.isWritable
                    val hasPriv = (useRoot && rootAvail) || shizukuReady
                    val readOnly = entry.isFromArchive || (needsPriv && !hasPriv)
                    _uiState.update {
                        it.copy(
                            activeOverlay = ActiveOverlay.Editor(
                                EditorDocument(
                                    title = entry.name,
                                    sourcePath = entry.path,
                                    isArchiveEntry = entry.isFromArchive,
                                    archivePath = entry.archivePath,
                                    archiveEntryPath = entry.archiveEntryPath,
                                    safUriString = entry.safUriString,
                                    isReadOnly = readOnly,
                                    content = text,
                                    originalContent = text,
                                    language = lang,
                                    fontSizeSp = prefs.loadEditorFontSize(),
                                    requiresRootSave = needsPriv && hasPriv
                                )
                            )
                        )
                    }
                }
                .onFailure { toast("Cannot open as text: ${it.message}") }
            setBusy(false)
        }
    }

    fun updateEditorContent(newText: String) {
        _uiState.update { state ->
            val ov = state.activeOverlay as? ActiveOverlay.Editor ?: return@update state
            if (ov.doc.content == newText) return@update state
            val nextUndo = (ov.doc.undoStack + ov.doc.content).takeLast(35)
            state.copy(
                activeOverlay = ActiveOverlay.Editor(
                    ov.doc.copy(content = newText, undoStack = nextUndo, redoStack = emptyList())
                )
            )
        }
    }

    fun editorUndo() {
        _uiState.update { state ->
            val ov = state.activeOverlay as? ActiveOverlay.Editor ?: return@update state
            val prev = ov.doc.undoStack.lastOrNull() ?: return@update state
            state.copy(
                activeOverlay = ActiveOverlay.Editor(
                    ov.doc.copy(
                        content = prev,
                        undoStack = ov.doc.undoStack.dropLast(1),
                        redoStack = (ov.doc.redoStack + ov.doc.content).takeLast(35)
                    )
                )
            )
        }
    }

    fun editorRedo() {
        _uiState.update { state ->
            val ov = state.activeOverlay as? ActiveOverlay.Editor ?: return@update state
            val next = ov.doc.redoStack.lastOrNull() ?: return@update state
            state.copy(
                activeOverlay = ActiveOverlay.Editor(
                    ov.doc.copy(
                        content = next,
                        redoStack = ov.doc.redoStack.dropLast(1),
                        undoStack = (ov.doc.undoStack + ov.doc.content).takeLast(35)
                    )
                )
            )
        }
    }

    fun toggleEditorWordWrap() {
        _uiState.update { state ->
            val ov = state.activeOverlay as? ActiveOverlay.Editor ?: return@update state
            state.copy(activeOverlay = ActiveOverlay.Editor(ov.doc.copy(wordWrap = !ov.doc.wordWrap)))
        }
    }

    fun toggleEditorLineNumbers() {
        _uiState.update { state ->
            val ov = state.activeOverlay as? ActiveOverlay.Editor ?: return@update state
            state.copy(activeOverlay = ActiveOverlay.Editor(ov.doc.copy(showLineNumbers = !ov.doc.showLineNumbers)))
        }
    }

    fun setEditorLanguage(lang: CodeLanguage) {
        _uiState.update { state ->
            val ov = state.activeOverlay as? ActiveOverlay.Editor ?: return@update state
            state.copy(activeOverlay = ActiveOverlay.Editor(ov.doc.copy(language = lang)))
        }
    }

    fun adjustEditorFontSize(deltaSp: Float) {
        _uiState.update { state ->
            val ov = state.activeOverlay as? ActiveOverlay.Editor ?: return@update state
            val next = (ov.doc.fontSizeSp + deltaSp).coerceIn(9f, 24f)
            prefs.saveEditorFontSize(next)
            state.copy(activeOverlay = ActiveOverlay.Editor(ov.doc.copy(fontSizeSp = next)))
        }
    }

    fun prettyPrintEditorJson() {
        val ov = _uiState.value.activeOverlay as? ActiveOverlay.Editor ?: return
        if (ov.doc.isReadOnly) return
        val formatted = runCatching {
            val trimmed = ov.doc.content.trim()
            if (trimmed.startsWith("[")) org.json.JSONArray(trimmed).toString(2)
            else org.json.JSONObject(trimmed).toString(2)
        }.getOrElse {
            toast("Invalid JSON: ${it.message}")
            return
        }
        updateEditorContent(formatted + "\n")
        toast("Formatted JSON")
    }

    fun openHexFromEditor() {
        val ov = _uiState.value.activeOverlay as? ActiveOverlay.Editor ?: return
        openInHexEditor(
            FileEntry(
                id = ov.doc.sourcePath,
                name = ov.doc.title,
                path = ov.doc.sourcePath,
                isDirectory = false,
                sizeBytes = ov.doc.content.length.toLong(),
                lastModified = 0L,
                category = FileCategory.BINARY,
                isFromArchive = ov.doc.isArchiveEntry,
                archivePath = ov.doc.archivePath,
                archiveEntryPath = ov.doc.archiveEntryPath,
                isWritable = !ov.doc.isReadOnly
            )
        )
    }

    fun saveEditorDocument() {
        val ov = _uiState.value.activeOverlay as? ActiveOverlay.Editor ?: return
        if (ov.doc.isReadOnly) {
            toast("This file is read-only")
            return
        }
        viewModelScope.launch {
            repo.writeText(
                path = ov.doc.sourcePath,
                safUriString = ov.doc.safUriString,
                content = ov.doc.content,
                useRoot = _uiState.value.rootModeEnabled,
                useShizuku = _uiState.value.shizukuModeEnabled
            )
                .onSuccess {
                    _uiState.update { state ->
                        val cur = state.activeOverlay as? ActiveOverlay.Editor ?: return@update state
                        state.copy(
                            activeOverlay = ActiveOverlay.Editor(
                                cur.doc.copy(
                                    originalContent = cur.doc.content,
                                    lastSavedAt = System.currentTimeMillis()
                                )
                            )
                        )
                    }
                    toast(if (ov.doc.requiresRootSave) "Saved ${ov.doc.title} via Root (.bak created)" else "Saved ${ov.doc.title}")
                    refreshBoth()
                }
                .onFailure { toast("Save failed: ${it.message}") }
        }
    }

    // --- Overlays: Hex Editor ---

    fun openInHexEditor(entry: FileEntry, pageOffset: Long = 0L) {
        dismissDialog()
        val useRoot = _uiState.value.rootModeEnabled
        val rootAvail = _uiState.value.rootAvailable
        val useShizuku = _uiState.value.shizukuModeEnabled
        val shizukuReady = useShizuku && ShizukuManager.isReady()
        viewModelScope.launch {
            setBusy(true, "Loading hex view...")
            repo.readHexPage(entry, pageOffset, 512, useRoot = useRoot, useShizuku = useShizuku)
                .onSuccess { (totalSize, bytes) ->
                    recordRecentFile(entry)
                    val ro = entry.isFromArchive || entry.isSaf || (!entry.isWritable && !(useRoot && rootAvail) && !shizukuReady)
                    _uiState.update {
                        it.copy(
                            activeOverlay = ActiveOverlay.Hex(
                                HexDocument(
                                    title = entry.name,
                                    sourcePath = entry.path,
                                    totalSize = totalSize,
                                    pageOffset = pageOffset,
                                    pageSize = 512,
                                    bytes = bytes,
                                    isReadOnly = ro,
                                    isArchiveEntry = entry.isFromArchive,
                                    archivePath = entry.archivePath,
                                    archiveEntryPath = entry.archiveEntryPath
                                )
                            )
                        )
                    }
                }
                .onFailure { toast("Cannot open hex view: ${it.message}") }
            setBusy(false)
        }
    }

    fun loadHexPage(newOffset: Long) {
        val ov = _uiState.value.activeOverlay as? ActiveOverlay.Hex ?: return
        val doc = ov.doc
        val aligned = ((newOffset.coerceIn(0L, maxOf(0L, doc.totalSize - 1))) / 512L) * 512L
        val dummyEntry = FileEntry(
            id = doc.sourcePath,
            name = doc.title,
            path = doc.sourcePath,
            isDirectory = false,
            sizeBytes = doc.totalSize,
            lastModified = 0L,
            category = FileCategory.BINARY,
            isFromArchive = doc.isArchiveEntry,
            archivePath = doc.archivePath,
            archiveEntryPath = doc.archiveEntryPath
        )
        viewModelScope.launch {
            repo.readHexPage(
                dummyEntry,
                aligned,
                doc.pageSize,
                useRoot = _uiState.value.rootModeEnabled,
                useShizuku = _uiState.value.shizukuModeEnabled
            )
                .onSuccess { (total, bytes) ->
                    _uiState.update { state ->
                        val cur = state.activeOverlay as? ActiveOverlay.Hex ?: return@update state
                        state.copy(
                            activeOverlay = ActiveOverlay.Hex(
                                cur.doc.copy(totalSize = total, pageOffset = aligned, bytes = bytes, selectedGlobalOffset = null)
                            )
                        )
                    }
                }
                .onFailure { toast("Failed to seek offset") }
        }
    }

    fun selectHexOffset(globalOffset: Long) {
        _uiState.update { state ->
            val ov = state.activeOverlay as? ActiveOverlay.Hex ?: return@update state
            state.copy(activeOverlay = ActiveOverlay.Hex(ov.doc.copy(selectedGlobalOffset = globalOffset)))
        }
    }

    fun patchHexByte(globalOffset: Long, newValue: Byte) {
        _uiState.update { state ->
            val ov = state.activeOverlay as? ActiveOverlay.Hex ?: return@update state
            if (ov.doc.isReadOnly) return@update state
            val prevMap = ov.doc.modifiedOffsets
            val nextMap = prevMap.toMutableMap().apply { put(globalOffset, newValue) }
            state.copy(
                activeOverlay = ActiveOverlay.Hex(
                    ov.doc.copy(
                        modifiedOffsets = nextMap,
                        undoEdits = (ov.doc.undoEdits + prevMap).takeLast(30)
                    )
                )
            )
        }
    }

    fun undoHexPatch() {
        _uiState.update { state ->
            val ov = state.activeOverlay as? ActiveOverlay.Hex ?: return@update state
            val prev = ov.doc.undoEdits.lastOrNull() ?: return@update state
            state.copy(
                activeOverlay = ActiveOverlay.Hex(
                    ov.doc.copy(
                        modifiedOffsets = prev,
                        undoEdits = ov.doc.undoEdits.dropLast(1)
                    )
                )
            )
        }
    }

    fun searchHexPattern(pattern: String, asAscii: Boolean) {
        val ov = _uiState.value.activeOverlay as? ActiveOverlay.Hex ?: return
        val doc = ov.doc
        val needleBytes = runCatching {
            if (asAscii) pattern.toByteArray(Charsets.UTF_8)
            else {
                val clean = pattern.replace(" ", "").replace("0x", "")
                if (clean.length % 2 != 0 || clean.isEmpty()) throw IllegalArgumentException("Even hex digits required")
                ByteArray(clean.length / 2) { i -> clean.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
            }
        }.getOrElse {
            toast(it.message ?: "Invalid search pattern")
            return
        }
        val hits = mutableSetOf<Long>()
        val hay = doc.bytes
        for (i in 0..hay.size - needleBytes.size) {
            var matched = true
            for (j in needleBytes.indices) {
                val effectiveByte = doc.modifiedOffsets[doc.pageOffset + i + j] ?: hay[i + j]
                if (effectiveByte != needleBytes[j]) {
                    matched = false
                    break
                }
            }
            if (matched) {
                for (j in needleBytes.indices) hits.add(doc.pageOffset + i + j)
            }
        }
        _uiState.update { state ->
            val cur = state.activeOverlay as? ActiveOverlay.Hex ?: return@update state
            state.copy(activeOverlay = ActiveOverlay.Hex(cur.doc.copy(searchHighlightOffsets = hits)))
        }
        toast(if (hits.isEmpty()) "No matches on current page" else "Highlighted ${hits.size / needleBytes.size} match(es)")
    }

    fun saveHexDocument() {
        val ov = _uiState.value.activeOverlay as? ActiveOverlay.Hex ?: return
        if (ov.doc.isReadOnly || ov.doc.modifiedOffsets.isEmpty()) return
        viewModelScope.launch {
            repo.applyHexPatches(
                ov.doc.sourcePath,
                ov.doc.modifiedOffsets,
                useRoot = _uiState.value.rootModeEnabled,
                useShizuku = _uiState.value.shizukuModeEnabled
            )
                .onSuccess {
                    toast("Patched ${ov.doc.modifiedOffsets.size} byte(s) in ${ov.doc.title}")
                    val reloadedOffset = ov.doc.pageOffset
                    val entry = FileEntry(
                        id = ov.doc.sourcePath,
                        name = ov.doc.title,
                        path = ov.doc.sourcePath,
                        isDirectory = false,
                        sizeBytes = ov.doc.totalSize,
                        lastModified = 0L,
                        category = FileCategory.BINARY
                    )
                    openInHexEditor(entry, reloadedOffset)
                    refreshBoth()
                }
                .onFailure { toast("Failed to patch bytes: ${it.message}") }
        }
    }

    // --- Overlays: APK Inspector & Installed Apps ---

    fun inspectApk(apkPath: String, isInstalled: Boolean = false) {
        dismissDialog()
        viewModelScope.launch {
            setBusy(true, "Inspecting APK & DEX headers...")
            runCatching { ApkInspector.inspectApkFile(getApplication(), apkPath, isInstalled) }
                .onSuccess { details ->
                    _uiState.update { it.copy(activeOverlay = ActiveOverlay.Apk(details)) }
                }
                .onFailure { toast("APK inspection failed: ${it.message}") }
            setBusy(false)
        }
    }

    fun openInstalledAppsBrowser() {
        dismissDialog()
        viewModelScope.launch {
            setBusy(true, "Loading installed apps...")
            runCatching { ApkInspector.loadInstalledApps(getApplication()) }
                .onSuccess { apps ->
                    _uiState.update { it.copy(activeOverlay = ActiveOverlay.InstalledApps(apps)) }
                }
                .onFailure { toast("Failed to query apps: ${it.message}") }
            setBusy(false)
        }
    }

    fun copyApkToActivePane(app: InstalledAppSummary) {
        val destDir = DualDexDirs.apksDir(getApplication())
        val fileName = "${app.packageName}_${app.versionName}.apk".replace(" ", "_")
        viewModelScope.launch {
            setBusy(true, "Exporting APK to DualDex/apks/...")
            repo.copyExternalApkToDir(app.apkPath, fileName, destDir)
                .onSuccess { dst ->
                    toast("Saved ${dst.name} → DualDex/apks/")
                    refreshBoth()
                }
                .onFailure { toast("APK copy failed: ${it.message}") }
            setBusy(false)
        }
    }

    fun browseApkContents(apkPath: String) {
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.None) }
        navigateTo(_uiState.value.activePane, VfsLocation.Archive(apkPath, ""))
    }

    fun openApkDex(apkPath: String, preferredDex: String = "classes.dex") {
        dismissDialog()
        viewModelScope.launch {
            setBusy(true, "Opening $preferredDex...")
            val dexList = ApkToolkit.listDexEntries(apkPath)
            val targetDex = if (preferredDex in dexList) preferredDex else (dexList.firstOrNull() ?: preferredDex)
            ApkToolkit.extractEntry(apkPath, targetDex)
                .onSuccess { bytes ->
                    _uiState.update {
                        it.copy(
                            activeOverlay = ActiveOverlay.DexTools(
                                sourcePath = "$apkPath!/$targetDex",
                                fileName = targetDex,
                                bytes = bytes
                            )
                        )
                    }
                }
                .onFailure { toast("Cannot open DEX inside APK: ${it.message}") }
            setBusy(false)
        }
    }

    fun openApkArsc(apkPath: String) {
        dismissDialog()
        viewModelScope.launch {
            setBusy(true, "Parsing resources.arsc...")
            ApkToolkit.extractEntry(apkPath, "resources.arsc")
                .onSuccess { bytes ->
                    _uiState.update {
                        it.copy(
                            activeOverlay = ActiveOverlay.ArscEditor(
                                sourcePath = "$apkPath!/resources.arsc",
                                fileName = "resources.arsc",
                                bytes = bytes
                            )
                        )
                    }
                }
                .onFailure { toast("Cannot open resources.arsc: ${it.message}") }
            setBusy(false)
        }
    }

    fun openApkManifest(apkPath: String) {
        dismissDialog()
        viewModelScope.launch {
            setBusy(true, "Decoding AndroidManifest.xml...")
            ApkToolkit.extractEntry(apkPath, "AndroidManifest.xml", maxBytes = 4 * 1024 * 1024)
                .onSuccess { bytes ->
                    _uiState.update {
                        it.copy(
                            activeOverlay = ActiveOverlay.AxmlEditor(
                                sourcePath = "$apkPath!/AndroidManifest.xml",
                                fileName = "AndroidManifest.xml",
                                bytes = bytes
                            )
                        )
                    }
                }
                .onFailure { toast("Cannot open AndroidManifest.xml: ${it.message}") }
            setBusy(false)
        }
    }

    fun optimizeApk(apkPath: String, stripSignatures: Boolean) {
        dismissDialog()
        val src = File(apkPath)
        val loc = _uiState.value.focusedPane.location
        val outDir = if (loc is VfsLocation.Local && File(loc.path).canWrite()) File(loc.path) else repo.workspaceDir
        val suffix = if (stripSignatures) "_unsigned.apk" else "_optimized.apk"
        val destFile = File(outDir, "${src.nameWithoutExtension}$suffix")
        viewModelScope.launch {
            setBusy(true, if (stripSignatures) "Killing signature & repacking..." else "Optimizing & aligning APK...")
            ApkToolkit.optimizeAndRepack(apkPath, stripSignatures, destFile)
                .onSuccess { rep ->
                    toast("Saved ${rep.outputFile.name} (${rep.totalEntries} entries, stripped ${rep.strippedEntries})")
                    refreshBoth()
                }
                .onFailure { toast("Repack failed: ${it.message}") }
            setBusy(false)
        }
    }

    fun openApkSignDialog(apkPath: String, apkName: String) {
        dismissDialog()
        val keys = KeystoreManager.listSavedKeys(getApplication())
        _uiState.update {
            it.copy(activeDialog = ActiveDialog.ApkSign(apkPath, apkName, keys))
        }
    }

    fun signApkWithKeystore(
        apkPath: String,
        keystore: File,
        storePassword: String,
        alias: String,
        outputName: String
    ) {
        dismissDialog()
        val loc = _uiState.value.focusedPane.location
        val outDir = if (loc is VfsLocation.Local && File(loc.path).canWrite()) File(loc.path) else repo.workspaceDir
        val safeName = if (outputName.endsWith(".apk", ignoreCase = true)) outputName else "$outputName.apk"
        val destFile = File(outDir, safeName)
        viewModelScope.launch {
            setBusy(true, "Signing APK (JAR v1 SHA-256)...")
            ApkToolkit.signApkV1WithKeystore(
                apkPath = apkPath,
                keystoreFile = keystore,
                storePassword = storePassword,
                alias = alias.takeIf { it.isNotBlank() },
                destFile = destFile
            ).onSuccess { rep ->
                toast("Signed ${rep.outputFile.name} [${rep.aliasUsed}] (v1 JAR SHA-256)")
                refreshBoth()
            }.onFailure { toast("Sign failed: ${it.message}") }
            setBusy(false)
        }
    }

    fun openSmaliCodeSnippet(title: String, smaliCode: String) {
        _uiState.update {
            it.copy(activeOverlay = ActiveOverlay.SmaliStudio(title, smaliCode, null))
        }
    }

    // --- Overlays: Image Preview ---

    fun openImagePreview(entry: FileEntry) {
        dismissDialog()
        viewModelScope.launch {
            setBusy(true, "Decoding image...")
            repo.decodeImage(entry)
                .onSuccess { (bmp, w, h) ->
                    recordRecentFile(entry)
                    _uiState.update {
                        it.copy(
                            activeOverlay = ActiveOverlay.ImagePreview(
                                title = entry.name,
                                path = entry.path,
                                bitmap = bmp,
                                sizeBytes = entry.sizeBytes,
                                width = w,
                                height = h
                            )
                        )
                    }
                }
                .onFailure { toast("Cannot preview image: ${it.message}") }
            setBusy(false)
        }
    }

    // --- Overlays: Properties & Checksums ---

    fun openProperties(entry: FileEntry) {
        dismissDialog()
        viewModelScope.launch {
            val base = repo.computeProperties(entry)
            _uiState.update { it.copy(activeDialog = ActiveDialog.Properties(base)) }
            if (!entry.isDirectory) {
                val report = runCatching {
                    when {
                        entry.isFromArchive && entry.archivePath != null && entry.archiveEntryPath != null -> {
                            ChecksumUtil.computeForArchiveEntry(entry.archivePath, entry.archiveEntryPath)
                        }
                        entry.isSaf && entry.safUriString != null -> {
                            ChecksumUtil.computeForUri(getApplication(), entry.safUriString)
                        }
                        else -> ChecksumUtil.computeForLocalFile(File(entry.path))
                    }
                }.getOrNull()
                _uiState.update { state ->
                    val cur = state.activeDialog as? ActiveDialog.Properties ?: return@update state
                    if (cur.data.entry.id == entry.id) {
                        state.copy(
                            activeDialog = ActiveDialog.Properties(
                                cur.data.copy(checksums = report, isComputingChecksums = false)
                            )
                        )
                    } else state
                }
            }
        }
    }

    // --- Overlays: Global Search ---

    fun openSearchOverlay() {
        dismissDialog()
        _uiState.update {
            it.copy(
                searchResults = emptyList(),
                activeOverlay = ActiveOverlay.Search(it.focusedPane.location)
            )
        }
    }

    fun executeSearch(
        query: String,
        searchContent: Boolean,
        useRegex: Boolean,
        caseSensitive: Boolean,
        includeArchives: Boolean
    ) {
        val ov = _uiState.value.activeOverlay as? ActiveOverlay.Search ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true) }
            repo.search(
                rootLocation = ov.rootLocation,
                query = query,
                searchContent = searchContent,
                useRegex = useRegex,
                caseSensitive = caseSensitive,
                includeArchives = includeArchives
            ).onSuccess { list ->
                _uiState.update { it.copy(searchResults = list, isSearching = false) }
            }.onFailure { err ->
                _uiState.update { it.copy(isSearching = false) }
                toast("Search error: ${err.message}")
            }
        }
    }

    fun openSearchResult(item: SearchResultItem) {
        val activeSide = _uiState.value.activePane
        if (item.isDirectory && !item.isInsideArchive) {
            _uiState.update { it.copy(activeOverlay = ActiveOverlay.None) }
            navigateTo(activeSide, VfsLocation.Local(item.path))
            return
        }
        val entry = FileEntry(
            id = if (item.isInsideArchive) "zip::${item.archivePath}::${item.archiveEntryPath}" else item.path,
            name = item.name,
            path = item.path,
            isDirectory = item.isDirectory,
            sizeBytes = item.sizeBytes,
            lastModified = 0L,
            category = FileRepository.classifyFile(item.name),
            isFromArchive = item.isInsideArchive,
            archivePath = item.archivePath,
            archiveEntryPath = item.archiveEntryPath
        )
        if (!item.isDirectory) {
            openInCodeEditor(entry)
        } else if (item.isInsideArchive && item.archivePath != null) {
            _uiState.update { it.copy(activeOverlay = ActiveOverlay.None) }
            navigateTo(activeSide, VfsLocation.Archive(item.archivePath, item.archiveEntryPath ?: ""))
        }
    }

    // --- Overlays: Diff Compare ---

    fun startDiffWithEntry(entry: FileEntry) {
        dismissDialog()
        val pending = _uiState.value.pendingCompareEntry
        if (pending == null) {
            _uiState.update { it.copy(pendingCompareEntry = entry) }
            toast("Marked '${entry.name}' — now pick a second file to compare")
            return
        }
        compareEntries(pending, entry)
        _uiState.update { it.copy(pendingCompareEntry = null) }
    }

    fun compareSelectedAcrossPanes() {
        dismissDialog()
        val leftSel = _uiState.value.leftPane.selectedEntries.firstOrNull { !it.isDirectory }
        val rightSel = _uiState.value.rightPane.selectedEntries.firstOrNull { !it.isDirectory }
        val fallbackLeft = _uiState.value.leftPane.entries.firstOrNull { !it.isDirectory && !it.isParentLink && it.name.endsWith(".json") }
        val fallbackRight = _uiState.value.rightPane.entries.firstOrNull { !it.isDirectory && !it.isParentLink && it.name.endsWith(".json") }

        val a = leftSel ?: fallbackLeft
        val b = rightSel ?: fallbackRight
        if (a != null && b != null) {
            compareEntries(a, b)
        } else {
            toast("Select 1 file in each pane (or use file menu → Compare)")
        }
    }

    fun compareEntries(left: FileEntry, right: FileEntry) {
        viewModelScope.launch {
            setBusy(true, "Computing diff...")
            val leftRes = repo.readText(left)
            val rightRes = repo.readText(right)
            if (leftRes.isSuccess && rightRes.isSuccess) {
                val report = DiffEngine.diff(
                    leftTitle = left.name,
                    leftPath = left.path,
                    leftContent = leftRes.getOrThrow(),
                    rightTitle = right.name,
                    rightPath = right.path,
                    rightContent = rightRes.getOrThrow()
                )
                _uiState.update { it.copy(activeOverlay = ActiveOverlay.Diff(report)) }
            } else {
                toast("Both files must be readable text files")
            }
            setBusy(false)
        }
    }

    // --- Recent Files & Utility ---

    private fun recordRecentFile(entry: FileEntry) {
        if (entry.isFromArchive || entry.isDirectory) return
        val item = RecentFileItem(name = entry.name, path = entry.path, category = entry.category)
        val updated = (listOf(item) + _uiState.value.recentFiles.filterNot { it.path == entry.path }).take(20)
        prefs.saveRecentFiles(updated)
        _uiState.update { it.copy(recentFiles = updated) }
    }

    fun openRecentFile(recent: RecentFileItem) {
        val file = File(recent.path)
        if (!file.exists()) {
            toast("File no longer exists")
            return
        }
        val entry = FileEntry(
            id = file.absolutePath,
            name = file.name,
            path = file.absolutePath,
            isDirectory = false,
            sizeBytes = file.length(),
            lastModified = file.lastModified(),
            category = FileRepository.classifyFile(file.name),
            mimeType = FileRepository.guessMimeType(file.name)
        )
        onEntryTap(_uiState.value.activePane, entry)
    }

    fun openDialog(dialog: ActiveDialog) {
        _uiState.update { it.copy(activeDialog = dialog) }
    }

    fun dismissDialog() {
        _uiState.update { it.copy(activeDialog = ActiveDialog.None) }
    }

    fun closeOverlay() {
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.None) }
    }

    // --- New Power Toolkit Overlays ---

    private suspend fun readEntryRawBytes(entry: FileEntry, maxBytes: Int = 8 * 1024 * 1024): Result<ByteArray> =
        repo.readHexPage(
            entry = entry,
            offset = 0L,
            length = maxBytes,
            useRoot = _uiState.value.rootModeEnabled,
            useShizuku = _uiState.value.shizukuModeEnabled
        ).map { it.second }

    fun openDexTools(entry: FileEntry) {
        dismissDialog()
        viewModelScope.launch {
            setBusy(true, "Loading DEX binary...")
            readEntryRawBytes(entry, 8 * 1024 * 1024)
                .onSuccess { bytes ->
                    _uiState.update { it.copy(activeOverlay = ActiveOverlay.DexTools(entry.path, entry.name, bytes)) }
                }
                .onFailure { toast("Cannot read DEX: ${it.message}") }
            setBusy(false)
        }
    }

    fun openArscEditor(entry: FileEntry) {
        dismissDialog()
        viewModelScope.launch {
            setBusy(true, "Parsing resources.arsc...")
            readEntryRawBytes(entry, 8 * 1024 * 1024)
                .onSuccess { bytes ->
                    _uiState.update { it.copy(activeOverlay = ActiveOverlay.ArscEditor(entry.path, entry.name, bytes)) }
                }
                .onFailure { toast("Cannot read ARSC: ${it.message}") }
            setBusy(false)
        }
    }

    fun openXmlOrAxml(entry: FileEntry) {
        dismissDialog()
        viewModelScope.launch {
            val raw = readEntryRawBytes(entry, 2 * 1024 * 1024).getOrNull()
            if (raw != null && com.example.data.AxmlCodec.isBinaryXml(raw)) {
                _uiState.update { it.copy(activeOverlay = ActiveOverlay.AxmlEditor(entry.path, entry.name, raw)) }
            } else {
                openInCodeEditor(entry)
            }
        }
    }

    fun openAxmlEditor(entry: FileEntry) {
        dismissDialog()
        viewModelScope.launch {
            setBusy(true, "Decoding AXML...")
            readEntryRawBytes(entry, 2 * 1024 * 1024)
                .onSuccess { bytes ->
                    _uiState.update { it.copy(activeOverlay = ActiveOverlay.AxmlEditor(entry.path, entry.name, bytes)) }
                }
                .onFailure { toast("Cannot read XML: ${it.message}") }
            setBusy(false)
        }
    }

    fun openSmaliStudio(entry: FileEntry? = null) {
        dismissDialog()
        if (entry == null) {
            _uiState.update {
                it.copy(activeOverlay = ActiveOverlay.SmaliStudio("Smali Studio", com.example.data.SmaliToolkit.SAMPLE_SMALI))
            }
            return
        }
        viewModelScope.launch {
            repo.readText(
                entry,
                useRoot = _uiState.value.rootModeEnabled,
                useShizuku = _uiState.value.shizukuModeEnabled
            ).onSuccess { text ->
                _uiState.update { it.copy(activeOverlay = ActiveOverlay.SmaliStudio(entry.name, text, entry.path)) }
            }.onFailure { toast("Cannot open Smali: ${it.message}") }
        }
    }

    fun openRemoteStorage() {
        dismissDialog()
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.RemoteStorage) }
    }

    fun openKeystoreManager() {
        dismissDialog()
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.KeystoreManager) }
    }

    fun openSamsungCsc() {
        dismissDialog()
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.SamsungCsc) }
    }

    fun openTermuxOverlay() {
        dismissDialog()
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.Termux) }
    }

    fun openDeviceInfo() {
        dismissDialog()
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.DeviceInfo) }
    }

    fun openLogObserver() {
        dismissDialog()
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.LogObserver) }
    }

    fun openRecycleBin() {
        dismissDialog()
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.RecycleBin) }
    }

    fun openDualDexFolder() {
        dismissDialog()
        val root = DualDexDirs.ensureStructure(getApplication())
        navigateTo(_uiState.value.activePane, VfsLocation.Local(root.absolutePath))
    }

    fun openAiWithCustomContext(label: String, body: String, autoPrompt: String? = null) {
        dismissDialog()
        _uiState.update {
            it.copy(
                aiContextLabel = label,
                aiContextBody = body.take(12_000),
                activeOverlay = ActiveOverlay.AiAssistant
            )
        }
        if (!autoPrompt.isNullOrBlank()) {
            sendAiPrompt(autoPrompt)
        }
    }

    fun installApk(entry: FileEntry) {
        dismissDialog()
        if (entry.isFromArchive || entry.isSaf || entry.isDirectory) {
            toast("Extract the APK to local storage before installing")
            return
        }
        val ctx = getApplication<Application>()
        val file = File(entry.path)
        if (!file.exists()) {
            toast("APK file not found: ${entry.name}")
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
        }.onFailure {
            toast("Cannot launch installer directly for this path. Copy to app storage or use Share.")
        }
    }

    fun batchOptimizeApks(entries: List<FileEntry>, stripSignatures: Boolean) {
        dismissDialog()
        val apks = entries.filter { !it.isDirectory && it.category == FileCategory.APK && !it.isFromArchive }
        if (apks.isEmpty()) {
            toast("No local APK files in selection")
            return
        }
        val loc = _uiState.value.focusedPane.location
        val outDir = if (loc is VfsLocation.Local && File(loc.path).canWrite()) File(loc.path) else repo.workspaceDir
        val suffix = if (stripSignatures) "_unsigned.apk" else "_optimized.apk"
        viewModelScope.launch {
            setBusy(true, if (stripSignatures) "Killing signatures (${apks.size} APKs)..." else "Optimizing ${apks.size} APKs...")
            var ok = 0
            var fail = 0
            for (apk in apks) {
                val src = File(apk.path)
                val destFile = File(outDir, "${src.nameWithoutExtension}$suffix")
                val res = ApkToolkit.optimizeAndRepack(apk.path, stripSignatures, destFile)
                if (res.isSuccess) ok++ else fail++
            }
            toast("Done: $ok succeeded${if (fail > 0) ", $fail failed" else ""}")
            clearSelection(_uiState.value.activePane)
            refreshBoth()
            setBusy(false)
        }
    }

    // --- DualDex AI (Gemini via Firebase AI Logic) ---

    fun openAiAssistant() {
        dismissDialog()
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.AiAssistant) }
    }

    fun openAiWithEntry(entry: FileEntry) {
        dismissDialog()
        viewModelScope.launch {
            val contextBody = if (entry.isDirectory) {
                val children = runCatching {
                    File(entry.path).listFiles()?.sortedBy { it.name }?.take(60)
                        ?.joinToString("\n") { f -> if (f.isDirectory) "[DIR] ${f.name}/" else "${f.name} (${f.length()} B)" }
                }.getOrNull().orEmpty()
                "Folder: ${entry.path}\nEntries:\n${children.ifBlank { "(empty or unreadable without Root/Shizuku)" }}"
            } else {
                val preview = repo.readText(
                    entry,
                    useRoot = _uiState.value.rootModeEnabled,
                    useShizuku = _uiState.value.shizukuModeEnabled
                ).getOrNull()?.take(12_000)
                if (preview != null) {
                    "File: ${entry.path}\nSize: ${entry.sizeBytes} bytes\nPermissions: ${entry.octalMode.ifEmpty { "n/a" }}\n---\n$preview"
                } else {
                    "Binary/unreadable file: ${entry.path}\nCategory: ${entry.category.name}\nSize: ${entry.sizeBytes} bytes\nPermissions: ${entry.octalMode.ifEmpty { "n/a" }}"
                }
            }
            _uiState.update {
                it.copy(
                    aiContextLabel = entry.name,
                    aiContextBody = contextBody,
                    activeOverlay = ActiveOverlay.AiAssistant
                )
            }
        }
    }

    fun openAiWithBatch(entries: List<FileEntry>) {
        dismissDialog()
        viewModelScope.launch {
            val sb = StringBuilder()
            sb.appendLine("Selected ${entries.size} item(s):")
            entries.take(30).forEach { e ->
                sb.appendLine("- ${if (e.isDirectory) "[DIR]" else "[FILE]"} ${e.path} (${e.sizeBytes} B)")
            }
            val textSamples = entries.filter { !it.isDirectory && FileRepository.isLikelyText(it.name) }.take(2)
            for (sample in textSamples) {
                val snippet = repo.readText(
                    sample,
                    useRoot = _uiState.value.rootModeEnabled,
                    useShizuku = _uiState.value.shizukuModeEnabled
                ).getOrNull()?.take(4_000)
                if (!snippet.isNullOrBlank()) {
                    sb.appendLine("\n--- Snippet: ${sample.name} ---")
                    sb.appendLine(snippet)
                }
            }
            _uiState.update {
                it.copy(
                    aiContextLabel = "${entries.size} selected items",
                    aiContextBody = sb.toString(),
                    activeOverlay = ActiveOverlay.AiAssistant
                )
            }
        }
    }

    fun clearAiContext() {
        _uiState.update { it.copy(aiContextLabel = null, aiContextBody = null) }
    }

    fun clearAiChat() {
        _uiState.update { it.copy(aiMessages = emptyList(), aiStreamingText = null) }
    }

    fun sendAiPrompt(userText: String) {
        val trimmed = userText.trim()
        if (trimmed.isEmpty() || _uiState.value.aiIsBusy) return
        val priorHistory = _uiState.value.aiMessages
        val activePath = (_uiState.value.focusedPane.location as? VfsLocation.Local)?.path
            ?: repo.workspaceDir.absolutePath
        val ctxBody = _uiState.value.aiContextBody

        val userMsg = AiChatMessage(
            id = "u_${System.currentTimeMillis()}",
            isUser = true,
            text = trimmed
        )
        _uiState.update {
            it.copy(
                aiMessages = it.aiMessages + userMsg,
                aiStreamingText = "",
                aiIsBusy = true
            )
        }

        val fullPrompt = buildString {
            appendLine("Active pane folder: $activePath")
            if (!ctxBody.isNullOrBlank()) {
                appendLine("Attached context:")
                appendLine(ctxBody)
                appendLine()
            }
            append(trimmed)
        }

        viewModelScope.launch {
            val result = AiAssistant.streamReply(
                history = priorHistory,
                userPrompt = fullPrompt,
                onChunk = { accumulated ->
                    _uiState.update { it.copy(aiStreamingText = accumulated) }
                }
            )
            result.onSuccess { (cleanText, actions) ->
                val modelMsg = AiChatMessage(
                    id = "m_${System.currentTimeMillis()}",
                    isUser = false,
                    text = cleanText,
                    actions = actions
                )
                _uiState.update {
                    it.copy(
                        aiMessages = it.aiMessages + modelMsg,
                        aiStreamingText = null,
                        aiIsBusy = false
                    )
                }
            }.onFailure { err ->
                val errMsg = AiChatMessage(
                    id = "e_${System.currentTimeMillis()}",
                    isUser = false,
                    text = err.message ?: "Failed to reach Gemini AI.",
                    isError = true
                )
                _uiState.update {
                    it.copy(
                        aiMessages = it.aiMessages + errMsg,
                        aiStreamingText = null,
                        aiIsBusy = false
                    )
                }
            }
        }
    }

    fun applyAiAction(messageId: String, action: AiProposedAction) {
        if (action.applied || action.dismissed) return
        val activePath = (_uiState.value.focusedPane.location as? VfsLocation.Local)?.path
            ?: repo.workspaceDir.absolutePath
        val useRoot = _uiState.value.rootModeEnabled
        val useShizuku = _uiState.value.shizukuModeEnabled
        val rootAvail = _uiState.value.rootAvailable

        viewModelScope.launch {
            val resMsg: String = runCatching {
                when (action.actionType) {
                    "create_file" -> {
                        val target = File(action.path.ifBlank { return@runCatching "Missing file path" })
                        if (target.parentFile?.exists() == true && target.parentFile?.canWrite() == true) {
                            target.writeText(action.content, Charsets.UTF_8)
                            "Created ${target.name}"
                        } else {
                            repo.writeText(target.absolutePath, null, action.content, useRoot, useShizuku)
                                .getOrThrow()
                            "Created ${target.name}"
                        }
                    }
                    "edit_file" -> {
                        val target = File(action.path.ifBlank { return@runCatching "Missing file path" })
                        if (target.exists() && target.canRead() && target.canWrite()) {
                            runCatching { target.copyTo(File("${target.absolutePath}.bak"), overwrite = true) }
                            target.writeText(action.content, Charsets.UTF_8)
                            "Updated ${target.name} (.bak saved)"
                        } else {
                            repo.writeText(target.absolutePath, null, action.content, useRoot, useShizuku)
                                .getOrThrow()
                            "Updated ${target.name}"
                        }
                    }
                    "create_folder" -> {
                        val target = File(action.path.ifBlank { return@runCatching "Missing folder path" })
                        val parent = target.parent ?: activePath
                        repo.createLocalFolder(parent, target.name, useRoot, useShizuku).getOrThrow()
                        "Created folder ${target.name}/"
                    }
                    "rename_file" -> {
                        val target = File(action.path.ifBlank { return@runCatching "Missing source path" })
                        if (action.newName.isBlank()) return@runCatching "Missing new_name"
                        val entry = FileEntry(
                            id = target.absolutePath,
                            name = target.name,
                            path = target.absolutePath,
                            isDirectory = target.isDirectory,
                            sizeBytes = if (target.isFile) target.length() else 0L,
                            lastModified = target.lastModified(),
                            category = FileRepository.classifyFile(target.name)
                        )
                        repo.renameEntry(entry, action.newName, useRoot, useShizuku).getOrThrow()
                        "Renamed to ${action.newName}"
                    }
                    "delete_file" -> {
                        val target = File(action.path.ifBlank { return@runCatching "Missing path" })
                        val entry = FileEntry(
                            id = target.absolutePath,
                            name = target.name,
                            path = target.absolutePath,
                            isDirectory = target.isDirectory,
                            sizeBytes = if (target.isFile) target.length() else 0L,
                            lastModified = target.lastModified(),
                            category = FileRepository.classifyFile(target.name)
                        )
                        repo.deleteEntries(listOf(entry), useRoot, useShizuku).getOrThrow()
                        "Deleted ${target.name}"
                    }
                    "patch_apk_sdk" -> {
                        val target = File(action.path.ifBlank { return@runCatching "Missing APK path" })
                        if (!target.exists()) return@runCatching "APK not found: ${target.path}"
                        val suffix = buildString {
                            if (action.targetSdk != null) append("_sdk${action.targetSdk}")
                            if (action.minSdk != null) append("_min${action.minSdk}")
                            append("_unsigned.apk")
                        }
                        val outDir = if (target.parentFile?.canWrite() == true) target.parentFile!! else File(activePath)
                        val destFile = File(outDir, "${target.nameWithoutExtension}$suffix")
                        val msg = ApkToolkit.patchApkSdkAndRepack(
                            apkPath = target.absolutePath,
                            newMinSdk = action.minSdk,
                            newTargetSdk = action.targetSdk,
                            destFile = destFile
                        ).getOrThrow()
                        // Open signer dialog right away so user can sign after stripping!
                        openApkSignDialog(destFile.absolutePath, destFile.name)
                        msg
                    }
                    "strip_apk_signature" -> {
                        val target = File(action.path.ifBlank { return@runCatching "Missing APK path" })
                        val outDir = if (target.parentFile?.canWrite() == true) target.parentFile!! else File(activePath)
                        val destFile = File(outDir, "${target.nameWithoutExtension}_unsigned.apk")
                        val rep = ApkToolkit.optimizeAndRepack(target.absolutePath, stripSignatures = true, destFile = destFile).getOrThrow()
                        "Stripped ${rep.strippedEntries} signature file(s) → ${rep.outputFile.name}"
                    }
                    "sign_apk" -> {
                        val target = File(action.path.ifBlank { return@runCatching "Missing APK path" })
                        if (!target.exists()) return@runCatching "APK not found: ${target.path}"
                        openApkSignDialog(target.absolutePath, target.name)
                        "Opened Signer dialog for ${target.name}"
                    }
                    "read_logcat" -> {
                        val backend = when {
                            useRoot && rootAvail -> ShellBackend.ROOT_SU
                            useShizuku && ShizukuManager.isReady() -> ShellBackend.SHIZUKU
                            else -> ShellBackend.LOCAL_SH
                        }
                        val out = TermuxHelper.runCommand("logcat -d -t 200 -v time", "/", backend, timeoutSec = 15L)
                        val filter = action.command.trim().lowercase()
                        val filtered = out.stdout.lineSequence()
                            .filter { filter.isEmpty() || it.lowercase().contains(filter) }
                            .toList()
                            .takeLast(120)
                            .joinToString("\n")
                        if (filtered.isNotBlank()) {
                            _uiState.update {
                                it.copy(
                                    aiContextLabel = "Logcat (${filter.ifBlank { "latest" }})",
                                    aiContextBody = filtered.take(10_000)
                                )
                            }
                            "Attached ${filtered.lines().size} logcat line(s) as context — ask me to fix the crash."
                        } else {
                            "No matching logcat lines found via ${backend.label}."
                        }
                    }
                    "run_command" -> {
                        val backend = when {
                            useRoot && rootAvail -> ShellBackend.ROOT_SU
                            useShizuku && ShizukuManager.isReady() -> ShellBackend.SHIZUKU
                            else -> ShellBackend.LOCAL_SH
                        }
                        val out = TermuxHelper.runCommand(action.command, activePath, backend)
                        val body = out.stdout.ifBlank { out.stderr }.take(240).trim()
                        if (out.isSuccess) {
                            "[${backend.label} ok] ${body.ifBlank { "exit 0" }}"
                        } else {
                            "[${backend.label} exit ${out.exitCode}] ${body.ifBlank { "failed" }}"
                        }
                    }
                    else -> "Unsupported action: ${action.actionType}"
                }
            }.getOrElse { err ->
                "Failed: ${err.message ?: "unknown error"}"
            }

            updateAiAction(messageId, action.id) {
                it.copy(applied = true, resultMessage = resMsg)
            }
            toast(resMsg)
            refreshBoth()
        }
    }

    fun dismissAiAction(messageId: String, actionId: String) {
        updateAiAction(messageId, actionId) { it.copy(dismissed = true) }
    }

    private fun updateAiAction(
        messageId: String,
        actionId: String,
        transform: (AiProposedAction) -> AiProposedAction
    ) {
        _uiState.update { state ->
            state.copy(
                aiMessages = state.aiMessages.map { msg ->
                    if (msg.id != messageId) msg
                    else msg.copy(actions = msg.actions.map { act -> if (act.id == actionId) transform(act) else act })
                }
            )
        }
    }

    fun compareActiveFolders() {
        dismissDialog()
        val leftLoc = _uiState.value.leftPane.location
        val rightLoc = _uiState.value.rightPane.location
        if (leftLoc !is VfsLocation.Local || rightLoc !is VfsLocation.Local) {
            toast("Switch both panes to local folders to compare directories")
            return
        }
        viewModelScope.launch {
            setBusy(true, "Comparing folders...")
            val leftFiles = File(leftLoc.path).listFiles()?.associateBy { it.name }.orEmpty()
            val rightFiles = File(rightLoc.path).listFiles()?.associateBy { it.name }.orEmpty()
            val allNames = (leftFiles.keys + rightFiles.keys).sorted()
            val items = allNames.map { name ->
                val l = leftFiles[name]
                val r = rightFiles[name]
                val status = when {
                    l != null && r == null -> "ONLY_LEFT"
                    l == null && r != null -> "ONLY_RIGHT"
                    l!!.isDirectory != r!!.isDirectory -> "DIFFERENT"
                    !l.isDirectory && l.length() != r.length() -> "DIFFERENT"
                    else -> "SAME"
                }
                FolderDiffItem(
                    relativePath = if ((l ?: r)?.isDirectory == true) "$name/" else name,
                    status = status,
                    leftSize = l?.takeIf { !it.isDirectory }?.length(),
                    rightSize = r?.takeIf { !it.isDirectory }?.length()
                )
            }
            _uiState.update {
                it.copy(
                    activeOverlay = ActiveOverlay.FolderDiff(
                        FolderDiffReport(
                            leftTitle = leftLoc.shortLabel(),
                            rightTitle = rightLoc.shortLabel(),
                            items = items
                        )
                    )
                )
            }
            setBusy(false)
        }
    }

    fun saveBytesToActivePane(bytes: ByteArray, fileName: String) {
        val loc = _uiState.value.focusedPane.location
        val dir = if (loc is VfsLocation.Local) File(loc.path) else repo.workspaceDir
        viewModelScope.launch {
            runCatching {
                val out = File(dir, fileName)
                out.writeBytes(bytes)
                out
            }.onSuccess {
                toast("Saved ${it.name} to ${dir.name}/")
                refreshBoth()
            }.onFailure { toast("Save failed: ${it.message}") }
        }
    }

    fun saveTextToActivePane(text: String, fileName: String) {
        saveBytesToActivePane(text.toByteArray(Charsets.UTF_8), fileName)
    }

    fun showToast(msg: String) = toast(msg)

    private fun setBusy(busy: Boolean, msg: String? = null) {
        _uiState.update { it.copy(isBusy = busy, busyMessage = msg) }
    }

    private fun updatePane(side: PaneSide, transform: (PaneState) -> PaneState) {
        _uiState.update { state ->
            if (side == PaneSide.LEFT) state.copy(leftPane = transform(state.leftPane))
            else state.copy(rightPane = transform(state.rightPane))
        }
    }

    override fun onCleared() {
        ShizukuManager.unregisterListeners()
        super.onCleared()
    }

    companion object {
        /**
         * Pure range-selection helper for MT Manager-style horizontal swipe-to-select.
         * Returns Pair(updatedSelectedIds, nextAnchorId).
         */
        fun computeSwipeSelection(
            entries: List<FileEntry>,
            currentSelected: Set<String>,
            lastSwipedId: String?,
            swipedEntryId: String
        ): Pair<Set<String>, String?> {
            val targetIdx = entries.indexOfFirst { it.id == swipedEntryId && !it.isParentLink }
            if (targetIdx == -1) return currentSelected to lastSwipedId

            if (swipedEntryId in currentSelected) {
                val next = currentSelected - swipedEntryId
                return next to if (lastSwipedId == swipedEntryId) null else lastSwipedId
            }

            if (lastSwipedId != null && lastSwipedId != swipedEntryId && lastSwipedId in currentSelected) {
                val anchorIdx = entries.indexOfFirst { it.id == lastSwipedId && !it.isParentLink }
                if (anchorIdx != -1) {
                    val range = minOf(anchorIdx, targetIdx)..maxOf(anchorIdx, targetIdx)
                    val rangeIds = entries.slice(range).filterNot { it.isParentLink }.map { it.id }
                    return (currentSelected + rangeIds) to swipedEntryId
                }
            }
            return (currentSelected + swipedEntryId) to swipedEntryId
        }
    }
}
