package com.folio.files.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.media.AudioManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.folio.files.data.archive.ApkMetadata
import com.folio.files.data.archive.ZipAndApkEngine
import com.folio.files.data.archive.ZipNodeEntry
import com.folio.files.data.repository.DeviceFileItem
import com.folio.files.media.BackgroundAudioManager
import com.folio.files.ui.ActiveViewer
import com.folio.files.ui.components.PremiumFileIcon
import com.folio.files.ui.formatBytes
import com.folio.files.ui.formatTimestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun ViewerHost(
    viewer: ActiveViewer,
    favoritePaths: Set<String>,
    onClose: () -> Unit,
    onSaveText: (DeviceFileItem, String) -> Unit,
    onExtractZip: (DeviceFileItem) -> Unit,
    onPreviewZipEntry: (DeviceFileItem, String) -> Unit,
    onInstallApk: (DeviceFileItem) -> Unit,
    onShare: (DeviceFileItem) -> Unit,
    onToggleFavorite: (DeviceFileItem) -> Unit,
    onDeleteItem: (DeviceFileItem) -> Unit,
    onSwitchVideoToBackgroundAudio: (List<DeviceFileItem>, Int, Long) -> Unit,
    onSwitchBackgroundAudioToVideo: () -> Unit
) {
    when (viewer) {
        is ActiveViewer.ImageGallery -> ImageGalleryDialog(
            items = viewer.items,
            initialIndex = viewer.initialIndex,
            favoritePaths = favoritePaths,
            onClose = onClose,
            onShare = onShare,
            onToggleFavorite = onToggleFavorite,
            onDeleteItem = onDeleteItem
        )
        is ActiveViewer.MediaPlayback -> MediaPlayerDialog(
            items = viewer.items,
            initialIndex = viewer.initialIndex,
            isVideo = viewer.isVideo,
            initialPositionMs = viewer.initialPositionMs,
            onClose = onClose,
            onSwitchVideoToBackgroundAudio = onSwitchVideoToBackgroundAudio,
            onSwitchBackgroundAudioToVideo = onSwitchBackgroundAudioToVideo
        )
        is ActiveViewer.PdfDocument -> PdfViewerDialog(viewer.item, onClose)
        is ActiveViewer.TextDocument -> TextViewerDialog(viewer.item, onClose, onSaveText)
        is ActiveViewer.ZipArchive -> ZipViewerDialog(
            item = viewer.item,
            onClose = onClose,
            onExtract = onExtractZip,
            onPreviewEntry = onPreviewZipEntry
        )
        is ActiveViewer.ApkPackage -> ApkInspectorDialog(viewer.item, viewer.metadata, onClose, onInstallApk)
        is ActiveViewer.Properties -> PropertiesDialog(viewer.item, onClose)
    }
}

private data class ImageDimensions(val width: Int, val height: Int)

