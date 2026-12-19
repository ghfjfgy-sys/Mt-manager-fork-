package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material.icons.filled.ViewStream
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.PaneSide
import com.example.model.SplitMode
import com.example.ui.theme.LocalDualDexColors
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalThemeStyle
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.ThemeStyle

@Composable
fun DualDexTopBar(
    splitMode: SplitMode,
    themeMode: ThemeMode,
    isActiveBookmarked: Boolean,
    pendingCompareName: String?,
    mountIsRw: Boolean,
    rootActive: Boolean,
    shizukuActive: Boolean = false,
    onToggleRw: () -> Unit,
    onOpenDrawer: () -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenSort: () -> Unit,
    onCycleSplit: () -> Unit,
    onRefresh: () -> Unit,
    onClearPendingCompare: () -> Unit
) {
    val ext = LocalDualDexColors.current
    val style = LocalThemeStyle.current

    when (style) {
        ThemeStyle.IPHONE_GLASS -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outline,
                            shape = RoundedCornerShape(24.dp)
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onOpenDrawer,
                            modifier = Modifier.testTag("open_drawer_button")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Menu,
                                    contentDescription = stringResource(R.string.cd_drawer_open),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        // iOS centered title capsule
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "DualDex",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = (-0.2).sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusMiniPill(
                                    label = if (mountIsRw) "RW" else "RO",
                                    tint = if (mountIsRw) ext.apkColor else MaterialTheme.colorScheme.error,
                                    rounded = true,
                                    modifier = Modifier
                                        .clickable(onClick = onToggleRw)
                                        .testTag("rw_toggle_chip")
                                )
                                if (rootActive) {
                                    StatusMiniPill("ROOT", ext.folderColor, rounded = true)
                                } else if (shizukuActive) {
                                    StatusMiniPill("SHZ", ext.apkColor, rounded = true)
                                }
                            }
                        }

                        IconButton(
                            onClick = onToggleBookmark,
                            modifier = Modifier.testTag("bookmark_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (isActiveBookmarked) Icons.Filled.Star else Icons.Filled.StarOutline,
                                contentDescription = stringResource(R.string.cd_bookmark_toggle),
                                tint = if (isActiveBookmarked) ext.folderColor else ext.activePaneBorder,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onOpenSort,
                            modifier = Modifier.testTag("sort_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = stringResource(R.string.cd_sort_menu),
                                tint = ext.activePaneBorder,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onCycleSplit,
                            modifier = Modifier.testTag("split_mode_button")
                        ) {
                            Icon(
                                imageVector = if (splitMode == SplitMode.DUAL) Icons.Filled.VerticalSplit else Icons.Filled.ViewStream,
                                contentDescription = stringResource(R.string.cd_split_view),
                                tint = ext.activePaneBorder,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                if (pendingCompareName != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    PendingCompareBanner(pendingCompareName, onClearPendingCompare, rounded = true)
                }
            }
        }

        ThemeStyle.MT_MANAGER -> {
            val isDarkNow = LocalIsDarkTheme.current
            val barBg = if (isDarkNow) MaterialTheme.colorScheme.surface else Color(0xFF35688B)
            val barFg = if (isDarkNow) MaterialTheme.colorScheme.onSurface else Color.White
            val barAccent = if (isDarkNow) ext.activePaneBorder else Color(0xFFB3E5FC)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(barBg)
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onOpenDrawer,
                        modifier = Modifier.testTag("open_drawer_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Menu,
                            contentDescription = stringResource(R.string.cd_drawer_open),
                            tint = barFg
                        )
                    }

                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "MT · DualDex",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = barFg
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        StatusMiniPill(
                            label = if (mountIsRw) "RW" else "RO",
                            tint = if (mountIsRw) (if (isDarkNow) ext.apkColor else Color(0xFFA5D6A7)) else Color(0xFFFF8A80),
                            rounded = false,
                            modifier = Modifier
                                .clickable(onClick = onToggleRw)
                                .testTag("rw_toggle_chip")
                        )
                        if (rootActive) {
                            Spacer(modifier = Modifier.width(4.dp))
                            StatusMiniPill("ROOT", if (isDarkNow) ext.folderColor else Color(0xFFFFE082), rounded = false)
                        } else if (shizukuActive) {
                            Spacer(modifier = Modifier.width(4.dp))
                            StatusMiniPill("SHZ", if (isDarkNow) ext.apkColor else Color(0xFFA5D6A7), rounded = false)
                        }
                    }

                    // MT Manager classic right icon order: Refresh · Split · Sort · Star
                    IconButton(onClick = onRefresh, modifier = Modifier.testTag("refresh_button")) {
                        Icon(Icons.Filled.Refresh, stringResource(R.string.cd_refresh), tint = barFg, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onCycleSplit, modifier = Modifier.testTag("split_mode_button")) {
                        Icon(
                            if (splitMode == SplitMode.DUAL) Icons.Filled.VerticalSplit else Icons.Filled.ViewStream,
                            stringResource(R.string.cd_split_view),
                            tint = barAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onOpenSort, modifier = Modifier.testTag("sort_button")) {
                        Icon(Icons.AutoMirrored.Filled.Sort, stringResource(R.string.cd_sort_menu), tint = barFg, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onToggleBookmark, modifier = Modifier.testTag("bookmark_toggle_button")) {
                        Icon(
                            if (isActiveBookmarked) Icons.Filled.Star else Icons.Filled.StarOutline,
                            stringResource(R.string.cd_bookmark_toggle),
                            tint = if (isActiveBookmarked) ext.folderColor else barFg.copy(alpha = 0.78f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                if (pendingCompareName != null) {
                    PendingCompareBanner(pendingCompareName, onClearPendingCompare, rounded = false)
                }
                HorizontalDivider(
                    thickness = 0.8.dp,
                    color = if (isDarkNow) ext.borderSubtle else Color(0xFF28516D)
                )
            }
        }

        ThemeStyle.SAMSUNG_ONEUI9 -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onOpenDrawer,
                            modifier = Modifier.testTag("open_drawer_button")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Menu,
                                    contentDescription = stringResource(R.string.cd_drawer_open),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f).padding(start = 6.dp)) {
                            Text(
                                text = "DualDex",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.3).sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusMiniPill(
                                    label = if (mountIsRw) "RW" else "RO",
                                    tint = if (mountIsRw) ext.apkColor else MaterialTheme.colorScheme.error,
                                    rounded = true,
                                    modifier = Modifier
                                        .clickable(onClick = onToggleRw)
                                        .testTag("rw_toggle_chip")
                                )
                                if (rootActive) {
                                    StatusMiniPill("ROOT", ext.folderColor, rounded = true)
                                } else if (shizukuActive) {
                                    StatusMiniPill("SHZ", ext.apkColor, rounded = true)
                                }
                            }
                        }

                        IconButton(onClick = onToggleBookmark, modifier = Modifier.testTag("bookmark_toggle_button")) {
                            Icon(
                                imageVector = if (isActiveBookmarked) Icons.Filled.Star else Icons.Filled.StarOutline,
                                contentDescription = stringResource(R.string.cd_bookmark_toggle),
                                tint = if (isActiveBookmarked) ext.folderColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        IconButton(onClick = onOpenSort, modifier = Modifier.testTag("sort_button")) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = stringResource(R.string.cd_sort_menu),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        IconButton(onClick = onCycleSplit, modifier = Modifier.testTag("split_mode_button")) {
                            Icon(
                                imageVector = if (splitMode == SplitMode.DUAL) Icons.Filled.VerticalSplit else Icons.Filled.ViewStream,
                                contentDescription = stringResource(R.string.cd_split_view),
                                tint = ext.activePaneBorder,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
                if (pendingCompareName != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    PendingCompareBanner(pendingCompareName, onClearPendingCompare, rounded = true)
                }
            }
        }

        ThemeStyle.DUALDEX -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onOpenDrawer,
                        modifier = Modifier.testTag("open_drawer_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Menu,
                            contentDescription = stringResource(R.string.cd_drawer_open),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "DualDex",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            StatusMiniPill(
                                label = if (mountIsRw) "RW" else "RO",
                                tint = if (mountIsRw) ext.apkColor else MaterialTheme.colorScheme.error,
                                rounded = false,
                                modifier = Modifier
                                    .clickable(onClick = onToggleRw)
                                    .testTag("rw_toggle_chip")
                            )
                            if (rootActive) {
                                Spacer(modifier = Modifier.width(4.dp))
                                StatusMiniPill("ROOT", ext.folderColor, rounded = false)
                            } else if (shizukuActive) {
                                Spacer(modifier = Modifier.width(4.dp))
                                StatusMiniPill("SHZ", ext.apkColor, rounded = false)
                            }
                        }
                    }

                    IconButton(onClick = onToggleBookmark, modifier = Modifier.testTag("bookmark_toggle_button")) {
                        Icon(
                            imageVector = if (isActiveBookmarked) Icons.Filled.Star else Icons.Filled.StarOutline,
                            contentDescription = stringResource(R.string.cd_bookmark_toggle),
                            tint = if (isActiveBookmarked) ext.folderColor else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    IconButton(onClick = onOpenSort, modifier = Modifier.testTag("sort_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Sort,
                            contentDescription = stringResource(R.string.cd_sort_menu),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    IconButton(onClick = onCycleSplit, modifier = Modifier.testTag("split_mode_button")) {
                        Icon(
                            imageVector = if (splitMode == SplitMode.DUAL) Icons.Filled.VerticalSplit else Icons.Filled.ViewStream,
                            contentDescription = stringResource(R.string.cd_split_view),
                            tint = ext.activePaneBorder,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    IconButton(onClick = onRefresh, modifier = Modifier.testTag("refresh_button")) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.cd_refresh),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }

                if (pendingCompareName != null) {
                    PendingCompareBanner(pendingCompareName, onClearPendingCompare, rounded = false)
                }

                HorizontalDivider(thickness = 0.8.dp, color = ext.borderSubtle)
            }
        }
    }
}

@Composable
private fun StatusMiniPill(
    label: String,
    tint: Color,
    rounded: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        color = tint.copy(alpha = 0.16f),
        shape = RoundedCornerShape(if (rounded) 10.dp else 4.dp),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold
            ),
            color = tint,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
        )
    }
}

