package com.folio.files.ui.components

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.os.Build
import android.util.LruCache
import android.util.Size as AndroidSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.folio.files.data.archive.ZipAndApkEngine
import com.folio.files.data.repository.DeviceFileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class FolderBadgeType {
    NONE, DOWNLOADS, CAMERA, MUSIC, DOCS, ARCHIVES, HIDDEN
}

private object VideoThumbnailCache {
    private val cache = object : LruCache<String, Bitmap>(64) {}

    fun get(path: String): Bitmap? = cache.get(path)
    fun put(path: String, bmp: Bitmap) {
        cache.put(path, bmp)
    }
}

private object ApkIconCache {
    private val cache = object : LruCache<String, Bitmap>(80) {}

    fun get(key: String): Bitmap? = cache.get(key)
    fun put(key: String, bmp: Bitmap) {
        cache.put(key, bmp)
    }
}

@Composable
fun ApkThumbnailImage(
    apkPath: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit
) {
    val context = LocalContext.current
    val cacheKey = "apk:$apkPath"
    val cached = ApkIconCache.get(cacheKey)
    val bitmap by produceState<Bitmap?>(initialValue = cached, key1 = apkPath) {
        if (ApkIconCache.get(cacheKey) != null) {
            value = ApkIconCache.get(cacheKey)
            return@produceState
        }
        val loaded = withContext(Dispatchers.IO) {
            ZipAndApkEngine.extractApkIconBitmap(context, File(apkPath))?.also {
                ApkIconCache.put(cacheKey, it)
            }
        }
        value = loaded
    }

    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        fallback()
    }
}

@Composable
fun InstalledAppIconImage(
    packageName: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit
) {
    val context = LocalContext.current
    val cacheKey = "pkg:$packageName"
    val cached = ApkIconCache.get(cacheKey)
    val bitmap by produceState<Bitmap?>(initialValue = cached, key1 = packageName) {
        if (ApkIconCache.get(cacheKey) != null) {
            value = ApkIconCache.get(cacheKey)
            return@produceState
        }
        val loaded = withContext(Dispatchers.IO) {
            ZipAndApkEngine.loadInstalledAppIconBitmap(context, packageName)?.also {
                ApkIconCache.put(cacheKey, it)
            }
        }
        value = loaded
    }

    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        fallback()
    }
}

@Composable
fun VideoThumbnailImage(
    path: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit
) {
    val cached = VideoThumbnailCache.get(path)
    val bitmap by produceState<Bitmap?>(initialValue = cached, key1 = path) {
        if (VideoThumbnailCache.get(path) != null) {
            value = VideoThumbnailCache.get(path)
            return@produceState
        }
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(path)
                if (!file.exists()) return@runCatching null
                val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ThumbnailUtils.createVideoThumbnail(file, AndroidSize(360, 360), null)
                } else {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(file.absolutePath)
                        retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            ?: retriever.frameAtTime
                    } finally {
                        runCatching { retriever.release() }
                    }
                }
                bmp?.also { VideoThumbnailCache.put(path, it) }
            }.getOrNull()
        }
        value = loaded
    }

    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        fallback()
    }
}

@Composable
fun FolioAppBarIcon(size: Dp = 30.dp) {
    Canvas(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(9.dp))
    ) {
        val w = this.size.width
        val h = this.size.height
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF60A5FA), Color(0xFF2563EB), Color(0xFF1D4ED8)),
                start = Offset(0f, 0f),
                end = Offset(w, h)
            ),
            topLeft = Offset.Zero,
            size = Size(w, h),
            cornerRadius = CornerRadius(w * 0.28f, w * 0.28f)
        )
        // Top rim highlight for 3D bevel
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.45f), Color.Transparent)
            ),
            topLeft = Offset(w * 0.04f, h * 0.04f),
            size = Size(w * 0.92f, h * 0.42f),
            cornerRadius = CornerRadius(w * 0.24f, w * 0.24f)
        )
        // Outer white folder silhouette matching launcher icon
        val folder = Path().apply {
            moveTo(w * 0.22f, h * 0.29f)
            lineTo(w * 0.44f, h * 0.29f)
            lineTo(w * 0.51f, h * 0.36f)
            lineTo(w * 0.78f, h * 0.36f)
            lineTo(w * 0.78f, h * 0.75f)
            lineTo(w * 0.22f, h * 0.75f)
            close()
        }
        drawPath(folder, color = Color.White)
        // Inner blue accent lines
        drawRoundRect(
            color = Color(0xFF93C5FD),
            topLeft = Offset(w * 0.31f, h * 0.45f),
            size = Size(w * 0.38f, h * 0.07f),
            cornerRadius = CornerRadius(w * 0.03f, w * 0.03f)
        )
        drawRoundRect(
            color = Color(0xFF3B82F6),
            topLeft = Offset(w * 0.31f, h * 0.57f),
            size = Size(w * 0.28f, h * 0.07f),
            cornerRadius = CornerRadius(w * 0.03f, w * 0.03f)
        )
    }
}

