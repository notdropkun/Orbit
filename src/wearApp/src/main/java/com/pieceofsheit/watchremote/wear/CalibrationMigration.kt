package com.pieceofsheit.watchremote.wear

import android.content.Context

/** Copies legacy calibration keys from orbit_settings into the split stores once. */
internal object CalibrationMigration {
    fun ensureMigrated(context: Context, target: CalibrationTarget) {
        val app = context.applicationContext
        val targetPrefs = app.getSharedPreferences(
            CalibrationStoreKeys.prefsFor(target),
            Context.MODE_PRIVATE,
        )
        if (targetPrefs.getBoolean(CalibrationStoreKeys.MIGRATION_FLAG, false)) return
        val legacy = app.getSharedPreferences(CalibrationStoreKeys.LEGACY_PREFS, Context.MODE_PRIVATE)
        val editor = targetPrefs.edit()
        legacy.all.forEach { (key, value) ->
            if (!CalibrationStoreKeys.isLegacyKeyFor(target, key)) return@forEach
            if (targetPrefs.contains(key)) return@forEach
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is Float -> editor.putFloat(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is String -> editor.putString(key, value)
                else -> return@forEach
            }
        }
        editor.putBoolean(CalibrationStoreKeys.MIGRATION_FLAG, true).apply()
    }
}
