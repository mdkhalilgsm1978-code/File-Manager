package com.folio.files.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import com.folio.files.BuildConfig
import com.folio.files.data.preferences.ThemeMode
import com.folio.files.data.preferences.ViewMode
import com.folio.files.data.repository.DeviceFileItem
import com.folio.files.data.repository.OperationProgress
import com.folio.files.security.BiometricVaultGate
import com.folio.files.ui.components.FolioAppBarIcon
import com.folio.files.ui.screens.*
import com.folio.files.update.GitHubAppUpdater
import com.folio.files.update.UpdateDownloadState
import java.io.File

private val FolioLightColors = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF475569),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = Color(0xFF0F172A),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFF8FAFC),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF64748B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF8FAFC),
    surfaceContainerHigh = Color(0xFFF1F5F9),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0)
)

private val FolioDarkColors = darkColorScheme(
    primary = Color(0xFF3B82F6),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1E3A8A),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF1E293B),
    onSecondaryContainer = Color(0xFFE2E8F0),
    background = Color(0xFF0D1117),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF0D1117),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF161B22),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLowest = Color(0xFF161B22),
    surfaceContainerLow = Color(0xFF161B22),
    surfaceContainer = Color(0xFF161B22),
    surfaceContainerHigh = Color(0xFF1E2530),
    outline = Color(0xFF334155),
    outlineVariant = Color(0xFF263041)
)

private val BOTTOM_TABS = listOf(BottomNavTab.HOME, BottomNavTab.TOOLS, BottomNavTab.SETTINGS)

class MainActivity : FragmentActivity() {

    private val viewModel: FileManagerViewModel by viewModels()
    private var hasPermissionState by mutableStateOf(false)

    private fun hasStorageAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    override fun onResume() {
        super.onResume()
        hasPermissionState = hasStorageAccess()
        viewModel.refreshAll()
        if (viewModel.uiState.value.pendingInstallAfterPermission &&
            GitHubAppUpdater.canInstallPackages(this)
        ) {
            viewModel.setPendingInstallAfterPermission(false)
            viewModel.startInAppUpdate(this)
        }
    }

    override fun onStop() {
        super.onStop()
        viewModel.lockVault()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hasPermissionState = hasStorageAccess()

        setContent {
            val state by viewModel.uiState.collectAsState()
            val favorites by viewModel.favorites.collectAsState()
            val trash by viewModel.trashEntries.collectAsState()
            val secureItems by viewModel.secureEntries.collectAsState()

            val darkTheme = when (state.preferences.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            val colorScheme = if (darkTheme) FolioDarkColors else FolioLightColors
            val view = LocalView.current
            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                )
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
                onDispose {}
            }

            val legacyPermLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) {
                hasPermissionState = hasStorageAccess()
                viewModel.refreshAll()
            }

