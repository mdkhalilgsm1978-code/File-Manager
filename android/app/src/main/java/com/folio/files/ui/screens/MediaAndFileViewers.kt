package com.folio.files.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.folio.files.data.archive.ApkMetadata
import com.folio.files.data.repository.DeviceFileItem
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
    onClose: () -> Unit,
    onSaveText: (DeviceFileItem, String) -> Unit,
    onExtractZip: (DeviceFileItem) -> Unit,
    onInstallApk: (DeviceFileItem) -> Unit,
    onShare: (DeviceFileItem) -> Unit
) {
    when (viewer) {
        is ActiveViewer.ImageGallery -> ImageGalleryDialog(viewer.items, viewer.initialIndex, onClose, onShare)
        is ActiveViewer.MediaPlayback -> MediaPlayerDialog(viewer.items, viewer.initialIndex, viewer.isVideo, onClose)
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
    onClose: () -> Unit,
    onShare: (DeviceFileItem) -> Unit
) {
    val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { items.size })
    val current = items.getOrNull(pagerState.currentPage)
    var showDetails by remember { mutableStateOf(false) }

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
                modifier = Modifier.fillMaxSize()
            ) { page ->
                var scale by remember { mutableFloatStateOf(1f) }
                var offsetX by remember { mutableFloatStateOf(0f) }
                var offsetY by remember { mutableFloatStateOf(0f) }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(page) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 4f)
                                scale = nextScale
                                if (nextScale > 1f) {
                                    offsetX += pan.x
                                    offsetY += pan.y
                                } else {
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = File(items[page].path),
                        contentDescription = items[page].name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY
                            )
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.65f))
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
                        maxLines = 1
                    )
                    if (current != null) {
                        val resPart = dimensions?.let { "${it.width}×${it.height} · " } ?: ""
                        val ext = File(current.path).extension.uppercase(Locale.US)
                        val fmtPart = if (ext.isNotEmpty()) "$ext · " else ""
                        Text(
                            text = "${pagerState.currentPage + 1}/${items.size} · $resPart$fmtPart${formatBytes(current.sizeBytes)}",
                            color = Color.White.copy(alpha = 0.85f),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1
                        )
                    }
                }
                if (current != null) {
                    IconButton(onClick = { showDetails = true }) {
                        Icon(Icons.Outlined.Info, contentDescription = "Details", tint = Color.White)
                    }
                    IconButton(onClick = { onShare(current) }) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share", tint = Color.White)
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
}

@Composable
private fun MediaPlayerDialog(
    items: List<DeviceFileItem>,
    initialIndex: Int,
    isVideo: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val player = remember { ExoPlayer.Builder(context).build() }

    LaunchedEffect(items, initialIndex) {
        val mediaItems = items.map { MediaItem.fromUri(Uri.fromFile(File(it.path))) }
        player.setMediaItems(mediaItems, initialIndex, 0L)
        player.prepare()
        player.playWhenReady = true
    }

    DisposableEffect(Unit) {
        onDispose { player.release() }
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
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = Color.White)
                }
                Text(
                    text = if (isVideo) "Video Player" else "Audio Playlist (${items.size} tracks)",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium
                )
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
