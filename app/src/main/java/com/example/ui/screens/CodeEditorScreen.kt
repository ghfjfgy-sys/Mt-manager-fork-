package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.FileRepository
import com.example.data.SyntaxHighlighter
import com.example.model.CodeLanguage
import com.example.model.EditorDocument
import com.example.ui.components.ApkSaveChangesDialog
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalDualDexColors
import kotlinx.coroutines.launch

private val devSymbols = listOf(
    "TAB" to "    ",
    "{" to "{",
    "}" to "}",
    "(" to "(",
    ")" to ")",
    "[" to "[",
    "]" to "]",
    "=" to "=",
    "\"" to "\"",
    "'" to "'",
    ":" to ":",
    ";" to ";",
    "/" to "/",
    "#" to "#",
    "<" to "<",
    ">" to ">",
    "_" to "_",
    "-" to "-",
    "$" to "$",
    "\\" to "\\"
)

@Composable
fun CodeEditorScreen(
    doc: EditorDocument,
    onContentChange: (String) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleWrap: () -> Unit,
    onToggleLineNumbers: () -> Unit,
    onSelectLanguage: (CodeLanguage) -> Unit,
    onAdjustFontSize: (Float) -> Unit,
    onPrettyPrintJson: () -> Unit,
    onOpenHex: () -> Unit,
    onAskAi: () -> Unit = {},
    onCompareBak: () -> Unit = {},
    onRestoreBak: () -> Unit = {},
    onSave: () -> Unit,
    onSaveArchiveAndSign: (signApk: Boolean) -> Unit = { _ -> onSave() },
    onClose: () -> Unit
) {
    val ext = LocalDualDexColors.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }

    var tfv by remember { mutableStateOf(TextFieldValue(text = doc.content)) }
    // Sync external changes (undo/redo/pretty-print/replace) back into TextFieldValue
    LaunchedEffect(doc.content) {
        if (tfv.text != doc.content) {
            val safeSel = tfv.selection.start.coerceIn(0, doc.content.length)
            tfv = TextFieldValue(text = doc.content, selection = TextRange(safeSel))
        }
    }

    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var caseSensitive by remember { mutableStateOf(false) }
    var activeMatchIdx by remember { mutableIntStateOf(0) }
    var showDiscardConfirm by remember { mutableStateOf(false) }
    var showArchiveSavePrompt by remember { mutableStateOf<Boolean?>(null) } // true=exiting, false=save icon
    var showGoToLine by remember { mutableStateOf(false) }
    var showLangMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    val isArchiveTarget = doc.isArchiveEntry && doc.archivePath != null
    val isApkTarget = isArchiveTarget && (doc.archivePath?.endsWith(".apk", ignoreCase = true) == true)

    val handleBack: () -> Unit = {
        when {
            doc.isDirty && isArchiveTarget -> showArchiveSavePrompt = true
            doc.isDirty -> showDiscardConfirm = true
            else -> onClose()
        }
    }
    BackHandler(onBack = handleBack)

    val lines = remember(doc.content) { doc.content.split("\n") }
    val lineCount = lines.size

    // Current cursor line & column (1-based)
    val (cursorLine, cursorCol) = remember(tfv.selection.start, doc.content) {
        val pos = tfv.selection.start.coerceIn(0, doc.content.length)
        val before = doc.content.substring(0, pos)
        val ln = before.count { it == '\n' } + 1
        val col = pos - before.lastIndexOf('\n')
        ln to col
    }

    // All search match ranges
    val matchRanges = remember(doc.content, findQuery, caseSensitive) {
        if (findQuery.isEmpty()) emptyList()
        else {
            val hay = if (caseSensitive) doc.content else doc.content.lowercase()
            val needle = if (caseSensitive) findQuery else findQuery.lowercase()
            val list = mutableListOf<IntRange>()
            var idx = hay.indexOf(needle)
            while (idx >= 0 && list.size < 500) {
                list.add(idx until (idx + needle.length))
                idx = hay.indexOf(needle, idx + needle.length)
            }
            list
        }
    }

    LaunchedEffect(matchRanges.size) {
        activeMatchIdx = if (matchRanges.isEmpty()) 0 else activeMatchIdx.coerceIn(0, matchRanges.lastIndex)
    }

    val verticalScroll = rememberScrollState()
    val horizontalScroll = rememberScrollState()

    val jumpToMatch: (Int) -> Unit = { index ->
        if (matchRanges.isNotEmpty()) {
            val safe = ((index % matchRanges.size) + matchRanges.size) % matchRanges.size
            activeMatchIdx = safe
            val range = matchRanges[safe]
            tfv = tfv.copy(selection = TextRange(range.first, range.last + 1))
            val approxLine = doc.content.substring(0, range.first).count { it == '\n' }
            val estPx = (approxLine * doc.fontSizeSp * 3.8f).toInt().coerceAtLeast(0)
            scope.launch { verticalScroll.animateScrollTo(estPx) }
        }
    }

    val insertSnippet: (String) -> Unit = { snippet ->
        if (!doc.isReadOnly) {
            val text = tfv.text
            val start = tfv.selection.min.coerceIn(0, text.length)
            val end = tfv.selection.max.coerceIn(0, text.length)
            val next = text.substring(0, start) + snippet + text.substring(end)
            val nextCursor = start + snippet.length
            tfv = TextFieldValue(text = next, selection = TextRange(nextCursor))
            onContentChange(next)
        }
    }

    val syntaxTransformation = remember(doc.language, ext) {
        VisualTransformation { text ->
            TransformedText(
                SyntaxHighlighter.highlight(text.text, doc.language, ext),
                OffsetMapping.Identity
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Beautified IDE Top Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = handleBack,
                modifier = Modifier.testTag("editor_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_close)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (doc.isDirty) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(ext.folderColor)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = doc.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(6.dp))

                    // Interactive Language Badge
                    Box {
                        Surface(
                            color = ext.codeColor.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(5.dp),
                            modifier = Modifier
                                .border(0.5.dp, ext.codeColor.copy(alpha = 0.4f), RoundedCornerShape(5.dp))
                                .clickable { showLangMenu = true }
                        ) {
                            Text(
                                text = doc.language.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = ext.codeColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showLangMenu,
                            onDismissRequest = { showLangMenu = false }
                        ) {
                            CodeLanguage.entries.forEach { lang ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = lang.label,
                                            fontWeight = if (lang == doc.language) FontWeight.Bold else FontWeight.Normal,
                                            color = if (lang == doc.language) ext.activePaneBorder else MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    onClick = {
                                        showLangMenu = false
                                        onSelectLanguage(lang)
                                    }
                                )
                            }
                        }
                    }

                    if (doc.requiresRootSave) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Surface(color = ext.folderColor.copy(alpha = 0.2f), shape = RoundedCornerShape(4.dp)) {
                            Text(
                                text = "ROOT",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                                color = ext.folderColor,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    } else if (doc.isReadOnly) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(4.dp)) {
                            Text(
                                text = "RO",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = doc.sourcePath,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onUndo,
                enabled = doc.undoStack.isNotEmpty() && !doc.isReadOnly,
                modifier = Modifier.testTag("editor_undo_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.cd_undo), modifier = Modifier.size(19.dp))
            }
            IconButton(
                onClick = onRedo,
                enabled = doc.redoStack.isNotEmpty() && !doc.isReadOnly,
                modifier = Modifier.testTag("editor_redo_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Redo, stringResource(R.string.cd_redo), modifier = Modifier.size(19.dp))
            }
            IconButton(
                onClick = onAskAi,
                modifier = Modifier.testTag("editor_ask_ai_button")
            ) {
                Icon(
                    Icons.Filled.AutoAwesome,
                    "Ask AI",
                    tint = ext.activePaneBorder,
                    modifier = Modifier.size(19.dp)
                )
            }
            IconButton(
                onClick = { showFindBar = !showFindBar },
                modifier = Modifier.testTag("editor_find_button")
            ) {
                Icon(
                    Icons.Filled.FindReplace,
                    stringResource(R.string.cd_find_replace),
                    tint = if (showFindBar) ext.activePaneBorder else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = {
                    if (isApkTarget) showArchiveSavePrompt = false
                    else onSave()
                },
                enabled = !doc.isReadOnly,
                modifier = Modifier.testTag("editor_save_button")
            ) {
                Icon(
                    Icons.Filled.Save,
                    stringResource(R.string.cd_save),
                    tint = if (doc.isDirty) ext.apkColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp)
                )
            }

            Box {
                IconButton(onClick = { showMoreMenu = true }) {
                    Icon(Icons.Filled.MoreVert, stringResource(R.string.cd_more_options), modifier = Modifier.size(20.dp))
                }
                DropdownMenu(
                    expanded = showMoreMenu,
                    onDismissRequest = { showMoreMenu = false }
                ) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Filled.Tag, null, modifier = Modifier.size(18.dp)) },
                        text = { Text("Go to line...") },
                        onClick = { showMoreMenu = false; showGoToLine = true }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.WrapText, null, modifier = Modifier.size(18.dp)) },
                        text = { Text(if (doc.wordWrap) "Disable word wrap" else "Enable word wrap") },
                        onClick = { showMoreMenu = false; onToggleWrap() }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Filled.FormatListNumbered, null, modifier = Modifier.size(18.dp)) },
                        text = { Text(if (doc.showLineNumbers) "Hide line numbers" else "Show line numbers") },
                        onClick = { showMoreMenu = false; onToggleLineNumbers() }
                    )
                    if (doc.language == CodeLanguage.JSON && !doc.isReadOnly) {
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Filled.DataObject, null, modifier = Modifier.size(18.dp)) },
                            text = { Text("Pretty-print JSON") },
                            onClick = { showMoreMenu = false; onPrettyPrintJson() }
                        )
                    }
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Filled.ContentCopy, null, modifier = Modifier.size(18.dp)) },
                        text = { Text("Copy all text") },
                        onClick = {
                            showMoreMenu = false
                            clipboard.setText(AnnotatedString(doc.content))
                        }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Filled.Memory, null, tint = ext.hexColor, modifier = Modifier.size(18.dp)) },
                        text = { Text("Open in Hex Editor") },
                        onClick = { showMoreMenu = false; onOpenHex() }
                    )
                    val hasBak = remember(doc.sourcePath, doc.isDirty) {
                        !doc.isReadOnly && runCatching {
                            FileRepository.bakFileFor(java.io.File(doc.sourcePath)).exists()
                        }.getOrDefault(false)
                    }
                    if (hasBak) {
                        HorizontalDivider(color = ext.borderSubtle)
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Filled.FindReplace, null, tint = ext.codeColor, modifier = Modifier.size(18.dp)) },
                            text = { Text("Compare with .bak") },
                            onClick = { showMoreMenu = false; onCompareBak() }
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Undo, null, tint = ext.folderColor, modifier = Modifier.size(18.dp)) },
                            text = { Text("Restore from .bak") },
                            onClick = { showMoreMenu = false; onRestoreBak() }
                        )
                    }
                }
            }
        }

        HorizontalDivider(thickness = 0.8.dp, color = ext.borderSubtle)

        // Enhanced Find & Replace Panel
        AnimatedVisibility(visible = showFindBar) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val counter = if (matchRanges.isEmpty()) "0" else "${activeMatchIdx + 1}/${matchRanges.size}"
                    OutlinedTextField(
                        value = findQuery,
                        onValueChange = { findQuery = it },
                        label = { Text("Find ($counter)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = replaceQuery,
                        onValueChange = { replaceQuery = it },
                        label = { Text("Replace") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(
                            selected = caseSensitive,
                            onClick = { caseSensitive = !caseSensitive },
                            label = { Text("Aa", style = MaterialTheme.typography.labelSmall) }
                        )
                        IconButton(
                            onClick = { jumpToMatch(activeMatchIdx - 1) },
                            enabled = matchRanges.isNotEmpty()
                        ) {
                            Icon(Icons.Filled.KeyboardArrowUp, "Previous match")
                        }
                        IconButton(
                            onClick = { jumpToMatch(activeMatchIdx + 1) },
                            enabled = matchRanges.isNotEmpty()
                        ) {
                            Icon(Icons.Filled.KeyboardArrowDown, "Next match")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { showFindBar = false }) { Text("Done") }
                        Button(
                            enabled = findQuery.isNotEmpty() && !doc.isReadOnly && matchRanges.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = ext.activePaneBorder),
                            onClick = {
                                val updated = doc.content.replace(
                                    findQuery,
                                    replaceQuery,
                                    ignoreCase = !caseSensitive
                                )
                                onContentChange(updated)
                            }
                        ) {
                            Text("Replace All")
                        }
                    }
                }
            }
        }

        // Main Code Editor Body
        val lineHeightSp = (doc.fontSizeSp * 1.52f)
        val editorTextStyle = TextStyle(
            fontFamily = JetBrainsMonoFont,
            fontSize = doc.fontSizeSp.sp,
            lineHeight = lineHeightSp.sp,
            color = MaterialTheme.colorScheme.onBackground
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .clickable(enabled = !doc.isReadOnly) {
                    runCatching { focusRequester.requestFocus() }
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(verticalScroll)
            ) {
                if (doc.showLineNumbers) {
                    val gutterWidth = when {
                        lineCount >= 1000 -> 50.dp
                        lineCount >= 100 -> 42.dp
                        else -> 36.dp
                    }
                    Column(
                        modifier = Modifier
                            .width(gutterWidth)
                            .fillMaxHeight()
                            .background(ext.gutterBg)
                            .padding(vertical = 12.dp, horizontal = 5.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        for (i in 1..lineCount) {
                            val isCurrent = i == cursorLine
                            Text(
                                text = "$i",
                                style = editorTextStyle.copy(
                                    fontSize = (doc.fontSizeSp * 0.88f).sp,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isCurrent) ext.activePaneBorder
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                ),
                                textAlign = TextAlign.End,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (isCurrent) ext.activePaneBorder.copy(alpha = 0.12f)
                                        else Color.Transparent
                                    )
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(ext.borderSubtle)
                    )
                }

                val fieldModifier = if (doc.wordWrap) {
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .focusRequester(focusRequester)
                } else {
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .horizontalScroll(horizontalScroll)
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .focusRequester(focusRequester)
                }

                BasicTextField(
                    value = tfv,
                    onValueChange = { newVal ->
                        tfv = newVal
                        if (!doc.isReadOnly && newVal.text != doc.content) {
                            onContentChange(newVal.text)
                        }
                    },
                    readOnly = doc.isReadOnly,
                    textStyle = editorTextStyle,
                    cursorBrush = SolidColor(ext.activePaneBorder),
                    visualTransformation = syntaxTransformation,
                    modifier = fieldModifier.testTag("code_editor_textfield")
                )
            }
        }

        // Developer Quick-Symbol Bar (MT Manager Signature Feature!)
        if (!doc.isReadOnly) {
            HorizontalDivider(thickness = 0.6.dp, color = ext.borderSubtle)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                devSymbols.forEach { (label, value) ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(7.dp),
                        modifier = Modifier
                            .height(34.dp)
                            .clickable { insertSnippet(value) }
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = if (label == "TAB") 10.dp else 11.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFont,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (label == "TAB") ext.activePaneBorder else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(thickness = 0.8.dp, color = ext.borderSubtle)

        // Polished Status Bar with Cursor Pos, Font Zoom, Wrap & Encoding
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "LN $cursorLine:$cursorCol · ${FileRepository.formatSize(doc.content.toByteArray(Charsets.UTF_8).size.toLong())}",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clickable { showGoToLine = true }
                    .padding(horizontal = 4.dp, vertical = 6.dp)
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onAdjustFontSize(-1f) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Filled.Remove, "Decrease font size", modifier = Modifier.size(14.dp))
                }
                Text(
                    text = "${doc.fontSizeSp.toInt()}sp",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(
                    onClick = { onAdjustFontSize(1f) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Filled.Add, "Increase font size", modifier = Modifier.size(14.dp))
                }
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    color = if (doc.wordWrap) ext.activePaneBorder.copy(alpha = 0.18f) else Color.Transparent,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.clickable { onToggleWrap() }
                ) {
                    Text(
                        text = if (doc.wordWrap) "WRAP" else "NOWRAP",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = if (doc.wordWrap) ext.activePaneBorder else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = doc.encoding,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = ext.activePaneBorder
                )
            }
        }
    }

    if (showGoToLine) {
        var lineInput by remember { mutableStateOf("$cursorLine") }
        AlertDialog(
            onDismissRequest = { showGoToLine = false },
            title = { Text("Go to Line (1–$lineCount)", style = MaterialTheme.typography.titleMedium) },
            text = {
                OutlinedTextField(
                    value = lineInput,
                    onValueChange = { lineInput = it.filter(Char::isDigit) },
                    label = { Text("Line number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val targetLine = (lineInput.toIntOrNull() ?: 1).coerceIn(1, lineCount)
                    var offset = 0
                    for (i in 0 until targetLine - 1) {
                        offset += lines[i].length + 1
                    }
                    tfv = tfv.copy(selection = TextRange(offset.coerceIn(0, doc.content.length)))
                    val estPx = ((targetLine - 1) * doc.fontSizeSp * 3.8f).toInt().coerceAtLeast(0)
                    scope.launch { verticalScroll.animateScrollTo(estPx) }
                    showGoToLine = false
                }) { Text("Jump") }
            },
            dismissButton = {
                TextButton(onClick = { showGoToLine = false }) { Text("Cancel") }
            }
        )
    }

    showArchiveSavePrompt?.let { isExiting ->
        val apkName = doc.archivePath?.let { java.io.File(it).name } ?: "archive.apk"
        ApkSaveChangesDialog(
            entryName = doc.title,
            apkName = apkName,
            isApk = isApkTarget,
            isExiting = isExiting,
            onDismiss = { showArchiveSavePrompt = null },
            onSaveOnly = {
                showArchiveSavePrompt = null
                onSaveArchiveAndSign(false)
                if (isExiting) onClose()
            },
            onSaveAndSign = {
                showArchiveSavePrompt = null
                onSaveArchiveAndSign(true)
                if (isExiting) onClose()
            },
            onDiscard = {
                showArchiveSavePrompt = null
                onClose()
            }
        )
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text("Unsaved Changes", style = MaterialTheme.typography.titleLarge) },
            text = { Text("Save changes to '${doc.title}' before closing?") },
            confirmButton = {
                Button(onClick = {
                    showDiscardConfirm = false
                    onSave()
                    onClose()
                }) { Text("Save & Close") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        showDiscardConfirm = false
                        onClose()
                    }) { Text("Discard", color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = { showDiscardConfirm = false }) { Text("Cancel") }
                }
            }
        )
    }
}
