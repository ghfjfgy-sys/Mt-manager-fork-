package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.DualDexDirs
import com.example.data.ShizukuStatus
import com.example.model.ActiveOverlay
import com.example.model.FileCategory
import com.example.model.FileEntry
import com.example.model.InstalledAppSummary
import com.example.model.PaneSide
import com.example.model.SplitMode
import com.example.model.VfsLocation
import com.example.ui.components.ApkChoiceDialog
import com.example.ui.components.ApkSignDialog
import com.example.ui.components.BatchActionsDialog
import com.example.ui.components.CompressZipDialog
import com.example.ui.components.CreateItemDialog
import com.example.ui.components.DeleteConfirmDialog
import com.example.ui.components.DualDexBottomBar
import com.example.ui.components.DualDexDrawerContent
import com.example.ui.components.DualDexTopBar
import com.example.ui.components.FileActionsDialog
import com.example.ui.components.FilePane
import com.example.ui.components.GoToPathDialog
import com.example.ui.components.PermissionsDialog
import com.example.ui.components.PropertiesDialog
import com.example.ui.components.RenameDialog
import com.example.ui.components.SortOptionsDialog
import com.example.ui.components.ToolsMenuDialog
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.ApkInspectorScreen
import com.example.ui.screens.ArscEditorScreen
import com.example.ui.screens.AxmlEditorScreen
import com.example.ui.screens.CodeEditorScreen
import com.example.ui.screens.DeviceInfoScreen
import com.example.ui.screens.DexToolsScreen
import com.example.ui.screens.DiffCompareScreen
import com.example.ui.screens.FolderDiffScreen
import com.example.ui.screens.HexEditorScreen
import com.example.ui.screens.ImagePreviewScreen
import com.example.ui.screens.InstalledAppsScreen
import com.example.ui.screens.KeystoreManagerScreen
import com.example.ui.screens.LogObserverScreen
import com.example.ui.screens.RecycleBinScreen
import com.example.ui.screens.RemoteStorageScreen
import com.example.ui.screens.SamsungCscScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SmaliStudioScreen
import com.example.ui.screens.TermuxScreen
import com.example.ui.theme.DualDexTheme
import com.example.ui.theme.LocalDualDexColors
import kotlinx.coroutines.launch