@Composable
private fun ImageGalleryDialog(
    items: List<DeviceFileItem>,
    initialIndex: Int,
    favoritePaths: Set<String>,
    onClose: () -> Unit,
    onShare: (DeviceFileItem) -> Unit,
    onToggleFavorite: (DeviceFileItem) -> Unit,
    onDeleteItem: (DeviceFileItem) -> Unit
) {
    val context = LocalContext.current
    val galleryItems = remember(items) { mutableStateListOf<DeviceFileItem>().apply { addAll(items) } }
    if (galleryItems.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }

    val safeInitial = initialIndex.coerceIn(0, (galleryItems.size - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { galleryItems.size })
    val current = galleryItems.getOrNull(pagerState.currentPage)
    var showOverlay by remember { mutableStateOf(true) }
    var showDetails by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<DeviceFileItem?>(null) }
    var rotationDegrees by remember(pagerState.currentPage) { mutableFloatStateOf(0f) }

    val dimensions by produceState<ImageDimensions?>(initialValue = null, key1 = current?.path) {
        value = current?.let { item ->
            withContext(Dispatchers.IO) {
                runCatching {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(item.path, opts)
                    if (opts.outWidth > 0 && opts.outHeight > 0) {
                        ImageDimensions(opts.outWidth, opts.outHeight)
                    } else null
                }.getOrNull()
            }
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                var scale by remember(page) { mutableFloatStateOf(1f) }
                var offsetX by remember(page) { mutableFloatStateOf(0f) }
                var offsetY by remember(page) { mutableFloatStateOf(0f) }
                val activeRotation = if (page == pagerState.currentPage) rotationDegrees else 0f

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(page) {
                            detectTapGestures(
                                onTap = { showOverlay = !showOverlay },
                                onDoubleTap = {
                                    if (scale > 1.05f) {
                                        scale = 1f
                                        offsetX = 0f
                                        offsetY = 0f
                                    } else {
                                        scale = 2.5f
                                    }
                                }
                            )
                        }
                        .pointerInput(page) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    val pointerCount = event.changes.count { it.pressed }
                                    if (pointerCount > 1 || scale > 1.01f) {
                                        val zoom = event.calculateZoom()
                                        val pan = event.calculatePan()
                                        val nextScale = (scale * zoom).coerceIn(1f, 4f)
                                        scale = nextScale
                                        if (nextScale > 1.01f) {
                                            offsetX += pan.x
                                            offsetY += pan.y
                                            event.changes.forEach { change ->
                                                if (change.positionChanged()) change.consume()
                                            }
                                        } else {
                                            offsetX = 0f
                                            offsetY = 0f
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = File(galleryItems[page].path),
                        contentDescription = galleryItems[page].name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY,
                                rotationZ = activeRotation
                            )
                    )
                }
            }

            if (showOverlay) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(Color.Black.copy(alpha = 0.68f))
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = current?.name ?: "",
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (current != null) {
                            val resPart = dimensions?.let { "${it.width}×${it.height} · " } ?: ""
                            val ext = File(current.path).extension.uppercase(Locale.US)
                            val fmtPart = if (ext.isNotEmpty()) "$ext · " else ""
                            Text(
                                text = "${pagerState.currentPage + 1}/${galleryItems.size} · $resPart$fmtPart${formatBytes(current.sizeBytes)}",
                                color = Color.White.copy(alpha = 0.85f),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(onClick = { rotationDegrees = (rotationDegrees + 90f) % 360f }) {
                        Icon(Icons.Outlined.RotateRight, contentDescription = "Rotate", tint = Color.White)
                    }
                }

                if (current != null) {
                    val isFav = current.path in favoritePaths
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(Color.Black.copy(alpha = 0.74f))
                            .navigationBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GalleryBottomAction(
                            icon = Icons.Outlined.Share,
                            label = "Share",
                            onClick = { onShare(current) }
                        )
                        GalleryBottomAction(
                            icon = if (isFav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            label = if (isFav) "Saved" else "Favorite",
                            tint = if (isFav) Color(0xFFF43F5E) else Color.White,
                            onClick = { onToggleFavorite(current) }
                        )
                        GalleryBottomAction(
                            icon = Icons.Outlined.Wallpaper,
                            label = "Wallpaper",
                            onClick = {
                                runCatching {
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        File(current.path)
                                    )
                                    val attachIntent = Intent(Intent.ACTION_ATTACH_DATA).apply {
                                        addCategory(Intent.CATEGORY_DEFAULT)
                                        setDataAndType(uri, current.mimeType.ifBlank { "image/*" })
                                        putExtra("mimeType", current.mimeType.ifBlank { "image/*" })
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(attachIntent, "Set image as"))
                                }
                            }
                        )
                        GalleryBottomAction(
                            icon = Icons.Outlined.Info,
                            label = "Details",
                            onClick = { showDetails = true }
                        )
                        GalleryBottomAction(
                            icon = Icons.Outlined.Delete,
                            label = "Delete",
                            tint = Color(0xFFFCA5A5),
                            onClick = { pendingDelete = current }
                        )
                    }
                }
            }
        }
    }

    if (showDetails && current != null) {
        val ext = File(current.path).extension.uppercase(Locale.US).ifBlank { current.mimeType }
        val resText = dimensions?.let {
            val mp = (it.width.toDouble() * it.height.toDouble()) / 1_000_000.0
            "${it.width} × ${it.height} px (${String.format(Locale.US, "%.1f", mp)} MP)"
        } ?: "Unknown"
        AlertDialog(
            onDismissRequest = { showDetails = false },
            title = { Text("Image Details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Name: ${current.name}", style = MaterialTheme.typography.bodySmall)
                    Text("Resolution: $resText", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    Text("Size: ${formatBytes(current.sizeBytes)} (${current.sizeBytes} bytes)", style = MaterialTheme.typography.bodySmall)
                    Text("Format: $ext (${current.mimeType})", style = MaterialTheme.typography.bodySmall)
                    Text("Modified: ${formatTimestamp(current.modifiedAt)}", style = MaterialTheme.typography.bodySmall)
                    Text("Location: ${current.path}", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { showDetails = false }) { Text("Close") }
            }
        )
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Move to Recycle Bin?") },
            text = { Text("Delete \"${target.name}\"? You can restore it later from Tools -> Recycle Bin.") },
            confirmButton = {
                Button(onClick = {
                    pendingDelete = null
                    onDeleteItem(target)
                    galleryItems.removeAll { it.path == target.path }
                    if (galleryItems.isEmpty()) {
                        onClose()
                    }
                }) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun GalleryBottomAction(
    icon: ImageVector,
    label: String,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, color = tint, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
private fun MediaPlayerDialog(
    items: List<DeviceFileItem>,
    initialIndex: Int,
    isVideo: Boolean,
    initialPositionMs: Long,
    onClose: () -> Unit,
    onSwitchVideoToBackgroundAudio: (List<DeviceFileItem>, Int, Long) -> Unit,
    onSwitchBackgroundAudioToVideo: () -> Unit
) {
    val context = LocalContext.current

    if (!isVideo) {
        val bgState by BackgroundAudioManager.state.collectAsState()
        val currentTrack = bgState.currentItem ?: items.getOrNull(initialIndex)
        var showQueueSheet by remember { mutableStateOf(false) }

        val infiniteTransition = rememberInfiniteTransition(label = "AudioEqSpin")
        val discAngle by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 11000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "DiscSpin"
        )
        val eqBar1 by infiniteTransition.animateFloat(
            initialValue = 0.25f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
            label = "Eq1"
        )
        val eqBar2 by infiniteTransition.animateFloat(
            initialValue = 0.85f, targetValue = 0.30f,
            animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse),
            label = "Eq2"
        )
        val eqBar3 by infiniteTransition.animateFloat(
            initialValue = 0.4f, targetValue = 0.95f,
            animationSpec = infiniteRepeatable(tween(360), RepeatMode.Reverse),
            label = "Eq3"
        )
        val eqBar4 by infiniteTransition.animateFloat(
            initialValue = 0.9f, targetValue = 0.22f,
            animationSpec = infiniteRepeatable(tween(480), RepeatMode.Reverse),
            label = "Eq4"
        )
        val eqBar5 by infiniteTransition.animateFloat(
            initialValue = 0.3f, targetValue = 0.88f,
            animationSpec = infiniteRepeatable(tween(400), RepeatMode.Reverse),
            label = "Eq5"
        )

        Dialog(
            onDismissRequest = onClose,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = Color(0xFF090D16),
                contentColor = Color.White
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xFF0F172A), Color(0xFF090D16), Color(0xFF020617))
                            )
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Top Bar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalIconButton(
                                onClick = onClose,
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = Color.White.copy(alpha = 0.1f),
                                    contentColor = Color.White
                                )
                            ) {
                                Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Minimize")
                            }
                            Column(
                                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = if (bgState.isVideoAsAudio) "BACKGROUND AUDIO" else "NOW PLAYING",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF5EEAD4),
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Continues in background when minimized",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.6f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (bgState.isVideoAsAudio) {
                                IconButton(onClick = onSwitchBackgroundAudioToVideo) {
                                    Icon(Icons.Outlined.OndemandVideo, contentDescription = "Video", tint = Color.White)
                                }
                            }
                            IconButton(onClick = { showQueueSheet = !showQueueSheet }) {
                                Icon(
                                    Icons.Outlined.QueueMusic,
                                    contentDescription = "Playlist Queue",
                                    tint = if (showQueueSheet) Color(0xFF5EEAD4) else Color.White
                                )
                            }
                            IconButton(onClick = {
                                BackgroundAudioManager.stop(context)
                                onClose()
                            }) {
                                Icon(Icons.Outlined.StopCircle, contentDescription = "Stop", tint = Color(0xFFFCA5A5))
                            }
                        }

                        if (!showQueueSheet) {
                            // Centerpiece Vinyl Disc + Live Equalizer + Title
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(210.dp)
                                        .graphicsLayer {
                                            rotationZ = if (bgState.isPlaying) discAngle else 0f
                                        }
                                        .clip(CircleShape)
                                        .background(
                                            Brush.sweepGradient(
                                                colors = listOf(
                                                    Color(0xFF0F766E),
                                                    Color(0xFF2563EB),
                                                    Color(0xFF7C3AED),
                                                    Color(0xFF0D9488),
                                                    Color(0xFF0F766E)
                                                )
                                            )
                                        )
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(164.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF0F172A)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(92.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    Brush.linearGradient(
                                                        colors = listOf(Color(0xFF14B8A6), Color(0xFF2563EB))
                                                    )
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (bgState.isVideoAsAudio) Icons.Outlined.Headset else Icons.Outlined.MusicNote,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(40.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(22.dp))

                                // Animated 5-bar Equalizer Waveform
                                Row(
                                    modifier = Modifier.height(28.dp),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    val bars = listOf(eqBar1, eqBar2, eqBar3, eqBar4, eqBar5)
                                    bars.forEach { level ->
                                        val h = if (bgState.isPlaying) (8f + 18f * level).dp else 6.dp
                                        Box(
                                            modifier = Modifier
                                                .width(5.dp)
                                                .height(h)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(Color(0xFF5EEAD4))
                                        )
                                    }
                                }

                                Spacer(Modifier.height(16.dp))

                                Text(
                                    text = currentTrack?.name ?: "No track",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Track ${bgState.currentIndex + 1} of ${bgState.playlist.size.coerceAtLeast(1)}" +
                                        (currentTrack?.let { " · ${formatBytes(it.sizeBytes)}" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.68f)
                                )
                            }
                        } else {
                            // Embedded Playlist Queue
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Up Next (${bgState.playlist.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF5EEAD4)
                                )
                                LazyColumn(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    itemsIndexed(bgState.playlist) { idx, track ->
                                        val isCurrent = idx == bgState.currentIndex
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (isCurrent) Color(0xFF134E4A) else Color.White.copy(alpha = 0.06f),
                                            border = BorderStroke(
                                                1.dp,
                                                if (isCurrent) Color(0xFF2DD4BF) else Color.White.copy(alpha = 0.10f)
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { BackgroundAudioManager.skipToIndex(context, idx) }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(
                                                    if (isCurrent) Icons.Outlined.GraphicEq else Icons.Outlined.MusicNote,
                                                    contentDescription = null,
                                                    tint = if (isCurrent) Color(0xFF5EEAD4) else Color.White.copy(alpha = 0.7f),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = track.name,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = Color.White,
                                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Seek bar & Transport Controls
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val duration = bgState.durationMs.coerceAtLeast(1L)
                            val pos = bgState.positionMs.coerceIn(0L, duration)
                            Slider(
                                value = pos.toFloat() / duration.toFloat(),
                                onValueChange = { fraction ->
                                    BackgroundAudioManager.seekTo(context, (fraction * duration).toLong())
                                },
                                colors = SliderDefaults.colors(
                                    thumbColor = Color(0xFF2DD4BF),
                                    activeTrackColor = Color(0xFF2DD4BF),
                                    inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    formatMediaDuration(pos),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.72f)
                                )
                                Text(
                                    formatMediaDuration(bgState.durationMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.72f)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { BackgroundAudioManager.toggleShuffle(context) }) {
                                    Icon(
                                        Icons.Outlined.Shuffle,
                                        contentDescription = "Shuffle",
                                        tint = if (bgState.shuffleEnabled) Color(0xFF5EEAD4) else Color.White.copy(alpha = 0.6f)
                                    )
                                }
                                IconButton(onClick = { BackgroundAudioManager.skipPrevious(context) }) {
                                    Icon(Icons.Outlined.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(34.dp))
                                }
                                FilledIconButton(
                                    onClick = { BackgroundAudioManager.togglePlayPause(context) },
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = Color(0xFF14B8A6),
                                        contentColor = Color(0xFF042F2E)
                                    ),
                                    modifier = Modifier.size(64.dp)
                                ) {
                                    Icon(
                                        imageVector = if (bgState.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                        contentDescription = if (bgState.isPlaying) "Pause" else "Play",
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                                IconButton(onClick = { BackgroundAudioManager.skipNext(context) }) {
                                    Icon(Icons.Outlined.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(34.dp))
                                }
                                IconButton(onClick = { BackgroundAudioManager.cycleRepeatMode(context) }) {
                                    val repeatIcon = if (bgState.repeatMode == Player.REPEAT_MODE_ONE) {
                                        Icons.Outlined.RepeatOne
                                    } else {
                                        Icons.Outlined.Repeat
                                    }
                                    val repeatTint = if (bgState.repeatMode != Player.REPEAT_MODE_OFF) {
                                        Color(0xFF5EEAD4)
                                    } else {
                                        Color.White.copy(alpha = 0.6f)
                                    }
                                    Icon(repeatIcon, contentDescription = "Repeat", tint = repeatTint)
                                }
                            }
                        }
                    }
                }
            }
        }
        return
    }

    val player = remember { ExoPlayer.Builder(context).build() }
    var activeVideoName by remember(items, initialIndex) {
        mutableStateOf(items.getOrNull(initialIndex)?.name ?: "Video Player")
    }
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxSystemVol = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }

    var isLandscape by remember { mutableStateOf(false) }
    var brightness by remember {
        val currentWinB = activity?.window?.attributes?.screenBrightness ?: -1f
        mutableFloatStateOf(if (currentWinB in 0.05f..1f) currentWinB else 0.7f)
    }
    var volumeLevel by remember {
        mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxSystemVol.toFloat())
    }
    var hudMessage by remember { mutableStateOf<String?>(null) }
    var hudIcon by remember { mutableStateOf(Icons.Outlined.Brightness6) }
    var playerContainerSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(hudMessage) {
        if (hudMessage != null) {
            kotlinx.coroutines.delay(1300L)
            hudMessage = null
        }
    }

    LaunchedEffect(items, initialIndex, initialPositionMs) {
        val mediaItems = items.map { MediaItem.fromUri(Uri.fromFile(File(it.path))) }
        player.setMediaItems(mediaItems, initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)), initialPositionMs)
        player.prepare()
        player.playWhenReady = true
    }

    DisposableEffect(Unit) {
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                activeVideoName = items.getOrNull(player.currentMediaItemIndex)?.name ?: "Video Player"
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let { win ->
                val lp = win.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                win.attributes = lp
            }
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top Controls with Rotate + BG Audio
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = Color.White)
                }
                Text(
                    text = activeVideoName,
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    isLandscape = !isLandscape
                    activity?.requestedOrientation = if (isLandscape) {
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                    }
                    hudIcon = Icons.Outlined.ScreenRotation
                    hudMessage = if (isLandscape) "Landscape" else "Portrait"
                }) {
                    Icon(Icons.Outlined.ScreenRotation, contentDescription = "Rotate Screen", tint = Color.White)
                }
                FilledTonalButton(
                    onClick = {
                        val idx = player.currentMediaItemIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
                        val pos = player.currentPosition.coerceAtLeast(0L)
                        player.pause()
                        onSwitchVideoToBackgroundAudio(items, idx, pos)
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Outlined.Headset, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("BG Audio", style = MaterialTheme.typography.labelMedium)
                }
            }

            // Video Stage with Left-Half Brightness & Right-Half Volume Vertical Drag Gestures
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .onSizeChanged { playerContainerSize = it }
                    .pointerInput(maxSystemVol) {
                        detectVerticalDragGestures { change, dragAmount ->
                            val w = playerContainerSize.width.takeIf { it > 0 } ?: return@detectVerticalDragGestures
                            val h = playerContainerSize.height.takeIf { it > 0 } ?: return@detectVerticalDragGestures
                            change.consume()
                            val delta = -dragAmount / (h * 0.7f)
                            if (change.position.x < w / 2f) {
                                val nextB = (brightness + delta).coerceIn(0.05f, 1f)
                                brightness = nextB
                                activity?.window?.let { win ->
                                    val lp = win.attributes
                                    lp.screenBrightness = nextB
                                    win.attributes = lp
                                }
                                hudIcon = Icons.Outlined.Brightness6
                                hudMessage = "Brightness ${(nextB * 100f).roundToInt()}%"
                            } else {
                                val nextV = (volumeLevel + delta).coerceIn(0f, 1f)
                                volumeLevel = nextV
                                val streamTarget = (nextV * maxSystemVol).roundToInt().coerceIn(0, maxSystemVol)
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, streamTarget, 0)
                                hudIcon = if (nextV <= 0.02f) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp
                                hudMessage = "Volume ${(nextV * 100f).roundToInt()}%"
                            }
                        }
                    }
            ) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            this.player = player
                            useController = true
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                androidx.compose.animation.AnimatedVisibility(
                    visible = hudMessage != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.Black.copy(alpha = 0.78f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(hudIcon, contentDescription = null, tint = Color(0xFF60A5FA), modifier = Modifier.size(20.dp))
                            Text(
                                text = hudMessage ?: "",
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Compact Bottom Quick Brightness & Volume Sliders
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0F172A))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Outlined.Brightness6, contentDescription = "Brightness", tint = Color(0xFFFBBF24), modifier = Modifier.size(16.dp))
                    Slider(
                        value = brightness,
                        onValueChange = { v ->
                            val nextB = v.coerceIn(0.05f, 1f)
                            brightness = nextB
                            activity?.window?.let { win ->
                                val lp = win.attributes
                                lp.screenBrightness = nextB
                                win.attributes = lp
                            }
                        },
                        valueRange = 0.05f..1f,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Outlined.VolumeUp, contentDescription = "Volume", tint = Color(0xFF60A5FA), modifier = Modifier.size(16.dp))
                    Slider(
                        value = volumeLevel,
                        onValueChange = { v ->
                            val nextV = v.coerceIn(0f, 1f)
                            volumeLevel = nextV
                            val streamTarget = (nextV * maxSystemVol).roundToInt().coerceIn(0, maxSystemVol)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, streamTarget, 0)
                        },
                        valueRange = 0f..1f,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

