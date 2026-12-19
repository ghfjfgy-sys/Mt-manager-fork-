package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.LightMode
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
import com.example.ui.theme.ThemeMode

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
                    Surface(
                        color = (if (mountIsRw) ext.apkColor else MaterialTheme.colorScheme.error).copy(alpha = 0.16f),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .clickable(onClick = onToggleRw)
                            .testTag("rw_toggle_chip")
                    ) {
                        Text(
                            text = if (mountIsRw) "RW" else "RO",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (mountIsRw) ext.apkColor else MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                    if (rootActive) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Surface(
                            color = ext.folderColor.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = "ROOT",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = ext.folderColor,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    } else if (shizukuActive) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Surface(
                            color = ext.apkColor.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = "SHZ",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = ext.apkColor,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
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
                    tint = if (isActiveBookmarked) ext.folderColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp)
                )
            }

            IconButton(
                onClick = onOpenSort,
                modifier = Modifier.testTag("sort_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Sort,
                    contentDescription = stringResource(R.string.cd_sort_menu),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp)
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
                    modifier = Modifier.size(21.dp)
                )
            }

            IconButton(
                onClick = onRefresh,
                modifier = Modifier.testTag("refresh_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.cd_refresh),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp)
                )
            }
        }

        if (pendingCompareName != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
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

        HorizontalDivider(thickness = 0.8.dp, color = ext.borderSubtle)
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
    val arrowIcon = if (activePane == PaneSide.LEFT) {
        Icons.AutoMirrored.Filled.ArrowForward
    } else {
        Icons.AutoMirrored.Filled.ArrowBack
    }
    val dirLabel = if (activePane == PaneSide.LEFT) "→" else "←"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(thickness = 0.8.dp, color = ext.borderSubtle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionCount > 0) {
                BottomActionButton(
                    icon = Icons.Filled.FileCopy,
                    label = "Copy $dirLabel",
                    tint = ext.activePaneBorder,
                    tag = "action_copy",
                    onClick = onCopyOpposite,
                    modifier = Modifier.weight(1f)
                )
                BottomActionButton(
                    icon = Icons.Filled.DriveFileMove,
                    label = "Move $dirLabel",
                    tint = ext.folderColor,
                    tag = "action_move",
                    onClick = onMoveOpposite,
                    modifier = Modifier.weight(1f)
                )
                BottomActionButton(
                    icon = Icons.Filled.Delete,
                    label = "Delete",
                    tint = MaterialTheme.colorScheme.error,
                    tag = "action_delete",
                    onClick = onDelete,
                    modifier = Modifier.weight(1f)
                )
                BottomActionButton(
                    icon = Icons.Filled.FolderZip,
                    label = "Zip",
                    tint = ext.archiveColor,
                    tag = "action_zip",
                    onClick = onCompress,
                    modifier = Modifier.weight(1f)
                )
                BottomActionButton(
                    icon = Icons.Filled.SelectAll,
                    label = "All",
                    tint = MaterialTheme.colorScheme.onSurface,
                    tag = "action_select_all",
                    onClick = onSelectAll,
                    modifier = Modifier.weight(1f)
                )
                BottomActionButton(
                    icon = Icons.Filled.Close,
                    label = "Done($selectionCount)",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    tag = "action_clear_selection",
                    onClick = onClearSelection,
                    modifier = Modifier.weight(1f)
                )
            } else {
                BottomActionButton(
                    icon = arrowIcon,
                    label = "Copy $dirLabel",
                    tint = ext.activePaneBorder,
                    tag = "bar_copy_hint",
                    onClick = onCopyOpposite,
                    modifier = Modifier.weight(1f)
                )
                BottomActionButton(
                    icon = Icons.Filled.Search,
                    label = "Search",
                    tint = MaterialTheme.colorScheme.onSurface,
                    tag = "bar_search_button",
                    onClick = onSearch,
                    modifier = Modifier.weight(1f)
                )
                BottomActionButton(
                    icon = Icons.Filled.Add,
                    label = "New",
                    tint = ext.apkColor,
                    tag = "bar_new_button",
                    onClick = onNewItem,
                    modifier = Modifier.weight(1f)
                )
                BottomActionButton(
                    icon = Icons.AutoMirrored.Filled.CompareArrows,
                    label = "Diff",
                    tint = ext.codeColor,
                    tag = "bar_diff_button",
                    onClick = onMoveOpposite,
                    modifier = Modifier.weight(1f)
                )
                BottomActionButton(
                    icon = Icons.Filled.Build,
                    label = "Tools",
                    tint = ext.folderColor,
                    tag = "bar_tools_button",
                    onClick = onTools,
                    modifier = Modifier.weight(1f)
                )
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
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(54.dp)
            .clickable(onClick = onClick)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}
