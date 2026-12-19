package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SubdirectoryArrowLeft
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FileRepository
import com.example.model.FileCategory
import com.example.model.FileEntry
import com.example.model.PaneSide
import com.example.model.PaneState
import com.example.model.VfsLocation
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalDualDexColors
import kotlin.math.abs

@Composable
fun FilePane(
    pane: PaneState,
    isActive: Boolean,
    isWidePane: Boolean,
    isBookmarked: Boolean,
    onActivate: () -> Unit,
    onEntryTap: (FileEntry) -> Unit,
    onEntryLongPress: (FileEntry) -> Unit,
    onToggleSelect: (FileEntry) -> Unit,
    onSwipeSelect: (FileEntry) -> Unit,
    onHeaderPathClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalDualDexColors.current
    val headerBg = if (isActive) extColors.activePaneHeader else extColors.inactivePaneHeader
    val sideTag = if (pane.side == PaneSide.LEFT) "left" else "right"

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.background)
            .border(width = 0.5.dp, color = extColors.borderSubtle)
            .clickable(onClick = onActivate)
            .testTag("pane_$sideTag")
    ) {

        // Pane Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerBg)
                .clickable {
                    onActivate()
                    onHeaderPathClick()
                }
                .padding(horizontal = 8.dp, vertical = 7.dp)
                .testTag("pane_header_$sideTag"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val badgeText = when (pane.location) {
                is VfsLocation.Archive -> "ZIP"
                is VfsLocation.Saf -> "SAF"
                is VfsLocation.Local -> if (pane.side == PaneSide.LEFT) "L" else "R"
            }
            val badgeColor = when (pane.location) {
                is VfsLocation.Archive -> extColors.archiveColor
                is VfsLocation.Saf -> extColors.apkColor
                is VfsLocation.Local -> if (isActive) extColors.activePaneBorder else MaterialTheme.colorScheme.onSurfaceVariant
            }

            Surface(
                color = badgeColor.copy(alpha = 0.16f),
                shape = RoundedCornerShape(4.dp)
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.Bold
                    ),
                    color = badgeColor,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = pane.location.shortLabel(),
                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.sp),
                        color = if (isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isBookmarked) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = "Bookmarked",
                            tint = extColors.folderColor,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                Text(
                    text = pane.location.displayTitle(),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Sub-status bar showing item count / selection count
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 8.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val realCount = pane.entries.count { !it.isParentLink }
            val dirCount = pane.entries.count { !it.isParentLink && it.isDirectory }
            val fileCount = realCount - dirCount
            Text(
                text = if (pane.isSelectionMode) {
                    "${pane.selectedIds.size} selected"
                } else {
                    "${dirCount}D · ${fileCount}F"
                },
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                color = if (pane.isSelectionMode) extColors.activePaneBorder else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${pane.sortField.name.take(4)}${if (pane.sortAscending) "▲" else "▼"}",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        HorizontalDivider(thickness = 0.5.dp, color = extColors.borderSubtle)

        // Content Area
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                pane.isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                            color = extColors.activePaneBorder
                        )
                    }
                }
                pane.errorMessage != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = pane.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                pane.entries.count { !it.isParentLink } == 0 -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(pane.entries, key = { it.id }) { entry ->
                            FileRowItem(
                                entry = entry,
                                isSelected = false,
                                isSelectionMode = pane.isSelectionMode,
                                isWidePane = isWidePane,
                                onTap = { onEntryTap(entry) },
                                onLongPress = { onEntryLongPress(entry) },
                                onToggleSelect = { onToggleSelect(entry) },
                                onSwipeSelect = { onSwipeSelect(entry) }
                            )
                        }
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 36.dp, horizontal = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Empty folder",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("pane_list_$sideTag"),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        items(pane.entries, key = { it.id }) { entry ->
                            FileRowItem(
                                entry = entry,
                                isSelected = entry.id in pane.selectedIds,
                                isSelectionMode = pane.isSelectionMode,
                                isWidePane = isWidePane,
                                onTap = { onEntryTap(entry) },
                                onLongPress = { onEntryLongPress(entry) },
                                onToggleSelect = { onToggleSelect(entry) },
                                onSwipeSelect = { onSwipeSelect(entry) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRowItem(
    entry: FileEntry,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    isWidePane: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onToggleSelect: () -> Unit,
    onSwipeSelect: () -> Unit
) {
    val extColors = LocalDualDexColors.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val thresholdPx = remember(density) { with(density) { 30.dp.toPx() } }
    val maxSlidePx = remember(density) { with(density) { 26.dp.toPx() } }
    var dragOffsetX by remember(entry.id) { mutableFloatStateOf(0f) }
    var triggeredInGesture by remember(entry.id) { mutableStateOf(false) }

    val (icon, tint) = iconAndColorFor(entry)
    val rowBg = if (isSelected) extColors.selectionBg else Color.Transparent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(rowBg)
            .graphicsLayer {
                translationX = dragOffsetX
            }
            .then(
                if (!entry.isParentLink) {
                    Modifier.pointerInput(entry.id) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                dragOffsetX = 0f
                                triggeredInGesture = false
                            },
                            onDragEnd = {
                                dragOffsetX = 0f
                                triggeredInGesture = false
                            },
                            onDragCancel = {
                                dragOffsetX = 0f
                                triggeredInGesture = false
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                val next = (dragOffsetX + dragAmount).coerceIn(-maxSlidePx, maxSlidePx)
                                dragOffsetX = next
                                if (!triggeredInGesture && abs(dragOffsetX) >= thresholdPx * 0.65f) {
                                    triggeredInGesture = true
                                    change.consume()
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onSwipeSelect()
                                }
                            }
                        )
                    }
                } else Modifier
            )
            .combinedClickable(
                onClick = onTap,
                onLongClick = onLongPress
            )
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Icon acts as quick select tap target (48dp touch height inside row)
        Box(
            modifier = Modifier
                .size(width = 34.dp, height = 44.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable(enabled = !entry.isParentLink) { onToggleSelect() },
            contentAlignment = Alignment.Center
        ) {
            if (isSelectionMode && !entry.isParentLink) {
                Icon(
                    imageVector = if (isSelected) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                    contentDescription = if (isSelected) "Selected" else "Not selected",
                    tint = if (isSelected) extColors.activePaneBorder else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(tint.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = entry.category.name,
                        tint = tint,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(6.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = if (isWidePane) 13.sp else 11.5.sp,
                        fontWeight = if (entry.isDirectory || entry.isParentLink) FontWeight.SemiBold else FontWeight.Normal,
                        lineHeight = 14.sp
                    ),
                    color = if (entry.isHidden && !entry.isParentLink) {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!entry.isParentLink && (entry.category == FileCategory.APK || entry.category == FileCategory.ARCHIVE)) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (entry.category == FileCategory.APK) "APK" else "ZIP",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = tint,
                        modifier = Modifier
                            .background(tint.copy(alpha = 0.15f), RoundedCornerShape(3.dp))
                            .padding(horizontal = 3.dp, vertical = 1.dp)
                    )
                }
            }

            if (!entry.isParentLink) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val primaryMeta = if (entry.isDirectory) {
                        entry.itemCount?.let { "$it items" } ?: "DIR"
                    } else {
                        FileRepository.formatSize(entry.sizeBytes)
                    }
                    Text(
                        text = primaryMeta,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    if (isWidePane) {
                        Text(
                            text = "${entry.octalMode} ${entry.permissions}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                            maxLines = 1
                        )
                    } else if (entry.octalMode.isNotEmpty() || entry.permissions.isNotEmpty()) {
                        Text(
                            text = entry.octalMode.ifEmpty { entry.permissions.take(4) },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
    HorizontalDivider(thickness = 0.5.dp, color = extColors.borderSubtle.copy(alpha = 0.45f))
}

@Composable
fun iconAndColorFor(entry: FileEntry): Pair<ImageVector, Color> {
    val c = LocalDualDexColors.current
    return when (entry.category) {
        FileCategory.PARENT -> Icons.Filled.SubdirectoryArrowLeft to MaterialTheme.colorScheme.onSurfaceVariant
        FileCategory.FOLDER -> Icons.Filled.Folder to c.folderColor
        FileCategory.APK -> Icons.Filled.Android to c.apkColor
        FileCategory.ARCHIVE -> Icons.Filled.FolderZip to c.archiveColor
        FileCategory.CODE -> Icons.Filled.Code to c.codeColor
        FileCategory.TEXT -> Icons.Filled.Description to c.activePaneBorder
        FileCategory.DEX -> Icons.Filled.Memory to c.hexColor
        FileCategory.BINARY -> Icons.Filled.Memory to c.hexColor
        FileCategory.IMAGE -> Icons.Filled.Image to c.imageColor
        FileCategory.AUDIO -> Icons.Filled.AudioFile to c.codeColor
        FileCategory.VIDEO -> Icons.Filled.VideoFile to c.archiveColor
        FileCategory.OTHER -> Icons.AutoMirrored.Filled.InsertDriveFile to MaterialTheme.colorScheme.onSurfaceVariant
    }
}
