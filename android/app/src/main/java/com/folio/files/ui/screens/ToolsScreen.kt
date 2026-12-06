package com.folio.files.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
    cloudFiles: List<CloudFileEntity>,
    onNavigateSubScreen: (ToolSubScreen) -> Unit,
    onContinueWithGoogle: () -> Unit,
    onOpenCloudFolderPicker: (String) -> Unit,
    onOpenCloudMultiPicker: (String) -> Unit,
    onOpenCloudItem: (CloudFileEntity) -> Unit,
    onNavigateUpCloudFolder: () -> Unit,
    onSaveCloudOffline: (CloudFileEntity) -> Unit,
    onRemoveCloudFile: (String) -> Unit,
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
                    desc = "Grant in-app folder or file access to browse Google Drive, OneDrive & Dropbox",
                    metric = when {
                        cloudFiles.isNotEmpty() -> "${cloudFiles.size} items"
                        cloudAccounts.isNotEmpty() -> "${cloudAccounts.size} linked"
                        else -> "Ready"
                    },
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
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                border = BorderStroke(1.dp, card.iconTint.copy(alpha = 0.25f))
                            ) {
                                Box(
                                    modifier = Modifier.background(card.iconTint.copy(alpha = 0.14f)),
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
            var permissionPromptProvider by remember { mutableStateOf<String?>(null) }
            var showConnectDialog by remember { mutableStateOf(false) }
            var draftProvider by remember { mutableStateOf("WebDAV / Custom") }
            var draftLabel by remember { mutableStateOf("") }
            var draftAccount by remember { mutableStateOf("") }
            var draftUrl by remember { mutableStateOf("") }

            if (state.cloudFolderStack.isNotEmpty()) {
                val activeFolderName = state.cloudFolderStack.last().second
                Column(modifier = Modifier.fillMaxSize()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            IconButton(onClick = onNavigateUpCloudFolder, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Outlined.ArrowBack, contentDescription = "Up")
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(activeFolderName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    state.cloudFolderStack.joinToString(" / ") { it.second },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (state.loadingCloudFolder) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            }
                        }
                    }

                    if (state.cloudFolderChildren.isEmpty() && !state.loadingCloudFolder) {
                        Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                            EmptyToolCard("Cloud folder is empty", "No readable files or subfolders were found inside $activeFolderName.")
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(state.cloudFolderChildren, key = { it.uriString }) { entry ->
                                CloudEntryRow(
                                    entry = entry,
                                    onOpen = { onOpenCloudItem(entry) },
                                    onSaveOffline = if (entry.isDirectory) null else ({ onSaveCloudOffline(entry) }),
                                    onRemove = null
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        val googleAccount = cloudAccounts.firstOrNull {
                            it.provider.equals("Google Drive", ignoreCase = true)
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.White,
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            GoogleGLogo(size = 20.dp)
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (googleAccount != null) {
                                                googleAccount.displayName
                                            } else {
                                                "Google Drive & Cloud"
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (googleAccount != null) {
                                                "${googleAccount.accountLabel} · Connected"
                                            } else {
                                                "Sign in or allow Drive access inside Folio Files"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (googleAccount != null) {
                                        IconButton(onClick = { onRemoveCloudAccount(googleAccount.id) }) {
                                            Icon(
                                                Icons.Outlined.Logout,
                                                contentDescription = "Sign out Google",
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }
                                }

                                if (googleAccount == null) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.White,
                                        border = BorderStroke(1.dp, Color(0xFFDADCE0)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(CircleShape)
                                            .clickable(onClick = onContinueWithGoogle)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            GoogleGLogo(size = 18.dp)
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                text = "Continue with Google",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFF1F1F1F)
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { permissionPromptProvider = "Google Drive" },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                                    ) {
                                        Icon(Icons.Outlined.CreateNewFolder, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            if (googleAccount != null) "Browse Drive" else "Allow Folder",
                                            maxLines = 1
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { onOpenCloudMultiPicker("Cloud Storage") },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                                    ) {
                                        Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Select Files", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            "Connected Cloud Files & Folders (${cloudFiles.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (cloudFiles.isEmpty()) {
                        item {
                            EmptyToolCard(
                                "No cloud folders or files connected yet",
                                "Tap Allow Folder or choose a provider below to grant in-app access and browse your files here."
                            )
                        }
                    } else {
                        items(cloudFiles, key = { it.uriString }) { cf ->
                            CloudEntryRow(
                                entry = cf,
                                onOpen = { onOpenCloudItem(cf) },
                                onSaveOffline = if (cf.isDirectory) null else ({ onSaveCloudOffline(cf) }),
                                onRemove = { onRemoveCloudFile(cf.uriString) }
                            )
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
                                    val isLinked = cloudAccounts.any { it.provider == preset.id } ||
                                        cloudFiles.any { it.provider.equals(preset.id, ignoreCase = true) }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { permissionPromptProvider = preset.id }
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
                                                if (isLinked) "Access granted · Tap to browse or add more"
                                                else "Tap to grant in-app read & browse permission",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        FilledTonalButton(
                                            onClick = { permissionPromptProvider = preset.id },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text(if (isLinked) "Browse" else "Allow")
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
                                "WebDAV & Custom Bookmarks",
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
                                Text("Add Endpoint")
                            }
                        }
                    }

                    if (cloudAccounts.isNotEmpty()) {
                        items(cloudAccounts, key = { it.id }) { acct ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable { permissionPromptProvider = acct.provider },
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
            }

            permissionPromptProvider?.let { targetProvider ->
                AlertDialog(
                    onDismissRequest = { permissionPromptProvider = null },
                    icon = {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(56.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Outlined.VerifiedUser,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    },
                    title = {
                        Text(
                            text = "Allow $targetProvider Access?",
                            textAlign = TextAlign.Center,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Grant Folio Files permission to read and browse your $targetProvider folders and files directly inside the app.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Outlined.FolderShared, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text(
                                        text = "Pick a $targetProvider folder for ongoing in-app browsing, or select individual files.",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    },
                    confirmButton = {
                        Button(onClick = {
                            permissionPromptProvider = null
                            onOpenCloudFolderPicker(targetProvider)
                        }) {
                            Text("Allow Folder Access")
                        }
                    },
                    dismissButton = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { permissionPromptProvider = null }) {
                                Text("Deny")
                            }
                            TextButton(onClick = {
                                permissionPromptProvider = null
                                onOpenCloudMultiPicker(targetProvider)
                            }) {
                                Text("Allow Files")
                            }
                        }
                    }
                )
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
                                label = { Text("WebDAV / Endpoint URL") },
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
            var shakeTrigger by remember { mutableIntStateOf(0) }
            val shakeX = remember { Animatable(0f) }

            LaunchedEffect(shakeTrigger) {
                if (shakeTrigger > 0) {
                    val offsets = listOf(-18f, 18f, -14f, 14f, -8f, 8f, 0f)
                    for (target in offsets) {
                        shakeX.animateTo(target, animationSpec = tween(durationMillis = 45, easing = LinearEasing))
                    }
                }
            }

            val vaultPulse = rememberInfiniteTransition(label = "VaultAura")
            val auraScale by vaultPulse.animateFloat(
                initialValue = 0.94f,
                targetValue = 1.12f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1900),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "AuraScale"
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (state.vaultUnlocked) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            color = Color(0xFF064E3B).copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xFF10B981).copy(alpha = 0.2f),
                                    modifier = Modifier.size(42.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Outlined.LockOpen, contentDescription = null, tint = Color(0xFF10B981))
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Vault Unlocked", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${secureItems.size} protected ${if (secureItems.size == 1) "item" else "items"} · Hidden from search",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FilledTonalButton(onClick = {
                                    pin = ""
                                    pinError = ""
                                    onLockVault()
                                }) {
                                    Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Lock")
                                }
                            }
                        }
                    }
                }

                if (!hasPin || !state.vaultUnlocked) {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer { translationX = shakeX.value },
                            shape = RoundedCornerShape(26.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                // Animated Lock Vault Box Graphic
                                Box(
                                    modifier = Modifier.size(104.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(92.dp)
                                            .scale(auraScale)
                                            .clip(CircleShape)
                                            .background(
                                                Brush.radialGradient(
                                                    colors = listOf(
                                                        Color(0xFF7C3AED).copy(alpha = 0.28f),
                                                        Color.Transparent
                                                    )
                                                )
                                            )
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(24.dp),
                                        color = Color(0xFF6D28D9),
                                        border = BorderStroke(1.dp, Color(0xFF8B5CF6).copy(alpha = 0.45f)),
                                        modifier = Modifier.size(68.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier.background(
                                                Brush.linearGradient(
                                                    colors = listOf(Color(0xFF7C3AED), Color(0xFF4F46E5))
                                                )
                                            ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (!hasPin) Icons.Outlined.Shield else Icons.Outlined.Lock,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(32.dp)
                                            )
                                        }
                                    }
                                }

                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = if (!hasPin) "Create Vault PIN" else "Unlock Secure Folder",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (!hasPin) "Enter a 4–6 digit PIN to seal your private vault"
                                        else "Enter your vault PIN or use biometrics",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }

                                // Animated PIN Slot Dots
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val slots = 6
                                    repeat(slots) { idx ->
                                        val filled = idx < pin.length
                                        val dotScale by animateFloatAsState(
                                            targetValue = if (filled) 1.18f else 1f,
                                            label = "PinDotScale$idx"
                                        )
                                        Surface(
                                            modifier = Modifier
                                                .size(16.dp)
                                                .scale(dotScale),
                                            shape = CircleShape,
                                            color = if (filled) Color(0xFF7C3AED) else MaterialTheme.colorScheme.surfaceVariant,
                                            border = BorderStroke(
                                                1.5.dp,
                                                if (filled) Color(0xFF8B5CF6) else MaterialTheme.colorScheme.outline
                                            )
                                        ) {}
                                    }
                                }

                                if (pinError.isNotEmpty()) {
                                    Text(
                                        text = pinError,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                }

                                // Tactile Numeric Keypad
                                val keypadRows = listOf(
                                    listOf("1", "2", "3"),
                                    listOf("4", "5", "6"),
                                    listOf("7", "8", "9"),
                                    listOf(if (hasPin && state.preferences.biometricEnabled) "BIO" else "CLR", "0", "DEL")
                                )
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.widthIn(max = 280.dp).fillMaxWidth()
                                ) {
                                    keypadRows.forEach { rowKeys ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            rowKeys.forEach { key ->
                                                Surface(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(54.dp)
                                                        .clip(RoundedCornerShape(16.dp))
                                                        .clickable {
                                                            pinError = ""
                                                            when (key) {
                                                                "DEL" -> if (pin.isNotEmpty()) pin = pin.dropLast(1)
                                                                "CLR" -> pin = ""
                                                                "BIO" -> onBiometricUnlock()
                                                                else -> if (pin.length < 6) pin += key
                                                            }
                                                        },
                                                    shape = RoundedCornerShape(16.dp),
                                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        when (key) {
                                                            "DEL" -> Icon(Icons.Outlined.Backspace, contentDescription = "Backspace", modifier = Modifier.size(20.dp))
                                                            "BIO" -> Icon(Icons.Outlined.Fingerprint, contentDescription = "Biometric", tint = Color(0xFF7C3AED), modifier = Modifier.size(24.dp))
                                                            "CLR" -> Text("Clear", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                            else -> Text(key, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                Button(
                                    enabled = pin.length >= 4,
                                    onClick = {
                                        val entered = pin
                                        pin = ""
                                        if (!hasPin) {
                                            pinError = ""
                                            onSetupPin(entered)
                                        } else if (!onVerifyPin(entered)) {
                                            pinError = "Incorrect PIN. Try again."
                                            shakeTrigger++
                                        } else {
                                            pinError = ""
                                        }
                                    },
                                    modifier = Modifier.widthIn(max = 280.dp).fillMaxWidth().height(48.dp),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(
                                        imageVector = if (!hasPin) Icons.Outlined.VerifiedUser else Icons.Outlined.LockOpen,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (!hasPin) "Enable Secure Folder" else "Unlock Vault")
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
private fun CloudEntryRow(
    entry: CloudFileEntity,
    onOpen: () -> Unit,
    onSaveOffline: (() -> Unit)?,
    onRemove: (() -> Unit)?
) {
    val iconItem = DeviceFileItem(
        path = entry.name,
        name = entry.name,
        isDirectory = entry.isDirectory,
        sizeBytes = entry.sizeBytes,
        modifiedAt = entry.addedAt,
        mimeType = entry.mimeType,
        isHidden = false
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = { PremiumFileIcon(item = iconItem, size = 42.dp) },
            headlineContent = {
                Text(entry.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            supportingContent = {
                val meta = if (entry.isDirectory) {
                    "${entry.provider} · Folder"
                } else {
                    "${entry.provider} · ${formatBytes(entry.sizeBytes)}"
                }
                Text(meta, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onSaveOffline != null) {
                        IconButton(onClick = onSaveOffline) {
                            Icon(Icons.Outlined.DownloadForOffline, contentDescription = "Save Offline", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (onRemove != null) {
                        IconButton(onClick = onRemove) {
                            Icon(Icons.Outlined.Close, contentDescription = "Remove")
                        }
                    } else if (entry.isDirectory) {
                        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        )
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
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun GoogleGLogo(size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val strokeWidth = this.size.minDimension * 0.21f
        val pad = strokeWidth / 2f
        val arcSize = Size(this.size.width - strokeWidth, this.size.height - strokeWidth)
        val topLeft = Offset(pad, pad)

        // Top red arc
        drawArc(
            color = Color(0xFFEA4335),
            startAngle = -145f,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Left yellow arc
        drawArc(
            color = Color(0xFFFBBC05),
            startAngle = 140f,
            sweepAngle = 75f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Bottom green arc
        drawArc(
            color = Color(0xFF34A853),
            startAngle = 45f,
            sweepAngle = 95f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Right blue arc
        drawArc(
            color = Color(0xFF4285F4),
            startAngle = -5f,
            sweepAngle = 55f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Horizontal blue bar
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(this.size.width * 0.50f, this.size.height * 0.50f),
            end = Offset(this.size.width - pad * 0.4f, this.size.height * 0.50f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Butt
        )
    }
}

