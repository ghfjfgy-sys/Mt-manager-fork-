package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.FileRepository
import com.example.data.ShizukuStatus
import com.example.model.BookmarkItem
import com.example.model.RecentFileItem
import com.example.model.StorageMount
import com.example.model.VfsLocation
import com.example.ui.theme.LocalDualDexColors
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.ThemeStyle

@Composable
fun DualDexDrawerContent(
    mounts: List<StorageMount>,
    bookmarks: List<BookmarkItem>,
    recentFiles: List<RecentFileItem>,
    showHidden: Boolean,
    rootAvailable: Boolean,
    rootModeEnabled: Boolean,
    shizukuStatus: ShizukuStatus,
    shizukuUid: Int?,
    shizukuModeEnabled: Boolean,
    themeMode: ThemeMode,
    onNavigateMount: (VfsLocation) -> Unit,
    onMountSafFolder: () -> Unit,
    onImportFile: () -> Unit,
    onOpenInstalledApps: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenDiff: () -> Unit,
    onOpenFolderDiff: () -> Unit,
    onOpenSmaliStudio: () -> Unit,
    onOpenRemoteStorage: () -> Unit,
    onOpenKeystoreManager: () -> Unit,
    onOpenSamsungCsc: () -> Unit,
    onOpenTermux: () -> Unit,
    onOpenAiAssistant: () -> Unit,
    onOpenDeviceInfo: () -> Unit,
    onOpenSecretCodes: () -> Unit = {},
    onOpenLogObserver: () -> Unit,
    onOpenDualDexFolder: () -> Unit,
    onOpenRecycleBin: () -> Unit,
    onToggleShowHidden: () -> Unit,
    onToggleRootMode: () -> Unit,
    onShizukuAction: () -> Unit,
    notificationsEnabled: Boolean,
    onRequestNotifications: () -> Unit,
    allFilesAccess: Boolean,
    onRequestAllFilesAccess: () -> Unit,
    installUnknownAllowed: Boolean = false,
    onRequestInstallUnknown: () -> Unit = {},
    onCycleThemeMode: () -> Unit,
    themeStyle: ThemeStyle = ThemeStyle.DUALDEX,
    onSelectThemeStyle: (ThemeStyle) -> Unit = {},
    onRemoveBookmark: (String) -> Unit,
    onOpenRecent: (RecentFileItem) -> Unit
) {
    val ext = LocalDualDexColors.current
    val isDarkNow = LocalIsDarkTheme.current
    val isMt = themeStyle == ThemeStyle.MT_MANAGER

    val systemIds = setOf(
        "root_fs", "system_fs", "system_ro", "system_app",
        "vendor_fs", "vendor_ro", "data_fs", "data_root",
        "efs_fs", "samsung_efs", "efs_imei_fs", "android_data", "android_obb"
    )
    val userMounts = mounts.filterNot { it.id in systemIds }
    val systemMounts = mounts.filter { it.id in systemIds }

    val shizukuConnected = shizukuStatus == ShizukuStatus.CONNECTED_SHELL || shizukuStatus == ShizukuStatus.CONNECTED_ROOT
    val shizukuLabel = when {
        shizukuStatus == ShizukuStatus.CONNECTED_ROOT && shizukuModeEnabled -> "Shizuku: ROOT (uid=0)"
        shizukuStatus == ShizukuStatus.CONNECTED_SHELL && shizukuModeEnabled -> "Shizuku: SHELL (uid=${shizukuUid ?: 2000})"
        shizukuConnected && !shizukuModeEnabled -> "Shizuku: PAUSED (Tap to enable)"
        shizukuStatus == ShizukuStatus.CONNECTING -> "Shizuku: Connecting..."
        shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED -> "Shizuku: Tap to Grant Access"
        shizukuStatus == ShizukuStatus.ERROR -> "Shizuku: Error (Tap to retry)"
        else -> "Shizuku / Next: Not Running"
    }
    val shizukuTint = when {
        shizukuStatus == ShizukuStatus.CONNECTED_ROOT && shizukuModeEnabled -> ext.folderColor
        shizukuStatus == ShizukuStatus.CONNECTED_SHELL && shizukuModeEnabled -> ext.apkColor
        shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED -> ext.activePaneBorder
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    ModalDrawerSheet(
        modifier = Modifier.width(304.dp),
        drawerContainerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
        ) {
            // Brand Header (MT Light uses classic steel-blue header; Dark uses clean matte surface)
            val headerBg = if (isMt && !isDarkNow) Color(0xFF35688B) else ext.activePaneHeader
            val headerFg = if (isMt && !isDarkNow) Color.White else MaterialTheme.colorScheme.onSurface
            val headerSub = if (isMt && !isDarkNow) Color(0xFFD6E9F8) else MaterialTheme.colorScheme.onSurfaceVariant
            val headerAccent = if (isMt && !isDarkNow) Color.White else ext.activePaneBorder

            var secretTapCount by remember { mutableIntStateOf(0) }
            var showDevCredit by remember { mutableStateOf(false) }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(headerBg)
                    .padding(horizontal = 16.dp, vertical = 18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = headerAccent.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(if (isMt) 4.dp else 8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(if (isMt) 4.dp else 8.dp))
                            .clickable {
                                val next = secretTapCount + 1
                                if (next >= 7) {
                                    secretTapCount = 0
                                    showDevCredit = true
                                } else {
                                    secretTapCount = next
                                }
                            }
                            .testTag("drawer_brand_icon")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FolderSpecial,
                            contentDescription = "DualDex",
                            tint = headerAccent,
                            modifier = Modifier
                                .padding(8.dp)
                                .size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isMt) "MT · DualDex" else "DualDex",
                            style = MaterialTheme.typography.titleLarge,
                            color = headerFg
                        )
                        Text(
                            text = "Dual-Pane File & APK Toolkit",
                            style = MaterialTheme.typography.labelMedium,
                            color = headerSub,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val (themeIcon, themeLabel) = when (themeMode) {
                        ThemeMode.DARK -> Icons.Filled.DarkMode to "Theme: Dark (tap to switch)"
                        ThemeMode.LIGHT -> Icons.Filled.LightMode to "Theme: Light (tap to switch)"
                        ThemeMode.SYSTEM -> Icons.Filled.SettingsBrightness to "Theme: Auto (tap to switch)"
                    }
                    IconButton(
                        onClick = onCycleThemeMode,
                        modifier = Modifier.testTag("drawer_theme_toggle")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(if (isMt) 4.dp else 8.dp))
                                .background(headerAccent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = themeIcon,
                                contentDescription = themeLabel,
                                tint = headerAccent,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }

            if (showDevCredit) {
                val devName = stringResource(R.string.developer_credit)
                AlertDialog(
                    onDismissRequest = { showDevCredit = false },
                    icon = {
                        Icon(
                            imageVector = Icons.Filled.Android,
                            contentDescription = null,
                            tint = ext.apkColor,
                            modifier = Modifier.size(32.dp)
                        )
                    },
                    title = {
                        Text(
                            text = "DualDex Signature",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Developer",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                color = ext.activePaneHeader,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = devName,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = ext.activePaneBorder,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showDevCredit = false }) {
                            Text("OK")
                        }
                    }
                )
            }

            if (isMt) {
                // ---- Authentic MT Manager Category Ordering ----
                // 1. Bookmarks pinned at top
                BookmarksSection(bookmarks, onNavigateMount, onRemoveBookmark)
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = ext.borderSubtle)

                // 2. Local Storage & Mounts
                DrawerSectionTitle("LOCAL STORAGE")
                StorageMountsList(userMounts, onNavigateMount)
                DrawerActionRow(Icons.Filled.FolderSpecial, ext.activePaneBorder, "DualDex/ (apks · keys · .recycle)", "drawer_dualdex_folder", onOpenDualDexFolder)
                DrawerActionRow(Icons.Filled.CreateNewFolder, ext.apkColor, "Mount Device Folder (SAF)", "drawer_mount_saf", onMountSafFolder)
                DrawerActionRow(Icons.Filled.UploadFile, ext.folderColor, "Import File to Active Pane", "drawer_import_file", onImportFile)

                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = ext.borderSubtle)

                // 3. History & Recycle Bin
                DrawerSectionTitle("HISTORY & RECYCLE")
                DrawerActionRow(Icons.Filled.RestoreFromTrash, ext.folderColor, "Recycle Bin (.recycle · 7d)", "drawer_recycle_bin", onOpenRecycleBin)
                RecentFilesList(recentFiles, onOpenRecent)

                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = ext.borderSubtle)

                // 4. Extract APKs & Remote Management (matches MT "Extract APK" & "Remote Management")
                DrawerSectionTitle("EXTRACT & REMOTE")
                DrawerActionRow(Icons.Filled.Android, ext.apkColor, "Installed APKs (Extract / Sign)", "drawer_apk_inspector", onOpenInstalledApps)
                DrawerActionRow(Icons.Filled.Storage, ext.codeColor, "Remote Management (FTP/SMB/SFTP/DAV)", "drawer_remote_storage", onOpenRemoteStorage)

                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = ext.borderSubtle)

                // 5. Toolkit & Reverse Engineering
                DrawerSectionTitle("TOOLKIT & REVERSE TOOLS")
                DrawerActionRow(Icons.Filled.Search, ext.activePaneBorder, "Deep File & Content Search", "drawer_search", onOpenSearch)
                DrawerActionRow(Icons.AutoMirrored.Filled.CompareArrows, ext.codeColor, "Compare Files (Dual Window)", "drawer_diff", onOpenDiff)
                DrawerActionRow(Icons.AutoMirrored.Filled.CompareArrows, ext.apkColor, "Compare Both Folders", "drawer_folder_diff", onOpenFolderDiff)
                DrawerActionRow(Icons.Filled.Description, ext.activePaneBorder, "Smali Studio (Java / CFG)", "drawer_smali_studio", onOpenSmaliStudio)
                DrawerActionRow(Icons.Filled.FolderSpecial, ext.folderColor, "Custom Signature Keys", "drawer_keys", onOpenKeystoreManager)
                DrawerActionRow(Icons.Filled.Terminal, ext.apkColor, "Termux & Shell Console", "drawer_termux", onOpenTermux)
                DrawerActionRow(Icons.Filled.BugReport, MaterialTheme.colorScheme.error, "Log Observer (Logcat → AI)", "drawer_log_observer", onOpenLogObserver)
                DrawerActionRow(Icons.Filled.PhoneAndroid, ext.codeColor, "Device Info & Hardware", "drawer_device_info", onOpenDeviceInfo)
                DrawerActionRow(Icons.Filled.Dialpad, ext.activePaneBorder, "Secret & Repair Codes", "drawer_secret_codes", onOpenSecretCodes)
                DrawerActionRow(Icons.Filled.Storage, ext.folderColor, "Samsung EFS / CSC", "drawer_samsung_csc", onOpenSamsungCsc)
                DrawerActionRow(Icons.Filled.AutoAwesome, ext.activePaneBorder, "DualDex AI (Gemini Assistant)", "drawer_ai_assistant", onOpenAiAssistant)

                if (systemMounts.isNotEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = ext.borderSubtle)
                    DrawerSectionTitle("SYSTEM & EFS")
                    SystemMountsList(systemMounts, onNavigateMount)
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = ext.borderSubtle)

                // 6. Root / Shizuku & Permissions
                AccessAndViewSection(
                    shizukuLabel = shizukuLabel,
                    shizukuTint = shizukuTint,
                    rootAvailable = rootAvailable,
                    rootModeEnabled = rootModeEnabled,
                    allFilesAccess = allFilesAccess,
                    installUnknownAllowed = installUnknownAllowed,
                    notificationsEnabled = notificationsEnabled,
                    showHidden = showHidden,
                    onShizukuAction = onShizukuAction,
                    onToggleRootMode = onToggleRootMode,
                    onRequestAllFilesAccess = onRequestAllFilesAccess,
                    onRequestInstallUnknown = onRequestInstallUnknown,
                    onRequestNotifications = onRequestNotifications,
                    onToggleShowHidden = onToggleShowHidden
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = ext.borderSubtle)

                // 7. Theme Selector at bottom in MT mode
                ThemeStyleSection(themeStyle, onSelectThemeStyle)
            } else {
                // ---- Standard / iOS / One UI 9 Ordering ----
                ThemeStyleSection(themeStyle, onSelectThemeStyle)
                HorizontalDivider(modifier = Modifier.padding(top = 6.dp, bottom = 4.dp), color = ext.borderSubtle)

                DrawerSectionTitle("STORAGE")
                StorageMountsList(userMounts, onNavigateMount)
                DrawerActionRow(Icons.Filled.FolderSpecial, ext.activePaneBorder, "DualDex/ (apks · keys · .recycle)", "drawer_dualdex_folder", onOpenDualDexFolder)
                DrawerActionRow(Icons.Filled.RestoreFromTrash, ext.folderColor, "Recycle Bin (.recycle · 7d)", "drawer_recycle_bin", onOpenRecycleBin)
                DrawerActionRow(Icons.Filled.CreateNewFolder, ext.apkColor, "Mount Device Folder (SAF)", "drawer_mount_saf", onMountSafFolder)
                DrawerActionRow(Icons.Filled.UploadFile, ext.folderColor, "Import File to Active Pane", "drawer_import_file", onImportFile)

                if (systemMounts.isNotEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ext.borderSubtle)
                    DrawerSectionTitle("SYSTEM & EFS")
                    SystemMountsList(systemMounts, onNavigateMount)
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ext.borderSubtle)

                DrawerSectionTitle("TOOLS & NETWORK")
                DrawerActionRow(Icons.Filled.AutoAwesome, ext.activePaneBorder, "DualDex AI (Gemini Assistant)", "drawer_ai_assistant", onOpenAiAssistant)
                DrawerActionRow(Icons.Filled.Terminal, ext.apkColor, "Termux & Shell Console", "drawer_termux", onOpenTermux)
                DrawerActionRow(Icons.Filled.BugReport, MaterialTheme.colorScheme.error, "Log Observer (Logcat → AI)", "drawer_log_observer", onOpenLogObserver)
                DrawerActionRow(Icons.Filled.PhoneAndroid, ext.codeColor, "Device Info & Hardware", "drawer_device_info", onOpenDeviceInfo)
                DrawerActionRow(Icons.Filled.Dialpad, ext.activePaneBorder, "Secret & Repair Codes", "drawer_secret_codes", onOpenSecretCodes)
                DrawerActionRow(Icons.Filled.Android, ext.apkColor, "Installed APKs (Extract / Sign)", "drawer_apk_inspector", onOpenInstalledApps)
                DrawerActionRow(Icons.Filled.Storage, ext.codeColor, "Remote (DAV/SFTP/FTP/SMB)", "drawer_remote_storage", onOpenRemoteStorage)
                DrawerActionRow(Icons.Filled.Description, ext.activePaneBorder, "Smali Studio (Java / CFG)", "drawer_smali_studio", onOpenSmaliStudio)
                DrawerActionRow(Icons.Filled.FolderSpecial, ext.folderColor, "Custom Signature Keys", "drawer_keys", onOpenKeystoreManager)
                DrawerActionRow(Icons.Filled.Storage, ext.folderColor, "Samsung EFS / CSC", "drawer_samsung_csc", onOpenSamsungCsc)
                DrawerActionRow(Icons.Filled.Search, ext.activePaneBorder, "Deep File & Content Search", "drawer_search", onOpenSearch)
                DrawerActionRow(Icons.AutoMirrored.Filled.CompareArrows, ext.codeColor, "Compare Files (Dual Window)", "drawer_diff", onOpenDiff)
                DrawerActionRow(Icons.AutoMirrored.Filled.CompareArrows, ext.apkColor, "Compare Both Folders", "drawer_folder_diff", onOpenFolderDiff)

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ext.borderSubtle)

                AccessAndViewSection(
                    shizukuLabel = shizukuLabel,
                    shizukuTint = shizukuTint,
                    rootAvailable = rootAvailable,
                    rootModeEnabled = rootModeEnabled,
                    allFilesAccess = allFilesAccess,
                    installUnknownAllowed = installUnknownAllowed,
                    notificationsEnabled = notificationsEnabled,
                    showHidden = showHidden,
                    onShizukuAction = onShizukuAction,
                    onToggleRootMode = onToggleRootMode,
                    onRequestAllFilesAccess = onRequestAllFilesAccess,
                    onRequestInstallUnknown = onRequestInstallUnknown,
                    onRequestNotifications = onRequestNotifications,
                    onToggleShowHidden = onToggleShowHidden
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ext.borderSubtle)
                BookmarksSection(bookmarks, onNavigateMount, onRemoveBookmark)

                if (recentFiles.isNotEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ext.borderSubtle)
                    DrawerSectionTitle("RECENT FILES")
                    RecentFilesList(recentFiles, onOpenRecent)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ThemeStyleSection(
    themeStyle: ThemeStyle,
    onSelectThemeStyle: (ThemeStyle) -> Unit
) {
    val ext = LocalDualDexColors.current
    DrawerSectionTitle("THEME STYLE")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ThemeStyle.entries.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rowItems.forEach { st ->
                    val selected = st == themeStyle
                    val accent = when (st) {
                        ThemeStyle.DUALDEX -> Color(0xFF38BDF8)
                        ThemeStyle.MT_MANAGER -> Color(0xFF3A8EE6)
                        ThemeStyle.IPHONE_GLASS -> Color(0xFF64D2FF)
                        ThemeStyle.SAMSUNG_ONEUI9 -> Color(0xFF3E91FF)
                    }
                    val cardBg = when (st) {
                        ThemeStyle.DUALDEX -> Color(0xFF131922)
                        ThemeStyle.MT_MANAGER -> Color(0xFF29292C)
                        ThemeStyle.IPHONE_GLASS -> Color(0xFF1C2747)
                        ThemeStyle.SAMSUNG_ONEUI9 -> Color(0xFF0A0A0D)
                    }
                    val cardCorner = when (st) {
                        ThemeStyle.IPHONE_GLASS -> 14.dp
                        ThemeStyle.SAMSUNG_ONEUI9 -> 16.dp
                        ThemeStyle.MT_MANAGER -> 4.dp
                        ThemeStyle.DUALDEX -> 10.dp
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(cardCorner))
                            .background(
                                if (selected) accent.copy(alpha = 0.16f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            )
                            .border(
                                width = if (selected) 1.5.dp else 0.6.dp,
                                color = if (selected) accent else ext.borderSubtle,
                                shape = RoundedCornerShape(cardCorner)
                            )
                            .clickable { onSelectThemeStyle(st) }
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                            .testTag("theme_style_${st.name.lowercase()}"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(18.dp)
                                .clip(
                                    RoundedCornerShape(
                                        when (st) {
                                            ThemeStyle.IPHONE_GLASS, ThemeStyle.SAMSUNG_ONEUI9 -> 9.dp
                                            ThemeStyle.MT_MANAGER -> 2.dp
                                            ThemeStyle.DUALDEX -> 4.dp
                                        }
                                    )
                                )
                                .background(cardBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(if (st == ThemeStyle.SAMSUNG_ONEUI9) 34.dp else 24.dp)
                                    .height(if (st == ThemeStyle.MT_MANAGER) 3.dp else 4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(accent)
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = st.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = st.subtitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageMountsList(
    userMounts: List<StorageMount>,
    onNavigateMount: (VfsLocation) -> Unit
) {
    val ext = LocalDualDexColors.current
    userMounts.forEach { mount ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onNavigateMount(mount.location) }
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (mount.isSafMount) Icons.Filled.FolderSpecial else Icons.Filled.Storage,
                contentDescription = mount.label,
                tint = if (mount.isSafMount) ext.apkColor else ext.activePaneBorder,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(mount.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    mount.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (mount.totalBytes > 0L) {
                    Spacer(modifier = Modifier.height(3.dp))
                    val usedFraction = ((mount.totalBytes - mount.freeBytes).toFloat() / mount.totalBytes.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { usedFraction },
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                        color = ext.activePaneBorder,
                        trackColor = ext.borderSubtle
                    )
                    Text(
                        text = "${FileRepository.formatSize(mount.freeBytes)} free",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SystemMountsList(
    systemMounts: List<StorageMount>,
    onNavigateMount: (VfsLocation) -> Unit
) {
    val ext = LocalDualDexColors.current
    systemMounts.forEach { mount ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onNavigateMount(mount.location) }
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Folder,
                contentDescription = mount.label,
                tint = if (mount.id.startsWith("efs")) ext.folderColor else ext.codeColor,
                modifier = Modifier.size(19.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(mount.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    mount.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun AccessAndViewSection(
    shizukuLabel: String,
    shizukuTint: Color,
    rootAvailable: Boolean,
    rootModeEnabled: Boolean,
    allFilesAccess: Boolean,
    installUnknownAllowed: Boolean,
    notificationsEnabled: Boolean,
    showHidden: Boolean,
    onShizukuAction: () -> Unit,
    onToggleRootMode: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onRequestInstallUnknown: () -> Unit,
    onRequestNotifications: () -> Unit,
    onToggleShowHidden: () -> Unit
) {
    val ext = LocalDualDexColors.current
    DrawerSectionTitle("ACCESS & VIEW")
    DrawerActionRow(Icons.Filled.Android, shizukuTint, shizukuLabel, "drawer_toggle_shizuku", onShizukuAction)
    DrawerActionRow(
        icon = Icons.Filled.FolderSpecial,
        tint = if (rootAvailable && rootModeEnabled) ext.folderColor else MaterialTheme.colorScheme.onSurfaceVariant,
        label = when {
            rootAvailable && rootModeEnabled -> "Root (su): ACTIVE"
            rootModeEnabled -> "Root (su): ON (No su found)"
            else -> "Root (su): OFF"
        },
        tag = "drawer_toggle_root",
        onClick = onToggleRootMode
    )
    DrawerActionRow(
        Icons.Filled.Storage,
        if (allFilesAccess) ext.apkColor else ext.folderColor,
        if (allFilesAccess) "Internal Storage Access: ON" else "Internal Storage Access: OFF (Grant)",
        "drawer_all_files_access",
        onRequestAllFilesAccess
    )
    DrawerActionRow(
        Icons.Filled.Download,
        if (installUnknownAllowed) ext.apkColor else ext.folderColor,
        if (installUnknownAllowed) "Install Unknown Apps: ON" else "Install Unknown Apps: OFF (Grant)",
        "drawer_install_unknown_apps",
        onRequestInstallUnknown
    )
    DrawerActionRow(
        Icons.Filled.NotificationsActive,
        if (notificationsEnabled) ext.apkColor else ext.folderColor,
        if (notificationsEnabled) "Notifications: ON" else "Notifications: OFF (Tap to enable)",
        "drawer_notifications",
        onRequestNotifications
    )
    DrawerActionRow(
        if (showHidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
        MaterialTheme.colorScheme.onSurfaceVariant,
        if (showHidden) "Hide Dotfiles (.*)" else "Show Dotfiles (.*)",
        "drawer_toggle_hidden",
        onToggleShowHidden
    )
}

@Composable
private fun BookmarksSection(
    bookmarks: List<BookmarkItem>,
    onNavigateMount: (VfsLocation) -> Unit,
    onRemoveBookmark: (String) -> Unit
) {
    val ext = LocalDualDexColors.current
    DrawerSectionTitle("BOOKMARKS")
    if (bookmarks.isEmpty()) {
        Text(
            text = "Tap the star icon in the top bar to bookmark folders.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
    } else {
        bookmarks.forEach { bm ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onNavigateMount(VfsLocation.Local(bm.path)) }
                    .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Bookmark, null, tint = ext.folderColor, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(bm.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(bm.path, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { onRemoveBookmark(bm.path) }) {
                    Icon(Icons.Filled.Close, "Remove bookmark", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun RecentFilesList(
    recentFiles: List<RecentFileItem>,
    onOpenRecent: (RecentFileItem) -> Unit
) {
    if (recentFiles.isEmpty()) return
    recentFiles.take(5).forEach { recent ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenRecent(recent) }
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = recent.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun DrawerSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
    )
}

@Composable
private fun DrawerActionRow(
    icon: ImageVector,
    tint: Color,
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
