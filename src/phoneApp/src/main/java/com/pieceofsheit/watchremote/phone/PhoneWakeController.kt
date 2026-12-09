package com.pieceofsheit.watchremote.phone

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import kotlinx.coroutines.delay

object PhoneWakeController {
    private const val TIMEOUT_MS = 5_000L
    private const val KEYGUARD_WAIT_MS = 1_000L
    private const val KEYGUARD_POLL_MS = 50L

    fun wake(context: Context) {
        val power = context.getSystemService(PowerManager::class.java) ?: return
        @Suppress("DEPRECATION")
        val lock = power.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
            "WatchRemote:wake",
        )
        lock.acquire(TIMEOUT_MS)
    }

    /** True when a PIN, pattern, password or biometric is configured. */
    fun hasSecureLock(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isKeyguardSecure == true

    /** True only while the keyguard is actually showing and requires credentials. */
    fun isLockedNow(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == true

    fun isKeyguardShowing(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    /** Waits for the asynchronous keyguard dismissal to finish before the next input step. */
    suspend fun waitForKeyguard(context: Context) {
        var waited = 0L
        while (isKeyguardShowing(context) && waited < KEYGUARD_WAIT_MS) {
            delay(KEYGUARD_POLL_MS)
            waited += KEYGUARD_POLL_MS
        }
    }

    fun dismissKeyguard(context: Context): Boolean {
        if (!isKeyguardShowing(context)) return true
        return runCatching {
            context.startActivity(
                Intent(context, UnlockActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            true
        }.getOrDefault(false)
    }
}
