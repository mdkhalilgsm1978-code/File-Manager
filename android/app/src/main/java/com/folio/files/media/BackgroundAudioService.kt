package com.folio.files.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.folio.files.data.repository.DeviceFileItem
import com.folio.files.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class BackgroundPlaybackState(
    val active: Boolean = false,
    val playlist: List<DeviceFileItem> = emptyList(),
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val isVideoAsAudio: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF
) {
    val currentItem: DeviceFileItem?
        get() = playlist.getOrNull(currentIndex)
}

object BackgroundAudioManager {
    internal const val ACTION_PLAY_NEW = "com.folio.files.media.PLAY_NEW"
    internal const val ACTION_TOGGLE = "com.folio.files.media.TOGGLE"
    internal const val ACTION_NEXT = "com.folio.files.media.NEXT"
    internal const val ACTION_PREV = "com.folio.files.media.PREV"
    internal const val ACTION_STOP = "com.folio.files.media.STOP"
    internal const val ACTION_SEEK = "com.folio.files.media.SEEK"
    internal const val ACTION_SKIP_INDEX = "com.folio.files.media.SKIP_INDEX"
    internal const val ACTION_TOGGLE_SHUFFLE = "com.folio.files.media.TOGGLE_SHUFFLE"
    internal const val ACTION_CYCLE_REPEAT = "com.folio.files.media.CYCLE_REPEAT"
    internal const val EXTRA_POSITION_MS = "extra_position_ms"
    internal const val EXTRA_INDEX = "extra_index"

    private val _state = MutableStateFlow(BackgroundPlaybackState())
    val state: StateFlow<BackgroundPlaybackState> = _state.asStateFlow()

    internal var pendingStartPositionMs: Long = 0L

    internal fun updateState(transform: (BackgroundPlaybackState) -> BackgroundPlaybackState) {
        _state.update(transform)
    }

    fun startPlayback(
        context: Context,
        items: List<DeviceFileItem>,
        startIndex: Int,
        startPositionMs: Long = 0L,
        isVideoAsAudio: Boolean = false
    ) {
        if (items.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, items.lastIndex)
        pendingStartPositionMs = startPositionMs.coerceAtLeast(0L)
        _state.value = BackgroundPlaybackState(
            active = true,
            playlist = items,
            currentIndex = safeIdx,
            isPlaying = true,
            isVideoAsAudio = isVideoAsAudio,
            positionMs = pendingStartPositionMs,
            durationMs = 0L
        )
        val intent = Intent(context.applicationContext, BackgroundAudioService::class.java).apply {
            action = ACTION_PLAY_NEW
        }
        ContextCompat.startForegroundService(context.applicationContext, intent)
    }

    fun togglePlayPause(context: Context) {
        if (!_state.value.active) return
        sendAction(context, ACTION_TOGGLE)
    }

    fun skipNext(context: Context) {
        if (!_state.value.active) return
        sendAction(context, ACTION_NEXT)
    }

    fun skipPrevious(context: Context) {
        if (!_state.value.active) return
        sendAction(context, ACTION_PREV)
    }

    fun skipToIndex(context: Context, index: Int) {
        if (!_state.value.active) return
        val intent = Intent(context.applicationContext, BackgroundAudioService::class.java).apply {
            action = ACTION_SKIP_INDEX
            putExtra(EXTRA_INDEX, index)
        }
        context.applicationContext.startService(intent)
    }

    fun seekTo(context: Context, positionMs: Long) {
        if (!_state.value.active) return
        val intent = Intent(context.applicationContext, BackgroundAudioService::class.java).apply {
            action = ACTION_SEEK
            putExtra(EXTRA_POSITION_MS, positionMs.coerceAtLeast(0L))
        }
        context.applicationContext.startService(intent)
    }

    fun toggleShuffle(context: Context) {
        if (!_state.value.active) return
        sendAction(context, ACTION_TOGGLE_SHUFFLE)
    }

