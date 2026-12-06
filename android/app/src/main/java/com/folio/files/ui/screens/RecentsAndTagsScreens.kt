package com.folio.files.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.folio.files.data.db.TagEntity
import com.folio.files.data.db.TaggedFileEntity
import com.folio.files.data.repository.DeviceFileItem
import com.folio.files.data.repository.RecentBatch
import com.folio.files.ui.components.PremiumFileIcon
import com.folio.files.ui.components.VideoThumbnailImage
import com.folio.files.ui.formatBytes
import com.folio.files.ui.formatTimestamp
import java.io.File

@Composable
fun RecentsScreen(
    batches: List<RecentBatch>,
    loading: Boolean,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onOpenFile: (DeviceFileItem, List<DeviceFileItem>) -> Unit,
    onOpenFolder: (String) -> Unit,
    onRefresh: () -> Unit
) {
    val q = searchQuery.trim().lowercase()
    val filteredBatches = remember(batches, q) {
        if (q.isEmpty()) batches
        else batches.mapNotNull { batch ->
            val matching = batch.items.filter {
                it.name.lowercase().contains(q) || batch.folderName.lowercase().contains(q)
            }
            if (matching.isEmpty()) null else batch.copy(items = matching)
        }
    }

    val groupedByDay = remember(filteredBatches) {
        filteredBatches.groupBy { it.dateBucket }
    }

    val collapsedDays = remember { mutableStateMapOf<String, Boolean>() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            PillSearchField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = "Search recent photos, APKs, documents..."
            )
        }

        if (loading && batches.isEmpty()) {
            item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        } else if (groupedByDay.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = if (q.isNotEmpty()) "No recent files match \"$searchQuery\"" else "No recent activity yet",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "New photos, downloads, APKs, and documents will appear here grouped by day.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (q.isEmpty()) {
                            TextButton(onClick = onRefresh) { Text("Refresh Timeline") }
                        }
                    }
                }
            }
        } else {
            groupedByDay.forEach { (dayLabel, dayBatches) ->
                val isCollapsed = collapsedDays[dayLabel] == true
                item(key = "header_$dayLabel") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { collapsedDays[dayLabel] = !isCollapsed }
                            .padding(vertical = 4.dp, horizontal = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = dayLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(
                            imageVector = if (isCollapsed) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (!isCollapsed) {
                    items(dayBatches, key = { it.id }) { batch ->
                        RecentBatchCard(
                            batch = batch,
                            onOpenFile = { item -> onOpenFile(item, batch.items) },
                            onOpenFolder = { onOpenFolder(batch.folderPath) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentBatchCard(
    batch: RecentBatch,
    onOpenFile: (DeviceFileItem) -> Unit,
    onOpenFolder: () -> Unit
) {
    val visualItems = remember(batch.items) {
        batch.items.filter { isRecentVisual(it) }
    }
    val nonVisualItems = remember(batch.items) {
        batch.items.filter { !isRecentVisual(it) }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenFolder),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = batch.folderName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = batch.timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    Icons.Outlined.ChevronRight,
                    contentDescription = "Open folder",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            if (visualItems.isNotEmpty()) {
                val previewSlice = visualItems.take(8)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    previewSlice.forEachIndexed { idx, media ->
                        val isLastOverflow = idx == previewSlice.lastIndex && visualItems.size > previewSlice.size
                        Box(
                            modifier = Modifier
                                .size(104.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onOpenFile(media) }
                        ) {
                            if (media.mimeType.startsWith("video/") ||
                                File(media.path).extension.lowercase() in setOf("mp4", "mkv", "webm", "3gp", "mov")
                            ) {
                                VideoThumbnailImage(
                                    path = media.path,
                                    contentDescription = media.name,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    PremiumFileIcon(item = media, size = 48.dp)
                                }
                                Surface(
                                    color = Color.Black.copy(alpha = 0.6f),
                                    shape = CircleShape,
                                    modifier = Modifier.align(Alignment.Center).size(30.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Outlined.PlayArrow,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            } else {
                                AsyncImage(
                                    model = File(media.path),
                                    contentDescription = media.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            if (isLastOverflow) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.55f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "+${visualItems.size - previewSlice.size + 1}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (nonVisualItems.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    nonVisualItems.take(5).forEach { file ->
                        val ext = File(file.path).extension.uppercase()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onOpenFile(file) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            PremiumFileIcon(item = file, size = 44.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${if (ext.isNotEmpty()) "$ext | " else ""}${formatBytes(file.sizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun isRecentVisual(item: DeviceFileItem): Boolean {
    val ext = File(item.path).extension.lowercase()
    return item.mimeType.startsWith("image/") ||
        item.mimeType.startsWith("video/") ||
        ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "mp4", "mkv", "webm", "3gp", "mov")
}

private val TAG_COLOR_OPTIONS = listOf(
    0xFF3B82F6L,
    0xFF10B981L,
    0xFF8B5CF6L,
    0xFFF59E0BL,
    0xFFEF4444L,
    0xFF06B6D4L
)

@Composable
fun TagsScreen(
    tags: List<TagEntity>,
    taggedFiles: List<TaggedFileEntity>,
    selectedTag: TagEntity?,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onSelectTag: (TagEntity?) -> Unit,
    onCreateTag: (String, Long) -> Unit,
    onDeleteTag: (TagEntity) -> Unit,
    onUntagFile: (Long, String) -> Unit,
    onOpenFile: (DeviceFileItem, List<DeviceFileItem>) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }

    if (selectedTag == null) {
        val countsByTag = remember(taggedFiles) {
            taggedFiles.groupingBy { it.tagId }.eachCount()
        }
        val q = searchQuery.trim().lowercase()
        val visibleTags = remember(tags, q) {
            if (q.isEmpty()) tags else tags.filter { it.name.lowercase().contains(q) }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    PillSearchField(
                        value = searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = "Search tags"
                    )
                }

                if (visibleTags.isEmpty()) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("No tags found", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Tap + to create a custom tag and organize important files in one place.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(visibleTags, key = { it.id }) { tag ->
                        val count = countsByTag[tag.id] ?: 0
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onSelectTag(tag) },
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (tag.isPinned) {
                                    Icon(
                                        Icons.Outlined.PushPin,
                                        contentDescription = "Pinned",
                                        tint = Color(tag.colorHex),
                                        modifier = Modifier.size(18.dp)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(Color(tag.colorHex))
                                    )
                                }
                                Text(
                                    text = tag.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = count.toString(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Icon(
                                    Icons.Outlined.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            FloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp)
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "Create Tag")
            }
        }
    } else {
        val tagEntries = remember(taggedFiles, selectedTag) {
            taggedFiles
                .filter { it.tagId == selectedTag.id }
                .mapNotNull { tf ->
                    val f = File(tf.filePath)
                    if (!f.exists()) null
                    else DeviceFileItem(
                        path = f.absolutePath,
                        name = f.name,
                        isDirectory = f.isDirectory,
                        sizeBytes = if (f.isDirectory) 0L else f.length(),
                        modifiedAt = f.lastModified(),
                        mimeType = if (f.isDirectory) "inode/directory" else "*/*",
                        isHidden = f.name.startsWith(".")
                    )
                }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(Color(selectedTag.colorHex))
                        )
                        Text(
                            text = "${tagEntries.size} tagged ${if (tagEntries.size == 1) "item" else "items"}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!selectedTag.isPinned) {
                        TextButton(onClick = { onDeleteTag(selectedTag) }) {
                            Text("Delete Tag", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            if (tagEntries.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "No files tagged \"${selectedTag.name}\" yet",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Open any folder in Device storage and tap 'Add Tag' from a file menu or multi-selection bar.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(tagEntries, key = { it.path }) { item ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onOpenFile(item, tagEntries) },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            leadingContent = { PremiumFileIcon(item = item, size = 42.dp) },
                            headlineContent = {
                                Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                            },
                            supportingContent = {
                                Text(
                                    "${if (item.isDirectory) "Folder" else formatBytes(item.sizeBytes)} · ${formatTimestamp(item.modifiedAt)}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            trailingContent = {
                                IconButton(onClick = { onUntagFile(selectedTag.id, item.path) }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Remove from tag")
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var selectedColor by remember { mutableStateOf(TAG_COLOR_OPTIONS.first()) }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create New Tag") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Tag name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TAG_COLOR_OPTIONS.forEach { colorHex ->
                            Surface(
                                shape = CircleShape,
                                color = Color(colorHex),
                                border = if (selectedColor == colorHex) BorderStroke(2.5.dp, MaterialTheme.colorScheme.onSurface) else null,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable { selectedColor = colorHex }
                            ) {}
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        onCreateTag(name.trim(), selectedColor)
                        showCreateDialog = false
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun PillSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp),
        shape = RoundedCornerShape(23.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                Icons.Outlined.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
            )
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}
