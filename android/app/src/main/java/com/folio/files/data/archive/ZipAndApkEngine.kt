package com.folio.files.data.archive

import android.content.Context
import android.content.pm.PackageManager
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
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ApkMetadata(
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val versionCode: Long,
    val permissions: List<String>,
    val icon: Drawable?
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

        return ApkMetadata(
            packageName = pkgInfo.packageName,
            appLabel = pkgInfo.applicationInfo?.loadLabel(pm)?.toString() ?: apkFile.nameWithoutExtension,
            versionName = pkgInfo.versionName ?: "1.0",
            versionCode = versionCode,
            permissions = pkgInfo.requestedPermissions?.toList() ?: emptyList(),
            icon = pkgInfo.applicationInfo?.loadIcon(pm)
        )
    }
}
