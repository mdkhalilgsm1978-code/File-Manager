package com.folio.files.data.repository

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.folio.files.data.db.CloudAccountEntity
import com.folio.files.data.db.CloudFileEntity
import com.folio.files.data.db.FileMetadataDao
import com.folio.files.data.db.SecureVaultEntity
import com.folio.files.data.db.TrashEntryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

data class StorageVolumeInfo(
    val id: String,
    val label: String,
    val rootPath: String,
    val totalBytes: Long,
    val freeBytes: Long,
    val isRemovable: Boolean
)

data class DeviceFileItem(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedAt: Long,
    val mimeType: String,
    val isHidden: Boolean,
    val contentUri: Uri? = null,
    val itemCount: Int = 0,
    val previewPath: String? = null,
    val previewIsVideo: Boolean = false
)

data class CategoryStat(
    val count: Int = 0,
    val bytes: Long = 0L
)

data class CategoryBreakdown(
    val label: String,
    val bytes: Long,
    val count: Int,
    val colorHex: Long
)

data class StorageBreakdownSummary(
    val totalVolumeBytes: Long,
    val usedVolumeBytes: Long,
    val categories: List<CategoryBreakdown>,
    val largestFiles: List<DeviceFileItem>,
    val cacheBytes: Long,
    val tileStats: Map<SmartCategory, CategoryStat> = emptyMap()
)

sealed interface OperationProgress {
    data class Running(val processed: Int, val total: Int, val currentFile: String) : OperationProgress
    data object Completed : OperationProgress
    data class Failed(val message: String) : OperationProgress
}

enum class SmartCategory {
    IMAGES, VIDEOS, AUDIO, DOCUMENTS, DOWNLOADS, APK, ARCHIVES, RECENT, LARGE, FAVORITES
}

enum class ApkSectionTab {
    NOT_INSTALLED, INSTALLED
}

data class InstalledAppItem(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val apkPath: String,
    val sizeBytes: Long,
    val installedAt: Long,
    val isSystemApp: Boolean
)

data class SourceShortcut(
    val id: String,
    val label: String,
    val folderPath: String,
    val itemCount: Int,
    val exists: Boolean
)

data class RecentBatch(
    val id: String,
    val dateBucket: String,
    val folderName: String,
    val folderPath: String,
    val timeLabel: String,
    val latestTimestamp: Long,
    val items: List<DeviceFileItem>
)

