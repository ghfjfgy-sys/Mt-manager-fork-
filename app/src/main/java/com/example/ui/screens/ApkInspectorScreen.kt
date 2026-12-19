package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.FileRepository
import com.example.model.ApkDetails
import com.example.model.InstalledAppSummary
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.example.ui.components.ApkIconCache
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalDualDexColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ApkInspectorScreen(
    details: ApkDetails,
    onBrowseContents: (String) -> Unit,
    onOpenDexEntry: (dexName: String) -> Unit,
    onOpenArsc: () -> Unit,
    onOpenAxml: () -> Unit,
    onSignApk: () -> Unit,
    onOptimizeApk: () -> Unit,
    onInstallApk: () -> Unit = {},
    onAskAi: () -> Unit = {},
    onOpenHex: () -> Unit,
    onCopyToPane: () -> Unit,
    onCopyDigest: (String) -> Unit,
    onClose: () -> Unit,
    lastExportedApkName: String? = null,
    onOpenExtractedFolder: () -> Unit = {}
) {
    val ext = LocalDualDexColors.current
    val clipboard = LocalClipboardManager.current
    var tabIndex by remember { mutableIntStateOf(0) }
    val tabs = listOf("Overview", "DEX (${details.entryStats.dexCount})", "Perms (${details.permissions.size})", "AXML")

    BackHandler(onBack = onClose)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose, modifier = Modifier.testTag("apk_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_close))
            }
            Text(
                text = "APK Inspector",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onAskAi, modifier = Modifier.testTag("apk_ask_ai_button")) {
                Icon(Icons.Filled.AutoAwesome, "Ask AI RE Expert", tint = ext.activePaneBorder)
            }
            IconButton(onClick = onOpenExtractedFolder, modifier = Modifier.testTag("apk_open_apks_folder_button")) {
                Icon(Icons.Filled.FolderOpen, "Open DualDex/apks/", tint = ext.folderColor)
            }
            IconButton(onClick = onOpenHex) {
                Icon(Icons.Filled.Memory, "Open in Hex", tint = ext.hexColor)
            }
        }

        // Hero APK Identity Card
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val ctx = LocalContext.current
                    var cachedIcon by remember(details.apkPath, details.icon) {
                        mutableStateOf(
                            details.icon?.asImageBitmap()
                                ?: ApkIconCache.getCached(details.apkPath, details.apkSize, 0L)
                        )
                    }
                    LaunchedEffect(details.apkPath) {
                        if (cachedIcon == null) {
                            cachedIcon = ApkIconCache.loadApkIcon(ctx, details.apkPath, details.apkSize, 0L)
                        }
                    }
                    if (cachedIcon != null) {
                        Image(
                            bitmap = cachedIcon!!,
                            contentDescription = details.appLabel,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .background(ext.apkColor.copy(alpha = 0.16f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Android, null, tint = ext.apkColor, modifier = Modifier.size(30.dp))
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = details.appLabel,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = details.packageName,
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.activePaneBorder,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "v${details.versionName} (${details.versionCode}) · ${FileRepository.formatSize(details.apkSize)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onBrowseContents(details.apkPath) },
                        modifier = Modifier.weight(1f).testTag("apk_browse_zip_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = ext.activePaneBorder)
                    ) {
                        Icon(Icons.Filled.FolderZip, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("View ZIP")
                    }
                    OutlinedButton(
                        onClick = onCopyToPane,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Download, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Extract")
                    }
                }

                AnimatedVisibility(visible = lastExportedApkName != null) {
                    Column {
                        Spacer(modifier = Modifier.height(8.dp))
                        ExtractedApkBanner(
                            fileName = lastExportedApkName.orEmpty(),
                            buttonTestTag = "apk_open_extracted_folder_button",
                            onOpenFolder = onOpenExtractedFolder
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // MT Manager-style APK quick tool chips
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ApkToolChip(
                        if (details.entryStats.dexSummary.size > 1) "Dex+ (${details.entryStats.dexSummary.size})" else "Dex+",
                        ext.apkColor
                    ) {
                        onOpenDexEntry("")
                    }
                    ApkToolChip("ARSC+", ext.folderColor, onOpenArsc)
                    ApkToolChip("AXML", ext.activePaneBorder, onOpenAxml)
                    ApkToolChip("Sign", ext.codeColor, onSignApk)
                    ApkToolChip("Optimize", ext.archiveColor, onOptimizeApk)
                    if (!details.isInstalledApp) {
                        ApkToolChip("Install", ext.apkColor, onInstallApk)
                    }
                    ApkToolChip("Ask AI", ext.activePaneBorder, onAskAi)
                }
            }
        }

        TabRow(
            selectedTabIndex = tabIndex,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = ext.activePaneBorder
        ) {
            tabs.forEachIndexed { i, title ->
                Tab(
                    selected = tabIndex == i,
                    onClick = { tabIndex = i },
                    text = { Text(title, style = MaterialTheme.typography.labelMedium, maxLines = 1) }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (tabIndex) {
                0 -> {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("SDK & PACKAGING", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = ext.activePaneBorder)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatBadge("Min SDK", "${details.minSdk}", ext.apkColor)
                                    StatBadge("Target SDK", "${details.targetSdk}", ext.activePaneBorder)
                                    StatBadge("Entries", "${details.entryStats.totalEntries}", ext.folderColor)
                                    StatBadge("Unpacked", FileRepository.formatSize(details.entryStats.uncompressedSize), ext.codeColor)
                                }
                                if (details.entryStats.nativeAbis.isNotEmpty()) {
                                    Text("Native ABIs: ${details.entryStats.nativeAbis.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }

                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("ARCHIVE BREAKDOWN", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = ext.archiveColor)
                                BreakdownRow("DEX bytecode files", details.entryStats.dexCount)
                                BreakdownRow("Resources (res/ + arsc)", details.entryStats.resCount)
                                BreakdownRow("Native libs (lib/)", details.entryStats.libCount)
                                BreakdownRow("Assets (assets/)", details.entryStats.assetCount)
                                BreakdownRow("META-INF signatures", details.entryStats.metaInfCount)
                                BreakdownRow("Other entries", details.entryStats.otherCount)
                            }
                        }
                    }

                    if (details.signaturesSha256.isNotEmpty()) {
                        items(details.signaturesSha256) { sig ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.Shield, null, tint = ext.apkColor, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("SHA-256 SIGNING CERT", style = MaterialTheme.typography.labelSmall, color = ext.apkColor)
                                        Text(sig, style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 9.5.sp))
                                    }
                                    IconButton(onClick = {
                                        clipboard.setText(AnnotatedString(sig))
                                        onCopyDigest("Signature SHA-256 copied")
                                    }) {
                                        Icon(Icons.Filled.ContentCopy, "Copy signature", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    if (details.entryStats.dexSummary.isEmpty()) {
                        item {
                            Text("No root DEX headers found in this APK.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        if (details.entryStats.dexSummary.size > 1) {
                            item {
                                Button(
                                    onClick = { onOpenDexEntry("") },
                                    colors = ButtonDefaults.buttonColors(containerColor = ext.activePaneBorder),
                                    modifier = Modifier.fillMaxWidth().testTag("inspector_multi_dex_button")
                                ) {
                                    Icon(Icons.Filled.Android, null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Select / Open All ${details.entryStats.dexSummary.size} DEX Files")
                                }
                            }
                        }
                        items(details.entryStats.dexSummary) { dex ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenDexEntry(dex.name) }
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(dex.name, style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFont), color = ext.apkColor)
                                        Text("Open Dex+ ›", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = ext.activePaneBorder)
                                    }
                                    Text("DEX v${dex.version} · ${FileRepository.formatSize(dex.sizeBytes)} · Adler32: 0x${dex.checksumHex}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Strings: ${dex.stringIdsSize}", style = MaterialTheme.typography.labelSmall)
                                        Text("Types: ${dex.typeIdsSize}", style = MaterialTheme.typography.labelSmall)
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Methods: ${dex.methodIdsSize}", style = MaterialTheme.typography.labelSmall)
                                        Text("Classes: ${dex.classDefsSize}", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    if (details.permissions.isEmpty()) {
                        item {
                            Text("No requested permissions declared.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        items(details.permissions) { perm ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.Security, null, tint = ext.folderColor, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(perm, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }

                3 -> {
                    if (details.manifestPreviewStrings.isEmpty()) {
                        item {
                            Text("Could not decode AXML string pool.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        item {
                            Text(
                                "Decoded binary AndroidManifest.xml string pool (${details.manifestPreviewStrings.size} strings):",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        items(details.manifestPreviewStrings) { str ->
                            Text(
                                text = str,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InstalledAppsScreen(
    apps: List<InstalledAppSummary>,
    onInspect: (InstalledAppSummary) -> Unit,
    onExportApk: (InstalledAppSummary) -> Unit,
    onClose: () -> Unit,
    lastExportedApkName: String? = null,
    onOpenExtractedFolder: () -> Unit = {}
) {
    val ext = LocalDualDexColors.current
    var query by remember { mutableStateOf("") }
    BackHandler(onBack = onClose)

    val filtered = remember(apps, query) {
        if (query.isBlank()) apps
        else {
            val q = query.lowercase()
            apps.filter { it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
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
            IconButton(onClick = onClose, modifier = Modifier.testTag("installed_apps_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_close))
            }
            Text(
                "Installed APKs (${filtered.size})",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            IconButton(
                onClick = onOpenExtractedFolder,
                modifier = Modifier.testTag("installed_apps_open_folder_button")
            ) {
                Icon(Icons.Filled.FolderOpen, "Open DualDex/apks/", tint = ext.folderColor)
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Filter by app name or package") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        )

        AnimatedVisibility(visible = lastExportedApkName != null) {
            Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                ExtractedApkBanner(
                    fileName = lastExportedApkName.orEmpty(),
                    buttonTestTag = "installed_apps_open_extracted_button",
                    onOpenFolder = onOpenExtractedFolder
                )
            }
        }

        LazyColumn(modifier = Modifier.weight(1f)) {
            items(filtered, key = { it.packageName }) { app ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onInspect(app) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val rowCtx = LocalContext.current
                    var rowIcon by remember(app.apkPath, app.icon) {
                        mutableStateOf(
                            app.icon?.asImageBitmap()
                                ?: ApkIconCache.getCached(app.apkPath, app.apkSize, 0L)
                        )
                    }
                    LaunchedEffect(app.apkPath) {
                        if (rowIcon == null) {
                            rowIcon = ApkIconCache.loadApkIcon(rowCtx, app.apkPath, app.apkSize, 0L)
                        }
                    }
                    if (rowIcon != null) {
                        Image(
                            bitmap = rowIcon!!,
                            contentDescription = app.label,
                            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                        )
                    } else {
                        Icon(Icons.Filled.Android, null, tint = ext.apkColor, modifier = Modifier.size(36.dp))
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(app.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = ext.activePaneBorder, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("v${app.versionName} · ${FileRepository.formatSize(app.apkSize)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { onExportApk(app) }) {
                        Icon(Icons.Filled.Download, "Export APK", tint = ext.apkColor, modifier = Modifier.size(20.dp))
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = ext.borderSubtle)
            }
        }
    }
}

@Composable
private fun StatBadge(label: String, value: String, tint: androidx.compose.ui.graphics.Color) {
    Surface(color = tint.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFont), color = tint)
        }
    }
}

@Composable
private fun BreakdownRow(label: String, count: Int) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("$count", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun ApkToolChip(
    label: String,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    Surface(
        color = tint.copy(alpha = 0.14f),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(0.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = tint,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun ExtractedApkBanner(
    fileName: String,
    buttonTestTag: String,
    onOpenFolder: () -> Unit
) {
    val ext = LocalDualDexColors.current
    Surface(
        color = ext.apkColor.copy(alpha = 0.14f),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = ext.apkColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Extracted to DualDex/apks/",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = ext.apkColor
                )
                Text(
                    text = fileName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(
                onClick = onOpenFolder,
                modifier = Modifier.testTag(buttonTestTag)
            ) {
                Icon(
                    imageVector = Icons.Filled.FolderOpen,
                    contentDescription = null,
                    tint = ext.activePaneBorder,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Open Folder",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = ext.activePaneBorder
                )
            }
        }
    }
}