@Composable
fun ManilaFolderIcon(
    badge: FolderBadgeType = FolderBadgeType.NONE,
    size: Dp = 44.dp
) {
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height

            // Soft ground shadow
            drawRoundRect(
                color = Color(0x280F172A),
                topLeft = Offset(w * 0.14f, h * 0.80f),
                size = Size(w * 0.72f, h * 0.10f),
                cornerRadius = CornerRadius(w * 0.06f, w * 0.06f)
            )

            // Folder rear tab + body gradient
            val backPath = Path().apply {
                moveTo(w * 0.12f, h * 0.16f)
                lineTo(w * 0.39f, h * 0.16f)
                lineTo(w * 0.48f, h * 0.25f)
                lineTo(w * 0.88f, h * 0.25f)
                lineTo(w * 0.88f, h * 0.85f)
                lineTo(w * 0.12f, h * 0.85f)
                close()
            }
            drawPath(
                backPath,
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFD9A05B), Color(0xFFB37835))
                )
            )

            // Crisp tucked document sheets
            drawRoundRect(
                color = Color(0xFFE2E8F0),
                topLeft = Offset(w * 0.30f, h * 0.20f),
                size = Size(w * 0.51f, h * 0.54f),
                cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
            )
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(w * 0.35f, h * 0.23f),
                size = Size(w * 0.44f, h * 0.50f),
                cornerRadius = CornerRadius(w * 0.03f, w * 0.03f)
            )

            // 3D front flap with multi-stop warm gradient
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFF3C68A), Color(0xFFE2A863), Color(0xFFC88B44))
                ),
                topLeft = Offset(w * 0.12f, h * 0.31f),
                size = Size(w * 0.74f, h * 0.54f),
                cornerRadius = CornerRadius(w * 0.09f, w * 0.09f)
            )
            // Specular top bevel line
            drawRoundRect(
                color = Color.White.copy(alpha = 0.42f),
                topLeft = Offset(w * 0.14f, h * 0.32f),
                size = Size(w * 0.70f, h * 0.035f),
                cornerRadius = CornerRadius(w * 0.02f, w * 0.02f)
            )
            // Bottom depth rim
            drawRoundRect(
                color = Color(0xFFAE7332),
                topLeft = Offset(w * 0.12f, h * 0.79f),
                size = Size(w * 0.74f, h * 0.06f),
                cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
            )

            if (badge != FolderBadgeType.NONE) {
                val bx = w * 0.05f
                val by = h * 0.39f
                val bSize = w * 0.44f
                drawRoundRect(
                    color = Color(0x22000000),
                    topLeft = Offset(bx, by + w * 0.02f),
                    size = Size(bSize, bSize),
                    cornerRadius = CornerRadius(bSize * 0.26f, bSize * 0.26f)
                )
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.White, Color(0xFFF1F5F9))
                    ),
                    topLeft = Offset(bx, by),
                    size = Size(bSize, bSize),
                    cornerRadius = CornerRadius(bSize * 0.26f, bSize * 0.26f)
                )
                drawRoundRect(
                    color = Color(0xFFE2E8F0),
                    topLeft = Offset(bx, by),
                    size = Size(bSize, bSize),
                    cornerRadius = CornerRadius(bSize * 0.26f, bSize * 0.26f),
                    style = Stroke(width = w * 0.025f)
                )
            }
        }

        if (badge != FolderBadgeType.NONE) {
            val badgeIcon: ImageVector
            val badgeTint: Color
            when (badge) {
                FolderBadgeType.DOWNLOADS -> {
                    badgeIcon = Icons.Outlined.ArrowCircleDown
                    badgeTint = Color(0xFF2563EB)
                }
                FolderBadgeType.CAMERA -> {
                    badgeIcon = Icons.Outlined.PhotoCamera
                    badgeTint = Color(0xFF7C3AED)
                }
                FolderBadgeType.MUSIC -> {
                    badgeIcon = Icons.Outlined.MusicNote
                    badgeTint = Color(0xFF0D9488)
                }
                FolderBadgeType.DOCS -> {
                    badgeIcon = Icons.Outlined.Notes
                    badgeTint = Color(0xFF2563EB)
                }
                FolderBadgeType.ARCHIVES -> {
                    badgeIcon = Icons.Outlined.FolderZip
                    badgeTint = Color(0xFFD97706)
                }
                FolderBadgeType.HIDDEN -> {
                    badgeIcon = Icons.Outlined.VisibilityOff
                    badgeTint = Color(0xFF64748B)
                }
                FolderBadgeType.NONE -> {
                    badgeIcon = Icons.Outlined.Folder
                    badgeTint = Color(0xFF2563EB)
                }
            }
            val badgeOffsetX = size * 0.05f
            val badgeOffsetY = size * 0.39f
            val badgeBoxSize = size * 0.44f
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = badgeOffsetX, y = badgeOffsetY)
                    .size(badgeBoxSize),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = badgeIcon,
                    contentDescription = null,
                    tint = badgeTint,
                    modifier = Modifier.size(badgeBoxSize * 0.66f)
                )
            }
        }
    }
}

