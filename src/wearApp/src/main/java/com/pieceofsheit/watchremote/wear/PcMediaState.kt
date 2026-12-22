package com.pieceofsheit.watchremote.wear

import com.pieceofsheit.watchremote.shared.NowPlaying
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Latest media status reported by Windows over BLE or encrypted LAN. */
object PcMediaState {
    private val _nowPlaying = MutableStateFlow<NowPlaying?>(null)
    val nowPlaying: StateFlow<NowPlaying?> = _nowPlaying.asStateFlow()

    fun update(raw: String?) {
        if (raw.isNullOrBlank()) {
            _nowPlaying.value = null
            return
        }
        // An empty or missing title means Windows has nothing playing.
        _nowPlaying.value = NowPlaying.fromJson(raw)
    }

    fun clear() {
        _nowPlaying.value = null
    }
}
