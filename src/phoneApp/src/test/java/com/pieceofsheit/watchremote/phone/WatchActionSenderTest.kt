package com.pieceofsheit.watchremote.phone

import com.pieceofsheit.watchremote.shared.WatchActionResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchActionSenderTest {
    @Test fun ackUpdatesLastResponse() {
        WatchActionSender.onAck(
            WatchActionResponse("act-1", "RING", ok = true, message = "Ringing watch").toJson(),
        )
        val response = WatchActionSender.lastResponse.value
        assertEquals("act-1", response?.id)
        assertEquals("RING", response?.action)
        assertTrue(response?.ok == true)
        assertEquals("Ringing watch", response?.message)
    }

    @Test fun approvedAckReplacesPendingResponse() {
        WatchActionSender.onAck(
            WatchActionResponse(
                "act-2",
                "RING",
                ok = false,
                message = "Waiting for watch approval",
                pendingApproval = true,
            ).toJson(),
        )
        assertTrue(WatchActionSender.lastResponse.value?.pendingApproval == true)
        WatchActionSender.onAck(
            WatchActionResponse("act-2", "RING", ok = true, message = "Ringing watch").toJson(),
        )
        val response = WatchActionSender.lastResponse.value
        assertFalse(response?.pendingApproval == true)
        assertTrue(response?.ok == true)
    }

    @Test fun invalidAckIsIgnored() {
        WatchActionSender.onAck(
            WatchActionResponse("act-3", "GET_STATUS", ok = true, message = "Watch status", data = "{}").toJson(),
        )
        val before = WatchActionSender.lastResponse.value
        WatchActionSender.onAck("not json")
        WatchActionSender.onAck("{}")
        assertEquals(before, WatchActionSender.lastResponse.value)
    }
}
