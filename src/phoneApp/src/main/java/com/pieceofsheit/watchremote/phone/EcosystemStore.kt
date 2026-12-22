package com.pieceofsheit.watchremote.phone

import android.content.Context
import com.pieceofsheit.watchremote.shared.EcosystemSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Last ecosystem snapshot shared by the watch (PC/TV links, watch storage, watch playback). */
object EcosystemStore {
    private const val PREFS = "orbit_ecosystem"
    private const val KEY_SNAPSHOT = "snapshot"

    private val _snapshot = MutableStateFlow<EcosystemSnapshot?>(null)
    val snapshot: StateFlow<EcosystemSnapshot?> = _snapshot.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _snapshot.value = EcosystemSnapshot.fromJson(prefs.getString(KEY_SNAPSHOT, null))
        loaded = true
    }

    fun update(context: Context, raw: String) {
        val parsed = EcosystemSnapshot.fromJson(raw) ?: return
        _snapshot.value = parsed
        loaded = true
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SNAPSHOT, raw)
            .apply()
    }
}
