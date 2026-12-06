package com.folio.files.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folio.files.data.db.*
import com.folio.files.data.repository.DeviceFileItem
import com.folio.files.ui.FileManagerUiState
import com.folio.files.ui.ToolSubScreen
import com.folio.files.ui.components.PremiumFileIcon
import com.folio.files.ui.formatBytes
import java.io.File

private data class ToolCardSpec(
    val screen: ToolSubScreen,
    val title: String,
    val desc: String,
    val metric: String,
    val icon: ImageVector,
    val iconTint: Color
)

private data class CloudProviderPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val packageName: String?,
    val webUrl: String,
    val tint: Color
)

private val CLOUD_PRESETS = listOf(
    CloudProviderPreset(
        id = "Google Drive",
        title = "Google Drive",
        subtitle = "Open Drive app or import files via system picker",
        packageName = "com.google.android.apps.docs",
        webUrl = "https://drive.google.com",
        tint = Color(0xFF2563EB)
    ),
    CloudProviderPreset(
        id = "OneDrive",
        title = "Microsoft OneDrive",
        subtitle = "Access documents, photos, and personal vault",
        packageName = "com.microsoft.skydrive",
        webUrl = "https://onedrive.live.com",
        tint = Color(0xFF0284C7)
    ),
    CloudProviderPreset(
        id = "Dropbox",
        title = "Dropbox",
        subtitle = "Sync & open cloud workspaces and shared folders",
        packageName = "com.dropbox.android",
        webUrl = "https://www.dropbox.com",
        tint = Color(0xFF1D4ED8)
    )
)

