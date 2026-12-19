package com.example.ui.screens

import android.content.Intent
import android.provider.Settings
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
import androidx.compose.material.icons.filled.ContentCopy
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
import androidx.compose.material.icons.filled.Wifi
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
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
import com.example.data.ShizukuManager
import com.example.data.ShizukuStatus
import androidx.compose.foundation.horizontalScroll
import com.example.data.defaultPort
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
    var statusText by remember { mutableStateOf("Enter WebDAV, SFTP, FTP, or SMB server details to browse files.") }
    var uploadTargetName by remember { mutableStateOf("") }

    BackHandler(onBack = onClose)

    fun buildConfig(targetPath: String = path) = RemoteConnectionConfig(
        protocol = protocol,
        host = host.trim(),
        port = portText.toIntOrNull() ?: protocol.defaultPort(),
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
            Text("Remote (DAV/SFTP/FTP/SMB)", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconButton(onClick = { connectAndList(path) }) {
                Icon(Icons.Filled.Refresh, "Refresh")
            }
        }
        HorizontalDivider(color = ext.borderSubtle)

        Column(modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    RemoteProtocol.WEBDAV to "WebDAV",
                    RemoteProtocol.SFTP to "SFTP",
                    RemoteProtocol.FTP to "FTP",
                    RemoteProtocol.SMB to "SMB2/3"
                ).forEach { (proto, label) ->
                    FilterChip(
                        selected = protocol == proto,
                        onClick = {
                            protocol = proto
                            portText = proto.defaultPort().toString()
                            if (proto == RemoteProtocol.SMB && path == "/") {
                                path = "/ShareName"
                            } else if (proto != RemoteProtocol.SMB && path == "/ShareName") {
                                path = "/"
                            }
                        },
                        label = { Text(label, maxLines = 1) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = {
                        Text(
                            when (protocol) {
                                RemoteProtocol.WEBDAV -> "Host / URL"
                                RemoteProtocol.SFTP -> "SSH Host"
                                RemoteProtocol.FTP -> "FTP Host"
                                RemoteProtocol.SMB -> "SMB Host / IP"
                            }
                        )
                    },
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
    defaultKeystoreName: String? = null,
    onSetDefaultKeystore: (String?) -> Unit = {},
    onMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val ext = LocalDualDexColors.current
    val scope = rememberCoroutineScope()

    var savedKeys by remember { mutableStateOf(KeystoreManager.listSavedKeys(ctx)) }
    var importPath by remember { mutableStateOf(activeLocalDir) }
    var certApkPath by remember { mutableStateOf(activeLocalDir) }
    var extractedCerts by remember { mutableStateOf<List<com.example.data.ExtractedAppCert>>(emptyList()) }
    var inspectTarget by remember { mutableStateOf<File?>(null) }
    var inspectPassword by remember { mutableStateOf("") }
    var info by remember { mutableStateOf<KeystoreInfo?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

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

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Smart Quick Actions: Generate / Temp Key
            item {
                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Create or Quick-Sign Key", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { showCreateDialog = true },
                                modifier = Modifier.weight(1f).testTag("keys_generate_button")
                            ) {
                                Text("Generate RSA Key", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        KeystoreManager.generateOrGetTempKey(ctx)
                                            .onSuccess { f ->
                                                savedKeys = KeystoreManager.listSavedKeys(ctx)
                                                if (defaultKeystoreName == null) onSetDefaultKeystore(f.name)
                                                onMessage("Temp key ready: ${f.name} (pass: ${KeystoreManager.TEMP_KEY_PASSWORD}, alias: ${KeystoreManager.TEMP_KEY_ALIAS})")
                                            }
                                            .onFailure { onMessage("Temp key error: ${it.message}") }
                                    }
                                },
                                modifier = Modifier.weight(1f).testTag("keys_temp_button")
                            ) {
                                Text("1-Tap Temp Key", maxLines = 1)
                            }
                        }
                        Text(
                            "Temp key uses password '${KeystoreManager.TEMP_KEY_PASSWORD}' and alias '${KeystoreManager.TEMP_KEY_ALIAS}'. Saved in DualDex/keys/.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Import existing keystore
            item {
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
            }

            // Extract public certificate from APK (honest note about private keys)
            item {
                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Extract App Public Certificate (.pem)", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Note: APKs only store their public X.509 certificate, never the private signing key. Even tiny edits break original signatures, so re-sign modified third-party APKs with your own or Temp key.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = certApkPath,
                            onValueChange = { certApkPath = it },
                            label = { Text("Absolute path to .apk file") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = {
                                val p = certApkPath.trim()
                                scope.launch {
                                    KeystoreManager.extractAppPublicCertificates(ctx, p)
                                        .onSuccess { list ->
                                            extractedCerts = list
                                            if (list.isEmpty()) onMessage("No signing certificate found in APK")
                                            else onMessage("Extracted ${list.size} public certificate(s)")
                                        }
                                        .onFailure { onMessage("Extract failed: ${it.message}") }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("keys_extract_cert_button")
                        ) {
                            Text("Inspect & Extract Public Cert")
                        }
                        extractedCerts.forEach { cert ->
                            Surface(color = ext.activePaneHeader, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(cert.sourceEntry, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = ext.apkColor)
                                    Text("Subject: ${cert.subjectDn}", style = MaterialTheme.typography.labelSmall)
                                    Text("SHA-256: ${cert.sha256}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 9.sp))
                                    Text("Valid until: ${cert.validUntil}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = {
                                            clipboard.setText(AnnotatedString(cert.sha256))
                                            onMessage("SHA-256 copied")
                                        }) { Text("Copy SHA-256") }
                                        TextButton(onClick = {
                                            scope.launch {
                                                val hint = File(certApkPath.trim()).nameWithoutExtension
                                                KeystoreManager.savePublicCertPem(ctx, hint, cert.pem)
                                                    .onSuccess { onMessage("Saved ${it.name} → DualDex/keys/") }
                                                    .onFailure { onMessage("Save failed: ${it.message}") }
                                            }
                                        }) { Text("Save .pem") }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    "SAVED KEYSTORES (${savedKeys.size})",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = ext.activePaneBorder
                )
            }

            if (savedKeys.isEmpty()) {
                item {
                    Text(
                        "No custom signing keys yet. Generate an RSA key, tap '1-Tap Temp Key', or import a .jks / .p12 file above.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(savedKeys) { file ->
                    val isDefault = file.name == defaultKeystoreName
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().clickable {
                            inspectTarget = file
                            inspectPassword = if (file.name == KeystoreManager.TEMP_KEY_FILENAME) KeystoreManager.TEMP_KEY_PASSWORD else ""
                        }
                    ) {
                        Row(modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Key, null, tint = if (isDefault) ext.folderColor else ext.apkColor, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(file.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (isDefault) {
                                        Surface(color = ext.folderColor.copy(alpha = 0.2f), shape = RoundedCornerShape(4.dp)) {
                                            Text("DEFAULT", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold), color = ext.folderColor, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                                        }
                                    }
                                }
                                Text(FileRepository.formatSize(file.length()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = {
                                val next = if (isDefault) null else file.name
                                onSetDefaultKeystore(next)
                                onMessage(if (next != null) "Default key: ${file.name}" else "Default key cleared")
                            }) {
                                Text(if (isDefault) "Active" else "Set Default", style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    KeystoreManager.deleteKeystore(file)
                                    if (isDefault) onSetDefaultKeystore(null)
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

            info?.let { ks ->
                item {
                    Surface(color = ext.activePaneHeader, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
    }

    if (showCreateDialog) {
        var fileName by remember { mutableStateOf("my_release.p12") }
        var alias by remember { mutableStateOf("release") }
        var password by remember { mutableStateOf("") }
        var cn by remember { mutableStateOf("DualDex Developer") }
        var org by remember { mutableStateOf("DualDex") }
        var country by remember { mutableStateOf("US") }
        var yearsText by remember { mutableStateOf("25") }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Generate RSA-2048 Keystore") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = fileName, onValueChange = { fileName = it }, label = { Text("Filename (.p12)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = alias, onValueChange = { alias = it }, label = { Text("Key Alias") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password (min 6 chars)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(value = cn, onValueChange = { cn = it }, label = { Text("Common Name (CN)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = org, onValueChange = { org = it }, label = { Text("Organization (O)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = country, onValueChange = { country = it.take(2) }, label = { Text("Country") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = yearsText, onValueChange = { yearsText = it.filter(Char::isDigit).take(2) }, label = { Text("Years") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = fileName.isNotBlank() && password.length >= 6,
                    onClick = {
                        val safeName = if (fileName.endsWith(".p12", ignoreCase = true) || fileName.endsWith(".pfx", ignoreCase = true)) fileName.trim() else "${fileName.trim()}.p12"
                        val target = File(KeystoreManager.keysDir(ctx), safeName)
                        val yrs = yearsText.toIntOrNull() ?: 25
                        showCreateDialog = false
                        scope.launch {
                            KeystoreManager.generateKeystore(target, alias, password, cn, org, country, yrs)
                                .onSuccess {
                                    savedKeys = KeystoreManager.listSavedKeys(ctx)
                                    onSetDefaultKeystore(it.name)
                                    onMessage("Generated ${it.name} & set as default")
                                }
                                .onFailure { onMessage("Generation failed: ${it.message}") }
                        }
                    }
                ) { Text("Generate") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") } }
        )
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
    val clipboard = LocalClipboardManager.current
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
                // 1. Live Device CSC Properties
                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("Device CSC Properties (getprop)", style = MaterialTheme.typography.titleSmall, color = ext.activePaneBorder)
                        Text("Sales Code: ${s.activeSalesCode}", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFont, fontWeight = FontWeight.Bold))
                        Text("Boot: ${s.bootSalesCode} • OMC: ${s.omcCode} • Country: ${s.countryCode}", style = MaterialTheme.typography.labelSmall)
                        Text("RIL Sales: ${s.rilSalesCode} • OMC Build: ${s.omcBuildId}", style = MaterialTheme.typography.labelSmall)
                        Text("PDA: ${s.pdaVersion} • SELinux: ${s.selinuxMode}", style = MaterialTheme.typography.labelSmall)
                        Text(
                            "EFS Source: ${s.accessSource}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (s.mpsReadable) ext.apkColor else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "${s.mpsFilePath}: ${s.mpsFileValue ?: "Not accessible (EACCES)"}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont)
                        )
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

                // 2. Wireless Debugging / Shizuku-Next (ADB Shell uid=2000)
                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Wifi, null, tint = ext.apkColor, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Wireless Debugging / Shizuku (ADB)", style = MaterialTheme.typography.titleSmall)
                        }
                        val stLabel = when (s.shizukuStatus) {
                            ShizukuStatus.CONNECTED_ROOT -> "Connected: Shizuku ROOT (uid=0)"
                            ShizukuStatus.CONNECTED_SHELL -> "Connected: Wireless ADB Shell (uid=2000)"
                            ShizukuStatus.PERMISSION_REQUIRED -> "Shizuku running — tap Grant below"
                            ShizukuStatus.CONNECTING -> "Connecting to Shizuku..."
                            ShizukuStatus.ERROR -> "Shizuku error — retry"
                            ShizukuStatus.NOT_RUNNING -> "Not connected — pair Wireless Debugging with Shizuku"
                        }
                        Text(stLabel, style = MaterialTheme.typography.labelSmall, color = ext.activePaneBorder)
                        Text(
                            "On unrooted phones, Wireless Debugging gives ADB Shell (uid=2000) via Shizuku / Shizuku-Next to read extended system properties, dumpsys, and test /efs permissions. Enforcing SELinux still blocks direct /efs writes without Root.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        ctx.startActivity(
                                            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }.onFailure {
                                        onMessage("Enable Developer Options in Android Settings first")
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Wireless Debug", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Button(
                                onClick = {
                                    when (s.shizukuStatus) {
                                        ShizukuStatus.PERMISSION_REQUIRED -> ShizukuManager.requestPermission()
                                        ShizukuStatus.NOT_RUNNING -> {
                                            ShizukuManager.refreshStatus(autoBind = true)
                                            if (!ShizukuManager.launchShizukuApp(ctx)) {
                                                onMessage("Install & start Shizuku or Shizuku-Next via Wireless Debugging")
                                            }
                                        }
                                        else -> {
                                            ShizukuManager.refreshStatus(autoBind = true)
                                            refresh()
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    when (s.shizukuStatus) {
                                        ShizukuStatus.PERMISSION_REQUIRED -> "Grant Shizuku"
                                        ShizukuStatus.CONNECTED_SHELL, ShizukuStatus.CONNECTED_ROOT -> "Re-Test /efs"
                                        else -> "Open Shizuku"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // 3. Direct /efs folder browsing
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

                // 4. Direct CSC editor (Root / Writable /efs)
                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Edit CSC File (Auto .bak Backup)", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Target: ${s.mpsFilePath} (Root: ${if (s.rootAvailable) "Available" else "Not found"})",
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

                // 5. PC / SamFW Modem AT Command Pack
                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("PC / SamFW Modem AT Method", style = MaterialTheme.typography.titleSmall, color = ext.folderColor)
                        Text(
                            "SamFW changes CSC by sending AT+PRECONFG commands over Samsung's USB CDC/ACM modem serial port from a PC. Standard Android apps cannot access the phone's own USB modem port directly (requires PC or USB OTG from another device).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (s.modemNodes.isEmpty()) {
                                "Local /dev modem nodes: none visible (restricted by SELinux)"
                            } else {
                                "Visible /dev nodes: ${s.modemNodes.joinToString(", ")}"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SamsungCscHelper.buildAtCommands(newCode.ifBlank { "EUX" }).forEach { (label, cmd) ->
                            CscCopyCommandRow(label = label, command = cmd) {
                                clipboard.setText(AnnotatedString(cmd))
                                onMessage("Copied: $cmd")
                            }
                        }
                    }
                }

                // 6. Copyable Wireless ADB Command Pack
                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Wireless ADB Command Pack", style = MaterialTheme.typography.titleSmall, color = ext.activePaneBorder)
                        SamsungCscHelper.buildWirelessAdbCommands().forEach { (label, cmd) ->
                            CscCopyCommandRow(label = label, command = cmd) {
                                clipboard.setText(AnnotatedString(cmd))
                                onMessage("Copied: $cmd")
                            }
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
                            onMessage(it.message ?: "Write failed (Root or PC SamFW AT required)")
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

@Composable
private fun CscCopyCommandRow(
    label: String,
    command: String,
    onCopy: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = LocalDualDexColors.current.activePaneBorder)
                Text(
                    command,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(onClick = onCopy) {
                Icon(Icons.Filled.ContentCopy, "Copy $label", modifier = Modifier.size(16.dp))
            }
        }
    }
}