    fun cycleRepeatMode(context: Context) {
        if (!_state.value.active) return
        sendAction(context, ACTION_CYCLE_REPEAT)
    }

    fun stop(context: Context) {
        val wasActive = _state.value.active
        _state.value = BackgroundPlaybackState()
        if (!wasActive) return
        val intent = Intent(context.applicationContext, BackgroundAudioService::class.java).apply {
            action = ACTION_STOP
        }
        runCatching { context.applicationContext.startService(intent) }
    }

    private fun sendAction(context: Context, action: String) {
        val intent = Intent(context.applicationContext, BackgroundAudioService::class.java).apply {
            this.action = action
        }
        context.applicationContext.startService(intent)
    }
}

class BackgroundAudioService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var positionTickerJob: Job? = null
    private lateinit var player: ExoPlayer
    private lateinit var mediaSession: MediaSession

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()

        mediaSession = MediaSession(this, "FolioFilesAudioSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    player.play()
                }
                override fun onPause() {
                    player.pause()
                }
                override fun onSkipToNext() {
                    if (player.hasNextMediaItem()) player.seekToNextMediaItem()
                }
                override fun onSkipToPrevious() {
                    if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem()
                }
                override fun onSeekTo(pos: Long) {
                    player.seekTo(pos)
                }
                override fun onStop() {
                    stopSelfSafely()
                }
            })
            isActive = true
        }

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                syncStateFromPlayer()
                updateMediaSessionState()
                refreshNotification()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                syncStateFromPlayer()
                updateMediaSessionMetadata()
                updateMediaSessionState()
                refreshNotification()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                syncStateFromPlayer()
                updateMediaSessionState()
                refreshNotification()
            }
        })

        positionTickerJob = serviceScope.launch {
            while (isActive) {
                if (BackgroundAudioManager.state.value.active) {
                    BackgroundAudioManager.updateState {
                        it.copy(
                            positionMs = player.currentPosition.coerceAtLeast(0L),
                            durationMs = player.duration.takeIf { d -> d > 0L } ?: it.durationMs
                        )
                    }
                }
                delay(450L)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            BackgroundAudioManager.ACTION_PLAY_NEW -> {
                val snap = BackgroundAudioManager.state.value
                if (snap.playlist.isEmpty()) {
                    stopSelfSafely()
                    return START_NOT_STICKY
                }
                startForeground(NOTIFICATION_ID, buildNotification())
                val mediaItems = snap.playlist.map { MediaItem.fromUri(Uri.fromFile(File(it.path))) }
                player.setMediaItems(mediaItems, snap.currentIndex, BackgroundAudioManager.pendingStartPositionMs)
                player.prepare()
                player.playWhenReady = true
                updateMediaSessionMetadata()
                updateMediaSessionState()
                refreshNotification()
            }

            BackgroundAudioManager.ACTION_TOGGLE -> {
                if (player.isPlaying) player.pause() else {
                    if (player.playbackState == Player.STATE_ENDED) {
                        player.seekTo(0L)
                    }
                    player.play()
                }
            }

            BackgroundAudioManager.ACTION_NEXT -> {
                if (player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.play()
                }
            }

            BackgroundAudioManager.ACTION_PREV -> {
                if (player.currentPosition > 3000L) {
                    player.seekTo(0L)
                } else if (player.hasPreviousMediaItem()) {
                    player.seekToPreviousMediaItem()
                    player.play()
                }
            }

            BackgroundAudioManager.ACTION_SKIP_INDEX -> {
                val idx = intent.getIntExtra(BackgroundAudioManager.EXTRA_INDEX, 0)
                if (idx in 0 until player.mediaItemCount) {
                    player.seekTo(idx, 0L)
                    player.play()
                }
            }

            BackgroundAudioManager.ACTION_SEEK -> {
                val pos = intent.getLongExtra(BackgroundAudioManager.EXTRA_POSITION_MS, 0L)
                player.seekTo(pos)
                syncStateFromPlayer()
                updateMediaSessionState()
            }

            BackgroundAudioManager.ACTION_TOGGLE_SHUFFLE -> {
                player.shuffleModeEnabled = !player.shuffleModeEnabled
                syncStateFromPlayer()
            }

            BackgroundAudioManager.ACTION_CYCLE_REPEAT -> {
                player.repeatMode = when (player.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
                syncStateFromPlayer()
            }

            BackgroundAudioManager.ACTION_STOP -> {
                stopSelfSafely()
            }
        }
        return START_NOT_STICKY
    }

    private fun stopSelfSafely() {
        BackgroundAudioManager.updateState { BackgroundPlaybackState() }
        runCatching { player.stop() }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun syncStateFromPlayer() {
        val current = BackgroundAudioManager.state.value
        if (!current.active) return
        val maxIdx = (current.playlist.size - 1).coerceAtLeast(0)
        BackgroundAudioManager.updateState {
            it.copy(
                currentIndex = player.currentMediaItemIndex.coerceIn(0, maxIdx),
                isPlaying = player.isPlaying,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                durationMs = player.duration.takeIf { d -> d > 0L } ?: it.durationMs,
                shuffleEnabled = player.shuffleModeEnabled,
                repeatMode = player.repeatMode
            )
        }
    }

    private fun updateMediaSessionMetadata() {
        val item = BackgroundAudioManager.state.value.currentItem ?: return
        val sub = if (BackgroundAudioManager.state.value.isVideoAsAudio) "Video Background Audio" else "Folio Files Audio"
        val meta = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, item.name)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, sub)
            .build()
        mediaSession.setMetadata(meta)
    }

    private fun updateMediaSessionState() {
        val pbState = if (player.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP
        mediaSession.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(pbState, player.currentPosition, 1.0f)
                .build()
        )
    }

    private fun refreshNotification() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (BackgroundAudioManager.state.value.active) {
            nm.notify(NOTIFICATION_ID, buildNotification())
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Media Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Background audio and video-as-audio playback controls"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val state = BackgroundAudioManager.state.value
        val title = state.currentItem?.name ?: "Folio Files Audio"
        val subtitle = if (state.isVideoAsAudio) "Playing video as background audio" else {
            val total = state.playlist.size.coerceAtLeast(1)
            "Track ${state.currentIndex + 1} of $total"
        }

        val openAppIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevPending = servicePendingIntent(11, BackgroundAudioManager.ACTION_PREV)
        val togglePending = servicePendingIntent(12, BackgroundAudioManager.ACTION_TOGGLE)
        val nextPending = servicePendingIntent(13, BackgroundAudioManager.ACTION_NEXT)
        val stopPending = servicePendingIntent(14, BackgroundAudioManager.ACTION_STOP)

        val playPauseLabel = if (state.isPlaying) "Pause" else "Play"
        val playPauseIcon = if (state.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(openAppIntent)
            .setOngoing(state.isPlaying)
            .setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(android.R.drawable.ic_media_previous, "Previous", prevPending).build())
            .addAction(Notification.Action.Builder(playPauseIcon, playPauseLabel, togglePending).build())
            .addAction(Notification.Action.Builder(android.R.drawable.ic_media_next, "Next", nextPending).build())
            .addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPending).build())
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()
    }

    private fun servicePendingIntent(requestCode: Int, action: String): PendingIntent {
        val intent = Intent(this, BackgroundAudioService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep playing if user swipes recents while actively playing, or let user control from notification.
        if (!player.isPlaying) {
            stopSelfSafely()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        positionTickerJob?.cancel()
        serviceScope.cancel()
        runCatching { player.release() }
        runCatching { mediaSession.release() }
        BackgroundAudioManager.updateState { BackgroundPlaybackState() }
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "folio_media_playback"
        private const val NOTIFICATION_ID = 4102
    }
}