@Composable
fun ToolsScreen(
    state: FileManagerUiState,
    favorites: List<FavoriteEntity>,
    trash: List<TrashEntryEntity>,
    secureItems: List<SecureVaultEntity>,
    cloudAccounts: List<CloudAccountEntity>,
    onNavigateSubScreen: (ToolSubScreen) -> Unit,
    onOpenCloudPicker: () -> Unit,
    onConnectCloudAccount: (provider: String, displayName: String, accountLabel: String, endpointUrl: String) -> Unit,
    onRemoveCloudAccount: (String) -> Unit,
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
                    screen = ToolSubScreen.CLOUD,
                    title = "Cloud Drives",
                    desc = "Browse & import from Google Drive, OneDrive, Dropbox, or WebDAV links",
                    metric = if (cloudAccounts.isEmpty()) "Ready" else "${cloudAccounts.size} linked",
                    icon = Icons.Outlined.CloudQueue,
                    iconTint = Color(0xFF0284C7)
                ),
                ToolCardSpec(
                    screen = ToolSubScreen.ANALYZER,
                    title = "Storage Analyzer",
                    desc = "Visual breakdown across media, APKs, largest files & cache cleanup",
                    metric = if (state.breakdown != null) formatBytes(totalIndexed) else "--",
                    icon = Icons.Outlined.PieChart,
                    iconTint = Color(0xFF2563EB)
                ),
                ToolCardSpec(
                    screen = ToolSubScreen.SECURE,
                    title = "Secure Folder",
                    desc = "PIN & biometric protected private vault isolated from normal search",
                    metric = if (state.preferences.securePinHash != null) "Protected" else "Not set up",
                    icon = Icons.Outlined.Lock,
                    iconTint = Color(0xFF7C3AED)
                ),
                ToolCardSpec(
                    screen = ToolSubScreen.TRASH,
                    title = "Recycle Bin",
                    desc = "Recover accidentally deleted files or permanently free storage",
                    metric = "${trash.size} ${if (trash.size == 1) "item" else "items"}",
                    icon = Icons.Outlined.Delete,
                    iconTint = Color(0xFFE11D48)
                ),
                ToolCardSpec(
                    screen = ToolSubScreen.FAVORITES,
                    title = "Favorites & Bookmarks",
                    desc = "Instant 1-tap shortcuts to starred folders and key documents",
                    metric = "${favorites.size} ${if (favorites.size == 1) "item" else "items"}",
                    icon = Icons.Outlined.Favorite,
                    iconTint = Color(0xFFD97706)
                )
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(cards) { card ->
                    val interactionSource = remember { MutableInteractionSource() }
                    val isPressed by interactionSource.collectIsPressedAsState()
                    val scale by animateFloatAsState(targetValue = if (isPressed) 0.98f else 1f, label = "ToolCardPress")
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer(scaleX = scale, scaleY = scale)
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(interactionSource = interactionSource, indication = null) {
                                onNavigateSubScreen(card.screen)
                            },
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Surface(
                                modifier = Modifier.size(48.dp),
                                shape = RoundedCornerShape(15.dp),
                                color = Color.Transparent,
                                shadowElevation = 2.dp,
                                border = BorderStroke(1.dp, card.iconTint.copy(alpha = 0.25f))
                            ) {
                                Box(
                                    modifier = Modifier.background(
                                        Brush.linearGradient(
                                            colors = listOf(
                                                card.iconTint.copy(alpha = 0.22f),
                                                card.iconTint.copy(alpha = 0.08f)
                                            )
                                        )
                                    ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(card.icon, contentDescription = null, tint = card.iconTint, modifier = Modifier.size(24.dp))
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(card.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    card.desc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    card.metric,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Medium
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
        }

        ToolSubScreen.CLOUD -> {
            val context = LocalContext.current
            var showConnectDialog by remember { mutableStateOf(false) }
            var draftProvider by remember { mutableStateOf("WebDAV / Cloud") }
            var draftLabel by remember { mutableStateOf("") }
            var draftAccount by remember { mutableStateOf("") }
            var draftUrl by remember { mutableStateOf("") }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.CloudUpload,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    "Import directly from Cloud",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Text(
                                "Open files from mounted Google Drive, OneDrive, or Dropbox directly using Android's secure Document Picker and view or save them offline in Downloads/Cloud Imports.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                            Button(onClick = onOpenCloudPicker, shape = RoundedCornerShape(12.dp)) {
                                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Browse Cloud Picker")
                            }
                        }
                    }
                }

                item {
                    Text(
                        "Cloud Providers",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            CLOUD_PRESETS.forEachIndexed { idx, preset ->
                                val isLinked = cloudAccounts.any { it.provider == preset.id }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val launchIntent = preset.packageName?.let {
                                                context.packageManager.getLaunchIntentForPackage(it)
                                            }
                                            if (launchIntent != null) {
                                                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                context.startActivity(launchIntent)
                                            } else {
                                                onOpenCloudPicker()
                                            }
                                        }
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = preset.tint.copy(alpha = 0.14f),
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Outlined.CloudQueue,
                                                contentDescription = null,
                                                tint = preset.tint,
                                                modifier = Modifier.size(21.dp)
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(preset.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        Text(
                                            preset.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            if (isLinked) {
                                                onOpenCloudPicker()
                                            } else {
                                                draftProvider = preset.id
                                                draftLabel = preset.title
                                                draftAccount = ""
                                                draftUrl = preset.webUrl
                                                showConnectDialog = true
                                            }
                                        }
                                    ) {
                                        Text(if (isLinked) "Open" else "Link")
                                    }
                                }
                                if (idx < CLOUD_PRESETS.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 70.dp, end = 16.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant
                                    )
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
                        Text(
                            "Linked Cloud & WebDAV Accounts",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                        TextButton(onClick = {
                            draftProvider = "WebDAV / Custom"
                            draftLabel = ""
                            draftAccount = ""
                            draftUrl = "https://"
                            showConnectDialog = true
                        }) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Account")
                        }
                    }
                }

                if (cloudAccounts.isEmpty()) {
                    item {
                        EmptyToolCard(
                            "No custom cloud links added",
                            "Link Google Drive, OneDrive, Dropbox, Nextcloud, or WebDAV URLs for instant access."
                        )
                    }
                } else {
                    items(cloudAccounts, key = { it.id }) { acct ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    if (acct.endpointUrl.startsWith("http", ignoreCase = true)) {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(acct.endpointUrl))
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        }
                                    } else {
                                        onOpenCloudPicker()
                                    }
                                },
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                leadingContent = {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Outlined.CloudDone, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                },
                                headlineContent = { Text(acct.displayName, fontWeight = FontWeight.SemiBold) },
                                supportingContent = {
                                    Text("${acct.provider} · ${acct.accountLabel}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                },
                                trailingContent = {
                                    IconButton(onClick = { onRemoveCloudAccount(acct.id) }) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "Disconnect")
                                    }
                                }
                            )
                        }
                    }
                }
            }

            if (showConnectDialog) {
                AlertDialog(
                    onDismissRequest = { showConnectDialog = false },
                    title = { Text("Connect $draftProvider") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = draftLabel,
                                onValueChange = { draftLabel = it },
                                label = { Text("Display Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = draftAccount,
                                onValueChange = { draftAccount = it },
                                label = { Text("Account Email / Username") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = draftUrl,
                                onValueChange = { draftUrl = it },
                                label = { Text("Portal / WebDAV URL") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            enabled = draftLabel.isNotBlank(),
                            onClick = {
                                onConnectCloudAccount(
                                    draftProvider,
                                    draftLabel.trim(),
                                    draftAccount.trim().ifBlank { "Primary" },
                                    draftUrl.trim()
                                )
                                showConnectDialog = false
                            }
                        ) { Text("Save Link") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showConnectDialog = false }) { Text("Cancel") }
                    }
                )
            }
        }

        ToolSubScreen.ANALYZER -> {
            val bd = state.breakdown
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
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
                                    Button(onClick = onClearCache, shape = RoundedCornerShape(12.dp)) {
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
                                headlineContent = { Text(file.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text(file.path, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                if (trash.isNotEmpty()) {
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = onEmptyTrash) {
                                Text("Empty Bin", color = MaterialTheme.colorScheme.error)
                            }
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
                                headlineContent = { Text(entry.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text("${formatBytes(entry.sizeBytes)} · ${entry.originalPath}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
            var pin by remember(state.vaultUnlocked, state.toolScreen) { mutableStateOf("") }
            var pinError by remember(state.vaultUnlocked, state.toolScreen) { mutableStateOf("") }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (state.vaultUnlocked) {
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = {
                                pin = ""
                                pinError = ""
                                onLockVault()
                            }) {
                                Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Lock Vault")
                            }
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
                                    onClick = {
                                        val entered = pin
                                        pin = ""
                                        pinError = ""
                                        onSetupPin(entered)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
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
                                        val entered = pin
                                        pin = ""
                                        if (!onVerifyPin(entered)) pinError = "Incorrect PIN"
                                        else pinError = ""
                                    }, shape = RoundedCornerShape(12.dp)) {
                                        Icon(Icons.Outlined.LockOpen, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Unlock")
                                    }
                                    if (state.preferences.biometricEnabled) {
                                        OutlinedButton(onClick = {
                                            pin = ""
                                            pinError = ""
                                            onBiometricUnlock()
                                        }, shape = RoundedCornerShape(12.dp)) {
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
                    item { EmptyToolCard("Secure Folder is empty", "Select a file or folder in storage and move it to Secure Folder to protect it.") }
                } else {
                    items(secureItems, key = { it.vaultFileName }) { item ->
                        val isDir = item.mimeType == "inode/directory"
                        val iconItem = DeviceFileItem(
                            path = item.originalPath,
                            name = item.originalName,
                            isDirectory = isDir,
                            sizeBytes = item.sizeBytes,
                            modifiedAt = item.encryptedAt,
                            mimeType = item.mimeType,
                            isHidden = false
                        )
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable { onOpenSecureItem(item) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                leadingContent = { PremiumFileIcon(item = iconItem, size = 40.dp) },
                                headlineContent = { Text(item.originalName, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text(if (isDir) "Folder · ${formatBytes(item.sizeBytes)}" else formatBytes(item.sizeBytes)) },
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
                if (favorites.isEmpty()) {
                    item { EmptyToolCard("No favorites yet", "Mark important files or folders as Favorite in Device storage.") }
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
                                headlineContent = { Text(fav.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text(fav.path, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }
            }
        }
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
