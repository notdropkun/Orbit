package com.pieceofsheit.watchremote.phone

import android.app.Activity
import android.app.KeyguardManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager

/** Transparent helper: dismisses a swipe-only keyguard, then leaves the screen. */
class UnlockActivity : Activity() {
    private val finishOnce = Runnable { if (!isFinishing) finish() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
        )
        getSystemService(KeyguardManager::class.java)?.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = finishOnce.run()
                override fun onDismissCancelled() = finishOnce.run()
                override fun onDismissError() = finishOnce.run()
            },
        )
        Handler(Looper.getMainLooper()).postDelayed(finishOnce, 800)
    }
}
