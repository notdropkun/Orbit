package com.pieceofsheit.watchremote.wear

import android.content.Context

class PcStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("orbit_pc", Context.MODE_PRIVATE)

    val paired: Boolean get() = prefs.getBoolean("paired", false)
    val name: String? get() = prefs.getString("name", null)
    val tokenHex: String? get() = prefs.getString("token", null)
    val lastAddress: String? get() = prefs.getString("address", null)

    fun save(name: String, tokenHex: String, address: String?) {
        prefs.edit()
            .putBoolean("paired", true)
            .putString("name", name)
            .putString("token", tokenHex)
            .putString("address", address)
            .apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }
}
