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
import com.example.data.AiChatSession
import com.example.data.AiProposedAction
import com.example.data.AiReasoningLevel
import com.example.data.AiSessionStore
import com.example.data.AiToolCall
import com.example.data.ApkInspector
import com.example.data.ApkToolkit
import com.example.data.ChecksumUtil
import com.example.data.DiffEngine
import com.example.data.DualDexDirs
import com.example.data.DualDexNotifications
import com.example.data.FileRepository
import com.example.data.KeystoreManager
import com.example.data.PreferencesStore
import com.example.data.RootShell
import com.example.data.SavedSafMount
import com.example.data.SevenZipReader
import com.example.data.ShellBackend
import com.example.data.ShizukuManager
import com.example.data.ShizukuStatus
import com.example.data.SplitApkConverter
import com.example.data.StorageAccessHelper
import com.example.data.SyntaxHighlighter
import com.example.data.TarArchiveReader
import com.example.data.TermuxHelper
import com.example.model.ActiveOverlay
import com.example.model.CodeLanguage
import com.example.model.BookmarkItem
import com.example.model.DexEntrySummary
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
import com.example.ui.theme.ThemeStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onCompletion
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
    data class DexPicker(
        val apkPath: String,
        val apkName: String,
        val dexEntries: List<DexEntrySummary>,
        val preselected: Set<String> = emptySet()
    ) : ActiveDialog()
    data class ApkUpdatedInstall(
        val apkFile: File,
        val bakFile: File?,
        val signed: Boolean,
        val savedToFallbackCopy: Boolean
    ) : ActiveDialog()
}

