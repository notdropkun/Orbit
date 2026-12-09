package com.pieceofsheit.watchremote.wear

import android.content.Context

class SensitivityStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("orbit_settings", Context.MODE_PRIVATE)

    var level: Int
        get() = Sensitivity.clamp(prefs.getInt("sensitivity", Sensitivity.NORMAL))
        set(value) {
            prefs.edit().putInt("sensitivity", Sensitivity.clamp(value)).apply()
        }

    var precision: Boolean
        get() = prefs.getBoolean("precision", false)
        set(value) {
            prefs.edit().putBoolean("precision", value).apply()
        }
}