class AndroidStorageRepository(
    private val context: Context,
    private val dao: FileMetadataDao
) {
    private val trashDir: File
        get() = File(context.filesDir, ".folio_trash").apply { mkdirs() }

    private val vaultDir: File
        get() = File(context.filesDir, ".folio_secure_vault").apply { mkdirs() }

    private suspend fun scanMediaPaths(paths: List<String>) {
        if (paths.isEmpty()) return
        withTimeoutOrNull(1500L) {
            suspendCancellableCoroutine { cont ->
                var remaining = paths.size
                MediaScannerConnection.scanFile(
                    context,
                    paths.toTypedArray(),
                    null
                ) { _, _ ->
                    remaining--
                    if (remaining <= 0 && cont.isActive) {
                        cont.resume(Unit)
                    }
                }
            }
        }
    }

    private fun collectScannablePaths(file: File): List<String> {
        if (!file.exists()) return listOf(file.absolutePath)
        if (!file.isDirectory) return listOf(file.absolutePath)
        val list = file.walkTopDown().filter { it.isFile }.map { it.absolutePath }.take(100).toList()
        return list.ifEmpty { listOf(file.absolutePath) }
    }

    fun getAvailableVolumes(): List<StorageVolumeInfo> {
        val volumes = mutableListOf<StorageVolumeInfo>()
        val internalRoot = Environment.getExternalStorageDirectory()
        if (internalRoot.exists()) {
            val internalStat = StatFs(internalRoot.absolutePath)
            volumes += StorageVolumeInfo(
                id = "internal",
                label = "Internal Storage",
                rootPath = internalRoot.absolutePath,
                totalBytes = internalStat.totalBytes,
                freeBytes = internalStat.availableBytes,
                isRemovable = false
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val sm = context.getSystemService(StorageManager::class.java)
            sm?.storageVolumes?.forEach { vol ->
                val dir = vol.directory
                if (vol.isRemovable && dir != null && dir.exists()) {
                    val stat = StatFs(dir.absolutePath)
                    volumes += StorageVolumeInfo(
                        id = vol.uuid ?: dir.name,
                        label = vol.getDescription(context) ?: "SD Card",
                        rootPath = dir.absolutePath,
                        totalBytes = stat.totalBytes,
                        freeBytes = stat.availableBytes,
                        isRemovable = true
                    )
                }
            }
        }
        return volumes
    }

    private fun File.toDeviceFileItem(): DeviceFileItem {
        val ext = extension.lowercase()
        val mime = if (isDirectory) "inode/directory"
        else MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        return DeviceFileItem(
            path = absolutePath,
            name = name,
            isDirectory = isDirectory,
            sizeBytes = if (isDirectory) 0L else length(),
            modifiedAt = lastModified(),
            mimeType = mime,
            isHidden = isHidden || name.startsWith(".")
        )
    }

    suspend fun listDirectory(path: String, showHidden: Boolean): List<DeviceFileItem> =
        withContext(Dispatchers.IO) {
            val dir = File(path)
            if (!dir.exists() || !dir.isDirectory) return@withContext emptyList()
            val vaultCanonical = vaultDir.canonicalPath
            val trashCanonical = trashDir.canonicalPath

            (dir.listFiles() ?: emptyArray())
                .asSequence()
                .filter { file ->
                    val canonical = file.canonicalPath
                    canonical != vaultCanonical &&
                        canonical != trashCanonical &&
                        (showHidden || !file.name.startsWith("."))
                }
                .map { it.toDeviceFileItem() }
                .sortedWith(compareBy<DeviceFileItem> { !it.isDirectory }.thenBy { it.name.lowercase() })
                .toList()
        }

    suspend fun searchFiles(rootPath: String, query: String, showHidden: Boolean): List<DeviceFileItem> =
        withContext(Dispatchers.IO) {
            val q = query.trim().lowercase()
            if (q.isEmpty()) return@withContext emptyList()
            val root = File(rootPath)
            if (!root.exists()) return@withContext emptyList()

            val vaultCanonical = vaultDir.canonicalPath
            val trashCanonical = trashDir.canonicalPath
            val results = mutableListOf<DeviceFileItem>()

            root.walkTopDown()
                .onEnter { dir ->
                    val c = dir.canonicalPath
                    c != vaultCanonical &&
                        c != trashCanonical &&
                        dir.name != "Android" &&
                        (showHidden || !dir.name.startsWith("."))
                }
                .filter { file ->
                    file.canonicalPath != root.canonicalPath &&
                        (showHidden || !file.name.startsWith(".")) &&
                        file.name.lowercase().contains(q)
                }
                .take(250)
                .forEach { results += it.toDeviceFileItem() }

            results
        }

    private fun isImageFile(item: DeviceFileItem): Boolean {
        val ext = File(item.path).extension.lowercase()
        return !item.isDirectory && (item.mimeType.startsWith("image/") ||
            ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif"))
    }

    private fun isVideoFile(item: DeviceFileItem): Boolean {
        val ext = File(item.path).extension.lowercase()
        return !item.isDirectory && (item.mimeType.startsWith("video/") ||
            ext in setOf("mp4", "mkv", "webm", "3gp", "mov", "avi", "m4v"))
    }

    private fun isAudioFile(item: DeviceFileItem): Boolean {
        val ext = File(item.path).extension.lowercase()
        return !item.isDirectory && (item.mimeType.startsWith("audio/") ||
            ext in setOf("mp3", "wav", "ogg", "flac", "m4a", "aac", "opus"))
    }

    suspend fun querySmartCategory(
        category: SmartCategory,
        showHidden: Boolean
    ): List<DeviceFileItem> = withContext(Dispatchers.IO) {
        when (category) {
            SmartCategory.IMAGES ->
                queryMediaStore(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, showHidden)
                    .filter(::isImageFile)
            SmartCategory.VIDEOS ->
                queryMediaStore(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, showHidden)
                    .filter(::isVideoFile)
            SmartCategory.AUDIO ->
                queryMediaStore(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, showHidden)
                    .filter(::isAudioFile)
            SmartCategory.DOWNLOADS -> {
                val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!dlDir.exists()) emptyList()
                else walkDirectoryFiles(dlDir, showHidden)
            }
            SmartCategory.DOCUMENTS -> queryByExtensions(
                setOf("pdf", "doc", "docx", "txt", "md", "xls", "xlsx", "ppt", "pptx", "csv", "json"),
                showHidden
            )
            SmartCategory.APK -> queryByExtensions(setOf("apk"), showHidden)
            SmartCategory.ARCHIVES -> queryByExtensions(setOf("zip", "rar", "7z", "tar", "gz"), showHidden)
            SmartCategory.RECENT -> {
                val cutoff = System.currentTimeMillis() - 7L * 24 * 3600 * 1000
                walkVisibleFiles(showHidden)
                    .filter { it.modifiedAt >= cutoff }
                    .sortedByDescending { it.modifiedAt }
                    .take(250)
            }
            SmartCategory.LARGE -> {
                val minBytes = 25L * 1024 * 1024
                walkVisibleFiles(showHidden)
                    .filter { it.sizeBytes >= minBytes }
                    .sortedByDescending { it.sizeBytes }
                    .take(250)
            }
            SmartCategory.FAVORITES -> emptyList()
        }
    }

    suspend fun querySmartCategoryFolders(
        category: SmartCategory,
        showHidden: Boolean
    ): List<DeviceFileItem> = withContext(Dispatchers.IO) {
        val files = querySmartCategory(category, showHidden).filter { !it.isDirectory }
        files.groupBy { File(it.path).parentFile?.absolutePath ?: "" }
            .filterKeys { it.isNotEmpty() }
            .map { (folderPath, groupFiles) ->
                val folderObj = File(folderPath)
                val previewFile = when (category) {
                    SmartCategory.IMAGES, SmartCategory.VIDEOS ->
                        groupFiles.firstOrNull()
                    else -> null
                }
                DeviceFileItem(
                    path = folderPath,
                    name = folderObj.name.ifBlank { "Storage" },
                    isDirectory = true,
                    sizeBytes = groupFiles.sumOf { it.sizeBytes },
                    modifiedAt = groupFiles.maxOfOrNull { it.modifiedAt } ?: folderObj.lastModified(),
                    mimeType = "inode/directory",
                    isHidden = folderObj.name.startsWith("."),
                    itemCount = groupFiles.size,
                    previewPath = previewFile?.path,
                    previewIsVideo = category == SmartCategory.VIDEOS && previewFile != null
                )
            }
            .sortedBy { it.name.lowercase() }
    }

    suspend fun querySmartCategoryFilesInFolder(
        category: SmartCategory,
        folderPath: String,
        showHidden: Boolean
    ): List<DeviceFileItem> = withContext(Dispatchers.IO) {
        querySmartCategory(category, showHidden)
            .filter { !it.isDirectory && File(it.path).parentFile?.absolutePath == folderPath }
    }

    private fun walkDirectoryFiles(root: File, showHidden: Boolean): List<DeviceFileItem> {
        if (!root.exists()) return emptyList()
        val vaultCanonical = vaultDir.canonicalPath
        val trashCanonical = trashDir.canonicalPath
        val items = mutableListOf<DeviceFileItem>()

        root.walkTopDown()
            .onEnter { dir ->
                val c = dir.canonicalPath
                c != vaultCanonical &&
                    c != trashCanonical &&
                    (showHidden || !dir.name.startsWith("."))
            }
            .filter { file ->
                !file.isDirectory && (showHidden || !file.name.startsWith("."))
            }
            .forEach { items += it.toDeviceFileItem() }

        return items.sortedByDescending { it.modifiedAt }
    }

    private fun queryByExtensions(extensions: Set<String>, showHidden: Boolean): List<DeviceFileItem> =
        walkVisibleFiles(showHidden)
            .filter { File(it.path).extension.lowercase() in extensions }
            .sortedByDescending { it.modifiedAt }

    private fun walkVisibleFiles(showHidden: Boolean): List<DeviceFileItem> {
        val root = Environment.getExternalStorageDirectory()
        if (!root.exists()) return emptyList()
        val vaultCanonical = vaultDir.canonicalPath
        val trashCanonical = trashDir.canonicalPath
        val seen = HashSet<String>()
        val items = mutableListOf<DeviceFileItem>()

        root.walkTopDown()
            .onEnter { dir ->
                val c = dir.canonicalPath
                c != vaultCanonical &&
                    c != trashCanonical &&
                    dir.name != "Android" &&
                    (showHidden || !dir.name.startsWith("."))
            }
            .filter { file ->
                !file.isDirectory &&
                    (showHidden || !file.name.startsWith(".")) &&
                    seen.add(file.absolutePath)
            }
            .forEach { items += it.toDeviceFileItem() }

        return items
    }

    private fun queryMediaStore(collectionUri: Uri, showHidden: Boolean): List<DeviceFileItem> {
        val seenPaths = HashSet<String>()
        val results = mutableListOf<DeviceFileItem>()
        val vaultCanonical = vaultDir.canonicalPath
        val trashCanonical = trashDir.canonicalPath

        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE
        )

        context.contentResolver.query(
            collectionUri,
            projection,
            null,
            null,
            "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val dataCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)

            while (cursor.moveToNext()) {
                val path = cursor.getString(dataCol) ?: continue
                if (path.startsWith(vaultCanonical) || path.startsWith(trashCanonical)) continue
                val fileObj = File(path)
                if (!fileObj.exists() || !fileObj.isFile) continue
                if (!showHidden && fileObj.name.startsWith(".")) continue
                if (!seenPaths.add(path)) continue

                val id = cursor.getLong(idCol)
                results += DeviceFileItem(
                    path = path,
                    name = cursor.getString(nameCol) ?: fileObj.name,
                    isDirectory = false,
                    sizeBytes = cursor.getLong(sizeCol).takeIf { it > 0 } ?: fileObj.length(),
                    modifiedAt = cursor.getLong(dateCol) * 1000L,
                    mimeType = cursor.getString(mimeCol) ?: "application/octet-stream",
                    isHidden = fileObj.name.startsWith("."),
                    contentUri = ContentUris.withAppendedId(collectionUri, id)
                )
            }
        }
        return results
    }

    suspend fun createFolder(parentPath: String, name: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val target = File(parentPath, name.trim())
            if (target.exists()) error("A folder or file named \"$name\" already exists.")
            if (!target.mkdirs()) error("Could not create folder. Check storage permissions.")
            target
        }
    }

    suspend fun createTextFile(parentPath: String, name: String, content: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val target = File(parentPath, name.trim())
                target.writeText(content)
                scanMediaPaths(listOf(target.absolutePath))
                target
            }
        }

    suspend fun renameFile(path: String, newName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(path)
            val dst = File(src.parentFile, newName.trim())
            if (dst.exists()) error("\"$newName\" already exists.")
            if (!src.renameTo(dst)) error("Rename failed.")
            scanMediaPaths(listOf(src.absolutePath, dst.absolutePath))
            dst
        }
    }

    fun copyFilesWithProgress(sources: List<File>, destDir: File): Flow<OperationProgress> = flow {
        try {
            val total = sources.size.coerceAtLeast(1)
            val scanPaths = mutableListOf<String>()
            sources.forEachIndexed { index, src ->
                emit(OperationProgress.Running(index, total, src.name))
                val target = File(destDir, src.name)
                if (src.isDirectory) src.copyRecursively(target, overwrite = false)
                else src.copyTo(target, overwrite = false)
                scanPaths += collectScannablePaths(target)
            }
            scanMediaPaths(scanPaths)
            emit(OperationProgress.Completed)
        } catch (t: Throwable) {
            emit(OperationProgress.Failed(t.message ?: "Copy operation failed"))
        }
    }.flowOn(Dispatchers.IO)

    fun moveFilesWithProgress(sources: List<File>, destDir: File): Flow<OperationProgress> = flow {
        try {
            val total = sources.size.coerceAtLeast(1)
            val scanPaths = mutableListOf<String>()
            sources.forEachIndexed { index, src ->
                emit(OperationProgress.Running(index, total, src.name))
                val target = File(destDir, src.name)
                scanPaths += collectScannablePaths(src)
                if (!src.renameTo(target)) {
                    if (src.isDirectory) src.copyRecursively(target, overwrite = false)
                    else src.copyTo(target, overwrite = false)
                    if (target.exists()) src.deleteRecursively()
                }
                scanPaths += collectScannablePaths(target)
            }
            scanMediaPaths(scanPaths)
            emit(OperationProgress.Completed)
        } catch (t: Throwable) {
            emit(OperationProgress.Failed(t.message ?: "Move operation failed"))
        }
    }.flowOn(Dispatchers.IO)

    private fun recursiveSize(file: File): Long {
        if (!file.exists()) return 0L
        if (!file.isDirectory) return file.length()
        return file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun uniqueFile(target: File): File {
        if (!target.exists()) return target
        val parent = target.parentFile ?: return target
        val name = target.name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0 && !target.isDirectory) name.substring(0, dot) else name
        val ext = if (dot > 0 && !target.isDirectory) name.substring(dot) else ""
        var counter = 1
        var candidate: File
        do {
            val suffix = if (counter == 1) " (Restored)" else " (Restored $counter)"
            candidate = File(parent, "$base$suffix$ext")
            counter++
        } while (candidate.exists())
        return candidate
    }

    fun moveToTrashWithProgress(files: List<File>): Flow<OperationProgress> = flow {
        try {
            val validFiles = files.filter { it.exists() }
            val total = validFiles.size.coerceAtLeast(1)
            val scanTargets = mutableListOf<String>()
            validFiles.forEachIndexed { index, src ->
                emit(OperationProgress.Running(index, total, src.name))
                val dest = File(trashDir, "${UUID.randomUUID()}_${src.name}")
                val size = recursiveSize(src)
                scanTargets += collectScannablePaths(src)
                val moved = src.renameTo(dest)
                if (!moved) {
                    if (src.isDirectory) src.copyRecursively(dest, overwrite = true)
                    else src.copyTo(dest, overwrite = true)
                    if (!dest.exists()) error("Failed to copy ${src.name} to Recycle Bin.")
                    src.deleteRecursively()
                }
                dao.insertTrash(
                    TrashEntryEntity(
                        trashPath = dest.absolutePath,
                        originalPath = src.absolutePath,
                        name = src.name,
                        sizeBytes = size
                    )
                )
            }
            scanMediaPaths(scanTargets)
            emit(OperationProgress.Completed)
        } catch (t: Throwable) {
            emit(OperationProgress.Failed(t.message ?: "Delete failed"))
        }
    }.flowOn(Dispatchers.IO)

    suspend fun moveToTrash(files: List<File>): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val scanTargets = mutableListOf<String>()
            for (src in files) {
                if (!src.exists()) continue
                val dest = File(trashDir, "${UUID.randomUUID()}_${src.name}")
                val size = recursiveSize(src)
                scanTargets += collectScannablePaths(src)
                val moved = src.renameTo(dest)
                if (!moved) {
                    if (src.isDirectory) src.copyRecursively(dest, overwrite = true)
                    else src.copyTo(dest, overwrite = true)
                    if (!dest.exists()) error("Failed to copy ${src.name} to Recycle Bin.")
                    src.deleteRecursively()
                }
                dao.insertTrash(
                    TrashEntryEntity(
                        trashPath = dest.absolutePath,
                        originalPath = src.absolutePath,
                        name = src.name,
                        sizeBytes = size
                    )
                )
            }
            scanMediaPaths(scanTargets)
        }
    }

    suspend fun restoreFromTrash(entry: TrashEntryEntity): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(entry.trashPath)
            if (!src.exists()) {
                error("File data in Recycle Bin is missing.")
            }

            val requestedDst = File(entry.originalPath)
            val parentDir = requestedDst.parentFile?.apply { mkdirs() }
                ?.takeIf { it.exists() && it.isDirectory }
                ?: Environment.getExternalStorageDirectory()

            val dst = uniqueFile(File(parentDir, requestedDst.name.ifBlank { entry.name }))

            val moved = src.renameTo(dst)
            if (!moved) {
                if (src.isDirectory) {
                    src.copyRecursively(dst, overwrite = true)
                } else {
                    src.copyTo(dst, overwrite = true)
                }
                if (!dst.exists()) {
                    error("Failed to restore ${entry.name} to ${dst.parent}.")
                }
                src.deleteRecursively()
            }

            dao.deleteTrashRecord(entry.trashPath)
            scanMediaPaths(collectScannablePaths(dst))
        }
    }

    suspend fun deletePermanently(entry: TrashEntryEntity): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            File(entry.trashPath).deleteRecursively()
            dao.deleteTrashRecord(entry.trashPath)
        }
    }

    suspend fun emptyTrash(entries: List<TrashEntryEntity>) = withContext(Dispatchers.IO) {
        entries.forEach {
            File(it.trashPath).deleteRecursively()
            dao.deleteTrashRecord(it.trashPath)
        }
    }

    suspend fun moveToSecureVault(files: List<File>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var movedCount = 0
            val scanTargets = mutableListOf<String>()
            for (src in files) {
                if (!src.exists()) continue
                val isDir = src.isDirectory
                val vaultName = "${UUID.randomUUID()}.vault"
                val dst = File(vaultDir, vaultName)
                val size = recursiveSize(src)
                val mime = if (isDir) "inode/directory" else src.toDeviceFileItem().mimeType
                scanTargets += collectScannablePaths(src)

                val moved = src.renameTo(dst)
                if (!moved) {
                    if (isDir) src.copyRecursively(dst, overwrite = true)
                    else src.copyTo(dst, overwrite = true)
                    if (!dst.exists()) error("Failed to move \"${src.name}\" into Secure Folder.")
                    src.deleteRecursively()
                }

                dao.insertSecureRecord(
                    SecureVaultEntity(
                        vaultFileName = vaultName,
                        originalName = src.name,
                        originalPath = src.absolutePath,
                        mimeType = mime,
                        sizeBytes = size
                    )
                )
                movedCount++
            }
            if (movedCount == 0) error("No valid items found to move into Secure Folder.")
            scanMediaPaths(scanTargets)
            movedCount
        }
    }

    fun getVaultFile(vaultFileName: String): File = File(vaultDir, vaultFileName)

    suspend fun restoreFromSecureVault(entry: SecureVaultEntity): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val src = File(vaultDir, entry.vaultFileName)
                if (!src.exists()) error("Protected item is missing from Secure Folder.")

                val requestedDst = File(entry.originalPath)
                val parentDir = requestedDst.parentFile?.apply { mkdirs() }
                    ?.takeIf { it.exists() && it.isDirectory }
                    ?: Environment.getExternalStorageDirectory()
                val dst = uniqueFile(File(parentDir, requestedDst.name.ifBlank { entry.originalName }))

                val moved = src.renameTo(dst)
                if (!moved) {
                    if (src.isDirectory) src.copyRecursively(dst, overwrite = true)
                    else src.copyTo(dst, overwrite = true)
                    if (!dst.exists()) error("Could not move \"${entry.originalName}\" out of Secure Folder.")
                    src.deleteRecursively()
                }
                dao.deleteSecureRecord(entry.vaultFileName)
                scanMediaPaths(collectScannablePaths(dst))
            }
        }

    suspend fun deleteFromSecureVault(entry: SecureVaultEntity): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                File(vaultDir, entry.vaultFileName).deleteRecursively()
                dao.deleteSecureRecord(entry.vaultFileName)
            }
        }

    suspend fun computeStorageBreakdown(): StorageBreakdownSummary = withContext(Dispatchers.IO) {
        val root = Environment.getExternalStorageDirectory()
        val stat = StatFs(root.absolutePath)
        val allFiles = walkVisibleFiles(showHidden = false)
        val dlPath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
        val recentCutoff = System.currentTimeMillis() - 7L * 24 * 3600 * 1000
        val largeThreshold = 25L * 1024 * 1024

        val images = allFiles.filter(::isImageFile)
        val videos = allFiles.filter(::isVideoFile)
        val audio = allFiles.filter(::isAudioFile)
        val docs = allFiles.filter {
            File(it.path).extension.lowercase() in setOf("pdf", "doc", "docx", "txt", "md", "xls", "xlsx", "ppt", "pptx", "csv", "json")
        }
        val apks = allFiles.filter { File(it.path).extension.equals("apk", ignoreCase = true) }
        val archives = allFiles.filter {
            File(it.path).extension.lowercase() in setOf("zip", "rar", "7z", "tar", "gz")
        }
        val downloads = allFiles.filter { it.path.startsWith(dlPath) }
        val recent = allFiles.filter { it.modifiedAt >= recentCutoff }
        val large = allFiles.filter { it.sizeBytes >= largeThreshold }

        val cacheBytes = (context.cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }) +
            (context.externalCacheDir?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L)

        val tileStats = mapOf(
            SmartCategory.IMAGES to CategoryStat(images.size, images.sumOf { it.sizeBytes }),
            SmartCategory.VIDEOS to CategoryStat(videos.size, videos.sumOf { it.sizeBytes }),
            SmartCategory.AUDIO to CategoryStat(audio.size, audio.sumOf { it.sizeBytes }),
            SmartCategory.DOCUMENTS to CategoryStat(docs.size, docs.sumOf { it.sizeBytes }),
            SmartCategory.APK to CategoryStat(apks.size, apks.sumOf { it.sizeBytes }),
            SmartCategory.ARCHIVES to CategoryStat(archives.size, archives.sumOf { it.sizeBytes }),
            SmartCategory.DOWNLOADS to CategoryStat(downloads.size, downloads.sumOf { it.sizeBytes }),
            SmartCategory.RECENT to CategoryStat(recent.size, recent.sumOf { it.sizeBytes }),
            SmartCategory.LARGE to CategoryStat(large.size, large.sumOf { it.sizeBytes })
        )

        StorageBreakdownSummary(
            totalVolumeBytes = stat.totalBytes,
            usedVolumeBytes = stat.totalBytes - stat.availableBytes,
            categories = listOf(
                CategoryBreakdown("Images", images.sumOf { it.sizeBytes }, images.size, 0xFF2563EB),
                CategoryBreakdown("Videos", videos.sumOf { it.sizeBytes }, videos.size, 0xFF6366F1),
                CategoryBreakdown("Audio", audio.sumOf { it.sizeBytes }, audio.size, 0xFF0D9488),
                CategoryBreakdown("Documents", docs.sumOf { it.sizeBytes }, docs.size, 0xFFF59E0B),
                CategoryBreakdown("APK Packages", apks.sumOf { it.sizeBytes }, apks.size, 0xFF14B8A6),
                CategoryBreakdown("Archives", archives.sumOf { it.sizeBytes }, archives.size, 0xFF0891B2)
            ),
            largestFiles = allFiles.sortedByDescending { it.sizeBytes }.take(10),
            cacheBytes = cacheBytes,
            tileStats = tileStats
        )
    }

    suspend fun clearAppCache(): Long = withContext(Dispatchers.IO) {
        var freed = 0L
        listOfNotNull(context.cacheDir, context.externalCacheDir).forEach { dir ->
            dir.listFiles()?.forEach { child ->
                freed += child.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                child.deleteRecursively()
            }
        }
        freed
    }

    fun shareFile(file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${file.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun installApk(apkFile: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    suspend fun queryInstalledApps(): List<InstalledAppItem> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(launchIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launchIntent, 0)
        }
        val seenPackages = HashSet<String>()
        val list = mutableListOf<InstalledAppItem>()
        for (ri in resolved) {
            val appInfo = ri.activityInfo?.applicationInfo ?: continue
            val pkgName = appInfo.packageName ?: continue
            if (!seenPackages.add(pkgName)) continue

            val pkgInfo = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkgName, PackageManager.PackageInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkgName, 0)
                }
            }.getOrNull()

            val vCode = if (pkgInfo != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkgInfo.longVersionCode
                else {
                    @Suppress("DEPRECATION")
                    pkgInfo.versionCode.toLong()
                }
            } else 0L

            val srcPath = appInfo.publicSourceDir ?: appInfo.sourceDir ?: ""
            val apkSize = if (srcPath.isNotEmpty()) File(srcPath).takeIf { it.exists() }?.length() ?: 0L else 0L
            val label = ri.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() }
                ?: appInfo.loadLabel(pm)?.toString()
                ?: pkgName
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0

            list += InstalledAppItem(
                packageName = pkgName,
                appName = label,
                versionName = pkgInfo?.versionName ?: "1.0",
                versionCode = vCode,
                apkPath = srcPath,
                sizeBytes = apkSize,
                installedAt = pkgInfo?.lastUpdateTime ?: pkgInfo?.firstInstallTime ?: 0L,
                isSystemApp = isSystem
            )
        }
        list.sortedWith(compareBy<InstalledAppItem> { it.isSystemApp }.thenBy { it.appName.lowercase() })
    }

    fun launchInstalledApp(packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    fun openAppInfo(packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun uninstallPackage(packageName: String) {
        @Suppress("DEPRECATION")
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    suspend fun querySourcesSummary(): List<SourceShortcut> = withContext(Dispatchers.IO) {
        val root = Environment.getExternalStorageDirectory()
        val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)

        fun resolveFirstExisting(candidates: List<File>, fallback: File): File =
            candidates.firstOrNull { it.exists() && it.isDirectory } ?: fallback

        fun countDirectAndShallowFiles(dir: File): Int {
            if (!dir.exists() || !dir.isDirectory) return 0
            return dir.walkTopDown().maxDepth(3).filter { it.isFile && !it.name.startsWith(".") }.count()
        }

        val messengerDir = resolveFirstExisting(
            listOf(
                File(root, "Pictures/Messenger"),
                File(root, "Movies/Messenger"),
                File(root, "Android/media/com.facebook.orca")
            ),
            File(root, "Pictures/Messenger")
        )
        val whatsappDir = resolveFirstExisting(
            listOf(
                File(root, "Android/media/com.whatsapp/WhatsApp/Media"),
                File(root, "WhatsApp/Media"),
                File(root, "WhatsApp")
            ),
            File(root, "Android/media/com.whatsapp/WhatsApp/Media")
        )
        val bluetoothDir = resolveFirstExisting(
            listOf(
                File(root, "Bluetooth"),
                File(dlDir, "Bluetooth"),
                File(root, "Download/Bluetooth")
            ),
            File(root, "Bluetooth")
        )
        val screenshotsDir = resolveFirstExisting(
            listOf(
                File(root, "Pictures/Screenshots"),
                File(root, "DCIM/Screenshots")
            ),
            File(root, "Pictures/Screenshots")
        )

        listOf(
            SourceShortcut("messenger", "Messenger", messengerDir.absolutePath, countDirectAndShallowFiles(messengerDir), messengerDir.exists()),
            SourceShortcut("whatsapp", "WhatsApp", whatsappDir.absolutePath, countDirectAndShallowFiles(whatsappDir), whatsappDir.exists()),
            SourceShortcut("downloads", "Downloads", dlDir.absolutePath, countDirectAndShallowFiles(dlDir), dlDir.exists()),
            SourceShortcut("bluetooth", "Bluetooth", bluetoothDir.absolutePath, countDirectAndShallowFiles(bluetoothDir), bluetoothDir.exists()),
            SourceShortcut("screenshots", "Screenshots", screenshotsDir.absolutePath, countDirectAndShallowFiles(screenshotsDir), screenshotsDir.exists())
        )
    }

    suspend fun queryRecentTimeline(showHidden: Boolean): List<RecentBatch> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val calStart = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayStart = calStart.timeInMillis
        val yesterdayStart = todayStart - 24L * 3600 * 1000
        val cutoff30d = now - 30L * 24 * 3600 * 1000

        val combined = LinkedHashMap<String, DeviceFileItem>()
        queryMediaStore(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, showHidden)
            .take(60)
            .forEach { combined[it.path] = it }
        queryMediaStore(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, showHidden)
            .take(30)
            .forEach { combined[it.path] = it }
        queryMediaStore(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, showHidden)
            .take(30)
            .forEach { combined[it.path] = it }

        val recentExts = setOf("apk", "pdf", "doc", "docx", "txt", "md", "zip", "rar", "7z", "xls", "xlsx", "csv")
        walkVisibleFiles(showHidden)
            .filter { it.modifiedAt >= cutoff30d && File(it.path).extension.lowercase() in recentExts }
            .sortedByDescending { it.modifiedAt }
            .take(40)
            .forEach { combined.putIfAbsent(it.path, it) }

        val recentSorted = combined.values
            .filter { it.modifiedAt >= cutoff30d }
            .sortedByDescending { it.modifiedAt }
            .take(120)

        fun dayBucketFor(ts: Long): Pair<String, Int> {
            return when {
                ts >= todayStart -> "Today" to 0
                ts >= yesterdayStart -> "Yesterday" to 1
                else -> {
                    val daysAgo = (((todayStart - ts) / (24L * 3600 * 1000)) + 1).toInt().coerceAtLeast(2)
                    if (daysAgo <= 7) "$daysAgo days ago" to daysAgo
                    else SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(ts)) to daysAgo
                }
            }
        }

        fun relativeTime(ts: Long): String {
            val diffMin = ((now - ts) / 60_000L).coerceAtLeast(0L)
            return when {
                diffMin < 5L -> "Just now"
                diffMin < 60L -> "${diffMin}m ago"
                diffMin < 24L * 60L -> "${diffMin / 60L}h ago"
                else -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))
            }
        }

        val groups = LinkedHashMap<String, MutableList<DeviceFileItem>>()
        for (item in recentSorted) {
            val (bucket, _) = dayBucketFor(item.modifiedAt)
            val parentPath = File(item.path).parentFile?.absolutePath ?: ""
            val key = "$bucket|$parentPath"
            groups.getOrPut(key) { mutableListOf() }.add(item)
        }

        groups.entries.map { (key, groupItems) ->
            val parts = key.split('|', limit = 2)
            val bucket = parts[0]
            val folderPath = parts.getOrElse(1) { "" }
            val folderName = File(folderPath).name.ifBlank { "Device storage" }
            val latest = groupItems.maxOfOrNull { it.modifiedAt } ?: 0L
            RecentBatch(
                id = key,
                dateBucket = bucket,
                folderName = folderName,
                folderPath = folderPath,
                timeLabel = relativeTime(latest),
                latestTimestamp = latest,
                items = groupItems.sortedByDescending { it.modifiedAt }
            )
        }.sortedByDescending { it.latestTimestamp }
    }

    suspend fun importDocumentUri(uri: Uri): Result<DeviceFileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var displayName = "Cloud_Import_${System.currentTimeMillis()}"
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                    }
                }
            }
            val safeName = displayName.replace(Regex("[/\\\\:*?\"<>|]"), "_")
            val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val cloudDir = File(dlDir, "Cloud Imports").apply { mkdirs() }
            val target = uniqueImportTarget(File(cloudDir, safeName))
            resolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { out ->
                    input.copyTo(out)
                }
            } ?: error("Unable to open selected cloud document.")
            scanMediaPaths(listOf(target.absolutePath))
            target.toDeviceFileItem()
        }
    }

    suspend fun persistCloudDocumentUris(uris: List<Uri>, provider: String): Result<List<CloudFileEntity>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                val persisted = ArrayList<CloudFileEntity>(uris.size)
                for (uri in uris) {
                    runCatching {
                        resolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                    var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "Cloud_File"
                    var sizeBytes = 0L
                    resolver.query(
                        uri,
                        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                            if (nameIdx >= 0) {
                                cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                            }
                            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                                sizeBytes = cursor.getLong(sizeIdx)
                            }
                        }
                    }
                    val mime = resolver.getType(uri) ?: "application/octet-stream"
                    persisted += CloudFileEntity(
                        uriString = uri.toString(),
                        provider = provider,
                        name = displayName,
                        mimeType = mime,
                        sizeBytes = sizeBytes,
                        isDirectory = false
                    )
                }
                if (persisted.isNotEmpty()) {
                    dao.upsertCloudFiles(persisted)
                    ensureCloudProviderConnected(provider, "${persisted.size} items accessible")
                }
                persisted
            }
        }

    suspend fun persistCloudTreeUri(treeUri: Uri, provider: String): Result<CloudFileEntity> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                runCatching {
                    resolver.takePersistableUriPermission(
                        treeUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                val docTree = DocumentFile.fromTreeUri(context, treeUri)
                    ?: error("Unable to read selected cloud folder.")
                val folderName = docTree.name?.takeIf { it.isNotBlank() } ?: "$provider Folder"
                val entity = CloudFileEntity(
                    uriString = treeUri.toString(),
                    provider = provider,
                    name = folderName,
                    mimeType = "inode/directory",
                    sizeBytes = 0L,
                    isDirectory = true
                )
                dao.upsertCloudFiles(listOf(entity))
                ensureCloudProviderConnected(provider, folderName)
                entity
            }
        }

    private suspend fun ensureCloudProviderConnected(provider: String, label: String) {
        val id = provider.lowercase().replace(Regex("[^a-z0-9]"), "_")
        dao.upsertCloudAccount(
            CloudAccountEntity(
                id = id,
                provider = provider,
                displayName = provider,
                accountLabel = label,
                endpointUrl = "saf://$id",
                connected = true
            )
        )
    }

    suspend fun listCloudDirectoryChildren(folderUriString: String): Result<List<CloudFileEntity>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(folderUriString)
                val doc = DocumentFile.fromTreeUri(context, uri)
                    ?: DocumentFile.fromSingleUri(context, uri)
                    ?: error("Folder access expired. Re-link from Cloud Drives.")
                doc.listFiles()
                    .mapNotNull { child ->
                        val name = child.name ?: return@mapNotNull null
                        CloudFileEntity(
                            uriString = child.uri.toString(),
                            provider = "Cloud Folder",
                            name = name,
                            mimeType = if (child.isDirectory) "inode/directory" else (child.type ?: "application/octet-stream"),
                            sizeBytes = if (child.isDirectory) 0L else child.length(),
                            isDirectory = child.isDirectory,
                            addedAt = child.lastModified()
                        )
                    }
                    .sortedWith(compareBy<CloudFileEntity> { !it.isDirectory }.thenBy { it.name.lowercase() })
            }
        }

    suspend fun cacheCloudUriForPreview(uriString: String, name: String, mimeType: String): Result<DeviceFileItem> =
        withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(uriString)
                val cacheFolder = File(context.cacheDir, "cloud_preview").apply { mkdirs() }
                val safeName = name.replace(Regex("[/\\\\:*?\"<>|]"), "_")
                val target = File(cacheFolder, safeName)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    target.outputStream().use { out -> input.copyTo(out) }
                } ?: error("Permission expired or file is offline. Tap Allow Access again.")
                val ext = target.extension.lowercase()
                val resolvedMime = mimeType.takeIf { it.isNotBlank() && it != "*/*" }
                    ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                    ?: "application/octet-stream"
                DeviceFileItem(
                    path = target.absolutePath,
                    name = name,
                    isDirectory = false,
                    sizeBytes = target.length(),
                    modifiedAt = target.lastModified(),
                    mimeType = resolvedMime,
                    isHidden = false,
                    contentUri = uri
                )
            }
        }

    private fun uniqueImportTarget(target: File): File {
        if (!target.exists()) return target
        val parent = target.parentFile ?: return target
        val name = target.name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var c = 1
        var candidate: File
        do {
            candidate = File(parent, "$base ($c)$ext")
            c++
        } while (candidate.exists())
        return candidate
    }
}