data class DualDexUiState(
    val leftPane: PaneState,
    val rightPane: PaneState,
    val activePane: PaneSide = PaneSide.LEFT,
    val splitMode: SplitMode = SplitMode.DUAL,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val themeStyle: ThemeStyle = ThemeStyle.DUALDEX,
    val mounts: List<StorageMount> = emptyList(),
    val bookmarks: List<BookmarkItem> = emptyList(),
    val recentFiles: List<RecentFileItem> = emptyList(),
    val safMounts: List<SavedSafMount> = emptyList(),
    val activeOverlay: ActiveOverlay = ActiveOverlay.None,
    val activeDialog: ActiveDialog = ActiveDialog.None,
    val searchResults: List<SearchResultItem> = emptyList(),
    val searchHistory: List<String> = emptyList(),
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
    val aiSessions: List<AiChatSession> = emptyList(),
    val activeAiSessionId: String = "",
    val aiMessages: List<AiChatMessage> = emptyList(),
    val aiStreamingText: String? = null,
    val aiStreamingStatus: String? = null,
    val aiIsBusy: Boolean = false,
    val aiReasoningLevel: AiReasoningLevel = AiReasoningLevel.SMART,
    val aiAutoContinue: Boolean = true,
    val aiAutoApplyAndContinue: Boolean = false,
    val aiContinueRound: Int = 0,
    val aiContextLabel: String? = null,
    val aiContextBody: String? = null,
    val lastExportedApkName: String? = null,
    val defaultKeystoreName: String? = null
) {
    val focusedPane: PaneState get() = if (activePane == PaneSide.LEFT) leftPane else rightPane
    val oppositePane: PaneState get() = if (activePane == PaneSide.LEFT) rightPane else leftPane
    val activeAiSessionTitle: String
        get() = aiSessions.firstOrNull { it.id == activeAiSessionId }?.title ?: "New Chat"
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
            themeStyle = prefs.loadThemeStyle(),
            bookmarks = prefs.loadBookmarks(),
            recentFiles = prefs.loadRecentFiles(),
            safMounts = prefs.loadSafMounts(),
            rootModeEnabled = prefs.loadRootMode(),
            shizukuModeEnabled = prefs.loadShizukuMode(),
            aiReasoningLevel = AiReasoningLevel.fromName(prefs.loadAiReasoningLevel()),
            aiAutoContinue = prefs.loadAiAutoContinue(),
            aiAutoApplyAndContinue = prefs.loadAiAutoApplyAndContinue(),
            defaultKeystoreName = prefs.loadDefaultKeystore(),
            searchHistory = prefs.loadSearchHistory()
        )
    )
    val uiState: StateFlow<DualDexUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    private val aiSessionsFile = File(application.filesDir, "ai_chat_sessions.json")
    private var aiAgentJob: Job? = null

    private val overlayBackStack = ArrayDeque<ActiveOverlay>()

    private fun pushCurrentOverlayIfNeeded() {
        val current = _uiState.value.activeOverlay
        if (current !is ActiveOverlay.None && overlayBackStack.lastOrNull() != current) {
            overlayBackStack.addLast(current)
            if (overlayBackStack.size > 12) overlayBackStack.removeFirst()
        }
    }

    private fun replaceOverlay(next: ActiveOverlay, pushCurrent: Boolean = false) {
        if (pushCurrent) {
            val current = _uiState.value.activeOverlay
            if (current !is ActiveOverlay.None && current != next && overlayBackStack.lastOrNull() != current) {
                overlayBackStack.addLast(current)
                if (overlayBackStack.size > 12) overlayBackStack.removeFirst()
            }
        } else {
            overlayBackStack.clear()
        }
        _uiState.update { it.copy(activeOverlay = next) }
    }

    init {
        DualDexNotifications.ensureChannels(application)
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
            val loadedSessions = AiSessionStore.loadSessions(aiSessionsFile)
            val initialSessions = loadedSessions.ifEmpty { listOf(AiSessionStore.createEmptySession()) }
            val activeSession = initialSessions.first()
            _uiState.update {
                it.copy(
                    mounts = mounts,
                    bookmarks = savedBookmarks,
                    rootAvailable = hasRoot,
                    aiSessions = initialSessions,
                    activeAiSessionId = activeSession.id,
                    aiMessages = activeSession.messages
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

    fun setThemeStyle(style: ThemeStyle) {
        prefs.saveThemeStyle(style)
        _uiState.update { it.copy(themeStyle = style) }
        toast("Style: ${style.label}")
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
        val resolvedLocation = if (
            location is VfsLocation.Local &&
            StorageAccessHelper.isScopedAndroidRestrictedPath(location.path) &&
            !(_uiState.value.shizukuModeEnabled && ShizukuManager.isReady())
        ) {
            val matchedSaf = _uiState.value.mounts.firstOrNull { m ->
                m.isSafMount &&
                    m.location is VfsLocation.Saf &&
                    m.label.isNotBlank() &&
                    location.path.replace('\\', '/').contains(m.label.trim('/'), ignoreCase = true)
            }?.location
            matchedSaf ?: location
        } else {
            location
        }
        updatePane(side) { pane ->
            val newHistory = if (pushHistory && pane.location != resolvedLocation) {
                (pane.historyBack + pane.location).takeLast(20)
            } else {
                pane.historyBack
            }
            pane.copy(
                location = resolvedLocation,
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
                if (!entry.isSaf) {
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
                errors.isNotEmpty() && recycledCount == 0 && deletedCount == 0 -> {
                    val err = errors.first()
                    toast(err)
                    DualDexNotifications.notifyComplete(ctx, DualDexNotifications.NOTIF_DELETE, "Delete Failed", err, isError = true)
                }
                recycledCount > 0 && deletedCount > 0 -> {
                    val msg = "Recycled $recycledCount · Deleted $deletedCount item(s)"
                    toast(msg)
                    DualDexNotifications.notifyComplete(ctx, DualDexNotifications.NOTIF_DELETE, "Delete Complete", msg)
                }
                recycledCount > 0 -> {
                    val msg = "Moved $recycledCount item(s) to DualDex/.recycle (7d)"
                    toast(msg)
                    DualDexNotifications.notifyComplete(ctx, DualDexNotifications.NOTIF_DELETE, "Moved to Recycle Bin", msg)
                }
                else -> {
                    val msg = "Deleted $deletedCount item(s)"
                    toast(msg)
                    DualDexNotifications.notifyComplete(ctx, DualDexNotifications.NOTIF_DELETE, "Delete Complete", msg)
                }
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
        val ctx = getApplication<Application>()
        val verb = if (move) "Moving" else "Copying"
        val doneVerb = if (move) "Moved" else "Copied"
        viewModelScope.launch {
            setBusy(true, "$verb ${entries.size} item(s)...")
            DualDexNotifications.notifyProgress(
                ctx,
                DualDexNotifications.NOTIF_COPY_MOVE,
                "$verb ${entries.size} item(s)",
                "→ ${destLocation.shortLabel()}"
            )
            repo.copyOrMoveEntries(
                entries,
                destLocation,
                move,
                useRoot = _uiState.value.rootModeEnabled,
                useShizuku = _uiState.value.shizukuModeEnabled
            )
                .onSuccess { count ->
                    val msg = "$doneVerb $count item(s) → ${destLocation.shortLabel()}"
                    toast(msg)
                    DualDexNotifications.notifyComplete(ctx, DualDexNotifications.NOTIF_COPY_MOVE, "$doneVerb Complete", msg)
                    clearSelection(srcSide)
                    refreshBoth()
                }
                .onFailure {
                    val err = it.message ?: "Transfer failed"
                    toast(err)
                    DualDexNotifications.notifyComplete(ctx, DualDexNotifications.NOTIF_COPY_MOVE, "$doneVerb Failed", err, isError = true)
                }
            setBusy(false)
        }
    }

    fun compressEntries(entries: List<FileEntry>, zipName: String) {
        val loc = _uiState.value.focusedPane.location
        if (loc !is VfsLocation.Local) {
            toast("Switch to a local folder to create archives")
            return
        }
        val ctx = getApplication<Application>()
        val finalName = if (zipName.endsWith(".zip", ignoreCase = true)) zipName.trim() else "${zipName.trim()}.zip"
        val destPath = File(loc.path, finalName).absolutePath
        dismissDialog()
        viewModelScope.launch {
            setBusy(true, "Compressing $finalName...")
            DualDexNotifications.notifyProgress(ctx, DualDexNotifications.NOTIF_ARCHIVE, "Compressing", finalName)
            repo.compressToZip(entries, destPath)
                .onSuccess {
                    val msg = "Created archive: ${it.name}"
                    toast(msg)
                    DualDexNotifications.notifyComplete(ctx, DualDexNotifications.NOTIF_ARCHIVE, "Archive Created", msg)
                    clearSelection(_uiState.value.activePane)
                    refreshBoth()
                }
                .onFailure {
                    val err = it.message ?: "Compression failed"
                    toast(err)
                    DualDexNotifications.notifyComplete(ctx, DualDexNotifications.NOTIF_ARCHIVE, "Compression Failed", err, isError = true)
                }
            setBusy(false)
        }
    }

    fun extractArchive(entry: FileEntry, toOpposite: Boolean) {
        val targetLoc = if (toOpposite) _uiState.value.oppositePane.location else _uiState.value.focusedPane.location
        if (targetLoc !is VfsLocation.Local) {
            toast("Extract destination must be a local folder")
            return
        }
        val ctx = getApplication<Application>()
        val baseDir = File(targetLoc.path, File(entry.path).nameWithoutExtension)
        dismissDialog()
        viewModelScope.launch {
            setBusy(true, "Extracting ${entry.name}...")
            DualDexNotifications.notifyProgress(ctx, DualDexNotifications.NOTIF_ARCHIVE, "Extracting", entry.name)
            repo.extractFullArchive(entry.path, baseDir)
                .onSuccess { count ->
                    val msg = "Extracted $count files to ${baseDir.name}/"
                    toast(msg)
                    DualDexNotifications.notifyComplete(ctx, DualDexNotifications.NOTIF_ARCHIVE, "Extraction Complete", msg)
                    refreshBoth()
                }
                .onFailure {
                    val err = it.message ?: "Extraction failed"
                    toast(err)
                    DualDexNotifications.notifyComplete(ctx, DualDexNotifications.NOTIF_ARCHIVE, "Extraction Failed", err, isError = true)
                }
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
                    val isZipWritableArchive = entry.isFromArchive &&
                        entry.archivePath != null &&
                        !SevenZipReader.isSevenZip(entry.archivePath) &&
                        !TarArchiveReader.isTarOrGzip(entry.archivePath)
                    val needsPriv = !entry.isFromArchive && !entry.isSaf && !entry.isWritable
                    val hasPriv = (useRoot && rootAvail) || shizukuReady
                    val readOnly = (entry.isFromArchive && !isZipWritableArchive) || (needsPriv && !hasPriv)
                    val canonicalSource = if (entry.isFromArchive && entry.archivePath != null) {
                        "${entry.archivePath}!/${entry.archiveEntryPath ?: entry.name}"
                    } else {
                        entry.path
                    }
                    _uiState.update {
                        it.copy(
                            activeOverlay = ActiveOverlay.Editor(
                                EditorDocument(
                                    title = entry.name,
                                    sourcePath = canonicalSource,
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
        if (ov.doc.isArchiveEntry && ov.doc.archivePath != null) {
            saveEditorToArchive(signApk = false, closeAfter = false)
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
                    toast(if (ov.doc.requiresRootSave) "Saved ${ov.doc.title} via Root (.bak updated)" else "Saved ${ov.doc.title} (.bak updated)")
                    refreshBoth()
                }
                .onFailure { toast("Save failed: ${it.message}") }
        }
    }

    fun saveEditorToArchive(signApk: Boolean, closeAfter: Boolean = false) {
        val ov = _uiState.value.activeOverlay as? ActiveOverlay.Editor ?: return
        val archivePath = ov.doc.archivePath ?: run {
            saveEditorDocument()
            return
        }
        val entryPath = ov.doc.archiveEntryPath ?: ov.doc.title
        val updatedContent = ov.doc.content
        saveArchiveEntryBytes(
            archivePath = archivePath,
            entryPath = entryPath,
            bytes = updatedContent.toByteArray(Charsets.UTF_8),
            signApk = signApk,
            closeAfter = closeAfter,
            onArchiveSuccess = {
                _uiState.update { state ->
                    val cur = state.activeOverlay as? ActiveOverlay.Editor ?: return@update state
                    state.copy(
                        activeOverlay = ActiveOverlay.Editor(
                            cur.doc.copy(
                                originalContent = updatedContent,
                                lastSavedAt = System.currentTimeMillis()
                            )
                        )
                    )
                }
            }
        )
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
                    val isZipWritableArchive = entry.isFromArchive &&
                        entry.archivePath != null &&
                        !SevenZipReader.isSevenZip(entry.archivePath) &&
                        !TarArchiveReader.isTarOrGzip(entry.archivePath)
                    val ro = (entry.isFromArchive && !isZipWritableArchive) ||
                        entry.isSaf ||
                        (!entry.isWritable && !(useRoot && rootAvail) && !shizukuReady)
                    val canonicalSource = if (entry.isFromArchive && entry.archivePath != null) {
                        "${entry.archivePath}!/${entry.archiveEntryPath ?: entry.name}"
                    } else {
                        entry.path
                    }
                    pushCurrentOverlayIfNeeded()
                    _uiState.update {
                        it.copy(
                            activeOverlay = ActiveOverlay.Hex(
                                HexDocument(
                                    title = entry.name,
                                    sourcePath = canonicalSource,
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
        if (ov.doc.isArchiveEntry && ov.doc.archivePath != null) {
            saveHexToArchive(signApk = false, closeAfter = false)
            return
        }
        viewModelScope.launch {
            repo.applyHexPatches(
                ov.doc.sourcePath,
                ov.doc.modifiedOffsets,
                useRoot = _uiState.value.rootModeEnabled,
                useShizuku = _uiState.value.shizukuModeEnabled
            )
                .onSuccess {
                    toast("Patched ${ov.doc.modifiedOffsets.size} byte(s) in ${ov.doc.title} (.bak updated)")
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

    fun saveHexToArchive(signApk: Boolean, closeAfter: Boolean = false) {
        val ov = _uiState.value.activeOverlay as? ActiveOverlay.Hex ?: return
        val doc = ov.doc
        val archivePath = doc.archivePath ?: run {
            saveHexDocument()
            return
        }
        val entryPath = doc.archiveEntryPath ?: doc.title
        val patches = doc.modifiedOffsets.toMap()
        if (patches.isEmpty()) return
        viewModelScope.launch {
            setBusy(true, if (signApk) "Updating & signing APK..." else "Updating archive entry...")
            val fullBytesRes = ApkToolkit.extractEntry(archivePath, entryPath, maxBytes = 64 * 1024 * 1024)
            if (fullBytesRes.isFailure) {
                setBusy(false)
                toast("Cannot read entry bytes: ${fullBytesRes.exceptionOrNull()?.message}")
                return@launch
            }
            val patched = fullBytesRes.getOrThrow().copyOf()
            patches.forEach { (off, b) ->
                val idx = off.toInt()
                if (idx in patched.indices) patched[idx] = b
            }
            saveArchiveEntryBytesInternal(
                archivePath = archivePath,
                entryPath = entryPath,
                bytes = patched,
                signApk = signApk,
                closeAfter = closeAfter,
                onArchiveSuccess = {
                    val refreshedStart = doc.pageOffset.toInt().coerceIn(0, patched.size)
                    val refreshedEnd = (refreshedStart + doc.pageSize).coerceAtMost(patched.size)
                    _uiState.update { state ->
                        val cur = state.activeOverlay as? ActiveOverlay.Hex ?: return@update state
                        state.copy(
                            activeOverlay = ActiveOverlay.Hex(
                                cur.doc.copy(
                                    bytes = patched.copyOfRange(refreshedStart, refreshedEnd),
                                    modifiedOffsets = emptyMap(),
                                    undoEdits = emptyList()
                                )
                            )
                        )
                    }
                }
            )
            setBusy(false)
        }
    }

    fun saveArchiveEntryBytes(
        archivePath: String,
        entryPath: String,
        bytes: ByteArray,
        signApk: Boolean,
        closeAfter: Boolean = false,
        onArchiveSuccess: (() -> Unit)? = null
    ) {
        viewModelScope.launch {
            setBusy(true, if (signApk) "Updating & signing APK (v1+v2+v3)..." else "Repacking archive & .bak...")
            saveArchiveEntryBytesInternal(archivePath, entryPath, bytes, signApk, closeAfter, onArchiveSuccess)
            setBusy(false)
        }
    }

    private suspend fun saveArchiveEntryBytesInternal(
        archivePath: String,
        entryPath: String,
        bytes: ByteArray,
        signApk: Boolean,
        closeAfter: Boolean,
        onArchiveSuccess: (() -> Unit)? = null
    ) {
        val ctx = getApplication<Application>()
        val fallbackDir = DualDexDirs.apksDir(ctx)
        ApkToolkit.updateApkEntriesInPlace(
            context = ctx,
            archivePath = archivePath,
            replacements = mapOf(entryPath to bytes),
            signApk = signApk,
            fallbackDir = fallbackDir,
            useRoot = _uiState.value.rootModeEnabled,
            useShizuku = _uiState.value.shizukuModeEnabled
        ).onSuccess { rep ->
            onArchiveSuccess?.invoke()
            if (closeAfter && _uiState.value.activeOverlay !is ActiveOverlay.None) {
                closeOverlay()
            }
            refreshBoth()
            val isApk = rep.outputApk.name.endsWith(".apk", ignoreCase = true) ||
                SplitApkConverter.isSplitBundle(rep.outputApk.name)
            if (isApk) {
                _uiState.update {
                    it.copy(
                        lastExportedApkName = rep.outputApk.name,
                        activeDialog = ActiveDialog.ApkUpdatedInstall(
                            apkFile = rep.outputApk,
                            bakFile = rep.bakFile,
                            signed = rep.signed,
                            savedToFallbackCopy = rep.savedToFallbackCopy
                        )
                    )
                }
            } else {
                val bakNote = rep.bakFile?.let { " (${it.name} updated)" }.orEmpty()
                toast("Updated $entryPath in ${rep.outputApk.name}$bakNote")
            }
        }.onFailure { err ->
            toast("Archive update failed: ${err.message}")
        }
    }

    // --- Overlays: APK Inspector & Installed Apps ---

    fun inspectApk(apkPath: String, isInstalled: Boolean = false) {
        dismissDialog()
        viewModelScope.launch {
            setBusy(true, "Inspecting APK & DEX headers...")
            runCatching { ApkInspector.inspectApkFile(getApplication(), apkPath, isInstalled) }
                .onSuccess { details ->
                    replaceOverlay(ActiveOverlay.Apk(details), pushCurrent = true)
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
                    overlayBackStack.clear()
                    _uiState.update {
                        it.copy(
                            activeOverlay = ActiveOverlay.InstalledApps(apps),
                            lastExportedApkName = null
                        )
                    }
                }
                .onFailure { toast("Failed to query apps: ${it.message}") }
            setBusy(false)
        }
    }

    fun copyApkToActivePane(app: InstalledAppSummary) {
        val ctx = getApplication<Application>()
        val destDir = DualDexDirs.apksDir(ctx)
        val fileName = "${app.packageName}_${app.versionName}.apk".replace(" ", "_")
        viewModelScope.launch {
            setBusy(true, "Exporting APK to DualDex/apks/...")
            DualDexNotifications.notifyProgress(ctx, DualDexNotifications.NOTIF_EXPORT_APK, "Exporting APK", fileName)
            repo.copyExternalApkToDir(app.apkPath, fileName, destDir)
                .onSuccess { dst ->
                    val msg = "Saved ${dst.name} → DualDex/apks/"
                    _uiState.update { it.copy(lastExportedApkName = dst.name) }
                    toast(msg)
                    DualDexNotifications.notifyComplete(ctx, DualDexNotifications.NOTIF_EXPORT_APK, "APK Exported", msg)
                    refreshBoth()
                }
                .onFailure {
                    val err = "APK copy failed: ${it.message}"
                    toast(err)
                    DualDexNotifications.notifyComplete(ctx, DualDexNotifications.NOTIF_EXPORT_APK, "APK Export Failed", err, isError = true)
                }
            setBusy(false)
        }
    }

    fun openExtractedApksFolder() {
        dismissDialog()
        overlayBackStack.clear()
        val apksDir = DualDexDirs.apksDir(getApplication())
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.None,
                lastExportedApkName = null
            )
        }
        navigateTo(_uiState.value.activePane, VfsLocation.Local(apksDir.absolutePath))
    }

    fun browseApkContents(apkPath: String) {
        overlayBackStack.clear()
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.None, lastExportedApkName = null) }
        navigateTo(_uiState.value.activePane, VfsLocation.Archive(apkPath, ""))
    }

    fun openApkDex(
        apkPath: String,
        preferredDex: String = "classes.dex",
        askPickerIfMulti: Boolean = true
    ) {
        dismissDialog()
        viewModelScope.launch {
            setBusy(true, "Scanning DEX entries...")
            val dexDetails = ApkToolkit.listDexEntryDetails(apkPath)
            if (dexDetails.isEmpty()) {
                setBusy(false)
                toast("No classes*.dex found inside APK")
                return@launch
            }
            if (askPickerIfMulti && dexDetails.size > 1) {
                setBusy(false)
                openDialog(
                    ActiveDialog.DexPicker(
                        apkPath = apkPath,
                        apkName = File(apkPath).name,
                        dexEntries = dexDetails
                    )
                )
                return@launch
            }
            val dexNames = dexDetails.map { it.name }
            val targetDex = if (preferredDex in dexNames) preferredDex else dexNames.first()
            openApkDexSelectionInternal(apkPath, listOf(targetDex), dexNames)
        }
    }

    fun openApkDexSelection(apkPath: String, selectedDexNames: List<String>) {
        dismissDialog()
        if (selectedDexNames.isEmpty()) return
        viewModelScope.launch {
            setBusy(
                true,
                if (selectedDexNames.size == 1) "Opening ${selectedDexNames.first()}..."
                else "Loading ${selectedDexNames.size} DEX files..."
            )
            val allNames = ApkToolkit.listDexEntries(apkPath)
            openApkDexSelectionInternal(apkPath, selectedDexNames, allNames)
        }
    }

    fun reopenApkDexPicker(apkPath: String, currentLoadedNames: List<String>) {
        viewModelScope.launch {
            setBusy(true, "Loading DEX list...")
            val dexDetails = ApkToolkit.listDexEntryDetails(apkPath)
            setBusy(false)
            if (dexDetails.isEmpty()) {
                toast("No DEX entries found in APK")
                return@launch
            }
            openDialog(
                ActiveDialog.DexPicker(
                    apkPath = apkPath,
                    apkName = File(apkPath).name,
                    dexEntries = dexDetails,
                    preselected = currentLoadedNames.toSet()
                )
            )
        }
    }

    private suspend fun openApkDexSelectionInternal(
        apkPath: String,
        selectedDexNames: List<String>,
        allDexNames: List<String>
    ) {
        ApkToolkit.extractDexEntries(apkPath, selectedDexNames)
            .onSuccess { slices ->
                val primary = slices.first()
                val label = if (slices.size == 1) primary.name else "${slices.size} DEX files"
                replaceOverlay(
                    ActiveOverlay.DexTools(
                        sourcePath = "$apkPath!/$label",
                        fileName = primary.name,
                        bytes = primary.bytes,
                        multiDexEntries = slices,
                        availableApkDexNames = allDexNames,
                        apkPath = apkPath
                    ),
                    pushCurrent = _uiState.value.activeOverlay !is ActiveOverlay.DexTools
                )
            }
            .onFailure { toast("Cannot open DEX inside APK: ${it.message}") }
        setBusy(false)
    }

    private suspend fun resolveEffectiveApkPath(apkOrBundlePath: String): String {
        if (SplitApkConverter.isSplitBundle(apkOrBundlePath) && !apkOrBundlePath.contains("!/")) {
            val baseEntry = SplitApkConverter.inspectBundle(File(apkOrBundlePath)).getOrNull()?.baseApkEntry
            if (!baseEntry.isNullOrBlank()) {
                return "$apkOrBundlePath!/$baseEntry"
            }
        }
        return apkOrBundlePath
    }

    fun openApkArsc(apkPath: String) {
        dismissDialog()
        viewModelScope.launch {
            setBusy(true, "Parsing resources.arsc...")
            val targetApk = resolveEffectiveApkPath(apkPath)
            ApkToolkit.extractEntry(
                apkPath = targetApk,
                entryName = "resources.arsc",
                useRoot = _uiState.value.rootModeEnabled,
                useShizuku = _uiState.value.shizukuModeEnabled
            )
                .onSuccess { bytes ->
                    replaceOverlay(
                        ActiveOverlay.ArscEditor(
                            sourcePath = "$targetApk!/resources.arsc",
                            fileName = "resources.arsc",
                            bytes = bytes
                        ),
                        pushCurrent = true
                    )
                }
                .onFailure { toast("Cannot open resources.arsc: ${it.message}") }
            setBusy(false)
        }
    }

    fun openApkManifest(apkPath: String) {
        dismissDialog()
        viewModelScope.launch {
            setBusy(true, "Decoding AndroidManifest.xml...")
            val targetApk = resolveEffectiveApkPath(apkPath)
            ApkToolkit.extractEntry(
                apkPath = targetApk,
                entryName = "AndroidManifest.xml",
                maxBytes = 4 * 1024 * 1024,
                useRoot = _uiState.value.rootModeEnabled,
                useShizuku = _uiState.value.shizukuModeEnabled
            )
                .onSuccess { bytes ->
                    replaceOverlay(
                        ActiveOverlay.AxmlEditor(
                            sourcePath = "$targetApk!/AndroidManifest.xml",
                            fileName = "AndroidManifest.xml",
                            bytes = bytes
                        ),
                        pushCurrent = true
                    )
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
            setBusy(true, "Aligning & signing APK (v1 + v2 + v3)...")
            ApkToolkit.signApkV1WithKeystore(
                apkPath = apkPath,
                keystoreFile = keystore,
                storePassword = storePassword,
                alias = alias.takeIf { it.isNotBlank() },
                destFile = destFile
            ).onSuccess { rep ->
                toast("Signed ${rep.outputFile.name} [${rep.aliasUsed}] (v1+v2+v3 SHA-256)")
                refreshBoth()
            }.onFailure { toast("Sign failed: ${it.message}") }
            setBusy(false)
        }
    }

    fun setDefaultKeystore(fileName: String?) {
        prefs.saveDefaultKeystore(fileName)
        _uiState.update { it.copy(defaultKeystoreName = fileName) }
    }

    fun signApkWithTempKey(apkPath: String, outputName: String) {
        dismissDialog()
        val ctx = getApplication<Application>()
        val loc = _uiState.value.focusedPane.location
        val outDir = if (loc is VfsLocation.Local && File(loc.path).canWrite()) File(loc.path) else repo.workspaceDir
        val safeName = if (outputName.endsWith(".apk", ignoreCase = true)) outputName else "$outputName.apk"
        val destFile = File(outDir, safeName)
        viewModelScope.launch {
            setBusy(true, "Generating temp key & signing (v1+v2+v3)...")
            KeystoreManager.generateOrGetTempKey(ctx)
                .onSuccess { ks ->
                    ApkToolkit.signApkV1WithKeystore(
                        apkPath = apkPath,
                        keystoreFile = ks,
                        storePassword = KeystoreManager.TEMP_KEY_PASSWORD,
                        alias = KeystoreManager.TEMP_KEY_ALIAS,
                        destFile = destFile
                    ).onSuccess { rep ->
                        toast("Signed ${rep.outputFile.name} with Temp Key (v1+v2+v3)")
                        refreshBoth()
                    }.onFailure { toast("Temp sign failed: ${it.message}") }
                }
                .onFailure { toast("Temp key failed: ${it.message}") }
            setBusy(false)
        }
    }

    fun restoreFromBak(entry: FileEntry) {
        dismissDialog()
        val src = File(entry.path)
        val bakFile = if (FileRepository.isBakFile(src.name)) src else FileRepository.bakFileFor(src)
        viewModelScope.launch {
            FileRepository.restoreFromBak(bakFile)
                .onSuccess { target ->
                    toast("Restored ${target.name} from ${bakFile.name}")
                    refreshBoth()
                }
                .onFailure { toast("Restore failed: ${it.message}") }
        }
    }

    fun swapWithBak(entry: FileEntry) {
        dismissDialog()
        val file = File(entry.path)
        viewModelScope.launch {
            FileRepository.swapWithBak(file)
                .onSuccess { (orig, bak) ->
                    toast("Swapped ${orig.name} ⇄ ${bak.name}")
                    refreshBoth()
                }
                .onFailure { toast("Swap failed: ${it.message}") }
        }
    }

    fun compareWithBak(path: String) {
        dismissDialog()
        val file = File(path)
        val isBak = FileRepository.isBakFile(file.name)
        val orig = if (isBak) FileRepository.bakTargetFor(file) else file
        val bak = if (isBak) file else FileRepository.bakFileFor(file)
        if (!orig.exists() || !bak.exists()) {
            toast("Both ${orig.name} and ${bak.name} are required to compare")
            return
        }
        val origEntry = FileEntry(
            id = orig.absolutePath, name = orig.name, path = orig.absolutePath,
            isDirectory = false, sizeBytes = orig.length(), lastModified = orig.lastModified(),
            category = FileRepository.classifyFile(orig.name)
        )
        val bakEntry = FileEntry(
            id = bak.absolutePath, name = bak.name, path = bak.absolutePath,
            isDirectory = false, sizeBytes = bak.length(), lastModified = bak.lastModified(),
            category = FileRepository.classifyFile(bak.name)
        )
        compareEntries(bakEntry, origEntry)
    }

    fun restoreBakByPath(sourcePath: String) {
        val file = File(sourcePath)
        val bak = if (FileRepository.isBakFile(file.name)) file else FileRepository.bakFileFor(file)
        if (!bak.exists()) {
            toast("No backup found: ${bak.name}")
            return
        }
        viewModelScope.launch {
            FileRepository.restoreFromBak(bak)
                .onSuccess { target ->
                    toast("Restored ${target.name} from .bak")
                    refreshBoth()
                    closeOverlay()
                }
                .onFailure { toast("Restore failed: ${it.message}") }
        }
    }

    fun openSmaliCodeSnippet(title: String, smaliCode: String) {
        replaceOverlay(ActiveOverlay.SmaliStudio(title, smaliCode, null), pushCurrent = true)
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

    private var searchJob: Job? = null

    fun openSearchOverlay() {
        dismissDialog()
        searchJob?.cancel()
        searchJob = null
        _uiState.update {
            it.copy(
                searchResults = emptyList(),
                isSearching = false,
                activeOverlay = ActiveOverlay.Search(it.focusedPane.location)
            )
        }
    }

    fun cancelSearch() {
        searchJob?.cancel()
        searchJob = null
        _uiState.update { it.copy(isSearching = false) }
    }

    fun executeSearch(
        query: String,
        searchContent: Boolean,
        useRegex: Boolean,
        caseSensitive: Boolean,
        includeArchives: Boolean,
        scope: String = "CURRENT",
        includeDeepBinary: Boolean = true,
        recordHistory: Boolean = false
    ) {
        val state = _uiState.value
        val ov = state.activeOverlay as? ActiveOverlay.Search ?: return
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(searchResults = emptyList(), isSearching = false) }
            return
        }
        if (recordHistory) {
            recordSearchHistory(trimmed)
        }
        val roots = when (scope) {
            "BOTH" -> listOf(state.leftPane.location, state.rightPane.location)
            "INTERNAL" -> {
                val extRoot = android.os.Environment.getExternalStorageDirectory()
                listOf(VfsLocation.Local(extRoot.absolutePath))
            }
            else -> listOf(ov.rootLocation)
        }
        val shellBackend = when {
            state.rootAvailable && state.rootModeEnabled -> ShellBackend.ROOT_SU
            state.shizukuModeEnabled &&
                (state.shizukuStatus == ShizukuStatus.CONNECTED_SHELL ||
                    state.shizukuStatus == ShizukuStatus.CONNECTED_ROOT) -> ShellBackend.SHIZUKU
            else -> null
        }
        _uiState.update { it.copy(searchResults = emptyList(), isSearching = true) }
        searchJob = viewModelScope.launch {
            repo.searchStreaming(
                roots = roots,
                query = trimmed,
                searchContent = searchContent,
                useRegex = useRegex,
                caseSensitive = caseSensitive,
                includeArchives = includeArchives,
                includeDeepBinary = includeDeepBinary,
                shellBackend = shellBackend,
                maxResults = 500
            )
                .catch { err ->
                    if (err !is CancellationException) {
                        toast("Search error: ${err.message}")
                    }
                }
                .onCompletion {
                    _uiState.update { it.copy(isSearching = false) }
                }
                .collect { partial ->
                    _uiState.update { it.copy(searchResults = partial) }
                }
        }
    }

    fun recordSearchHistory(query: String) {
        val q = query.trim()
        if (q.length < 2) return
        val updated = (listOf(q) + _uiState.value.searchHistory.filterNot { it == q }).take(10)
        prefs.saveSearchHistory(updated)
        _uiState.update { it.copy(searchHistory = updated) }
    }

    fun clearSearchHistory() {
        prefs.saveSearchHistory(emptyList())
        _uiState.update { it.copy(searchHistory = emptyList()) }
    }

    fun jumpToSearchResultFolder(item: SearchResultItem) {
        cancelSearch()
        val activeSide = _uiState.value.activePane
        overlayBackStack.clear()
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.None, lastExportedApkName = null) }
        val target = when {
            item.isInsideArchive && item.archivePath != null -> {
                val innerParent = item.archiveEntryPath
                    ?.trimEnd('/')
                    ?.substringBeforeLast('/', "")
                    ?: ""
                VfsLocation.Archive(item.archivePath, innerParent)
            }
            item.isDirectory -> VfsLocation.Local(item.path)
            else -> VfsLocation.Local(item.parentPath)
        }
        navigateTo(activeSide, target)
    }

    fun openSearchResult(item: SearchResultItem) {
        cancelSearch()
        val activeSide = _uiState.value.activePane
        if (item.isDirectory && !item.isInsideArchive) {
            overlayBackStack.clear()
            _uiState.update { it.copy(activeOverlay = ActiveOverlay.None, lastExportedApkName = null) }
            navigateTo(activeSide, VfsLocation.Local(item.path))
            return
        }
        if (item.isInsideArchive && item.archivePath != null && !item.isDirectory) {
            val ep = item.archiveEntryPath ?: item.path
            when {
                ep.endsWith(".dex", ignoreCase = true) -> {
                    openApkDex(item.archivePath, ep, askPickerIfMulti = false)
                    return
                }
                ep.equals("AndroidManifest.xml", ignoreCase = true) -> {
                    openApkManifest(item.archivePath)
                    return
                }
                ep.equals("resources.arsc", ignoreCase = true) -> {
                    openApkArsc(item.archivePath)
                    return
                }
            }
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
        when {
            item.isDirectory && item.isInsideArchive && item.archivePath != null -> {
                overlayBackStack.clear()
                _uiState.update { it.copy(activeOverlay = ActiveOverlay.None, lastExportedApkName = null) }
                navigateTo(activeSide, VfsLocation.Archive(item.archivePath, item.archiveEntryPath ?: ""))
            }
            !item.isDirectory && item.name.endsWith(".dex", ignoreCase = true) -> openDexTools(entry)
            !item.isDirectory -> openInCodeEditor(entry)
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
        val prev = overlayBackStack.removeLastOrNull()
        if (prev != null) {
            _uiState.update { it.copy(activeOverlay = prev) }
        } else {
            _uiState.update {
                it.copy(
                    activeOverlay = ActiveOverlay.None,
                    lastExportedApkName = null
                )
            }
        }
    }

    fun dismissOverlaysToRoot() {
        overlayBackStack.clear()
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.None,
                lastExportedApkName = null
            )
        }
    }

    // --- New Power Toolkit Overlays ---

    private suspend fun readEntryRawBytes(entry: FileEntry, maxBytes: Int = 8 * 1024 * 1024): Result<ByteArray> {
        if (entry.isFromArchive &&
            entry.archivePath != null &&
            entry.archiveEntryPath != null &&
            !SevenZipReader.isSevenZip(entry.archivePath) &&
            !TarArchiveReader.isTarOrGzip(entry.archivePath)
        ) {
            return ApkToolkit.extractEntry(
                apkPath = entry.archivePath,
                entryName = entry.archiveEntryPath,
                maxBytes = maxBytes,
                useRoot = _uiState.value.rootModeEnabled,
                useShizuku = _uiState.value.shizukuModeEnabled
            )
        }
        return repo.readHexPage(
            entry = entry,
            offset = 0L,
            length = maxBytes,
            useRoot = _uiState.value.rootModeEnabled,
            useShizuku = _uiState.value.shizukuModeEnabled
        ).map { it.second }
    }

    private fun resolveEntrySourcePath(entry: FileEntry): String =
        if (entry.isFromArchive && entry.archivePath != null) {
            "${entry.archivePath}!/${entry.archiveEntryPath ?: entry.name}"
        } else {
            entry.path
        }

    fun openDexTools(entry: FileEntry) {
        dismissDialog()
        viewModelScope.launch {
            setBusy(true, "Loading DEX binary...")
            readEntryRawBytes(entry, 8 * 1024 * 1024)
                .onSuccess { bytes ->
                    _uiState.update {
                        it.copy(
                            activeOverlay = ActiveOverlay.DexTools(
                                sourcePath = resolveEntrySourcePath(entry),
                                fileName = entry.name,
                                bytes = bytes,
                                apkPath = entry.archivePath?.takeIf { p -> p.endsWith(".apk", ignoreCase = true) }
                            )
                        )
                    }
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
                    _uiState.update {
                        it.copy(
                            activeOverlay = ActiveOverlay.ArscEditor(
                                sourcePath = resolveEntrySourcePath(entry),
                                fileName = entry.name,
                                bytes = bytes
                            )
                        )
                    }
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
                _uiState.update {
                    it.copy(
                        activeOverlay = ActiveOverlay.AxmlEditor(
                            sourcePath = resolveEntrySourcePath(entry),
                            fileName = entry.name,
                            bytes = raw
                        )
                    )
                }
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
                    _uiState.update {
                        it.copy(
                            activeOverlay = ActiveOverlay.AxmlEditor(
                                sourcePath = resolveEntrySourcePath(entry),
                                fileName = entry.name,
                                bytes = bytes
                            )
                        )
                    }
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

    fun openSecretCodes() {
        dismissDialog()
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.SecretCodes) }
    }

    fun openDualDexFolder() {
        dismissDialog()
        val root = DualDexDirs.ensureStructure(getApplication())
        navigateTo(_uiState.value.activePane, VfsLocation.Local(root.absolutePath))
    }

    fun openAiWithCustomContext(label: String, body: String, autoPrompt: String? = null) {
        dismissDialog()
        pushCurrentOverlayIfNeeded()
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
        if (!StorageAccessHelper.canInstallPackages(ctx)) {
            toast("Enable 'Install unknown apps' for DualDex, then tap Install again")
            StorageAccessHelper.openUnknownSourcesSettings(ctx)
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

    fun convertSplitBundleToApk(entry: FileEntry) {
        dismissDialog()
        if (entry.isFromArchive || entry.isSaf || entry.isDirectory) {
            toast("Copy the bundle to local storage before converting")
            return
        }
        val ctx = getApplication<Application>()
        val src = File(entry.path)
        val apksDir = DualDexDirs.apksDir(ctx)
        val baseName = entry.name.substringBeforeLast('.')
        val destApk = File(apksDir, "${baseName}_merged.apk")
        val obbDir = File(apksDir, "${baseName}_obb")
        viewModelScope.launch {
            setBusy(true, "Converting ${entry.name} → single .apk...")
            DualDexNotifications.notifyProgress(ctx, DualDexNotifications.NOTIF_EXPORT_APK, "Converting Split Bundle", entry.name)
            SplitApkConverter.mergeToSingleApk(src, destApk, extractObbDir = obbDir)
                .onSuccess { res ->
                    _uiState.update { it.copy(lastExportedApkName = res.outputFile.name) }
                    val obbNote = if (res.extractedObbCount > 0) ", ${res.extractedObbCount} OBB extracted" else ""
                    val msg = "Merged ${res.mergedSplitsCount} splits → DualDex/apks/${res.outputFile.name} (unsigned$obbNote)"
                    toast(msg)
                    DualDexNotifications.notifyComplete(ctx, DualDexNotifications.NOTIF_EXPORT_APK, "Split APK Merged", msg)
                    refreshBoth()
                }
                .onFailure { err ->
                    val msg = "Convert failed: ${err.message}"
                    toast(msg)
                    DualDexNotifications.notifyComplete(ctx, DualDexNotifications.NOTIF_EXPORT_APK, "Convert Failed", msg, isError = true)
                }
            setBusy(false)
        }
    }

    fun installSplitBundle(entry: FileEntry) {
        dismissDialog()
        if (entry.isFromArchive || entry.isSaf || entry.isDirectory) {
            toast("Copy the bundle to local storage before installing")
            return
        }
        val ctx = getApplication<Application>()
        if (!StorageAccessHelper.canInstallPackages(ctx)) {
            toast("Enable 'Install unknown apps' for DualDex, then try again")
            StorageAccessHelper.openUnknownSourcesSettings(ctx)
            return
        }
        val src = File(entry.path)
        viewModelScope.launch {
            setBusy(true, "Preparing split install session...")
            SplitApkConverter.installSplitBundle(ctx, src)
                .onSuccess { count ->
                    toast("Submitted $count split APKs to Android installer")
                }
                .onFailure { err ->
                    toast("Split install failed: ${err.message}")
                }
            setBusy(false)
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

    private fun syncAndSaveActiveSession() {
        val state = _uiState.value
        val curId = state.activeAiSessionId.ifBlank {
            val fresh = AiSessionStore.createEmptySession()
            _uiState.update { it.copy(activeAiSessionId = fresh.id, aiSessions = listOf(fresh) + it.aiSessions) }
            fresh.id
        }
        val now = System.currentTimeMillis()
        val msgs = state.aiMessages
        val updatedList = state.aiSessions.map { s ->
            if (s.id == curId) {
                val derived = if (s.title == "New Chat" || s.title.isBlank()) {
                    AiSessionStore.deriveTitle(msgs, "New Chat")
                } else s.title
                s.copy(
                    title = derived,
                    updatedAt = if (msgs.isNotEmpty()) now else s.updatedAt,
                    messages = msgs
                )
            } else s
        }.let { list ->
            if (list.any { it.id == curId }) list
            else listOf(
                AiChatSession(
                    id = curId,
                    title = AiSessionStore.deriveTitle(msgs, "New Chat"),
                    createdAt = now,
                    updatedAt = now,
                    messages = msgs
                )
            ) + list
        }
        _uiState.update { it.copy(aiSessions = updatedList) }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            AiSessionStore.saveSessions(aiSessionsFile, updatedList)
        }
    }

    fun newAiChat() {
        aiAgentJob?.cancel()
        aiAgentJob = null
        syncAndSaveActiveSession()
        val fresh = AiSessionStore.createEmptySession()
        val cleanedExisting = _uiState.value.aiSessions.filter { it.messages.isNotEmpty() }
        val nextSessions = listOf(fresh) + cleanedExisting
        _uiState.update {
            it.copy(
                aiSessions = nextSessions,
                activeAiSessionId = fresh.id,
                aiMessages = emptyList(),
                aiStreamingText = null,
                aiStreamingStatus = null,
                aiIsBusy = false,
                aiContinueRound = 0
            )
        }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            AiSessionStore.saveSessions(aiSessionsFile, nextSessions)
        }
    }

    fun switchAiSession(sessionId: String) {
        if (sessionId == _uiState.value.activeAiSessionId) return
        aiAgentJob?.cancel()
        aiAgentJob = null
        syncAndSaveActiveSession()
        val target = _uiState.value.aiSessions.firstOrNull { it.id == sessionId } ?: return
        _uiState.update {
            it.copy(
                activeAiSessionId = target.id,
                aiMessages = target.messages,
                aiStreamingText = null,
                aiStreamingStatus = null,
                aiIsBusy = false,
                aiContinueRound = 0
            )
        }
    }

    fun deleteAiSession(sessionId: String) {
        val state = _uiState.value
        val deletingActive = sessionId == state.activeAiSessionId
        if (deletingActive) {
            aiAgentJob?.cancel()
            aiAgentJob = null
        }
        val remaining = state.aiSessions.filterNot { it.id == sessionId }
        val nextSessions = remaining.ifEmpty { listOf(AiSessionStore.createEmptySession()) }
        val nextActive = if (deletingActive) nextSessions.first() else {
            nextSessions.firstOrNull { it.id == state.activeAiSessionId } ?: nextSessions.first()
        }
        _uiState.update {
            it.copy(
                aiSessions = nextSessions,
                activeAiSessionId = nextActive.id,
                aiMessages = if (deletingActive) nextActive.messages else it.aiMessages,
                aiStreamingText = if (deletingActive) null else it.aiStreamingText,
                aiStreamingStatus = if (deletingActive) null else it.aiStreamingStatus,
                aiIsBusy = if (deletingActive) false else it.aiIsBusy,
                aiContinueRound = if (deletingActive) 0 else it.aiContinueRound
            )
        }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            AiSessionStore.saveSessions(aiSessionsFile, nextSessions)
        }
        toast("Chat deleted")
    }

    fun deleteAllAiChats() {
        aiAgentJob?.cancel()
        aiAgentJob = null
        val fresh = AiSessionStore.createEmptySession()
        val nextSessions = listOf(fresh)
        _uiState.update {
            it.copy(
                aiSessions = nextSessions,
                activeAiSessionId = fresh.id,
                aiMessages = emptyList(),
                aiStreamingText = null,
                aiStreamingStatus = null,
                aiIsBusy = false,
                aiContinueRound = 0
            )
        }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            AiSessionStore.saveSessions(aiSessionsFile, nextSessions)
        }
        toast("All chats cleared")
    }

    fun clearAiChat() {
        deleteAiSession(_uiState.value.activeAiSessionId)
    }

    fun hasAskedNotificationPerm(): Boolean = prefs.hasAskedNotificationPerm()

    fun markNotificationPermAsked() = prefs.setAskedNotificationPerm(true)

    fun setAiReasoningLevel(level: AiReasoningLevel) {
        prefs.saveAiReasoningLevel(level.name)
        _uiState.update { it.copy(aiReasoningLevel = level) }
        toast("AI mode: ${level.label}")
    }

    fun setAiAutoContinue(enabled: Boolean) {
        prefs.saveAiAutoContinue(enabled)
        _uiState.update { it.copy(aiAutoContinue = enabled) }
        toast(if (enabled) "Auto-continue ON: AI will finish all phases" else "Auto-continue OFF")
    }

    fun setAiAutoApplyAndContinue(enabled: Boolean) {
        prefs.saveAiAutoApplyAndContinue(enabled)
        _uiState.update {
            it.copy(
                aiAutoApplyAndContinue = enabled,
                aiAutoContinue = if (enabled) true else it.aiAutoContinue
            )
        }
        if (enabled) prefs.saveAiAutoContinue(true)
        toast(
            if (enabled) "Auto-Apply & Continue ON: AI builds end-to-end automatically"
            else "Auto-Apply OFF: review cards before applying"
        )
    }

    fun enableAutoApplyAndRunMessage(messageId: String, actions: List<AiProposedAction>) {
        setAiAutoApplyAndContinue(true)
        applyAllAiActions(messageId, actions, forceContinueAfter = true)
    }

    fun stopAiRun() {
        aiAgentJob?.cancel()
        aiAgentJob = null
        val partial = _uiState.value.aiStreamingText?.trim().orEmpty()
        _uiState.update { state ->
            val extra = if (partial.isNotEmpty()) {
                val actions = AiAssistant.parseActionBlocks(partial)
                val clean = AiAssistant.stripControlBlocksForDisplay(partial).ifBlank { partial }
                listOf(
                    AiChatMessage(
                        id = "stopped_${System.currentTimeMillis()}",
                        isUser = false,
                        text = "$clean\n\n[Stopped by user — tap Continue if you want me to resume]",
                        actions = actions,
                        wantsContinue = true
                    )
                )
            } else emptyList()
            state.copy(
                aiMessages = state.aiMessages + extra,
                aiStreamingText = null,
                aiStreamingStatus = null,
                aiIsBusy = false
            )
        }
        syncAndSaveActiveSession()
        toast("AI run stopped")
    }

    fun sendAiPrompt(userText: String) {
        val trimmed = userText.trim()
        if (trimmed.isEmpty() || _uiState.value.aiIsBusy) return
        val userMsg = AiChatMessage(
            id = "u_${System.currentTimeMillis()}",
            isUser = true,
            text = trimmed
        )
        _uiState.update {
            it.copy(
                aiMessages = it.aiMessages + userMsg,
                aiContinueRound = 0
            )
        }
        syncAndSaveActiveSession()
        launchAiTurn(promptCore = trimmed, continueRound = 0)
    }

    fun retryLastAiTurn() {
        if (_uiState.value.aiIsBusy) return
        val msgs = _uiState.value.aiMessages
        val cleaned = msgs.dropLastWhile { it.isError }
        _uiState.update { it.copy(aiMessages = cleaned) }
        val lastUserIdx = cleaned.indexOfLast { it.isUser }
        val lastModelIdx = cleaned.indexOfLast { !it.isUser && !it.isError }
        if (lastModelIdx > lastUserIdx && lastModelIdx >= 0) {
            continueAiTask(cleaned[lastModelIdx].continueReason.ifBlank { null })
        } else if (lastUserIdx >= 0) {
            launchAiTurn(
                promptCore = cleaned[lastUserIdx].text,
                continueRound = 0,
                excludeLastUserFromHistory = true
            )
        }
    }

    fun continueAiTask(customHint: String? = null) {
        if (_uiState.value.aiIsBusy) return
        val nextRound = _uiState.value.aiContinueRound + 1
        val lastModel = _uiState.value.aiMessages.lastOrNull { !it.isUser && !it.isError }
        val appliedSummary = lastModel?.actions
            ?.filter { it.applied }
            ?.joinToString("\n") { act ->
                val target = act.path.ifBlank { act.command }.ifBlank { act.description }
                "- ${act.actionType} ($target): ${act.resultMessage ?: "applied"}"
            }
            .orEmpty()

        val prompt = buildString {
            appendLine("[Continuation Request — Round $nextRound]")
            if (appliedSummary.isNotBlank()) {
                appendLine("Executed actions results:")
                appendLine(appliedSummary)
                appendLine()
            }
            if (!customHint.isNullOrBlank()) {
                appendLine("Hint: $customHint")
            }
            appendLine("Inspect existing files if needed, and immediately continue implementing ALL remaining features, physics/logic, UI, and verification until the entire user request is 100% finished. Emit complete <<<DUALDEX_ACTION blocks (plus <<<DUALDEX_CONTINUE if yet another phase remains), or confirm completion once everything is verified.")
        }
        launchAiTurn(promptCore = prompt, continueRound = nextRound)
    }

    private fun launchAiTurn(
        promptCore: String,
        continueRound: Int,
        excludeLastUserFromHistory: Boolean = false
    ) {
        val ctx = getApplication<Application>()
        val rawHistory = _uiState.value.aiMessages
        val priorHistory = if (excludeLastUserFromHistory && rawHistory.lastOrNull()?.isUser == true) {
            rawHistory.dropLast(1)
        } else {
            rawHistory
        }
        val activePath = (_uiState.value.focusedPane.location as? VfsLocation.Local)?.path
            ?: repo.workspaceDir.absolutePath
        val oppositePath = (_uiState.value.oppositePane.location as? VfsLocation.Local)?.path.orEmpty()
        val ctxBody = _uiState.value.aiContextBody
        val reasoning = _uiState.value.aiReasoningLevel

        _uiState.update {
            it.copy(
                aiStreamingText = "",
                aiStreamingStatus = if (continueRound > 0) {
                    "Auto-continuing phase ${continueRound + 1} (${reasoning.label})..."
                } else {
                    "Thinking (${reasoning.label})..."
                },
                aiIsBusy = true,
                aiContinueRound = continueRound
            )
        }

        val fullPrompt = buildString {
            appendLine(AiAssistant.deviceContextLine())
            appendLine("Active pane folder: $activePath")
            if (oppositePath.isNotBlank() && oppositePath != activePath) {
                appendLine("Opposite pane folder: $oppositePath")
            }
            if (!ctxBody.isNullOrBlank()) {
                appendLine("Attached context:")
                appendLine(ctxBody)
                appendLine()
            }
            append(promptCore)
        }

        aiAgentJob?.cancel()
        aiAgentJob = viewModelScope.launch {
            try {
                val result = AiAssistant.runAgentTurn(
                    history = priorHistory,
                    userPrompt = fullPrompt,
                    reasoningLevel = reasoning,
                    toolExecutor = { tc -> executeAiTool(tc, activePath) },
                    onStatus = { status ->
                        _uiState.update { it.copy(aiStreamingStatus = status) }
                    },
                    onChunk = { accumulated ->
                        _uiState.update { it.copy(aiStreamingText = accumulated) }
                    }
                )
                result.onSuccess { turn ->
                    val modelMsg = AiChatMessage(
                        id = "m_${System.currentTimeMillis()}",
                        isUser = false,
                        text = turn.text,
                        actions = turn.actions,
                        toolTrace = turn.toolTrace,
                        wantsContinue = turn.wantsContinue,
                        continueReason = turn.continueReason
                    )
                    val autoApplyNow = _uiState.value.aiAutoApplyAndContinue &&
                        turn.actions.any { isAutoApplySafe(it) }
                    _uiState.update {
                        it.copy(
                            aiMessages = it.aiMessages + modelMsg,
                            aiStreamingText = null,
                            aiStreamingStatus = if (autoApplyNow) "Auto-applying ${turn.actions.size} action(s)..." else null,
                            aiIsBusy = autoApplyNow
                        )
                    }
                    syncAndSaveActiveSession()
                    if (autoApplyNow) {
                        val safeActions = turn.actions.filter { isAutoApplySafe(it) }
                        applyAllAiActions(
                            messageId = modelMsg.id,
                            actions = safeActions,
                            forceContinueAfter = turn.wantsContinue && safeActions.size == turn.actions.size,
                            alreadyBusy = true
                        )
                    } else {
                        DualDexNotifications.notifyComplete(
                            ctx,
                            DualDexNotifications.NOTIF_AI,
                            "DualDex AI Ready",
                            turn.text.take(140)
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
                            aiStreamingStatus = null,
                            aiIsBusy = false
                        )
                    }
                    syncAndSaveActiveSession()
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _uiState.update {
                    if (it.aiIsBusy && it.aiStreamingStatus?.startsWith("Auto-applying") != true) {
                        it.copy(aiIsBusy = false, aiStreamingText = null, aiStreamingStatus = null)
                    } else it
                }
            }
        }
    }

    private fun isAutoApplySafe(action: AiProposedAction): Boolean {
        return when (action.actionType) {
            "patch_apk_sdk", "sign_apk" -> false
            "delete_file" -> {
                val p = action.path.trim()
                !(p == "/" || p.startsWith("/system") || p.startsWith("/vendor") || p.startsWith("/product"))
            }
            else -> true
        }
    }

    private suspend fun executeAiTool(tc: AiToolCall, activePath: String): String {
        val useRoot = _uiState.value.rootModeEnabled
        val useShizuku = _uiState.value.shizukuModeEnabled
        val rootAvail = _uiState.value.rootAvailable
        val backend = when {
            useRoot && rootAvail -> ShellBackend.ROOT_SU
            useShizuku && ShizukuManager.isReady() -> ShellBackend.SHIZUKU
            else -> ShellBackend.LOCAL_SH
        }
        return when (tc.tool) {
            "list_dir" -> {
                val target = tc.path.ifBlank { activePath }
                val res = repo.listLocation(
                    location = VfsLocation.Local(target),
                    sortField = SortField.NAME,
                    ascending = true,
                    showHidden = true,
                    filterQuery = "",
                    useRoot = useRoot,
                    useShizuku = useShizuku
                )
                res.map { entries ->
                    entries.filterNot { it.isParentLink }.take(120).joinToString("\n") { e ->
                        if (e.isDirectory) "[DIR]  ${e.name}/"
                        else "[FILE] ${e.name} (${FileRepository.formatSize(e.sizeBytes)})"
                    }.ifBlank { "(empty directory)" }
                }.getOrElse { "Error listing $target: ${it.message}" }
            }
            "read_file" -> {
                val target = resolveAiTargetFile(tc.path.ifBlank { return "Missing path" }, activePath)
                val entry = FileEntry(
                    id = target.absolutePath,
                    name = target.name,
                    path = target.absolutePath,
                    isDirectory = false,
                    sizeBytes = if (target.exists()) target.length() else 0L,
                    lastModified = target.lastModified(),
                    category = FileRepository.classifyFile(target.name)
                )
                repo.readText(entry, useRoot = useRoot, useShizuku = useShizuku)
                    .map { it.take(tc.maxChars) }
                    .getOrElse { "Error reading ${target.absolutePath}: ${it.message}" }
            }
            "search_files" -> {
                val dir = tc.path.ifBlank { activePath }
                val q = tc.query.trim()
                if (q.isEmpty()) return "Missing search query"
                repo.search(
                    rootLocation = VfsLocation.Local(dir),
                    query = q,
                    searchContent = true,
                    useRegex = false,
                    caseSensitive = false,
                    includeArchives = false
                ).map { hits ->
                    hits.take(40).joinToString("\n") { h ->
                        val extra = h.matchPreview?.let { " :: L${h.matchLine ?: 0} $it" }.orEmpty()
                        "${h.path}$extra"
                    }.ifBlank { "No matches for '$q' under $dir" }
                }.getOrElse { "Search failed: ${it.message}" }
            }
            "inspect_apk" -> {
                val target = resolveAiTargetFile(tc.path.ifBlank { return "Missing APK path" }, activePath).absolutePath
                runCatching {
                    val d = ApkInspector.inspectApkFile(getApplication(), target, isInstalled = false)
                    buildString {
                        appendLine("Package: ${d.packageName} (${d.appLabel})")
                        appendLine("Version: ${d.versionName} (${d.versionCode})")
                        appendLine("minSdk: ${d.minSdk} | targetSdk: ${d.targetSdk}")
                        appendLine("Size: ${d.apkSize} bytes | ABIs: ${d.entryStats.nativeAbis.joinToString()}")
                        appendLine("DEX: ${d.entryStats.dexSummary.joinToString { "${it.name} (${it.classDefsSize} classes)" }}")
                        appendLine("Permissions (${d.permissions.size}): ${d.permissions.take(35).joinToString()}")
                        appendLine("Manifest strings:\n${d.manifestPreviewStrings.take(40).joinToString("\n")}")
                    }
                }.getOrElse { "APK inspection failed: ${it.message}" }
            }
            "run_readonly" -> {
                val cmd = tc.command.trim()
                if (cmd.isEmpty()) return "Empty command"
                val firstWord = cmd.substringBefore(' ').substringAfterLast('/').lowercase()
                val allowed = setOf(
                    "ls", "cat", "head", "tail", "grep", "find", "getprop",
                    "logcat", "uname", "df", "id", "stat", "file", "wc", "pwd", "echo",
                    "which", "du", "tree"
                )
                if (firstWord !in allowed) {
                    "Command '$firstWord' is not in the automatic read-only tool allowlist. Propose it as a <<<DUALDEX_ACTION run_command card for user approval."
                } else {
                    val out = TermuxHelper.runCommand(cmd, activePath, backend, timeoutSec = 15L)
                    val combined = buildString {
                        if (out.stdout.isNotBlank()) append(out.stdout)
                        if (out.stderr.isNotBlank()) {
                            if (isNotEmpty()) append("\n")
                            append("STDERR: ").append(out.stderr)
                        }
                    }.trim()
                    "[${backend.label} exit ${out.exitCode}]\n${combined.take(10_000).ifBlank { "(no output)" }}"
                }
            }
            else -> "Unknown tool: ${tc.tool}"
        }
    }

    private fun resolveAiTargetFile(rawPath: String, activePath: String): File {
        val trimmed = rawPath.trim()
        val f = File(trimmed)
        return if (f.isAbsolute) f else File(activePath, trimmed)
    }

    fun applyAllAiActions(
        messageId: String,
        actions: List<AiProposedAction>,
        forceContinueAfter: Boolean = false,
        alreadyBusy: Boolean = false
    ) {
        val pending = actions.filter { !it.applied && !it.dismissed }
        if (pending.isEmpty()) {
            if (alreadyBusy) {
                _uiState.update { it.copy(aiIsBusy = false, aiStreamingStatus = null) }
            }
            return
        }

        viewModelScope.launch {
            val reports = mutableListOf<String>()
            var openedDialog = false
            for (act in pending) {
                _uiState.update {
                    it.copy(aiStreamingStatus = "Applying ${act.path.substringAfterLast('/').ifBlank { act.description }}...")
                }
                val (resMsg, triggersDialog) = runAiActionSuspend(act)
                if (triggersDialog) openedDialog = true
                updateAiAction(messageId, act.id) {
                    it.copy(applied = true, resultMessage = resMsg)
                }
                val label = act.path.ifBlank { act.command }.ifBlank { act.description }
                reports += "- ${act.actionType} ($label): $resMsg"
            }
            syncAndSaveActiveSession()
            refreshBoth()
            toast("Applied ${pending.size} action(s)")

            val state = _uiState.value
            val msg = state.aiMessages.firstOrNull { it.id == messageId }
            val stillPending = msg?.actions?.any { !it.applied && !it.dismissed } == true
            val shouldContinue = !openedDialog &&
                !stillPending &&
                state.aiContinueRound < MAX_AI_CONTINUE_ROUNDS &&
                (forceContinueAfter || ((state.aiAutoContinue || state.aiAutoApplyAndContinue) && msg?.wantsContinue == true))

            if (shouldContinue && (!state.aiIsBusy || alreadyBusy)) {
                val nextRound = state.aiContinueRound + 1
                val reportPrompt = buildString {
                    appendLine("[Applied Actions Report — Phase $nextRound]")
                    reports.forEach { appendLine(it) }
                    val reason = msg?.continueReason
                    if (!reason.isNullOrBlank()) {
                        appendLine("Planned next phase: $reason")
                    }
                    appendLine()
                    appendLine("These actions have now been applied on the device. Immediately proceed with the next phase (implement remaining modules, physics/logic, wiring, and verification). Emit complete <<<DUALDEX_ACTION blocks (plus <<<DUALDEX_CONTINUE if more phases remain), or summarize the completed, verified result if everything is now 100% done.")
                }
                launchAiTurn(promptCore = reportPrompt, continueRound = nextRound)
            } else {
                _uiState.update { it.copy(aiIsBusy = false, aiStreamingStatus = null) }
            }
        }
    }

    fun applyAiAction(messageId: String, action: AiProposedAction) {
        if (action.applied || action.dismissed) return
        viewModelScope.launch {
            val (resMsg, openedDialog) = runAiActionSuspend(action)
            updateAiAction(messageId, action.id) {
                it.copy(applied = true, resultMessage = resMsg)
            }
            syncAndSaveActiveSession()
            toast(resMsg)
            refreshBoth()

            val state = _uiState.value
            val msg = state.aiMessages.firstOrNull { it.id == messageId }
            val stillPending = msg?.actions?.any { !it.applied && !it.dismissed } == true
            if (!openedDialog &&
                !stillPending &&
                (state.aiAutoContinue || state.aiAutoApplyAndContinue) &&
                msg?.wantsContinue == true &&
                state.aiContinueRound < MAX_AI_CONTINUE_ROUNDS &&
                !state.aiIsBusy
            ) {
                continueAiTask(msg.continueReason)
            }
        }
    }

    private suspend fun runAiActionSuspend(action: AiProposedAction): Pair<String, Boolean> {
        val activePath = (_uiState.value.focusedPane.location as? VfsLocation.Local)?.path
            ?: repo.workspaceDir.absolutePath
        val useRoot = _uiState.value.rootModeEnabled
        val useShizuku = _uiState.value.shizukuModeEnabled
        val rootAvail = _uiState.value.rootAvailable
        var openedDialog = false

        val resMsg: String = runCatching {
            when (action.actionType) {
                "create_file" -> {
                    if (action.path.isBlank()) return@runCatching "Missing file path"
                    val target = resolveAiTargetFile(action.path, activePath)
                    target.parentFile?.mkdirs()
                    if (target.parentFile?.exists() == true && target.parentFile?.canWrite() == true) {
                        target.writeText(action.content, Charsets.UTF_8)
                        "Created ${target.name} (${action.content.length} chars)"
                    } else {
                        repo.writeText(target.absolutePath, null, action.content, useRoot, useShizuku)
                            .getOrThrow()
                        "Created ${target.name} (${action.content.length} chars)"
                    }
                }
                "edit_file" -> {
                    if (action.path.isBlank()) return@runCatching "Missing file path"
                    val target = resolveAiTargetFile(action.path, activePath)
                    target.parentFile?.mkdirs()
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
                    if (action.path.isBlank()) return@runCatching "Missing folder path"
                    val target = resolveAiTargetFile(action.path, activePath)
                    if (target.mkdirs() || target.exists()) {
                        "Created folder ${target.name}/"
                    } else {
                        val parent = target.parent ?: activePath
                        repo.createLocalFolder(parent, target.name, useRoot, useShizuku).getOrThrow()
                        "Created folder ${target.name}/"
                    }
                }
                "rename_file" -> {
                    if (action.path.isBlank()) return@runCatching "Missing source path"
                    val target = resolveAiTargetFile(action.path, activePath)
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
                    if (action.path.isBlank()) return@runCatching "Missing path"
                    val target = resolveAiTargetFile(action.path, activePath)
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
                    if (action.path.isBlank()) return@runCatching "Missing APK path"
                    val target = resolveAiTargetFile(action.path, activePath)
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
                    openedDialog = true
                    openApkSignDialog(destFile.absolutePath, destFile.name)
                    msg
                }
                "strip_apk_signature" -> {
                    if (action.path.isBlank()) return@runCatching "Missing APK path"
                    val target = resolveAiTargetFile(action.path, activePath)
                    val outDir = if (target.parentFile?.canWrite() == true) target.parentFile!! else File(activePath)
                    val destFile = File(outDir, "${target.nameWithoutExtension}_unsigned.apk")
                    val rep = ApkToolkit.optimizeAndRepack(target.absolutePath, stripSignatures = true, destFile = destFile).getOrThrow()
                    "Stripped ${rep.strippedEntries} signature file(s) → ${rep.outputFile.name}"
                }
                "sign_apk" -> {
                    if (action.path.isBlank()) return@runCatching "Missing APK path"
                    val target = resolveAiTargetFile(action.path, activePath)
                    if (!target.exists()) return@runCatching "APK not found: ${target.path}"
                    openedDialog = true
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
                    val body = out.stdout.ifBlank { out.stderr }.take(600).trim()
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
        return resMsg to openedDialog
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
        private const val MAX_AI_CONTINUE_ROUNDS = 6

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
