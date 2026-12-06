package com.folio.files.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.folio.files.BuildConfig
import com.folio.files.data.archive.ApkMetadata
import com.folio.files.data.archive.ZipAndApkEngine
import com.folio.files.data.db.*
import com.folio.files.data.preferences.*
import com.folio.files.data.repository.*
import com.folio.files.media.BackgroundAudioManager
import com.folio.files.security.BiometricVaultGate
import com.folio.files.update.AppReleaseInfo
import com.folio.files.update.GitHubAppUpdater
import com.folio.files.update.UpdateDownloadState
import com.folio.files.update.UpdateInstallEvent
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class BottomNavTab(val label: String) {
    HOME("Files"),
    RECENTS("Recents"),
    TAGS("Tags"),
    TOOLS("Tools"),
    BROWSE("Device storage")
}

enum class ToolSubScreen {
    HUB, ANALYZER, TRASH, SECURE, FAVORITES, CLOUD
}

sealed interface ActiveViewer {
    data class ImageGallery(val items: List<DeviceFileItem>, val initialIndex: Int) : ActiveViewer
    data class MediaPlayback(
        val items: List<DeviceFileItem>,
        val initialIndex: Int,
        val isVideo: Boolean,
        val initialPositionMs: Long = 0L
    ) : ActiveViewer
    data class PdfDocument(val item: DeviceFileItem) : ActiveViewer
    data class TextDocument(val item: DeviceFileItem) : ActiveViewer
    data class ZipArchive(val item: DeviceFileItem) : ActiveViewer
    data class ApkPackage(val item: DeviceFileItem, val metadata: ApkMetadata) : ActiveViewer
    data class Properties(val item: DeviceFileItem) : ActiveViewer
}

data class FileManagerUiState(
    val activeTab: BottomNavTab = BottomNavTab.HOME,
    val showSettings: Boolean = false,
    val toolScreen: ToolSubScreen = ToolSubScreen.HUB,
    val preferences: AppPreferencesState = AppPreferencesState(),
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val currentVolumeIndex: Int = 0,
    val currentPath: String = Environment.getExternalStorageDirectory().absolutePath,
    val activeCategory: SmartCategory? = null,
    val activeCategoryFolder: String? = null,
    val apkTab: ApkSectionTab = ApkSectionTab.NOT_INSTALLED,
    val installedApps: List<InstalledAppItem> = emptyList(),
    val loadingInstalledApps: Boolean = false,
    val searchQuery: String = "",
    val entries: List<DeviceFileItem> = emptyList(),
    val isLoading: Boolean = false,
    val selectedPaths: Set<String> = emptySet(),
    val breakdown: StorageBreakdownSummary? = null,
    val sources: List<SourceShortcut> = emptyList(),
    val recentBatches: List<RecentBatch> = emptyList(),
    val loadingRecents: Boolean = false,
    val recentsSearchQuery: String = "",
    val tagsSearchQuery: String = "",
    val selectedTag: TagEntity? = null,
    val progress: OperationProgress? = null,
    val operationLabel: String = "Working...",
    val progressMinimized: Boolean = false,
    val vaultUnlocked: Boolean = false,
    val activeViewer: ActiveViewer? = null,
    val returnToZip: DeviceFileItem? = null,
    val snackbarMessage: String? = null,
    val availableUpdate: AppReleaseInfo? = null,
    val checkingUpdates: Boolean = false,
    val updateDownloadState: UpdateDownloadState = UpdateDownloadState.Idle,
    val pendingInstallAfterPermission: Boolean = false,
    val showPermissionsOnboarding: Boolean = false,
    val cloudFolderStack: List<Pair<String, String>> = emptyList(),
    val cloudFolderChildren: List<CloudFileEntity> = emptyList(),
    val loadingCloudFolder: Boolean = false
)

class FileManagerViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsStore = AppPreferences(application)
    private val db = FileMetadataDatabase.getInstance(application)
    private val dao = db.dao()
    val repo = AndroidStorageRepository(application, dao)

    private val _uiState = MutableStateFlow(
        FileManagerUiState(
            preferences = prefsStore.load(),
            volumes = repo.getAvailableVolumes(),
            showPermissionsOnboarding = !prefsStore.load().hasCompletedOnboarding
        )
    )
    val uiState: StateFlow<FileManagerUiState> = _uiState.asStateFlow()

    val favorites: StateFlow<List<FavoriteEntity>> = dao.observeFavorites()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val trashEntries: StateFlow<List<TrashEntryEntity>> = dao.observeTrash()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val secureEntries: StateFlow<List<SecureVaultEntity>> = dao.observeSecureVault()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val tags: StateFlow<List<TagEntity>> = dao.observeTags()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val taggedFiles: StateFlow<List<TaggedFileEntity>> = dao.observeTaggedFiles()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val cloudAccounts: StateFlow<List<CloudAccountEntity>> = dao.observeCloudAccounts()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val cloudFiles: StateFlow<List<CloudFileEntity>> = dao.observeCloudFiles()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private var browseJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var lastUpdateCheckMs: Long = 0L

    init {
        ensureDefaultTagsSeeded()
        refreshAll()
        checkForAppUpdates(silent = true)
        viewModelScope.launch {
            GitHubAppUpdater.installEvents.collect { event ->
                when (event) {
                    UpdateInstallEvent.AwaitingUserConfirmation -> {
                        _uiState.update { it.copy(updateDownloadState = UpdateDownloadState.Applying) }
                    }
                    UpdateInstallEvent.Succeeded -> {
                        _uiState.update {
                            it.copy(
                                availableUpdate = null,
                                updateDownloadState = UpdateDownloadState.Idle
                            )
                        }
                        showMessage("Folio Files updated successfully.")
                    }
                    is UpdateInstallEvent.Failed -> {
                        _uiState.update {
                            it.copy(updateDownloadState = UpdateDownloadState.Error(event.message))
                        }
                    }
                }
            }
        }
    }

    private fun ensureDefaultTagsSeeded() {
        viewModelScope.launch {
            if (dao.getTagCount() == 0) {
                dao.insertTag(TagEntity(name = "Important", colorHex = 0xFF3B82F6, isPinned = true, createdAt = 1L))
                dao.insertTag(TagEntity(name = "Work", colorHex = 0xFF10B981, isPinned = false, createdAt = 2L))
                dao.insertTag(TagEntity(name = "Study", colorHex = 0xFF8B5CF6, isPinned = false, createdAt = 3L))
                dao.insertTag(TagEntity(name = "Life", colorHex = 0xFFF59E0B, isPinned = false, createdAt = 4L))
            }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun openSettings() {
        _uiState.update { it.copy(showSettings = true) }
    }

    fun closeSettings() {
        _uiState.update { it.copy(showSettings = false) }
    }

    fun selectTab(tab: BottomNavTab) {
        _uiState.update {
            it.copy(
                activeTab = tab,
                showSettings = false,
                toolScreen = if (tab == BottomNavTab.TOOLS) ToolSubScreen.HUB else it.toolScreen,
                selectedTag = if (tab != BottomNavTab.TAGS) null else it.selectedTag,
                vaultUnlocked = false
            )
        }
        if (tab == BottomNavTab.RECENTS) refreshRecents()
    }

    fun selectToolScreen(screen: ToolSubScreen) {
        _uiState.update {
            it.copy(
                activeTab = BottomNavTab.TOOLS,
                showSettings = false,
                toolScreen = screen,
                vaultUnlocked = if (screen != ToolSubScreen.SECURE) false else it.vaultUnlocked
            )
        }
        if (screen == ToolSubScreen.ANALYZER) refreshBreakdown()
    }

    fun updatePreferences(transform: (AppPreferencesState) -> AppPreferencesState) {
        val updated = transform(_uiState.value.preferences)
        prefsStore.save(updated)
        _uiState.update { it.copy(preferences = updated) }
        loadBrowseItems()
        refreshRecents()
    }

    fun refreshAll() {
        _uiState.update { it.copy(volumes = repo.getAvailableVolumes()) }
        loadBrowseItems()
        refreshBreakdown()
        refreshSources()
        refreshRecents()
        if (_uiState.value.activeCategory == SmartCategory.APK) {
            refreshInstalledApps()
        }
    }

    fun setApkTab(tab: ApkSectionTab) {
        _uiState.update { it.copy(apkTab = tab, selectedPaths = emptySet()) }
        if (tab == ApkSectionTab.INSTALLED && _uiState.value.installedApps.isEmpty()) {
            refreshInstalledApps()
        }
    }

    fun refreshInstalledApps() {
        viewModelScope.launch {
            _uiState.update { it.copy(loadingInstalledApps = true) }
            val apps = repo.queryInstalledApps()
            _uiState.update { it.copy(installedApps = apps, loadingInstalledApps = false) }
        }
    }

    fun toggleProgressMinimized() {
        _uiState.update { it.copy(progressMinimized = !it.progressMinimized) }
    }

    private fun refreshBreakdown() {
        viewModelScope.launch {
            val summary = repo.computeStorageBreakdown()
            _uiState.update { it.copy(breakdown = summary) }
        }
    }

    private fun refreshSources() {
        viewModelScope.launch {
            val list = repo.querySourcesSummary()
            _uiState.update { it.copy(sources = list) }
        }
    }

    fun refreshRecents() {
        viewModelScope.launch {
            _uiState.update { it.copy(loadingRecents = true) }
            val batches = repo.queryRecentTimeline(_uiState.value.preferences.showHidden)
            _uiState.update { it.copy(recentBatches = batches, loadingRecents = false) }
        }
    }

    fun onRecentsSearchChange(q: String) {
        _uiState.update { it.copy(recentsSearchQuery = q) }
    }

    fun onTagsSearchChange(q: String) {
        _uiState.update { it.copy(tagsSearchQuery = q) }
    }

    fun selectTag(tag: TagEntity?) {
        _uiState.update { it.copy(selectedTag = tag) }
    }

    fun createTag(name: String, colorHex: Long = 0xFF3B82F6) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            if (tags.value.any { it.name.equals(trimmed, ignoreCase = true) }) {
                showMessage("Tag \"$trimmed\" already exists.")
                return@launch
            }
            dao.insertTag(TagEntity(name = trimmed, colorHex = colorHex))
            showMessage("Created tag \"$trimmed\".")
        }
    }

    fun deleteTag(tag: TagEntity) {
        viewModelScope.launch {
            dao.deleteAllFilesForTag(tag.id)
            dao.deleteTagById(tag.id)
            if (_uiState.value.selectedTag?.id == tag.id) {
                _uiState.update { it.copy(selectedTag = null) }
            }
            showMessage("Removed tag \"${tag.name}\".")
        }
    }

    fun tagPaths(paths: List<String>, tag: TagEntity) {
        viewModelScope.launch {
            var added = 0
            for (p in paths) {
                val f = File(p)
                if (f.exists()) {
                    dao.addTaggedFile(
                        TaggedFileEntity(
                            tagId = tag.id,
                            filePath = f.absolutePath,
                            fileName = f.name,
                            isDirectory = f.isDirectory
                        )
                    )
                    added++
                }
            }
            clearSelection()
            showMessage("Tagged $added item(s) as \"${tag.name}\".")
        }
    }

    fun untagPath(tagId: Long, path: String) {
        viewModelScope.launch {
            dao.removeTaggedFile(tagId, path)
            showMessage("Removed tag.")
        }
    }

    fun openSourceShortcut(shortcut: SourceShortcut) {
        val dir = File(shortcut.folderPath)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        openDirectory(dir.absolutePath)
    }

    fun connectCloudAccount(provider: String, displayName: String, accountLabel: String, endpointUrl: String) {
        viewModelScope.launch {
            val id = "${provider.lowercase()}_${accountLabel.lowercase().replace(Regex("[^a-z0-9]"), "_")}"
            dao.upsertCloudAccount(
                CloudAccountEntity(
                    id = id,
                    provider = provider,
                    displayName = displayName.ifBlank { provider },
                    accountLabel = accountLabel.ifBlank { "Connected Account" },
                    endpointUrl = endpointUrl.trim(),
                    connected = true
                )
            )
            showMessage("Connected $displayName.")
        }
    }

    fun removeCloudAccount(id: String) {
        viewModelScope.launch {
            dao.deleteCloudAccount(id)
            showMessage("Disconnected cloud account.")
        }
    }

    fun importCloudDocument(uri: Uri) {
        viewModelScope.launch {
            repo.importDocumentUri(uri)
                .onSuccess { imported ->
                    refreshAll()
                    showMessage("Imported \"${imported.name}\" from Cloud into Downloads/Cloud Imports.")
                    openItem(imported)
                }
                .onFailure { err ->
                    showMessage(err.message ?: "Unable to import selected cloud file.")
                }
        }
    }

    fun persistCloudDocuments(uris: List<Uri>, provider: String) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            repo.persistCloudDocumentUris(uris, provider)
                .onSuccess { saved ->
                    if (saved.isNotEmpty()) {
                        showMessage("Connected ${saved.size} file(s) from $provider.")
                    }
                }
                .onFailure { err ->
                    showMessage(err.message ?: "Unable to access selected cloud files.")
                }
        }
    }

    fun persistCloudFolder(treeUri: Uri, provider: String) {
        viewModelScope.launch {
            repo.persistCloudTreeUri(treeUri, provider)
                .onSuccess { folder ->
                    showMessage("Linked \"${folder.name}\" from $provider.")
                    openCloudFile(folder)
                }
                .onFailure { err ->
                    showMessage(err.message ?: "Unable to link cloud folder.")
                }
        }
    }

    fun openCloudFile(item: CloudFileEntity) {
        if (item.isDirectory) {
            viewModelScope.launch {
                _uiState.update { it.copy(loadingCloudFolder = true) }
                repo.listCloudDirectoryChildren(item.uriString)
                    .onSuccess { children ->
                        _uiState.update { st ->
                            val existingIdx = st.cloudFolderStack.indexOfFirst { it.first == item.uriString }
                            val nextStack = if (existingIdx >= 0) {
                                st.cloudFolderStack.take(existingIdx + 1)
                            } else {
                                st.cloudFolderStack + (item.uriString to item.name)
                            }
                            st.copy(
                                cloudFolderStack = nextStack,
                                cloudFolderChildren = children,
                                loadingCloudFolder = false
                            )
                        }
                    }
                    .onFailure { err ->
                        _uiState.update { it.copy(loadingCloudFolder = false) }
                        showMessage(err.message ?: "Unable to browse cloud folder.")
                    }
            }
        } else {
            viewModelScope.launch {
                repo.cacheCloudUriForPreview(item.uriString, item.name, item.mimeType)
                    .onSuccess { previewItem ->
                        openItem(previewItem, listOf(previewItem))
                    }
                    .onFailure { err ->
                        showMessage(err.message ?: "Unable to open cloud file.")
                    }
            }
        }
    }

    fun navigateUpCloudFolder(): Boolean {
        val stack = _uiState.value.cloudFolderStack
        if (stack.isEmpty()) return false
        if (stack.size == 1) {
            _uiState.update { it.copy(cloudFolderStack = emptyList(), cloudFolderChildren = emptyList()) }
            return true
        }
        val parent = stack[stack.size - 2]
        viewModelScope.launch {
            _uiState.update { it.copy(loadingCloudFolder = true) }
            repo.listCloudDirectoryChildren(parent.first)
                .onSuccess { children ->
                    _uiState.update {
                        it.copy(
                            cloudFolderStack = stack.dropLast(1),
                            cloudFolderChildren = children,
                            loadingCloudFolder = false
                        )
                    }
                }
                .onFailure {
                    _uiState.update {
                        it.copy(
                            cloudFolderStack = emptyList(),
                            cloudFolderChildren = emptyList(),
                            loadingCloudFolder = false
                        )
                    }
                }
        }
        return true
    }

    fun saveCloudFileOffline(item: CloudFileEntity) {
        viewModelScope.launch {
            repo.importDocumentUri(Uri.parse(item.uriString))
                .onSuccess { saved ->
                    refreshAll()
                    showMessage("Saved \"${saved.name}\" to Downloads/Cloud Imports.")
                }
                .onFailure { err ->
                    showMessage(err.message ?: "Unable to save offline copy.")
                }
        }
    }

    fun removeCloudFile(uriString: String) {
        viewModelScope.launch {
            dao.deleteCloudFile(uriString)
            showMessage("Removed from Cloud Drives list.")
        }
    }

    fun openPermissionsOnboarding() {
        _uiState.update { it.copy(showPermissionsOnboarding = true) }
    }

    fun completePermissionsOnboarding() {
        updatePreferences { it.copy(hasCompletedOnboarding = true) }
        _uiState.update { it.copy(showPermissionsOnboarding = false) }
    }

    fun selectVolume(index: Int) {
        val vols = _uiState.value.volumes
        val vol = vols.getOrNull(index) ?: return
        browseJob?.cancel()
        _uiState.update {
            it.copy(
                currentVolumeIndex = index,
                currentPath = vol.rootPath,
                activeCategory = null,
                activeCategoryFolder = null,
                searchQuery = "",
                selectedPaths = emptySet(),
                entries = emptyList(),
                isLoading = true,
                activeTab = BottomNavTab.BROWSE,
                showSettings = false,
                vaultUnlocked = false
            )
        }
        loadBrowseItems()
    }

    fun openDirectory(path: String) {
        browseJob?.cancel()
        _uiState.update {
            it.copy(
                currentPath = path,
                activeCategory = null,
                activeCategoryFolder = null,
                searchQuery = "",
                selectedPaths = emptySet(),
                entries = emptyList(),
                isLoading = true,
                activeTab = BottomNavTab.BROWSE,
                showSettings = false,
                vaultUnlocked = false
            )
        }
        loadBrowseItems()
    }

    fun openCategoryFolder(folderPath: String?) {
        browseJob?.cancel()
        _uiState.update {
            it.copy(
                activeCategoryFolder = folderPath,
                searchQuery = "",
                selectedPaths = emptySet(),
                entries = emptyList(),
                isLoading = true
            )
        }
        loadBrowseItems()
    }

    fun navigateUp(): Boolean {
        val state = _uiState.value
        if (state.showSettings) {
            closeSettings()
            return true
        }
        if (state.activeTab == BottomNavTab.TAGS && state.selectedTag != null) {
            selectTag(null)
            return true
        }
        if (state.searchQuery.isNotBlank()) {
            browseJob?.cancel()
            _uiState.update {
                it.copy(searchQuery = "", entries = emptyList(), isLoading = true, selectedPaths = emptySet())
            }
            loadBrowseItems()
            return true
        }
        if (state.activeCategory != null) {
            if (state.activeCategoryFolder != null) {
                openCategoryFolder(null)
                return true
            }
            browseJob?.cancel()
            _uiState.update {
                it.copy(
                    activeCategory = null,
                    activeCategoryFolder = null,
                    entries = emptyList(),
                    selectedPaths = emptySet(),
                    activeTab = BottomNavTab.HOME
                )
            }
            return true
        }
        val rootPath = state.volumes.getOrNull(state.currentVolumeIndex)?.rootPath
            ?: Environment.getExternalStorageDirectory().absolutePath
        if (state.currentPath == rootPath) return false
        val parent = File(state.currentPath).parentFile?.absolutePath ?: return false
        openDirectory(parent)
        return true
    }

    fun openSmartCategory(category: SmartCategory) {
        browseJob?.cancel()
        _uiState.update {
            it.copy(
                activeCategory = category,
                activeCategoryFolder = null,
                apkTab = ApkSectionTab.NOT_INSTALLED,
                searchQuery = "",
                selectedPaths = emptySet(),
                entries = emptyList(),
                isLoading = true,
                activeTab = BottomNavTab.BROWSE,
                showSettings = false,
                vaultUnlocked = false
            )
        }
        loadBrowseItems()
        if (category == SmartCategory.APK) {
            refreshInstalledApps()
        }
    }

    fun clearCategory() {
        browseJob?.cancel()
        _uiState.update {
            it.copy(
                activeCategory = null,
                activeCategoryFolder = null,
                selectedPaths = emptySet(),
                entries = emptyList(),
                isLoading = true
            )
        }
        loadBrowseItems()
    }

    fun onSearchQueryChange(query: String) {
        browseJob?.cancel()
        _uiState.update {
            it.copy(
                searchQuery = query,
                selectedPaths = emptySet(),
                entries = emptyList(),
                isLoading = true
            )
        }
        loadBrowseItems()
    }

    fun loadBrowseItems() {
        browseJob?.cancel()
        browseJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val st = _uiState.value
            val showHidden = st.preferences.showHidden
            val raw = when {
                st.searchQuery.isNotBlank() ->
                    repo.searchFiles(st.currentPath, st.searchQuery, showHidden)
                st.activeCategory == SmartCategory.FAVORITES -> {
                    favorites.value.mapNotNull { fav ->
                        val f = File(fav.path)
                        if (f.exists()) DeviceFileItem(
                            path = f.absolutePath,
                            name = f.name,
                            isDirectory = f.isDirectory,
                            sizeBytes = if (f.isDirectory) 0L else f.length(),
                            modifiedAt = f.lastModified(),
                            mimeType = if (f.isDirectory) "inode/directory" else "application/octet-stream",
                            isHidden = f.name.startsWith(".")
                        ) else null
                    }
                }
                st.activeCategory != null && st.activeCategoryFolder != null ->
                    repo.querySmartCategoryFilesInFolder(st.activeCategory, st.activeCategoryFolder, showHidden)
                st.activeCategory != null ->
                    repo.querySmartCategoryFolders(st.activeCategory, showHidden)
                else -> repo.listDirectory(st.currentPath, showHidden)
            }

            if (!isActive) return@launch
            val sorted = sortItems(raw, st.preferences.sortField, st.preferences.sortAscending)
            _uiState.update { it.copy(entries = sorted, isLoading = false) }
        }
    }

    private fun sortItems(
        items: List<DeviceFileItem>,
        field: SortField,
        asc: Boolean
    ): List<DeviceFileItem> {
        val comparator = when (field) {
            SortField.NAME -> compareBy<DeviceFileItem> { it.name.lowercase() }
            SortField.SIZE -> compareBy<DeviceFileItem> { it.sizeBytes }
            SortField.DATE -> compareBy<DeviceFileItem> { it.modifiedAt }
            SortField.TYPE -> compareBy<DeviceFileItem> { File(it.path).extension.lowercase() }
                .thenBy { it.name.lowercase() }
        }
        val ordered = if (asc) items.sortedWith(comparator) else items.sortedWith(comparator.reversed())
        return ordered.sortedBy { !it.isDirectory }
    }

    fun toggleSelection(path: String) {
        _uiState.update { st ->
            val next = st.selectedPaths.toMutableSet()
            if (!next.add(path)) next.remove(path)
            st.copy(selectedPaths = next)
        }
    }

    fun setSelectedPaths(paths: Set<String>) {
        _uiState.update { it.copy(selectedPaths = paths) }
    }

    fun selectAllOrClear() {
        _uiState.update { st ->
            if (st.selectedPaths.size == st.entries.size) st.copy(selectedPaths = emptySet())
            else st.copy(selectedPaths = st.entries.map { it.path }.toSet())
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedPaths = emptySet()) }
    }

    fun openBackgroundPlayer(asVideo: Boolean = false) {
        val bg = BackgroundAudioManager.state.value
        if (!bg.active || bg.playlist.isEmpty()) return
        val resumePos = bg.positionMs
        if (asVideo) {
            BackgroundAudioManager.stop(getApplication())
        }
        _uiState.update {
            it.copy(
                activeViewer = ActiveViewer.MediaPlayback(
                    items = bg.playlist,
                    initialIndex = bg.currentIndex,
                    isVideo = asVideo,
                    initialPositionMs = resumePos
                )
            )
        }
    }

    fun switchVideoToBackgroundAudio(items: List<DeviceFileItem>, index: Int, positionMs: Long) {
        _uiState.update { it.copy(activeViewer = null) }
        BackgroundAudioManager.startPlayback(
            context = getApplication(),
            items = items,
            startIndex = index,
            startPositionMs = positionMs,
            isVideoAsAudio = true
        )
        showMessage("Playing video audio in background.")
    }

    fun openItem(item: DeviceFileItem, contextList: List<DeviceFileItem>? = null) {
        if (item.isDirectory) {
            val activeCat = _uiState.value.activeCategory
            if (activeCat != null && activeCat != SmartCategory.FAVORITES) {
                openCategoryFolder(item.path)
            } else {
                openDirectory(item.path)
            }
            return
        }

        val ext = File(item.path).extension.lowercase()
        val list = contextList ?: _uiState.value.entries
        val imageExts = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
        val videoExts = setOf("mp4", "mkv", "webm", "3gp", "mov", "avi", "m4v")
        val audioExts = setOf("mp3", "wav", "ogg", "flac", "m4a", "aac", "opus")
        when {
            item.mimeType.startsWith("image/") || ext in imageExts -> {
                val imgs = list.filter {
                    !it.isDirectory && (it.mimeType.startsWith("image/") || File(it.path).extension.lowercase() in imageExts)
                }.ifEmpty { listOf(item) }
                val idx = imgs.indexOfFirst { it.path == item.path }.coerceAtLeast(0)
                _uiState.update { it.copy(activeViewer = ActiveViewer.ImageGallery(imgs, idx)) }
            }
            item.mimeType.startsWith("video/") || ext in videoExts -> {
                BackgroundAudioManager.stop(getApplication())
                val vids = list.filter {
                    !it.isDirectory && (it.mimeType.startsWith("video/") || File(it.path).extension.lowercase() in videoExts)
                }.ifEmpty { listOf(item) }
                val idx = vids.indexOfFirst { it.path == item.path }.coerceAtLeast(0)
                _uiState.update { it.copy(activeViewer = ActiveViewer.MediaPlayback(vids, idx, true)) }
            }
            item.mimeType.startsWith("audio/") || ext in audioExts -> {
                val tracks = list.filter {
                    !it.isDirectory && (it.mimeType.startsWith("audio/") || File(it.path).extension.lowercase() in audioExts)
                }.ifEmpty { listOf(item) }
                val idx = tracks.indexOfFirst { it.path == item.path }.coerceAtLeast(0)
                BackgroundAudioManager.startPlayback(
                    context = getApplication(),
                    items = tracks,
                    startIndex = idx,
                    startPositionMs = 0L,
                    isVideoAsAudio = false
                )
                _uiState.update { it.copy(activeViewer = ActiveViewer.MediaPlayback(tracks, idx, false)) }
            }
            ext == "pdf" -> {
                _uiState.update { it.copy(activeViewer = ActiveViewer.PdfDocument(item)) }
            }
            ext in setOf("txt", "md", "json", "csv", "xml", "log", "kt", "kts", "nomedia") ||
                item.mimeType.startsWith("text/") -> {
                _uiState.update { it.copy(activeViewer = ActiveViewer.TextDocument(item)) }
            }
            ext == "zip" -> {
                _uiState.update { it.copy(activeViewer = ActiveViewer.ZipArchive(item)) }
            }
            ext == "apk" -> {
                val meta = ZipAndApkEngine.inspectApk(getApplication(), File(item.path))
                if (meta != null) {
                    _uiState.update { it.copy(activeViewer = ActiveViewer.ApkPackage(item, meta)) }
                } else {
                    showMessage("Unable to parse APK package.")
                }
            }
            else -> {
                _uiState.update { it.copy(activeViewer = ActiveViewer.Properties(item)) }
            }
        }
    }

    fun previewZipEntry(
        zipItem: DeviceFileItem,
        entryPath: String,
        siblingMediaPaths: List<String> = emptyList()
    ) {
        viewModelScope.launch {
            val zipFile = File(zipItem.path)
            ZipAndApkEngine.extractZipEntryToCache(
                context = getApplication(),
                zipFile = zipFile,
                entryPath = entryPath
            ).onSuccess { cachedFile ->
                val ext = cachedFile.extension.lowercase()
                val mime = android.webkit.MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(ext) ?: "application/octet-stream"
                val virtualItem = DeviceFileItem(
                    path = cachedFile.absolutePath,
                    name = cachedFile.name,
                    isDirectory = false,
                    sizeBytes = cachedFile.length(),
                    modifiedAt = cachedFile.lastModified(),
                    mimeType = mime,
                    isHidden = false,
                    zipSourcePath = zipItem.path,
                    zipEntryPath = entryPath
                )

                val imageExts = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
                val videoExts = setOf("mp4", "mkv", "webm", "3gp", "mov", "avi", "m4v")
                val contextItems = when {
                    (mime.startsWith("image/") || ext in imageExts) && siblingMediaPaths.size > 1 -> {
                        siblingMediaPaths.map { sibPath ->
                            if (sibPath == entryPath) {
                                virtualItem
                            } else {
                                val targetFile = ZipAndApkEngine.getZipPreviewCacheFile(
                                    context = getApplication(),
                                    zipFile = zipFile,
                                    entryPath = sibPath
                                )
                                val sibExt = targetFile.extension.lowercase()
                                val sibMime = android.webkit.MimeTypeMap.getSingleton()
                                    .getMimeTypeFromExtension(sibExt) ?: "image/*"
                                DeviceFileItem(
                                    path = targetFile.absolutePath,
                                    name = targetFile.name,
                                    isDirectory = false,
                                    sizeBytes = if (targetFile.exists()) targetFile.length() else 0L,
                                    modifiedAt = zipItem.modifiedAt,
                                    mimeType = sibMime,
                                    isHidden = false,
                                    zipSourcePath = zipItem.path,
                                    zipEntryPath = sibPath
                                )
                            }
                        }
                    }
                    (mime.startsWith("video/") || ext in videoExts) && siblingMediaPaths.size in 2..8 -> {
                        siblingMediaPaths.mapNotNull { sibPath ->
                            if (sibPath == entryPath) {
                                virtualItem
                            } else {
                                ZipAndApkEngine.extractZipEntryToCache(
                                    context = getApplication(),
                                    zipFile = zipFile,
                                    entryPath = sibPath
                                ).getOrNull()?.let { f ->
                                    val sExt = f.extension.lowercase()
                                    val sMime = android.webkit.MimeTypeMap.getSingleton()
                                        .getMimeTypeFromExtension(sExt) ?: "video/*"
                                    DeviceFileItem(
                                        path = f.absolutePath,
                                        name = f.name,
                                        isDirectory = false,
                                        sizeBytes = f.length(),
                                        modifiedAt = f.lastModified(),
                                        mimeType = sMime,
                                        isHidden = false,
                                        zipSourcePath = zipItem.path,
                                        zipEntryPath = sibPath
                                    )
                                }
                            }
                        }.ifEmpty { listOf(virtualItem) }
                    }
                    else -> listOf(virtualItem)
                }

                _uiState.update { it.copy(returnToZip = zipItem) }
                openItem(virtualItem, contextItems)
            }.onFailure { err ->
                showMessage(err.message ?: "Unable to preview archive entry.")
            }
        }
    }

    fun showProperties(item: DeviceFileItem) {
        _uiState.update { it.copy(activeViewer = ActiveViewer.Properties(item)) }
    }

    fun closeViewer() {
        val parentZip = _uiState.value.returnToZip
        if (parentZip != null && _uiState.value.activeViewer !is ActiveViewer.ZipArchive) {
            _uiState.update {
                it.copy(
                    activeViewer = ActiveViewer.ZipArchive(parentZip),
                    returnToZip = null
                )
            }
        } else {
            _uiState.update { it.copy(activeViewer = null, returnToZip = null) }
        }
    }

    fun createFolder(name: String) {
        viewModelScope.launch {
            repo.createFolder(_uiState.value.currentPath, name)
                .onSuccess {
                    showMessage("Created folder \"$name\".")
                    loadBrowseItems()
                }
                .onFailure { showMessage(it.message ?: "Failed to create folder.") }
        }
    }

    fun createTextFile(name: String, content: String) {
        viewModelScope.launch {
            repo.createTextFile(_uiState.value.currentPath, name, content)
                .onSuccess {
                    showMessage("Saved \"$name\".")
                    loadBrowseItems()
                }
                .onFailure { showMessage(it.message ?: "Failed to create file.") }
        }
    }

    fun renameItem(item: DeviceFileItem, newName: String) {
        viewModelScope.launch {
            repo.renameFile(item.path, newName)
                .onSuccess {
                    showMessage("Renamed to \"$newName\".")
                    loadBrowseItems()
                }
                .onFailure { showMessage(it.message ?: "Rename failed.") }
        }
    }

    fun copyItemsTo(paths: List<String>, destPath: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(operationLabel = "Copying ${paths.size} item(s)", progressMinimized = false) }
            repo.copyFilesWithProgress(paths.map(::File), File(destPath)).collect { prog ->
                _uiState.update { it.copy(progress = if (prog is OperationProgress.Running) prog else null) }
                if (prog is OperationProgress.Completed) {
                    clearSelection()
                    loadBrowseItems()
                    showMessage("Copy complete.")
                } else if (prog is OperationProgress.Failed) {
                    showMessage(prog.message)
                }
            }
        }
    }

    fun moveItemsTo(paths: List<String>, destPath: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(operationLabel = "Moving ${paths.size} item(s)", progressMinimized = false) }
            repo.moveFilesWithProgress(paths.map(::File), File(destPath)).collect { prog ->
                _uiState.update { it.copy(progress = if (prog is OperationProgress.Running) prog else null) }
                if (prog is OperationProgress.Completed) {
                    clearSelection()
                    loadBrowseItems()
                    showMessage("Move complete.")
                } else if (prog is OperationProgress.Failed) {
                    showMessage(prog.message)
                }
            }
        }
    }

    fun deleteToTrash(paths: List<String>) {
        viewModelScope.launch {
            _uiState.update { it.copy(operationLabel = "Moving to Recycle Bin", progressMinimized = false) }
            repo.moveToTrashWithProgress(paths.map(::File)).collect { prog ->
                _uiState.update { it.copy(progress = if (prog is OperationProgress.Running) prog else null) }
                if (prog is OperationProgress.Completed) {
                    clearSelection()
                    refreshAll()
                    showMessage("Moved ${paths.size} item(s) to Recycle Bin.")
                } else if (prog is OperationProgress.Failed) {
                    showMessage(prog.message)
                }
            }
        }
    }

    fun restoreTrash(entry: TrashEntryEntity) {
        viewModelScope.launch {
            repo.restoreFromTrash(entry)
                .onSuccess {
                    refreshAll()
                    showMessage("Restored \"${entry.name}\".")
                }
                .onFailure { showMessage(it.message ?: "Restore failed.") }
        }
    }

    fun deleteTrashPermanently(entry: TrashEntryEntity) {
        viewModelScope.launch {
            repo.deletePermanently(entry)
            refreshAll()
            showMessage("Permanently deleted \"${entry.name}\".")
        }
    }

    fun emptyTrashAll() {
        viewModelScope.launch {
            repo.emptyTrash(trashEntries.value)
            refreshAll()
            showMessage("Recycle Bin emptied.")
        }
    }

    fun toggleFavorite(item: DeviceFileItem) {
        viewModelScope.launch {
            val isFav = favorites.value.any { it.path == item.path }
            if (isFav) {
                dao.removeFavorite(item.path)
                showMessage("Removed from Favorites.")
            } else {
                dao.addFavorite(FavoriteEntity(item.path, item.name, item.isDirectory))
                showMessage("Added to Favorites.")
            }
        }
    }

    fun compressToZip(paths: List<String>, archiveName: String) {
        viewModelScope.launch {
            val finalName = if (archiveName.endsWith(".zip", true)) archiveName else "$archiveName.zip"
            val outZip = File(_uiState.value.currentPath, finalName)
            _uiState.update { it.copy(operationLabel = "Creating $finalName", progressMinimized = false) }
            ZipAndApkEngine.createZip(paths.map(::File), outZip) { done, total ->
                _uiState.update { it.copy(progress = OperationProgress.Running(done, total, finalName)) }
            }.onSuccess {
                _uiState.update { it.copy(progress = null) }
                clearSelection()
                loadBrowseItems()
                showMessage("Created $finalName.")
            }.onFailure {
                _uiState.update { st -> st.copy(progress = null) }
                showMessage(it.message ?: "Compression failed.")
            }
        }
    }

    fun extractZip(item: DeviceFileItem, destPath: String) {
        viewModelScope.launch {
            val folderName = File(item.path).nameWithoutExtension
            val destDir = File(destPath, folderName)
            _uiState.update { it.copy(operationLabel = "Extracting ${item.name}", progressMinimized = false) }
            ZipAndApkEngine.extractZip(File(item.path), destDir) { entryName ->
                _uiState.update { it.copy(progress = OperationProgress.Running(1, 2, entryName)) }
            }.onSuccess {
                _uiState.update { it.copy(progress = null, activeViewer = null, returnToZip = null) }
                loadBrowseItems()
                showMessage("Extracted to ${destDir.name}.")
            }.onFailure {
                _uiState.update { st -> st.copy(progress = null) }
                showMessage(it.message ?: "Extraction failed.")
            }
        }
    }

    fun setupSecurePin(pin: String) {
        val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val salt = bytes.joinToString("") { "%02x".format(it) }
        val hash = BiometricVaultGate.hashPin(pin, salt)
        updatePreferences { it.copy(securePinHash = hash, securePinSalt = salt) }
        _uiState.update { it.copy(vaultUnlocked = true) }
        showMessage("Secure Folder PIN configured.")
    }

    fun verifySecurePin(pin: String): Boolean {
        val prefs = _uiState.value.preferences
        val hash = prefs.securePinHash ?: return false
        val salt = prefs.securePinSalt ?: return false
        val ok = BiometricVaultGate.hashPin(pin, salt) == hash
        if (ok) _uiState.update { it.copy(vaultUnlocked = true) }
        return ok
    }

    fun unlockVaultViaBiometric() {
        _uiState.update { it.copy(vaultUnlocked = true) }
    }

    fun lockVault() {
        _uiState.update { it.copy(vaultUnlocked = false) }
    }

    fun moveToSecureVault(paths: List<String>) {
        if (_uiState.value.preferences.securePinHash == null) {
            showMessage("Set up a Secure Folder PIN in Tools -> Secure Folder first.")
            return
        }
        viewModelScope.launch {
            repo.moveToSecureVault(paths.map(::File))
                .onSuccess { count ->
                    clearSelection()
                    refreshAll()
                    showMessage("Moved $count item(s) to Secure Folder.")
                }
                .onFailure { showMessage(it.message ?: "Failed to move to Secure Folder.") }
        }
    }

    fun restoreFromVault(entry: SecureVaultEntity) {
        viewModelScope.launch {
            repo.restoreFromSecureVault(entry)
                .onSuccess {
                    refreshAll()
                    showMessage("Moved \"${entry.originalName}\" out of Secure Folder.")
                }
                .onFailure { showMessage(it.message ?: "Failed to move item out.") }
        }
    }

    fun deleteFromVault(entry: SecureVaultEntity) {
        viewModelScope.launch {
            repo.deleteFromSecureVault(entry)
            refreshAll()
            showMessage("Deleted \"${entry.originalName}\".")
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            val freed = repo.clearAppCache()
            refreshBreakdown()
            showMessage("Cleared ${formatBytes(freed)} of cache.")
        }
    }

    fun checkForAppUpdatesIfDue() {
        val now = System.currentTimeMillis()
        if (now - lastUpdateCheckMs >= 90_000L) {
            checkForAppUpdates(silent = true)
        }
    }

    fun checkForAppUpdates(silent: Boolean = false) {
        if (_uiState.value.checkingUpdates) return
        lastUpdateCheckMs = System.currentTimeMillis()
        viewModelScope.launch {
            _uiState.update { it.copy(checkingUpdates = true) }
            val configuredRepo = _uiState.value.preferences.githubRepo.trim().ifBlank { BuildConfig.GITHUB_REPO }
            var result = GitHubAppUpdater.checkLatestRelease(configuredRepo)
            if ((result.isFailure || result.getOrNull() == null) && configuredRepo != BuildConfig.GITHUB_REPO) {
                val fallback = GitHubAppUpdater.checkLatestRelease(BuildConfig.GITHUB_REPO)
                if (fallback.getOrNull() != null) result = fallback
            }
            _uiState.update { it.copy(checkingUpdates = false) }

            result.onSuccess { release ->
                if (release != null) {
                    _uiState.update {
                        it.copy(
                            availableUpdate = release,
                            updateDownloadState = UpdateDownloadState.Idle
                        )
                    }
                    val lastTag = _uiState.value.preferences.lastNotifiedReleaseTag
                    if (lastTag != release.tagName) {
                        GitHubAppUpdater.showUpdateNotification(getApplication(), release)
                        updatePreferences { it.copy(lastNotifiedReleaseTag = release.tagName) }
                    }
                } else if (!silent) {
                    showMessage("You're on the latest version (Version 1 · v${BuildConfig.VERSION_NAME}).")
                }
            }.onFailure { err ->
                if (!silent) {
                    showMessage(err.message ?: "Unable to check for updates.")
                }
            }
        }
    }

    fun dismissUpdatePrompt() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _uiState.update {
            it.copy(
                availableUpdate = null,
                updateDownloadState = UpdateDownloadState.Idle,
                pendingInstallAfterPermission = false
            )
        }
    }

    fun setPendingInstallAfterPermission(pending: Boolean) {
        _uiState.update { it.copy(pendingInstallAfterPermission = pending) }
    }

    fun startInAppUpdate(context: Context) {
        val release = _uiState.value.availableUpdate ?: return
        val currentDl = _uiState.value.updateDownloadState
        if (currentDl is UpdateDownloadState.Downloading || currentDl is UpdateDownloadState.Applying) {
            return
        }

        if (!GitHubAppUpdater.canInstallPackages(context)) {
            setPendingInstallAfterPermission(true)
            context.startActivity(GitHubAppUpdater.buildInstallPermissionIntent(context))
            showMessage("Allow 'Install unknown apps' to update inside Folio Files.")
            return
        }

        setPendingInstallAfterPermission(false)
        updateDownloadJob?.cancel()
        updateDownloadJob = viewModelScope.launch {
            GitHubAppUpdater.downloadAndApplyUpdate(context.applicationContext, release).collect { dlState ->
                _uiState.update { it.copy(updateDownloadState = dlState) }
            }
        }
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var idx = 0
    while (value >= 1024.0 && idx < units.lastIndex) {
        value /= 1024.0
        idx++
    }
    return if (idx == 0) "${bytes} B" else String.format(Locale.US, "%.1f %s", value, units[idx])
}

fun formatTimestamp(ms: Long): String =
    SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault()).format(Date(ms))