            val requestPermissionsAction = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    startActivity(intent)
                } else {
                    legacyPermLauncher.launch(
                        arrayOf(
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE
                        )
                    )
                }
            }

            var pendingCopyOrMove by remember { mutableStateOf<Pair<Boolean, List<String>>?>(null) }
            val snackbarHostState = remember { SnackbarHostState() }

            LaunchedEffect(state.snackbarMessage) {
                state.snackbarMessage?.let { msg ->
                    snackbarHostState.showSnackbar(msg)
                    viewModel.clearMessage()
                }
            }

            BackHandler(
                enabled = state.activeTab == BottomNavTab.BROWSE ||
                    (state.activeTab == BottomNavTab.TOOLS && state.toolScreen != ToolSubScreen.HUB)
            ) {
                if (state.activeTab == BottomNavTab.BROWSE) {
                    if (!viewModel.navigateUp()) viewModel.selectTab(BottomNavTab.HOME)
                } else {
                    viewModel.selectToolScreen(ToolSubScreen.HUB)
                }
            }

            MaterialTheme(colorScheme = colorScheme) {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = {
                        TopAppBar(
                            navigationIcon = {
                                if (state.activeTab == BottomNavTab.BROWSE) {
                                    IconButton(onClick = {
                                        if (!viewModel.navigateUp()) viewModel.selectTab(BottomNavTab.HOME)
                                    }) {
                                        Icon(Icons.Outlined.ArrowBack, contentDescription = "Back")
                                    }
                                }
                            },
                            title = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    FolioAppBarIcon(size = 28.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        "Folio Files",
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                titleContentColor = MaterialTheme.colorScheme.onSurface
                            )
                        )
                    },
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            tonalElevation = 0.dp
                        ) {
                            BOTTOM_TABS.forEach { tab ->
                                val icon = when (tab) {
                                    BottomNavTab.HOME -> Icons.Outlined.Home
                                    BottomNavTab.TOOLS -> Icons.Outlined.Build
                                    BottomNavTab.SETTINGS -> Icons.Outlined.Settings
                                    BottomNavTab.BROWSE -> Icons.Outlined.Home
                                }
                                val selected = state.activeTab == tab ||
                                    (tab == BottomNavTab.HOME && state.activeTab == BottomNavTab.BROWSE)
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { Icon(icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                    )
                                )
                            }
                        }
                    }
                ) { padding ->
                    Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                        when (state.activeTab) {
                            BottomNavTab.HOME -> HomeScreen(
                                volumes = state.volumes,
                                breakdown = state.breakdown,
                                favorites = favorites,
                                hasStoragePermission = hasPermissionState,
                                onRequestPermission = requestPermissionsAction,
                                onOpenVolume = viewModel::selectVolume,
                                onOpenCategory = viewModel::openSmartCategory,
                                onOpenAnalyzer = {
                                    viewModel.selectTab(BottomNavTab.TOOLS)
                                    viewModel.selectToolScreen(ToolSubScreen.ANALYZER)
                                },
                                onOpenSearch = { viewModel.selectVolume(0) }
                            )

                            BottomNavTab.BROWSE -> BrowseScreen(
                                state = state,
                                onSearchChange = viewModel::onSearchQueryChange,
                                onSelectVolume = viewModel::selectVolume,
                                onSelectCategoryFolder = viewModel::openCategoryFolder,
                                onNavigateUp = {
                                    if (!viewModel.navigateUp()) viewModel.selectTab(BottomNavTab.HOME)
                                },
                                onRefresh = viewModel::refreshAll,
                                onToggleViewMode = {
                                    viewModel.updatePreferences { prefs ->
                                        prefs.copy(viewMode = if (prefs.viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST)
                                    }
                                },
                                onToggleHidden = {
                                    viewModel.updatePreferences { prefs -> prefs.copy(showHidden = !prefs.showHidden) }
                                },
                                onSortChange = { field ->
                                    viewModel.updatePreferences { prefs ->
                                        val asc = if (prefs.sortField == field) !prefs.sortAscending else true
                                        prefs.copy(sortField = field, sortAscending = asc)
                                    }
                                },
                                onCreateFolder = viewModel::createFolder,
                                onCreateNote = viewModel::createTextFile,
                                onOpenItem = viewModel::openItem,
                                onToggleSelect = viewModel::toggleSelection,
                                onSelectAllOrClear = viewModel::selectAllOrClear,
                                onRenameItem = viewModel::renameItem,
                                onCopyPaths = { paths -> pendingCopyOrMove = false to paths },
                                onMovePaths = { paths -> pendingCopyOrMove = true to paths },
                                onCompressPaths = viewModel::compressToZip,
                                onFavoriteItem = viewModel::toggleFavorite,
                                onSecurePaths = viewModel::moveToSecureVault,
                                onDeletePaths = viewModel::deleteToTrash,
                                onShareItem = { viewModel.repo.shareFile(File(it.path), it.mimeType) },
                                onPropertiesItem = viewModel::showProperties
                            )

                            BottomNavTab.TOOLS -> ToolsScreen(
                                state = state,
                                favorites = favorites,
                                trash = trash,
                                secureItems = secureItems,
                                onNavigateSubScreen = viewModel::selectToolScreen,
                                onClearCache = viewModel::clearCache,
                                onRestoreTrash = viewModel::restoreTrash,
                                onDeleteTrash = viewModel::deleteTrashPermanently,
                                onEmptyTrash = viewModel::emptyTrashAll,
                                onSetupPin = viewModel::setupSecurePin,
                                onVerifyPin = viewModel::verifySecurePin,
                                onBiometricUnlock = {
                                    BiometricVaultGate.authenticate(
                                        activity = this@MainActivity,
                                        onSuccess = { viewModel.unlockVaultViaBiometric() },
                                        onError = { msg -> viewModel.showMessage(msg) }
                                    )
                                },
                                onLockVault = viewModel::lockVault,
                                onOpenSecureItem = { vaultEntry ->
                                    val vf = viewModel.repo.getVaultFile(vaultEntry.vaultFileName)
                                    if (vaultEntry.mimeType == "inode/directory") {
                                        viewModel.showMessage("Move \"${vaultEntry.originalName}\" out of Secure Folder to browse its files.")
                                    } else {
                                        viewModel.openItem(
                                            DeviceFileItem(
                                                path = vf.absolutePath,
                                                name = vaultEntry.originalName,
                                                isDirectory = false,
                                                sizeBytes = vaultEntry.sizeBytes,
                                                modifiedAt = vaultEntry.encryptedAt,
                                                mimeType = vaultEntry.mimeType,
                                                isHidden = false
                                            )
                                        )
                                    }
                                },
                                onRestoreVaultItem = viewModel::restoreFromVault,
                                onDeleteVaultItem = viewModel::deleteFromVault,
                                onOpenFile = viewModel::openItem
                            )

                            BottomNavTab.SETTINGS -> SettingsScreen(
                                state = state,
                                onUpdatePreferences = viewModel::updatePreferences,
                                onClearCache = viewModel::clearCache,
                                onCheckUpdates = { viewModel.checkForAppUpdates(silent = false) }
                            )
                        }
                    }
                }

                val prog = state.progress
                if (prog is OperationProgress.Running) {
                    AlertDialog(
                        onDismissRequest = {},
                        title = { Text("Working...") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(prog.currentFile, style = MaterialTheme.typography.bodySmall)
                                LinearProgressIndicator(
                                    progress = { prog.processed.toFloat() / prog.total.coerceAtLeast(1) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        },
                        confirmButton = {}
                    )
                }

                pendingCopyOrMove?.let { (isMove, paths) ->
                    AlertDialog(
                        onDismissRequest = { pendingCopyOrMove = null },
                        title = { Text(if (isMove) "Move to current folder?" else "Copy to current folder?") },
                        text = {
                            Text("Target: ${state.currentPath}\nNavigate in storage to another folder before tapping Confirm if needed.")
                        },
                        confirmButton = {
                            Button(onClick = {
                                pendingCopyOrMove = null
                                if (isMove) viewModel.moveItemsTo(paths, state.currentPath)
                                else viewModel.copyItemsTo(paths, state.currentPath)
                            }) {
                                Text(if (isMove) "Move Here" else "Copy Here")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { pendingCopyOrMove = null }) { Text("Cancel") }
                        }
                    )
                }

                state.activeViewer?.let { viewer ->
                    ViewerHost(
                        viewer = viewer,
                        onClose = viewModel::closeViewer,
                        onSaveText = { item, text ->
                            File(item.path).writeText(text)
                            viewModel.showMessage("Saved ${item.name}")
                        },
                        onExtractZip = { item ->
                            viewModel.extractZip(item, state.currentPath)
                        },
                        onInstallApk = { item ->
                            viewModel.repo.installApk(File(item.path))
                        },
                        onShare = { item ->
                            viewModel.repo.shareFile(File(item.path), item.mimeType)
                        }
                    )
                }

                state.availableUpdate?.let { update ->
                    val dlState = state.updateDownloadState
                    val isBusy = dlState is UpdateDownloadState.Downloading || dlState is UpdateDownloadState.Applying
                    AlertDialog(
                        onDismissRequest = {
                            if (!isBusy) viewModel.dismissUpdatePrompt()
                        },
                        icon = { Icon(Icons.Outlined.SystemUpdate, contentDescription = null) },
                        title = {
                            Text(
                                text = "Update Available · v${update.versionName}",
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Installed: v${BuildConfig.VERSION_NAME}  •  Size: ${formatBytes(update.apkSizeBytes)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .padding(12.dp)
                                            .heightIn(max = 170.dp)
                                            .verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "What's New",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = update.releaseNotes,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                                when (dlState) {
                                    is UpdateDownloadState.Downloading -> {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            LinearProgressIndicator(
                                                progress = { (dlState.percent / 100f).coerceIn(0f, 1f) },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            Text(
                                                text = "Downloading update: ${dlState.percent}% (${formatBytes(dlState.downloadedBytes)} / ${formatBytes(dlState.totalBytes)})",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    UpdateDownloadState.Applying -> {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                            Text(
                                                text = "Applying update inside Folio Files...",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    is UpdateDownloadState.Error -> {
                                        Text(
                                            text = dlState.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                    UpdateDownloadState.Idle -> Unit
                                }
                            }
                        },
                        confirmButton = {
                            when (dlState) {
                                is UpdateDownloadState.Downloading -> {
                                    TextButton(onClick = {}, enabled = false) {
                                        Text("Downloading...")
                                    }
                                }
                                UpdateDownloadState.Applying -> {
                                    TextButton(onClick = {}, enabled = false) {
                                        Text("Applying...")
                                    }
                                }
                                is UpdateDownloadState.Error -> {
                                    Button(onClick = { viewModel.startInAppUpdate(this@MainActivity) }) {
                                        Text("Retry")
                                    }
                                }
                                UpdateDownloadState.Idle -> {
                                    Button(onClick = { viewModel.startInAppUpdate(this@MainActivity) }) {
                                        Text("Update Now")
                                    }
                                }
                            }
                        },
                        dismissButton = {
                            if (!isBusy) {
                                TextButton(onClick = viewModel::dismissUpdatePrompt) {
                                    Text("Later")
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}
