package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.FileRepository
import com.example.model.FileCategory
import com.example.model.SearchResultItem
import com.example.model.VfsLocation
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalDualDexColors
import kotlinx.coroutines.delay

private enum class SearchScope(val key: String, val label: String) {
    CURRENT("CURRENT", "Current Folder"),
    BOTH("BOTH", "Both Panes"),
    INTERNAL("INTERNAL", "Internal Storage"),
}

private enum class SearchTypeFilter(val label: String) {
    ALL("All"),
    FILES("Files/Dirs"),
    CODE_LINES("Code & Lines"),
    ARCHIVES("Inside ZIP/APK"),
    DEX_XML("DEX / XML"),
    LARGE(">10 MB"),
}

@Composable
fun SearchScreen(
    rootLocation: VfsLocation,
    results: List<SearchResultItem>,
    searchHistory: List<String> = emptyList(),
    isSearching: Boolean,
    onExecuteSearch: (
        query: String,
        searchContent: Boolean,
        useRegex: Boolean,
        caseSensitive: Boolean,
        includeArchives: Boolean,
        scope: String,
        includeDeepBinary: Boolean,
        recordHistory: Boolean
    ) -> Unit,
    onCancelSearch: () -> Unit = {},
    onClearHistory: () -> Unit = {},
    onOpenResult: (SearchResultItem) -> Unit,
    onJumpToFolder: (SearchResultItem) -> Unit = onOpenResult,
    onClose: () -> Unit
) {
    val ext = LocalDualDexColors.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current

    var query by remember { mutableStateOf("") }
    var liveSearch by remember { mutableStateOf(true) }
    var searchContent by remember { mutableStateOf(true) }
    var includeArchives by remember { mutableStateOf(true) }
    var includeDeepBinary by remember { mutableStateOf(true) }
    var useRegex by remember { mutableStateOf(false) }
    var caseSensitive by remember { mutableStateOf(false) }
    var scope by remember { mutableStateOf(SearchScope.CURRENT) }
    var typeFilter by remember { mutableStateOf(SearchTypeFilter.ALL) }
    var hasSearched by remember { mutableStateOf(false) }
    var lastQuery by remember { mutableStateOf("") }

    BackHandler(onBack = {
        if (isSearching) onCancelSearch() else onClose()
    })

    // Live debounced search as user types or changes filters
    LaunchedEffect(query, liveSearch, searchContent, useRegex, caseSensitive, includeArchives, includeDeepBinary, scope) {
        if (!liveSearch) return@LaunchedEffect
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            if (trimmed.isEmpty()) {
                onCancelSearch()
            }
            return@LaunchedEffect
        }
        delay(220L)
        hasSearched = true
        lastQuery = trimmed
        onExecuteSearch(trimmed, searchContent, useRegex, caseSensitive, includeArchives, scope.key, includeDeepBinary, false)
    }

    val filteredResults = remember(results, typeFilter) {
        if (typeFilter == SearchTypeFilter.ALL) {
            results
        } else {
            results.filter { item ->
                when (typeFilter) {
                    SearchTypeFilter.ALL -> true
                    SearchTypeFilter.FILES -> item.matchKind == "NAME" || (item.matchKind == null && item.matchLine == null && !item.isInsideArchive)
                    SearchTypeFilter.CODE_LINES -> item.matchKind == "CONTENT" || (item.matchLine != null && item.matchKind !in setOf("DEX", "AXML", "ARSC"))
                    SearchTypeFilter.ARCHIVES -> item.isInsideArchive || item.matchKind == "ARCHIVE" || FileRepository.isArchive(item.name)
                    SearchTypeFilter.DEX_XML -> item.matchKind in setOf("DEX", "AXML", "ARSC") ||
                        item.name.endsWith(".dex", ignoreCase = true) ||
                        item.name.endsWith(".xml", ignoreCase = true)
                    SearchTypeFilter.LARGE -> !item.isDirectory && item.sizeBytes >= 10L * 1024L * 1024L
                }
            }
        }
    }

    val counts = remember(results) {
        mapOf(
            SearchTypeFilter.ALL to results.size,
            SearchTypeFilter.FILES to results.count { it.matchKind == "NAME" || (it.matchKind == null && it.matchLine == null && !it.isInsideArchive) },
            SearchTypeFilter.CODE_LINES to results.count { it.matchKind == "CONTENT" || (it.matchLine != null && it.matchKind !in setOf("DEX", "AXML", "ARSC")) },
            SearchTypeFilter.ARCHIVES to results.count { it.isInsideArchive || it.matchKind == "ARCHIVE" || FileRepository.isArchive(it.name) },
            SearchTypeFilter.DEX_XML to results.count { it.matchKind in setOf("DEX", "AXML", "ARSC") || it.name.endsWith(".dex", true) || it.name.endsWith(".xml", true) },
            SearchTypeFilter.LARGE to results.count { !it.isDirectory && it.sizeBytes >= 10L * 1024L * 1024L }
        )
    }

    fun triggerSearch(recordHistory: Boolean = true) {
        val q = query.trim()
        if (q.isEmpty()) return
        keyboard?.hide()
        hasSearched = true
        lastQuery = q
        onExecuteSearch(q, searchContent, useRegex, caseSensitive, includeArchives, scope.key, includeDeepBinary, recordHistory)
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("search_screen"),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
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
                        onCancelSearch()
                        onClose()
                    },
                    modifier = Modifier.testTag("search_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_close))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "MT Deep Search",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        if (liveSearch) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = ext.apkColor.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "LIVE",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                    color = ext.apkColor,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = when (scope) {
                            SearchScope.CURRENT -> rootLocation.displayTitle()
                            SearchScope.BOTH -> "Left & Right panes"
                            SearchScope.INTERNAL -> "Internal Storage (/storage/emulated/0)"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (results.isNotEmpty() || isSearching) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ext.activePaneBorder.copy(alpha = 0.14f),
                        modifier = Modifier.padding(end = 10.dp)
                    ) {
                        Text(
                            text = "${filteredResults.size}${if (results.size != filteredResults.size) "/${results.size}" else ""}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = ext.activePaneBorder,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Input & options
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search filenames, code lines, ZIP, DEX strings...") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        query = ""
                                        onCancelSearch()
                                    },
                                    modifier = Modifier.testTag("search_clear_button")
                                ) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "Clear",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { triggerSearch(recordHistory = true) }),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("search_query_input")
                    )
                    if (isSearching) {
                        Button(
                            onClick = onCancelSearch,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier
                                .height(52.dp)
                                .testTag("search_stop_button")
                        ) {
                            Icon(Icons.Filled.Stop, "Stop", modifier = Modifier.size(19.dp))
                        }
                    } else {
                        Button(
                            onClick = { triggerSearch(recordHistory = true) },
                            enabled = query.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .height(52.dp)
                                .testTag("search_run_button")
                        ) {
                            Icon(Icons.Filled.Search, "Search", modifier = Modifier.size(19.dp))
                        }
                    }
                }

                // Scope chips
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(SearchScope.entries) { s ->
                        val selected = scope == s
                        FilterChip(
                            selected = selected,
                            onClick = { scope = s },
                            label = { Text(s.label, fontSize = 11.5.sp) },
                            shape = RoundedCornerShape(12.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ext.activePaneBorder.copy(alpha = 0.16f),
                                selectedLabelColor = ext.activePaneBorder
                            ),
                            modifier = Modifier.testTag("search_scope_${s.key.lowercase()}")
                        )
                    }
                }

                // Deep Search Option chips
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        FilterChip(
                            selected = liveSearch,
                            onClick = { liveSearch = !liveSearch },
                            leadingIcon = { Icon(Icons.Filled.Bolt, null, modifier = Modifier.size(14.dp)) },
                            label = { Text("Live", fontSize = 11.sp) },
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                    item {
                        FilterChip(
                            selected = searchContent,
                            onClick = { searchContent = !searchContent },
                            leadingIcon = { Icon(Icons.Filled.Code, null, modifier = Modifier.size(14.dp)) },
                            label = { Text("Code & Text", fontSize = 11.sp) },
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                    item {
                        FilterChip(
                            selected = includeArchives,
                            onClick = { includeArchives = !includeArchives },
                            leadingIcon = { Icon(Icons.Filled.FolderZip, null, modifier = Modifier.size(14.dp)) },
                            label = { Text("APK / ZIP / 7Z", fontSize = 11.sp) },
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                    item {
                        FilterChip(
                            selected = includeDeepBinary,
                            onClick = { includeDeepBinary = !includeDeepBinary },
                            leadingIcon = { Icon(Icons.Filled.Memory, null, modifier = Modifier.size(14.dp)) },
                            label = { Text("DEX / XML / ARSC", fontSize = 11.sp) },
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                    item {
                        FilterChip(
                            selected = useRegex,
                            onClick = { useRegex = !useRegex },
                            label = { Text("Regex", fontSize = 11.sp) },
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                    item {
                        FilterChip(
                            selected = caseSensitive,
                            onClick = { caseSensitive = !caseSensitive },
                            label = { Text("Aa", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }

                // Result Category Tabs (visible as soon as search has been triggered)
                if (hasSearched || results.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(SearchTypeFilter.entries) { f ->
                            val selected = typeFilter == f
                            val cnt = counts[f] ?: 0
                            FilterChip(
                                selected = selected,
                                onClick = { typeFilter = f },
                                label = { Text("${f.label} ($cnt)", fontSize = 11.sp) },
                                shape = RoundedCornerShape(10.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ext.folderColor.copy(alpha = 0.18f),
                                    selectedLabelColor = ext.folderColor
                                )
                            )
                        }
                    }
                }
            }

            if (isSearching) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.5.dp),
                    color = ext.activePaneBorder,
                    trackColor = ext.borderSubtle
                )
            } else {
                HorizontalDivider(thickness = 0.8.dp, color = ext.borderSubtle)
            }

            // Recent search history pills when query is blank
            if (query.isBlank() && searchHistory.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            Icons.Filled.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            "Recent Searches",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onClearHistory) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clear", fontSize = 11.sp)
                    }
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(searchHistory) { hist ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.7.dp, ext.borderSubtle),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    query = hist
                                    hasSearched = true
                                    lastQuery = hist
                                    onExecuteSearch(hist, searchContent, useRegex, caseSensitive, includeArchives, scope.key, includeDeepBinary, false)
                                }
                        ) {
                            Text(
                                text = hist,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            when {
                isSearching && results.isEmpty() -> {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Filled.Search,
                                null,
                                tint = ext.activePaneBorder.copy(alpha = 0.5f),
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                "Live-scanning files, code lines, archives & DEX/XML...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                filteredResults.isEmpty() -> {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Icon(
                                Icons.Filled.Search,
                                null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = when {
                                    results.isNotEmpty() -> "No results in '${typeFilter.label}'. Switch tabs above to see other matches."
                                    hasSearched -> "No matching files, code lines, or DEX/XML entries found."
                                    else -> "Type 2+ characters for instant live search across filenames, source code, ZIP/APK/TAR/7Z entries, DEX string pools & AndroidManifest XML."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(
                            items = filteredResults,
                            key = { "${it.isInsideArchive}|${it.archivePath}|${it.path}|${it.matchKind}|${it.matchLine ?: -1}|${it.matchPreview.orEmpty()}" }
                        ) { item ->
                            SearchResultCard(
                                item = item,
                                highlightQuery = if (useRegex) "" else lastQuery,
                                caseSensitive = caseSensitive,
                                onOpen = { onOpenResult(item) },
                                onJumpToFolder = { onJumpToFolder(item) },
                                onCopyPath = {
                                    val copyText = if (item.isInsideArchive) {
                                        "${item.archivePath}!/${item.path}"
                                    } else {
                                        item.path
                                    }
                                    clipboard.setText(AnnotatedString(copyText))
                                    Toast.makeText(context, "Path copied", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultCard(
    item: SearchResultItem,
    highlightQuery: String,
    caseSensitive: Boolean,
    onOpen: () -> Unit,
    onJumpToFolder: () -> Unit,
    onCopyPath: () -> Unit
) {
    val ext = LocalDualDexColors.current
    val cat = remember(item.name) { FileRepository.classifyFile(item.name) }
    val (icon, tint) = when {
        item.matchKind == "DEX" || cat == FileCategory.DEX -> Icons.Filled.Memory to ext.hexColor
        item.matchKind == "AXML" || item.matchKind == "ARSC" -> Icons.Filled.Code to ext.codeColor
        item.isInsideArchive -> Icons.Filled.FolderZip to ext.archiveColor
        item.isDirectory -> Icons.Filled.Folder to ext.folderColor
        cat == FileCategory.APK -> Icons.Filled.Android to ext.apkColor
        cat == FileCategory.ARCHIVE -> Icons.Filled.FolderZip to ext.archiveColor
        cat == FileCategory.IMAGE -> Icons.Filled.Image to ext.imageColor
        cat == FileCategory.CODE || cat == FileCategory.TEXT -> Icons.Filled.Code to ext.codeColor
        else -> Icons.AutoMirrored.Filled.InsertDriveFile to ext.activePaneBorder
    }

    val highlightColor = ext.folderColor.copy(alpha = 0.28f)
    val highlightedName = remember(item.name, highlightQuery, caseSensitive, highlightColor) {
        buildHighlightedText(item.name, highlightQuery, caseSensitive, highlightColor)
    }
    val highlightedPreview = remember(item.matchPreview, highlightQuery, caseSensitive, highlightColor) {
        item.matchPreview?.let { buildHighlightedText(it, highlightQuery, caseSensitive, highlightColor) }
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.8.dp, ext.borderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = highlightedName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.matchKind == "DEX" || item.matchKind == "AXML" || item.matchKind == "ARSC") {
                        Surface(
                            color = tint.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                item.matchKind,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                                color = tint,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                    if (item.matchLine != null) {
                        Surface(
                            color = ext.codeColor.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                if (item.matchKind == "DEX") "#${item.matchLine}" else "LN ${item.matchLine}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontWeight = FontWeight.Bold),
                                color = ext.codeColor,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                    if (item.isInsideArchive) {
                        Surface(
                            color = ext.archiveColor.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                "ARC",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                                color = ext.archiveColor,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = if (item.isInsideArchive) {
                        "${item.archivePath?.substringAfterLast('/')}/${item.path}"
                    } else {
                        item.path
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (highlightedPreview != null) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = highlightedPreview,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 10.5.sp),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onJumpToFolder) {
                    Icon(
                        imageVector = Icons.Filled.FolderOpen,
                        contentDescription = "Open folder",
                        tint = ext.folderColor,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(onClick = onCopyPath) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = "Copy path",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}

private fun buildHighlightedText(
    source: String,
    query: String,
    caseSensitive: Boolean,
    bgColor: Color
): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(source)
    return buildAnnotatedString {
        append(source)
        val hay = if (caseSensitive) source else source.lowercase()
        val needle = if (caseSensitive) query else query.lowercase()
        var start = 0
        while (start < hay.length) {
            val idx = hay.indexOf(needle, startIndex = start)
            if (idx < 0) break
            addStyle(
                style = SpanStyle(
                    background = bgColor,
                    fontWeight = FontWeight.Bold
                ),
                start = idx,
                end = (idx + needle.length).coerceAtMost(source.length)
            )
            start = idx + needle.length.coerceAtLeast(1)
        }
    }
}
