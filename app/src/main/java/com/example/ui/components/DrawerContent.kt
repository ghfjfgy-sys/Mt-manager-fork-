package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FileRepository
import com.example.data.ShizukuStatus
import com.example.model.BookmarkItem
import com.example.model.RecentFileItem
import com.example.model.StorageMount
import com.example.model.VfsLocation
import com.example.ui.theme.LocalDualDexColors
import com.example.ui.theme.ThemeMode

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
    onOpenLogObserver: () -> Unit,
    onOpenDualDexFolder: () -> Unit,
    onOpenRecycleBin: () -> Unit,
    onToggleShowHidden: () -> Unit,
    onToggleRootMode: () -> Unit,
    onShizukuAction: () -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onRemoveBookmark: (String) -> Unit,
    onOpenRecent: (RecentFileItem) -> Unit
) {
    val ext = LocalDualDexColors.current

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
            // Brand Header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ext.activePaneHeader)
                    .padding(horizontal = 16.dp, vertical = 18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = ext.activePaneBorder.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FolderSpecial,
                            contentDescription = null,
                            tint = ext.activePaneBorder,
                            modifier = Modifier
                                .padding(8.dp)
                                .size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "DualDex",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Dual-Pane File & APK Toolkit",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Split mounts into MT Manager-style STORAGE vs SYSTEM & EFS
            val systemIds = setOf("root_fs", "system_fs", "vendor_fs", "data_fs", "efs_fs", "efs_imei_fs", "android_data", "android_obb")
            val userMounts = mounts.filterNot { it.id in systemIds }
            val systemMounts = mounts.filter { it.id in systemIds }

            // Storage Section
            DrawerSectionTitle("STORAGE")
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
                        Text(
                            text = mount.label,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = mount.subtitle,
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp)),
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

            DrawerActionRow(
                icon = Icons.Filled.FolderSpecial,
                tint = ext.activePaneBorder,
                label = "DualDex/ (apks · keys · .recycle)",
                tag = "drawer_dualdex_folder",
                onClick = onOpenDualDexFolder
            )
            DrawerActionRow(
                icon = Icons.Filled.RestoreFromTrash,
                tint = ext.folderColor,
                label = "Recycle Bin (.recycle · 7d)",
                tag = "drawer_recycle_bin",
                onClick = onOpenRecycleBin
            )
            DrawerActionRow(
                icon = Icons.Filled.CreateNewFolder,
                tint = ext.apkColor,
                label = "Mount Device Folder (SAF)",
                tag = "drawer_mount_saf",
                onClick = onMountSafFolder
            )
            DrawerActionRow(
                icon = Icons.Filled.UploadFile,
                tint = ext.folderColor,
                label = "Import File to Active Pane",
                tag = "drawer_import_file",
                onClick = onImportFile
            )

            if (systemMounts.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ext.borderSubtle)
                DrawerSectionTitle("SYSTEM & EFS")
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
                            Text(
                                text = mount.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = mount.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ext.borderSubtle)

            // Tools & Network Section
            DrawerSectionTitle("TOOLS & NETWORK")
            DrawerActionRow(
                icon = Icons.Filled.AutoAwesome,
                tint = ext.activePaneBorder,
                label = "DualDex AI (Gemini Assistant)",
                tag = "drawer_ai_assistant",
                onClick = onOpenAiAssistant
            )
            DrawerActionRow(
                icon = Icons.Filled.Terminal,
                tint = ext.apkColor,
                label = "Termux & Shell Console",
                tag = "drawer_termux",
                onClick = onOpenTermux
            )
            DrawerActionRow(
                icon = Icons.Filled.BugReport,
                tint = MaterialTheme.colorScheme.error,
                label = "Log Observer (Logcat → AI)",
                tag = "drawer_log_observer",
                onClick = onOpenLogObserver
            )
            DrawerActionRow(
                icon = Icons.Filled.PhoneAndroid,
                tint = ext.codeColor,
                label = "Device Info & Hardware",
                tag = "drawer_device_info",
                onClick = onOpenDeviceInfo
            )
            DrawerActionRow(
                icon = Icons.Filled.Android,
                tint = ext.apkColor,
                label = "Installed APKs (Extract / Sign)",
                tag = "drawer_apk_inspector",
                onClick = onOpenInstalledApps
            )
            DrawerActionRow(
                icon = Icons.Filled.Storage,
                tint = ext.codeColor,
                label = "Remote (WebDAV / SFTP)",
                tag = "drawer_remote_storage",
                onClick = onOpenRemoteStorage
            )
            DrawerActionRow(
                icon = Icons.Filled.Description,
                tint = ext.activePaneBorder,
                label = "Smali Studio (Java / CFG)",
                tag = "drawer_smali_studio",
                onClick = onOpenSmaliStudio
            )
            DrawerActionRow(
                icon = Icons.Filled.FolderSpecial,
                tint = ext.folderColor,
                label = "Custom Signature Keys",
                tag = "drawer_keys",
                onClick = onOpenKeystoreManager
            )
            DrawerActionRow(
                icon = Icons.Filled.Storage,
                tint = ext.folderColor,
                label = "Samsung EFS / CSC",
                tag = "drawer_samsung_csc",
                onClick = onOpenSamsungCsc
            )
            DrawerActionRow(
                icon = Icons.Filled.Search,
                tint = ext.activePaneBorder,
                label = "Deep File & Content Search",
                tag = "drawer_search",
                onClick = onOpenSearch
            )
            DrawerActionRow(
                icon = Icons.AutoMirrored.Filled.CompareArrows,
                tint = ext.codeColor,
                label = "Compare Files (Dual Window)",
                tag = "drawer_diff",
                onClick = onOpenDiff
            )
            DrawerActionRow(
                icon = Icons.AutoMirrored.Filled.CompareArrows,
                tint = ext.apkColor,
                label = "Compare Both Folders",
                tag = "drawer_folder_diff",
                onClick = onOpenFolderDiff
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ext.borderSubtle)

            // Access & View Section
            DrawerSectionTitle("ACCESS & VIEW")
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
            DrawerActionRow(
                icon = Icons.Filled.Android,
                tint = shizukuTint,
                label = shizukuLabel,
                tag = "drawer_toggle_shizuku",
                onClick = onShizukuAction
            )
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
                icon = if (showHidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                label = if (showHidden) "Hide Dotfiles (.*)" else "Show Dotfiles (.*)",
                tag = "drawer_toggle_hidden",
                onClick = onToggleShowHidden
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ext.borderSubtle)

            // Bookmarks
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
                        Icon(
                            imageVector = Icons.Filled.Bookmark,
                            contentDescription = null,
                            tint = ext.folderColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = bm.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = bm.path,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onRemoveBookmark(bm.path) }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Remove bookmark",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            if (recentFiles.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ext.borderSubtle)
                DrawerSectionTitle("RECENT FILES")
                recentFiles.take(5).forEach { recent ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenRecent(recent) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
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

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ext.borderSubtle)

            // Theme Switcher
            DrawerSectionTitle("APPEARANCE")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ThemeChip(
                    label = "Dark",
                    icon = Icons.Filled.DarkMode,
                    selected = themeMode == ThemeMode.DARK,
                    onClick = { onSelectThemeMode(ThemeMode.DARK) },
                    modifier = Modifier.weight(1f)
                )
                ThemeChip(
                    label = "Light",
                    icon = Icons.Filled.LightMode,
                    selected = themeMode == ThemeMode.LIGHT,
                    onClick = { onSelectThemeMode(ThemeMode.LIGHT) },
                    modifier = Modifier.weight(1f)
                )
                ThemeChip(
                    label = "Auto",
                    icon = Icons.Filled.SettingsBrightness,
                    selected = themeMode == ThemeMode.SYSTEM,
                    onClick = { onSelectThemeMode(ThemeMode.SYSTEM) },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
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
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun ThemeChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalDualDexColors.current
    Surface(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        color = if (selected) ext.activePaneBorder.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(10.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) ext.activePaneBorder else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) ext.activePaneBorder else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
