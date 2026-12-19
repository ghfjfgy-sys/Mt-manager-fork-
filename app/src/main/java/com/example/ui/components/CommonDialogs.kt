package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FileRepository
import com.example.model.DexEntrySummary
import com.example.model.FileCategory
import com.example.model.FileEntry
import com.example.model.FilePropertiesData
import com.example.model.SortField
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalDualDexColors
import com.example.ui.theme.LocalThemeStyle
import com.example.ui.theme.ThemeStyle

@Composable
fun CreateItemDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, isFolder: Boolean) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var isFolder by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create New", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !isFolder,
                        onClick = { isFolder = false },
                        label = { Text("File") },
                        leadingIcon = { Icon(Icons.Filled.InsertDriveFile, null, modifier = Modifier.size(16.dp)) }
                    )
                    FilterChip(
                        selected = isFolder,
                        onClick = { isFolder = true },
                        label = { Text("Folder") },
                        leadingIcon = { Icon(Icons.Filled.Folder, null, modifier = Modifier.size(16.dp)) }
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (isFolder) "Folder name" else "File name (e.g. notes.txt)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("create_item_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, isFolder) },
                modifier = Modifier.testTag("create_item_confirm")
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun RenameDialog(
    entry: FileEntry,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit
) {
    var name by remember { mutableStateOf(entry.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename", style = MaterialTheme.typography.titleLarge) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("New name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("rename_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onRename(name) },
                modifier = Modifier.testTag("rename_confirm")
            ) {
                Text("Rename")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun DeleteConfirmDialog(
    entries: List<FileEntry>,
    allowRecycle: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: (permanent: Boolean) -> Unit
) {
    val label = if (entries.size == 1) "'${entries.first().name}'" else "${entries.size} selected items"
    var permanent by remember(allowRecycle) { mutableStateOf(!allowRecycle) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (permanent) "Delete Permanently" else "Move to Recycle Bin", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (permanent) {
                        "Permanently delete $label? This cannot be undone."
                    } else {
                        "Move $label to DualDex/.recycle/? Items are kept for 7 days and then deleted automatically."
                    }
                )
                if (allowRecycle) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clickable { permanent = !permanent },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = permanent,
                            onCheckedChange = { permanent = it },
                            modifier = Modifier.testTag("delete_permanent_checkbox")
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            "Delete permanently (skip .recycle)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(permanent) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (permanent) MaterialTheme.colorScheme.error else LocalDualDexColors.current.folderColor
                ),
                modifier = Modifier.testTag("delete_confirm_button")
            ) {
                Text(if (permanent) "Delete" else "Recycle")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun CompressZipDialog(
    entries: List<FileEntry>,
    onDismiss: () -> Unit,
    onCompress: (String) -> Unit
) {
    val defaultName = if (entries.size == 1) {
        entries.first().name.substringBeforeLast('.') + ".zip"
    } else {
        "archive.zip"
    }
    var name by remember { mutableStateOf(defaultName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Compress to ZIP", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Text(
                    "Archive ${entries.size} item(s) into current folder:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Archive name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onCompress(name) }) { Text("Compress") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun GoToPathDialog(
    currentPath: String,
    onDismiss: () -> Unit,
    onNavigate: (String) -> Unit
) {
    var path by remember { mutableStateOf(currentPath) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Go to Path", style = MaterialTheme.typography.titleLarge) },
        text = {
            OutlinedTextField(
                value = path,
                onValueChange = { path = it },
                label = { Text("Absolute path") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onNavigate(path.trim()) }) { Text("Open") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun SortOptionsDialog(
    currentField: SortField,
    ascending: Boolean,
    showHidden: Boolean,
    onDismiss: () -> Unit,
    onSelect: (SortField, Boolean) -> Unit,
    onToggleHidden: () -> Unit
) {
    val ext = LocalDualDexColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sort & Display", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                SortField.entries.forEach { field ->
                    val isSelected = field == currentField
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clickable {
                                val nextAsc = if (isSelected) !ascending else true
                                onSelect(field, nextAsc)
                                onDismiss()
                            }
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = field.name.lowercase().replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            ),
                            color = if (isSelected) ext.activePaneBorder else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSelected) {
                            Text(
                                text = if (ascending) "ASC ▲" else "DESC ▼",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.activePaneBorder
                            )
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = ext.borderSubtle)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clickable {
                            onToggleHidden()
                            onDismiss()
                        }
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Show hidden dotfiles (.*)",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
                    if (showHidden) {
                        Icon(Icons.Filled.Check, null, tint = ext.activePaneBorder, modifier = Modifier.size(18.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun ApkChoiceDialog(
    entry: FileEntry,
    onDismiss: () -> Unit,
    onInstallApk: () -> Unit,
    onAskAi: () -> Unit,
    onBrowseZip: () -> Unit,
    onOpenDexPlus: () -> Unit,
    onOpenArsc: () -> Unit,
    onOpenAxml: () -> Unit,
    onSignApk: () -> Unit,
    onOptimizeApk: (stripSig: Boolean) -> Unit,
    onInspect: () -> Unit,
    onOpenHex: () -> Unit,
    onProperties: () -> Unit,
    onConvertSplitToApk: () -> Unit = {},
    onInstallSplitBundle: () -> Unit = {}
) {
    val ext = LocalDualDexColors.current
    val isSplitBundle = remember(entry.name) {
        com.example.data.SplitApkConverter.isSplitBundle(entry.name)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Android, null, tint = ext.apkColor, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = FileRepository.formatSize(entry.sizeBytes) + if (isSplitBundle) " · Split Bundle" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (entry.isFromArchive && entry.archivePath != null) {
                    DialogActionRow(Icons.Filled.Code, ext.activePaneBorder, "Manifest AXML Editor") { onOpenAxml() }
                    DialogActionRow(Icons.Filled.Code, ext.folderColor, "ARSC Editor Plus (resources.arsc)") { onOpenArsc() }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = ext.borderSubtle)
                    DialogActionRow(Icons.Filled.Memory, ext.hexColor, "Open in Hex Editor") { onOpenHex() }
                    DialogActionRow(Icons.Filled.Info, MaterialTheme.colorScheme.onSurfaceVariant, "Properties & Checksums") { onProperties() }
                } else if (isSplitBundle) {
                    DialogActionRow(Icons.Filled.Android, ext.apkColor, "Install Split Bundle (PackageInstaller)") { onInstallSplitBundle() }
                    DialogActionRow(Icons.Filled.Code, ext.activePaneBorder, "Manifest AXML Editor (base.apk)") { onOpenAxml() }
                    DialogActionRow(Icons.Filled.FolderZip, ext.activePaneBorder, "Convert to Single APK (.apk)") { onConvertSplitToApk() }
                    DialogActionRow(Icons.Filled.FolderZip, ext.archiveColor, "View Contents (Browse Bundle)") { onBrowseZip() }
                    DialogActionRow(Icons.Filled.AutoAwesome, ext.activePaneBorder, "Ask AI RE Expert") { onAskAi() }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = ext.borderSubtle)
                    DialogActionRow(Icons.Filled.Memory, ext.hexColor, "Open in Hex Editor") { onOpenHex() }
                    DialogActionRow(Icons.Filled.Info, MaterialTheme.colorScheme.onSurfaceVariant, "Properties & Checksums") { onProperties() }
                } else {
                    DialogActionRow(Icons.Filled.Android, ext.apkColor, "Install APK (System Installer)") { onInstallApk() }
                    DialogActionRow(Icons.Filled.AutoAwesome, ext.activePaneBorder, "Ask AI RE Expert (Convert / Fix)") { onAskAi() }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = ext.borderSubtle)
                    DialogActionRow(Icons.Filled.FolderZip, ext.archiveColor, "View (Browse APK as ZIP)") { onBrowseZip() }
                    DialogActionRow(Icons.Filled.Code, ext.apkColor, "Dex Editor Plus (classes*.dex)") { onOpenDexPlus() }
                    DialogActionRow(Icons.Filled.Code, ext.folderColor, "ARSC Editor Plus (resources.arsc)") { onOpenArsc() }
                    DialogActionRow(Icons.Filled.Code, ext.activePaneBorder, "Manifest AXML Editor") { onOpenAxml() }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = ext.borderSubtle)
                    DialogActionRow(Icons.Filled.Security, ext.apkColor, "Sign APK (Custom Keystore)") { onSignApk() }
                    DialogActionRow(Icons.Filled.FolderZip, ext.codeColor, "Optimize & Align (Keep Sig)") { onOptimizeApk(false) }
                    DialogActionRow(Icons.Filled.Delete, MaterialTheme.colorScheme.error, "Kill Signature & Repack") { onOptimizeApk(true) }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = ext.borderSubtle)
                    DialogActionRow(Icons.Filled.Android, ext.apkColor, "APK Inspector (Overview & Perms)") { onInspect() }
                    DialogActionRow(Icons.Filled.Memory, ext.hexColor, "Open in Hex Editor") { onOpenHex() }
                    DialogActionRow(Icons.Filled.Info, MaterialTheme.colorScheme.onSurfaceVariant, "Properties & Checksums") { onProperties() }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun ApkSignDialog(
    apkName: String,
    savedKeystores: List<java.io.File>,
    defaultKeystoreName: String? = null,
    onDismiss: () -> Unit,
    onManageKeys: () -> Unit,
    onSignWithTempKey: (outputName: String) -> Unit = {},
    onConfirmSign: (keystore: java.io.File, storePassword: String, alias: String, outputName: String) -> Unit
) {
    val ext = LocalDualDexColors.current
    val initialIdx = remember(savedKeystores, defaultKeystoreName) {
        val idx = savedKeystores.indexOfFirst { it.name == defaultKeystoreName }
        if (idx >= 0) idx else 0
    }
    var selectedIdx by remember { mutableStateOf(initialIdx) }
    var password by remember {
        mutableStateOf(
            if (savedKeystores.getOrNull(initialIdx)?.name == com.example.data.KeystoreManager.TEMP_KEY_FILENAME)
                com.example.data.KeystoreManager.TEMP_KEY_PASSWORD
            else ""
        )
    }
    var alias by remember {
        mutableStateOf(
            if (savedKeystores.getOrNull(initialIdx)?.name == com.example.data.KeystoreManager.TEMP_KEY_FILENAME)
                com.example.data.KeystoreManager.TEMP_KEY_ALIAS
            else ""
        )
    }
    var outputName by remember {
        mutableStateOf("${apkName.substringBeforeLast('.')}_signed.apk")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sign APK (v1 + v2 + v3 SHA-256)", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Target: $apkName",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = { onSignWithTempKey(outputName) },
                    modifier = Modifier.fillMaxWidth().testTag("sign_dialog_temp_key_button")
                ) {
                    Text("1-Tap Sign with Temp Key", maxLines = 1)
                }
                if (savedKeystores.isEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "No custom keystore (.jks / .p12 / .bks) saved yet. Use the 1-Tap Temp Key above or open the Vault to generate/import one.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            TextButton(onClick = onManageKeys) {
                                Text("Open Signature Keys Vault")
                            }
                        }
                    }
                } else {
                    Text("Select Keystore:", style = MaterialTheme.typography.labelSmall, color = ext.activePaneBorder)
                    savedKeystores.forEachIndexed { i, ks ->
                        val isDef = ks.name == defaultKeystoreName
                        FilterChip(
                            selected = selectedIdx == i,
                            onClick = {
                                selectedIdx = i
                                if (ks.name == com.example.data.KeystoreManager.TEMP_KEY_FILENAME && password.isEmpty()) {
                                    password = com.example.data.KeystoreManager.TEMP_KEY_PASSWORD
                                    alias = com.example.data.KeystoreManager.TEMP_KEY_ALIAS
                                }
                            },
                            label = {
                                Text(
                                    if (isDef) "${ks.name} (DEFAULT)" else ks.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Keystore Password") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = alias,
                        onValueChange = { alias = it },
                        label = { Text("Alias (optional — auto-picks first key)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = outputName,
                        onValueChange = { outputName = it },
                        label = { Text("Output APK name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "Zipaligns (4B / 4KB .so) and writes genuine APK Signature Scheme v1 + v2 + v3 SHA-256 blocks for Android 7–17.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = savedKeystores.isNotEmpty() && password.isNotEmpty() && outputName.isNotBlank(),
                onClick = {
                    val ks = savedKeystores[selectedIdx.coerceIn(0, savedKeystores.lastIndex)]
                    onConfirmSign(ks, password, alias.trim(), outputName.trim())
                },
                modifier = Modifier.testTag("apk_sign_confirm_button")
            ) {
                Text("Sign APK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun FileActionsDialog(
    entry: FileEntry,
    oppositeLabel: String,
    onDismiss: () -> Unit,
    onInstallApk: () -> Unit,
    onAskAi: () -> Unit,
    onOpenText: () -> Unit,
    onOpenHex: () -> Unit,
    onOpenDexTools: () -> Unit,
    onOpenArscEditor: () -> Unit,
    onOpenAxmlEditor: () -> Unit,
    onOpenSmaliStudio: () -> Unit,
    onCopyOpposite: () -> Unit,
    onMoveOpposite: () -> Unit,
    onExtractHere: () -> Unit,
    onExtractOpposite: () -> Unit,
    onInspectApk: () -> Unit,
    onSignApk: () -> Unit,
    onOptimizeApk: (stripSig: Boolean) -> Unit,
    onCompress: () -> Unit,
    onRename: () -> Unit,
    onCompare: () -> Unit,
    onShare: () -> Unit,
    onPermissions: () -> Unit,
    onProperties: () -> Unit,
    onDelete: () -> Unit,
    onRestoreBak: () -> Unit = {},
    onSwapBak: () -> Unit = {},
    onCompareBak: () -> Unit = {}
) {
    val ext = LocalDualDexColors.current
    val lower = entry.name.lowercase()
    val isApk = entry.category == FileCategory.APK && !entry.isFromArchive && !entry.isSaf
    val isBak = !entry.isDirectory && !entry.isFromArchive && !entry.isSaf && FileRepository.isBakFile(entry.name)
    val hasSiblingBak = !entry.isDirectory && !entry.isFromArchive && !entry.isSaf && !isBak &&
        runCatching { FileRepository.bakFileFor(java.io.File(entry.path)).exists() }.getOrDefault(false)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(if (entry.isDirectory) "Directory" else FileRepository.formatSize(entry.sizeBytes))
                        if (entry.octalMode.isNotEmpty()) append(" • ${entry.octalMode}")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                // MT Manager-style compact quick action bar at top of popup
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        PopupQuickTile(Icons.Filled.FileCopy, ext.activePaneBorder, "Copy") { onCopyOpposite() }
                        if (!entry.isFromArchive) {
                            PopupQuickTile(Icons.Filled.DriveFileMove, ext.folderColor, "Move") { onMoveOpposite() }
                            PopupQuickTile(Icons.Filled.DriveFileRenameOutline, MaterialTheme.colorScheme.onSurface, "Rename") { onRename() }
                            PopupQuickTile(Icons.Filled.Delete, MaterialTheme.colorScheme.error, "Delete") { onDelete() }
                        }
                    }
                }

                // Smart .bak backup actions (restore original, atomic swap ↔, diff)
                if (isBak) {
                    val originalName = entry.name.dropLast(4)
                    Surface(
                        color = ext.folderColor.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                            Text(
                                text = "BACKUP (.bak) → $originalName",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = ext.folderColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                            DialogActionRow(Icons.Filled.RestoreFromTrash, ext.apkColor, "Restore as $originalName") { onRestoreBak() }
                            DialogActionRow(Icons.AutoMirrored.Filled.CompareArrows, ext.activePaneBorder, "Swap ↔ ($originalName ⇄ .bak)") { onSwapBak() }
                            if (FileRepository.isLikelyText(originalName)) {
                                DialogActionRow(Icons.AutoMirrored.Filled.CompareArrows, ext.codeColor, "Compare with $originalName") { onCompareBak() }
                            }
                        }
                    }
                } else if (hasSiblingBak) {
                    Surface(
                        color = ext.folderColor.copy(alpha = 0.1f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                            Text(
                                text = "BACKUP FOUND (${entry.name}.bak)",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = ext.folderColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                            DialogActionRow(Icons.AutoMirrored.Filled.CompareArrows, ext.activePaneBorder, "Swap ↔ with .bak") { onSwapBak() }
                            DialogActionRow(Icons.Filled.RestoreFromTrash, ext.apkColor, "Restore from .bak") { onRestoreBak() }
                            if (FileRepository.isLikelyText(entry.name)) {
                                DialogActionRow(Icons.AutoMirrored.Filled.CompareArrows, ext.codeColor, "Compare with .bak") { onCompareBak() }
                            }
                        }
                    }
                }

                // Smart context-aware primary actions
                if (isApk) {
                    DialogActionRow(Icons.Filled.Android, ext.apkColor, "Install APK (System Installer)") { onInstallApk() }
                    DialogActionRow(Icons.Filled.Code, ext.apkColor, "Dex Editor Plus (classes*.dex)") { onInspectApk() }
                    DialogActionRow(Icons.Filled.Security, ext.codeColor, "Sign APK (v1 + v2 + v3)") { onSignApk() }
                    DialogActionRow(Icons.Filled.FolderZip, ext.archiveColor, "Optimize / Kill Signature") { onOptimizeApk(true) }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = ext.borderSubtle)
                }

                DialogActionRow(Icons.Filled.AutoAwesome, ext.activePaneBorder, "Ask AI (Gemini — Analyze / Edit)") { onAskAi() }

                if (!entry.isDirectory) {
                    DialogActionRow(Icons.Filled.Code, ext.codeColor, "Edit as Text / Code") { onOpenText() }
                    DialogActionRow(Icons.Filled.Memory, ext.hexColor, "Open in Hex Editor") { onOpenHex() }
                    if (lower.endsWith(".dex") || lower.endsWith(".odex")) {
                        DialogActionRow(Icons.Filled.Android, ext.apkColor, "Dex Editor Plus") { onOpenDexTools() }
                    }
                    if (lower.endsWith(".arsc")) {
                        DialogActionRow(Icons.Filled.Code, ext.folderColor, "ARSC Editor Plus") { onOpenArscEditor() }
                    }
                    if (lower.endsWith(".xml")) {
                        DialogActionRow(Icons.Filled.Code, ext.activePaneBorder, "AXML Binary Editor") { onOpenAxmlEditor() }
                    }
                    if (lower.endsWith(".smali")) {
                        DialogActionRow(Icons.Filled.Code, ext.apkColor, "Smali Studio (Java / CFG)") { onOpenSmaliStudio() }
                    }
                    DialogActionRow(Icons.AutoMirrored.Filled.CompareArrows, ext.codeColor, "Mark / Compare (Diff)") { onCompare() }
                }

                if ((entry.category == FileCategory.ARCHIVE || entry.category == FileCategory.APK) && !entry.isFromArchive && !entry.isSaf) {
                    DialogActionRow(Icons.Filled.Unarchive, ext.archiveColor, "Extract Here") { onExtractHere() }
                    DialogActionRow(Icons.Filled.Unarchive, ext.archiveColor, "Extract → $oppositeLabel") { onExtractOpposite() }
                }
                if (!entry.isFromArchive && !entry.isSaf) {
                    DialogActionRow(Icons.Filled.FolderZip, ext.archiveColor, "Compress to ZIP") { onCompress() }
                }
                if (!entry.isDirectory && !entry.isFromArchive && !entry.isSaf) {
                    DialogActionRow(Icons.Filled.Share, MaterialTheme.colorScheme.onSurfaceVariant, "Share File") { onShare() }
                }
                if (!entry.isFromArchive && !entry.isSaf) {
                    DialogActionRow(Icons.Filled.Security, ext.apkColor, "Permissions (chmod / RW)") { onPermissions() }
                }
                DialogActionRow(Icons.Filled.Info, ext.activePaneBorder, "Properties & Checksums") { onProperties() }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun BatchActionsDialog(
    entries: List<FileEntry>,
    oppositeLabel: String,
    onDismiss: () -> Unit,
    onCopyOpposite: () -> Unit,
    onMoveOpposite: () -> Unit,
    onCompress: () -> Unit,
    onDelete: () -> Unit,
    onCompareTwo: () -> Unit,
    onAskAi: () -> Unit,
    onBatchOptimizeApks: (stripSig: Boolean) -> Unit,
    onInvertSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit
) {
    val ext = LocalDualDexColors.current
    val dirCount = entries.count { it.isDirectory }
    val fileCount = entries.size - dirCount
    val totalBytes = entries.filterNot { it.isDirectory }.sumOf { it.sizeBytes }
    val allApks = entries.isNotEmpty() && entries.all { !it.isDirectory && it.category == FileCategory.APK && !it.isFromArchive }
    val canCompareTwo = fileCount == 2 && dirCount == 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("${entries.size} Selected", style = MaterialTheme.typography.titleMedium)
                Text(
                    "${dirCount}D · ${fileCount}F • ${FileRepository.formatSize(totalBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                // Compact preview of selected items
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                ) {
                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        entries.take(4).forEach { e ->
                            Text(
                                "• ${e.name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (entries.size > 4) {
                            Text(
                                "+ ${entries.size - 4} more...",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Quick 4-icon batch bar
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        PopupQuickTile(Icons.Filled.FileCopy, ext.activePaneBorder, "Copy") { onCopyOpposite() }
                        PopupQuickTile(Icons.Filled.DriveFileMove, ext.folderColor, "Move") { onMoveOpposite() }
                        PopupQuickTile(Icons.Filled.FolderZip, ext.archiveColor, "Zip") { onCompress() }
                        PopupQuickTile(Icons.Filled.Delete, MaterialTheme.colorScheme.error, "Delete") { onDelete() }
                    }
                }

                if (canCompareTwo) {
                    DialogActionRow(Icons.AutoMirrored.Filled.CompareArrows, ext.codeColor, "Compare These 2 Files (Diff)") { onCompareTwo() }
                }
                if (allApks) {
                    DialogActionRow(Icons.Filled.Android, ext.apkColor, "Batch Optimize All APKs") { onBatchOptimizeApks(false) }
                    DialogActionRow(Icons.Filled.Delete, MaterialTheme.colorScheme.error, "Kill Signatures on All APKs") { onBatchOptimizeApks(true) }
                }
                DialogActionRow(Icons.Filled.AutoAwesome, ext.activePaneBorder, "Ask AI About Selection") { onAskAi() }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = ext.borderSubtle)
                DialogActionRow(Icons.Filled.Check, MaterialTheme.colorScheme.onSurface, "Select All") { onSelectAll() }
                DialogActionRow(Icons.AutoMirrored.Filled.CompareArrows, MaterialTheme.colorScheme.onSurfaceVariant, "Invert Selection") { onInvertSelection() }
                DialogActionRow(Icons.Filled.Delete, MaterialTheme.colorScheme.onSurfaceVariant, "Clear Selection") { onClearSelection() }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun PopupQuickTile(
    icon: ImageVector,
    tint: Color,
    label: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun ToolsMenuDialog(
    onDismiss: () -> Unit,
    onOpenAiAssistant: () -> Unit,
    onOpenTermux: () -> Unit,
    onOpenLogObserver: () -> Unit,
    onOpenDeviceInfo: () -> Unit,
    onOpenSecretCodes: () -> Unit = {},
    onOpenInstalledApps: () -> Unit,
    onOpenSearch: () -> Unit,
    onComparePanes: () -> Unit,
    onCompareFolders: () -> Unit,
    onOpenSmaliStudio: () -> Unit,
    onOpenRemoteStorage: () -> Unit,
    onOpenKeystoreManager: () -> Unit,
    onOpenSamsungCsc: () -> Unit,
    onOpenRecycleBin: () -> Unit,
    onMountSaf: () -> Unit,
    onImportFile: () -> Unit
) {
    val ext = LocalDualDexColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("DualDex Power Tools", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                DialogActionRow(Icons.Filled.AutoAwesome, ext.activePaneBorder, "DualDex AI (RE Expert)") { onOpenAiAssistant() }
                DialogActionRow(Icons.Filled.Terminal, ext.apkColor, "Termux & Shell Console") { onOpenTermux() }
                DialogActionRow(Icons.Filled.BugReport, MaterialTheme.colorScheme.error, "Log Observer (Logcat → AI)") { onOpenLogObserver() }
                DialogActionRow(Icons.Filled.PhoneAndroid, ext.codeColor, "Device Info & Hardware") { onOpenDeviceInfo() }
                DialogActionRow(Icons.Filled.Dialpad, ext.activePaneBorder, "Secret & Repair Codes (Dialer)") { onOpenSecretCodes() }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = ext.borderSubtle)
                DialogActionRow(Icons.Filled.RestoreFromTrash, ext.folderColor, "Recycle Bin (.recycle · 7d)") { onOpenRecycleBin() }
                DialogActionRow(Icons.Filled.Security, ext.folderColor, "Samsung EFS / CSC Inspector") { onOpenSamsungCsc() }
                DialogActionRow(Icons.Filled.Android, ext.apkColor, "Installed APKs Inspector") { onOpenInstalledApps() }
                DialogActionRow(Icons.Filled.Code, ext.activePaneBorder, "Smali Studio (Java / Flow Chart)") { onOpenSmaliStudio() }
                DialogActionRow(Icons.Filled.UploadFile, ext.codeColor, "Remote (DAV/SFTP/FTP/SMB)") { onOpenRemoteStorage() }
                DialogActionRow(Icons.Filled.Security, ext.folderColor, "Custom Signature Keys (.jks / .p12)") { onOpenKeystoreManager() }
                DialogActionRow(Icons.Filled.Search, ext.activePaneBorder, "Global File & Content Search") { onOpenSearch() }
                DialogActionRow(Icons.AutoMirrored.Filled.CompareArrows, ext.codeColor, "Compare Files (Dual Window Diff)") { onComparePanes() }
                DialogActionRow(Icons.AutoMirrored.Filled.CompareArrows, ext.apkColor, "Compare Both Folders") { onCompareFolders() }
                DialogActionRow(Icons.Filled.FolderOpen, ext.folderColor, "Mount Device Folder (SAF)") { onMountSaf() }
                DialogActionRow(Icons.Filled.UploadFile, ext.archiveColor, "Import File from Device") { onImportFile() }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun PropertiesDialog(
    data: FilePropertiesData,
    onDismiss: () -> Unit,
    onCopyText: (String) -> Unit
) {
    val ext = LocalDualDexColors.current
    val clipboard = LocalClipboardManager.current
    val e = data.entry

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Properties", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                PropRow("Name", e.name)
                PropRow("Path", e.path)
                PropRow("Type", if (e.isDirectory) "Directory" else "${e.category.name} (${e.mimeType})")
                if (e.isDirectory) {
                    PropRow("Contents", "${data.childFolderCount} folder(s), ${data.childFileCount} file(s)")
                    PropRow("Total Size", FileRepository.formatSize(data.totalFolderBytes))
                } else {
                    PropRow("Size", "${FileRepository.formatSize(e.sizeBytes)} (${e.sizeBytes} B)")
                }
                PropRow("Modified", FileRepository.formatDate(e.lastModified))
                if (e.permissions.isNotEmpty()) {
                    PropRow("Permissions", e.permissions)
                }

                if (!e.isDirectory) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ext.borderSubtle)
                    Text(
                        "CHECKSUMS",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = ext.activePaneBorder
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    if (data.isComputingChecksums) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Computing CRC32, MD5, SHA-1, SHA-256...", style = MaterialTheme.typography.bodySmall)
                        }
                    } else if (data.checksums != null) {
                        val cs = data.checksums
                        ChecksumRow("CRC32", cs.crc32) {
                            clipboard.setText(AnnotatedString(cs.crc32))
                            onCopyText("CRC32 copied")
                        }
                        ChecksumRow("MD5", cs.md5) {
                            clipboard.setText(AnnotatedString(cs.md5))
                            onCopyText("MD5 copied")
                        }
                        ChecksumRow("SHA-1", cs.sha1) {
                            clipboard.setText(AnnotatedString(cs.sha1))
                            onCopyText("SHA-1 copied")
                        }
                        ChecksumRow("SHA-256", cs.sha256) {
                            clipboard.setText(AnnotatedString(cs.sha256))
                            onCopyText("SHA-256 copied")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun PropRow(label: String, value: String) {
    Column(modifier = Modifier.padding(vertical = 3.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun ChecksumRow(label: String, value: String, onCopy: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = LocalDualDexColors.current.activePaneBorder)
                Text(value, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
            }
            IconButton(onClick = onCopy) {
                Icon(Icons.Filled.ContentCopy, "Copy $label", modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun DialogActionRow(
    icon: ImageVector,
    tint: Color,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun PermissionsDialog(
    entry: FileEntry,
    mountPoint: String?,
    mountIsRw: Boolean,
    onDismiss: () -> Unit,
    onApply: (octalMode: String, recursive: Boolean) -> Unit,
    onRemountRw: (readWrite: Boolean) -> Unit
) {
    val ext = LocalDualDexColors.current
    val initialOctal = entry.octalMode.ifEmpty { if (entry.isDirectory) "0755" else "0644" }
        .trimStart('0').padStart(3, '0').takeLast(3)
    val initMode = initialOctal.toIntOrNull(8) ?: 0b110_100_100

    var oR by remember { mutableStateOf((initMode and 0b100_000_000) != 0) }
    var oW by remember { mutableStateOf((initMode and 0b010_000_000) != 0) }
    var oX by remember { mutableStateOf((initMode and 0b001_000_000) != 0) }
    var gR by remember { mutableStateOf((initMode and 0b000_100_000) != 0) }
    var gW by remember { mutableStateOf((initMode and 0b000_010_000) != 0) }
    var gX by remember { mutableStateOf((initMode and 0b000_001_000) != 0) }
    var pR by remember { mutableStateOf((initMode and 0b000_000_100) != 0) }
    var pW by remember { mutableStateOf((initMode and 0b000_000_010) != 0) }
    var pX by remember { mutableStateOf((initMode and 0b000_000_001) != 0) }
    var recursive by remember { mutableStateOf(false) }

    val ownerDigit = (if (oR) 4 else 0) + (if (oW) 2 else 0) + (if (oX) 1 else 0)
    val groupDigit = (if (gR) 4 else 0) + (if (gW) 2 else 0) + (if (gX) 1 else 0)
    val publicDigit = (if (pR) 4 else 0) + (if (pW) 2 else 0) + (if (pX) 1 else 0)
    val octal = "0$ownerDigit$groupDigit$publicDigit"
    val sym = (if (entry.isDirectory) "d" else "-") +
        (if (oR) "r" else "-") + (if (oW) "w" else "-") + (if (oX) "x" else "-") +
        (if (gR) "r" else "-") + (if (gW) "w" else "-") + (if (gX) "x" else "-") +
        (if (pR) "r" else "-") + (if (pW) "w" else "-") + (if (pX) "x" else "-")

    fun applyPreset(mode: String) {
        val m = mode.toInt(8)
        oR = (m and 0b100_000_000) != 0; oW = (m and 0b010_000_000) != 0; oX = (m and 0b001_000_000) != 0
        gR = (m and 0b000_100_000) != 0; gW = (m and 0b000_010_000) != 0; gX = (m and 0b000_001_000) != 0
        pR = (m and 0b000_000_100) != 0; pW = (m and 0b000_000_010) != 0; pX = (m and 0b000_000_001) != 0
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Permissions (chmod)", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = sym,
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFont),
                            color = ext.activePaneBorder
                        )
                        Text(
                            text = octal,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMonoFont,
                                fontWeight = FontWeight.Bold
                            ),
                            color = ext.folderColor
                        )
                    }
                }

                // Header Row
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("", modifier = Modifier.weight(1.2f))
                    Text("R", style = MaterialTheme.typography.labelSmall, color = ext.apkColor, modifier = Modifier.weight(1f))
                    Text("W", style = MaterialTheme.typography.labelSmall, color = ext.folderColor, modifier = Modifier.weight(1f))
                    Text("X", style = MaterialTheme.typography.labelSmall, color = ext.activePaneBorder, modifier = Modifier.weight(1f))
                }

                PermTriadRow("Owner", oR, oW, oX, { oR = it }, { oW = it }, { oX = it })
                PermTriadRow("Group", gR, gW, gX, { gR = it }, { gW = it }, { gX = it })
                PermTriadRow("Public", pR, pW, pX, { pR = it }, { pW = it }, { pX = it })

                // Quick Presets
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("644", "755", "600", "777").forEach { preset ->
                        FilterChip(
                            selected = octal.endsWith(preset),
                            onClick = { applyPreset(preset) },
                            label = { Text(preset, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (entry.isDirectory) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { recursive = !recursive },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = recursive, onCheckedChange = { recursive = it })
                        Text("Apply recursively", style = MaterialTheme.typography.bodySmall)
                    }
                }

                if (mountPoint != null) {
                    HorizontalDivider(color = ext.borderSubtle)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Partition: $mountPoint", style = MaterialTheme.typography.labelSmall)
                            Text(
                                text = if (mountIsRw) "Mounted Read-Write (RW)" else "Mounted Read-Only (RO)",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (mountIsRw) ext.apkColor else MaterialTheme.colorScheme.error
                            )
                        }
                        TextButton(onClick = { onRemountRw(!mountIsRw) }) {
                            Text(if (mountIsRw) "Mount RO" else "Mount RW")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(octal, recursive) },
                modifier = Modifier.testTag("permissions_apply_button")
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun PermTriadRow(
    label: String,
    r: Boolean,
    w: Boolean,
    x: Boolean,
    onR: (Boolean) -> Unit,
    onW: (Boolean) -> Unit,
    onX: (Boolean) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1.2f))
        BoxWrapCheck(r, onR, Modifier.weight(1f))
        BoxWrapCheck(w, onW, Modifier.weight(1f))
        BoxWrapCheck(x, onX, Modifier.weight(1f))
    }
}

@Composable
private fun BoxWrapCheck(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun DexPickerDialog(
    apkName: String,
    dexEntries: List<DexEntrySummary>,
    preselected: Set<String> = emptySet(),
    onDismiss: () -> Unit,
    onOpenSelected: (List<String>) -> Unit
) {
    val ext = LocalDualDexColors.current
    val style = LocalThemeStyle.current
    val corner = when (style) {
        ThemeStyle.SAMSUNG_ONEUI9 -> 18.dp
        ThemeStyle.IPHONE_GLASS -> 14.dp
        ThemeStyle.DUALDEX -> 10.dp
        ThemeStyle.MT_MANAGER -> 6.dp
    }
    var selectedNames by remember(dexEntries, preselected) {
        mutableStateOf(
            if (preselected.isNotEmpty()) preselected.intersect(dexEntries.map { it.name }.toSet())
            else dexEntries.map { it.name }.toSet()
        )
    }
    val allSelected = dexEntries.isNotEmpty() && selectedNames.size == dexEntries.size
    val totalSelectedBytes = dexEntries.filter { it.name in selectedNames }.sumOf { it.sizeBytes }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(
            when (style) {
                ThemeStyle.SAMSUNG_ONEUI9 -> 26.dp
                ThemeStyle.IPHONE_GLASS -> 22.dp
                ThemeStyle.DUALDEX -> 16.dp
                ThemeStyle.MT_MANAGER -> 10.dp
            }
        ),
        containerColor = when (style) {
            ThemeStyle.IPHONE_GLASS -> MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
            else -> MaterialTheme.colorScheme.surface
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Code, null, tint = ext.apkColor, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Dex Editor Plus · Multi-DEX",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$apkName • ${dexEntries.size} DEX files (${FileRepository.formatSize(dexEntries.sumOf { it.sizeBytes })})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Select All / Clear + Selection summary bar
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(
                        alpha = if (style == ThemeStyle.IPHONE_GLASS) 0.65f else 0.9f
                    ),
                    shape = RoundedCornerShape(corner),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clickable {
                                    selectedNames = if (allSelected) emptySet()
                                    else dexEntries.map { it.name }.toSet()
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = allSelected,
                                onCheckedChange = { checked ->
                                    selectedNames = if (checked) dexEntries.map { it.name }.toSet() else emptySet()
                                }
                            )
                            Text(
                                text = if (allSelected) "Select All (${dexEntries.size})" else "${selectedNames.size} / ${dexEntries.size} selected",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = FileRepository.formatSize(totalSelectedBytes),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                            color = ext.activePaneBorder
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(if (style == ThemeStyle.MT_MANAGER) 4.dp else 6.dp)
                ) {
                    dexEntries.forEach { item ->
                        val isChecked = item.name in selectedNames
                        Surface(
                            color = if (isChecked) ext.activePaneBorder.copy(
                                alpha = if (style == ThemeStyle.IPHONE_GLASS) 0.16f else 0.11f
                            ) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(corner),
                            border = if (isChecked) BorderStroke(1.dp, ext.activePaneBorder.copy(alpha = 0.45f)) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedNames = if (isChecked) selectedNames - item.name else selectedNames + item.name
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        selectedNames = if (checked) selectedNames + item.name else selectedNames - item.name
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontFamily = JetBrainsMonoFont,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = if (isChecked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = FileRepository.formatSize(item.sizeBytes),
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(
                                    onClick = { onOpenSelected(listOf(item.name)) },
                                    modifier = Modifier.testTag("dex_picker_only_${item.name}")
                                ) {
                                    Text(
                                        text = "Only",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = ext.activePaneBorder
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selectedNames.isNotEmpty(),
                onClick = {
                    val ordered = dexEntries.map { it.name }.filter { it in selectedNames }
                    onOpenSelected(ordered)
                },
                colors = ButtonDefaults.buttonColors(containerColor = ext.activePaneBorder),
                modifier = Modifier.testTag("dex_picker_open_selected_button")
            ) {
                Text(
                    when {
                        selectedNames.isEmpty() -> "Open"
                        allSelected -> "Open All (${selectedNames.size})"
                        selectedNames.size == 1 -> "Open 1 DEX"
                        else -> "Open (${selectedNames.size})"
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ApkSaveChangesDialog(
    entryName: String,
    apkName: String,
    isApk: Boolean,
    isExiting: Boolean,
    onDismiss: () -> Unit,
    onSaveOnly: () -> Unit,
    onSaveAndSign: () -> Unit,
    onDiscard: () -> Unit
) {
    val ext = LocalDualDexColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (isApk) Icons.Filled.Android else Icons.Filled.FolderZip,
                contentDescription = null,
                tint = ext.apkColor,
                modifier = Modifier.size(30.dp)
            )
        },
        title = {
            Text(
                text = if (isExiting) "Save Changes & Exit?" else "Save Archive Changes",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Update '$entryName' inside '$apkName'.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    color = ext.activePaneHeader,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isApk) {
                            "• Auto-creates/updates single $apkName.bak\n" +
                                "• 'Save & Sign' signs v1+v2+v3 right now so you can install cleanly without errors"
                        } else {
                            "• Auto-creates/updates single $apkName.bak\n" +
                                "• Repacks updated archive entry cleanly"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isApk) {
                    Button(
                        onClick = onSaveAndSign,
                        colors = ButtonDefaults.buttonColors(containerColor = ext.apkColor),
                        modifier = Modifier.fillMaxWidth().testTag("apk_save_and_sign_button")
                    ) {
                        Icon(Icons.Filled.Security, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save & Sign (v1+v2+v3)", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onSaveOnly,
                        modifier = Modifier.fillMaxWidth().testTag("apk_save_only_button")
                    ) {
                        Text("Save Only (No Re-Sign)")
                    }
                } else {
                    Button(
                        onClick = onSaveOnly,
                        colors = ButtonDefaults.buttonColors(containerColor = ext.activePaneBorder),
                        modifier = Modifier.fillMaxWidth().testTag("apk_save_only_button")
                    ) {
                        Text("Save Changes", fontWeight = FontWeight.Bold)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    if (isExiting) {
                        TextButton(
                            onClick = onDiscard,
                            modifier = Modifier.testTag("apk_discard_button")
                        ) {
                            Text("Discard", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("apk_cancel_save_button")
                    ) {
                        Text("Cancel")
                    }
                }
            }
        },
        dismissButton = null
    )
}

@Composable
fun ApkUpdatedInstallDialog(
    apkName: String,
    bakName: String?,
    signed: Boolean,
    savedToFallbackCopy: Boolean,
    onDismiss: () -> Unit,
    onInstall: () -> Unit,
    onOpenFolder: (() -> Unit)? = null
) {
    val ext = LocalDualDexColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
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
                text = if (signed) "APK Saved & Signed" else "APK Saved",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (signed) {
                        "'$apkName' was updated and signed (v1+v2+v3). Ready to install on your device."
                    } else {
                        "'$apkName' was updated without re-signing."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                if (bakName != null) {
                    Surface(
                        color = ext.activePaneHeader,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Backup updated: $bakName",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                            color = ext.codeColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                if (savedToFallbackCopy) {
                    Text(
                        text = "Original system partition is read-only — saved modified APK + .bak into DualDex/apks/ so you can install cleanly.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.folderColor
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onInstall,
                colors = ButtonDefaults.buttonColors(containerColor = ext.apkColor),
                modifier = Modifier.testTag("apk_updated_install_button")
            ) {
                Icon(Icons.Filled.PhoneAndroid, null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    if (com.example.data.SplitApkConverter.isSplitBundle(apkName)) "Install Split Bundle" else "Install APK",
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            Row {
                if (onOpenFolder != null) {
                    TextButton(onClick = onOpenFolder) { Text("Open Folder") }
                }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )
}


