package com.pieceofsheit.watchremote.wear

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkStateTest {
    @Test fun onlyConnectedCanControl() {
        assertTrue(LinkState.Connected.canControl)
        assertFalse(LinkState.Connecting.canControl)
        assertFalse(LinkState.Disconnected.canControl)
        assertFalse(LinkState.NotPaired.canControl)
    }
}
