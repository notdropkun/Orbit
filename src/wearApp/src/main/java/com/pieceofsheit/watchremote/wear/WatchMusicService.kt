package com.pieceofsheit.watchremote.wear

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import com.pieceofsheit.watchremote.shared.BeamKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Watch-side music player for audio files stored on the watch.
 *
 * Foreground media-playback service with a framework [MediaSession] so Wear OS
 * media controls and the watch's own notification show what is playing. Play
 * state lives in [WatchMusicController].
 */
class WatchMusicService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var player: MediaPlayer? = null
    private var loadedTrackId: String? = null
    private var prepared = false
    private var pendingPlay = false
    private var positionJob: Job? = null
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        WatchMusicController.init(applicationContext)
        BeamRepository.ensureLoaded(applicationContext)
        createChannel()
        session = MediaSession(this, "OrbitMusic").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = handlePlay()
                override fun onPause() = handlePause()
                override fun onSkipToNext() = handleSkip(forward = true)
                override fun onSkipToPrevious() = handleSkip(forward = false)
                override fun onSeekTo(pos: Long) = handleSeek(pos)
                override fun onStop() = stopAndRelease(clearQueue = false)
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        startForegroundCompat(buildNotification())
        when (intent?.action) {
            ACTION_PLAY -> handlePlay()
            ACTION_TOGGLE -> if (WatchMusicController.playing.value) handlePause() else handlePlay()
            ACTION_PAUSE -> handlePause()
            ACTION_NEXT -> handleSkip(forward = true)
            ACTION_PREV -> handleSkip(forward = false)
            ACTION_SEEK -> handleSeek(intent.getLongExtra(EXTRA_POSITION_MS, 0L))
            ACTION_STOP -> stopAndRelease(clearQueue = true)
            else -> Unit
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        releasePlayer()
        session?.release()
        session = null
        scope.cancel()
        super.onDestroy()
    }

    private fun handlePlay() {
        val track = WatchMusicController.currentTrack() ?: return
        if (loadedTrackId == track.id && player != null) {
            if (prepared) {
                resumePlayer()
            } else {
                pendingPlay = true
            }
            return
        }
        loadTrack(track)
    }

    private fun handlePause() {
        pendingPlay = false
        val mp = player ?: return
        if (prepared) {
            runCatching { if (mp.isPlaying) mp.pause() }
        }
        WatchMusicController.setPlaying(false)
        stopPositionLoop()
        refreshNowPlaying()
    }

    private fun handleSkip(forward: Boolean) {
        val next = nextIndex(forward) ?: run {
            if (!forward) WatchMusicController.seekTo(applicationContext, 0L)
            return
        }
        WatchMusicController.setIndex(next)
        loadTrack(WatchMusicController.currentTrack() ?: return)
    }

    private fun handleSeek(positionMs: Long) {
        val mp = player ?: run {
            WatchMusicController.setPosition(positionMs)
            return
        }
        val duration = WatchMusicController.durationMs.value
        val target = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        if (prepared) {
            runCatching { mp.seekTo(target.toInt()) }
        }
        WatchMusicController.setPosition(target)
        refreshNowPlaying()
    }

    private fun loadTrack(track: WatchTrack) {
        releasePlayer()
        val item = BeamRepository.items.value.firstOrNull { it.id == track.id && it.kind == BeamKind.AUDIO }
        if (item == null) {
            WatchMusicController.setError("This audio file is no longer on the watch")
            WatchMusicController.setPlaying(false)
            refreshNowPlaying()
            return
        }
        val source = BeamRepository.resolveAudioSource(applicationContext, item)
        if (source is BeamOpenSource.Missing) {
            WatchMusicController.setError("This audio file is missing")
            WatchMusicController.setPlaying(false)
            return
        }
        WatchMusicController.setError(null)
        WatchMusicController.setPosition(0L)
        WatchMusicController.setDuration(0L)
        loadedTrackId = track.id
        prepared = false
        pendingPlay = true
        val mp = MediaPlayer()
        player = mp
        mp.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build(),
        )
        mp.setOnPreparedListener { preparedPlayer ->
            if (player !== preparedPlayer) return@setOnPreparedListener
            prepared = true
            WatchMusicController.setDuration(preparedPlayer.duration.toLong().coerceAtLeast(0L))
            if (pendingPlay) {
                pendingPlay = false
                resumePlayer()
            } else {
                refreshNowPlaying()
            }
        }
        mp.setOnCompletionListener { completed ->
            if (player !== completed) return@setOnCompletionListener
            if (WatchMusicController.repeat.value == WatchRepeat.ONE) {
                runCatching {
                    completed.seekTo(0)
                    completed.start()
                }
                WatchMusicController.setPosition(0L)
                WatchMusicController.setPlaying(true)
                refreshNowPlaying()
            } else {
                val next = nextIndex(forward = true)
                if (next == null) {
                    WatchMusicController.setPlaying(false)
                    WatchMusicController.setPosition(WatchMusicController.durationMs.value)
                    refreshNowPlaying()
                } else {
                    WatchMusicController.setIndex(next)
                    loadTrack(WatchMusicController.currentTrack() ?: return@setOnCompletionListener)
                }
            }
        }
        mp.setOnErrorListener { failed, _, _ ->
            if (player === failed) {
                WatchMusicController.setError("Can't play this audio")
                WatchMusicController.setPlaying(false)
                releasePlayer()
                refreshNowPlaying()
            }
            true
        }
        try {
            when (source) {
                is BeamOpenSource.Media -> mp.setDataSource(applicationContext, source.uri)
                is BeamOpenSource.PrivateFile -> mp.setDataSource(source.file.absolutePath)
                BeamOpenSource.Missing -> error("missing")
            }
            mp.prepareAsync()
        } catch (_: Exception) {
            WatchMusicController.setError("Can't play this audio")
            WatchMusicController.setPlaying(false)
            releasePlayer()
            refreshNowPlaying()
        }
    }

    private fun resumePlayer() {
        val mp = player ?: return
        runCatching { mp.start() }
            .onSuccess {
                WatchMusicController.setPlaying(true)
                WatchMusicController.setError(null)
                startPositionLoop()
                refreshNowPlaying()
            }
            .onFailure {
                WatchMusicController.setError("Can't play this audio")
                WatchMusicController.setPlaying(false)
                refreshNowPlaying()
            }
    }

    private fun nextIndex(forward: Boolean): Int? {
        val queue = WatchMusicController.queue.value
        if (queue.isEmpty()) return null
        val current = WatchMusicController.index.value
        if (queue.size == 1) {
            return if (WatchMusicController.repeat.value == WatchRepeat.ALL || !forward) 0 else null
        }
        if (forward && WatchMusicController.shuffle.value) {
            val choices = queue.indices.filter { it != current }
            return choices.randomOrNull()
        }
        val candidate = current + if (forward) 1 else -1
        return when {
            candidate in queue.indices -> candidate
            WatchMusicController.repeat.value == WatchRepeat.ALL -> if (forward) 0 else queue.lastIndex
            else -> null
        }
    }

    private fun startPositionLoop() {
        stopPositionLoop()
        positionJob = scope.launch {
            while (isActive) {
                val mp = player
                if (mp != null && prepared) {
                    val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)
                    WatchMusicController.setPosition(pos.coerceAtLeast(0L))
                }
                delay(500)
            }
        }
    }

    private fun stopPositionLoop() {
        positionJob?.cancel()
        positionJob = null
    }

    private fun stopAndRelease(clearQueue: Boolean) {
        pendingPlay = false
        releasePlayer()
        WatchMusicController.markStopped()
        if (clearQueue) WatchMusicController.clearAll()
        stopForegroundCompat()
        stopSelf()
    }

    private fun releasePlayer() {
        stopPositionLoop()
        val mp = player
        player = null
        loadedTrackId = null
        prepared = false
        if (mp != null) {
            runCatching { mp.setOnPreparedListener(null) }
            runCatching { mp.setOnCompletionListener(null) }
            runCatching { mp.setOnErrorListener(null) }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
    }

    private fun refreshNowPlaying() {
        updateSession()
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        runCatching { manager?.notify(NOTIF_ID, buildNotification()) }
        scope.launch(Dispatchers.IO) { WatchEcosystemPublisher.publish(applicationContext) }
    }

    private fun updateSession() {
        val activeSession = session ?: return
        val track = WatchMusicController.currentTrack()
        val playing = WatchMusicController.playing.value
        val duration = WatchMusicController.durationMs.value
        val position = WatchMusicController.positionMs.value
        val state = PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_SKIP_TO_NEXT or
                    PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                    PlaybackState.ACTION_SEEK_TO or
                    PlaybackState.ACTION_STOP,
            )
            .setState(
                if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                position,
                if (playing) 1f else 0f,
            )
            .build()
        activeSession.setPlaybackState(state)
        activeSession.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, track?.name ?: "Orbit Music")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "Watch")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, duration)
                .build(),
        )
        runCatching { activeSession.isActive = true }
    }

    @Suppress("DEPRECATION")
    private fun buildNotification(): Notification {
        val track = WatchMusicController.currentTrack()
        val playing = WatchMusicController.playing.value
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(track?.name ?: "Orbit Music")
            .setContentText(if (playing) "Playing on watch" else "Paused")
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(playing)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_media_previous),
                    "Previous",
                    servicePending(ACTION_PREV, 1),
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(
                        this,
                        if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    ),
                    if (playing) "Pause" else "Play",
                    servicePending(if (playing) ACTION_PAUSE else ACTION_PLAY, 2),
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_media_next),
                    "Next",
                    servicePending(ACTION_NEXT, 3),
                ).build(),
            )
        runCatching {
            val launch = packageManager.getLaunchIntentForPackage(packageName)
            if (launch != null) {
                builder.setContentIntent(
                    PendingIntent.getActivity(
                        this,
                        0,
                        launch,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            }
        }
        session?.let { active ->
            builder.setStyle(
                Notification.MediaStyle()
                    .setMediaSession(active.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )
        }
        return builder.build()
    }

    private fun servicePending(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, WatchMusicService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun createChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Watch music",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Playback controls for music stored on the watch"
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_PLAY = "com.pieceofsheit.watchremote.wear.action.MUSIC_PLAY"
        const val ACTION_TOGGLE = "com.pieceofsheit.watchremote.wear.action.MUSIC_TOGGLE"
        const val ACTION_PAUSE = "com.pieceofsheit.watchremote.wear.action.MUSIC_PAUSE"
        const val ACTION_NEXT = "com.pieceofsheit.watchremote.wear.action.MUSIC_NEXT"
        const val ACTION_PREV = "com.pieceofsheit.watchremote.wear.action.MUSIC_PREV"
        const val ACTION_SEEK = "com.pieceofsheit.watchremote.wear.action.MUSIC_SEEK"
        const val ACTION_STOP = "com.pieceofsheit.watchremote.wear.action.MUSIC_STOP"
        const val EXTRA_POSITION_MS = "position_ms"

        private const val CHANNEL_ID = "orbit_music"
        private const val NOTIF_ID = 4211
    }
}
