package com.folio.files.ui

import android.Manifest
import android.accounts.AccountManager
import android.app.Activity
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import com.folio.files.BuildConfig
import com.folio.files.data.preferences.ThemeMode
import com.folio.files.data.preferences.ViewMode
import com.folio.files.data.repository.DeviceFileItem
import com.folio.files.data.repository.OperationProgress
import com.folio.files.media.BackgroundAudioManager
import com.folio.files.media.BackgroundPlaybackState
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
    background = Color(0xFFF6F7F9),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFF6F7F9),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFEFF2F6),
    onSurfaceVariant = Color(0xFF64748B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF6F7F9),
    surfaceContainerHigh = Color(0xFFEDF1F5),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0)
)

private val FolioDarkColors = darkColorScheme(
    primary = Color(0xFF3B82F6),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1E3A8A),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF9CA3AF),
    onSecondary = Color(0xFF09090B),
    secondaryContainer = Color(0xFF1E293B),
    onSecondaryContainer = Color(0xFFE2E8F0),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF1C1C21),
    onSurfaceVariant = Color(0xFF9CA3AF),
    surfaceContainerLowest = Color(0xFF121214),
    surfaceContainerLow = Color(0xFF16161A),
    surfaceContainer = Color(0xFF121214),
    surfaceContainerHigh = Color(0xFF1C1C22),
    outline = Color(0xFF2E2E36),
    outlineVariant = Color(0xFF222228)
)

private val BOTTOM_TABS = listOf(
    BottomNavTab.HOME,
    BottomNavTab.RECENTS,
    BottomNavTab.TAGS,
    BottomNavTab.TOOLS
)

class MainActivity : FragmentActivity() {

    private val viewModel: FileManagerViewModel by viewModels()
    private var hasPermissionState by mutableStateOf(false)
    private var permissionTick by mutableIntStateOf(0)

