package com.pieceofsheit.watchremote.phone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Restarts the lightweight foreground service after the phone boots, so the
 * watch can reach the app immediately.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (AutoStart.isEnabled(context)) {
            RemoteForegroundService.start(context)
        }
    }
}
