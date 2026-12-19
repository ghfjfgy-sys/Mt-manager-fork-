package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FileRepository
import com.example.data.KeystoreInfo
import com.example.data.KeystoreManager
import com.example.data.RemoteClient
import com.example.data.RemoteConnectionConfig
import com.example.data.RemoteFileEntry
import com.example.data.RemoteProtocol
import com.example.data.SamsungCscHelper
import com.example.data.SamsungCscStatus
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalDualDexColors
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun RemoteStorageScreen(
    activeLocalDir: String,
    onMessage: (String) -> Unit,
    onLocalChanged: () -> Unit,
    onClose: () -> Unit
) {
    val ext = LocalDualDexColors.current
    val scope = rememberCoroutineScope()

    var protocol by remember { mutableStateOf(RemoteProtocol.WEBDAV) }
    var host by remember { mutableStateOf("") }
    var portText by remember { mutableStateOf("443") }
    var path by remember { mutableStateOf("/") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    var entries by remember { mutableStateOf<List<RemoteFileEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("Enter WebDAV or SFTP server details to browse files.") }
    var uploadTargetName by remember { mutableStateOf("") }

    BackHandler(onBack = onClose)

    fun buildConfig(targetPath: String = path) = RemoteConnectionConfig(
        protocol = protocol,
        host = host.trim(),
        port = portText.toIntOrNull() ?: if (protocol == RemoteProtocol.SFTP) 22 else 443,
        path = targetPath.ifBlank { "/" },
        username = username,
        password = password
    )

    fun connectAndList(targetPath: String = path) {
        if (host.isBlank()) {
            onMessage("Enter server host or URL")
            return
        }
        loading = true
        path = targetPath.ifBlank { "/" }
        scope.launch {
            RemoteClient.list(buildConfig(path))
                .onSuccess { list ->
                    entries = list
                    statusText = "${protocol.name} connected • ${list.size} item(s) in $path"
                }
                .onFailure { err ->
                    statusText = "Error: ${err.message}"
                    onMessage(err.message ?: "Connection failed")
                }
            loading = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close")
            }
            Icon(Icons.Filled.Cloud, null, tint = ext.activePaneBorder, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Remote Storage (WebDAV / SFTP)", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
            IconButton(onClick = { connectAndList(path) }) {
                Icon(Icons.Filled.Refresh, "Refresh")
            }
        }
        HorizontalDivider(color = ext.borderSubtle)

        Column(modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = protocol == RemoteProtocol.WEBDAV,
                    onClick = { protocol = RemoteProtocol.WEBDAV; portText = "443" },
                    label = { Text("WebDAV (HTTP/S)") }
                )
                FilterChip(
                    selected = protocol == RemoteProtocol.SFTP,
                    onClick = { protocol = RemoteProtocol.SFTP; portText = "22" },
                    label = { Text("SFTP (SSH)") }
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text(if (protocol == RemoteProtocol.WEBDAV) "Host / URL" else "SSH Host") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it },
                    label = { Text("Port") },
                    singleLine = true,
                    modifier = Modifier.width(80.dp)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    label = { Text("Remote Path") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = { connectAndList(path) }, enabled = !loading) {
                    Text("Connect")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = uploadTargetName,
                    onValueChange = { uploadTargetName = it },
                    label = { Text("Upload filename from active pane") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    val f = File(activeLocalDir, uploadTargetName.trim())
                    if (!f.exists() || !f.isFile) {
                        onMessage("File not found in active pane: ${uploadTargetName.trim()}")
                    } else {
                        loading = true
                        scope.launch {
                            RemoteClient.upload(buildConfig(path), f, path)
                                .onSuccess {
                                    onMessage("Uploaded ${f.name}")
                                    connectAndList(path)
                                }
                                .onFailure { onMessage("Upload failed: ${it.message}") }
                            loading = false
                        }
                    }
                }) {
                    Icon(Icons.Filled.Upload, "Upload", tint = ext.apkColor)
                }
            }

            if (loading) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text("Communicating with server...", style = MaterialTheme.typography.bodySmall)
                }
            } else {
                Text(statusText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(entries) { e ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (e.isDirectory) connectAndList(e.fullPath)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (e.isDirectory) Icons.Filled.Folder else Icons.Filled.InsertDriveFile,
                                contentDescription = null,
                                tint = if (e.isDirectory) ext.folderColor else ext.codeColor,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(e.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (e.isDirectory) e.fullPath else FileRepository.formatSize(e.sizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!e.isDirectory) {
                                IconButton(onClick = {
                                    loading = true
                                    val dest = File(activeLocalDir, e.name)
                                    scope.launch {
                                        RemoteClient.download(buildConfig(path), e.fullPath, dest)
                                            .onSuccess {
                                                onMessage("Downloaded ${dest.name}")
                                                onLocalChanged()
                                            }
                                            .onFailure { onMessage("Download failed: ${it.message}") }
                                        loading = false
                                    }
                                }) {
                                    Icon(Icons.Filled.Download, "Download", tint = ext.activePaneBorder, modifier = Modifier.size(18.dp))
                                }
                            }
                            IconButton(onClick = {
                                loading = true
                                scope.launch {
                                    RemoteClient.delete(buildConfig(path), e.fullPath)
                                        .onSuccess {
                                            onMessage("Deleted ${e.name}")
                                            connectAndList(path)
                                        }
                                        .onFailure { onMessage("Delete failed: ${it.message}") }
                                    loading = false
                                }
                            }) {
                                Icon(Icons.Filled.Delete, "Delete", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun KeystoreManagerScreen(
    activeLocalDir: String,
    onMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    val ctx = LocalContext.current
    val ext = LocalDualDexColors.current
    val scope = rememberCoroutineScope()

    var savedKeys by remember { mutableStateOf(KeystoreManager.listSavedKeys(ctx)) }
    var importPath by remember { mutableStateOf(activeLocalDir) }
    var inspectTarget by remember { mutableStateOf<File?>(null) }
    var inspectPassword by remember { mutableStateOf("") }
    var info by remember { mutableStateOf<KeystoreInfo?>(null) }

    BackHandler(onBack = onClose)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close")
            }
            Icon(Icons.Filled.Key, null, tint = ext.folderColor, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Custom Signature Keys", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        }
        HorizontalDivider(color = ext.borderSubtle)

        Column(modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Import Existing Keystore (.jks / .keystore / .p12)", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = importPath,
                        onValueChange = { importPath = it },
                        label = { Text("Absolute path to keystore file") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val src = File(importPath.trim())
                            scope.launch {
                                KeystoreManager.importKeystore(ctx, src)
                                    .onSuccess {
                                        savedKeys = KeystoreManager.listSavedKeys(ctx)
                                        onMessage("Imported ${it.name}")
                                    }
                                    .onFailure { onMessage(it.message ?: "Import failed") }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Import into DualDex Vault")
                    }
                }
            }

            Text("SAVED KEYSTORES (${savedKeys.size})", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = ext.activePaneBorder)

            if (savedKeys.isEmpty()) {
                Text(
                    "No custom signing keys imported yet. Import a .jks, .keystore, or .p12 file above to inspect its aliases and SHA-1/SHA-256 certificate fingerprints.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(savedKeys) { file ->
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().clickable {
                                inspectTarget = file
                                inspectPassword = ""
                            }
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Key, null, tint = ext.apkColor, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(file.name, style = MaterialTheme.typography.titleSmall)
                                    Text(FileRepository.formatSize(file.length()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        KeystoreManager.deleteKeystore(file)
                                        savedKeys = KeystoreManager.listSavedKeys(ctx)
                                        onMessage("Deleted ${file.name}")
                                    }
                                }) {
                                    Icon(Icons.Filled.Delete, "Delete key", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }

            info?.let { ks ->
                Surface(color = ext.activePaneHeader, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${ks.fileName} (${ks.format})", style = MaterialTheme.typography.titleSmall, color = ext.apkColor)
                        ks.aliases.forEach { a ->
                            Text("Alias: ${a.alias}", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold))
                            Text("Subject: ${a.subjectDn}", style = MaterialTheme.typography.labelSmall)
                            Text("SHA-256: ${a.sha256}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 9.5.sp))
                            Text("Valid until: ${a.validUntil}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    inspectTarget?.let { file ->
        AlertDialog(
            onDismissRequest = { inspectTarget = null },
            title = { Text("Unlock ${file.name}") },
            text = {
                OutlinedTextField(
                    value = inspectPassword,
                    onValueChange = { inspectPassword = it },
                    label = { Text("Keystore Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val f = file
                    val pw = inspectPassword
                    inspectTarget = null
                    scope.launch {
                        KeystoreManager.inspectKeystore(f, pw)
                            .onSuccess { info = it }
                            .onFailure { onMessage("Cannot unlock: ${it.message}") }
                    }
                }) { Text("Inspect") }
            },
            dismissButton = {
                TextButton(onClick = { inspectTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun SamsungCscScreen(
    useRoot: Boolean,
    useShizuku: Boolean,
    onOpenEfsFolder: (String) -> Unit,
    onMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    val ctx = LocalContext.current
    val ext = LocalDualDexColors.current
    val scope = rememberCoroutineScope()

    var status by remember { mutableStateOf<SamsungCscStatus?>(null) }
    var newCode by remember { mutableStateOf("") }
    var confirmWrite by remember { mutableStateOf(false) }

    fun refresh() {
        scope.launch {
            val s = SamsungCscHelper.inspect(useRoot = useRoot, useShizuku = useShizuku)
            status = s
            if (newCode.isEmpty() && !s.mpsFileValue.isNullOrBlank()) {
                newCode = s.mpsFileValue.take(3).uppercase()
            }
        }
    }

    LaunchedEffect(Unit) { refresh() }
    BackHandler(onBack = onClose)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close")
            }
            Icon(Icons.Filled.SimCard, null, tint = ext.folderColor, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Samsung EFS / CSC", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
            IconButton(onClick = { refresh() }) {
                Icon(Icons.Filled.Refresh, "Refresh")
            }
        }
        HorizontalDivider(color = ext.borderSubtle)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val s = status
            if (s == null) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
            } else {
                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Device CSC Properties (getprop)", style = MaterialTheme.typography.titleSmall, color = ext.activePaneBorder)
                        Text("Sales Code: ${s.activeSalesCode}", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFont, fontWeight = FontWeight.Bold))
                        Text("Boot Code: ${s.bootSalesCode} • OMC: ${s.omcCode}", style = MaterialTheme.typography.labelSmall)
                        Text("EFS Source: ${s.accessSource}", style = MaterialTheme.typography.labelSmall, color = if (s.mpsReadable) ext.apkColor else MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${s.mpsFilePath}: ${s.mpsFileValue ?: "Not accessible (EACCES)"}", style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont))
                    }
                }

                s.errorNote?.let { note ->
                    Surface(color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                            Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onOpenEfsFolder("/efs") }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.FolderOpen, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open /efs")
                    }
                    OutlinedButton(onClick = { onOpenEfsFolder("/efs/imei") }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.FolderOpen, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open /efs/imei")
                    }
                }

                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Edit CSC File (Auto .bak Backup)", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Target: ${s.mpsFilePath} (requires Root / writable /efs)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = newCode,
                            onValueChange = { newCode = it.uppercase().take(3) },
                            label = { Text("3-letter CSC (e.g. EUX, XSG, KSA, TUR)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { confirmWrite = true },
                            enabled = newCode.length == 3,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Write CSC with Backup")
                        }
                    }
                }
            }
        }
    }

    if (confirmWrite) {
        val targetPath = status?.mpsFilePath ?: "/efs/imei/mps_code.dat"
        AlertDialog(
            onDismissRequest = { confirmWrite = false },
            title = { Text("Warning: Modifying /efs") },
            text = {
                Text("Writing '$newCode' to $targetPath modifies a critical Samsung modem/CSC file. A .bak backup will be created first if writable. Continue?")
            },
            confirmButton = {
                Button(onClick = {
                    confirmWrite = false
                    scope.launch {
                        SamsungCscHelper.writeCscCode(
                            path = targetPath,
                            newCode = newCode,
                            cacheDir = ctx.cacheDir,
                            useRoot = useRoot,
                            useShizuku = useShizuku
                        ).onSuccess {
                            onMessage("Updated $targetPath → $newCode (.bak saved)")
                            refresh()
                        }.onFailure {
                            onMessage(it.message ?: "Write failed (Root required for /efs)")
                        }
                    }
                }) { Text("Confirm Write") }
            },
            dismissButton = {
                TextButton(onClick = { confirmWrite = false }) { Text("Cancel") }
            }
        )
    }
}
