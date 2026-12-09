package com.pieceofsheit.watchremote.phone

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchBatteryAgeTest {
    @Test fun recentBatteryLooksLive() {
        assertEquals("just now", WatchBatteryAge.label(0))
        assertEquals("just now", WatchBatteryAge.label(29 * 60_000L))
    }

    @Test fun staleBatteryIsLabelled() {
        assertEquals("last seen 2h ago", WatchBatteryAge.label(2 * 60 * 60_000L))
    }
}