private fun formatMediaDuration(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    val hrs = mins / 60L
    return if (hrs > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins % 60L, secs)
    } else {
        String.format(Locale.US, "%d:%02d", mins, secs)
    }
}

@Composable
private fun PdfViewerDialog(item: DeviceFileItem, onClose: () -> Unit) {
    var pages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var totalPdfPages by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var zoomScale by remember(item.path) { mutableFloatStateOf(1f) }
    var panX by remember(item.path) { mutableFloatStateOf(0f) }
    var panY by remember(item.path) { mutableFloatStateOf(0f) }

    LaunchedEffect(item.path) {
        loading = true
        pages = withContext(Dispatchers.IO) {
            val bitmaps = mutableListOf<Bitmap>()
            val pfd = ParcelFileDescriptor.open(File(item.path), ParcelFileDescriptor.MODE_READ_ONLY)
            PdfRenderer(pfd).use { renderer ->
                totalPdfPages = renderer.pageCount
                val count = renderer.pageCount.coerceAtMost(50)
                for (i in 0 until count) {
                    renderer.openPage(i).use { page ->
                        val bmp = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmaps += bmp
                    }
                }
            }
            pfd.close()
            bitmaps
        }
        loading = false
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                @OptIn(ExperimentalMaterial3Api::class)
                TopAppBar(
                    title = {
                        Column {
                            Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (totalPdfPages > 0) {
                                Text(
                                    "${pages.size}/$totalPdfPages pages · ${(zoomScale * 100f).roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close")
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                val next = (zoomScale - 0.35f).coerceIn(1f, 4f)
                                zoomScale = next
                                if (next <= 1.01f) {
                                    panX = 0f
                                    panY = 0f
                                }
                            },
                            enabled = zoomScale > 1.05f
                        ) {
                            Icon(Icons.Outlined.ZoomOut, contentDescription = "Zoom out")
                        }
                        IconButton(
                            onClick = { zoomScale = (zoomScale + 0.35f).coerceIn(1f, 4f) },
                            enabled = zoomScale < 3.95f
                        ) {
                            Icon(Icons.Outlined.ZoomIn, contentDescription = "Zoom in")
                        }
                        if (zoomScale > 1.05f) {
                            TextButton(onClick = {
                                zoomScale = 1f
                                panX = 0f
                                panY = 0f
                            }) {
                                Text("Reset")
                            }
                        }
                    }
                )
            }
        ) { pad ->
            if (loading) {
                Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(pad)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .pointerInput(item.path) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (zoomScale > 1.05f) {
                                        zoomScale = 1f
                                        panX = 0f
                                        panY = 0f
                                    } else {
                                        zoomScale = 2.2f
                                    }
                                }
                            )
                        }
                        .pointerInput(item.path) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    val pointerCount = event.changes.count { it.pressed }
                                    if (pointerCount > 1 || zoomScale > 1.02f) {
                                        val zoom = event.calculateZoom()
                                        val pan = event.calculatePan()
                                        val nextZoom = (zoomScale * zoom).coerceIn(1f, 4f)
                                        zoomScale = nextZoom
                                        if (nextZoom > 1.02f) {
                                            panX += pan.x
                                            panY += pan.y
                                            event.changes.forEach { ch ->
                                                if (ch.positionChanged()) ch.consume()
                                            }
                                        } else {
                                            panX = 0f
                                            panY = 0f
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = zoomScale,
                                scaleY = zoomScale,
                                translationX = panX,
                                translationY = panY
                            ),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        userScrollEnabled = zoomScale <= 1.05f
                    ) {
                        items(pages) { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)),
                                contentScale = ContentScale.FillWidth
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TextViewerDialog(
    item: DeviceFileItem,
    onClose: () -> Unit,
    onSave: (DeviceFileItem, String) -> Unit
) {
    var content by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }

    LaunchedEffect(item.path) {
        content = withContext(Dispatchers.IO) {
            runCatching { File(item.path).readText() }.getOrDefault("Unable to read file.")
        }
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                @OptIn(ExperimentalMaterial3Api::class)
                TopAppBar(
                    title = { Text(item.name, maxLines = 1) },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close")
                        }
                    },
                    actions = {
                        if (editing) {
                            TextButton(onClick = {
                                onSave(item, content)
                                editing = false
                            }) { Text("Save") }
                        } else {
                            IconButton(onClick = { editing = true }) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Edit")
                            }
                        }
                    }
                )
            }
        ) { pad ->
            if (editing) {
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    modifier = Modifier.fillMaxSize().padding(pad).padding(12.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(pad).padding(16.dp)
                ) {
                    item {
                        Text(
                            text = content,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ZipViewerDialog(
    item: DeviceFileItem,
    onClose: () -> Unit,
    onExtract: (DeviceFileItem) -> Unit,
    onPreviewEntry: (DeviceFileItem, String) -> Unit
) {
    var allEntries by remember { mutableStateOf<List<ZipNodeEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var currentPrefix by remember(item.path) { mutableStateOf("") }

    LaunchedEffect(item.path) {
        loading = true
        allEntries = ZipAndApkEngine.listZipEntries(File(item.path))
        loading = false
    }

    val visibleNodes = remember(allEntries, currentPrefix) {
        val dirSet = LinkedHashSet<String>()
        val directFiles = mutableListOf<ZipNodeEntry>()

        for (entry in allEntries) {
            if (currentPrefix.isNotEmpty() && !entry.path.startsWith("$currentPrefix/")) continue
            val rest = if (currentPrefix.isEmpty()) entry.path else entry.path.removePrefix("$currentPrefix/")
            if (rest.isBlank()) continue
            val slashIdx = rest.indexOf('/')
            if (slashIdx >= 0) {
                dirSet.add(rest.substring(0, slashIdx))
            } else if (entry.isDirectory) {
                dirSet.add(rest)
            } else {
                directFiles.add(entry)
            }
        }

        val dirItems = dirSet.sortedBy { it.lowercase() }.map { dirName ->
            val fullPath = if (currentPrefix.isEmpty()) dirName else "$currentPrefix/$dirName"
            ZipNodeEntry(
                path = fullPath,
                name = dirName,
                isDirectory = true,
                sizeBytes = 0L,
                compressedSizeBytes = 0L
            )
        }
        dirItems + directFiles.sortedBy { it.name.lowercase() }
    }

    val breadcrumbs = remember(currentPrefix) {
        if (currentPrefix.isBlank()) emptyList() else currentPrefix.split('/')
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            topBar = {
                @OptIn(ExperimentalMaterial3Api::class)
                TopAppBar(
                    title = {
                        Column {
                            Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${allEntries.count { !it.isDirectory }} files inside · Tap any file to preview",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = {
                            if (currentPrefix.isNotBlank()) {
                                currentPrefix = currentPrefix.substringBeforeLast('/', "")
                            } else {
                                onClose()
                            }
                        }) {
                            Icon(
                                if (currentPrefix.isNotBlank()) Icons.Outlined.ArrowBack else Icons.Outlined.Close,
                                contentDescription = if (currentPrefix.isNotBlank()) "Up" else "Close"
                            )
                        }
                    },
                    actions = {
                        Button(
                            onClick = { onExtract(item) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Text("Extract All", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                )
            }
        ) { pad ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(pad)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Archive Root",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (breadcrumbs.isEmpty()) FontWeight.SemiBold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { currentPrefix = "" }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                    breadcrumbs.forEachIndexed { idx, seg ->
                        Icon(
                            Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        val targetPrefix = breadcrumbs.take(idx + 1).joinToString("/")
                        Text(
                            text = seg,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (idx == breadcrumbs.lastIndex) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { currentPrefix = targetPrefix }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                }

                if (loading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (visibleNodes.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "This archive folder is empty",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(visibleNodes, key = { it.path + it.isDirectory }) { node ->
                            val iconItem = DeviceFileItem(
                                path = node.path,
                                name = node.name,
                                isDirectory = node.isDirectory,
                                sizeBytes = node.sizeBytes,
                                modifiedAt = 0L,
                                mimeType = if (node.isDirectory) "inode/directory" else "*/*",
                                isHidden = false
                            )
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        if (node.isDirectory) {
                                            currentPrefix = node.path
                                        } else {
                                            onPreviewEntry(item, node.path)
                                        }
                                    }
                            ) {
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    leadingContent = { PremiumFileIcon(item = iconItem, size = 40.dp) },
                                    headlineContent = {
                                        Text(
                                            node.name,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    supportingContent = {
                                        Text(
                                            if (node.isDirectory) "Folder inside archive"
                                            else "${formatBytes(node.sizeBytes)} · Tap to preview",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    trailingContent = {
                                        Icon(
                                            if (node.isDirectory) Icons.Outlined.ChevronRight else Icons.Outlined.OpenInNew,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ApkInspectorDialog(
    item: DeviceFileItem,
    meta: ApkMetadata,
    onClose: () -> Unit,
    onInstall: (DeviceFileItem) -> Unit
) {
    AlertDialog(
        onDismissRequest = onClose,
        icon = {
            meta.iconBitmap?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = meta.appLabel,
                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)),
                    contentScale = ContentScale.Crop
                )
            }
        },
        title = { Text(meta.appLabel) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Package: ${meta.packageName}", style = MaterialTheme.typography.bodySmall)
                Text("Version: ${meta.versionName} (${meta.versionCode})", style = MaterialTheme.typography.bodySmall)
                Text("Size: ${formatBytes(item.sizeBytes)}", style = MaterialTheme.typography.bodySmall)
                Text(
                    "Permissions (${meta.permissions.size})",
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.labelMedium
                )
                LazyColumn(modifier = Modifier.heightIn(max = 180.dp)) {
                    items(meta.permissions) { perm ->
                        Text(perm, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onInstall(item) }) { Text("Install APK") }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text("Close") }
        }
    )
}

@Composable
private fun PropertiesDialog(item: DeviceFileItem, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Properties") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Name: ${item.name}", style = MaterialTheme.typography.bodySmall)
                Text("Location: ${item.path}", style = MaterialTheme.typography.bodySmall)
                Text("MIME: ${item.mimeType}", style = MaterialTheme.typography.bodySmall)
                Text("Size: ${formatBytes(item.sizeBytes)}", style = MaterialTheme.typography.bodySmall)
                Text("Modified: ${formatTimestamp(item.modifiedAt)}", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) { Text("Done") }
        }
    )
}
