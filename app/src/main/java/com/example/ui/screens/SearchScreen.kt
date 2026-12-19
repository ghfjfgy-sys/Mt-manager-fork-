package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.FileRepository
import com.example.model.SearchResultItem
import com.example.model.VfsLocation
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalDualDexColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    rootLocation: VfsLocation,
    results: List<SearchResultItem>,
    isSearching: Boolean,
    onExecuteSearch: (
        query: String,
        searchContent: Boolean,
        useRegex: Boolean,
        caseSensitive: Boolean,
        includeArchives: Boolean
    ) -> Unit,
    onOpenResult: (SearchResultItem) -> Unit,
    onClose: () -> Unit
) {
    val ext = LocalDualDexColors.current
    var query by remember { mutableStateOf("") }
    var searchContent by remember { mutableStateOf(true) }
    var useRegex by remember { mutableStateOf(false) }
    var caseSensitive by remember { mutableStateOf(false) }
    var includeArchives by remember { mutableStateOf(true) }
    var hasSearched by remember { mutableStateOf(false) }

    BackHandler(onBack = onClose)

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
            IconButton(onClick = onClose, modifier = Modifier.testTag("search_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_close))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Deep Search", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = rootLocation.displayTitle(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Filename, text, or regex...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("search_query_input")
                )
                Button(
                    onClick = {
                        hasSearched = true
                        onExecuteSearch(query, searchContent, useRegex, caseSensitive, includeArchives)
                    },
                    enabled = query.isNotBlank() && !isSearching,
                    modifier = Modifier.height(52.dp).testTag("search_run_button")
                ) {
                    Icon(Icons.Filled.Search, "Search", modifier = Modifier.size(18.dp))
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilterChip(
                    selected = searchContent,
                    onClick = { searchContent = !searchContent },
                    label = { Text("Content") }
                )
                FilterChip(
                    selected = includeArchives,
                    onClick = { includeArchives = !includeArchives },
                    label = { Text("Inside ZIP") }
                )
                FilterChip(
                    selected = useRegex,
                    onClick = { useRegex = !useRegex },
                    label = { Text("Regex") }
                )
                FilterChip(
                    selected = caseSensitive,
                    onClick = { caseSensitive = !caseSensitive },
                    label = { Text("Aa Case") }
                )
            }
        }

        HorizontalDivider(thickness = 0.8.dp, color = ext.borderSubtle)

        when {
            isSearching -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = ext.activePaneBorder)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Scanning files & archives...", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            results.isEmpty() -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(
                            Icons.Filled.Search,
                            null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (hasSearched) "No matching files or lines found." else "Search recursively across filenames, text content, and ZIP archives.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            else -> {
                LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    item {
                        Text(
                            text = "${results.size} result(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.activePaneBorder,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    items(results) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenResult(item) }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = when {
                                    item.isInsideArchive -> Icons.Filled.FolderZip
                                    item.isDirectory -> Icons.Filled.Folder
                                    else -> Icons.AutoMirrored.Filled.InsertDriveFile
                                },
                                contentDescription = null,
                                tint = when {
                                    item.isInsideArchive -> ext.archiveColor
                                    item.isDirectory -> ext.folderColor
                                    else -> ext.activePaneBorder
                                },
                                modifier = Modifier.padding(top = 2.dp).size(19.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        item.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (item.matchLine != null) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            color = ext.codeColor.copy(alpha = 0.16f),
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Text(
                                                "LN ${item.matchLine}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                                color = ext.codeColor,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = if (item.isInsideArchive) "zip://${item.archivePath?.substringAfterLast('/')}/${item.path}" else item.path,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (item.matchPreview != null) {
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = item.matchPreview,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 10.5.sp),
                                        color = ext.folderColor,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (!item.isDirectory) {
                                    Text(
                                        text = FileRepository.formatSize(item.sizeBytes),
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = ext.borderSubtle)
                    }
                }
            }
        }
    }
}
