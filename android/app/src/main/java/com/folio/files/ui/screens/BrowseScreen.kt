package com.folio.files.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.folio.files.data.db.TagEntity
import com.folio.files.data.preferences.SortField
import com.folio.files.data.preferences.ViewMode
import com.folio.files.data.repository.ApkSectionTab
import com.folio.files.data.repository.DeviceFileItem
import com.folio.files.data.repository.InstalledAppItem
import com.folio.files.data.repository.SmartCategory
import com.folio.files.ui.FileManagerUiState
import com.folio.files.ui.components.InstalledAppIconImage
import com.folio.files.ui.components.PremiumFileIcon
import com.folio.files.ui.components.SquircleIconTile
import com.folio.files.ui.components.VideoThumbnailImage
import com.folio.files.ui.formatBytes
import com.folio.files.ui.formatTimestamp
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.max
import kotlin.math.min

@Composable
fun BrowseScreen(
    state: FileManagerUiState,
    tags: List<TagEntity>,
    onSearchChange: (String) -> Unit,
    onSelectVolume: (Int) -> Unit,
    onSelectCategoryFolder: (String?) -> Unit,
    onSelectApkTab: (ApkSectionTab) -> Unit,
    onLaunchInstalledApp: (InstalledAppItem) -> Unit,
    onAppInfoInstalledApp: (InstalledAppItem) -> Unit,
    onShareInstalledApk: (InstalledAppItem) -> Unit,
    onUninstallInstalledApp: (InstalledAppItem) -> Unit,
    onNavigateUp: () -> Unit,
    onRefresh: () -> Unit,
    onToggleViewMode: () -> Unit,
    onToggleHidden: () -> Unit,
    onSortChange: (SortField) -> Unit,
    onCreateFolder: (String) -> Unit,
    onCreateNote: (String, String) -> Unit,
    onOpenItem: (DeviceFileItem) -> Unit,
    onToggleSelect: (String) -> Unit,
    onSetSelectedPaths: (Set<String>) -> Unit,
    onSelectAllOrClear: () -> Unit,
    onRenameItem: (DeviceFileItem, String) -> Unit,
    onCopyPaths: (List<String>) -> Unit,
    onMovePaths: (List<String>) -> Unit,
    onCompressPaths: (List<String>, String) -> Unit,
    onFavoriteItem: (DeviceFileItem) -> Unit,
    onTagPaths: (List<String>, TagEntity) -> Unit,
    onSecurePaths: (List<String>) -> Unit,
    onDeletePaths: (List<String>) -> Unit,
    onShareItem: (DeviceFileItem) -> Unit,
    onPropertiesItem: (DeviceFileItem) -> Unit
) {
    var showSortMenu by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showNewNoteDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<DeviceFileItem?>(null) }
    var zipTargets by remember { mutableStateOf<List<String>?>(null) }
    var tagTargets by remember { mutableStateOf<List<String>?>(null) }
    var dragSelectMode by remember { mutableStateOf(false) }

    LaunchedEffect(state.selectedPaths.isEmpty()) {
        if (state.selectedPaths.isEmpty()) {
            dragSelectMode = false
        }
    }

    val activeVol = state.volumes.getOrNull(state.currentVolumeIndex)
    val rootPath = activeVol?.rootPath ?: "/storage/emulated/0"
    val relativeSegments = remember(state.currentPath, rootPath) {
        val trimmed = state.currentPath.removePrefix(rootPath).trimStart('/')
        if (trimmed.isEmpty()) emptyList() else trimmed.split('/').filter { it.isNotEmpty() }
    }

    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val latestEntries by rememberUpdatedState(state.entries)
    val latestSelected by rememberUpdatedState(state.selectedPaths)

    Column(modifier = Modifier.fillMaxSize()) {
        // Sleek Pill Search Bar
        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            PillSearchField(
                value = state.searchQuery,
                onValueChange = onSearchChange,
                placeholder = "Search files by name or extension"
            )
        }

        // Clean Breadcrumb & Quick Actions Strip
        if (state.activeCategory != null) {
            val catTitle = state.activeCategory.name.lowercase().replaceFirstChar { it.uppercase() }
            val folderName = state.activeCategoryFolder?.let { File(it).name }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = catTitle,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (folderName == null) FontWeight.SemiBold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelectCategoryFolder(null) }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
                if (folderName != null) {
                    Icon(
                        Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = folderName,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (state.activeCategory == SmartCategory.APK) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val notInstalledSelected = state.apkTab == ApkSectionTab.NOT_INSTALLED
                    val installedSelected = state.apkTab == ApkSectionTab.INSTALLED
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectApkTab(ApkSectionTab.NOT_INSTALLED) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (notInstalledSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            1.dp,
                            if (notInstalledSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Not Installed (.apk)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (notInstalledSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectApkTab(ApkSectionTab.INSTALLED) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (installedSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            1.dp,
                            if (installedSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Installed (${state.installedApps.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (installedSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        } else {
            // Optional SD Card switcher + quick creation actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (state.volumes.size > 1) {
                    state.volumes.forEachIndexed { idx, vol ->
                        val selected = state.currentVolumeIndex == idx
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .height(32.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectVolume(idx) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    if (vol.isRemovable) Icons.Outlined.SdCard else Icons.Outlined.Smartphone,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    vol.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .height(32.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showNewFolderDialog = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Outlined.CreateNewFolder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text("New Folder", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .height(32.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showNewNoteDialog = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Outlined.NoteAdd,
                            contentDescription = null,
                            tint = Color(0xFFF59E0B),
                            modifier = Modifier.size(15.dp)
                        )
                        Text("New Note", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
                    }
                }
            }

            // Inline Trail: Device storage > ...
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    activeVol?.label ?: "Device storage",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (relativeSegments.isEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (relativeSegments.isEmpty()) FontWeight.SemiBold else FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onSelectVolume(state.currentVolumeIndex) }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
                relativeSegments.forEachIndexed { idx, segment ->
                    Icon(
                        Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    val targetPath = "$rootPath/" + relativeSegments.take(idx + 1).joinToString("/")
                    val isLast = idx == relativeSegments.lastIndex
                    Text(
                        segment,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isLast) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                onOpenItem(
                                    DeviceFileItem(
                                        path = targetPath,
                                        name = segment,
                                        isDirectory = true,
                                        sizeBytes = 0L,
                                        modifiedAt = 0L,
                                        mimeType = "inode/directory",
                                        isHidden = segment.startsWith(".")
                                    )
                                )
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }

        // Sleek Summary + Sort + View Mode Bar ("N items in total" | Sort dropdown | View icons)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp)
                .height(36.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (state.isLoading) "Loading..." else "${state.entries.size} ${if (state.entries.size == 1) "item" else "items"} in total",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (relativeSegments.isNotEmpty() || state.activeCategory != null) {
                IconButton(onClick = onNavigateUp, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Outlined.ArrowUpward, contentDescription = "Up", modifier = Modifier.size(18.dp))
                }
            }
            IconButton(onClick = onRefresh, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onToggleHidden, modifier = Modifier.size(32.dp)) {
                Icon(
                    if (state.preferences.showHidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                    contentDescription = "Toggle Hidden",
                    tint = if (state.preferences.showHidden) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            Box {
                val sortLabel = when (state.preferences.sortField) {
                    SortField.NAME -> "Filename"
                    SortField.DATE -> "Date"
                    SortField.SIZE -> "Size"
                    SortField.TYPE -> "Type"
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showSortMenu = true }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = if (state.preferences.sortAscending) Icons.Outlined.ArrowDownward else Icons.Outlined.ArrowUpward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = sortLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                    SortField.entries.forEach { field ->
                        val title = when (field) {
                            SortField.NAME -> "Filename"
                            SortField.DATE -> "Date Modified"
                            SortField.SIZE -> "File Size"
                            SortField.TYPE -> "File Type"
                        }
                        DropdownMenuItem(
                            text = { Text(title) },
                            trailingIcon = {
                                if (state.preferences.sortField == field) {
                                    Icon(
                                        if (state.preferences.sortAscending) Icons.Outlined.ArrowDownward else Icons.Outlined.ArrowUpward,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            },
                            onClick = {
                                showSortMenu = false
                                onSortChange(field)
                            }
                        )
                    }
                }
            }
            IconButton(onClick = onToggleViewMode, modifier = Modifier.size(32.dp)) {
                Icon(
                    if (state.preferences.viewMode == ViewMode.LIST) Icons.Outlined.GridView else Icons.Outlined.ViewList,
                    contentDescription = "Switch View",
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Bulk Selection Action Bar + Drag-Select Toggle + Tagging
        if (state.selectedPaths.isNotEmpty()) {
            val paths = state.selectedPaths.toList()
            Surface(
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${paths.size} selected",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f).padding(start = 6.dp)
                    )
                    IconButton(
                        onClick = { dragSelectMode = !dragSelectMode },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Outlined.TouchApp,
                            contentDescription = "Drag Select",
                            tint = if (dragSelectMode) Color(0xFFFEF08A) else MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    TextButton(
                        onClick = onSelectAllOrClear,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onPrimary)
                    ) { Text("All", style = MaterialTheme.typography.labelMedium) }
                    IconButton(onClick = { tagTargets = paths }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Outlined.BookmarkBorder, contentDescription = "Tag", modifier = Modifier.size(19.dp))
                    }
                    IconButton(onClick = { onCopyPaths(paths) }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(19.dp))
                    }
                    IconButton(onClick = { onMovePaths(paths) }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Outlined.DriveFileMove, contentDescription = "Move", modifier = Modifier.size(19.dp))
                    }
                    IconButton(onClick = { zipTargets = paths }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Outlined.FolderZip, contentDescription = "ZIP", modifier = Modifier.size(19.dp))
                    }
                    IconButton(onClick = { onSecurePaths(paths) }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Outlined.Lock, contentDescription = "Secure", modifier = Modifier.size(19.dp))
                    }
                    IconButton(onClick = { onDeletePaths(paths) }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Outlined.Delete, contentDescription = "Delete", modifier = Modifier.size(19.dp))
                    }
                }
            }
        }

        if (state.activeCategory == SmartCategory.APK && state.apkTab == ApkSectionTab.INSTALLED) {
            val filteredApps = remember(state.installedApps, state.searchQuery) {
                val q = state.searchQuery.trim().lowercase()
                if (q.isEmpty()) state.installedApps
                else state.installedApps.filter {
                    it.appName.lowercase().contains(q) || it.packageName.lowercase().contains(q)
                }
            }
            if (state.loadingInstalledApps && state.installedApps.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (filteredApps.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.Apps, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(36.dp))
                            Text("No installed apps matched", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredApps, key = { it.packageName }) { app ->
                        InstalledAppRow(
                            app = app,
                            onOpen = { onLaunchInstalledApp(app) },
                            onAppInfo = { onAppInfoInstalledApp(app) },
                            onShareApk = { onShareInstalledApk(app) },
                            onUninstall = { onUninstallInstalledApp(app) }
                        )
                    }
                }
            }
        } else if (state.isLoading && state.entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (state.entries.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Outlined.FolderOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp)
                        )
                        Text("No files found", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Files in this location will appear here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (state.preferences.viewMode == ViewMode.GRID) {
            var autoScrollSpeed by remember { mutableFloatStateOf(0f) }
            var dragBaseSelection by remember { mutableStateOf<Set<String>>(emptySet()) }
            var dragAnchorIndex by remember { mutableIntStateOf(-1) }
            var lastDragOffset by remember { mutableStateOf(Offset.Zero) }

            LaunchedEffect(autoScrollSpeed) {
                while (autoScrollSpeed != 0f) {
                    gridState.scrollBy(autoScrollSpeed)
                    val hit = findGridItemIndexAt(gridState, lastDragOffset)
                    if (hit != null && dragAnchorIndex >= 0) {
                        val entries = latestEntries
                        val lo = min(dragAnchorIndex, hit).coerceIn(0, entries.lastIndex)
                        val hi = max(dragAnchorIndex, hit).coerceIn(0, entries.lastIndex)
                        val ranged = (lo..hi).mapNotNull { entries.getOrNull(it)?.path }
                        onSetSelectedPaths(dragBaseSelection + ranged)
                    }
                    delay(16L)
                }
            }

            val dragModifier = Modifier.pointerInput(dragSelectMode) {
                if (dragSelectMode) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            lastDragOffset = offset
                            val hit = findGridItemIndexAt(gridState, offset) ?: return@detectDragGestures
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            dragAnchorIndex = hit
                            dragBaseSelection = latestSelected
                            latestEntries.getOrNull(hit)?.let { item ->
                                onSetSelectedPaths(dragBaseSelection + item.path)
                            }
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            lastDragOffset = change.position
                            val vh = gridState.layoutInfo.viewportSize.height.toFloat()
                            autoScrollSpeed = when {
                                change.position.y < 90f -> -16f
                                change.position.y > vh - 90f -> 16f
                                else -> 0f
                            }
                            val hit = findGridItemIndexAt(gridState, change.position) ?: return@detectDragGestures
                            if (dragAnchorIndex >= 0) {
                                val entries = latestEntries
                                val lo = min(dragAnchorIndex, hit).coerceIn(0, entries.lastIndex)
                                val hi = max(dragAnchorIndex, hit).coerceIn(0, entries.lastIndex)
                                val ranged = (lo..hi).mapNotNull { entries.getOrNull(it)?.path }
                                onSetSelectedPaths(dragBaseSelection + ranged)
                            }
                        },
                        onDragEnd = {
                            autoScrollSpeed = 0f
                            dragAnchorIndex = -1
                        },
                        onDragCancel = {
                            autoScrollSpeed = 0f
                            dragAnchorIndex = -1
                        }
                    )
                } else {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { offset ->
                            lastDragOffset = offset
                            val hit = findGridItemIndexAt(gridState, offset) ?: return@detectDragGesturesAfterLongPress
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            dragAnchorIndex = hit
                            dragBaseSelection = latestSelected
                            latestEntries.getOrNull(hit)?.let { item ->
                                onSetSelectedPaths(dragBaseSelection + item.path)
                            }
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            lastDragOffset = change.position
                            val vh = gridState.layoutInfo.viewportSize.height.toFloat()
                            autoScrollSpeed = when {
                                change.position.y < 90f -> -16f
                                change.position.y > vh - 90f -> 16f
                                else -> 0f
                            }
                            val hit = findGridItemIndexAt(gridState, change.position) ?: return@detectDragGesturesAfterLongPress
                            if (dragAnchorIndex >= 0) {
                                val entries = latestEntries
                                val lo = min(dragAnchorIndex, hit).coerceIn(0, entries.lastIndex)
                                val hi = max(dragAnchorIndex, hit).coerceIn(0, entries.lastIndex)
                                val ranged = (lo..hi).mapNotNull { entries.getOrNull(it)?.path }
                                onSetSelectedPaths(dragBaseSelection + ranged)
                            }
                        },
                        onDragEnd = {
                            autoScrollSpeed = 0f
                            dragAnchorIndex = -1
                        },
                        onDragCancel = {
                            autoScrollSpeed = 0f
                            dragAnchorIndex = -1
                        }
                    )
                }
            }

            LazyVerticalGrid(
                state = gridState,
                userScrollEnabled = !dragSelectMode,
                columns = GridCells.Fixed(state.preferences.gridColumns),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .then(dragModifier)
            ) {
                items(state.entries, key = { it.path }) { item ->
                    GridFileCard(
                        item = item,
                        selected = item.path in state.selectedPaths,
                        selectionMode = state.selectedPaths.isNotEmpty(),
                        onClick = {
                            if (state.selectedPaths.isNotEmpty()) onToggleSelect(item.path)
                            else onOpenItem(item)
                        }
                    )
                }
            }
        } else {
            var autoScrollSpeed by remember { mutableFloatStateOf(0f) }
            var dragBaseSelection by remember { mutableStateOf<Set<String>>(emptySet()) }
            var dragAnchorIndex by remember { mutableIntStateOf(-1) }
            var lastDragOffset by remember { mutableStateOf(Offset.Zero) }

            LaunchedEffect(autoScrollSpeed) {
                while (autoScrollSpeed != 0f) {
                    listState.scrollBy(autoScrollSpeed)
                    val hit = findListItemIndexAt(listState, lastDragOffset.y)
                    if (hit != null && dragAnchorIndex >= 0) {
                        val entries = latestEntries
                        val lo = min(dragAnchorIndex, hit).coerceIn(0, entries.lastIndex)
                        val hi = max(dragAnchorIndex, hit).coerceIn(0, entries.lastIndex)
                        val ranged = (lo..hi).mapNotNull { entries.getOrNull(it)?.path }
                        onSetSelectedPaths(dragBaseSelection + ranged)
                    }
                    delay(16L)
                }
            }

            val listDragModifier = Modifier.pointerInput(dragSelectMode) {
                if (dragSelectMode) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            lastDragOffset = offset
                            val hit = findListItemIndexAt(listState, offset.y) ?: return@detectDragGestures
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            dragAnchorIndex = hit
                            dragBaseSelection = latestSelected
                            latestEntries.getOrNull(hit)?.let { item ->
                                onSetSelectedPaths(dragBaseSelection + item.path)
                            }
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            lastDragOffset = change.position
                            val vh = listState.layoutInfo.viewportSize.height.toFloat()
                            autoScrollSpeed = when {
                                change.position.y < 90f -> -16f
                                change.position.y > vh - 90f -> 16f
                                else -> 0f
                            }
                            val hit = findListItemIndexAt(listState, change.position.y) ?: return@detectDragGestures
                            if (dragAnchorIndex >= 0) {
                                val entries = latestEntries
                                val lo = min(dragAnchorIndex, hit).coerceIn(0, entries.lastIndex)
                                val hi = max(dragAnchorIndex, hit).coerceIn(0, entries.lastIndex)
                                val ranged = (lo..hi).mapNotNull { entries.getOrNull(it)?.path }
                                onSetSelectedPaths(dragBaseSelection + ranged)
                            }
                        },
                        onDragEnd = {
                            autoScrollSpeed = 0f
                            dragAnchorIndex = -1
                        },
                        onDragCancel = {
                            autoScrollSpeed = 0f
                            dragAnchorIndex = -1
                        }
                    )
                } else {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { offset ->
                            lastDragOffset = offset
                            val hit = findListItemIndexAt(listState, offset.y) ?: return@detectDragGesturesAfterLongPress
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            dragAnchorIndex = hit
                            dragBaseSelection = latestSelected
                            latestEntries.getOrNull(hit)?.let { item ->
                                onSetSelectedPaths(dragBaseSelection + item.path)
                            }
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            lastDragOffset = change.position
                            val vh = listState.layoutInfo.viewportSize.height.toFloat()
                            autoScrollSpeed = when {
                                change.position.y < 90f -> -16f
                                change.position.y > vh - 90f -> 16f
                                else -> 0f
                            }
                            val hit = findListItemIndexAt(listState, change.position.y) ?: return@detectDragGesturesAfterLongPress
                            if (dragAnchorIndex >= 0) {
                                val entries = latestEntries
                                val lo = min(dragAnchorIndex, hit).coerceIn(0, entries.lastIndex)
                                val hi = max(dragAnchorIndex, hit).coerceIn(0, entries.lastIndex)
                                val ranged = (lo..hi).mapNotNull { entries.getOrNull(it)?.path }
                                onSetSelectedPaths(dragBaseSelection + ranged)
                            }
                        },
                        onDragEnd = {
                            autoScrollSpeed = 0f
                            dragAnchorIndex = -1
                        },
                        onDragCancel = {
                            autoScrollSpeed = 0f
                            dragAnchorIndex = -1
                        }
                    )
                }
            }

            LazyColumn(
                state = listState,
                userScrollEnabled = !dragSelectMode,
                modifier = Modifier
                    .weight(1f)
                    .then(listDragModifier),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.entries, key = { it.path }) { item ->
                    ListFileRow(
                        item = item,
                        selected = item.path in state.selectedPaths,
                        onClick = {
                            if (state.selectedPaths.isNotEmpty()) onToggleSelect(item.path)
                            else onOpenItem(item)
                        },
                        onRename = { renameTarget = item },
                        onCopy = { onCopyPaths(listOf(item.path)) },
                        onMove = { onMovePaths(listOf(item.path)) },
                        onFavorite = { onFavoriteItem(item) },
                        onTag = { tagTargets = listOf(item.path) },
                        onCompress = { zipTargets = listOf(item.path) },
                        onSecure = { onSecurePaths(listOf(item.path)) },
                        onShare = { onShareItem(item) },
                        onProperties = { onPropertiesItem(item) },
                        onDelete = { onDeletePaths(listOf(item.path)) }
                    )
                }
            }
        }
    }

    if (showNewFolderDialog) {
        TextPromptDialog(
            title = "New Folder",
            label = "Folder name",
            initial = "",
            onDismiss = { showNewFolderDialog = false },
            onConfirm = { name ->
                showNewFolderDialog = false
                onCreateFolder(name)
            }
        )
    }

    if (showNewNoteDialog) {
        NotePromptDialog(
            onDismiss = { showNewNoteDialog = false },
            onConfirm = { name, body ->
                showNewNoteDialog = false
                onCreateNote(name, body)
            }
        )
    }

    renameTarget?.let { target ->
        TextPromptDialog(
            title = "Rename",
            label = "New name",
            initial = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                renameTarget = null
                onRenameItem(target, newName)
            }
        )
    }

    zipTargets?.let { paths ->
        TextPromptDialog(
            title = "Create ZIP Archive",
            label = "Archive name",
            initial = "Archive.zip",
            onDismiss = { zipTargets = null },
            onConfirm = { name ->
                zipTargets = null
                onCompressPaths(paths, name)
            }
        )
    }

    tagTargets?.let { paths ->
        AlertDialog(
            onDismissRequest = { tagTargets = null },
            icon = { Icon(Icons.Outlined.BookmarkBorder, contentDescription = null) },
            title = { Text("Add to Tag") },
            text = {
                if (tags.isEmpty()) {
                    Text(
                        "No tags created yet. Create a tag in the Tags tab first.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        tags.forEach { tag ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        tagTargets = null
                                        onTagPaths(paths, tag)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(Color(tag.colorHex))
                                    )
                                    Text(
                                        text = tag.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (tag.isPinned) {
                                        Icon(
                                            Icons.Outlined.PushPin,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { tagTargets = null }) { Text("Close") }
            }
        )
    }
}

private fun findGridItemIndexAt(gridState: LazyGridState, pos: Offset): Int? {
    val visible = gridState.layoutInfo.visibleItemsInfo
    if (visible.isEmpty()) return null
    val exact = visible.firstOrNull { info ->
        pos.x >= info.offset.x - 10f &&
            pos.x <= info.offset.x + info.size.width + 10f &&
            pos.y >= info.offset.y - 10f &&
            pos.y <= info.offset.y + info.size.height + 10f
    }
    return exact?.index
}

private fun findListItemIndexAt(listState: LazyListState, y: Float): Int? {
    val visible = listState.layoutInfo.visibleItemsInfo
    if (visible.isEmpty()) return null
    val exact = visible.firstOrNull { info ->
        y >= info.offset - 8f && y <= info.offset + info.size + 8f
    }
    return exact?.index
}

private fun isVideoMimeOrExt(item: DeviceFileItem): Boolean {
    if (item.isDirectory) return false
    if (item.mimeType.startsWith("video/")) return true
    return File(item.path).extension.lowercase() in setOf("mp4", "mkv", "webm", "3gp", "mov", "avi", "m4v")
}

private fun isImageMimeOrExt(item: DeviceFileItem): Boolean {
    if (item.isDirectory) return false
    if (item.mimeType.startsWith("image/")) return true
    return File(item.path).extension.lowercase() in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
}

@Composable
private fun FolderCoverPreview(
    previewPath: String,
    isVideo: Boolean,
    contentDescription: String,
    modifier: Modifier,
    badgeSize: Int = 14
) {
    Box(modifier = modifier) {
        if (isVideo) {
            VideoThumbnailImage(
                path = previewPath,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    Icons.Outlined.VideoLibrary,
                    contentDescription = null,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        } else {
            AsyncImage(
                model = File(previewPath),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Surface(
            color = Color.Black.copy(alpha = 0.65f),
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(4.dp)
        ) {
            Icon(
                imageVector = if (isVideo) Icons.Outlined.VideoLibrary else Icons.Outlined.PhotoLibrary,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.padding(3.dp).size(badgeSize.dp)
            )
        }
    }
}

@Composable
private fun GridFileCard(
    item: DeviceFileItem,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when {
                item.isDirectory && item.previewPath != null -> {
                    FolderCoverPreview(
                        previewPath = item.previewPath,
                        isVideo = item.previewIsVideo,
                        contentDescription = item.name,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
                isImageMimeOrExt(item) -> {
                    AsyncImage(
                        model = File(item.path),
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
                isVideoMimeOrExt(item) -> {
                    VideoThumbnailImage(
                        path = item.path,
                        contentDescription = item.name,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(12.dp))
                    ) {
                        PremiumFileIcon(item = item, size = 54.dp)
                    }
                }
                else -> {
                    PremiumFileIcon(item = item, size = 54.dp)
                }
            }
            Text(
                item.name,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.isDirectory && item.itemCount > 0) {
                Text(
                    "${item.itemCount} ${if (item.itemCount == 1) "file" else "files"} · ${formatBytes(item.sizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selectionMode) {
                Icon(
                    if (selected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun ListFileRow(
    item: DeviceFileItem,
    selected: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onFavorite: () -> Unit,
    onTag: () -> Unit,
    onCompress: () -> Unit,
    onSecure: () -> Unit,
    onShare: () -> Unit,
    onProperties: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = {
                when {
                    item.isDirectory && item.previewPath != null -> {
                        FolderCoverPreview(
                            previewPath = item.previewPath,
                            isVideo = item.previewIsVideo,
                            contentDescription = item.name,
                            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)),
                            badgeSize = 11
                        )
                    }
                    isImageMimeOrExt(item) -> {
                        AsyncImage(
                            model = File(item.path),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(12.dp))
                        )
                    }
                    isVideoMimeOrExt(item) -> {
                        VideoThumbnailImage(
                            path = item.path,
                            contentDescription = null,
                            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(12.dp))
                        ) {
                            PremiumFileIcon(item = item, size = 44.dp)
                        }
                    }
                    else -> {
                        PremiumFileIcon(item = item, size = 44.dp)
                    }
                }
            },
            headlineContent = { Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium) },
            supportingContent = {
                val sub = when {
                    item.isDirectory && item.itemCount > 0 ->
                        "${item.itemCount} ${if (item.itemCount == 1) "file" else "files"} · ${formatBytes(item.sizeBytes)}"
                    item.isDirectory ->
                        "Folder · ${formatTimestamp(item.modifiedAt)}"
                    else ->
                        "${formatBytes(item.sizeBytes)} · ${formatTimestamp(item.modifiedAt)}"
                }
                Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            },
            trailingContent = {
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            Icons.Outlined.MoreVert,
                            contentDescription = "More",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Rename") }, onClick = { menuOpen = false; onRename() })
                        DropdownMenuItem(text = { Text("Copy to...") }, onClick = { menuOpen = false; onCopy() })
                        DropdownMenuItem(text = { Text("Move to...") }, onClick = { menuOpen = false; onMove() })
                        DropdownMenuItem(text = { Text("Add to Tag...") }, onClick = { menuOpen = false; onTag() })
                        DropdownMenuItem(text = { Text("Favorite") }, onClick = { menuOpen = false; onFavorite() })
                        DropdownMenuItem(text = { Text("Compress to ZIP") }, onClick = { menuOpen = false; onCompress() })
                        DropdownMenuItem(text = { Text("Move to Secure Folder") }, onClick = { menuOpen = false; onSecure() })
                        if (!item.isDirectory) {
                            DropdownMenuItem(text = { Text("Share") }, onClick = { menuOpen = false; onShare() })
                        }
                        DropdownMenuItem(text = { Text("Properties") }, onClick = { menuOpen = false; onProperties() })
                        DropdownMenuItem(text = { Text("Delete") }, onClick = { menuOpen = false; onDelete() })
                    }
                }
            }
        )
    }
}

@Composable
private fun TextPromptDialog(
    title: String,
    label: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true
            )
        },
        confirmButton = {
            Button(enabled = text.isNotBlank(), onClick = { onConfirm(text.trim()) }) {
                Text("Confirm")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun NotePromptDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    var name by remember { mutableStateOf("Note.txt") }
    var body by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Document") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("File name") }, singleLine = true)
                OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Content") }, minLines = 3)
            }
        },
        confirmButton = {
            Button(enabled = name.isNotBlank(), onClick = { onConfirm(name.trim(), body) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun InstalledAppRow(
    app: InstalledAppItem,
    onOpen: () -> Unit,
    onAppInfo: () -> Unit,
    onShareApk: () -> Unit,
    onUninstall: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen)
    ) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = {
                InstalledAppIconImage(
                    packageName = app.packageName,
                    contentDescription = app.appName,
                    modifier = Modifier.size(46.dp).clip(RoundedCornerShape(13.dp))
                ) {
                    SquircleIconTile(
                        icon = Icons.Outlined.Android,
                        tint = Color(0xFF16A34A),
                        size = 46.dp,
                        iconSize = 26.dp
                    )
                }
            },
            headlineContent = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = app.appName,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "v${app.versionName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            maxLines = 1
                        )
                    }
                }
            },
            supportingContent = {
                Text(
                    text = "${app.packageName} · ${formatBytes(app.sizeBytes)}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            trailingContent = {
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            Icons.Outlined.MoreVert,
                            contentDescription = "App actions",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Open App") }, onClick = { menuOpen = false; onOpen() })
                        DropdownMenuItem(text = { Text("App Info") }, onClick = { menuOpen = false; onAppInfo() })
                        if (app.apkPath.isNotBlank()) {
                            DropdownMenuItem(text = { Text("Share APK") }, onClick = { menuOpen = false; onShareApk() })
                        }
                        if (!app.isSystemApp) {
                            DropdownMenuItem(text = { Text("Uninstall") }, onClick = { menuOpen = false; onUninstall() })
                        }
                    }
                }
            }
        )
    }
}
