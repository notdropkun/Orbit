package com.pieceofsheit.watchremote.phone

object PlaybackPolicy {
    fun secureLockMessage(secure: Boolean): String? =
        if (secure) "Phone has a secure lock. Unlock it on the phone." else null
}
