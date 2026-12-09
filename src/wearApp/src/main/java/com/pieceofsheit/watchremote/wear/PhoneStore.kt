package com.pieceofsheit.watchremote.wear

import android.content.Context

class PhoneStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("orbit_phone", Context.MODE_PRIVATE)

    val paired: Boolean get() = prefs.getBoolean("paired", false)
    val name: String? get() = prefs.getString("name", null)

    fun save(name: String) {
        prefs.edit()
            .putBoolean("paired", true)
            .putString("name", name)
            .apply()
    }

    fun clear() {
        prefs.edit().remove("paired").remove("name").apply()
    }
}
