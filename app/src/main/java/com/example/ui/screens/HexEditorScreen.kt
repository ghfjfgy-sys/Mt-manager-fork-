package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.FileRepository
import com.example.model.HexDocument
import com.example.ui.components.ApkSaveChangesDialog
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalDualDexColors

@Composable
fun HexEditorScreen(
    doc: HexDocument,
    onSelectOffset: (Long) -> Unit,
    onPatchByte: (Long, Byte) -> Unit,
    onUndo: () -> Unit,
    onSave: () -> Unit,
    onSaveArchiveAndSign: (signApk: Boolean) -> Unit = { _ -> onSave() },
    onLoadPage: (Long) -> Unit,
    onSearch: (pattern: String, asAscii: Boolean) -> Unit,
    onClose: () -> Unit
) {
    val ext = LocalDualDexColors.current
    var showSearchBar by remember { mutableStateOf(false) }
    var searchPattern by remember { mutableStateOf("") }
    var searchAsAscii by remember { mutableStateOf(false) }
    var editingOffset by remember { mutableStateOf<Long?>(null) }
    var showSavePrompt by remember { mutableStateOf<Boolean?>(null) } // true=exiting, false=save icon

    val isArchiveTarget = doc.isArchiveEntry && doc.archivePath != null
    val isApkTarget = isArchiveTarget && (doc.archivePath?.endsWith(".apk", ignoreCase = true) == true)

    val handleBack: () -> Unit = {
        if (doc.isDirty) showSavePrompt = true else onClose()
    }
    BackHandler(onBack = handleBack)

    val rowOffsets = remember(doc.bytes.size, doc.pageOffset) {
        val count = (doc.bytes.size + 7) / 8
        List(count) { row -> doc.pageOffset + row * 8L }
    }

    val currentPage = (doc.pageOffset / doc.pageSize) + 1
    val totalPages = maxOf(1L, (doc.totalSize + doc.pageSize - 1) / doc.pageSize)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = handleBack, modifier = Modifier.testTag("hex_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_close))
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = doc.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(color = ext.hexColor.copy(alpha = 0.18f), shape = RoundedCornerShape(4.dp)) {
                        Text(
                            text = if (doc.isReadOnly) "HEX RO" else "HEX",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                            color = ext.hexColor,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
                Text(
                    text = "${FileRepository.formatSize(doc.totalSize)} · ${doc.modifiedOffsets.size} modified",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = if (doc.isDirty) ext.folderColor else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onUndo, enabled = doc.undoEdits.isNotEmpty() && !doc.isReadOnly) {
                Icon(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.cd_undo), modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = { showSearchBar = !showSearchBar }) {
                Icon(
                    Icons.Filled.Search,
                    stringResource(R.string.cd_search),
                    tint = if (showSearchBar) ext.activePaneBorder else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = {
                    if (isApkTarget) showSavePrompt = false else onSave()
                },
                enabled = doc.isDirty && !doc.isReadOnly,
                modifier = Modifier.testTag("hex_save_button")
            ) {
                Icon(
                    Icons.Filled.Save,
                    stringResource(R.string.cd_save),
                    tint = if (doc.isDirty) ext.apkColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp)
                )
            }
        }

        AnimatedVisibility(visible = showSearchBar) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchPattern,
                        onValueChange = { searchPattern = it },
                        label = { Text(if (searchAsAscii) "ASCII text" else "Hex bytes (e.g. 50 4B)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = { onSearch(searchPattern, searchAsAscii) }) {
                        Text("Find")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !searchAsAscii,
                        onClick = { searchAsAscii = false },
                        label = { Text("HEX") }
                    )
                    FilterChip(
                        selected = searchAsAscii,
                        onClick = { searchAsAscii = true },
                        label = { Text("ASCII") }
                    )
                }
            }
        }

        // Column Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ext.gutterBg)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "OFFSET",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont, fontWeight = FontWeight.Bold),
                color = ext.activePaneBorder,
                modifier = Modifier.width(62.dp)
            )
            Text(
                text = "00 01 02 03 04 05 06 07",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "ASCII",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont, fontWeight = FontWeight.Bold),
                color = ext.hexColor,
                modifier = Modifier.width(68.dp)
            )
        }
        HorizontalDivider(thickness = 0.8.dp, color = ext.borderSubtle)

        // Hex Table Rows
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("hex_list")
        ) {
            items(rowOffsets, key = { it }) { rowStart ->
                val localStart = (rowStart - doc.pageOffset).toInt()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = rowStart.toString(16).uppercase().padStart(6, '0'),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 10.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(62.dp)
                    )

                    // 8 Interactive Hex Cells
                    Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        for (col in 0 until 8) {
                            val idx = localStart + col
                            if (idx < doc.bytes.size) {
                                val gOffset = doc.pageOffset + idx
                                val modified = gOffset in doc.modifiedOffsets
                                val highlighted = gOffset in doc.searchHighlightOffsets
                                val selected = gOffset == doc.selectedGlobalOffset
                                val value = doc.modifiedOffsets[gOffset] ?: doc.bytes[idx]
                                val bg = when {
                                    modified -> ext.hexModifiedBg
                                    highlighted -> ext.activePaneBorder.copy(alpha = 0.25f)
                                    selected -> ext.selectionBg
                                    else -> Color.Transparent
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .background(bg, RoundedCornerShape(3.dp))
                                        .border(
                                            width = if (selected) 1.dp else 0.dp,
                                            color = if (selected) ext.activePaneBorder else Color.Transparent,
                                            shape = RoundedCornerShape(3.dp)
                                        )
                                        .clickable {
                                            onSelectOffset(gOffset)
                                            if (!doc.isReadOnly) editingOffset = gOffset
                                        }
                                        .padding(vertical = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "%02X".format(value.toInt() and 0xFF),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFont,
                                            fontSize = 10.5.sp,
                                            fontWeight = if (modified) FontWeight.Bold else FontWeight.Normal
                                        ),
                                        color = if (modified) ext.folderColor else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    // ASCII Representation
                    val ascii = buildString {
                        for (col in 0 until 8) {
                            val idx = localStart + col
                            if (idx < doc.bytes.size) {
                                val v = (doc.modifiedOffsets[doc.pageOffset + idx] ?: doc.bytes[idx]).toInt() and 0xFF
                                append(if (v in 32..126) v.toChar() else '.')
                            }
                        }
                    }
                    Text(
                        text = ascii,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 10.5.sp),
                        color = ext.hexColor,
                        modifier = Modifier.width(68.dp)
                    )
                }
            }
        }

        HorizontalDivider(thickness = 0.8.dp, color = ext.borderSubtle)

        // Bottom Paging Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = { onLoadPage(doc.pageOffset - doc.pageSize) },
                enabled = doc.pageOffset > 0L
            ) {
                Icon(Icons.Filled.ChevronLeft, "Previous page")
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Page $currentPage / $totalPages  (0x${doc.pageOffset.toString(16).uppercase()})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                doc.selectedGlobalOffset?.let { sel ->
                    val localIdx = (sel - doc.pageOffset).toInt()
                    val v = if (localIdx in doc.bytes.indices) (doc.modifiedOffsets[sel] ?: doc.bytes[localIdx]).toInt() and 0xFF else 0
                    Text(
                        text = "Offset 0x${sel.toString(16).uppercase()} · Dec $v · '${if (v in 32..126) v.toChar() else '.'}'",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = ext.activePaneBorder
                    )
                }
            }

            IconButton(
                onClick = { onLoadPage(doc.pageOffset + doc.pageSize) },
                enabled = doc.pageOffset + doc.pageSize < doc.totalSize
            ) {
                Icon(Icons.Filled.ChevronRight, "Next page")
            }
        }
    }

    // Byte Patch Dialog
    editingOffset?.let { gOffset ->
        val localIdx = (gOffset - doc.pageOffset).toInt()
        val origByte = doc.bytes.getOrNull(localIdx) ?: 0
        val currentByte = doc.modifiedOffsets[gOffset] ?: origByte
        var hexInput by remember(gOffset) { mutableStateOf("%02X".format(currentByte.toInt() and 0xFF)) }
        var error by remember(gOffset) { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { editingOffset = null },
            title = {
                Text("Patch Byte @ 0x${gOffset.toString(16).uppercase().padStart(6, '0')}", style = MaterialTheme.typography.titleMedium)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Original: 0x${"%02X".format(origByte.toInt() and 0xFF)}  (Dec ${origByte.toInt() and 0xFF})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = { raw ->
                            val clean = raw.uppercase().filter { it in "0123456789ABCDEF" }.take(2)
                            hexInput = clean
                            error = null
                        },
                        label = { Text("New Hex Byte (00–FF)") },
                        singleLine = true,
                        isError = error != null,
                        supportingText = error?.let { { Text(it) } },
                        textStyle = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFont),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (hexInput.length == 2) {
                        val b = hexInput.toInt(16).toByte()
                        onPatchByte(gOffset, b)
                        editingOffset = null
                    } else {
                        error = "Enter 2 hex digits (00–FF)"
                    }
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { editingOffset = null }) { Text("Cancel") }
            }
        )
    }

    showSavePrompt?.let { isExiting ->
        if (isArchiveTarget) {
            val apkName = doc.archivePath?.let { java.io.File(it).name } ?: "archive.apk"
            ApkSaveChangesDialog(
                entryName = doc.title,
                apkName = apkName,
                isApk = isApkTarget,
                isExiting = isExiting,
                onDismiss = { showSavePrompt = null },
                onSaveOnly = {
                    showSavePrompt = null
                    onSaveArchiveAndSign(false)
                    if (isExiting) onClose()
                },
                onSaveAndSign = {
                    showSavePrompt = null
                    onSaveArchiveAndSign(true)
                    if (isExiting) onClose()
                },
                onDiscard = {
                    showSavePrompt = null
                    onClose()
                }
            )
        } else {
            AlertDialog(
                onDismissRequest = { showSavePrompt = null },
                title = { Text("Unsaved Hex Patches", style = MaterialTheme.typography.titleMedium) },
                text = { Text("Save ${doc.modifiedOffsets.size} modified byte(s) in '${doc.title}' (.bak will be updated)?") },
                confirmButton = {
                    Button(onClick = {
                        showSavePrompt = null
                        onSave()
                        if (isExiting) onClose()
                    }) { Text("Save & Close") }
                },
                dismissButton = {
                    Row {
                        if (isExiting) {
                            TextButton(onClick = {
                                showSavePrompt = null
                                onClose()
                            }) { Text("Discard", color = MaterialTheme.colorScheme.error) }
                        }
                        TextButton(onClick = { showSavePrompt = null }) { Text("Cancel") }
                    }
                }
            )
        }
    }
}
