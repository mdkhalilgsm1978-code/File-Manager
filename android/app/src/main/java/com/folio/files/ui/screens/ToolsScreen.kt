package com.folio.files.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.folio.files.data.db.*
import com.folio.files.data.repository.DeviceFileItem
import com.folio.files.ui.FileManagerUiState
import com.folio.files.ui.ToolSubScreen
import com.folio.files.ui.formatBytes
import com.folio.files.ui.formatTimestamp
import java.io.File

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
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text("Tools & Privacy", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                val tiles = listOf(
                    Triple(ToolSubScreen.ANALYZER, "Storage Analyzer", Icons.Outlined.PieChart),
                    Triple(ToolSubScreen.SECURE, "Secure Folder", Icons.Outlined.Lock),
                    Triple(ToolSubScreen.TRASH, "Recycle Bin (${trash.size})", Icons.Outlined.Delete),
                    Triple(ToolSubScreen.FAVORITES, "Favorites (${favorites.size})", Icons.Outlined.Favorite),
                    Triple(ToolSubScreen.RECENTS, "Recent History (${recents.size})", Icons.Outlined.History)
                )
                items(tiles) { (screen, title, icon) ->
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth().clickable { onNavigateSubScreen(screen) },
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        ListItem(
                            headlineContent = { Text(title, fontWeight = FontWeight.Medium) },
                            leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                            trailingContent = { Icon(Icons.Outlined.ChevronRight, contentDescription = null) }
                        )
                    }
                }
            }
        }

        ToolSubScreen.ANALYZER -> {
            val bd = state.breakdown
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    SubHeader("Storage Analyzer", onBack = { onNavigateSubScreen(ToolSubScreen.HUB) })
                }
                if (bd != null) {
                    item {
                        ElevatedCard(shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    "${formatBytes(bd.usedVolumeBytes)} used of ${formatBytes(bd.totalVolumeBytes)}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Button(onClick = onClearCache) {
                                    Icon(Icons.Outlined.CleaningServices, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Clear Cache (${formatBytes(bd.cacheBytes)})")
                                }
                            }
                        }
                    }
                    items(bd.categories) { cat ->
                        ListItem(
                            headlineContent = { Text(cat.label) },
                            supportingContent = { Text("${cat.count} files") },
                            trailingContent = { Text(formatBytes(cat.bytes), fontWeight = FontWeight.SemiBold) }
                        )
                    }
                    item {
                        Text("Largest Files", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    items(bd.largestFiles) { file ->
                        ListItem(
                            headlineContent = { Text(file.name) },
                            supportingContent = { Text(file.path) },
                            trailingContent = { Text(formatBytes(file.sizeBytes)) },
                            modifier = Modifier.clickable { onOpenFile(file) }
                        )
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
                items(trash, key = { it.trashPath }) { entry ->
                    ElevatedCard(shape = RoundedCornerShape(16.dp)) {
                        ListItem(
                            headlineContent = { Text(entry.name) },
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
                        OutlinedTextField(
                            value = pin,
                            onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                            label = { Text("Create 4-6 digit PIN") },
                            visualTransformation = PasswordVisualTransformation()
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(enabled = pin.length >= 4, onClick = { onSetupPin(pin) }) {
                            Text("Enable Secure Folder")
                        }
                    }
                } else if (!state.vaultUnlocked) {
                    item {
                        OutlinedTextField(
                            value = pin,
                            onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                            label = { Text("Enter PIN") },
                            visualTransformation = PasswordVisualTransformation()
                        )
                        if (pinError.isNotEmpty()) {
                            Text(pinError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(8.dp))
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
                } else {
                    items(secureItems, key = { it.vaultFileName }) { item ->
                        ElevatedCard(shape = RoundedCornerShape(16.dp)) {
                            ListItem(
                                headlineContent = { Text(item.originalName) },
                                supportingContent = { Text(formatBytes(item.sizeBytes)) },
                                modifier = Modifier.clickable { onOpenSecureItem(item) },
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
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
                item { SubHeader("Favorites", onBack = { onNavigateSubScreen(ToolSubScreen.HUB) }) }
                items(favorites, key = { it.path }) { fav ->
                    ListItem(
                        headlineContent = { Text(fav.name) },
                        supportingContent = { Text(fav.path) },
                        modifier = Modifier.clickable {
                            val f = File(fav.path)
                            if (f.exists()) {
                                onOpenFile(DeviceFileItem(f.absolutePath, f.name, f.isDirectory, f.length(), f.lastModified(), if (f.isDirectory) "inode/directory" else "*/*", f.name.startsWith(".")))
                            }
                        }
                    )
                }
            }
        }

        ToolSubScreen.RECENTS -> {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
                item { SubHeader("Recent History", onBack = { onNavigateSubScreen(ToolSubScreen.HUB) }) }
                items(recents, key = { it.path }) { rec ->
                    ListItem(
                        headlineContent = { Text(rec.name) },
                        supportingContent = { Text("${formatBytes(rec.sizeBytes)} · ${formatTimestamp(rec.accessedAt)}") },
                        modifier = Modifier.clickable {
                            val f = File(rec.path)
                            if (f.exists()) {
                                onOpenFile(DeviceFileItem(f.absolutePath, f.name, f.isDirectory, rec.sizeBytes, f.lastModified(), rec.mimeType, f.name.startsWith(".")))
                            }
                        }
                    )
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
