package com.folio.files.data.repository

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.folio.files.data.db.FileMetadataDao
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

sealed interface OperationProgress {
    data class Running(val processed: Int, val total: Int, val currentFile: String) : OperationProgress
    data object Completed : OperationProgress
    data class Failed(val message: String) : OperationProgress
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
        val internalStat = StatFs(internalRoot.absolutePath)
        volumes += StorageVolumeInfo(
            id = "internal",
            label = "Internal Storage",
            rootPath = internalRoot.absolutePath,
            totalBytes = internalStat.totalBytes,
            freeBytes = internalStat.availableBytes,
            isRemovable = false
        )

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
                .map { file ->
                    val ext = file.extension.lowercase()
                    val mime = if (file.isDirectory) "inode/directory"
                    else MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                        ?: "application/octet-stream"
                    DeviceFileItem(
                        path = file.absolutePath,
                        name = file.name,
                        isDirectory = file.isDirectory,
                        sizeBytes = if (file.isDirectory) 0L else file.length(),
                        modifiedAt = file.lastModified(),
                        mimeType = mime,
                        isHidden = file.isHidden || file.name.startsWith(".")
                    )
                }
                .sortedWith(compareBy<DeviceFileItem> { !it.isDirectory }.thenBy { it.name.lowercase() })
                .toList()
        }

    suspend fun queryMediaCategory(
        collectionUri: Uri,
        mimeFilterPrefix: String? = null
    ): List<DeviceFileItem> = withContext(Dispatchers.IO) {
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
                if (!seenPaths.add(path)) continue // Enforce zero duplicate file entries

                val mime = cursor.getString(mimeCol) ?: "application/octet-stream"
                if (mimeFilterPrefix != null && !mime.startsWith(mimeFilterPrefix)) continue

                val id = cursor.getLong(idCol)
                results += DeviceFileItem(
                    path = path,
                    name = cursor.getString(nameCol) ?: File(path).name,
                    isDirectory = false,
                    sizeBytes = cursor.getLong(sizeCol),
                    modifiedAt = cursor.getLong(dateCol) * 1000L,
                    mimeType = mime,
                    isHidden = File(path).name.startsWith("."),
                    contentUri = ContentUris.withAppendedId(collectionUri, id)
                )
            }
        }
        results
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

    suspend fun moveToTrash(files: List<File>): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            for (src in files) {
                val dest = File(trashDir, "${UUID.randomUUID()}_${src.name}")
                if (!src.renameTo(dest)) {
                    src.copyRecursively(dest, overwrite = true)
                    src.deleteRecursively()
                }
                dao.insertTrash(
                    TrashEntryEntity(
                        trashPath = dest.absolutePath,
                        originalPath = src.absolutePath,
                        name = src.name,
                        sizeBytes = if (dest.isDirectory) 0L else dest.length()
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
}
