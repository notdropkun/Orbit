package com.pieceofsheit.watchremote.phone

import android.content.Context
import android.os.Build
import android.os.Vibrator
import android.os.VibratorManager

object VibratorHelper {
    fun get(context: Context): Vibrator? {
        val app = context.applicationContext
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            app.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            app.getSystemService(Vibrator::class.java)
        }
    }
}
