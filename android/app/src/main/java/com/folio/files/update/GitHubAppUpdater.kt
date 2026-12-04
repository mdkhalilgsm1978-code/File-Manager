package com.folio.files.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.folio.files.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkName: String,
    val apkSizeBytes: Long
)

sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState
    data class Downloading(val percent: Int, val downloadedBytes: Long, val totalBytes: Long) : UpdateDownloadState
    data class ReadyToInstall(val apkFile: File) : UpdateDownloadState
    data class Error(val message: String) : UpdateDownloadState
}

object GitHubAppUpdater {

    fun isNewerVersion(remoteVersion: String, currentVersion: String = BuildConfig.VERSION_NAME): Boolean {
        val rParts = remoteVersion.trimStart('v', 'V').split('.').mapNotNull { it.takeWhile(Char::isDigit).toIntOrNull() }
        val cParts = currentVersion.trimStart('v', 'V').split('.').mapNotNull { it.takeWhile(Char::isDigit).toIntOrNull() }
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    suspend fun checkLatestRelease(repo: String = BuildConfig.GITHUB_REPO): Result<AppReleaseInfo?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanRepo = repo.trim().removePrefix("https://github.com/").trim('/')
                if (!cleanRepo.contains('/')) error("Invalid GitHub repository format (expected owner/repo).")

                val url = URL("https://api.github.com/repos/$cleanRepo/releases/latest")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "FolioFiles-Android/${BuildConfig.VERSION_NAME}")
                }

                try {
                    val code = conn.responseCode
                    if (code == 404) return@runCatching null
                    if (code !in 200..299) error("GitHub returned HTTP $code")

                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    val tagName = json.optString("tag_name", "")
                    val versionName = tagName.trimStart('v', 'V')
                    if (tagName.isBlank() || !isNewerVersion(versionName, BuildConfig.VERSION_NAME)) {
                        return@runCatching null
                    }

                    val assets = json.optJSONArray("assets") ?: return@runCatching null
                    var chosenUrl = ""
                    var chosenName = ""
                    var chosenSize = 0L

                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        val name = asset.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            val dl = asset.optString("browser_download_url", "")
                            val sz = asset.optLong("size", 0L)
                            if (chosenUrl.isEmpty() || name.contains("release", ignoreCase = true)) {
                                chosenUrl = dl
                                chosenName = name
                                chosenSize = sz
                            }
                        }
                    }

                    if (chosenUrl.isEmpty()) return@runCatching null

                    AppReleaseInfo(
                        tagName = tagName,
                        versionName = versionName,
                        title = json.optString("name", tagName),
                        releaseNotes = json.optString("body", "").ifBlank { "New update ready to install." },
                        apkDownloadUrl = chosenUrl,
                        apkName = chosenName,
                        apkSizeBytes = chosenSize
                    )
                } finally {
                    conn.disconnect()
                }
            }
        }

    fun downloadApk(context: Context, release: AppReleaseInfo): Flow<UpdateDownloadState> = flow {
        try {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            updatesDir.listFiles()?.forEach { it.delete() }
            val targetApk = File(updatesDir, release.apkName.ifBlank { "update.apk" })

            val url = URL(release.apkDownloadUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15000
                readTimeout = 30000
                setRequestProperty("User-Agent", "FolioFiles-Android/${BuildConfig.VERSION_NAME}")
            }

            conn.connect()
            if (conn.responseCode !in 200..299) {
                emit(UpdateDownloadState.Error("Download failed (HTTP ${conn.responseCode})"))
                return@flow
            }

            val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.apkSizeBytes
            var downloaded = 0L
            var lastPct = -1

            conn.inputStream.use { input ->
                FileOutputStream(targetApk).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val pct = if (total > 0) ((downloaded * 100) / total).toInt().coerceIn(0, 100) else 0
                        if (pct != lastPct) {
                            lastPct = pct
                            emit(UpdateDownloadState.Downloading(pct, downloaded, total))
                        }
                    }
                }
            }
            conn.disconnect()

            if (!targetApk.exists() || targetApk.length() == 0L) {
                emit(UpdateDownloadState.Error("Downloaded APK file is empty."))
                return@flow
            }

            emit(UpdateDownloadState.ReadyToInstall(targetApk))
        } catch (t: Throwable) {
            emit(UpdateDownloadState.Error(t.message ?: "Update download failed"))
        }
    }.flowOn(Dispatchers.IO)

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildInstallPermissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun launchInAppInstaller(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
