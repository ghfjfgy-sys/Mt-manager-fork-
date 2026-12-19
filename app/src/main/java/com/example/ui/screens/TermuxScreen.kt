package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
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
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ShellBackend
import com.example.data.ShellOutput
import com.example.data.StorageAccessHelper
import com.example.data.TermuxHelper
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalDualDexColors
import kotlinx.coroutines.launch

@Composable
fun TermuxScreen(
    activePath: String,
    shizukuReady: Boolean,
    rootReady: Boolean,
    onMessage: (String) -> Unit,
    onLocalChanged: () -> Unit,
    onClose: () -> Unit
) {
    val ext = LocalDualDexColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val isInstalled = remember(context) { TermuxHelper.isTermuxInstalled(context) }
    val termuxVer = remember(context) { TermuxHelper.getTermuxVersion(context) }

    var backend by remember {
        mutableStateOf(
            when {
                rootReady -> ShellBackend.ROOT_SU
                shizukuReady -> ShellBackend.SHIZUKU
                else -> ShellBackend.LOCAL_SH
            }
        )
    }
    var cmdInput by remember { mutableStateOf("") }
    var isRunning by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf<List<ShellOutput>>(emptyList()) }
    var showAccessHub by remember { mutableStateOf(false) }
    val allFilesOk = remember(context) { StorageAccessHelper.hasAllFilesAccess() }
    val installOk = remember(context) { StorageAccessHelper.canInstallPackages(context) }

    fun execute(cmd: String) {
        val trimmed = cmd.trim()
        if (trimmed.isEmpty() || isRunning) return
        isRunning = true
        scope.launch {
            val out = TermuxHelper.runCommand(trimmed, activePath, backend)
            history = listOf(out) + history.take(25)
            isRunning = false
            cmdInput = ""
            if (trimmed.contains("rm ") || trimmed.contains("mv ") || trimmed.contains("cp ") || trimmed.contains("mkdir ") || trimmed.contains("touch ")) {
                onLocalChanged()
            }
        }
    }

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
            IconButton(onClick = onClose, modifier = Modifier.testTag("termux_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close")
            }
            Icon(Icons.Filled.Terminal, null, tint = ext.apkColor, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Termux & Shell", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Text(
                    text = if (isInstalled) "Termux installed${termuxVer?.let { " v$it" } ?: ""}" else "Termux not installed",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isInstalled) ext.apkColor else ext.folderColor
                )
            }
            IconButton(onClick = { history = emptyList() }) {
                Icon(Icons.Filled.DeleteSweep, "Clear output", modifier = Modifier.size(20.dp))
            }
        }

        HorizontalDivider(color = ext.borderSubtle)

        // Termux App Launcher & Install Cards
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = isInstalled,
                        onClick = {
                            TermuxHelper.openTermux(context, activePath)
                                .onSuccess { onMessage(it) }
                                .onFailure { onMessage(it.message ?: "Cannot open Termux") }
                        },
                        modifier = Modifier.weight(1f).testTag("termux_open_button")
                    ) {
                        Icon(Icons.Filled.OpenInNew, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open Termux", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            TermuxHelper.openInstallPage(context, useGithub = false)
                                .onFailure { onMessage("Cannot open browser") }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Download, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("F-Droid", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            TermuxHelper.openInstallPage(context, useGithub = true)
                                .onFailure { onMessage("Cannot open browser") }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("GitHub", maxLines = 1)
                    }
                }
                Text(
                    text = "Working dir: $activePath",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = showAccessHub,
                        onClick = { showAccessHub = !showAccessHub },
                        label = { Text("Access & Wireless ADB") },
                        trailingIcon = {
                            Icon(
                                imageVector = if (showAccessHub) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("termux_access_hub_toggle")
                    )
                    OutlinedButton(
                        onClick = {
                            if (!StorageAccessHelper.openDeveloperOptions(context)) {
                                onMessage("Enable Developer Options in Settings > About Phone")
                            }
                        },
                        modifier = Modifier.testTag("termux_dev_options_button")
                    ) {
                        Icon(Icons.Filled.Settings, null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Dev Opts", maxLines = 1)
                    }
                }
                if (showAccessHub) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "AUTHORIZED ACCESS CHANNELS",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = ext.activePaneBorder
                            )
                            Text(
                                "All Files: ${if (allFilesOk) "ON" else "OFF"} · Install APKs: ${if (installOk) "ON" else "OFF"} · Shizuku: ${if (shizukuReady) "READY" else "OFF"} · Root: ${if (rootReady) "ACTIVE" else "OFF"}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "DocumentsProvider: active (DualDex visible in System File Picker & Termux)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString("adb pair <IP>:<PAIR_PORT> <CODE> && adb connect <IP>:<PORT>"))
                                        onMessage("Copied Wireless ADB pair/connect template")
                                    }
                                ) {
                                    Icon(Icons.Filled.ContentCopy, null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Copy adb pair", style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString("adb shell sh /storage/emulated/0/Android/data/moe.shizuku.privileged.api/start.sh"))
                                        onMessage("Copied Shizuku ADB start command")
                                    }
                                ) {
                                    Icon(Icons.Filled.ContentCopy, null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Copy Shizuku start", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = ext.borderSubtle)

        // Backend Selector & Quick Commands
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShellBackend.entries.forEach { b ->
                    FilterChip(
                        selected = backend == b,
                        onClick = { backend = b },
                        label = { Text(b.label) }
                    )
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "id",
                    "getenforce",
                    "mount | head -n 30",
                    "ls -la",
                    "df -h",
                    "getprop ro.build.version.release",
                    "getprop ro.csc.sales_code",
                    "getprop ro.product.model",
                    "cat /proc/version",
                    "ls -la /storage/emulated/0/Android/data"
                ).forEach { quick ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        FilterChip(
                            selected = false,
                            onClick = { execute(quick) },
                            label = { Text(quick, style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont)) }
                        )
                    }
                }
            }
        }

        // Output console
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (history.isEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Run real commands using local sh, Shizuku, or Root (su). Tap Open Termux above to jump into Termux with your active folder's cd command copied to the clipboard.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
            items(history) { item ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "[${item.backend.label}] $ ${item.command}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFont, fontWeight = FontWeight.Bold),
                                color = if (item.isSuccess) ext.apkColor else MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "exit ${item.exitCode} · ${item.durationMs}ms",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(item.stdout.ifBlank { item.stderr }))
                                    onMessage("Output copied")
                                }
                            ) {
                                Icon(Icons.Filled.ContentCopy, "Copy", modifier = Modifier.size(15.dp))
                            }
                        }
                        if (item.stdout.isNotBlank()) {
                            Text(
                                item.stdout.trimEnd(),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (item.stderr.isNotBlank()) {
                            Text(
                                item.stderr.trimEnd(),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }

        // Command Input Bar
        HorizontalDivider(color = ext.borderSubtle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = cmdInput,
                onValueChange = { cmdInput = it },
                placeholder = { Text("Enter shell command...") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont),
                modifier = Modifier.weight(1f).testTag("termux_cmd_input")
            )
            Spacer(modifier = Modifier.width(6.dp))
            IconButton(
                enabled = !isRunning && cmdInput.isNotBlank(),
                onClick = { execute(cmdInput) },
                modifier = Modifier.testTag("termux_run_button")
            ) {
                if (isRunning) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.AutoMirrored.Filled.Send, "Run command", tint = ext.activePaneBorder)
                }
            }
        }
    }
}
