package com.folio.files.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.folio.files.data.archive.ApkMetadata
import com.folio.files.data.repository.DeviceFileItem
import com.folio.files.media.BackgroundAudioManager
import com.folio.files.ui.ActiveViewer
import com.folio.files.ui.formatBytes
import com.folio.files.ui.formatTimestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.zip.ZipInputStream

@Composable
fun ViewerHost(
    viewer: ActiveViewer,
    favoritePaths: Set<String>,
    onClose: () -> Unit,
    onSaveText: (DeviceFileItem, String) -> Unit,
    onExtractZip: (DeviceFileItem) -> Unit,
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
        is ActiveViewer.ZipArchive -> ZipViewerDialog(viewer.item, onClose, onExtractZip)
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

        Dialog(
            onDismissRequest = onClose,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onClose) {
                            Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Minimize")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (bgState.isVideoAsAudio) "Video Background Audio" else "Audio Player",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Closes without stopping playback",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (bgState.isVideoAsAudio) {
                            FilledTonalButton(
                                onClick = onSwitchBackgroundAudioToVideo,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Outlined.OndemandVideo, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Video", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        IconButton(onClick = {
                            BackgroundAudioManager.stop(context)
                            onClose()
                        }) {
                            Icon(Icons.Outlined.StopCircle, contentDescription = "Stop")
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(72.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (bgState.isVideoAsAudio) Icons.Outlined.Headset else Icons.Outlined.MusicNote,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                            }
                            Text(
                                text = currentTrack?.name ?: "No track",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Track ${bgState.currentIndex + 1} of ${bgState.playlist.size.coerceAtLeast(1)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            val duration = bgState.durationMs.coerceAtLeast(1L)
                            val pos = bgState.positionMs.coerceIn(0L, duration)
                            Slider(
                                value = pos.toFloat() / duration.toFloat(),
                                onValueChange = { fraction ->
                                    BackgroundAudioManager.seekTo(context, (fraction * duration).toLong())
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(formatMediaDuration(pos), style = MaterialTheme.typography.labelSmall)
                                Text(formatMediaDuration(bgState.durationMs), style = MaterialTheme.typography.labelSmall)
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { BackgroundAudioManager.skipPrevious(context) }) {
                                    Icon(Icons.Outlined.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(32.dp))
                                }
                                FilledIconButton(
                                    onClick = { BackgroundAudioManager.togglePlayPause(context) },
                                    modifier = Modifier.size(56.dp)
                                ) {
                                    Icon(
                                        imageVector = if (bgState.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                        contentDescription = if (bgState.isPlaying) "Pause" else "Play",
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                                IconButton(onClick = { BackgroundAudioManager.skipNext(context) }) {
                                    Icon(Icons.Outlined.SkipNext, contentDescription = "Next", modifier = Modifier.size(32.dp))
                                }
                            }
                        }
                    }

                    Text(
                        text = "Queue (${bgState.playlist.size})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(bgState.playlist) { idx, track ->
                            val isCurrent = idx == bgState.currentIndex
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                else MaterialTheme.colorScheme.surfaceContainerLowest,
                                border = BorderStroke(
                                    1.dp,
                                    if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { BackgroundAudioManager.skipToIndex(context, idx) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        if (isCurrent) Icons.Outlined.GraphicEq else Icons.Outlined.MusicNote,
                                        contentDescription = null,
                                        tint = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = track.name,
                                        style = MaterialTheme.typography.bodySmall,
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
        }
        return
    }

    val player = remember { ExoPlayer.Builder(context).build() }
    var activeVideoName by remember(items, initialIndex) {
        mutableStateOf(items.getOrNull(initialIndex)?.name ?: "Video Player")
    }

    LaunchedEffect(items, initialIndex, initialPositionMs) {
        val mediaItems = items.map { MediaItem.fromUri(Uri.fromFile(File(it.path))) }
        player.setMediaItems(mediaItems, initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)), initialPositionMs)
        player.prepare()
        player.playWhenReady = true
    }

    DisposableEffect(Unit) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                activeVideoName = items.getOrNull(player.currentMediaItemIndex)?.name ?: "Video Player"
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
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
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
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

            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        this.player = player
                        useController = true
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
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
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(item.path) {
        loading = true
        pages = withContext(Dispatchers.IO) {
            val bitmaps = mutableListOf<Bitmap>()
            val pfd = ParcelFileDescriptor.open(File(item.path), ParcelFileDescriptor.MODE_READ_ONLY)
            PdfRenderer(pfd).use { renderer ->
                val count = renderer.pageCount.coerceAtMost(30)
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
                    title = { Text(item.name, maxLines = 1) },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close")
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
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(pad),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(pages) { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.fillMaxWidth(),
                            contentScale = ContentScale.FillWidth
                        )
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
    onExtract: (DeviceFileItem) -> Unit
) {
    var entries by remember { mutableStateOf<List<Pair<String, Long>>>(emptyList()) }

    LaunchedEffect(item.path) {
        entries = withContext(Dispatchers.IO) {
            val list = mutableListOf<Pair<String, Long>>()
            ZipInputStream(File(item.path).inputStream().buffered()).use { zis ->
                var e = zis.nextEntry
                while (e != null) {
                    if (!e.isDirectory) list += e.name to e.size.coerceAtLeast(0L)
                    zis.closeEntry()
                    e = zis.nextEntry
                }
            }
            list
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(item.name) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                items(entries) { (name, size) ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Text(formatBytes(size), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onExtract(item) }) { Text("Extract All") }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text("Close") }
        }
    )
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