@Composable
fun MainStorageDriveIcon(size: Dp = 52.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val body = Path().apply {
            moveTo(w * 0.22f, h * 0.16f)
            lineTo(w * 0.78f, h * 0.16f)
            lineTo(w * 0.86f, h * 0.72f)
            lineTo(w * 0.14f, h * 0.72f)
            close()
        }
        drawPath(
            body,
            brush = Brush.verticalGradient(colors = listOf(Color(0xFFF1F5F9), Color(0xFFCBD5E1)))
        )
        val topHighlight = Path().apply {
            moveTo(w * 0.23f, h * 0.17f)
            lineTo(w * 0.77f, h * 0.17f)
            lineTo(w * 0.83f, h * 0.62f)
            lineTo(w * 0.17f, h * 0.62f)
            close()
        }
        drawPath(
            topHighlight,
            brush = Brush.verticalGradient(colors = listOf(Color.White, Color(0xFFE2E8F0)))
        )
        drawRoundRect(
            brush = Brush.verticalGradient(colors = listOf(Color(0xFF94A3B8), Color(0xFF64748B))),
            topLeft = Offset(w * 0.14f, h * 0.68f),
            size = Size(w * 0.72f, h * 0.16f),
            cornerRadius = CornerRadius(w * 0.05f, w * 0.05f)
        )
        drawCircle(
            color = Color(0xFF22C55E),
            radius = w * 0.042f,
            center = Offset(w * 0.24f, h * 0.76f)
        )
    }
}

@Composable
fun SdCardDriveIcon(size: Dp = 52.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val card = Path().apply {
            moveTo(w * 0.30f, h * 0.14f)
            lineTo(w * 0.76f, h * 0.14f)
            lineTo(w * 0.76f, h * 0.86f)
            lineTo(w * 0.22f, h * 0.86f)
            lineTo(w * 0.22f, h * 0.32f)
            close()
        }
        drawPath(
            card,
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF14B8A6), Color(0xFF0F766E), Color(0xFF115E59))
            )
        )
        for (i in 0..3) {
            drawRoundRect(
                brush = Brush.verticalGradient(colors = listOf(Color(0xFFFDE68A), Color(0xFFF59E0B))),
                topLeft = Offset(w * (0.34f + i * 0.095f), h * 0.22f),
                size = Size(w * 0.06f, h * 0.14f),
                cornerRadius = CornerRadius(w * 0.015f, w * 0.015f)
            )
        }
        drawRoundRect(
            color = Color(0x55FFFFFF),
            topLeft = Offset(w * 0.30f, h * 0.54f),
            size = Size(w * 0.38f, h * 0.20f),
            cornerRadius = CornerRadius(w * 0.03f, w * 0.03f)
        )
    }
}

