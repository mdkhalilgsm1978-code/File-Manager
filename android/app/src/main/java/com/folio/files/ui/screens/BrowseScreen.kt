package com.folio.files.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.folio.files.data.preferences.SortField
import com.folio.files.data.preferences.ViewMode
import com.folio.files.data.repository.DeviceFileItem
import com.folio.files.data.repository.SmartCategory
import com.folio.files.data.repository.StorageVolumeInfo
import com.folio.files.ui.FileManagerUiState
import com.folio.files.ui.formatBytes
import com.folio.files.ui.formatTimestamp
import java.io.File

@Composable
fun BrowseScreen(
    state: FileManagerUiState,
    onSearchChange: (String) -> Unit,
    onSelectVolume: (Int) -> Unit,
    onClearCategory: () -> Unit,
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

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Search current storage...") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (state.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Clear")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        )

        // Volume Switcher or Category Pill
        if (state.activeCategory != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = state.activeCategory.name.lowercase().replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                TextButton(onClick = onClearCategory) { Text("Browse Folders") }
            }
        } else if (state.volumes.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.volumes.forEachIndexed { idx, vol ->
                    FilterChip(
                        selected = state.currentVolumeIndex == idx,
                        onClick = { onSelectVolume(idx) },
                        label = { Text(vol.label) }
                    )
                }
            }
        }

        // Action & Toolbar row
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onNavigateUp) {
                Icon(Icons.Outlined.ArrowUpward, contentDescription = "Up")
            }
            Text(
                text = if (state.activeCategory == null) state.currentPath else "${state.entries.size} items",
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onRefresh) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh")
            }
            IconButton(onClick = { showNewFolderDialog = true }) {
                Icon(Icons.Outlined.CreateNewFolder, contentDescription = "New Folder")
            }
            IconButton(onClick = { showNewNoteDialog = true }) {
                Icon(Icons.Outlined.NoteAdd, contentDescription = "New Note")
            }
            IconButton(onClick = onToggleHidden) {
                Icon(
                    if (state.preferences.showHidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                    contentDescription = "Toggle Hidden"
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
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${paths.size} selected",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onSelectAllOrClear) { Text("All") }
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
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No files found", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else if (state.preferences.viewMode == ViewMode.GRID) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(state.preferences.gridColumns),
                contentPadding = PaddingValues(12.dp),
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
            LazyColumn(modifier = Modifier.weight(1f)) {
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridFileCard(
    item: DeviceFileItem,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (item.mimeType.startsWith("image/")) {
                AsyncImage(
                    model = File(item.path),
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp))
                )
            } else {
                Icon(
                    if (item.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Description,
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                item.name,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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

    ListItem(
        colors = ListItemDefaults.colors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.surface
        ),
        leadingContent = {
            if (item.mimeType.startsWith("image/")) {
                AsyncImage(
                    model = File(item.path),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(42.dp).clip(RoundedCornerShape(10.dp))
                )
            } else {
                Icon(
                    if (item.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Description,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        },
        headlineContent = { Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            val sizeText = if (item.isDirectory) "Folder" else formatBytes(item.sizeBytes)
            Text("$sizeText · ${formatTimestamp(item.modifiedAt)}", maxLines = 1)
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
                    if (!item.isDirectory) {
                        DropdownMenuItem(text = { Text("Move to Secure Folder") }, onClick = { menuOpen = false; onSecure() })
                        DropdownMenuItem(text = { Text("Share") }, onClick = { menuOpen = false; onShare() })
                    }
                    DropdownMenuItem(text = { Text("Properties") }, onClick = { menuOpen = false; onProperties() })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { menuOpen = false; onDelete() })
                }
            }
        },
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    )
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
