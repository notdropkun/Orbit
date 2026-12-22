package com.pieceofsheit.watchremote.wear

import android.content.Context
import com.pieceofsheit.watchremote.shared.DeviceNames

class PcStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("orbit_pc", Context.MODE_PRIVATE)

    val paired: Boolean get() = prefs.getBoolean("paired", false)
    val name: String? get() = DeviceNames.normalize(prefs.getString("name", null))
    val tokenHex: String? get() = prefs.getString("token", null)
    val lastAddress: String? get() = prefs.getString("address", null)

    fun save(name: String, tokenHex: String, address: String?) {
        prefs.edit()
            .putBoolean("paired", true)
            .putString("name", DeviceNames.display(name, "PC"))
            .putString("token", tokenHex)
            .putString("address", address)
            .apply()
    }

    fun updateName(name: String?) {
        val normalized = DeviceNames.normalize(name) ?: return
        if (normalized == this.name) return
        prefs.edit().putString("name", normalized).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }
}
