package com.pieceofsheit.watchremote.tv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Automatically starts Orbit's TV service when the Android TV boots or updates.
 */
class TvBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action in SUPPORTED_ACTIONS) {
            TvServer.start(context.applicationContext)
            TvKeepAliveService.start(context.applicationContext)
        }
    }

    private companion object {
        val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON",
        )
    }
}
