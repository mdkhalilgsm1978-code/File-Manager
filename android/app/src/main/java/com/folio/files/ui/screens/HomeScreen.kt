package com.folio.files.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folio.files.data.db.RecentHistoryEntity
import com.folio.files.data.repository.DeviceFileItem
import com.folio.files.data.repository.SmartCategory
import com.folio.files.data.repository.StorageVolumeInfo
import com.folio.files.ui.formatBytes
import com.folio.files.ui.formatTimestamp
import java.io.File

private data class CategoryTile(
    val category: SmartCategory,
    val label: String,
    val icon: ImageVector
)

private val SMART_CATEGORIES = listOf(
    CategoryTile(SmartCategory.IMAGES, "Images", Icons.Outlined.Image),
    CategoryTile(SmartCategory.VIDEOS, "Videos", Icons.Outlined.VideoLibrary),
    CategoryTile(SmartCategory.AUDIO, "Audio & Music", Icons.Outlined.AudioFile),
    CategoryTile(SmartCategory.DOCUMENTS, "Documents", Icons.Outlined.Description),
    CategoryTile(SmartCategory.DOWNLOADS, "Downloads", Icons.Outlined.Download),
    CategoryTile(SmartCategory.APK, "APK Files", Icons.Outlined.Android),
    CategoryTile(SmartCategory.ARCHIVES, "ZIP & Archives", Icons.Outlined.FolderZip),
    CategoryTile(SmartCategory.RECENT, "Recently Added", Icons.Outlined.Schedule),
    CategoryTile(SmartCategory.LARGE, "Large Files", Icons.Outlined.Storage),
    CategoryTile(SmartCategory.FAVORITES, "Favorites", Icons.Outlined.Favorite)
)

@Composable
fun HomeScreen(
    volumes: List<StorageVolumeInfo>,
    recents: List<RecentHistoryEntity>,
    hasStoragePermission: Boolean,
    onRequestPermission: () -> Unit,
    onOpenVolume: (Int) -> Unit,
    onOpenCategory: (SmartCategory) -> Unit,
    onOpenAnalyzer: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenRecent: (DeviceFileItem) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (!hasStoragePermission) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            "Storage Permission Required",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Grant file access to browse internal storage, SD card, and smart media categories.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Button(onClick = onRequestPermission) {
                            Text("Grant Storage Access")
                        }
                    }
                }
            }
        }

        item {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenSearch),
                shape = RoundedCornerShape(18.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Outlined.Search, contentDescription = null)
                    Text(
                        "Search files, folders, or extensions...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Storage Volumes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = onOpenAnalyzer) { Text("Analyze") }
            }
        }

        items(volumes.size) { index ->
            val vol = volumes[index]
            val used = (vol.totalBytes - vol.freeBytes).coerceAtLeast(0L)
            val progress = if (vol.totalBytes > 0L) (used.toFloat() / vol.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
            ElevatedCard(
                modifier = Modifier.fillMaxWidth().clickable { onOpenVolume(index) },
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(
                            if (vol.isRemovable) Icons.Outlined.SdCard else Icons.Outlined.Storage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(vol.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${formatBytes(used)} used of ${formatBytes(vol.totalBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(6.dp)
                    )
                }
            }
        }

        item {
            Text("Categories", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SMART_CATEGORIES.chunked(2).forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { tile ->
                            ElevatedCard(
                                modifier = Modifier.weight(1f).clickable { onOpenCategory(tile.category) },
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(tile.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text(
                                        tile.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Text("Recently Accessed", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }

        if (recents.isEmpty()) {
            item {
                Text(
                    "Files you open will appear here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(recents.take(8)) { recent ->
                ListItem(
                    headlineContent = { Text(recent.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Text("${formatBytes(recent.sizeBytes)} · ${formatTimestamp(recent.accessedAt)}")
                    },
                    leadingContent = { Icon(Icons.Outlined.Description, contentDescription = null) },
                    modifier = Modifier.clickable {
                        val f = File(recent.path)
                        if (f.exists()) {
                            onOpenRecent(
                                DeviceFileItem(
                                    path = f.absolutePath,
                                    name = f.name,
                                    isDirectory = f.isDirectory,
                                    sizeBytes = recent.sizeBytes,
                                    modifiedAt = f.lastModified(),
                                    mimeType = recent.mimeType,
                                    isHidden = f.name.startsWith(".")
                                )
                            )
                        }
                    }
                )
            }
        }
    }
}
