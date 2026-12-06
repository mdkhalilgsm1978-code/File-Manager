package com.folio.files.data.archive

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ApkMetadata(
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val versionCode: Long,
    val permissions: List<String>,
    val icon: Drawable?,
    val iconBitmap: Bitmap? = null
)

data class ZipNodeEntry(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val compressedSizeBytes: Long
)

object ZipAndApkEngine {

    suspend fun createZip(
        sources: List<File>,
        outputZip: File,
        onProgress: (Int, Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(outputZip))).use { zos ->
                sources.forEachIndexed { index, file ->
                    addFileToZip(zos, file, "")
                    onProgress(index + 1, sources.size)
                }
            }
            outputZip
        }
    }

    private fun addFileToZip(zos: ZipOutputStream, file: File, parentPath: String) {
        val entryPath = if (parentPath.isEmpty()) file.name else "$parentPath/${file.name}"
        if (file.isDirectory) {
            zos.putNextEntry(ZipEntry("$entryPath/"))
            zos.closeEntry()
            file.listFiles()?.forEach { child -> addFileToZip(zos, child, entryPath) }
        } else {
            zos.putNextEntry(ZipEntry(entryPath))
            BufferedInputStream(FileInputStream(file)).use { bis ->
                bis.copyTo(zos, bufferSize = 16 * 1024)
            }
            zos.closeEntry()
        }
    }

    suspend fun listZipEntries(zipFile: File): List<ZipNodeEntry> = withContext(Dispatchers.IO) {
        runCatching {
            val list = mutableListOf<ZipNodeEntry>()
            ZipFile(zipFile).use { zf ->
                val entries = zf.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val cleanPath = entry.name.trim('/').replace('\\', '/')
                    if (cleanPath.isBlank()) continue
                    val name = cleanPath.substringAfterLast('/')
                    list += ZipNodeEntry(
                        path = cleanPath,
                        name = name,
                        isDirectory = entry.isDirectory,
                        sizeBytes = entry.size.coerceAtLeast(0L),
                        compressedSizeBytes = entry.compressedSize.coerceAtLeast(0L)
                    )
                }
            }
            list
        }.getOrElse {
            // Fallback to ZipInputStream if ZipFile cannot open a stream-backed archive
            runCatching {
                val list = mutableListOf<ZipNodeEntry>()
                ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val cleanPath = entry.name.trim('/').replace('\\', '/')
                        if (cleanPath.isNotBlank()) {
                            list += ZipNodeEntry(
                                path = cleanPath,
                                name = cleanPath.substringAfterLast('/'),
                                isDirectory = entry.isDirectory,
                                sizeBytes = entry.size.coerceAtLeast(0L),
                                compressedSizeBytes = entry.compressedSize.coerceAtLeast(0L)
                            )
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
                list
            }.getOrDefault(emptyList())
        }
    }

    fun getZipPreviewCacheFile(
        context: Context,
        zipFile: File,
        entryPath: String
    ): File {
        val cleanTarget = entryPath.trim('/').replace('\\', '/')
        val previewRoot = File(
            context.cacheDir,
            "zip_preview/${zipFile.absolutePath.hashCode().toUInt()}_${zipFile.lastModified()}"
        ).apply { mkdirs() }
        val canonicalRoot = previewRoot.canonicalPath
        val outFile = File(previewRoot, cleanTarget)
        if (!outFile.canonicalPath.startsWith(canonicalRoot)) {
            throw SecurityException("Blocked Zip Slip path traversal: $entryPath")
        }
        return outFile
    }

    suspend fun extractZipEntryToCache(
        context: Context,
        zipFile: File,
        entryPath: String
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanTarget = entryPath.trim('/').replace('\\', '/')
            val outFile = getZipPreviewCacheFile(context, zipFile, entryPath)
            if (outFile.exists() && outFile.isFile && outFile.length() > 0L) {
                return@runCatching outFile
            }
            outFile.parentFile?.mkdirs()

            var extracted = false
            runCatching {
                ZipFile(zipFile).use { zf ->
                    val entry = zf.getEntry(cleanTarget)
                        ?: zf.getEntry(entryPath)
                    if (entry != null && !entry.isDirectory) {
                        zf.getInputStream(entry).use { input ->
                            BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
                                input.copyTo(bos, bufferSize = 16 * 1024)
                            }
                        }
                        extracted = true
                    }
                }
            }

            if (!extracted) {
                ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                    var e = zis.nextEntry
                    while (e != null) {
                        val currentClean = e.name.trim('/').replace('\\', '/')
                        if (!e.isDirectory && currentClean == cleanTarget) {
                            BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
                                zis.copyTo(bos, bufferSize = 16 * 1024)
                            }
                            extracted = true
                            break
                        }
                        zis.closeEntry()
                        e = zis.nextEntry
                    }
                }
            }

            if (!extracted || !outFile.exists()) {
                error("Entry not found inside archive.")
            }
            outFile
        }
    }

    suspend fun extractZip(
        zipFile: File,
        destDir: File,
        onProgress: (String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            destDir.mkdirs()
            val canonicalDest = destDir.canonicalPath
            ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null) {
                    val outFile = File(destDir, entry.name)
                    if (!outFile.canonicalPath.startsWith(canonicalDest)) {
                        throw SecurityException("Blocked Zip Slip path traversal: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
                            zis.copyTo(bos, bufferSize = 16 * 1024)
                        }
                    }
                    onProgress(entry.name)
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            destDir
        }
    }

    fun drawableToBitmap(drawable: Drawable?, maxSizePx: Int = 128): Bitmap? {
        if (drawable == null) return null
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            val bmp = drawable.bitmap
            return if (bmp.width <= maxSizePx && bmp.height <= maxSizePx) bmp
            else Bitmap.createScaledBitmap(bmp, maxSizePx, maxSizePx, true)
        }
        val w = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(maxSizePx) ?: maxSizePx
        val h = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(maxSizePx) ?: maxSizePx
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }

    fun extractApkIconBitmap(context: Context, apkFile: File): Bitmap? {
        if (!apkFile.exists()) return null
        return runCatching {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
            } ?: return@runCatching null

            pkgInfo.applicationInfo?.apply {
                sourceDir = apkFile.absolutePath
                publicSourceDir = apkFile.absolutePath
            }
            val iconDrawable = pkgInfo.applicationInfo?.loadIcon(pm)
            drawableToBitmap(iconDrawable, 128)
        }.getOrNull()
    }

    fun loadInstalledAppIconBitmap(context: Context, packageName: String): Bitmap? {
        return runCatching {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            drawableToBitmap(drawable, 128)
        }.getOrNull()
    }

    fun inspectApk(context: Context, apkFile: File): ApkMetadata? {
        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
        } ?: return null

        pkgInfo.applicationInfo?.apply {
            sourceDir = apkFile.absolutePath
            publicSourceDir = apkFile.absolutePath
        }

        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode.toLong()
        }

        val iconDrawable = pkgInfo.applicationInfo?.loadIcon(pm)
        return ApkMetadata(
            packageName = pkgInfo.packageName,
            appLabel = pkgInfo.applicationInfo?.loadLabel(pm)?.toString() ?: apkFile.nameWithoutExtension,
            versionName = pkgInfo.versionName ?: "1.0",
            versionCode = versionCode,
            permissions = pkgInfo.requestedPermissions?.toList() ?: emptyList(),
            icon = iconDrawable,
            iconBitmap = drawableToBitmap(iconDrawable, 144)
        )
    }
}
