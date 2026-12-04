package com.folio.files.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.folio.files.data.db.*
import com.folio.files.data.repository.DeviceFileItem
import com.folio.files.ui.FileManagerUiState
import com.folio.files.ui.ToolSubScreen
import com.folio.files.ui.components.PremiumFileIcon
import com.folio.files.ui.formatBytes
import com.folio.files.ui.formatTimestamp
import java.io.File

private data class ToolCardSpec(
    val screen: ToolSubScreen,
    val title: String,
    val desc: String,
    val metric: String,
    val icon: ImageVector,
    val iconTint: Color,
    val iconBg: Color
)

@Composable
fun ToolsScreen(
    state: FileManagerUiState,
    favorites: List<FavoriteEntity>,
    recents: List<RecentHistoryEntity>,
    trash: List<TrashEntryEntity>,
    secureItems: List<SecureVaultEntity>,
    onNavigateSubScreen: (ToolSubScreen) -> Unit,
    onClearCache: () -> Unit,
    onRestoreTrash: (TrashEntryEntity) -> Unit,
    onDeleteTrash: (TrashEntryEntity) -> Unit,
    onEmptyTrash: () -> Unit,
    onSetupPin: (String) -> Unit,
    onVerifyPin: (String) -> Boolean,
    onBiometricUnlock: () -> Unit,
    onLockVault: () -> Unit,
    onOpenSecureItem: (SecureVaultEntity) -> Unit,
    onRestoreVaultItem: (SecureVaultEntity) -> Unit,
    onDeleteVaultItem: (SecureVaultEntity) -> Unit,
    onOpenFile: (DeviceFileItem) -> Unit
) {
    when (state.toolScreen) {
        ToolSubScreen.HUB -> {
            val totalIndexed = state.breakdown?.categories?.sumOf { it.bytes } ?: 0L
            val cards = listOf(
                ToolCardSpec(
                    screen = ToolSubScreen.ANALYZER,
                    title = "Storage Analyzer",
                    desc = "Visual category breakdown, largest files, and cache cleanup",
                    metric = if (state.breakdown != null) formatBytes(totalIndexed) else "--",
                    icon = Icons.Outlined.PieChart,
                    iconTint = Color(0xFF2563EB),
                    iconBg = Color(0xFFDBEAFE)
                ),
                ToolCardSpec(
                    screen = ToolSubScreen.SECURE,
                    title = "Secure Folder",
                    desc = "PIN & biometric protected private vault isolated from search",
                    metric = if (state.preferences.securePinHash != null) "Protected" else "Not set up",
                    icon = Icons.Outlined.Lock,
                    iconTint = Color(0xFF7C3AED),
                    iconBg = Color(0xFFEDE9FE)
                ),
                ToolCardSpec(
                    screen = ToolSubScreen.TRASH,
                    title = "Recycle Bin",
                    desc = "Recover accidentally deleted files or permanently free space",
                    metric = "${trash.size} ${if (trash.size == 1) "item" else "items"}",
                    icon = Icons.Outlined.Delete,
                    iconTint = Color(0xFFE11D48),
                    iconBg = Color(0xFFFFE4E6)
                ),
                ToolCardSpec(
                    screen = ToolSubScreen.FAVORITES,
                    title = "Favorites & Bookmarks",
                    desc = "Quick access to starred folders and important documents",
                    metric = "${favorites.size} ${if (favorites.size == 1) "item" else "items"}",
                    icon = Icons.Outlined.Favorite,
                    iconTint = Color(0xFFD97706),
                    iconBg = Color(0xFFFEF3C7)
                ),
                ToolCardSpec(
                    screen = ToolSubScreen.RECENTS,
                    title = "Recent Files History",
                    desc = "Chronological log of recently opened and edited files",
                    metric = "${recents.size} ${if (recents.size == 1) "file" else "files"}",
                    icon = Icons.Outlined.History,
                    iconTint = Color(0xFF059669),
                    iconBg = Color(0xFFD1FAE5)
                )
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Storage & Privacy Tools", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Manage storage health, deleted files, private vault, and bookmarks.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(cards) { card ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { onNavigateSubScreen(card.screen) },
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    modifier = Modifier.size(44.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    color = card.iconBg
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(card.icon, contentDescription = null, tint = card.iconTint, modifier = Modifier.size(22.dp))
                                    }
                                }
                                Text(
                                    card.metric,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(card.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    card.desc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        ToolSubScreen.ANALYZER -> {
            val bd = state.breakdown
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    SubHeader("Storage Analyzer", onBack = { onNavigateSubScreen(ToolSubScreen.HUB) })
                }
                if (bd != null) {
                    val totalIndexed = bd.categories.sumOf { it.bytes }.coerceAtLeast(1L)
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            "Volume Used",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            "${formatBytes(bd.usedVolumeBytes)} / ${formatBytes(bd.totalVolumeBytes)}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Button(onClick = onClearCache) {
                                        Icon(Icons.Outlined.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Clear ${formatBytes(bd.cacheBytes)}")
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(10.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    bd.categories.filter { it.bytes > 0L }.forEach { cat ->
                                        val w = (cat.bytes.toFloat() / totalIndexed.toFloat()).coerceAtLeast(0.02f)
                                        Box(
                                            modifier = Modifier
                                                .weight(w)
                                                .fillMaxHeight()
                                                .background(Color(cat.colorHex))
                                        )
                                    }
                                }
                            }
                        }
                    }
                    items(bd.categories) { cat ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                leadingContent = {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(Color(cat.colorHex))
                                    )
                                },
                                headlineContent = { Text(cat.label, fontWeight = FontWeight.Medium) },
                                supportingContent = { Text("${cat.count} files") },
                                trailingContent = { Text(formatBytes(cat.bytes), fontWeight = FontWeight.SemiBold) }
                            )
                        }
                    }
                    item {
                        Text("Largest Files", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    items(bd.largestFiles) { file ->
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable { onOpenFile(file) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                leadingContent = { PremiumFileIcon(item = file, size = 40.dp) },
                                headlineContent = { Text(file.name, fontWeight = FontWeight.Medium) },
                                supportingContent = { Text(file.path) },
                                trailingContent = { Text(formatBytes(file.sizeBytes), fontWeight = FontWeight.SemiBold) }
                            )
                        }
                    }
                }
            }
        }

        ToolSubScreen.TRASH -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        SubHeader("Recycle Bin", onBack = { onNavigateSubScreen(ToolSubScreen.HUB) })
                        if (trash.isNotEmpty()) {
                            TextButton(onClick = onEmptyTrash) { Text("Empty Bin") }
                        }
                    }
                }
                if (trash.isEmpty()) {
                    item { EmptyToolCard("Recycle Bin is empty", "Deleted files appear here so you can restore them anytime.") }
                } else {
                    items(trash, key = { it.trashPath }) { entry ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                headlineContent = { Text(entry.name, fontWeight = FontWeight.Medium) },
                                supportingContent = { Text("${formatBytes(entry.sizeBytes)} · ${entry.originalPath}") },
                                trailingContent = {
                                    Row {
                                        IconButton(onClick = { onRestoreTrash(entry) }) {
                                            Icon(Icons.Outlined.RestoreFromTrash, contentDescription = "Restore")
                                        }
                                        IconButton(onClick = { onDeleteTrash(entry) }) {
                                            Icon(Icons.Outlined.Delete, contentDescription = "Delete Permanently")
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        ToolSubScreen.SECURE -> {
            val hasPin = state.preferences.securePinHash != null
            var pin by remember { mutableStateOf("") }
            var pinError by remember { mutableStateOf("") }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        SubHeader("Secure Folder", onBack = { onNavigateSubScreen(ToolSubScreen.HUB) })
                        if (state.vaultUnlocked) {
                            TextButton(onClick = onLockVault) { Text("Lock") }
                        }
                    }
                }

                if (!hasPin) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Set Secure Folder PIN", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                OutlinedTextField(
                                    value = pin,
                                    onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                                    label = { Text("Create 4-6 digit PIN") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    enabled = pin.length >= 4,
                                    onClick = { onSetupPin(pin) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Enable Secure Folder")
                                }
                            }
                        }
                    }
                } else if (!state.vaultUnlocked) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Unlock Secure Folder", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                OutlinedTextField(
                                    value = pin,
                                    onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                                    label = { Text("Enter PIN") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (pinError.isNotEmpty()) {
                                    Text(pinError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = {
                                        if (!onVerifyPin(pin)) pinError = "Incorrect PIN"
                                    }) {
                                        Icon(Icons.Outlined.LockOpen, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Unlock")
                                    }
                                    if (state.preferences.biometricEnabled) {
                                        OutlinedButton(onClick = onBiometricUnlock) {
                                            Icon(Icons.Outlined.Fingerprint, contentDescription = null)
                                            Spacer(Modifier.width(6.dp))
                                            Text("Biometric")
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (secureItems.isEmpty()) {
                    item { EmptyToolCard("Secure Folder is empty", "Select a file in Browse and move it to Secure Folder to protect it.") }
                } else {
                    items(secureItems, key = { it.vaultFileName }) { item ->
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable { onOpenSecureItem(item) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                headlineContent = { Text(item.originalName, fontWeight = FontWeight.Medium) },
                                supportingContent = { Text(formatBytes(item.sizeBytes)) },
                                trailingContent = {
                                    Row {
                                        TextButton(onClick = { onRestoreVaultItem(item) }) { Text("Move Out") }
                                        IconButton(onClick = { onDeleteVaultItem(item) }) {
                                            Icon(Icons.Outlined.Delete, contentDescription = "Delete")
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        ToolSubScreen.FAVORITES -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item { SubHeader("Favorites", onBack = { onNavigateSubScreen(ToolSubScreen.HUB) }) }
                if (favorites.isEmpty()) {
                    item { EmptyToolCard("No favorites yet", "Mark important files or folders as Favorite in Browse.") }
                } else {
                    items(favorites, key = { it.path }) { fav ->
                        val f = File(fav.path)
                        val fileItem = DeviceFileItem(
                            f.absolutePath, f.name, f.isDirectory, f.length(), f.lastModified(),
                            if (f.isDirectory) "inode/directory" else "*/*", f.name.startsWith(".")
                        )
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable { if (f.exists()) onOpenFile(fileItem) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                leadingContent = { PremiumFileIcon(item = fileItem, size = 40.dp) },
                                headlineContent = { Text(fav.name, fontWeight = FontWeight.Medium) },
                                supportingContent = { Text(fav.path) }
                            )
                        }
                    }
                }
            }
        }

        ToolSubScreen.RECENTS -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item { SubHeader("Recent History", onBack = { onNavigateSubScreen(ToolSubScreen.HUB) }) }
                if (recents.isEmpty()) {
                    item { EmptyToolCard("No recent history", "Files you open in Browse will appear here.") }
                } else {
                    items(recents, key = { it.path }) { rec ->
                        val f = File(rec.path)
                        val fileItem = DeviceFileItem(
                            f.absolutePath, f.name, f.isDirectory, rec.sizeBytes, f.lastModified(),
                            rec.mimeType, f.name.startsWith(".")
                        )
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable { if (f.exists()) onOpenFile(fileItem) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                leadingContent = { PremiumFileIcon(item = fileItem, size = 40.dp) },
                                headlineContent = { Text(rec.name, fontWeight = FontWeight.Medium) },
                                supportingContent = { Text("${formatBytes(rec.sizeBytes)} · ${formatTimestamp(rec.accessedAt)}") }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.Outlined.ArrowBack, contentDescription = "Back")
        }
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun EmptyToolCard(title: String, subtitle: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
