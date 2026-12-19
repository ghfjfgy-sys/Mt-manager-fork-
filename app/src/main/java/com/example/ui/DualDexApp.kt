package com.example.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.DualDexDirs
import com.example.data.DualDexNotifications
import com.example.data.ShizukuStatus
import com.example.data.StorageAccessHelper
import com.example.model.ActiveOverlay
import com.example.model.FileCategory
import com.example.model.FileEntry
import com.example.model.InstalledAppSummary
import com.example.model.PaneSide
import com.example.model.SplitMode
import com.example.model.VfsLocation
import com.example.ui.components.ApkChoiceDialog
import com.example.ui.components.ApkSignDialog
import com.example.ui.components.ApkUpdatedInstallDialog
import com.example.ui.components.BatchActionsDialog
import com.example.ui.components.CompressZipDialog
import com.example.ui.components.CreateItemDialog
import com.example.ui.components.DeleteConfirmDialog
import com.example.ui.components.DexPickerDialog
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
import com.example.ui.screens.SecretCodesScreen
import com.example.ui.screens.SmaliStudioScreen
import com.example.ui.screens.TermuxScreen
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.DualDexTheme
import com.example.ui.theme.LocalDualDexColors
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.ThemeStyle
import kotlinx.coroutines.launch

@Composable
fun DualDexApp(vm: DualDexViewModel = viewModel()) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val appContext = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var notifEnabled by remember { mutableStateOf(DualDexNotifications.hasNotificationPermission(appContext)) }
    var allFilesAccess by remember { mutableStateOf(StorageAccessHelper.hasAllFilesAccess()) }
    var installUnknownAllowed by remember { mutableStateOf(StorageAccessHelper.canInstallPackages(appContext)) }
    var storageBannerDismissed by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val nowGranted = StorageAccessHelper.hasAllFilesAccess()
                val changed = nowGranted != allFilesAccess
                allFilesAccess = nowGranted
                val nowInstallAllowed = StorageAccessHelper.canInstallPackages(appContext)
                val installChanged = nowInstallAllowed != installUnknownAllowed
                installUnknownAllowed = nowInstallAllowed
                notifEnabled = DualDexNotifications.hasNotificationPermission(appContext)
                if (changed && nowGranted) {
                    DualDexDirs.ensureStructure(appContext)
                    vm.refreshBoth()
                    vm.showToast("Internal Storage access granted")
                }
                if (installChanged && nowInstallAllowed) {
                    vm.showToast("Install unknown apps enabled")
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notifEnabled = granted || DualDexNotifications.hasNotificationPermission(appContext)
        vm.showToast(if (notifEnabled) "Notifications enabled" else "Notifications disabled")
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !DualDexNotifications.hasNotificationPermission(appContext) &&
            !vm.hasAskedNotificationPerm()
        ) {
            vm.markNotificationPermAsked()
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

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

    DualDexTheme(themeMode = state.themeMode, themeStyle = state.themeStyle) {
        val ext = LocalDualDexColors.current
        val isDarkNow = LocalIsDarkTheme.current

        Box(modifier = Modifier.fillMaxSize()) {
            // Ambient blurred liquid-glass backdrop for iPhone Glass theme style
            if (state.themeStyle == ThemeStyle.IPHONE_GLASS) {
                val baseStart = if (isDarkNow) Color(0xFF070B16) else Color(0xFFE7EFFA)
                val baseMid = if (isDarkNow) Color(0xFF0E1730) else Color(0xFFF4F7FD)
                val baseEnd = if (isDarkNow) Color(0xFF091224) else Color(0xFFE3ECFA)
                val orb1 = if (isDarkNow) Color(0x550A84FF) else Color(0x455AC8FA)
                val orb2 = if (isDarkNow) Color(0x44BF5AF2) else Color(0x38AF52DE)
                val orb3 = if (isDarkNow) Color(0x3864D2FF) else Color(0x4034C759)
                val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(64.dp) else Modifier
                Canvas(modifier = Modifier.fillMaxSize().then(blurMod)) {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(baseStart, baseMid, baseEnd),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height)
                        )
                    )
                    drawCircle(color = orb1, radius = size.minDimension * 0.55f, center = Offset(size.width * 0.18f, size.height * 0.22f))
                    drawCircle(color = orb2, radius = size.minDimension * 0.50f, center = Offset(size.width * 0.85f, size.height * 0.48f))
                    drawCircle(color = orb3, radius = size.minDimension * 0.45f, center = Offset(size.width * 0.28f, size.height * 0.86f))
                }
            }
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
                        onOpenSecretCodes = {
                            scope.launch { drawerState.close() }
                            vm.openSecretCodes()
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
                        notificationsEnabled = notifEnabled,
                        onRequestNotifications = {
                            scope.launch { drawerState.close() }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !DualDexNotifications.hasNotificationPermission(appContext)
                            ) {
                                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                runCatching {
                                    val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                        putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    appContext.startActivity(i)
                                }
                            }
                        },
                        allFilesAccess = allFilesAccess,
                        onRequestAllFilesAccess = {
                            scope.launch { drawerState.close() }
                            StorageAccessHelper.openAllFilesAccessSettings(appContext)
                        },
                        installUnknownAllowed = installUnknownAllowed,
                        onRequestInstallUnknown = {
                            scope.launch { drawerState.close() }
                            StorageAccessHelper.openUnknownSourcesSettings(appContext)
                        },
                        onCycleThemeMode = {
                            vm.cycleThemeMode()
                        },
                        themeStyle = state.themeStyle,
                        onSelectThemeStyle = { style ->
                            vm.setThemeStyle(style)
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
                    containerColor = if (state.themeStyle == ThemeStyle.IPHONE_GLASS) Color.Transparent else MaterialTheme.colorScheme.background,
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

                        Column(modifier = Modifier.fillMaxSize()) {
                            if (!allFilesAccess && !storageBannerDismissed) {
                                Surface(
                                    color = ext.activePaneHeader,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "Allow Internal Storage access to copy, move, and edit files freely.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = { StorageAccessHelper.openAllFilesAccessSettings(appContext) }
                                        ) {
                                            Text("Grant", color = ext.activePaneBorder)
                                        }
                                        TextButton(onClick = { storageBannerDismissed = true }) {
                                            Text("Later")
                                        }
                                    }
                                }
                            }
                            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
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
                                    onRefresh = { vm.refreshPane(PaneSide.LEFT) },
                                    onMountSafForPath = { p ->
                                        val rel = p.replace('\\', '/').substringAfter("/0/", "Android/data").trim('/')
                                        safFolderLauncher.launch(StorageAccessHelper.buildAndroidFolderSafUri(rel))
                                    },
                                    onRequestShizuku = { vm.onShizukuAction() },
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
                                    onRefresh = { vm.refreshPane(PaneSide.RIGHT) },
                                    onMountSafForPath = { p ->
                                        val rel = p.replace('\\', '/').substringAfter("/0/", "Android/data").trim('/')
                                        safFolderLauncher.launch(StorageAccessHelper.buildAndroidFolderSafUri(rel))
                                    },
                                    onRequestShizuku = { vm.onShizukuAction() },
                                    modifier = Modifier.weight(1f)
                                )
                            }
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
                        onCompareBak = { vm.compareWithBak(overlay.doc.sourcePath) },
                        onRestoreBak = { vm.restoreBakByPath(overlay.doc.sourcePath) },
                        onSave = { vm.saveEditorDocument() },
                        onSaveArchiveAndSign = { signApk -> vm.saveEditorToArchive(signApk) },
                        onClose = { vm.closeOverlay() }
                    )
                    is ActiveOverlay.Hex -> HexEditorScreen(
                        doc = overlay.doc,
                        onSelectOffset = { vm.selectHexOffset(it) },
                        onPatchByte = { offset, b -> vm.patchHexByte(offset, b) },
                        onUndo = { vm.undoHexPatch() },
                        onSave = { vm.saveHexDocument() },
                        onSaveArchiveAndSign = { signApk -> vm.saveHexToArchive(signApk) },
                        onLoadPage = { vm.loadHexPage(it) },
                        onSearch = { pat, ascii -> vm.searchHexPattern(pat, ascii) },
                        onClose = { vm.closeOverlay() }
                    )
                    is ActiveOverlay.Apk -> ApkInspectorScreen(
                        details = overlay.details,
                        onBrowseContents = { vm.browseApkContents(it) },
                        onOpenDexEntry = { dexName ->
                            if (dexName.isBlank()) vm.openApkDex(overlay.details.apkPath, askPickerIfMulti = true)
                            else vm.openApkDex(overlay.details.apkPath, dexName, askPickerIfMulti = false)
                        },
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
                        onClose = { vm.closeOverlay() },
                        lastExportedApkName = state.lastExportedApkName,
                        onOpenExtractedFolder = { vm.openExtractedApksFolder() }
                    )
                    is ActiveOverlay.InstalledApps -> InstalledAppsScreen(
                        apps = overlay.apps,
                        onInspect = { vm.inspectApk(it.apkPath, isInstalled = true) },
                        onExportApk = { vm.copyApkToActivePane(it) },
                        onClose = { vm.closeOverlay() },
                        lastExportedApkName = state.lastExportedApkName,
                        onOpenExtractedFolder = { vm.openExtractedApksFolder() }
                    )
                    is ActiveOverlay.Search -> SearchScreen(
                        rootLocation = overlay.rootLocation,
                        results = state.searchResults,
                        searchHistory = state.searchHistory,
                        isSearching = state.isSearching,
                        onExecuteSearch = { q, content, regex, cs, arch, sc, deepBin, record ->
                            vm.executeSearch(q, content, regex, cs, arch, sc, deepBin, record)
                        },
                        onCancelSearch = { vm.cancelSearch() },
                        onClearHistory = { vm.clearSearchHistory() },
                        onOpenResult = { vm.openSearchResult(it) },
                        onJumpToFolder = { vm.jumpToSearchResultFolder(it) },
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
                        multiDexEntries = overlay.multiDexEntries,
                        availableApkDexNames = overlay.availableApkDexNames,
                        onPickApkDex = overlay.apkPath?.let { path ->
                            {
                                val loaded = overlay.multiDexEntries.map { it.name }.ifEmpty { listOf(overlay.fileName) }
                                vm.reopenApkDexPicker(path, loaded)
                            }
                        },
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
                        onSaveToArchive = { arch, ep, data, sign, closeAfter ->
                            vm.saveArchiveEntryBytes(arch, ep, data, sign, closeAfter)
                        },
                        onAskAi = { summary -> vm.openAiWithCustomContext(overlay.fileName, summary) },
                        onMessage = { vm.showToast(it) },
                        onClose = { vm.closeOverlay() }
                    )
                    is ActiveOverlay.AxmlEditor -> AxmlEditorScreen(
                        sourcePath = overlay.sourcePath,
                        fileName = overlay.fileName,
                        bytes = overlay.bytes,
                        onSaveBytes = { data, name -> vm.saveBytesToActivePane(data, name) },
                        onSaveToArchive = { arch, ep, data, sign, closeAfter ->
                            vm.saveArchiveEntryBytes(arch, ep, data, sign, closeAfter)
                        },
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
                            defaultKeystoreName = state.defaultKeystoreName,
                            onSetDefaultKeystore = { vm.setDefaultKeystore(it) },
                            onMessage = { vm.showToast(it) },
                            onClose = { vm.closeOverlay() }
                        )
                    }
                    ActiveOverlay.SamsungCsc -> SamsungCscScreen(
                        useRoot = state.rootModeEnabled,
                        useShizuku = state.shizukuModeEnabled,
                        onOpenEfsFolder = { p ->
                            vm.dismissOverlaysToRoot()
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
                            sessions = state.aiSessions,
                            activeSessionId = state.activeAiSessionId,
                            activeSessionTitle = state.activeAiSessionTitle,
                            messages = state.aiMessages,
                            streamingText = state.aiStreamingText,
                            statusText = state.aiStreamingStatus,
                            isBusy = state.aiIsBusy,
                            reasoningLevel = state.aiReasoningLevel,
                            autoContinue = state.aiAutoContinue,
                            autoApplyAndContinue = state.aiAutoApplyAndContinue,
                            continueRound = state.aiContinueRound,
                            contextLabel = state.aiContextLabel,
                            activePath = activeDir,
                            onSelectReasoning = { vm.setAiReasoningLevel(it) },
                            onToggleAutoContinue = { vm.setAiAutoContinue(it) },
                            onToggleAutoApplyAndContinue = { vm.setAiAutoApplyAndContinue(it) },
                            onAutoApplyAndRunMessage = { msgId, list -> vm.enableAutoApplyAndRunMessage(msgId, list) },
                            onNewChat = { vm.newAiChat() },
                            onSelectSession = { vm.switchAiSession(it) },
                            onDeleteSession = { vm.deleteAiSession(it) },
                            onDeleteAllSessions = { vm.deleteAllAiChats() },
                            onSendPrompt = { vm.sendAiPrompt(it) },
                            onStopAi = { vm.stopAiRun() },
                            onRetryLast = { vm.retryLastAiTurn() },
                            onContinueTask = { vm.continueAiTask(it) },
                            onApplyAction = { msgId, act -> vm.applyAiAction(msgId, act) },
                            onApplyAllActions = { msgId, list, force -> vm.applyAllAiActions(msgId, list, force) },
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
                    ActiveOverlay.SecretCodes -> SecretCodesScreen(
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
                onOpenSecretCodes = { vm.openSecretCodes() },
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
            is ActiveDialog.DexPicker -> DexPickerDialog(
                apkName = dialog.apkName,
                dexEntries = dialog.dexEntries,
                preselected = dialog.preselected,
                onDismiss = { vm.dismissDialog() },
                onOpenSelected = { selectedNames ->
                    vm.openApkDexSelection(dialog.apkPath, selectedNames)
                }
            )
            is ActiveDialog.ApkUpdatedInstall -> ApkUpdatedInstallDialog(
                apkName = dialog.apkFile.name,
                bakName = dialog.bakFile?.name,
                signed = dialog.signed,
                savedToFallbackCopy = dialog.savedToFallbackCopy,
                onDismiss = { vm.dismissDialog() },
                onInstall = {
                    val installEntry = FileEntry(
                        id = dialog.apkFile.absolutePath,
                        name = dialog.apkFile.name,
                        path = dialog.apkFile.absolutePath,
                        isDirectory = false,
                        sizeBytes = dialog.apkFile.length(),
                        lastModified = dialog.apkFile.lastModified(),
                        category = FileCategory.APK
                    )
                    if (com.example.data.SplitApkConverter.isSplitBundle(dialog.apkFile.name)) {
                        vm.installSplitBundle(installEntry)
                    } else {
                        vm.installApk(installEntry)
                    }
                },
                onOpenFolder = if (dialog.savedToFallbackCopy) {
                    {
                        vm.dismissDialog()
                        vm.dismissOverlaysToRoot()
                        dialog.apkFile.parent?.let { parentPath ->
                            vm.navigateTo(state.activePane, VfsLocation.Local(parentPath))
                        }
                    }
                } else null
            )
            is ActiveDialog.ApkChoice -> {
                val targetApkPath = if (dialog.entry.isFromArchive && dialog.entry.archivePath != null) {
                    "${dialog.entry.archivePath}!/${dialog.entry.archiveEntryPath ?: dialog.entry.name}"
                } else {
                    dialog.entry.path
                }
                ApkChoiceDialog(
                    entry = dialog.entry,
                    onDismiss = { vm.dismissDialog() },
                    onInstallApk = { vm.installApk(dialog.entry) },
                    onAskAi = { vm.openAiWithEntry(dialog.entry) },
                    onBrowseZip = {
                        vm.dismissDialog()
                        vm.browseApkContents(dialog.entry.path)
                    },
                    onOpenDexPlus = { vm.openApkDex(targetApkPath) },
                    onOpenArsc = { vm.openApkArsc(targetApkPath) },
                    onOpenAxml = { vm.openApkManifest(targetApkPath) },
                    onSignApk = { vm.openApkSignDialog(targetApkPath, dialog.entry.name) },
                    onOptimizeApk = { strip -> vm.optimizeApk(targetApkPath, stripSignatures = strip) },
                    onInspect = { vm.inspectApk(targetApkPath) },
                    onOpenHex = { vm.openInHexEditor(dialog.entry) },
                    onProperties = { vm.openProperties(dialog.entry) },
                    onConvertSplitToApk = { vm.convertSplitBundleToApk(dialog.entry) },
                    onInstallSplitBundle = { vm.installSplitBundle(dialog.entry) }
                )
            }
            is ActiveDialog.ApkSign -> ApkSignDialog(
                apkName = dialog.apkName,
                savedKeystores = dialog.keystores,
                defaultKeystoreName = state.defaultKeystoreName,
                onDismiss = { vm.dismissDialog() },
                onManageKeys = {
                    vm.dismissDialog()
                    vm.openKeystoreManager()
                },
                onSignWithTempKey = { outName ->
                    vm.signApkWithTempKey(dialog.apkPath, outName)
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
                onDelete = { vm.openDialog(ActiveDialog.DeleteConfirm(listOf(dialog.entry))) },
                onRestoreBak = { vm.restoreFromBak(dialog.entry) },
                onSwapBak = { vm.swapWithBak(dialog.entry) },
                onCompareBak = { vm.compareWithBak(dialog.entry.path) }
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
