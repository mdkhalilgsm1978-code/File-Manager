package com.folio.files.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.folio.files.data.preferences.ThemeMode
import com.folio.files.data.preferences.ViewMode
import com.folio.files.data.repository.DeviceFileItem
import com.folio.files.data.repository.OperationProgress
import com.folio.files.security.BiometricVaultGate
import com.folio.files.ui.screens.*
import java.io.File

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
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hasPermissionState = hasStorageAccess()

        setContent {
            val state by viewModel.uiState.collectAsState()
            val favorites by viewModel.favorites.collectAsState()
            val recents by viewModel.recents.collectAsState()
            val trash by viewModel.trashEntries.collectAsState()
            val secureItems by viewModel.secureEntries.collectAsState()

            val darkTheme = when (state.preferences.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            val colorScheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (darkTheme) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
            } else {
                if (darkTheme) darkColorScheme() else lightColorScheme()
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

            BackHandler(enabled = state.activeTab == BottomNavTab.BROWSE) {
                if (!viewModel.navigateUp()) viewModel.selectTab(BottomNavTab.HOME)
            }

            MaterialTheme(colorScheme = colorScheme) {
                Scaffold(
                    topBar = {
                        TopAppBar(title = { Text("Folio Files") })
                    },
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        NavigationBar {
                            BottomNavTab.entries.forEach { tab ->
                                val icon = when (tab) {
                                    BottomNavTab.HOME -> Icons.Outlined.Home
                                    BottomNavTab.BROWSE -> Icons.Outlined.Folder
                                    BottomNavTab.TOOLS -> Icons.Outlined.Build
                                    BottomNavTab.SETTINGS -> Icons.Outlined.Settings
                                }
                                NavigationBarItem(
                                    selected = state.activeTab == tab,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { Icon(icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) }
                                )
                            }
                        }
                    }
                ) { padding ->
                    Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                        when (state.activeTab) {
                            BottomNavTab.HOME -> HomeScreen(
                                volumes = state.volumes,
                                recents = recents,
                                hasStoragePermission = hasPermissionState,
                                onRequestPermission = requestPermissionsAction,
                                onOpenVolume = viewModel::selectVolume,
                                onOpenCategory = viewModel::openSmartCategory,
                                onOpenAnalyzer = {
                                    viewModel.selectTab(BottomNavTab.TOOLS)
                                    viewModel.selectToolScreen(ToolSubScreen.ANALYZER)
                                },
                                onOpenSearch = { viewModel.selectTab(BottomNavTab.BROWSE) },
                                onOpenRecent = viewModel::openItem
                            )

                            BottomNavTab.BROWSE -> BrowseScreen(
                                state = state,
                                onSearchChange = viewModel::onSearchQueryChange,
                                onSelectVolume = viewModel::selectVolume,
                                onClearCategory = viewModel::clearCategory,
                                onNavigateUp = { viewModel.navigateUp() },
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
                                recents = recents,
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
                                },
                                onRestoreVaultItem = viewModel::restoreFromVault,
                                onDeleteVaultItem = viewModel::deleteFromVault,
                                onOpenFile = viewModel::openItem
                            )

                            BottomNavTab.SETTINGS -> SettingsScreen(
                                state = state,
                                onUpdatePreferences = viewModel::updatePreferences,
                                onClearCache = viewModel::clearCache
                            )
                        }
                    }
                }

                // Active Progress Dialog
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

                // Destination Folder Picker for Copy / Move
                pendingCopyOrMove?.let { (isMove, paths) ->
                    AlertDialog(
                        onDismissRequest = { pendingCopyOrMove = null },
                        title = { Text(if (isMove) "Move to current folder?" else "Copy to current folder?") },
                        text = {
                            Text("Target: ${state.currentPath}\nNavigate in Browse to another folder before tapping Confirm if needed.")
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

                // Media / Document / Archive / APK Viewers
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
            }
        }
    }
}
