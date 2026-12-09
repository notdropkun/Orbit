package com.pieceofsheit.watchremote.phone

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

class RemoteAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event != null) Recorder.onAccessibilityEvent(this, event)
    }

    override fun onInterrupt() = Unit

    companion object {
        @Volatile
        var instance: RemoteAccessibilityService? = null
            private set
    }
}