@Composable
fun StorageAnalysisPieIcon(size: Dp = 52.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val pad = w * 0.14f
        val d = w - pad * 2f
        drawCircle(
            brush = Brush.linearGradient(colors = listOf(Color(0xFF60A5FA), Color(0xFF2563EB))),
            radius = d / 2f,
            center = Offset(w / 2f, w / 2f)
        )
        drawArc(
            brush = Brush.verticalGradient(colors = listOf(Color(0xFFFDE68A), Color(0xFFF59E0B))),
            startAngle = 180f,
            sweepAngle = 95f,
            useCenter = true,
            topLeft = Offset(pad, pad),
            size = Size(d, d)
        )
        drawLine(
            color = Color.White.copy(alpha = 0.85f),
            start = Offset(w / 2f, w / 2f),
            end = Offset(w / 2f, pad),
            strokeWidth = w * 0.035f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color.White.copy(alpha = 0.85f),
            start = Offset(w / 2f, w / 2f),
            end = Offset(pad, w / 2f),
            strokeWidth = w * 0.035f,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun SquircleIconTile(
    icon: ImageVector,
    tint: Color,
    size: Dp = 52.dp,
    iconSize: Dp = 28.dp
) {
    Surface(
        modifier = Modifier.size(size),
        shape = RoundedCornerShape(16.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.22f)),
        shadowElevation = 2.dp
    ) {
        Box(
            modifier = Modifier.background(
                Brush.linearGradient(
                    colors = listOf(
                        tint.copy(alpha = 0.16f),
                        MaterialTheme.colorScheme.surfaceContainerLowest
                    )
                )
            ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
fun PremiumFileIcon(item: DeviceFileItem, size: Dp = 44.dp) {
    if (item.isDirectory) {
        val lower = item.name.lowercase()
        val badge = when {
            lower == "downloads" || lower == "download" -> FolderBadgeType.DOWNLOADS
            lower == "dcim" || lower == "camera" || lower == "pictures" -> FolderBadgeType.CAMERA
            lower == "music" -> FolderBadgeType.MUSIC
            lower == "documents" -> FolderBadgeType.DOCS
            lower == "archives" -> FolderBadgeType.ARCHIVES
            lower.startsWith(".") -> FolderBadgeType.HIDDEN
            else -> FolderBadgeType.NONE
        }
        ManilaFolderIcon(badge = badge, size = size)
        return
    }

    val ext = File(item.path).extension.lowercase()
    if (ext == "apk") {
        ApkThumbnailImage(
            apkPath = item.path,
            contentDescription = item.name,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(14.dp))
        ) {
            SquircleIconTile(
                icon = Icons.Outlined.Android,
                tint = Color(0xFF16A34A),
                size = size,
                iconSize = size * 0.56f
            )
        }
        return
    }

    val (icon, tint) = when {
        item.mimeType.startsWith("image/") -> Icons.Outlined.Image to Color(0xFF7E22CE)
        item.mimeType.startsWith("audio/") -> Icons.Outlined.MusicNote to Color(0xFF0D9488)
        item.mimeType.startsWith("video/") -> Icons.Outlined.Theaters to Color(0xFFDC2626)
        ext in setOf("zip", "rar", "7z", "tar", "gz") -> Icons.Outlined.FolderZip to Color(0xFFD97706)
        ext == "pdf" -> Icons.Outlined.PictureAsPdf to Color(0xFFDC2626)
        ext in setOf("csv", "xls", "xlsx") -> Icons.Outlined.TableChart to Color(0xFF059669)
        ext in setOf("json", "xml", "kt", "kts", "md") -> Icons.Outlined.Code to Color(0xFFD97706)
        ext in setOf("txt", "doc", "docx", "ppt", "pptx") -> Icons.Outlined.Notes to Color(0xFF2563EB)
        else -> Icons.Outlined.InsertDriveFile to Color(0xFF64748B)
    }

    SquircleIconTile(
        icon = icon,
        tint = tint,
        size = size,
        iconSize = size * 0.56f
    )
}
