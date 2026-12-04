package com.folio.files.data.repository

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.folio.files.data.db.FileMetadataDao
import com.folio.files.data.db.SecureVaultEntity
import com.folio.files.data.db.TrashEntryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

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
    val contentUri: Uri? = null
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

class AndroidStorageRepository(
    private val context: Context,
    private val dao: FileMetadataDao
) {
    private val trashDir: File
        get() = File(context.filesDir, ".folio_trash").apply { mkdirs() }

    private val vaultDir: File
        get() = File(context.filesDir, ".folio_secure_vault").apply { mkdirs() }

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

    suspend fun querySmartCategory(
        category: SmartCategory,
        showHidden: Boolean
    ): List<DeviceFileItem> = withContext(Dispatchers.IO) {
        when (category) {
            SmartCategory.IMAGES -> queryMediaStore(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, showHidden)
            SmartCategory.VIDEOS -> queryMediaStore(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, showHidden)
            SmartCategory.AUDIO -> queryMediaStore(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, showHidden)
            SmartCategory.DOWNLOADS -> {
                val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                listDirectory(dlDir.absolutePath, showHidden).filter { !it.isDirectory }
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
                    .take(150)
            }
            SmartCategory.LARGE -> {
                val minBytes = 25L * 1024 * 1024
                walkVisibleFiles(showHidden)
                    .filter { it.sizeBytes >= minBytes }
                    .sortedByDescending { it.sizeBytes }
                    .take(150)
            }
            SmartCategory.FAVORITES -> emptyList()
        }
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
                if (!fileObj.exists()) continue
                if (!showHidden && fileObj.name.startsWith(".")) continue
                if (!seenPaths.add(path)) continue

                val id = cursor.getLong(idCol)
                results += DeviceFileItem(
                    path = path,
                    name = cursor.getString(nameCol) ?: fileObj.name,
                    isDirectory = false,
                    sizeBytes = cursor.getLong(sizeCol),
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
                target
            }
        }

    suspend fun renameFile(path: String, newName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(path)
            val dst = File(src.parentFile, newName.trim())
            if (dst.exists()) error("\"$newName\" already exists.")
            if (!src.renameTo(dst)) error("Rename failed.")
            dst
        }
    }

    fun copyFilesWithProgress(sources: List<File>, destDir: File): Flow<OperationProgress> = flow {
        try {
            val total = sources.size.coerceAtLeast(1)
            sources.forEachIndexed { index, src ->
                emit(OperationProgress.Running(index, total, src.name))
                val target = File(destDir, src.name)
                if (src.isDirectory) src.copyRecursively(target, overwrite = false)
                else src.copyTo(target, overwrite = false)
            }
            emit(OperationProgress.Completed)
        } catch (t: Throwable) {
            emit(OperationProgress.Failed(t.message ?: "Copy operation failed"))
        }
    }.flowOn(Dispatchers.IO)

    fun moveFilesWithProgress(sources: List<File>, destDir: File): Flow<OperationProgress> = flow {
        try {
            val total = sources.size.coerceAtLeast(1)
            sources.forEachIndexed { index, src ->
                emit(OperationProgress.Running(index, total, src.name))
                val target = File(destDir, src.name)
                if (!src.renameTo(target)) {
                    if (src.isDirectory) src.copyRecursively(target, overwrite = false)
                    else src.copyTo(target, overwrite = false)
                    src.deleteRecursively()
                }
            }
            emit(OperationProgress.Completed)
        } catch (t: Throwable) {
            emit(OperationProgress.Failed(t.message ?: "Move operation failed"))
        }
    }.flowOn(Dispatchers.IO)

    suspend fun moveToTrash(files: List<File>): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            for (src in files) {
                val dest = File(trashDir, "${UUID.randomUUID()}_${src.name}")
                val size = if (src.isDirectory) 0L else src.length()
                if (!src.renameTo(dest)) {
                    src.copyRecursively(dest, overwrite = true)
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
        }
    }

    suspend fun restoreFromTrash(entry: TrashEntryEntity): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(entry.trashPath)
            val dst = File(entry.originalPath)
            dst.parentFile?.mkdirs()
            if (!src.renameTo(dst)) {
                src.copyRecursively(dst, overwrite = true)
                src.deleteRecursively()
            }
            dao.deleteTrashRecord(entry.trashPath)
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

    suspend fun moveToSecureVault(files: List<File>): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            for (src in files) {
                if (src.isDirectory) continue
                val vaultName = "${UUID.randomUUID()}.vault"
                val dst = File(vaultDir, vaultName)
                val size = src.length()
                val mime = src.toDeviceFileItem().mimeType
                if (!src.renameTo(dst)) {
                    src.copyTo(dst, overwrite = true)
                    src.delete()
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
            }
        }
    }

    fun getVaultFile(vaultFileName: String): File = File(vaultDir, vaultFileName)

    suspend fun restoreFromSecureVault(entry: SecureVaultEntity): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val src = File(vaultDir, entry.vaultFileName)
                val dst = File(entry.originalPath)
                dst.parentFile?.mkdirs()
                if (!src.renameTo(dst)) {
                    src.copyTo(dst, overwrite = true)
                    src.delete()
                }
                dao.deleteSecureRecord(entry.vaultFileName)
            }
        }

    suspend fun deleteFromSecureVault(entry: SecureVaultEntity): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                File(vaultDir, entry.vaultFileName).delete()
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

        val images = allFiles.filter { it.mimeType.startsWith("image/") }
        val videos = allFiles.filter { it.mimeType.startsWith("video/") }
        val audio = allFiles.filter { it.mimeType.startsWith("audio/") }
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
}
