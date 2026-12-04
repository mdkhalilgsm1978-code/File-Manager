package com.folio.files.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.folio.files.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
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
    data object Applying : UpdateDownloadState
    data class Error(val message: String) : UpdateDownloadState
}

sealed interface UpdateInstallEvent {
    data object AwaitingUserConfirmation : UpdateInstallEvent
    data object Succeeded : UpdateInstallEvent
    data class Failed(val message: String) : UpdateInstallEvent
}

object GitHubAppUpdater {

    const val ACTION_INSTALL_RESULT = "com.folio.files.action.UPDATE_INSTALL_RESULT"

    private val _installEvents = MutableSharedFlow<UpdateInstallEvent>(extraBufferCapacity = 8)
    val installEvents: SharedFlow<UpdateInstallEvent> = _installEvents.asSharedFlow()

    fun notifyInstallEvent(event: UpdateInstallEvent) {
        _installEvents.tryEmit(event)
    }

    fun clearPendingApkCache(context: Context) {
        val updatesDir = File(context.cacheDir, "updates")
        updatesDir.listFiles()?.forEach { it.delete() }
    }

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

    fun formatReleaseNotes(rawBody: String): String {
        val markdownLinkRegex = Regex("""\[([^\]]+)\]\([^)]+\)""")
        val urlRegex = Regex("""https?://\S+""")
        val mentionRegex = Regex("""(?:\s+by\s+)?@[A-Za-z0-9-]+""")
        val commitTypeRegex = Regex("""^(feat|fix|chore|ci|ui|refactor|docs|perf|style|build)(\([^)]+\))?:\s*""", RegexOption.IGNORE_CASE)
        val trailingHashRegex = Regex("""\s*\([0-9a-f]{6,10}\)\s*$""", RegexOption.IGNORE_CASE)

        val seen = LinkedHashSet<String>()
        val formatted = ArrayList<String>()

        for (rawLine in rawBody.lineSequence()) {
            var line = rawLine.trim()
            if (line.isBlank()) continue

            val strippedHeader = line.trimStart('#', '*', '-', '•', ' ').trim()
            val lower = strippedHeader.lowercase()
            if (lower.startsWith("what's changed") ||
                lower.startsWith("what's new") ||
                lower.startsWith("full changelog") ||
                lower.startsWith("new contributors") ||
                lower.startsWith("merge pull request") ||
                lower.startsWith("merge branch") ||
                lower.startsWith("wip")
            ) {
                continue
            }

            line = line.trimStart('-', '*', '•', ' ').trim()
            line = markdownLinkRegex.replace(line, "$1")
            line = line.replace(Regex("""\s+in\s+https?://\S+""", RegexOption.IGNORE_CASE), "")
            line = urlRegex.replace(line, "")
            line = mentionRegex.replace(line, "")
            line = trailingHashRegex.replace(line, "")
            line = commitTypeRegex.replace(line, "")
            line = line.replace(Regex("""\s{2,}"""), " ").trim(' ', '.', ',', ';', ':')

            if (line.length < 4) continue

            val normalized = line.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase() else ch.toString()
            }
            if (seen.add(normalized.lowercase())) {
                formatted.add("• $normalized")
                if (formatted.size >= 6) break
            }
        }

        return if (formatted.isNotEmpty()) {
            formatted.joinToString("\n")
        } else {
            "• Performance improvements and bug fixes."
        }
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
                        releaseNotes = formatReleaseNotes(json.optString("body", "")),
                        apkDownloadUrl = chosenUrl,
                        apkName = chosenName,
                        apkSizeBytes = chosenSize
                    )
                } finally {
                    conn.disconnect()
                }
            }
        }

    fun downloadAndApplyUpdate(context: Context, release: AppReleaseInfo): Flow<UpdateDownloadState> = flow {
        val appContext = context.applicationContext
        val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
        clearPendingApkCache(appContext)
        val targetApk = File(updatesDir, release.apkName.ifBlank { "update.apk" })

        try {
            val url = URL(release.apkDownloadUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15000
                readTimeout = 30000
                setRequestProperty("User-Agent", "FolioFiles-Android/${BuildConfig.VERSION_NAME}")
            }

            try {
                conn.connect()
                if (conn.responseCode !in 200..299) {
                    emit(UpdateDownloadState.Error("Download failed (HTTP ${conn.responseCode})"))
                    return@flow
                }

                val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.apkSizeBytes
                var downloaded = 0L
                var lastPct = -1

                emit(UpdateDownloadState.Downloading(0, 0L, total))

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
            } finally {
                conn.disconnect()
            }

            if (!targetApk.exists() || targetApk.length() == 0L) {
                emit(UpdateDownloadState.Error("Downloaded update package is empty."))
                return@flow
            }

            emit(UpdateDownloadState.Applying)
            installWithPackageInstaller(appContext, targetApk)
        } catch (t: Throwable) {
            targetApk.delete()
            emit(UpdateDownloadState.Error(t.message ?: "Unable to apply update."))
        }
    }.flowOn(Dispatchers.IO)

    private fun installWithPackageInstaller(appContext: Context, apkFile: File) {
        val installer = appContext.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(appContext.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                setRequestUpdateOwnership(true)
            }
        }

        val sessionId = installer.createSession(params)
        var session: PackageInstaller.Session? = null
        try {
            session = installer.openSession(sessionId)
            session.openWrite("base.apk", 0, apkFile.length()).use { out ->
                apkFile.inputStream().use { input ->
                    input.copyTo(out, bufferSize = 32 * 1024)
                }
                session.fsync(out)
            }

            val receiverIntent = Intent(appContext, UpdateInstallReceiver::class.java).apply {
                action = ACTION_INSTALL_RESULT
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getBroadcast(appContext, sessionId, receiverIntent, flags)
            session.commit(pendingIntent.intentSender)
            apkFile.delete()
        } catch (t: Throwable) {
            runCatching { session?.abandon() }
            throw t
        } finally {
            runCatching { session?.close() }
        }
    }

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
}

