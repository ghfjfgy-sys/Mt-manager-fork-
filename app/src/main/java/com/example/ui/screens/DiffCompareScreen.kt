package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.model.DiffReport
import com.example.model.DiffType
import com.example.model.FolderDiffReport
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalDualDexColors

@Composable
fun DiffCompareScreen(
    report: DiffReport,
    onClose: () -> Unit
) {
    val ext = LocalDualDexColors.current
    var changesOnly by remember { mutableStateOf(false) }
    var sideBySide by remember { mutableStateOf(true) }
    val hScroll = rememberScrollState()

    BackHandler(onBack = onClose)

    val displayLines = remember(report.lines, changesOnly) {
        if (changesOnly) report.lines.filter { it.type != DiffType.SAME } else report.lines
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
            IconButton(onClick = onClose, modifier = Modifier.testTag("diff_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_close))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${report.leftTitle}  ↔  ${report.rightTitle}",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("+${report.addedCount}", style = MaterialTheme.typography.labelSmall, color = ext.diffAddedText)
                    Text("-${report.removedCount}", style = MaterialTheme.typography.labelSmall, color = ext.diffRemovedText)
                    Text("=${report.unchangedCount}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = sideBySide,
                onClick = { sideBySide = !sideBySide },
                label = { Text(if (sideBySide) "Dual Window" else "Unified", style = MaterialTheme.typography.labelSmall) }
            )
            FilterChip(
                selected = changesOnly,
                onClick = { changesOnly = !changesOnly },
                label = { Text("Diff Only", style = MaterialTheme.typography.labelSmall) }
            )
        }

        HorizontalDivider(thickness = 0.8.dp, color = ext.borderSubtle)

        if (report.addedCount == 0 && report.removedCount == 0) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Surface(color = ext.apkColor.copy(alpha = 0.14f), shape = RoundedCornerShape(12.dp)) {
                    Text(
                        text = "Files are byte-for-byte identical!",
                        style = MaterialTheme.typography.titleSmall,
                        color = ext.apkColor,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
                    )
                }
            }
        } else if (sideBySide) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ext.activePaneHeader)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(report.leftTitle, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(modifier = Modifier.width(8.dp))
                Text(report.rightTitle, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                items(displayLines) { line ->
                    val leftBg = if (line.type == DiffType.REMOVED) ext.diffRemovedBg else Color.Transparent
                    val rightBg = if (line.type == DiffType.ADDED) ext.diffAddedBg else Color.Transparent
                    val leftText = if (line.type == DiffType.ADDED) "" else line.text
                    val rightText = if (line.type == DiffType.REMOVED) "" else line.text
                    val leftFg = if (line.type == DiffType.REMOVED) ext.diffRemovedText else MaterialTheme.colorScheme.onBackground
                    val rightFg = if (line.type == DiffType.ADDED) ext.diffAddedText else MaterialTheme.colorScheme.onBackground
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.weight(1f).background(leftBg).padding(horizontal = 4.dp, vertical = 2.dp)) {
                            Text(
                                text = line.leftLineNum?.toString()?.padStart(2, ' ') ?: "  ",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 9.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.width(22.dp)
                            )
                            Text(
                                text = leftText,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 10.sp),
                                color = leftFg,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(modifier = Modifier.width(1.dp).background(ext.borderSubtle))
                        Row(modifier = Modifier.weight(1f).background(rightBg).padding(horizontal = 4.dp, vertical = 2.dp)) {
                            Text(
                                text = line.rightLineNum?.toString()?.padStart(2, ' ') ?: "  ",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 9.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.width(22.dp)
                            )
                            Text(
                                text = rightText,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 10.sp),
                                color = rightFg,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .horizontalScroll(hScroll)
            ) {
                items(displayLines) { line ->
                    val bg = when (line.type) {
                        DiffType.ADDED -> ext.diffAddedBg
                        DiffType.REMOVED -> ext.diffRemovedBg
                        DiffType.SAME -> Color.Transparent
                    }
                    val fg = when (line.type) {
                        DiffType.ADDED -> ext.diffAddedText
                        DiffType.REMOVED -> ext.diffRemovedText
                        DiffType.SAME -> MaterialTheme.colorScheme.onBackground
                    }
                    val marker = when (line.type) {
                        DiffType.ADDED -> "+"
                        DiffType.REMOVED -> "-"
                        DiffType.SAME -> " "
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(bg)
                            .padding(vertical = 2.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = line.leftLineNum?.toString()?.padStart(3, ' ') ?: "   ",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.width(30.dp)
                        )
                        Text(
                            text = line.rightLineNum?.toString()?.padStart(3, ' ') ?: "   ",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.width(30.dp)
                        )
                        Text(
                            text = marker,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = JetBrainsMonoFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp
                            ),
                            color = fg,
                            modifier = Modifier.width(16.dp)
                        )
                        Text(
                            text = line.text,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = JetBrainsMonoFont,
                                fontSize = 11.5.sp
                            ),
                            color = fg
                        )
                        Spacer(modifier = Modifier.width(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun FolderDiffScreen(
    report: FolderDiffReport,
    onClose: () -> Unit
) {
    val ext = LocalDualDexColors.current
    var diffOnly by remember { mutableStateOf(false) }
    val filtered = remember(report.items, diffOnly) {
        if (diffOnly) report.items.filter { it.status != "SAME" } else report.items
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
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Folder Comparator", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Text("${report.leftTitle}  ↔  ${report.rightTitle}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FilterChip(
                selected = diffOnly,
                onClick = { diffOnly = !diffOnly },
                label = { Text("Diff Only", style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.padding(end = 8.dp)
            )
        }
        HorizontalDivider(color = ext.borderSubtle)

        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(filtered) { item ->
                val (badge, color) = when (item.status) {
                    "ONLY_LEFT" -> "L ONLY" to ext.diffRemovedText
                    "ONLY_RIGHT" -> "R ONLY" to ext.diffAddedText
                    "DIFFERENT" -> "MODIFIED" to ext.folderColor
                    else -> "SAME" to MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.relativePath, style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "L: ${item.leftSize?.let { FileRepository.formatSize(it) } ?: "—"}  |  R: ${item.rightSize?.let { FileRepository.formatSize(it) } ?: "—"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(color = color.copy(alpha = 0.16f), shape = RoundedCornerShape(4.dp)) {
                            Text(badge, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold), color = color, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    }
                }
            }
        }
    }
}
