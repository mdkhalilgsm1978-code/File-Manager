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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folio.files.data.db.RecentHistoryEntity
import com.folio.files.data.repository.DeviceFileItem
import com.folio.files.data.repository.SmartCategory
import com.folio.files.data.repository.StorageVolumeInfo
import com.folio.files.ui.components.*
import com.folio.files.ui.formatBytes
import com.folio.files.ui.formatTimestamp
import java.io.File

private data class CategoryTile(
    val category: SmartCategory,
    val label: String,
    val icon: ImageVector,
    val tint: Color
)

private val SMART_CATEGORY_TILES = listOf(
    CategoryTile(SmartCategory.IMAGES, "Images", Icons.Outlined.Image, Color(0xFF7E22CE)),
    CategoryTile(SmartCategory.AUDIO, "Audio", Icons.Outlined.MusicNote, Color(0xFF0D9488)),
    CategoryTile(SmartCategory.VIDEOS, "Videos", Icons.Outlined.Movie, Color(0xFFDC2626)),
    CategoryTile(SmartCategory.DOCUMENTS, "Documents", Icons.Outlined.Notes, Color(0xFF2563EB)),
    CategoryTile(SmartCategory.APK, "Apps", Icons.Outlined.Android, Color(0xFF84CC16)),
    CategoryTile(SmartCategory.RECENT, "New files", Icons.Outlined.Schedule, Color(0xFF64748B)),
    CategoryTile(SmartCategory.ARCHIVES, "Archives", Icons.Outlined.FolderZip, Color(0xFFD97706)),
    CategoryTile(SmartCategory.LARGE, "Large files", Icons.Outlined.Storage, Color(0xFFEA580C)),
    CategoryTile(SmartCategory.FAVORITES, "Favorites", Icons.Outlined.Favorite, Color(0xFFE11D48))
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
    val primaryVol = volumes.firstOrNull()
    val usedBytes = primaryVol?.let { (it.totalBytes - it.freeBytes).coerceAtLeast(0L) } ?: 0L
    val totalBytes = primaryVol?.totalBytes ?: 0L
    val usedPct = if (totalBytes > 0L) ((usedBytes.toDouble() / totalBytes.toDouble()) * 100.0).toInt() else 0

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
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
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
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

        // Primary 3-column reference grid: Main storage, Downloads, Storage Analysis (+ SD Card)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HomeGridCell(
                        modifier = Modifier.weight(1f),
                        label = "Main storage",
                        subtitle = if (totalBytes > 0L) "${formatBytes(usedBytes)} / ${formatBytes(totalBytes)}" else "--",
                        onClick = { onOpenVolume(0) }
                    ) {
                        MainStorageDriveIcon(size = 54.dp)
                    }

                    HomeGridCell(
                        modifier = Modifier.weight(1f),
                        label = "Downloads",
                        subtitle = "Quick access",
                        onClick = { onOpenCategory(SmartCategory.DOWNLOADS) }
                    ) {
                        ManilaFolderIcon(badge = FolderBadgeType.DOWNLOADS, size = 54.dp)
                    }

                    HomeGridCell(
                        modifier = Modifier.weight(1f),
                        label = "Storage Analysis",
                        subtitle = "$usedPct% used",
                        onClick = onOpenAnalyzer
                    ) {
                        StorageAnalysisPieIcon(size = 54.dp)
                    }
                }

                // Removable SD Card row if present
                if (volumes.size > 1) {
                    val sd = volumes[1]
                    val sdUsed = (sd.totalBytes - sd.freeBytes).coerceAtLeast(0L)
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth().clickable { onOpenVolume(1) },
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SquircleIconTile(
                                icon = Icons.Outlined.SdCard,
                                tint = Color(0xFF0F766E),
                                size = 44.dp,
                                iconSize = 24.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sd.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${formatBytes(sdUsed)} / ${formatBytes(sd.totalBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(Icons.Outlined.ChevronRight, contentDescription = null)
                        }
                    }
                }

                // 3-column squircle category tiles
                SMART_CATEGORY_TILES.chunked(3).forEach { rowTiles ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowTiles.forEach { tile ->
                            HomeGridCell(
                                modifier = Modifier.weight(1f),
                                label = tile.label,
                                subtitle = null,
                                onClick = { onOpenCategory(tile.category) }
                            ) {
                                SquircleIconTile(
                                    icon = tile.icon,
                                    tint = tile.tint,
                                    size = 54.dp,
                                    iconSize = 28.dp
                                )
                            }
                        }
                        repeat(3 - rowTiles.size) {
                            Spacer(modifier = Modifier.weight(1f))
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
                val item = DeviceFileItem(
                    path = recent.path,
                    name = recent.name,
                    isDirectory = File(recent.path).isDirectory,
                    sizeBytes = recent.sizeBytes,
                    modifiedAt = recent.accessedAt,
                    mimeType = recent.mimeType,
                    isHidden = recent.name.startsWith(".")
                )
                ListItem(
                    headlineContent = { Text(recent.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Text("${formatBytes(recent.sizeBytes)} · ${formatTimestamp(recent.accessedAt)}")
                    },
                    leadingContent = { PremiumFileIcon(item = item, size = 42.dp) },
                    modifier = Modifier.clickable {
                        if (File(recent.path).exists()) onOpenRecent(item)
                    }
                )
            }
        }
    }
}

@Composable
private fun HomeGridCell(
    modifier: Modifier = Modifier,
    label: String,
    subtitle: String?,
    onClick: () -> Unit,
    iconContent: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        iconContent()
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
