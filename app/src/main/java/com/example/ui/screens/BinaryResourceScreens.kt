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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import com.example.data.ArscCodec
import com.example.data.AxmlCodec
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalDualDexColors

@Composable
fun ArscEditorScreen(
    sourcePath: String,
    fileName: String,
    bytes: ByteArray,
    onSaveBytes: (ByteArray, String) -> Unit,
    onAskAi: (String) -> Unit = {},
    onMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    val ext = LocalDualDexColors.current
    val parsed = remember(bytes) { ArscCodec.parse(bytes) }
    var query by remember { mutableStateOf("") }
    var editingIndex by remember { mutableStateOf<Int?>(null) }

    BackHandler(onBack = onClose)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        val doc = parsed.getOrNull()
        val editableStrings = remember(doc) {
            mutableStateListOf<String>().apply {
                if (doc != null) addAll(doc.globalPool.strings)
            }
        }
        var modifiedCount by remember { mutableIntStateOf(0) }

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
            Column(modifier = Modifier.weight(1f)) {
                Text("ARSC Editor Plus", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Text(
                    text = if (doc != null) "$fileName • ${editableStrings.size} strings (${if (doc.globalPool.isUtf8) "UTF-8" else "UTF-16"})" else fileName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        val rebuilt = ArscCodec.rebuild(doc, editableStrings.toList())
                        val outName = "${fileName.substringBeforeLast('.')}_edited.arsc"
                        onSaveBytes(rebuilt, outName)
                        onMessage("Saved $outName ($modifiedCount edits)")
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
}

@Composable
fun AxmlEditorScreen(
    sourcePath: String,
    fileName: String,
    bytes: ByteArray,
    onSaveBytes: (ByteArray, String) -> Unit,
    onAskAi: (String) -> Unit = {},
    onMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    val ext = LocalDualDexColors.current
    val parsed = remember(bytes) { AxmlCodec.parse(bytes) }
    var tab by remember { mutableIntStateOf(0) }
    var editingIndex by remember { mutableStateOf<Int?>(null) }

    BackHandler(onBack = onClose)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        val doc = parsed.getOrNull()
        val editableStrings = remember(doc) {
            mutableStateListOf<String>().apply { if (doc != null) addAll(doc.stringPool.strings) }
        }
        var xmlPreview by remember(doc) { mutableStateOf(doc?.decodedXml.orEmpty()) }
        var edits by remember { mutableIntStateOf(0) }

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
            Column(modifier = Modifier.weight(1f)) {
                Text("AXML Editor", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Text(
                    "$fileName • $edits change(s)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = {
                onAskAi("Binary AXML: $sourcePath ($fileName)\nDecoded XML:\n${xmlPreview.take(10_000)}")
            }) {
                Icon(
                    androidx.compose.material.icons.Icons.Filled.AutoAwesome,
                    "Ask AI",
                    tint = ext.activePaneBorder
                )
            }
            if (doc != null) {
                IconButton(onClick = {
                    val (outBytes, newXml) = AxmlCodec.rebuild(doc, editableStrings.toList())
                    xmlPreview = newXml
                    val outName = "${fileName.substringBeforeLast('.')}_edited.xml"
                    onSaveBytes(outBytes, outName)
                    onMessage("Saved binary AXML: $outName")
                }) {
                    Icon(Icons.Filled.Save, "Save AXML", tint = if (edits > 0) ext.apkColor else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Decoded XML") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Edit Strings (${editableStrings.size})") })
        }
        HorizontalDivider(color = ext.borderSubtle)

        if (doc == null) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    parsed.exceptionOrNull()?.message ?: "Not a binary AXML file",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        } else if (tab == 0) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                Text(
                    text = xmlPreview,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMonoFont,
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp
                    ),
                    color = ext.codeColor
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
                            modifier = Modifier.fillMaxWidth().clickable { editingIndex = origIdx }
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

            editingIndex?.let { idx ->
                var draft by remember(idx) { mutableStateOf(editableStrings[idx]) }
                AlertDialog(
                    onDismissRequest = { editingIndex = null },
                    title = { Text("Edit AXML String #$idx") },
                    text = {
                        OutlinedTextField(value = draft, onValueChange = { draft = it }, modifier = Modifier.fillMaxWidth())
                    },
                    confirmButton = {
                        Button(onClick = {
                            if (editableStrings[idx] != draft) {
                                editableStrings[idx] = draft
                                edits++
                                xmlPreview = AxmlCodec.rebuild(doc, editableStrings.toList()).second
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
}
