package com.pieceofsheit.watchremote.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PowerPolicyTest {
    @Test
    fun reconnectBackoffGrowsAndClamps() {
        val expected = listOf(3_000L, 6_000L, 12_000L, 24_000L, 30_000L, 30_000L)
        for (attempt in expected.indices) {
            assertEquals(expected[attempt], PowerPolicy.reconnectDelayMs(attempt))
        }
        assertEquals(3_000L, PowerPolicy.reconnectDelayMs(-2))
        assertEquals(30_000L, PowerPolicy.reconnectDelayMs(99))
    }

    @Test
    fun statusPollingOnlyOnHubAndAndroid() {
        assertEquals(25_000L, PowerPolicy.pollIntervalMs(LinkSurface.Hub, connected = true))
        assertEquals(60_000L, PowerPolicy.pollIntervalMs(LinkSurface.Hub, connected = false))
        assertEquals(25_000L, PowerPolicy.pollIntervalMs(LinkSurface.Android, connected = true))
        assertEquals(60_000L, PowerPolicy.pollIntervalMs(LinkSurface.Android, connected = false))
        assertNull(PowerPolicy.pollIntervalMs(LinkSurface.Other, connected = true))
        assertNull(PowerPolicy.pollIntervalMs(LinkSurface.Other, connected = false))
    }

    @Test
    fun queueWakesOnlyWhenWorkIsPending() {
        assertNull(PowerPolicy.nextWakeDelayMs(0, null, 1_000L))
        assertNull(PowerPolicy.nextWakeDelayMs(0, 5_000L, 1_000L))
        assertEquals(0L, PowerPolicy.nextWakeDelayMs(1, null, 1_000L))
        assertEquals(0L, PowerPolicy.nextWakeDelayMs(1, 900L, 1_000L))
        assertEquals(4_000L, PowerPolicy.nextWakeDelayMs(2, 5_000L, 1_000L))
    }

    @Test
    fun heartbeatLeavesTimeoutMargin() {
        assertEquals(4_000L, PowerPolicy.HEARTBEAT_INTERVAL_MS)
        assertEquals(16_000L, PowerPolicy.PEER_TIMEOUT_MS)
        assertEquals(true, PowerPolicy.HEARTBEAT_INTERVAL_MS * 2 < PowerPolicy.PEER_TIMEOUT_MS)
    }
}
