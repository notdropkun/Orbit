package com.pieceofsheit.watchremote.tv

import android.content.Context
import android.os.Build
import java.security.SecureRandom
import com.pieceofsheit.watchremote.shared.DeviceNames
import com.pieceofsheit.watchremote.shared.TvProtocol

data class TvPairingRecord(
    val watchId: String,
    val watchName: String,
    val sharedKeyHex: String,
)

class TvStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun tvId(): String {
        val existing = prefs.getString(KEY_TV_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val bytes = ByteArray(4).also { SecureRandom().nextBytes(it) }
        val generated = TvProtocol.bytesToHex(bytes)
        prefs.edit().putString(KEY_TV_ID, generated).apply()
        return generated
    }

    fun tvName(): String =
        DeviceNames.display(prefs.getString(KEY_TV_NAME, null), Build.MODEL ?: "Android TV")

    fun setTvName(raw: String?): Boolean {
        val normalized = DeviceNames.normalize(raw) ?: return false
        prefs.edit().putString(KEY_TV_NAME, normalized).apply()
        return true
    }

    fun updateWatchName(raw: String?): Boolean {
        val normalized = DeviceNames.normalize(raw) ?: return false
        val current = prefs.getString(KEY_WATCH_NAME, null)
        if (DeviceNames.normalize(current) == normalized) return false
        prefs.edit().putString(KEY_WATCH_NAME, normalized).apply()
        return true
    }

    fun loadPairing(): TvPairingRecord? {
        val watchId = prefs.getString(KEY_WATCH_ID, null) ?: return null
        val watchName = DeviceNames.display(prefs.getString(KEY_WATCH_NAME, null), "Galaxy Watch")
        val keyHex = prefs.getString(KEY_SHARED_KEY, null) ?: return null
        if (TvProtocol.hexToBytesOrNull(keyHex)?.size != 32) return null
        return TvPairingRecord(watchId = watchId, watchName = watchName, sharedKeyHex = keyHex)
    }

    fun savePairing(watchId: String, watchName: String, sharedKeyHex: String) {
        prefs.edit()
            .putString(KEY_WATCH_ID, watchId)
            .putString(KEY_WATCH_NAME, watchName)
            .putString(KEY_SHARED_KEY, sharedKeyHex)
            .apply()
    }

    fun clearPairing() {
        prefs.edit()
            .remove(KEY_WATCH_ID)
            .remove(KEY_WATCH_NAME)
            .remove(KEY_SHARED_KEY)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "orbit_tv_store"
        const val KEY_TV_ID = "tv_id"
        const val KEY_TV_NAME = "tv_name"
        const val KEY_WATCH_ID = "paired_watch_id"
        const val KEY_WATCH_NAME = "paired_watch_name"
        const val KEY_SHARED_KEY = "shared_key_hex"
    }
}
