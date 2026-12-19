package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ApkToolkit
import com.example.data.ArscCodec
import com.example.data.AxmlCodec
import com.example.ui.components.ApkSaveChangesDialog
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalDualDexColors

@Composable
fun ArscEditorScreen(
    sourcePath: String,
    fileName: String,
    bytes: ByteArray,
    onSaveBytes: (ByteArray, String) -> Unit,
    onSaveToArchive: (archivePath: String, entryPath: String, bytes: ByteArray, signApk: Boolean, closeAfter: Boolean) -> Unit = { _, _, data, _, _ ->
        onSaveBytes(data, fileName)
    },
    onAskAi: (String) -> Unit = {},
    onMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    val ext = LocalDualDexColors.current
    val parsed = remember(bytes) { ArscCodec.parse(bytes) }
    var query by remember { mutableStateOf("") }
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var showSavePrompt by remember { mutableStateOf<Boolean?>(null) } // true=exiting, false=save icon

    val archiveInfo = remember(sourcePath) { ApkToolkit.parseArchiveSourcePath(sourcePath) }
    val isApkArchive = archiveInfo?.first?.endsWith(".apk", ignoreCase = true) == true
    val doc = parsed.getOrNull()
    val editableStrings = remember(doc) {
        mutableStateListOf<String>().apply {
            if (doc != null) addAll(doc.globalPool.strings)
        }
    }
    var modifiedCount by remember { mutableIntStateOf(0) }

    val handleBack: () -> Unit = {
        if (modifiedCount > 0 && doc != null) showSavePrompt = true else onClose()
    }
    BackHandler(onBack = handleBack)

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
            IconButton(onClick = handleBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("ARSC Editor Plus", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Text(
                    text = if (doc != null) "$fileName • ${editableStrings.size} strings • $modifiedCount edit(s)" else fileName,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (modifiedCount > 0) ext.folderColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = {
                val preview = editableStrings.take(80).joinToString("\n")
                onAskAi("ARSC file: $sourcePath ($fileName)\nStrings sample:\n$preview")
            }) {
                Icon(
                    androidx.compose.material.icons.Icons.Filled.AutoAwesome,
                    "Ask AI",
                    tint = ext.activePaneBorder
                )
            }
            if (doc != null) {
                IconButton(
                    onClick = {
                        if (archiveInfo != null) {
                            showSavePrompt = false
                        } else {
                            val rebuilt = ArscCodec.rebuild(doc, editableStrings.toList())
                            val outName = "${fileName.substringBeforeLast('.')}_edited.arsc"
                            onSaveBytes(rebuilt, outName)
                            modifiedCount = 0
                            onMessage("Saved $outName")
                        }
                    }
                ) {
                    Icon(Icons.Filled.Save, "Save ARSC", tint = if (modifiedCount > 0) ext.apkColor else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        HorizontalDivider(color = ext.borderSubtle)

        if (doc == null) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = parsed.exceptionOrNull()?.message ?: "Cannot parse resources.arsc",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        } else {
            Column(modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp)) {
                if (doc.packageNames.isNotEmpty()) {
                    Text(
                        "Packages: ${doc.packageNames.joinToString(", ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.activePaneBorder,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Query ARSC resources (text or #index)...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))

                val indexed = editableStrings.mapIndexed { idx, s -> idx to s }.filter { (idx, s) ->
                    query.isBlank() || s.contains(query, ignoreCase = true) || "#$idx".contains(query)
                }

                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(indexed) { _, (origIdx, value) ->
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { editingIndex = origIdx }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "#0x${origIdx.toString(16)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 10.sp),
                                    color = ext.activePaneBorder,
                                    modifier = Modifier.width(56.dp)
                                )
                                Text(
                                    value.ifEmpty { "(empty)" },
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont),
                                    color = if (value.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(Icons.Filled.Edit, "Edit", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            editingIndex?.let { idx ->
                var draft by remember(idx) { mutableStateOf(editableStrings[idx]) }
                AlertDialog(
                    onDismissRequest = { editingIndex = null },
                    title = { Text("Edit Resource String #0x${idx.toString(16)}") },
                    text = {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            label = { Text("Value") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    confirmButton = {
                        Button(onClick = {
                            if (editableStrings[idx] != draft) {
                                editableStrings[idx] = draft
                                modifiedCount++
                            }
                            editingIndex = null
                        }) { Text("Update") }
                    },
                    dismissButton = {
                        TextButton(onClick = { editingIndex = null }) { Text("Cancel") }
                    }
                )
            }
        }
    }

    showSavePrompt?.let { isExiting ->
        if (doc != null) {
            if (archiveInfo != null) {
                val apkName = java.io.File(archiveInfo.first).name
                ApkSaveChangesDialog(
                    entryName = archiveInfo.second,
                    apkName = apkName,
                    isApk = isApkArchive,
                    isExiting = isExiting,
                    onDismiss = { showSavePrompt = null },
                    onSaveOnly = {
                        showSavePrompt = null
                        val rebuilt = ArscCodec.rebuild(doc, editableStrings.toList())
                        modifiedCount = 0
                        onSaveToArchive(archiveInfo.first, archiveInfo.second, rebuilt, false, isExiting)
                    },
                    onSaveAndSign = {
                        showSavePrompt = null
                        val rebuilt = ArscCodec.rebuild(doc, editableStrings.toList())
                        modifiedCount = 0
                        onSaveToArchive(archiveInfo.first, archiveInfo.second, rebuilt, true, isExiting)
                    },
                    onDiscard = {
                        showSavePrompt = null
                        onClose()
                    }
                )
            } else {
                AlertDialog(
                    onDismissRequest = { showSavePrompt = null },
                    title = { Text("Unsaved ARSC Changes") },
                    text = { Text("Save $modifiedCount change(s) to $fileName before closing?") },
                    confirmButton = {
                        Button(onClick = {
                            showSavePrompt = null
                            val rebuilt = ArscCodec.rebuild(doc, editableStrings.toList())
                            val outName = "${fileName.substringBeforeLast('.')}_edited.arsc"
                            modifiedCount = 0
                            onSaveBytes(rebuilt, outName)
                            onClose()
                        }) { Text("Save & Close") }
                    },
                    dismissButton = {
                        Row {
                            TextButton(onClick = {
                                showSavePrompt = null
                                onClose()
                            }) { Text("Discard", color = MaterialTheme.colorScheme.error) }
                            TextButton(onClick = { showSavePrompt = null }) { Text("Cancel") }
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun AxmlEditorScreen(
    sourcePath: String,
    fileName: String,
    bytes: ByteArray,
    onSaveBytes: (ByteArray, String) -> Unit,
    onSaveToArchive: (archivePath: String, entryPath: String, bytes: ByteArray, signApk: Boolean, closeAfter: Boolean) -> Unit = { _, _, data, _, _ ->
        onSaveBytes(data, fileName)
    },
    onAskAi: (String) -> Unit = {},
    onMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    val ext = LocalDualDexColors.current
    var workingBytes by remember(bytes) { mutableStateOf(bytes) }
    val parsed = remember(workingBytes) { AxmlCodec.parse(workingBytes) }
    val isPlainXml = remember(bytes, parsed) {
        parsed.isFailure && runCatching {
            val txt = String(bytes, Charsets.UTF_8).trimStart('\uFEFF', ' ', '\t', '\r', '\n')
            txt.startsWith("<")
        }.getOrDefault(false)
    }

    var tab by remember { mutableIntStateOf(0) }
    var editingPoolIndex by remember { mutableStateOf<Int?>(null) }
    var editingAttr by remember { mutableStateOf<AxmlCodec.AxmlAttrEntry?>(null) }
    var showSavePrompt by remember { mutableStateOf<Boolean?>(null) }

    val archiveInfo = remember(sourcePath) { ApkToolkit.parseArchiveSourcePath(sourcePath) }
    val isApkArchive = remember(archiveInfo) {
        val arch = archiveInfo?.first?.lowercase().orEmpty()
        arch.endsWith(".apk") || arch.endsWith(".apks") || arch.endsWith(".xapk") || arch.endsWith(".apkm")
    }
    val doc = parsed.getOrNull()
    val editableStrings = remember(doc) {
        mutableStateListOf<String>().apply { if (doc != null) addAll(doc.stringPool.strings) }
    }
    val attributes = remember(workingBytes, doc) {
        if (doc != null) AxmlCodec.parseAttributes(workingBytes) else emptyList()
    }
    val baselineXml = remember(bytes) {
        if (doc != null) doc.decodedXml
        else if (isPlainXml) String(bytes, Charsets.UTF_8)
        else ""
    }
    var xmlDraft by remember(bytes) { mutableStateOf(baselineXml) }
    var appliedXmlBaseline by remember(workingBytes) {
        mutableStateOf(
            doc?.decodedXml ?: if (isPlainXml) String(workingBytes, Charsets.UTF_8) else ""
        )
    }
    var attrOrPoolEdits by remember(bytes) { mutableIntStateOf(0) }
    val hasXmlTextEdits = xmlDraft != appliedXmlBaseline
    val canEditDocument = doc != null || isPlainXml
    val totalEdits = attrOrPoolEdits + if (hasXmlTextEdits) 1 else 0

    fun compileUpdatedAxml(): ByteArray? {
        if (isPlainXml) {
            return xmlDraft.toByteArray(Charsets.UTF_8)
        }
        val curDoc = doc ?: return null
        return if (hasXmlTextEdits) {
            AxmlCodec.applyXmlEdits(workingBytes, xmlDraft)
                .onSuccess { updated ->
                    workingBytes = updated
                    appliedXmlBaseline = AxmlCodec.parse(updated).getOrNull()?.decodedXml ?: xmlDraft
                }
                .onFailure { onMessage("XML compile failed: ${it.message}") }
                .getOrNull()
        } else {
            workingBytes
        }
    }

    val handleBack: () -> Unit = {
        if (totalEdits > 0 && canEditDocument) showSavePrompt = true else onClose()
    }
    BackHandler(onBack = handleBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = handleBack, modifier = Modifier.testTag("axml_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isPlainXml) "XML Editor" else "AXML Editor",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    "$fileName • $totalEdits change(s)",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (totalEdits > 0) ext.folderColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = {
                onAskAi("Binary AXML: $sourcePath ($fileName)\nDecoded XML:\n${xmlDraft.take(10_000)}")
            }) {
                Icon(
                    Icons.Filled.AutoAwesome,
                    "Ask AI",
                    tint = ext.activePaneBorder
                )
            }
            if (canEditDocument) {
                IconButton(
                    onClick = {
                        if (archiveInfo != null) {
                            showSavePrompt = false
                        } else {
                            val outBytes = compileUpdatedAxml() ?: return@IconButton
                            val outName = "${fileName.substringBeforeLast('.')}_edited.xml"
                            attrOrPoolEdits = 0
                            onSaveBytes(outBytes, outName)
                            onMessage("Saved XML: $outName")
                        }
                    },
                    modifier = Modifier.testTag("axml_save_button")
                ) {
                    Icon(
                        Icons.Filled.Save,
                        "Save AXML",
                        tint = if (totalEdits > 0) ext.apkColor else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (!isPlainXml) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("XML Editor") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Attributes (${attributes.size})") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Strings (${editableStrings.size})") })
            }
        }
        HorizontalDivider(color = ext.borderSubtle)

        if (!canEditDocument) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    parsed.exceptionOrNull()?.message ?: "Not a valid AXML/XML file",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        } else if (tab == 0 || isPlainXml) {
            Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Surface(
                    color = ext.activePaneHeader,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (isPlainXml) "Editable XML" else "Editable Decoded AXML — edit attribute values & tap Save",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (hasXmlTextEdits) {
                            TextButton(
                                onClick = { xmlDraft = appliedXmlBaseline },
                                modifier = Modifier.padding(start = 4.dp)
                            ) {
                                Text("Reset", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                        .padding(12.dp)
                ) {
                    BasicTextField(
                        value = xmlDraft,
                        onValueChange = { xmlDraft = it },
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = JetBrainsMonoFont,
                            fontSize = 11.5.sp,
                            lineHeight = 18.sp,
                            color = ext.codeColor
                        ),
                        cursorBrush = SolidColor(ext.activePaneBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("axml_xml_textfield")
                    )
                }
            }
        } else if (tab == 1) {
            var attrQuery by remember { mutableStateOf("") }
            val filteredAttrs = remember(attributes, attrQuery) {
                if (attrQuery.isBlank()) attributes
                else attributes.filter {
                    it.elementName.contains(attrQuery, ignoreCase = true) ||
                        it.attrName.contains(attrQuery, ignoreCase = true) ||
                        it.displayValue.contains(attrQuery, ignoreCase = true)
                }
            }
            Column(modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp)) {
                OutlinedTextField(
                    value = attrQuery,
                    onValueChange = { attrQuery = it },
                    label = { Text("Filter attributes (e.g. minSdk, debuggable, package)...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(filteredAttrs) { _, item ->
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { editingAttr = item }
                                .testTag("axml_attr_${item.elementName}_${item.attrName}")
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "<${item.elementName}>  ${item.attrName}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFont,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = ext.activePaneBorder,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.displayValue.ifEmpty { "(empty)" },
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(Icons.Filled.Edit, "Edit attribute", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            editingAttr?.let { attr ->
                var draft by remember(attr) { mutableStateOf(attr.displayValue) }
                val isBool = attr.dataType == 0x12 || attr.displayValue == "true" || attr.displayValue == "false"
                AlertDialog(
                    onDismissRequest = { editingAttr = null },
                    title = { Text("Edit ${attr.attrName}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "<${attr.elementName}> (#${attr.elementIndex})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (isBool) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = draft.equals("true", ignoreCase = true),
                                        onClick = { draft = "true" },
                                        label = { Text("true") }
                                    )
                                    FilterChip(
                                        selected = draft.equals("false", ignoreCase = true),
                                        onClick = { draft = "false" },
                                        label = { Text("false") }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = draft,
                                onValueChange = { draft = it },
                                label = { Text("Value") },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    },
                    confirmButton = {
                        Button(onClick = {
                            if (draft != attr.displayValue) {
                                val baseBytes = if (hasXmlTextEdits) {
                                    compileUpdatedAxml() ?: workingBytes
                                } else workingBytes
                                AxmlCodec.patchAttributeValue(baseBytes, attr.elementIndex, attr.attrName, draft)
                                    .onSuccess { patched ->
                                        workingBytes = patched
                                        val refreshedXml = AxmlCodec.parse(patched).getOrNull()?.decodedXml ?: xmlDraft
                                        appliedXmlBaseline = refreshedXml
                                        xmlDraft = refreshedXml
                                        attrOrPoolEdits++
                                    }
                                    .onFailure { onMessage("Patch failed: ${it.message}") }
                            }
                            editingAttr = null
                        }) { Text("Apply") }
                    },
                    dismissButton = {
                        TextButton(onClick = { editingAttr = null }) { Text("Cancel") }
                    }
                )
            }
        } else {
            var q by remember { mutableStateOf("") }
            val filtered = editableStrings.mapIndexed { idx, s -> idx to s }.filter { (_, s) ->
                q.isBlank() || s.contains(q, ignoreCase = true)
            }
            Column(modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp)) {
                OutlinedTextField(
                    value = q,
                    onValueChange = { q = it },
                    label = { Text("Filter AXML string pool...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(filtered) { _, (origIdx, value) ->
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth().clickable { editingPoolIndex = origIdx }
                        ) {
                            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("#$origIdx", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont), color = ext.activePaneBorder, modifier = Modifier.width(44.dp))
                                Text(value, style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont), modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Icon(Icons.Filled.Edit, "Edit", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            editingPoolIndex?.let { idx ->
                var draft by remember(idx) { mutableStateOf(editableStrings[idx]) }
                AlertDialog(
                    onDismissRequest = { editingPoolIndex = null },
                    title = { Text("Edit AXML String #$idx") },
                    text = {
                        OutlinedTextField(value = draft, onValueChange = { draft = it }, modifier = Modifier.fillMaxWidth())
                    },
                    confirmButton = {
                        Button(onClick = {
                            if (editableStrings[idx] != draft && doc != null) {
                                val nextStrings = editableStrings.toMutableList().apply { set(idx, draft) }
                                val (rebuiltBytes, newXml) = AxmlCodec.rebuild(doc, nextStrings)
                                workingBytes = rebuiltBytes
                                appliedXmlBaseline = newXml
                                xmlDraft = newXml
                                attrOrPoolEdits++
                            }
                            editingPoolIndex = null
                        }) { Text("Update") }
                    },
                    dismissButton = {
                        TextButton(onClick = { editingPoolIndex = null }) { Text("Cancel") }
                    }
                )
            }
        }
    }

    showSavePrompt?.let { isExiting ->
        if (canEditDocument) {
            if (archiveInfo != null) {
                val apkName = java.io.File(archiveInfo.first).name
                ApkSaveChangesDialog(
                    entryName = archiveInfo.second,
                    apkName = apkName,
                    isApk = isApkArchive,
                    isExiting = isExiting,
                    onDismiss = { showSavePrompt = null },
                    onSaveOnly = {
                        showSavePrompt = null
                        val outBytes = compileUpdatedAxml() ?: return@ApkSaveChangesDialog
                        attrOrPoolEdits = 0
                        onSaveToArchive(archiveInfo.first, archiveInfo.second, outBytes, false, isExiting)
                    },
                    onSaveAndSign = {
                        showSavePrompt = null
                        val outBytes = compileUpdatedAxml() ?: return@ApkSaveChangesDialog
                        attrOrPoolEdits = 0
                        onSaveToArchive(archiveInfo.first, archiveInfo.second, outBytes, true, isExiting)
                    },
                    onDiscard = {
                        showSavePrompt = null
                        onClose()
                    }
                )
            } else {
                AlertDialog(
                    onDismissRequest = { showSavePrompt = null },
                    title = { Text("Unsaved AXML Changes") },
                    text = { Text("Save $totalEdits change(s) to $fileName before closing?") },
                    confirmButton = {
                        Button(onClick = {
                            showSavePrompt = null
                            val outBytes = compileUpdatedAxml() ?: return@Button
                            val outName = "${fileName.substringBeforeLast('.')}_edited.xml"
                            attrOrPoolEdits = 0
                            onSaveBytes(outBytes, outName)
                            onClose()
                        }) { Text("Save & Close") }
                    },
                    dismissButton = {
                        Row {
                            TextButton(onClick = {
                                showSavePrompt = null
                                onClose()
                            }) { Text("Discard", color = MaterialTheme.colorScheme.error) }
                            TextButton(onClick = { showSavePrompt = null }) { Text("Cancel") }
                        }
                    }
                )
            }
        }
    }
}
