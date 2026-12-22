package com.pieceofsheit.watchremote.wear

import android.content.Context
import android.content.Intent
import com.pieceofsheit.watchremote.shared.NowPlaying
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One playable item in the watch music queue (an audio file stored on the watch). */
data class WatchTrack(val id: String, val name: String)

enum class WatchRepeat { OFF, ALL, ONE }

/**
 * Shared state of the watch music player. Playback itself runs in
 * [WatchMusicService] as a foreground media session; this facade keeps the UI
 * and the safe watch-action handler in sync with it.
 */
object WatchMusicController {
    private val _queue = MutableStateFlow<List<WatchTrack>>(emptyList())
    val queue: StateFlow<List<WatchTrack>> = _queue.asStateFlow()

    private val _index = MutableStateFlow(-1)
    val index: StateFlow<Int> = _index.asStateFlow()

    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _shuffle = MutableStateFlow(false)
    val shuffle: StateFlow<Boolean> = _shuffle.asStateFlow()

    private val _repeat = MutableStateFlow(WatchRepeat.OFF)
    val repeat: StateFlow<WatchRepeat> = _repeat.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    /** Kept for compatibility with the watch-action handler wiring. */
    @Volatile
    var nowPlayingProvider: (() -> NowPlaying?)? = { currentNowPlaying() }

    @Volatile
    var mediaHandler: (suspend (String) -> Boolean)? = { command -> handleMedia(command) }

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun currentTrack(): WatchTrack? = _queue.value.getOrNull(_index.value)

    fun currentNowPlaying(): NowPlaying? {
        val track = currentTrack() ?: return null
        return NowPlaying(
            title = track.name,
            artist = "Watch",
            playing = _playing.value,
            source = "watch",
        )
    }

    /** Starts playing [tracks] at [startIndex] on the watch foreground service. */
    fun play(context: Context, tracks: List<WatchTrack>, startIndex: Int) {
        if (startIndex !in tracks.indices) return
        init(context)
        _queue.value = tracks
        _index.value = startIndex
        _error.value = null
        send(context, WatchMusicService.ACTION_PLAY)
    }

    fun toggle(context: Context) {
        init(context)
        if (currentTrack() == null) return
        send(context, WatchMusicService.ACTION_TOGGLE)
    }

    fun pause(context: Context) {
        init(context)
        if (currentTrack() == null) return
        send(context, WatchMusicService.ACTION_PAUSE)
    }

    fun play(context: Context) {
        init(context)
        if (currentTrack() == null) return
        send(context, WatchMusicService.ACTION_PLAY)
    }

    fun next(context: Context) {
        init(context)
        if (currentTrack() == null) return
        send(context, WatchMusicService.ACTION_NEXT)
    }

    fun previous(context: Context) {
        init(context)
        if (currentTrack() == null) return
        send(context, WatchMusicService.ACTION_PREV)
    }

    fun seekBy(context: Context, deltaMs: Long) {
        init(context)
        if (currentTrack() == null) return
        val target = (_positionMs.value + deltaMs).coerceAtLeast(0L)
        seekTo(context, target)
    }

    fun seekTo(context: Context, positionMs: Long) {
        init(context)
        if (currentTrack() == null) return
        val duration = _durationMs.value
        val clamped = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        _positionMs.value = clamped
        send(context, WatchMusicService.ACTION_SEEK, clamped)
    }

    fun toggleShuffle(context: Context) {
        init(context)
        _shuffle.value = !_shuffle.value
    }

    fun cycleRepeat(context: Context) {
        init(context)
        _repeat.value = when (_repeat.value) {
            WatchRepeat.OFF -> WatchRepeat.ALL
            WatchRepeat.ALL -> WatchRepeat.ONE
            WatchRepeat.ONE -> WatchRepeat.OFF
        }
    }

    fun stop(context: Context) {
        init(context)
        send(context, WatchMusicService.ACTION_STOP)
    }

    /**
     * Handles a safe media command from an approved controller on the watch
     * player. Returns false when the watch has nothing queued so the caller
     * can forward it to the phone.
     */
    suspend fun handleMedia(command: String): Boolean {
        val context = appContext ?: return false
        if (currentTrack() == null) return false
        when (command.trim().lowercase()) {
            "play_pause" -> toggle(context)
            "play" -> play(context)
            "pause" -> pause(context)
            "next" -> next(context)
            "prev" -> previous(context)
            else -> return false
        }
        return true
    }

    internal fun setPlaying(value: Boolean) {
        _playing.value = value
    }

    internal fun setPosition(ms: Long) {
        _positionMs.value = ms.coerceAtLeast(0L)
    }

    internal fun setDuration(ms: Long) {
        _durationMs.value = ms.coerceAtLeast(0L)
    }

    internal fun setIndex(value: Int) {
        _index.value = value
        _positionMs.value = 0L
        _durationMs.value = 0L
    }

    internal fun setError(message: String?) {
        _error.value = message
    }

    internal fun markStopped() {
        _playing.value = false
        _positionMs.value = 0L
    }

    internal fun clearAll() {
        _playing.value = false
        _index.value = -1
        _queue.value = emptyList()
        _positionMs.value = 0L
        _durationMs.value = 0L
        _error.value = null
    }

    private fun send(context: Context, action: String, positionMs: Long? = null) {
        val intent = Intent(context.applicationContext, WatchMusicService::class.java).setAction(action)
        if (positionMs != null) intent.putExtra(WatchMusicService.EXTRA_POSITION_MS, positionMs)
        runCatching { context.applicationContext.startForegroundService(intent) }
            .onFailure { _error.value = "Could not start the music player" }
    }
}
