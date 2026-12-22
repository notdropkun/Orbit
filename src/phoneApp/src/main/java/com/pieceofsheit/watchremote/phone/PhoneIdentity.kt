package com.pieceofsheit.watchremote.phone

import android.content.Context
import android.os.Build
import com.pieceofsheit.watchremote.shared.DeviceNames

/** Locally chosen phone display name sent to the watch in status and watch-action requests. */
object PhoneIdentity {
    private const val PREFS = "orbit_identity"
    private const val KEY_NAME = "display_name"

    fun name(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return DeviceNames.display(prefs.getString(KEY_NAME, null), Build.MODEL ?: "Android phone")
    }

    fun rename(context: Context, raw: String?): Boolean {
        val normalized = DeviceNames.normalize(raw) ?: return false
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_NAME, normalized)
            .apply()
        return true
    }
}
