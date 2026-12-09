package com.pieceofsheit.watchremote.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackPolicyTest {
    @Test fun secureLockStopsPlaybackWithAMessage() {
        assertEquals(
            "Phone has a secure lock. Unlock it on the phone.",
            PlaybackPolicy.secureLockMessage(true),
        )
        assertNull(PlaybackPolicy.secureLockMessage(false))
    }
}
