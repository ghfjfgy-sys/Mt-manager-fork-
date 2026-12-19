package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SubdirectoryArrowLeft
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.DexClassInfo
import com.example.data.DexStringEntry
import com.example.data.DexToolkit
import com.example.model.DexSliceData
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalDualDexColors
import com.example.ui.theme.LocalThemeStyle
import com.example.ui.theme.ThemeStyle

private data class DexTaggedClass(
    val dexName: String,
    val info: DexClassInfo
)

private data class DexTaggedString(
    val dexName: String,
    val entry: DexStringEntry
)

/**
 * MT Manager-inspired Dex Editor Plus:
 * - Supports opening single `classes.dex` or merged Multi-DEX (`classes.dex` .. `classesN.dex`)
 * - Hierarchical Package Tree browser (`com` → `example` → Class → Fields & Methods)
 * - Tapping any method opens its Smali bytecode summary inside Smali Studio (with Java & CFG Flow Chart)
 * - Includes Strings/Decryption, Header Repair, and Anti-Confusion tabs
 */
@Composable
fun DexToolsScreen(
    sourcePath: String,
    fileName: String,
    bytes: ByteArray,
    multiDexEntries: List<DexSliceData> = emptyList(),
    availableApkDexNames: List<String> = emptyList(),
    onPickApkDex: (() -> Unit)? = null,
    onOpenSmaliMethod: (title: String, smaliCode: String) -> Unit,
    onSaveRepairedDex: (ByteArray, String) -> Unit,
    onSaveMappingTxt: (String, String) -> Unit,
    onAskAi: (String) -> Unit = {},
    onMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    val ext = LocalDualDexColors.current
    val style = LocalThemeStyle.current
    val clipboard = LocalClipboardManager.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var currentPkg by remember { mutableStateOf("") }
    var selectedClass by remember { mutableStateOf<DexTaggedClass?>(null) }

    val effectiveSlices = remember(fileName, bytes, multiDexEntries) {
        if (multiDexEntries.isNotEmpty()) multiDexEntries
        else listOf(DexSliceData(fileName, bytes))
    }
    // null means "All loaded DEX slices" (when >1 loaded)
    var activeDexFilter by remember(effectiveSlices) {
        mutableStateOf<String?>(if (effectiveSlices.size > 1) null else effectiveSlices.first().name)
    }
    val focusedSlice = remember(effectiveSlices, activeDexFilter) {
        effectiveSlices.firstOrNull { it.name == activeDexFilter } ?: effectiveSlices.first()
    }

    val perSliceLimit = remember(effectiveSlices.size) {
        when {
            effectiveSlices.size <= 1 -> 3500
            effectiveSlices.size <= 4 -> 1800
            else -> 1200
        }
    }
    val allTaggedClasses = remember(effectiveSlices, perSliceLimit) {
        effectiveSlices.flatMap { slice ->
            DexToolkit.parseClassTree(slice.bytes, limit = perSliceLimit).map { DexTaggedClass(slice.name, it) }
        }
    }
    val filteredClasses = remember(allTaggedClasses, activeDexFilter) {
        if (activeDexFilter == null) allTaggedClasses
        else allTaggedClasses.filter { it.dexName == activeDexFilter }
    }

    val perSliceStringLimit = remember(effectiveSlices.size) {
        if (effectiveSlices.size <= 1) 1500 else maxOf(350, 1800 / effectiveSlices.size)
    }
    val allTaggedStrings = remember(effectiveSlices, perSliceStringLimit) {
        effectiveSlices.flatMap { slice ->
            DexToolkit.extractStrings(slice.bytes, limit = perSliceStringLimit).map { DexTaggedString(slice.name, it) }
        }
    }
    val filteredStrings = remember(allTaggedStrings, activeDexFilter) {
        if (activeDexFilter == null) allTaggedStrings
        else allTaggedStrings.filter { it.dexName == activeDexFilter }
    }

    val diagnostic = remember(focusedSlice) { DexToolkit.inspect(focusedSlice.bytes, focusedSlice.name) }
    val antiConf = remember(focusedSlice) { DexToolkit.analyzeAntiConfusion(focusedSlice.bytes) }

    BackHandler {
        when {
            selectedTab == 0 && selectedClass != null -> selectedClass = null
            selectedTab == 0 && currentPkg.isNotEmpty() -> {
                currentPkg = if (currentPkg.contains('/')) currentPkg.substringBeforeLast('/') else ""
            }
            else -> onClose()
        }
    }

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
            IconButton(
                onClick = {
                    when {
                        selectedTab == 0 && selectedClass != null -> selectedClass = null
                        selectedTab == 0 && currentPkg.isNotEmpty() -> {
                            currentPkg = if (currentPkg.contains('/')) currentPkg.substringBeforeLast('/') else ""
                        }
                        else -> onClose()
                    }
                },
                modifier = Modifier.testTag("dex_tools_back")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (selectedClass != null) selectedClass!!.info.simpleName else "Dex Editor Plus",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = if (effectiveSlices.size > 1 && activeDexFilter == null) {
                    "${effectiveSlices.size} DEX merged • ${filteredClasses.size} classes"
                } else {
                    "${focusedSlice.name} • ${filteredClasses.size} classes • v${diagnostic.version}"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onPickApkDex != null && availableApkDexNames.size > 1) {
                Surface(
                    color = ext.activePaneBorder.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(
                        when (style) {
                            ThemeStyle.SAMSUNG_ONEUI9 -> 14.dp
                            ThemeStyle.IPHONE_GLASS -> 12.dp
                            ThemeStyle.MT_MANAGER -> 4.dp
                            ThemeStyle.DUALDEX -> 6.dp
                        }
                    ),
                    border = BorderStroke(0.8.dp, ext.activePaneBorder.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .padding(end = 2.dp)
                        .clickable { onPickApkDex() }
                        .testTag("dex_switch_picker_button")
                ) {
                    Text(
                        text = if (effectiveSlices.size > 1) "DEX (${effectiveSlices.size}/${availableApkDexNames.size})" else "DEX ▾",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                        color = ext.activePaneBorder,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            }
            IconButton(
                onClick = {
                    val summary = buildString {
                        appendLine("DEX file: $sourcePath (${focusedSlice.name}, ${effectiveSlices.size} loaded)")
                        appendLine("Version: ${diagnostic.version} | Healthy: ${diagnostic.isHealthy} | Visible classes: ${filteredClasses.size}")
                        selectedClass?.info?.let { cls ->
                            appendLine("Inspecting class (${selectedClass?.dexName}): ${cls.descriptor}")
                            appendLine("Fields (${cls.fields.size}): ${cls.fields.take(15).joinToString { it.name }}")
                            appendLine("Methods (${cls.methods.size}): ${cls.methods.take(20).joinToString { it.name }}")
                        } ?: appendLine("Top classes: ${filteredClasses.take(25).joinToString { it.info.descriptor }}")
                    }
                    onAskAi(summary)
                },
                modifier = Modifier.testTag("dex_ask_ai_button")
            ) {
                Icon(Icons.Filled.AutoAwesome, "Ask AI", tint = ext.activePaneBorder, modifier = Modifier.size(19.dp))
            }
            Surface(
                color = (if (diagnostic.isHealthy) ext.apkColor else MaterialTheme.colorScheme.error).copy(alpha = 0.16f),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .padding(end = 8.dp)
                    .clickable { selectedTab = 2 }
            ) {
                Text(
                    text = if (diagnostic.isHealthy) "OK" else "FIX",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                    color = if (diagnostic.isHealthy) ext.apkColor else MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        // Multi-DEX Slice Selector Strip (works across all 4 themes!)
        if (effectiveSlices.size > 1 || availableApkDexNames.size > 1) {
            val pillRadius = when (style) {
                ThemeStyle.SAMSUNG_ONEUI9 -> 16.dp
                ThemeStyle.IPHONE_GLASS -> 12.dp
                ThemeStyle.DUALDEX -> 8.dp
                ThemeStyle.MT_MANAGER -> 4.dp
            }
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (effectiveSlices.size > 1) {
                    item(key = "__all__") {
                        val isAll = activeDexFilter == null
                        Surface(
                            color = if (isAll) ext.activePaneBorder.copy(alpha = 0.18f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(pillRadius),
                            border = if (isAll) BorderStroke(1.dp, ext.activePaneBorder) else null,
                            modifier = Modifier.clickable {
                                activeDexFilter = null
                                selectedClass = null
                            }
                        ) {
                            Text(
                                text = "All (${effectiveSlices.size})",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (isAll) ext.activePaneBorder else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
                items(effectiveSlices, key = { it.name }) { slice ->
                    val isSelected = activeDexFilter == slice.name
                    Surface(
                        color = if (isSelected) ext.apkColor.copy(alpha = 0.18f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(pillRadius),
                        border = if (isSelected) BorderStroke(1.dp, ext.apkColor) else null,
                        modifier = Modifier.clickable {
                            activeDexFilter = slice.name
                            selectedClass = null
                        }
                    ) {
                        Text(
                            text = slice.name,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFont,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isSelected) ext.apkColor else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                if (onPickApkDex != null && availableApkDexNames.size > 1) {
                    item(key = "__pick__") {
                        Surface(
                            color = ext.folderColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(pillRadius),
                            border = BorderStroke(0.8.dp, ext.folderColor.copy(alpha = 0.5f)),
                            modifier = Modifier.clickable { onPickApkDex() }
                        ) {
                            Text(
                                text = "+ Pick DEX (${availableApkDexNames.size})",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = ext.folderColor,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = ext.borderSubtle)
        }

        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Classes", maxLines = 1) })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Strings", maxLines = 1) })
            Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Repair", maxLines = 1) })
            Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Anti-Conf", maxLines = 1) })
        }

        HorizontalDivider(color = ext.borderSubtle)

        when (selectedTab) {
            0 -> {
                val cls = selectedClass
                if (cls != null) {
                    DexClassDetailView(
                        cls = cls.info,
                        dexSourceName = if (effectiveSlices.size > 1) cls.dexName else null,
                        onBack = { selectedClass = null },
                        onOpenMethod = { method ->
                            onOpenSmaliMethod("${cls.info.simpleName}.${method.name}()", method.smaliCode)
                        },
                        onCopyName = {
                            clipboard.setText(AnnotatedString(cls.info.fullName))
                            onMessage("Copied ${cls.info.fullName}")
                        }
                    )
                } else {
                    DexPackageTreeView(
                        classes = filteredClasses,
                        showDexBadge = effectiveSlices.size > 1 && activeDexFilter == null,
                        currentPkg = currentPkg,
                        onNavigatePkg = { currentPkg = it },
                        onOpenClass = { selectedClass = it }
                    )
                }
            }

            1 -> {
                var query by remember { mutableStateOf("") }
                var encodedOnly by remember { mutableStateOf(false) }
                var xorKey by remember { mutableStateOf("") }
                var selectedString by remember { mutableStateOf<DexTaggedString?>(null) }

                val filtered = remember(filteredStrings, query, encodedOnly) {
                    filteredStrings.filter { s ->
                        (!encodedOnly || s.entry.looksEncoded) &&
                            (query.isBlank() || s.entry.value.contains(query, ignoreCase = true))
                    }
                }

                Column(modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Search ${filteredStrings.size} DEX strings...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = encodedOnly,
                            onClick = { encodedOnly = !encodedOnly },
                            label = { Text("Likely Encoded") }
                        )
                        OutlinedTextField(
                            value = xorKey,
                            onValueChange = { xorKey = it },
                            label = { Text("XOR key") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))

                    selectedString?.let { sel ->
                        val candidates = remember(sel.entry.value, xorKey) {
                            DexToolkit.decodeAllCandidates(sel.entry.value, xorKey)
                        }
                        Surface(
                            color = ext.activePaneHeader,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "Decrypt / Decode #${sel.entry.index} (${sel.dexName})",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ext.activePaneBorder,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { selectedString = null }) {
                                        Text("✕", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Text(
                                    sel.entry.value,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                candidates.forEach { (algo, decoded) ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                clipboard.setText(AnnotatedString(decoded))
                                                onMessage("Copied $algo result")
                                            }
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "$algo: ",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = ext.apkColor
                                        )
                                        Text(
                                            decoded,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(Icons.Filled.ContentCopy, "Copy", modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }

                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(filtered) { item ->
                            val isSel = selectedString?.dexName == item.dexName && selectedString?.entry?.index == item.entry.index
                            Surface(
                                color = if (isSel) ext.activePaneBorder.copy(alpha = 0.16f)
                                else MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedString = item }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.width(56.dp)) {
                                        Text(
                                            "#${item.entry.index}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 10.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (effectiveSlices.size > 1) {
                                            Text(
                                                item.dexName.removeSuffix(".dex"),
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                                color = ext.activePaneBorder,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    Text(
                                        item.entry.value,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (item.entry.looksEncoded) {
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("ENC", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold), color = ext.folderColor)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Surface(
                            color = if (diagnostic.isHealthy) ext.apkColor.copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (diagnostic.isHealthy) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                                    contentDescription = null,
                                    tint = if (diagnostic.isHealthy) ext.apkColor else MaterialTheme.colorScheme.error
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (diagnostic.isHealthy) "DEX Header Healthy" else "${diagnostic.issues.size} Header Issue(s) Found",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (diagnostic.isHealthy) ext.apkColor else MaterialTheme.colorScheme.error
                                    )
                                    Text(
                                        text = "Magic: ${diagnostic.magicString} • Size: ${diagnostic.actualSize} B • Ver: ${diagnostic.version}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    item {
                        DexStatCard("String IDs", diagnostic.stringIdsSize.toString(), "Type IDs", diagnostic.typeIdsSize.toString())
                        Spacer(modifier = Modifier.height(8.dp))
                        DexStatCard("Method IDs", diagnostic.methodIdsSize.toString(), "Class Defs", diagnostic.classDefsSize.toString())
                    }

                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Integrity Fields", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Adler32: stored=0x${diagnostic.checksumStored.toString(16).uppercase()} | calc=0x${diagnostic.checksumComputed.toString(16).uppercase()}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont)
                                )
                                Text(
                                    "SHA-1 calc: ${diagnostic.sha1ComputedHex.take(24)}...",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont)
                                )
                                Text(
                                    "file_size header: ${diagnostic.headerFileSize} / actual: ${diagnostic.actualSize}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont)
                                )
                            }
                        }
                    }

                    if (diagnostic.issues.isNotEmpty()) {
                        items(diagnostic.issues) { issue ->
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "• $issue",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }

                    item {
                        Button(
                            onClick = {
                                val (fixed, fixes) = DexToolkit.repairBytes(focusedSlice.bytes, focusedSlice.name)
                                val outName = "${focusedSlice.name.substringBeforeLast('.')}_repaired.dex"
                                onSaveRepairedDex(fixed, outName)
                                onMessage(
                                    if (fixes.isEmpty()) "Saved verified copy: $outName"
                                    else "Repaired (${fixes.size} fix): $outName"
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dex_repair_button")
                        ) {
                            Icon(Icons.Filled.Build, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Repair & Save Copy (${focusedSlice.name})")
                        }
                    }
                }
            }

            3 -> {
                Column(modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Readability Score (${focusedSlice.name}): ${antiConf.readabilityPercent}%",
                                style = MaterialTheme.typography.titleSmall,
                                color = ext.activePaneBorder
                            )
                            LinearProgressIndicator(
                                progress = { antiConf.readabilityPercent / 100f },
                                modifier = Modifier.fillMaxWidth().height(6.dp)
                            )
                            Text(
                                "Total Types: ${antiConf.totalTypes} • Obfuscated Symbols: ${antiConf.obfuscatedCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = {
                                    val name = "${focusedSlice.name.substringBeforeLast('.')}_mapping.txt"
                                    onSaveMappingTxt(antiConf.mappingTxt, name)
                                    onMessage("Exported $name")
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.Save, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Export De-Obfuscation mapping.txt")
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(antiConf.mappings) { m ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        "${m.original}  →  ${m.suggested}",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = JetBrainsMonoFont,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = ext.codeColor
                                    )
                                    Text(
                                        m.reason,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DexPackageTreeView(
    classes: List<DexTaggedClass>,
    showDexBadge: Boolean,
    currentPkg: String,
    onNavigatePkg: (String) -> Unit,
    onOpenClass: (DexTaggedClass) -> Unit
) {
    val ext = LocalDualDexColors.current
    var query by remember { mutableStateOf("") }

    val searchMatches = remember(classes, query) {
        if (query.isBlank()) emptyList()
        else {
            val q = query.lowercase()
            classes.filter { tagged ->
                val cls = tagged.info
                cls.fullName.lowercase().contains(q) ||
                    cls.methods.any { it.name.lowercase().contains(q) } ||
                    cls.fields.any { it.name.lowercase().contains(q) }
            }.take(350)
        }
    }

    val childPackages = remember(classes, currentPkg) {
        val prefix = if (currentPkg.isEmpty()) "" else "$currentPkg/"
        val counts = linkedMapOf<String, Int>()
        classes.forEach { tagged ->
            val cls = tagged.info
            if (prefix.isEmpty()) {
                if (cls.packagePath.isNotEmpty()) {
                    val seg = cls.packagePath.substringBefore('/')
                    counts[seg] = (counts[seg] ?: 0) + 1
                }
            } else if (cls.packagePath.startsWith(prefix)) {
                val rest = cls.packagePath.removePrefix(prefix)
                val seg = rest.substringBefore('/')
                if (seg.isNotEmpty()) {
                    counts[seg] = (counts[seg] ?: 0) + 1
                }
            }
        }
        counts.entries.sortedBy { it.key.lowercase() }
    }

    val directClasses = remember(classes, currentPkg) {
        classes.filter { it.info.packagePath == currentPkg }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Breadcrumb bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ext.activePaneHeader)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Folder, null, tint = ext.folderColor, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (currentPkg.isEmpty()) "/ (root package)" else "/${currentPkg.replace('/', '.')}",
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFont, fontWeight = FontWeight.SemiBold),
                color = ext.activePaneBorder,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (currentPkg.isNotEmpty()) {
                Text(
                    text = "Root",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clickable { onNavigatePkg("") }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            leadingIcon = { Icon(Icons.Filled.Search, null, modifier = Modifier.size(18.dp)) },
            placeholder = { Text("Search classes, methods, fields across loaded DEX...") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .testTag("dex_class_search")
        )

        HorizontalDivider(thickness = 0.5.dp, color = ext.borderSubtle)

        if (classes.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    "No class definitions found in selected DEX. Use Repair tab to inspect header integrity.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Column
        }

        LazyColumn(modifier = Modifier.weight(1f)) {
            if (query.isNotBlank()) {
                items(searchMatches, key = { "${it.dexName}:${it.info.descriptor}" }) { tagged ->
                    DexClassRow(
                        cls = tagged.info,
                        dexNameBadge = if (showDexBadge) tagged.dexName else null,
                        showFullName = true,
                        onClick = { onOpenClass(tagged) }
                    )
                }
                if (searchMatches.isEmpty()) {
                    item {
                        Text(
                            "No matching classes or members for '$query'",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                if (currentPkg.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clickable {
                                    onNavigatePkg(if (currentPkg.contains('/')) currentPkg.substringBeforeLast('/') else "")
                                }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.SubdirectoryArrowLeft, "Parent package", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("..", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold))
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = ext.borderSubtle.copy(alpha = 0.5f))
                    }
                }

                items(childPackages, key = { "pkg_${it.key}" }) { (pkgSeg, count) ->
                    val target = if (currentPkg.isEmpty()) pkgSeg else "$currentPkg/$pkgSeg"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clickable { onNavigatePkg(target) }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(ext.folderColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Folder, null, tint = ext.folderColor, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(pkgSeg, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
                            Text("$count classes", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("›", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = ext.borderSubtle.copy(alpha = 0.5f))
                }

                items(directClasses, key = { "${it.dexName}:${it.info.descriptor}" }) { tagged ->
                    DexClassRow(
                        cls = tagged.info,
                        dexNameBadge = if (showDexBadge) tagged.dexName else null,
                        showFullName = false,
                        onClick = { onOpenClass(tagged) }
                    )
                }
            }
        }
    }
}

@Composable
private fun DexClassRow(
    cls: DexClassInfo,
    dexNameBadge: String?,
    showFullName: Boolean,
    onClick: () -> Unit
) {
    val ext = LocalDualDexColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(ext.apkColor.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "C",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont),
                color = ext.apkColor
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (showFullName) cls.fullName else cls.simpleName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFont, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!dexNameBadge.isNullOrEmpty()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        color = ext.activePaneBorder.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = dexNameBadge.removeSuffix(".dex"),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontFamily = JetBrainsMonoFont),
                            color = ext.activePaneBorder,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Text(
                text = "${cls.fields.size} fields • ${cls.methods.size} methods" +
                    (if (cls.accessText.isNotEmpty()) " • ${cls.accessText}" else ""),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
    HorizontalDivider(thickness = 0.5.dp, color = ext.borderSubtle.copy(alpha = 0.5f))
}

@Composable
private fun DexClassDetailView(
    cls: DexClassInfo,
    dexSourceName: String? = null,
    onBack: () -> Unit,
    onOpenMethod: (com.example.data.DexMethodInfo) -> Unit,
    onCopyName: () -> Unit
) {
    val ext = LocalDualDexColors.current
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            cls.fullName,
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFont),
                            color = ext.activePaneBorder,
                            modifier = Modifier.weight(1f)
                        )
                        if (dexSourceName != null) {
                            Surface(
                                color = ext.apkColor.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(4.dp),
                                modifier = Modifier.padding(end = 6.dp)
                            ) {
                                Text(
                                    dexSourceName,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontFamily = JetBrainsMonoFont),
                                    color = ext.apkColor,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        IconButton(onClick = onCopyName) {
                            Icon(Icons.Filled.ContentCopy, "Copy class name", modifier = Modifier.size(16.dp))
                        }
                    }
                    if (!cls.superClassDescriptor.isNullOrBlank()) {
                        Text(
                            "extends ${DexToolkit.formatDescriptorShort(cls.superClassDescriptor)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!cls.sourceFile.isNullOrBlank()) {
                        Text(
                            "Source: ${cls.sourceFile}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        "Tap any method below to open its Smali bytecode summary & flow chart.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.apkColor
                    )
                }
            }
        }

        if (cls.fields.isNotEmpty()) {
            item {
                Text(
                    "FIELDS (${cls.fields.size})",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp),
                    color = ext.folderColor,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            items(cls.fields) { field ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(ext.folderColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("F", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = ext.folderColor)
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${field.name}: ${field.readableType}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                (if (field.isStatic) "static " else "") + field.accessText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(
                "METHODS (${cls.methods.size})",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp),
                color = ext.codeColor,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        items(cls.methods) { method ->
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenMethod(method) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(ext.codeColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("M", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = ext.codeColor)
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            method.readableSignature,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont, fontWeight = FontWeight.Medium),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${method.accessText.ifEmpty { if (method.isDirect) "direct" else "virtual" }} • regs=${method.registersSize} • ${method.insnsSize} ops",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Filled.Code, "Open Smali", tint = ext.activePaneBorder, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun DexStatCard(l1: String, v1: String, l2: String, v2: String) {
    val ext = LocalDualDexColors.current
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f)) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(l1, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(v1, style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFont), color = ext.activePaneBorder)
            }
        }
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f)) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(l2, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(v2, style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFont), color = ext.apkColor)
            }
        }
    }
}
