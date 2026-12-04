package com.folio.files.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.folio.files.data.preferences.*
import com.folio.files.ui.FileManagerUiState
import com.folio.files.ui.formatBytes

@Composable
fun SettingsScreen(
    state: FileManagerUiState,
    onUpdatePreferences: ((AppPreferencesState) -> AppPreferencesState) -> Unit,
    onClearCache: () -> Unit
) {
    val prefs = state.preferences

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Appearance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = prefs.themeMode == mode,
                        onClick = { onUpdatePreferences { it.copy(themeMode = mode) } },
                        label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }
        }

        item {
            ElevatedCard(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Display & Browsing", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ViewMode.entries.forEach { vm ->
                            FilterChip(
                                selected = prefs.viewMode == vm,
                                onClick = { onUpdatePreferences { it.copy(viewMode = vm) } },
                                label = { Text(vm.name.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Show Hidden Files")
                        Switch(
                            checked = prefs.showHidden,
                            onCheckedChange = { checked -> onUpdatePreferences { it.copy(showHidden = checked) } }
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Biometric Secure Folder Unlock")
                        Switch(
                            checked = prefs.biometricEnabled,
                            onCheckedChange = { checked -> onUpdatePreferences { it.copy(biometricEnabled = checked) } }
                        )
                    }
                }
            }
        }

        item {
            ElevatedCard(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Storage & Maintenance", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    val cacheBytes = state.breakdown?.cacheBytes ?: 0L
                    Text("Temporary Cache: ${formatBytes(cacheBytes)}", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = onClearCache) { Text("Clear Temporary Cache") }
                }
            }
        }

        item {
            ElevatedCard(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Folio Files · v1.0.0", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Native Kotlin & Jetpack Compose Material 3 offline file manager.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