@Composable
private fun PendingCompareBanner(
    pendingCompareName: String,
    onClearPendingCompare: () -> Unit,
    rounded: Boolean
) {
    val ext = LocalDualDexColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(if (rounded) 14.dp else 0.dp))
            .background(ext.codeColor.copy(alpha = 0.16f))
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.CompareArrows,
            contentDescription = null,
            tint = ext.codeColor,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "Compare base: $pendingCompareName — select 2nd file",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onClearPendingCompare) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.cd_close),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun DualDexBottomBar(
    activePane: PaneSide,
    selectionCount: Int,
    onCopyOpposite: () -> Unit,
    onMoveOpposite: () -> Unit,
    onNewItem: () -> Unit,
    onSearch: () -> Unit,
    onTools: () -> Unit,
    onCompress: () -> Unit,
    onDelete: () -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit
) {
    val ext = LocalDualDexColors.current
    val style = LocalThemeStyle.current
    val arrowIcon = if (activePane == PaneSide.LEFT) {
        Icons.AutoMirrored.Filled.ArrowForward
    } else {
        Icons.AutoMirrored.Filled.ArrowBack
    }
    val dirLabel = if (activePane == PaneSide.LEFT) "→" else "←"

    val barActions: @Composable () -> Unit = {
        if (selectionCount > 0) {
            val rowModifier = Modifier.fillMaxWidth()
            Row(
                modifier = rowModifier.height(if (style == ThemeStyle.MT_MANAGER) 52.dp else 58.dp).padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BottomActionButton(Icons.Filled.FileCopy, "Copy $dirLabel", ext.activePaneBorder, "action_copy", onCopyOpposite, Modifier.weight(1f), style)
                BottomActionButton(Icons.Filled.DriveFileMove, "Move $dirLabel", ext.folderColor, "action_move", onMoveOpposite, Modifier.weight(1f), style)
                BottomActionButton(Icons.Filled.Delete, "Delete", MaterialTheme.colorScheme.error, "action_delete", onDelete, Modifier.weight(1f), style)
                BottomActionButton(Icons.Filled.FolderZip, "Zip", ext.archiveColor, "action_zip", onCompress, Modifier.weight(1f), style)
                BottomActionButton(Icons.Filled.SelectAll, "All", MaterialTheme.colorScheme.onSurface, "action_select_all", onSelectAll, Modifier.weight(1f), style)
                BottomActionButton(Icons.Filled.Close, "Done($selectionCount)", MaterialTheme.colorScheme.onSurfaceVariant, "action_clear_selection", onClearSelection, Modifier.weight(1f), style)
            }
        } else {
            // Reorder button positions authentically per theme style!
            Row(
                modifier = Modifier.fillMaxWidth().height(if (style == ThemeStyle.MT_MANAGER) 52.dp else 58.dp).padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (style) {
                    ThemeStyle.MT_MANAGER -> {
                        // Classic MT Manager clean 5-button toolbar (Menu/Tools · Search · Copy→ · New · Diff)
                        BottomActionButton(Icons.Filled.Build, "TOOLS", MaterialTheme.colorScheme.onSurfaceVariant, "bar_tools_button", onTools, Modifier.weight(1f), style)
                        BottomActionButton(Icons.Filled.Search, "FIND", MaterialTheme.colorScheme.onSurfaceVariant, "bar_search_button", onSearch, Modifier.weight(1f), style)
                        BottomActionButton(arrowIcon, "COPY $dirLabel", ext.activePaneBorder, "bar_copy_hint", onCopyOpposite, Modifier.weight(1f), style)
                        BottomActionButton(Icons.Filled.Add, "NEW", ext.apkColor, "bar_new_button", onNewItem, Modifier.weight(1f), style)
                        BottomActionButton(Icons.AutoMirrored.Filled.CompareArrows, "DIFF", ext.codeColor, "bar_diff_button", onMoveOpposite, Modifier.weight(1f), style)
                    }
                    ThemeStyle.IPHONE_GLASS -> {
                        // iOS ergonomic floating dock order: Search · Diff · Copy (center highlight) · New · Tools
                        BottomActionButton(Icons.Filled.Search, "Search", MaterialTheme.colorScheme.onSurface, "bar_search_button", onSearch, Modifier.weight(1f), style)
                        BottomActionButton(Icons.AutoMirrored.Filled.CompareArrows, "Diff", ext.codeColor, "bar_diff_button", onMoveOpposite, Modifier.weight(1f), style)
                        BottomActionButton(arrowIcon, "Copy $dirLabel", ext.activePaneBorder, "bar_copy_hint", onCopyOpposite, Modifier.weight(1f), style, highlighted = true)
                        BottomActionButton(Icons.Filled.Add, "New", ext.apkColor, "bar_new_button", onNewItem, Modifier.weight(1f), style)
                        BottomActionButton(Icons.Filled.Build, "Tools", ext.folderColor, "bar_tools_button", onTools, Modifier.weight(1f), style)
                    }
                    ThemeStyle.SAMSUNG_ONEUI9 -> {
                        // One UI 9 squircle pill dock order: Tools · Search · Copy (capsule) · New · Diff
                        BottomActionButton(Icons.Filled.Build, "Tools", ext.folderColor, "bar_tools_button", onTools, Modifier.weight(1f), style)
                        BottomActionButton(Icons.Filled.Search, "Search", MaterialTheme.colorScheme.onSurface, "bar_search_button", onSearch, Modifier.weight(1f), style)
                        BottomActionButton(arrowIcon, "Copy $dirLabel", ext.activePaneBorder, "bar_copy_hint", onCopyOpposite, Modifier.weight(1f), style, highlighted = true)
                        BottomActionButton(Icons.Filled.Add, "New", ext.apkColor, "bar_new_button", onNewItem, Modifier.weight(1f), style)
                        BottomActionButton(Icons.AutoMirrored.Filled.CompareArrows, "Diff", ext.codeColor, "bar_diff_button", onMoveOpposite, Modifier.weight(1f), style)
                    }
                    ThemeStyle.DUALDEX -> {
                        BottomActionButton(arrowIcon, "Copy $dirLabel", ext.activePaneBorder, "bar_copy_hint", onCopyOpposite, Modifier.weight(1f), style)
                        BottomActionButton(Icons.Filled.Search, "Search", MaterialTheme.colorScheme.onSurface, "bar_search_button", onSearch, Modifier.weight(1f), style)
                        BottomActionButton(Icons.Filled.Add, "New", ext.apkColor, "bar_new_button", onNewItem, Modifier.weight(1f), style)
                        BottomActionButton(Icons.AutoMirrored.Filled.CompareArrows, "Diff", ext.codeColor, "bar_diff_button", onMoveOpposite, Modifier.weight(1f), style)
                        BottomActionButton(Icons.Filled.Build, "Tools", ext.folderColor, "bar_tools_button", onTools, Modifier.weight(1f), style)
                    }
                }
            }
        }
    }

    when (style) {
        ThemeStyle.IPHONE_GLASS -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(30.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outline,
                            shape = RoundedCornerShape(30.dp)
                        )
                ) {
                    barActions()
                }
            }
        }
        ThemeStyle.SAMSUNG_ONEUI9 -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(28.dp),
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 0.8.dp,
                            color = ext.borderSubtle,
                            shape = RoundedCornerShape(28.dp)
                        )
                ) {
                    barActions()
                }
            }
        }
        else -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .navigationBarsPadding()
            ) {
                HorizontalDivider(
                    thickness = 0.8.dp,
                    color = ext.borderSubtle
                )
                barActions()
            }
        }
    }
}

