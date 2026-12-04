package com.folio.files.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folio.files.data.db.FavoriteEntity
import com.folio.files.data.db.RecentHistoryEntity
import com.folio.files.data.repository.CategoryStat
import com.folio.files.data.repository.DeviceFileItem
import com.folio.files.data.repository.SmartCategory
import com.folio.files.data.repository.StorageBreakdownSummary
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
    CategoryTile(SmartCategory.VIDEOS, "Videos", Icons.Outlined.Theaters, Color(0xFFDC2626)),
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
    breakdown: StorageBreakdownSummary?,
    favorites: List<FavoriteEntity>,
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

    val tileStats = breakdown?.tileStats ?: emptyMap()
    val dlStat = tileStats[SmartCategory.DOWNLOADS] ?: CategoryStat()
    val favStat = CategoryStat(
        count = favorites.size,
        bytes = favorites.sumOf { val f = File(it.path); if (f.isFile) f.length() else 0L }
    )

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
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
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

        // Clean White/Dark Surface Search Trigger matching Web UI
        item {
            Surface(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenSearch),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        Icons.Outlined.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        "Search files, extensions, or folders...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Primary 3-column reference grid: Main storage, Downloads, Storage Analysis + SD Card + 9 categories
        item {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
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
                        subtitle = if (breakdown != null) "${formatBytes(dlStat.bytes)} (${dlStat.count})" else "--",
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
                    Surface(
                        modifier = Modifier.fillMaxWidth().clickable { onOpenVolume(1) },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SdCardDriveIcon(size = 44.dp)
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

                // 3-column squircle category tiles with live size & count subtitles
                SMART_CATEGORY_TILES.chunked(3).forEach { rowTiles ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowTiles.forEach { tile ->
                            val stat = if (tile.category == SmartCategory.FAVORITES) favStat else tileStats[tile.category]
                            val sub = when {
                                tile.category == SmartCategory.FAVORITES -> "${formatBytes(favStat.bytes)} (${favStat.count})"
                                stat != null -> "${formatBytes(stat.bytes)} (${stat.count})"
                                else -> "--"
                            }
                            HomeGridCell(
                                modifier = Modifier.weight(1f),
                                label = tile.label,
                                subtitle = sub,
                                onClick = { onOpenCategory(tile.category) }
                            ) {
                                SquircleIconTile(
                                    icon = tile.icon,
                                    tint = tile.tint,
                                    size = 56.dp,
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

        // Device Storage Breakdown Segmented Bar matching Web UI
        if (breakdown != null) {
            item {
                val indexedBytes = breakdown.categories.sumOf { it.bytes }.coerceAtLeast(1L)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Device Storage Breakdown",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                "${formatBytes(breakdown.categories.sumOf { it.bytes })} indexed",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable(onClick = onOpenAnalyzer)
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            breakdown.categories.filter { it.bytes > 0L }.forEach { cat ->
                                val weight = (cat.bytes.toFloat() / indexedBytes.toFloat()).coerceAtLeast(0.02f)
                                Box(
                                    modifier = Modifier
                                        .weight(weight)
                                        .fillMaxHeight()
                                        .background(Color(cat.colorHex))
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Outlined.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text("Recently Accessed", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    "View all",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clickable { onOpenCategory(SmartCategory.RECENT) }
                )
            }
        }

        if (recents.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "No recently accessed files yet. Files you open will appear here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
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
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable {
                        if (File(recent.path).exists()) onOpenRecent(item)
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = { Text(recent.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium) },
                        supportingContent = {
                            Text("${formatBytes(recent.sizeBytes)} · ${formatTimestamp(recent.accessedAt)}")
                        },
                        leadingContent = { PremiumFileIcon(item = item, size = 44.dp) }
                    )
                }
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
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        iconContent()
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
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
