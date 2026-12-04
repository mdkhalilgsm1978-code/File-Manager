package com.folio.files.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.folio.files.data.preferences.SortField
import com.folio.files.data.preferences.ViewMode
import com.folio.files.data.repository.DeviceFileItem
import com.folio.files.ui.FileManagerUiState
import com.folio.files.ui.components.PremiumFileIcon
import com.folio.files.ui.components.VideoThumbnailImage
import com.folio.files.ui.formatBytes
import com.folio.files.ui.formatTimestamp
import java.io.File

@Composable
fun BrowseScreen(
    state: FileManagerUiState,
    onSearchChange: (String) -> Unit,
    onSelectVolume: (Int) -> Unit,
    onSelectCategoryFolder: (String?) -> Unit,
    onNavigateUp: () -> Unit,
    onRefresh: () -> Unit,
    onToggleViewMode: () -> Unit,
    onToggleHidden: () -> Unit,
    onSortChange: (SortField) -> Unit,
    onCreateFolder: (String) -> Unit,
    onCreateNote: (String, String) -> Unit,
    onOpenItem: (DeviceFileItem) -> Unit,
    onToggleSelect: (String) -> Unit,
    onSelectAllOrClear: () -> Unit,
    onRenameItem: (DeviceFileItem, String) -> Unit,
    onCopyPaths: (List<String>) -> Unit,
    onMovePaths: (List<String>) -> Unit,
    onCompressPaths: (List<String>, String) -> Unit,
    onFavoriteItem: (DeviceFileItem) -> Unit,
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

    val activeVol = state.volumes.getOrNull(state.currentVolumeIndex)
    val rootPath = activeVol?.rootPath ?: "/storage/emulated/0"
    val relativeSegments = remember(state.currentPath, rootPath) {
        val trimmed = state.currentPath.removePrefix(rootPath).trimStart('/')
        if (trimmed.isEmpty()) emptyList() else trimmed.split('/').filter { it.isNotEmpty() }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Search Bar
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search files by name or extension...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Mode Header: Smart Category Breadcrumb (with folder grouping) OR Volume Switcher
        if (state.activeCategory != null) {
            val catTitle = state.activeCategory.name.lowercase().replaceFirstChar { it.uppercase() }
            val folderName = state.activeCategoryFolder?.let { File(it).name }
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(
                        onClick = { onSelectCategoryFolder(null) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = catTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (folderName == null) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                    if (folderName != null) {
                        Icon(
                            Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = folderName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                state.volumes.forEachIndexed { idx, vol ->
                    FilterChip(
                        selected = state.currentVolumeIndex == idx,
                        onClick = { onSelectVolume(idx) },
                        label = { Text(vol.label) },
                        leadingIcon = {
                            Icon(
                                if (vol.isRemovable) Icons.Outlined.SdCard else Icons.Outlined.Storage,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
                OutlinedButton(
                    onClick = { showNewFolderDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Outlined.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New Folder", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = { showNewNoteDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Outlined.NoteAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New Note", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // Breadcrumb Trail in normal folder browsing
        if (state.activeCategory == null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TextButton(
                    onClick = { onSelectVolume(state.currentVolumeIndex) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        activeVol?.label ?: "Internal Storage",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (relativeSegments.isEmpty()) FontWeight.Bold else FontWeight.Medium
                    )
                }
                relativeSegments.forEachIndexed { idx, segment ->
                    Icon(
                        Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    val targetPath = "$rootPath/" + relativeSegments.take(idx + 1).joinToString("/")
                    val isLast = idx == relativeSegments.lastIndex
                    TextButton(
                        onClick = {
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
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            segment,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Toolbar Row: Item count + Up/Refresh/Hidden/Sort/View
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (state.isLoading) "Loading..." else "${state.entries.size} ${if (state.entries.size == 1) "item" else "items"}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (relativeSegments.isNotEmpty() || state.activeCategory != null) {
                IconButton(onClick = onNavigateUp) {
                    Icon(Icons.Outlined.ArrowUpward, contentDescription = "Up")
                }
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh")
            }
            IconButton(onClick = onToggleHidden) {
                Icon(
                    if (state.preferences.showHidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                    contentDescription = "Toggle Hidden",
                    tint = if (state.preferences.showHidden) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box {
                IconButton(onClick = { showSortMenu = true }) {
                    Icon(Icons.Outlined.Sort, contentDescription = "Sort")
                }
                DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                    SortField.entries.forEach { field ->
                        DropdownMenuItem(
                            text = { Text(field.name.lowercase().replaceFirstChar { it.uppercase() }) },
                            onClick = {
                                showSortMenu = false
                                onSortChange(field)
                            }
                        )
                    }
                }
            }
            IconButton(onClick = onToggleViewMode) {
                Icon(
                    if (state.preferences.viewMode == ViewMode.LIST) Icons.Outlined.GridView else Icons.Outlined.ViewList,
                    contentDescription = "Switch View"
                )
            }
        }

        // Bulk Selection Action Bar
        if (state.selectedPaths.isNotEmpty()) {
            val paths = state.selectedPaths.toList()
            Surface(
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${paths.size} selected",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onSelectAllOrClear,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onPrimary)
                    ) { Text("All") }
                    IconButton(onClick = { onCopyPaths(paths) }) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy")
                    }
                    IconButton(onClick = { onMovePaths(paths) }) {
                        Icon(Icons.Outlined.DriveFileMove, contentDescription = "Move")
                    }
                    IconButton(onClick = { zipTargets = paths }) {
                        Icon(Icons.Outlined.FolderZip, contentDescription = "ZIP")
                    }
                    IconButton(onClick = { onSecurePaths(paths) }) {
                        Icon(Icons.Outlined.Lock, contentDescription = "Secure")
                    }
                    IconButton(onClick = { onDeletePaths(paths) }) {
                        Icon(Icons.Outlined.Delete, contentDescription = "Delete")
                    }
                }
            }
        }

        if (state.isLoading && state.entries.isEmpty()) {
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
            LazyVerticalGrid(
                columns = GridCells.Fixed(state.preferences.gridColumns),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(state.entries, key = { it.path }) { item ->
                    GridFileCard(
                        item = item,
                        selected = item.path in state.selectedPaths,
                        selectionMode = state.selectedPaths.isNotEmpty(),
                        onClick = {
                            if (state.selectedPaths.isNotEmpty()) onToggleSelect(item.path)
                            else onOpenItem(item)
                        },
                        onLongClick = { onToggleSelect(item.path) }
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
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
                        onLongClick = { onToggleSelect(item.path) },
                        onRename = { renameTarget = item },
                        onCopy = { onCopyPaths(listOf(item.path)) },
                        onMove = { onMovePaths(listOf(item.path)) },
                        onFavorite = { onFavoriteItem(item) },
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridFileCard(
    item: DeviceFileItem,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when {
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
                        PremiumFileIcon(item = item, size = 56.dp)
                    }
                }
                else -> {
                    PremiumFileIcon(item = item, size = 56.dp)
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ListFileRow(
    item: DeviceFileItem,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onFavorite: () -> Unit,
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
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = {
                when {
                    isImageMimeOrExt(item) -> {
                        AsyncImage(
                            model = File(item.path),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                        )
                    }
                    isVideoMimeOrExt(item) -> {
                        VideoThumbnailImage(
                            path = item.path,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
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
                Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            trailingContent = {
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "More")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Rename") }, onClick = { menuOpen = false; onRename() })
                        DropdownMenuItem(text = { Text("Copy to...") }, onClick = { menuOpen = false; onCopy() })
                        DropdownMenuItem(text = { Text("Move to...") }, onClick = { menuOpen = false; onMove() })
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