@Composable
private fun BottomActionButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ThemeStyle = ThemeStyle.DUALDEX,
    highlighted: Boolean = false
) {
    val clipShape = when (style) {
        ThemeStyle.IPHONE_GLASS -> RoundedCornerShape(22.dp)
        ThemeStyle.SAMSUNG_ONEUI9 -> RoundedCornerShape(20.dp)
        ThemeStyle.MT_MANAGER -> RoundedCornerShape(2.dp)
        ThemeStyle.DUALDEX -> RoundedCornerShape(6.dp)
    }
    Column(
        modifier = modifier
            .height(if (style == ThemeStyle.MT_MANAGER) 48.dp else 54.dp)
            .clip(clipShape)
            .clickable(onClick = onClick)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (highlighted) {
            val pillShape = when (style) {
                ThemeStyle.MT_MANAGER -> RoundedCornerShape(3.dp)
                ThemeStyle.SAMSUNG_ONEUI9 -> RoundedCornerShape(14.dp)
                else -> CircleShape
            }
            Box(
                modifier = Modifier
                    .then(
                        if (style == ThemeStyle.SAMSUNG_ONEUI9) Modifier.width(42.dp).height(28.dp)
                        else Modifier.size(30.dp)
                    )
                    .clip(pillShape)
                    .background(tint.copy(alpha = if (style == ThemeStyle.SAMSUNG_ONEUI9) 0.20f else 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, label, tint = tint, modifier = Modifier.size(18.dp))
            }
        } else {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(if (style == ThemeStyle.MT_MANAGER) 18.dp else 20.dp)
            )
        }
        Spacer(modifier = Modifier.height(if (style == ThemeStyle.MT_MANAGER) 2.dp else 3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = if (style == ThemeStyle.MT_MANAGER) 8.5.sp else 9.5.sp,
                fontWeight = if (style == ThemeStyle.MT_MANAGER || highlighted) FontWeight.Bold else FontWeight.Medium,
                letterSpacing = if (style == ThemeStyle.MT_MANAGER) 0.4.sp else 0.sp
            ),
            color = if (highlighted) tint else MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}