    private fun hasStorageAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    private fun hasNotificationAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(GitHubAppUpdater.EXTRA_OPEN_UPDATE, false)) {
            viewModel.checkForAppUpdates(silent = false)
        }
    }

    override fun onResume() {
        super.onResume()
        hasPermissionState = hasStorageAccess()
        permissionTick++
        viewModel.refreshAll()
        viewModel.checkForAppUpdatesIfDue()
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
        if (intent?.getBooleanExtra(GitHubAppUpdater.EXTRA_OPEN_UPDATE, false) == true) {
            viewModel.checkForAppUpdates(silent = false)
        }

        setContent {
            val state by viewModel.uiState.collectAsState()
            val favorites by viewModel.favorites.collectAsState()
            val trash by viewModel.trashEntries.collectAsState()
            val secureItems by viewModel.secureEntries.collectAsState()
            val tags by viewModel.tags.collectAsState()
            val taggedFiles by viewModel.taggedFiles.collectAsState()
            val cloudAccounts by viewModel.cloudAccounts.collectAsState()
            val cloudFiles by viewModel.cloudFiles.collectAsState()
            val bgPlayback by BackgroundAudioManager.state.collectAsState()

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

            val runtimePermsLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) {
                hasPermissionState = hasStorageAccess()
                permissionTick++
                viewModel.refreshAll()
            }

            var cloudPickerProvider by remember { mutableStateOf("Google Drive") }

            val cloudMultiDocPickerLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenMultipleDocuments()
            ) { uris ->
                if (uris.isNotEmpty()) {
                    viewModel.persistCloudDocuments(uris, cloudPickerProvider)
                }
            }

            val cloudTreePickerLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocumentTree()
            ) { treeUri ->
                treeUri?.let { viewModel.persistCloudFolder(it, cloudPickerProvider) }
            }

            val launchCloudMultiPicker: (String) -> Unit = { provider ->
                cloudPickerProvider = provider
                cloudMultiDocPickerLauncher.launch(arrayOf("*/*"))
            }

            val launchCloudFolderPicker: (String) -> Unit = { provider ->
                cloudPickerProvider = provider
                cloudTreePickerLauncher.launch(null)
            }

            val googleAccountLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) { result ->
                if (result.resultCode == Activity.RESULT_OK) {
                    val email = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
                    if (!email.isNullOrBlank()) {
                        viewModel.connectCloudAccount(
                            provider = "Google Drive",
                            displayName = email.substringBefore('@'),
                            accountLabel = email,
                            endpointUrl = "https://drive.google.com"
                        )
                        viewModel.showMessage("Signed in as $email")
                    }
                }
            }

            val launchContinueWithGoogle: () -> Unit = {
                val launched = runCatching {
                    @Suppress("DEPRECATION")
                    val intent = AccountManager.newChooseAccountIntent(
                        null,
                        null,
                        arrayOf("com.google"),
                        null,
                        null,
                        null,
                        null
                    )
                    googleAccountLauncher.launch(intent)
                }.isSuccess
                if (!launched) {
                    launchCloudFolderPicker("Google Drive")
                }
            }

            val requestPermissionsAction = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    startActivity(intent)
                } else {
                    runtimePermsLauncher.launch(
                        arrayOf(
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE
                        )
                    )
                }
            }

            val requestNotificationPermAction = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    runtimePermsLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                }
            }

            val requestInstallPermAction = {
                startActivity(GitHubAppUpdater.buildInstallPermissionIntent(this@MainActivity))
            }

            var pendingCopyOrMove by remember { mutableStateOf<Pair<Boolean, List<String>>?>(null) }
            var topMenuExpanded by remember { mutableStateOf(false) }
            val snackbarHostState = remember { SnackbarHostState() }

            LaunchedEffect(state.snackbarMessage) {
                state.snackbarMessage?.let { msg ->
                    snackbarHostState.showSnackbar(msg)
                    viewModel.clearMessage()
                }
            }

            val canHandleBack = state.showSettings ||
                state.activeTab == BottomNavTab.BROWSE ||
                (state.activeTab == BottomNavTab.TAGS && state.selectedTag != null) ||
                (state.activeTab == BottomNavTab.TOOLS && state.toolScreen != ToolSubScreen.HUB)

            BackHandler(enabled = canHandleBack) {
                when {
                    state.showSettings -> viewModel.closeSettings()
                    state.activeTab == BottomNavTab.BROWSE -> {
                        if (!viewModel.navigateUp()) viewModel.selectTab(BottomNavTab.HOME)
                    }
                    state.activeTab == BottomNavTab.TAGS && state.selectedTag != null -> {
                        viewModel.selectTag(null)
                    }
                    state.activeTab == BottomNavTab.TOOLS && state.toolScreen == ToolSubScreen.CLOUD && state.cloudFolderStack.isNotEmpty() -> {
                        viewModel.navigateUpCloudFolder()
                    }
                    state.activeTab == BottomNavTab.TOOLS && state.toolScreen != ToolSubScreen.HUB -> {
                        viewModel.selectToolScreen(ToolSubScreen.HUB)
                    }
                }
            }

            val headerTitle = when {
                state.showSettings -> "Settings"
                state.activeTab == BottomNavTab.HOME -> "Folio Files"
                state.activeTab == BottomNavTab.RECENTS -> "Recents"
                state.activeTab == BottomNavTab.TAGS -> state.selectedTag?.name ?: "Tag"
                state.activeTab == BottomNavTab.BROWSE -> {
                    state.activeCategory?.let {
                        it.name.lowercase().replaceFirstChar { c -> c.uppercase() }
                    } ?: state.volumes.getOrNull(state.currentVolumeIndex)?.label ?: "Device storage"
                }
                state.activeTab == BottomNavTab.TOOLS -> when (state.toolScreen) {
                    ToolSubScreen.HUB -> "Tools"
                    ToolSubScreen.CLOUD -> "Cloud Drives"
                    ToolSubScreen.ANALYZER -> "Storage Analyzer"
                    ToolSubScreen.TRASH -> "Recently deleted"
                    ToolSubScreen.SECURE -> "Secure Folder"
                    ToolSubScreen.FAVORITES -> "Favorites"
                }
                else -> "Folio Files"
            }

            val showBackButton = canHandleBack

            MaterialTheme(colorScheme = colorScheme) {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = {
                        TopAppBar(
                            navigationIcon = {
                                if (showBackButton) {
                                    IconButton(onClick = {
                                        when {
                                            state.showSettings -> viewModel.closeSettings()
                                            state.activeTab == BottomNavTab.BROWSE -> {
                                                if (!viewModel.navigateUp()) viewModel.selectTab(BottomNavTab.HOME)
                                            }
                                            state.activeTab == BottomNavTab.TAGS && state.selectedTag != null -> {
                                                viewModel.selectTag(null)
                                            }
                                            state.activeTab == BottomNavTab.TOOLS && state.toolScreen == ToolSubScreen.CLOUD && state.cloudFolderStack.isNotEmpty() -> {
                                                viewModel.navigateUpCloudFolder()
                                            }
                                            state.activeTab == BottomNavTab.TOOLS && state.toolScreen != ToolSubScreen.HUB -> {
                                                viewModel.selectToolScreen(ToolSubScreen.HUB)
                                            }
                                        }
                                    }) {
                                        Icon(Icons.Outlined.ArrowBack, contentDescription = "Back")
                                    }
                                }
                            },
                            title = {
                                if (!showBackButton && state.activeTab == BottomNavTab.HOME) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        FolioAppBarIcon(size = 30.dp)
                                        Text(
                                            text = headerTitle,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                } else {
                                    Text(
                                        text = headerTitle,
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            },
                            actions = {
                                if (!state.showSettings) {
                                    IconButton(onClick = viewModel::openSettings) {
                                        Icon(
                                            Icons.Outlined.Settings,
                                            contentDescription = "Settings"
                                        )
                                    }
                                    Box {
                                        IconButton(onClick = { topMenuExpanded = true }) {
                                            Icon(
                                                Icons.Outlined.MoreVert,
                                                contentDescription = "More options"
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = topMenuExpanded,
                                            onDismissRequest = { topMenuExpanded = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Device storage") },
                                                leadingIcon = { Icon(Icons.Outlined.Smartphone, contentDescription = null) },
                                                onClick = {
                                                    topMenuExpanded = false
                                                    viewModel.selectVolume(0)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Cloud Drives") },
                                                leadingIcon = { Icon(Icons.Outlined.CloudQueue, contentDescription = null) },
                                                onClick = {
                                                    topMenuExpanded = false
                                                    viewModel.selectToolScreen(ToolSubScreen.CLOUD)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        if (state.preferences.showHidden) "Hide hidden files" else "Display hidden files"
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        if (state.preferences.showHidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                                        contentDescription = null
                                                    )
                                                },
                                                onClick = {
                                                    topMenuExpanded = false
                                                    viewModel.updatePreferences { it.copy(showHidden = !it.showHidden) }
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Settings") },
                                                leadingIcon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                                                onClick = {
                                                    topMenuExpanded = false
                                                    viewModel.openSettings()
                                                }
                                            )
                                        }
                                    }
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background,
                                titleContentColor = MaterialTheme.colorScheme.onBackground
                            )
                        )
                    },
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!state.showSettings) {
                            Column {
                                if (bgPlayback.active && bgPlayback.currentItem != null && state.activeViewer !is ActiveViewer.MediaPlayback) {
                                    MiniMediaPlayerBar(
                                        state = bgPlayback,
                                        onOpen = { viewModel.openBackgroundPlayer(asVideo = false) },
                                        onTogglePlayPause = { BackgroundAudioManager.togglePlayPause(this@MainActivity) },
                                        onNext = { BackgroundAudioManager.skipNext(this@MainActivity) },
                                        onClose = { BackgroundAudioManager.stop(this@MainActivity) }
                                    )
                                }
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.background,
                                    tonalElevation = 0.dp
                                ) {
                                    BOTTOM_TABS.forEach { tab ->
                                        val icon = when (tab) {
                                            BottomNavTab.HOME -> Icons.Outlined.Folder
                                            BottomNavTab.RECENTS -> Icons.Outlined.Schedule
                                            BottomNavTab.TAGS -> Icons.Outlined.BookmarkBorder
                                            BottomNavTab.TOOLS -> Icons.Outlined.Tune
                                            BottomNavTab.BROWSE -> Icons.Outlined.Folder
                                        }
                                        val selected = state.activeTab == tab ||
                                            (tab == BottomNavTab.HOME && state.activeTab == BottomNavTab.BROWSE)
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { viewModel.selectTab(tab) },
                                            icon = { Icon(icon, contentDescription = tab.label) },
                                            label = { Text(tab.label, maxLines = 1) },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = MaterialTheme.colorScheme.onBackground,
                                                selectedTextColor = MaterialTheme.colorScheme.onBackground,
                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                indicatorColor = MaterialTheme.colorScheme.surfaceVariant
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                ) { padding ->
                    Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                        if (state.showSettings) {
                            SettingsScreen(
                                state = state,
                                onUpdatePreferences = viewModel::updatePreferences,
                                onClearCache = viewModel::clearCache,
                                onCheckUpdates = { viewModel.checkForAppUpdates(silent = false) },
                                onOpenPermissionsSetup = viewModel::openPermissionsOnboarding
                            )
                        } else {
                            when (state.activeTab) {
                                BottomNavTab.HOME -> HomeScreen(
                                    volumes = state.volumes,
                                    breakdown = state.breakdown,
                                    sources = state.sources,
                                    cloudAccounts = cloudAccounts,
                                    cloudFilesCount = cloudFiles.size,
                                    favorites = favorites,
                                    trashCount = trash.size,
                                    vaultCount = secureItems.size,
                                    hasStoragePermission = hasPermissionState,
                                    onRequestPermission = requestPermissionsAction,
                                    onOpenVolume = viewModel::selectVolume,
                                    onOpenCategory = viewModel::openSmartCategory,
                                    onOpenSource = viewModel::openSourceShortcut,
                                    onOpenCloudHub = { viewModel.selectToolScreen(ToolSubScreen.CLOUD) },
                                    onOpenCloudPicker = { launchCloudMultiPicker("Google Drive") },
                                    onOpenSecureVault = { viewModel.selectToolScreen(ToolSubScreen.SECURE) },
                                    onOpenRecycleBin = { viewModel.selectToolScreen(ToolSubScreen.TRASH) },
                                    onOpenAnalyzer = { viewModel.selectToolScreen(ToolSubScreen.ANALYZER) },
                                    onOpenSearch = { viewModel.selectVolume(0) }
                                )

                                BottomNavTab.RECENTS -> RecentsScreen(
                                    batches = state.recentBatches,
                                    loading = state.loadingRecents,
                                    searchQuery = state.recentsSearchQuery,
                                    onSearchChange = viewModel::onRecentsSearchChange,
                                    onOpenFile = { item, list -> viewModel.openItem(item, list) },
                                    onOpenFolder = viewModel::openDirectory,
                                    onRefresh = viewModel::refreshRecents
                                )

                                BottomNavTab.TAGS -> TagsScreen(
                                    tags = tags,
                                    taggedFiles = taggedFiles,
                                    selectedTag = state.selectedTag,
                                    searchQuery = state.tagsSearchQuery,
                                    onSearchChange = viewModel::onTagsSearchChange,
                                    onSelectTag = viewModel::selectTag,
                                    onCreateTag = viewModel::createTag,
                                    onDeleteTag = viewModel::deleteTag,
                                    onUntagFile = viewModel::untagPath,
                                    onOpenFile = { item, list -> viewModel.openItem(item, list) }
                                )

                                BottomNavTab.BROWSE -> BrowseScreen(
                                    state = state,
                                    tags = tags,
                                    onSearchChange = viewModel::onSearchQueryChange,
                                    onSelectVolume = viewModel::selectVolume,
                                    onSelectCategoryFolder = viewModel::openCategoryFolder,
                                    onSelectApkTab = viewModel::setApkTab,
                                    onLaunchInstalledApp = { app ->
                                        if (!viewModel.repo.launchInstalledApp(app.packageName)) {
                                            viewModel.showMessage("No launchable activity for ${app.appName}.")
                                        }
                                    },
                                    onAppInfoInstalledApp = { app ->
                                        viewModel.repo.openAppInfo(app.packageName)
                                    },
                                    onShareInstalledApk = { app ->
                                        if (app.apkPath.isNotBlank()) {
                                            viewModel.repo.shareFile(File(app.apkPath), "application/vnd.android.package-archive")
                                        }
                                    },
                                    onUninstallInstalledApp = { app ->
                                        viewModel.repo.uninstallPackage(app.packageName)
                                    },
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
                                    onOpenItem = { item -> viewModel.openItem(item) },
                                    onToggleSelect = viewModel::toggleSelection,
                                    onSetSelectedPaths = viewModel::setSelectedPaths,
                                    onSelectAllOrClear = viewModel::selectAllOrClear,
                                    onRenameItem = viewModel::renameItem,
                                    onCopyPaths = { paths -> pendingCopyOrMove = false to paths },
                                    onMovePaths = { paths -> pendingCopyOrMove = true to paths },
                                    onCompressPaths = viewModel::compressToZip,
                                    onFavoriteItem = viewModel::toggleFavorite,
                                    onTagPaths = viewModel::tagPaths,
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
                                    cloudAccounts = cloudAccounts,
                                    cloudFiles = cloudFiles,
                                    onNavigateSubScreen = viewModel::selectToolScreen,
                                    onContinueWithGoogle = launchContinueWithGoogle,
                                    onOpenCloudFolderPicker = launchCloudFolderPicker,
                                    onOpenCloudMultiPicker = launchCloudMultiPicker,
                                    onOpenCloudItem = viewModel::openCloudFile,
                                    onNavigateUpCloudFolder = { viewModel.navigateUpCloudFolder() },
                                    onSaveCloudOffline = viewModel::saveCloudFileOffline,
                                    onRemoveCloudFile = viewModel::removeCloudFile,
                                    onConnectCloudAccount = viewModel::connectCloudAccount,
                                    onRemoveCloudAccount = viewModel::removeCloudAccount,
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
                                    onOpenFile = { item -> viewModel.openItem(item) }
                                )
                            }
                        }

                        val prog = state.progress
                        AnimatedVisibility(
                            visible = prog is OperationProgress.Running,
                            enter = slideInVertically { it } + fadeIn(),
                            exit = slideOutVertically { it } + fadeOut(),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            if (prog is OperationProgress.Running) {
                                val fraction = (prog.processed.toFloat() / prog.total.coerceAtLeast(1)).coerceIn(0f, 1f)
                                if (state.progressMinimized) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                        shadowElevation = 6.dp,
                                        modifier = Modifier.clickable { viewModel.toggleProgressMinimized() }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                            Text(
                                                text = "${state.operationLabel} · ${prog.processed}/${prog.total}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Icon(
                                                Icons.Outlined.OpenInFull,
                                                contentDescription = "Expand",
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        shadowElevation = 8.dp,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(18.dp),
                                                    strokeWidth = 2.dp
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = state.operationLabel,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1
                                                    )
                                                    Text(
                                                        text = prog.currentFile,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Text(
                                                    text = "${prog.processed}/${prog.total}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                IconButton(
                                                    onClick = viewModel::toggleProgressMinimized,
                                                    modifier = Modifier.size(30.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Outlined.Minimize,
                                                        contentDescription = "Minimize",
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                            LinearProgressIndicator(
                                                progress = { fraction },
                                                modifier = Modifier.fillMaxWidth().height(6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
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

                val favPaths = remember(favorites) { favorites.map { it.path }.toSet() }
                state.activeViewer?.let { viewer ->
                    ViewerHost(
                        viewer = viewer,
                        favoritePaths = favPaths,
                        onClose = viewModel::closeViewer,
                        onSaveText = { item, text ->
                            File(item.path).writeText(text)
                            viewModel.showMessage("Saved ${item.name}")
                        },
                        onExtractZip = { item ->
                            viewModel.extractZip(item, state.currentPath)
                        },
                        onPreviewZipEntry = { zipItem, entryPath, siblings ->
                            viewModel.previewZipEntry(zipItem, entryPath, siblings)
                        },
                        onInstallApk = { item ->
                            viewModel.repo.installApk(File(item.path))
                        },
                        onShare = { item ->
                            viewModel.repo.shareFile(File(item.path), item.mimeType)
                        },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onDeleteItem = { item ->
                            viewModel.deleteToTrash(listOf(item.path))
                        },
                        onSwitchVideoToBackgroundAudio = viewModel::switchVideoToBackgroundAudio,
                        onSwitchBackgroundAudioToVideo = {
                            viewModel.openBackgroundPlayer(asVideo = true)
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
                                    text = "Installed: Version 1 (v${BuildConfig.VERSION_NAME})  •  Size: ${formatBytes(update.apkSizeBytes)}",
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

                if (state.showPermissionsOnboarding) {
                    val notifGranted = remember(permissionTick) { hasNotificationAccess() }
                    val installGranted = remember(permissionTick) { GitHubAppUpdater.canInstallPackages(this@MainActivity) }
                    PermissionsOnboardingDialog(
                        storageGranted = hasPermissionState,
                        notificationsGranted = notifGranted,
                        installUpdatesGranted = installGranted,
                        onGrantStorage = requestPermissionsAction,
                        onGrantNotifications = requestNotificationPermAction,
                        onGrantInstallUpdates = requestInstallPermAction,
                        onDone = viewModel::completePermissionsOnboarding
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionsOnboardingDialog(
    storageGranted: Boolean,
    notificationsGranted: Boolean,
    installUpdatesGranted: Boolean,
    onGrantStorage: () -> Unit,
    onGrantNotifications: () -> Unit,
    onGrantInstallUpdates: () -> Unit,
    onDone: () -> Unit
) {
    val pulse = rememberInfiniteTransition(label = "PermShield")
    val haloScale by pulse.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "PermHaloScale"
    )

    Dialog(
        onDismissRequest = onDone,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f))
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                tonalElevation = 8.dp,
                modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(modifier = Modifier.size(86.dp), contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(78.dp)
                                .scale(haloScale)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                                            Color.Transparent
                                        )
                                    )
                                )
                        )
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.primary,
                            shadowElevation = 6.dp,
                            modifier = Modifier.size(60.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Outlined.VerifiedUser,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Welcome to Folio Files",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Allow these permissions once so Folio Files can manage your storage, notify you of GitHub releases, and update smoothly in-app.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }

                    PermissionSetupItem(
                        icon = Icons.Outlined.FolderOpen,
                        title = "All Files & Media Storage",
                        subtitle = "Browse folders, photos, videos, APKs, archives & Recycle Bin",
                        granted = storageGranted,
                        onAllow = onGrantStorage
                    )

                    PermissionSetupItem(
                        icon = Icons.Outlined.NotificationsActive,
                        title = "Update Notifications",
                        subtitle = "Get alerted immediately when a new GitHub update ships",
                        granted = notificationsGranted,
                        onAllow = onGrantNotifications
                    )

                    PermissionSetupItem(
                        icon = Icons.Outlined.SystemUpdate,
                        title = "In-App Updates",
                        subtitle = "Install verified Folio Files updates directly from Settings or popup",
                        granted = installUpdatesGranted,
                        onAllow = onGrantInstallUpdates
                    )

                    Button(
                        onClick = onDone,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text(
                            text = if (storageGranted && notificationsGranted && installUpdatesGranted) {
                                "All Set · Start Using Folio Files"
                            } else {
                                "Continue to Folio Files"
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionSetupItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    onAllow: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(
            1.dp,
            if (granted) Color(0xFF10B981).copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (granted) Color(0xFF10B981).copy(alpha = 0.16f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (granted) Color(0xFF10B981) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (granted) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFF10B981).copy(alpha = 0.16f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = "Granted", tint = Color(0xFF10B981), modifier = Modifier.size(15.dp))
                        Text("Allowed", style = MaterialTheme.typography.labelSmall, color = Color(0xFF10B981), fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                FilledTonalButton(
                    onClick = onAllow,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Allow")
                }
            }
        }
    }
}

@Composable
private fun MiniMediaPlayerBar(
    state: BackgroundPlaybackState,
    onOpen: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    val current = state.currentItem ?: return
    val progress = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(2.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (state.isVideoAsAudio) Icons.Outlined.Headset else Icons.Outlined.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = current.name,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (state.isVideoAsAudio) "Video playing as background audio" else "Playing in background",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = if (state.isPlaying) "Pause" else "Play"
                    )
                }
                if (state.playlist.size > 1) {
                    IconButton(onClick = onNext, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Outlined.SkipNext, contentDescription = "Next")
                    }
                }
                IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Stop")
                }
            }
        }
    }
}