@Composable
fun DualDexApp(vm: DualDexViewModel = viewModel()) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val safFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) vm.registerSafTree(uri)
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importExternalFile(uri)
    }

    LaunchedEffect(Unit) {
        vm.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Back handling priority: close drawer -> clear selection -> navigate up inside active pane
    BackHandler(enabled = drawerState.isOpen && state.activeOverlay is ActiveOverlay.None) {
        scope.launch { drawerState.close() }
    }
    BackHandler(enabled = !drawerState.isOpen && state.activeOverlay is ActiveOverlay.None && state.focusedPane.isSelectionMode) {
        vm.clearSelection(state.activePane)
    }

    DualDexTheme(themeMode = state.themeMode) {
        val ext = LocalDualDexColors.current

        Box(modifier = Modifier.fillMaxSize()) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                gesturesEnabled = state.activeOverlay is ActiveOverlay.None,
                drawerContent = {
                    DualDexDrawerContent(
                        mounts = state.mounts,
                        bookmarks = state.bookmarks,
                        recentFiles = state.recentFiles,
                        showHidden = state.focusedPane.showHidden,
                        rootAvailable = state.rootAvailable,
                        rootModeEnabled = state.rootModeEnabled,
                        shizukuStatus = state.shizukuStatus,
                        shizukuUid = state.shizukuUid,
                        shizukuModeEnabled = state.shizukuModeEnabled,
                        themeMode = state.themeMode,
                        onNavigateMount = { loc ->
                            scope.launch { drawerState.close() }
                            vm.navigateTo(state.activePane, loc)
                        },
                        onMountSafFolder = {
                            scope.launch { drawerState.close() }
                            safFolderLauncher.launch(null)
                        },
                        onImportFile = {
                            scope.launch { drawerState.close() }
                            importFileLauncher.launch(arrayOf("*/*"))
                        },
                        onOpenInstalledApps = {
                            scope.launch { drawerState.close() }
                            vm.openInstalledAppsBrowser()
                        },
                        onOpenSearch = {
                            scope.launch { drawerState.close() }
                            vm.openSearchOverlay()
                        },
                        onOpenDiff = {
                            scope.launch { drawerState.close() }
                            vm.compareSelectedAcrossPanes()
                        },
                        onOpenFolderDiff = {
                            scope.launch { drawerState.close() }
                            vm.compareActiveFolders()
                        },
                        onOpenSmaliStudio = {
                            scope.launch { drawerState.close() }
                            vm.openSmaliStudio()
                        },
                        onOpenRemoteStorage = {
                            scope.launch { drawerState.close() }
                            vm.openRemoteStorage()
                        },
                        onOpenKeystoreManager = {
                            scope.launch { drawerState.close() }
                            vm.openKeystoreManager()
                        },
                        onOpenSamsungCsc = {
                            scope.launch { drawerState.close() }
                            vm.openSamsungCsc()
                        },
                        onOpenTermux = {
                            scope.launch { drawerState.close() }
                            vm.openTermuxOverlay()
                        },
                        onOpenAiAssistant = {
                            scope.launch { drawerState.close() }
                            vm.openAiAssistant()
                        },
                        onOpenDeviceInfo = {
                            scope.launch { drawerState.close() }
                            vm.openDeviceInfo()
                        },
                        onOpenLogObserver = {
                            scope.launch { drawerState.close() }
                            vm.openLogObserver()
                        },
                        onOpenDualDexFolder = {
                            scope.launch { drawerState.close() }
                            vm.openDualDexFolder()
                        },
                        onOpenRecycleBin = {
                            scope.launch { drawerState.close() }
                            vm.openRecycleBin()
                        },
                        onToggleShowHidden = {
                            scope.launch { drawerState.close() }
                            vm.toggleShowHidden()
                        },
                        onToggleRootMode = {
                            vm.toggleRootMode()
                        },
                        onShizukuAction = {
                            vm.onShizukuAction()
                        },
                        onSelectThemeMode = { mode ->
                            vm.setThemeMode(mode)
                        },
                        onRemoveBookmark = { path ->
                            vm.removeBookmark(path)
                        },
                        onOpenRecent = { recent ->
                            scope.launch { drawerState.close() }
                            vm.openRecentFile(recent)
                        }
                    )
                }
            ) {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        val activePath = (state.focusedPane.location as? VfsLocation.Local)?.path
                        val isBookmarked = activePath != null && state.bookmarks.any { it.path == activePath }
                        DualDexTopBar(
                            splitMode = state.splitMode,
                            themeMode = state.themeMode,
                            isActiveBookmarked = isBookmarked,
                            pendingCompareName = state.pendingCompareEntry?.name,
                            mountIsRw = state.activeMountIsRw,
                            rootActive = (state.rootAvailable && state.rootModeEnabled) ||
                                (state.shizukuStatus == ShizukuStatus.CONNECTED_ROOT && state.shizukuModeEnabled),
                            shizukuActive = state.shizukuStatus == ShizukuStatus.CONNECTED_SHELL && state.shizukuModeEnabled,
                            onToggleRw = { vm.toggleActivePartitionRw() },
                            onOpenDrawer = { scope.launch { drawerState.open() } },
                            onToggleBookmark = { vm.toggleBookmarkForActivePane() },
                            onOpenSort = { vm.openDialog(ActiveDialog.SortOptions) },
                            onCycleSplit = { vm.cycleSplitMode() },
                            onRefresh = { vm.refreshBoth() },
                            onClearPendingCompare = { vm.startDiffWithEntry(state.pendingCompareEntry ?: return@DualDexTopBar) }
                        )
                    },
                    bottomBar = {
                        val activeSel = state.focusedPane.selectedIds.size
                        DualDexBottomBar(
                            activePane = state.activePane,
                            selectionCount = activeSel,
                            onCopyOpposite = { vm.copySelectedToOpposite(move = false) },
                            onMoveOpposite = {
                                if (activeSel > 0) vm.copySelectedToOpposite(move = true)
                                else vm.compareSelectedAcrossPanes()
                            },
                            onNewItem = { vm.openDialog(ActiveDialog.CreateItem) },
                            onSearch = { vm.openSearchOverlay() },
                            onTools = { vm.openDialog(ActiveDialog.ToolsMenu) },
                            onCompress = {
                                val sel = state.focusedPane.selectedEntries
                                if (sel.isNotEmpty()) vm.openDialog(ActiveDialog.CompressZip(sel))
                            },
                            onDelete = {
                                val sel = state.focusedPane.selectedEntries
                                if (sel.isNotEmpty()) vm.openDialog(ActiveDialog.DeleteConfirm(sel))
                            },
                            onSelectAll = { vm.selectAll(state.activePane) },
                            onClearSelection = { vm.clearSelection(state.activePane) }
                        )
                    }
                ) { innerPadding ->
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        val isWideDual = maxWidth >= 680.dp
                        val leftBookmarked = (state.leftPane.location as? VfsLocation.Local)?.let { loc ->
                            state.bookmarks.any { it.path == loc.path }
                        } ?: false
                        val rightBookmarked = (state.rightPane.location as? VfsLocation.Local)?.let { loc ->
                            state.bookmarks.any { it.path == loc.path }
                        } ?: false

                        Row(modifier = Modifier.fillMaxSize()) {
                            if (state.splitMode == SplitMode.DUAL || state.splitMode == SplitMode.FOCUS_LEFT) {
                                FilePane(
                                    pane = state.leftPane,
                                    isActive = state.activePane == PaneSide.LEFT,
                                    isWidePane = isWideDual || state.splitMode == SplitMode.FOCUS_LEFT,
                                    isBookmarked = leftBookmarked,
                                    onActivate = { vm.setActivePane(PaneSide.LEFT) },
                                    onEntryTap = { vm.onEntryTap(PaneSide.LEFT, it) },
                                    onEntryLongPress = { vm.onEntryLongPress(PaneSide.LEFT, it) },
                                    onToggleSelect = { vm.toggleSelection(PaneSide.LEFT, it) },
                                    onSwipeSelect = { vm.onSwipeSelect(PaneSide.LEFT, it) },
                                    onHeaderPathClick = {
                                        vm.setActivePane(PaneSide.LEFT)
                                        val cur = state.leftPane.location
                                        if (cur is VfsLocation.Local) {
                                            vm.openDialog(ActiveDialog.GoToPath(cur.path))
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            if (state.splitMode == SplitMode.DUAL || state.splitMode == SplitMode.FOCUS_RIGHT) {
                                FilePane(
                                    pane = state.rightPane,
                                    isActive = state.activePane == PaneSide.RIGHT,
                                    isWidePane = isWideDual || state.splitMode == SplitMode.FOCUS_RIGHT,
                                    isBookmarked = rightBookmarked,
                                    onActivate = { vm.setActivePane(PaneSide.RIGHT) },
                                    onEntryTap = { vm.onEntryTap(PaneSide.RIGHT, it) },
                                    onEntryLongPress = { vm.onEntryLongPress(PaneSide.RIGHT, it) },
                                    onToggleSelect = { vm.toggleSelection(PaneSide.RIGHT, it) },
                                    onSwipeSelect = { vm.onSwipeSelect(PaneSide.RIGHT, it) },
                                    onHeaderPathClick = {
                                        vm.setActivePane(PaneSide.RIGHT)
                                        val cur = state.rightPane.location
                                        if (cur is VfsLocation.Local) {
                                            vm.openDialog(ActiveDialog.GoToPath(cur.path))
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // Full-Screen Overlays (Editors, APK Inspector, Search, Diff, Image Preview)
            AnimatedVisibility(
                visible = state.activeOverlay !is ActiveOverlay.None,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                when (val overlay = state.activeOverlay) {
                    is ActiveOverlay.None -> Unit
                    is ActiveOverlay.Editor -> CodeEditorScreen(
                        doc = overlay.doc,
                        onContentChange = { vm.updateEditorContent(it) },
                        onUndo = { vm.editorUndo() },
                        onRedo = { vm.editorRedo() },
                        onToggleWrap = { vm.toggleEditorWordWrap() },
                        onToggleLineNumbers = { vm.toggleEditorLineNumbers() },
                        onSelectLanguage = { vm.setEditorLanguage(it) },
                        onAdjustFontSize = { vm.adjustEditorFontSize(it) },
                        onPrettyPrintJson = { vm.prettyPrintEditorJson() },
                        onOpenHex = { vm.openHexFromEditor() },
                        onAskAi = {
                            vm.openAiWithCustomContext(
                                label = overlay.doc.title,
                                body = "File: ${overlay.doc.sourcePath}\nLanguage: ${overlay.doc.language.label}\n---\n${overlay.doc.content.take(10_000)}"
                            )
                        },
                        onSave = { vm.saveEditorDocument() },
                        onClose = { vm.closeOverlay() }
                    )
                    is ActiveOverlay.Hex -> HexEditorScreen(
                        doc = overlay.doc,
                        onSelectOffset = { vm.selectHexOffset(it) },
                        onPatchByte = { offset, b -> vm.patchHexByte(offset, b) },
                        onUndo = { vm.undoHexPatch() },
                        onSave = { vm.saveHexDocument() },
                        onLoadPage = { vm.loadHexPage(it) },
                        onSearch = { pat, ascii -> vm.searchHexPattern(pat, ascii) },
                        onClose = { vm.closeOverlay() }
                    )
                    is ActiveOverlay.Apk -> ApkInspectorScreen(
                        details = overlay.details,
                        onBrowseContents = { vm.browseApkContents(it) },
                        onOpenDexEntry = { dexName -> vm.openApkDex(overlay.details.apkPath, dexName) },
                        onOpenArsc = { vm.openApkArsc(overlay.details.apkPath) },
                        onOpenAxml = { vm.openApkManifest(overlay.details.apkPath) },
                        onSignApk = { vm.openApkSignDialog(overlay.details.apkPath, "${overlay.details.packageName}.apk") },
                        onOptimizeApk = { vm.optimizeApk(overlay.details.apkPath, stripSignatures = false) },
                        onInstallApk = {
                            val d = overlay.details
                            vm.installApk(
                                FileEntry(
                                    id = d.apkPath,
                                    name = "${d.packageName}.apk",
                                    path = d.apkPath,
                                    isDirectory = false,
                                    sizeBytes = d.apkSize,
                                    lastModified = 0L,
                                    category = FileCategory.APK
                                )
                            )
                        },
                        onAskAi = {
                            val d = overlay.details
                            val summary = buildString {
                                appendLine("APK: ${d.appLabel} (${d.packageName})")
                                appendLine("Path: ${d.apkPath}")
                                appendLine("Version: ${d.versionName} (${d.versionCode}) | minSdk: ${d.minSdk} | targetSdk: ${d.targetSdk}")
                                appendLine("Size: ${d.apkSize} bytes | ABIs: ${d.entryStats.nativeAbis.joinToString()}")
                                appendLine("DEX files: ${d.entryStats.dexSummary.joinToString { it.name }}")
                                appendLine("Permissions (${d.permissions.size}): ${d.permissions.take(30).joinToString()}")
                                appendLine("Manifest preview:\n${d.manifestPreviewStrings.take(40).joinToString("\n")}")
                            }
                            vm.openAiWithCustomContext("${d.packageName}.apk", summary)
                        },
                        onOpenHex = {
                            val d = overlay.details
                            vm.openInHexEditor(
                                FileEntry(
                                    id = d.apkPath,
                                    name = "${d.packageName}.apk",
                                    path = d.apkPath,
                                    isDirectory = false,
                                    sizeBytes = d.apkSize,
                                    lastModified = 0L,
                                    category = FileCategory.APK,
                                    isWritable = false
                                )
                            )
                        },
                        onCopyToPane = {
                            val d = overlay.details
                            vm.copyApkToActivePane(
                                InstalledAppSummary(
                                    label = d.appLabel,
                                    packageName = d.packageName,
                                    versionName = d.versionName,
                                    apkPath = d.apkPath,
                                    apkSize = d.apkSize,
                                    icon = d.icon
                                )
                            )
                        },
                        onCopyDigest = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                        onClose = { vm.closeOverlay() }
                    )
                    is ActiveOverlay.InstalledApps -> InstalledAppsScreen(
                        apps = overlay.apps,
                        onInspect = { vm.inspectApk(it.apkPath, isInstalled = true) },
                        onExportApk = { vm.copyApkToActivePane(it) },
                        onClose = { vm.closeOverlay() }
                    )
                    is ActiveOverlay.Search -> SearchScreen(
                        rootLocation = overlay.rootLocation,
                        results = state.searchResults,
                        isSearching = state.isSearching,
                        onExecuteSearch = { q, content, regex, cs, arch ->
                            vm.executeSearch(q, content, regex, cs, arch)
                        },
                        onOpenResult = { vm.openSearchResult(it) },
                        onClose = { vm.closeOverlay() }
                    )
                    is ActiveOverlay.Diff -> DiffCompareScreen(
                        report = overlay.report,
                        onClose = { vm.closeOverlay() }
                    )
                    is ActiveOverlay.FolderDiff -> FolderDiffScreen(
                        report = overlay.report,
                        onClose = { vm.closeOverlay() }
                    )
                    is ActiveOverlay.DexTools -> DexToolsScreen(
                        sourcePath = overlay.sourcePath,
                        fileName = overlay.fileName,
                        bytes = overlay.bytes,
                        onOpenSmaliMethod = { title, code -> vm.openSmaliCodeSnippet(title, code) },
                        onSaveRepairedDex = { data, name -> vm.saveBytesToActivePane(data, name) },
                        onSaveMappingTxt = { txt, name -> vm.saveTextToActivePane(txt, name) },
                        onAskAi = { summary -> vm.openAiWithCustomContext(overlay.fileName, summary) },
                        onMessage = { vm.showToast(it) },
                        onClose = { vm.closeOverlay() }
                    )
                    is ActiveOverlay.ArscEditor -> ArscEditorScreen(
                        sourcePath = overlay.sourcePath,
                        fileName = overlay.fileName,
                        bytes = overlay.bytes,
                        onSaveBytes = { data, name -> vm.saveBytesToActivePane(data, name) },
                        onAskAi = { summary -> vm.openAiWithCustomContext(overlay.fileName, summary) },
                        onMessage = { vm.showToast(it) },
                        onClose = { vm.closeOverlay() }
                    )
                    is ActiveOverlay.AxmlEditor -> AxmlEditorScreen(
                        sourcePath = overlay.sourcePath,
                        fileName = overlay.fileName,
                        bytes = overlay.bytes,
                        onSaveBytes = { data, name -> vm.saveBytesToActivePane(data, name) },
                        onAskAi = { summary -> vm.openAiWithCustomContext(overlay.fileName, summary) },
                        onMessage = { vm.showToast(it) },
                        onClose = { vm.closeOverlay() }
                    )
                    is ActiveOverlay.SmaliStudio -> SmaliStudioScreen(
                        title = overlay.title,
                        initialSmali = overlay.initialSmali,
                        onSaveOutput = { txt, name -> vm.saveTextToActivePane(txt, name) },
                        onAskAi = { snippet -> vm.openAiWithCustomContext(overlay.title, snippet) },
                        onMessage = { vm.showToast(it) },
                        onClose = { vm.closeOverlay() }
                    )
                    ActiveOverlay.RemoteStorage -> {
                        val activeDir = (state.focusedPane.location as? VfsLocation.Local)?.path
                            ?: "/storage/emulated/0"
                        RemoteStorageScreen(
                            activeLocalDir = activeDir,
                            onMessage = { vm.showToast(it) },
                            onLocalChanged = { vm.refreshBoth() },
                            onClose = { vm.closeOverlay() }
                        )
                    }
                    ActiveOverlay.KeystoreManager -> {
                        val activeDir = (state.focusedPane.location as? VfsLocation.Local)?.path
                            ?: "/storage/emulated/0"
                        KeystoreManagerScreen(
                            activeLocalDir = activeDir,
                            onMessage = { vm.showToast(it) },
                            onClose = { vm.closeOverlay() }
                        )
                    }
                    ActiveOverlay.SamsungCsc -> SamsungCscScreen(
                        useRoot = state.rootModeEnabled,
                        useShizuku = state.shizukuModeEnabled,
                        onOpenEfsFolder = { p ->
                            vm.closeOverlay()
                            vm.navigateTo(state.activePane, VfsLocation.Local(p))
                        },
                        onMessage = { vm.showToast(it) },
                        onClose = { vm.closeOverlay() }
                    )
                    ActiveOverlay.Termux -> {
                        val activeDir = (state.focusedPane.location as? VfsLocation.Local)?.path
                            ?: "/storage/emulated/0"
                        TermuxScreen(
                            activePath = activeDir,
                            shizukuReady = state.shizukuModeEnabled &&
                                (state.shizukuStatus == ShizukuStatus.CONNECTED_SHELL ||
                                    state.shizukuStatus == ShizukuStatus.CONNECTED_ROOT),
                            rootReady = state.rootAvailable && state.rootModeEnabled,
                            onMessage = { vm.showToast(it) },
                            onLocalChanged = { vm.refreshBoth() },
                            onClose = { vm.closeOverlay() }
                        )
                    }
                    ActiveOverlay.AiAssistant -> {
                        val activeDir = (state.focusedPane.location as? VfsLocation.Local)?.path
                            ?: "/storage/emulated/0"
                        AiAssistantScreen(
                            messages = state.aiMessages,
                            streamingText = state.aiStreamingText,
                            isBusy = state.aiIsBusy,
                            contextLabel = state.aiContextLabel,
                            activePath = activeDir,
                            onSendPrompt = { vm.sendAiPrompt(it) },
                            onApplyAction = { msgId, act -> vm.applyAiAction(msgId, act) },
                            onDismissAction = { msgId, actId -> vm.dismissAiAction(msgId, actId) },
                            onClearChat = { vm.clearAiChat() },
                            onClearContext = { vm.clearAiContext() },
                            onMessage = { vm.showToast(it) },
                            onClose = { vm.closeOverlay() }
                        )
                    }
                    ActiveOverlay.DeviceInfo -> DeviceInfoScreen(
                        rootReady = state.rootAvailable && state.rootModeEnabled,
                        shizukuLabel = state.shizukuStatus.name,
                        onAskAi = { report ->
                            vm.openAiWithCustomContext(
                                label = "Device Info",
                                body = report,
                                autoPrompt = "Summarize my device's Android API, CPU ABIs, and APK compatibility (which APK splits/minSdk/targetSdk work best)."
                            )
                        },
                        onMessage = { vm.showToast(it) },
                        onClose = { vm.closeOverlay() }
                    )
                    ActiveOverlay.LogObserver -> LogObserverScreen(
                        shizukuReady = state.shizukuModeEnabled &&
                            (state.shizukuStatus == ShizukuStatus.CONNECTED_SHELL ||
                                state.shizukuStatus == ShizukuStatus.CONNECTED_ROOT),
                        rootReady = state.rootAvailable && state.rootModeEnabled,
                        onSendToAi = { logText, pkgFilter ->
                            vm.openAiWithCustomContext(
                                label = "Logcat ${pkgFilter.ifBlank { "Buffer" }}",
                                body = logText,
                                autoPrompt = "Analyze this Android logcat crash/error log, identify the root cause and failing package/class/method, and propose exact steps to fix it."
                            )
                        },
                        onMessage = { vm.showToast(it) },
                        onClose = { vm.closeOverlay() }
                    )
                    ActiveOverlay.RecycleBin -> RecycleBinScreen(
                        onMessage = { vm.showToast(it) },
                        onChanged = { vm.refreshBoth() },
                        onClose = { vm.closeOverlay() }
                    )
                    is ActiveOverlay.ImagePreview -> ImagePreviewScreen(
                        title = overlay.title,
                        bitmap = overlay.bitmap,
                        width = overlay.width,
                        height = overlay.height,
                        sizeBytes = overlay.sizeBytes,
                        onOpenHex = {
                            vm.openInHexEditor(
                                FileEntry(
                                    id = overlay.path,
                                    name = overlay.title,
                                    path = overlay.path,
                                    isDirectory = false,
                                    sizeBytes = overlay.sizeBytes,
                                    lastModified = 0L,
                                    category = FileCategory.IMAGE
                                )
                            )
                        },
                        onClose = { vm.closeOverlay() }
                    )
                }
            }

            // Busy Scrim
            if (state.isBusy) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        tonalElevation = 6.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(
                                color = ext.activePaneBorder,
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 2.5.dp
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = state.busyMessage ?: "Working...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // Modal Dialogs
        when (val dialog = state.activeDialog) {
            ActiveDialog.None -> Unit
            ActiveDialog.CreateItem -> CreateItemDialog(
                onDismiss = { vm.dismissDialog() },
                onCreate = { name, isFolder -> vm.createNewItem(name, isFolder) }
            )
            is ActiveDialog.Rename -> RenameDialog(
                entry = dialog.entry,
                onDismiss = { vm.dismissDialog() },
                onRename = { newName -> vm.renameItem(dialog.entry, newName) }
            )
            is ActiveDialog.DeleteConfirm -> {
                val ctx = LocalContext.current
                val allowRecycle = dialog.entries.any { e ->
                    !e.isFromArchive && !e.isSaf && !DualDexDirs.isInsideRecycle(ctx, e.path)
                }
                DeleteConfirmDialog(
                    entries = dialog.entries,
                    allowRecycle = allowRecycle,
                    onDismiss = { vm.dismissDialog() },
                    onConfirm = { permanent -> vm.deleteEntriesConfirmed(dialog.entries, permanent) }
                )
            }
            is ActiveDialog.CompressZip -> CompressZipDialog(
                entries = dialog.entries,
                onDismiss = { vm.dismissDialog() },
                onCompress = { name -> vm.compressEntries(dialog.entries, name) }
            )
            is ActiveDialog.GoToPath -> GoToPathDialog(
                currentPath = dialog.currentPath,
                onDismiss = { vm.dismissDialog() },
                onNavigate = { p ->
                    vm.dismissDialog()
                    vm.navigateTo(state.activePane, VfsLocation.Local(p))
                }
            )
            ActiveDialog.SortOptions -> SortOptionsDialog(
                currentField = state.focusedPane.sortField,
                ascending = state.focusedPane.sortAscending,
                showHidden = state.focusedPane.showHidden,
                onDismiss = { vm.dismissDialog() },
                onSelect = { field, asc -> vm.setSort(field, asc) },
                onToggleHidden = { vm.toggleShowHidden() }
            )
            ActiveDialog.ToolsMenu -> ToolsMenuDialog(
                onDismiss = { vm.dismissDialog() },
                onOpenAiAssistant = { vm.openAiAssistant() },
                onOpenTermux = { vm.openTermuxOverlay() },
                onOpenLogObserver = { vm.openLogObserver() },
                onOpenDeviceInfo = { vm.openDeviceInfo() },
                onOpenInstalledApps = { vm.openInstalledAppsBrowser() },
                onOpenSearch = { vm.openSearchOverlay() },
                onComparePanes = { vm.compareSelectedAcrossPanes() },
                onCompareFolders = { vm.compareActiveFolders() },
                onOpenSmaliStudio = { vm.openSmaliStudio() },
                onOpenRemoteStorage = { vm.openRemoteStorage() },
                onOpenKeystoreManager = { vm.openKeystoreManager() },
                onOpenSamsungCsc = { vm.openSamsungCsc() },
                onOpenRecycleBin = { vm.openRecycleBin() },
                onMountSaf = {
                    vm.dismissDialog()
                    safFolderLauncher.launch(null)
                },
                onImportFile = {
                    vm.dismissDialog()
                    importFileLauncher.launch(arrayOf("*/*"))
                }
            )
            is ActiveDialog.ApkChoice -> ApkChoiceDialog(
                entry = dialog.entry,
                onDismiss = { vm.dismissDialog() },
                onInstallApk = { vm.installApk(dialog.entry) },
                onAskAi = { vm.openAiWithEntry(dialog.entry) },
                onBrowseZip = {
                    vm.dismissDialog()
                    vm.browseApkContents(dialog.entry.path)
                },
                onOpenDexPlus = { vm.openApkDex(dialog.entry.path) },
                onOpenArsc = { vm.openApkArsc(dialog.entry.path) },
                onOpenAxml = { vm.openApkManifest(dialog.entry.path) },
                onSignApk = { vm.openApkSignDialog(dialog.entry.path, dialog.entry.name) },
                onOptimizeApk = { strip -> vm.optimizeApk(dialog.entry.path, stripSignatures = strip) },
                onInspect = { vm.inspectApk(dialog.entry.path) },
                onOpenHex = { vm.openInHexEditor(dialog.entry) },
                onProperties = { vm.openProperties(dialog.entry) }
            )
            is ActiveDialog.ApkSign -> ApkSignDialog(
                apkName = dialog.apkName,
                savedKeystores = dialog.keystores,
                onDismiss = { vm.dismissDialog() },
                onManageKeys = {
                    vm.dismissDialog()
                    vm.openKeystoreManager()
                },
                onConfirmSign = { ks, pass, alias, outName ->
                    vm.signApkWithKeystore(dialog.apkPath, ks, pass, alias, outName)
                }
            )
            is ActiveDialog.FileActions -> FileActionsDialog(
                entry = dialog.entry,
                oppositeLabel = state.oppositePane.location.shortLabel(),
                onDismiss = { vm.dismissDialog() },
                onInstallApk = { vm.installApk(dialog.entry) },
                onAskAi = { vm.openAiWithEntry(dialog.entry) },
                onOpenText = { vm.openInCodeEditor(dialog.entry) },
                onOpenHex = { vm.openInHexEditor(dialog.entry) },
                onOpenDexTools = { vm.openDexTools(dialog.entry) },
                onOpenArscEditor = { vm.openArscEditor(dialog.entry) },
                onOpenAxmlEditor = { vm.openAxmlEditor(dialog.entry) },
                onOpenSmaliStudio = { vm.openSmaliStudio(dialog.entry) },
                onCopyOpposite = {
                    vm.dismissDialog()
                    vm.copyOrMoveExplicit(listOf(dialog.entry), state.oppositePane.location, move = false)
                },
                onMoveOpposite = {
                    vm.dismissDialog()
                    vm.copyOrMoveExplicit(listOf(dialog.entry), state.oppositePane.location, move = true)
                },
                onExtractHere = { vm.extractArchive(dialog.entry, toOpposite = false) },
                onExtractOpposite = { vm.extractArchive(dialog.entry, toOpposite = true) },
                onInspectApk = { vm.openApkDex(dialog.entry.path) },
                onSignApk = { vm.openApkSignDialog(dialog.entry.path, dialog.entry.name) },
                onOptimizeApk = { strip -> vm.optimizeApk(dialog.entry.path, stripSignatures = strip) },
                onCompress = { vm.openDialog(ActiveDialog.CompressZip(listOf(dialog.entry))) },
                onRename = { vm.openDialog(ActiveDialog.Rename(dialog.entry)) },
                onCompare = { vm.startDiffWithEntry(dialog.entry) },
                onShare = {
                    vm.dismissDialog()
                    vm.shareEntry(dialog.entry)
                },
                onPermissions = { vm.openPermissionsDialog(dialog.entry) },
                onProperties = { vm.openProperties(dialog.entry) },
                onDelete = { vm.openDialog(ActiveDialog.DeleteConfirm(listOf(dialog.entry))) }
            )
            is ActiveDialog.BatchActions -> BatchActionsDialog(
                entries = dialog.entries,
                oppositeLabel = state.oppositePane.location.shortLabel(),
                onDismiss = { vm.dismissDialog() },
                onCopyOpposite = {
                    vm.dismissDialog()
                    vm.copyOrMoveExplicit(dialog.entries, state.oppositePane.location, move = false)
                },
                onMoveOpposite = {
                    vm.dismissDialog()
                    vm.copyOrMoveExplicit(dialog.entries, state.oppositePane.location, move = true)
                },
                onCompress = { vm.openDialog(ActiveDialog.CompressZip(dialog.entries)) },
                onDelete = { vm.openDialog(ActiveDialog.DeleteConfirm(dialog.entries)) },
                onCompareTwo = {
                    vm.dismissDialog()
                    val files = dialog.entries.filterNot { it.isDirectory }
                    if (files.size >= 2) vm.compareEntries(files[0], files[1])
                },
                onAskAi = { vm.openAiWithBatch(dialog.entries) },
                onBatchOptimizeApks = { strip -> vm.batchOptimizeApks(dialog.entries, stripSignatures = strip) },
                onInvertSelection = {
                    vm.dismissDialog()
                    vm.invertSelection(state.activePane)
                },
                onSelectAll = {
                    vm.dismissDialog()
                    vm.selectAll(state.activePane)
                },
                onClearSelection = {
                    vm.dismissDialog()
                    vm.clearSelection(state.activePane)
                }
            )
            is ActiveDialog.Permissions -> PermissionsDialog(
                entry = dialog.entry,
                mountPoint = dialog.mountPoint,
                mountIsRw = dialog.mountIsRw,
                onDismiss = { vm.dismissDialog() },
                onApply = { octal, recursive -> vm.applyPermissions(dialog.entry, octal, recursive) },
                onRemountRw = { rw -> vm.remountPartition(dialog.entry.path, rw) }
            )
            is ActiveDialog.Properties -> PropertiesDialog(
                data = dialog.data,
                onDismiss = { vm.dismissDialog() },
                onCopyText = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
            )
        }
    }
}
