package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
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
import com.example.ui.theme.LocalThemeStyle
import com.example.ui.theme.ThemeStyle
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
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
    onRefresh: () -> Unit = {},
    onMountSafForPath: (String) -> Unit = {},
    onRequestShizuku: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val extColors = LocalDualDexColors.current
    val style = LocalThemeStyle.current
    val headerBg = if (isActive) extColors.activePaneHeader else extColors.inactivePaneHeader
    val sideTag = if (pane.side == PaneSide.LEFT) "left" else "right"
    val pullState = rememberPullToRefreshState()
    var triggeredPull by remember(pane.side) { mutableStateOf(false) }

    LaunchedEffect(pane.isLoading) {
        if (!pane.isLoading) triggeredPull = false
    }

    val paneShape = RoundedCornerShape(
        when (style) {
            ThemeStyle.IPHONE_GLASS -> 20.dp
            ThemeStyle.SAMSUNG_ONEUI9 -> 24.dp
            ThemeStyle.MT_MANAGER -> 0.dp
            ThemeStyle.DUALDEX -> 0.dp
        }
    )

    Column(
        modifier = modifier
            .fillMaxHeight()
            .then(
                when (style) {
                    ThemeStyle.IPHONE_GLASS -> Modifier.padding(horizontal = 3.dp, vertical = 2.dp)
                    ThemeStyle.SAMSUNG_ONEUI9 -> Modifier.padding(horizontal = 5.dp, vertical = 3.dp)
                    else -> Modifier
                }
            )
            .clip(paneShape)
            .background(
                when (style) {
                    ThemeStyle.IPHONE_GLASS -> MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
                    ThemeStyle.SAMSUNG_ONEUI9 -> MaterialTheme.colorScheme.surface
                    else -> MaterialTheme.colorScheme.background
                }
            )
            .border(
                width = when {
                    style == ThemeStyle.IPHONE_GLASS -> 1.dp
                    style == ThemeStyle.SAMSUNG_ONEUI9 && isActive -> 1.4.dp
                    style == ThemeStyle.SAMSUNG_ONEUI9 -> 0.8.dp
                    else -> 0.5.dp
                },
                color = when {
                    style == ThemeStyle.IPHONE_GLASS && isActive -> extColors.activePaneBorder.copy(alpha = 0.65f)
                    style == ThemeStyle.IPHONE_GLASS -> MaterialTheme.colorScheme.outline
                    style == ThemeStyle.SAMSUNG_ONEUI9 && isActive -> extColors.activePaneBorder.copy(alpha = 0.72f)
                    style == ThemeStyle.SAMSUNG_ONEUI9 -> extColors.borderSubtle
                    else -> extColors.borderSubtle
                },
                shape = paneShape
            )
            .pointerInput(pane.side) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any { it.pressed && !it.previousPressed }) {
                            onActivate()
                        }
                    }
                }
            }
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
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (style == ThemeStyle.MT_MANAGER) 1.5.dp else 2.dp)
                .background(if (isActive) extColors.activePaneBorder else Color.Transparent)
        )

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

        // Content Area with Pull-to-Refresh
        PullToRefreshBox(
            isRefreshing = triggeredPull && pane.isLoading,
            onRefresh = {
                triggeredPull = true
                onActivate()
                onRefresh()
            },
            state = pullState,
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = pullState,
                    isRefreshing = triggeredPull && pane.isLoading,
                    modifier = Modifier.align(Alignment.TopCenter),
                    containerColor = MaterialTheme.colorScheme.surface,
                    color = extColors.activePaneBorder
                )
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("pane_pull_refresh_$sideTag")
        ) {
            when {
                pane.isLoading && !triggeredPull -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                            color = extColors.activePaneBorder
                        )
                    }
                }
                pane.errorMessage != null -> {
                    val curPath = (pane.location as? VfsLocation.Local)?.path
                    val isRestricted = curPath != null && (
                        pane.errorMessage.contains("Permission denied", ignoreCase = true) ||
                            pane.errorMessage.contains("EACCES", ignoreCase = true)
                        )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = pane.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        if (isRestricted && curPath != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = extColors.apkColor.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .clickable { onMountSafForPath(curPath) }
                                        .testTag("pane_grant_saf_$sideTag")
                                ) {
                                    Text(
                                        text = "Bind SAF",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = extColors.apkColor,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    )
                                }
                                Surface(
                                    color = extColors.activePaneBorder.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .clickable { onRequestShizuku() }
                                        .testTag("pane_connect_shizuku_$sideTag")
                                ) {
                                    Text(
                                        text = "Shizuku",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = extColors.activePaneBorder,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Pull down to retry",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                pane.entries.count { !it.isParentLink } == 0 -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        itemsIndexed(pane.entries, key = { _, it -> it.id }) { idx, entry ->
                            FileRowItem(
                                entry = entry,
                                rowIndex = idx,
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
                        itemsIndexed(pane.entries, key = { _, it -> it.id }) { idx, entry ->
                            FileRowItem(
                                entry = entry,
                                rowIndex = idx,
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
    rowIndex: Int,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    isWidePane: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onToggleSelect: () -> Unit,
    onSwipeSelect: () -> Unit
) {
    val extColors = LocalDualDexColors.current
    val style = LocalThemeStyle.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val thresholdPx = remember(density) { with(density) { 30.dp.toPx() } }
    val maxSlidePx = remember(density) { with(density) { 26.dp.toPx() } }
    var dragOffsetX by remember(entry.id) { mutableFloatStateOf(0f) }
    var triggeredInGesture by remember(entry.id) { mutableStateOf(false) }

    val (icon, tint) = iconAndColorFor(entry)
    val rowBg = if (isSelected) extColors.selectionBg else Color.Transparent
    val rowHeight = when (style) {
        ThemeStyle.SAMSUNG_ONEUI9 -> 54.dp
        ThemeStyle.MT_MANAGER -> 46.dp
        else -> 48.dp
    }
    val iconCorner = when (style) {
        ThemeStyle.MT_MANAGER -> 4.dp
        ThemeStyle.SAMSUNG_ONEUI9 -> 12.dp
        ThemeStyle.IPHONE_GLASS -> 10.dp
        ThemeStyle.DUALDEX -> 6.dp
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(rowHeight)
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
        // Icon acts as quick select tap target (only attach clickable for real items so '..' icon passes tap to row)
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 48.dp)
                .clip(RoundedCornerShape(6.dp))
                .then(
                    if (!entry.isParentLink) {
                        Modifier.clickable { onToggleSelect() }
                    } else {
                        Modifier
                            .clickable { onTap() }
                            .testTag("parent_link_icon")
                    }
                ),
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
                val isLocalApk = !entry.isParentLink && !entry.isDirectory &&
                    !entry.isFromArchive && !entry.isSaf &&
                    entry.name.endsWith(".apk", ignoreCase = true)
                val ctx = LocalContext.current
                var realApkIcon by remember(entry.path, entry.sizeBytes, entry.lastModified) {
                    mutableStateOf<ImageBitmap?>(
                        if (isLocalApk) ApkIconCache.getCached(entry.path, entry.sizeBytes, entry.lastModified) else null
                    )
                }
                if (isLocalApk) {
                    LaunchedEffect(entry.path, entry.sizeBytes, entry.lastModified) {
                        if (realApkIcon == null) {
                            realApkIcon = ApkIconCache.loadApkIcon(ctx, entry.path, entry.sizeBytes, entry.lastModified)
                        }
                    }
                }
                if (realApkIcon != null) {
                    Image(
                        bitmap = realApkIcon!!,
                        contentDescription = entry.name,
                        modifier = Modifier
                            .size(if (style == ThemeStyle.SAMSUNG_ONEUI9) 32.dp else 28.dp)
                            .clip(RoundedCornerShape(iconCorner))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(if (style == ThemeStyle.SAMSUNG_ONEUI9) 32.dp else 28.dp)
                            .clip(RoundedCornerShape(iconCorner))
                            .background(tint.copy(alpha = if (style == ThemeStyle.MT_MANAGER) 0.18f else 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = entry.category.name,
                            tint = tint,
                            modifier = Modifier.size(if (style == ThemeStyle.SAMSUNG_ONEUI9) 18.dp else 17.dp)
                        )
                    }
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
                if (!entry.isParentLink && (entry.category == FileCategory.APK || entry.category == FileCategory.ARCHIVE || FileRepository.isBakFile(entry.name))) {
                    Spacer(modifier = Modifier.width(4.dp))
                    val isBakBadge = FileRepository.isBakFile(entry.name)
                    val badgeTint = if (isBakBadge) extColors.folderColor else tint
                    val badgeLabel = when {
                        isBakBadge -> "BAK"
                        entry.category == FileCategory.APK -> "APK"
                        entry.name.endsWith(".7z", ignoreCase = true) -> "7Z"
                        else -> "ZIP"
                    }
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = badgeTint,
                        modifier = Modifier
                            .background(badgeTint.copy(alpha = 0.15f), RoundedCornerShape(3.dp))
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
    HorizontalDivider(
        modifier = if (style == ThemeStyle.SAMSUNG_ONEUI9) Modifier.padding(start = 52.dp, end = 12.dp) else Modifier,
        thickness = if (style == ThemeStyle.MT_MANAGER) 0.6.dp else 0.5.dp,
        color = extColors.borderSubtle.copy(alpha = if (style == ThemeStyle.MT_MANAGER) 0.65f else 0.45f)
    )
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
