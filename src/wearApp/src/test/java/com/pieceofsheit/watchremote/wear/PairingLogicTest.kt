package com.pieceofsheit.watchremote.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingLogicTest {
    private val token = "00112233445566778899aabbccddeeff"

    @Test fun startProducesSixDigitCodeAnd32CharToken() {
        val state = PairingLogic.start(nowMs = 1_000)
        assertEquals(6, state.code.length)
        assertEquals(32, state.tokenHex.length)
        assertEquals(PairPhase.Advertising, state.phase)
    }

    @Test fun pairRequestWithSessionTokenAwaitsApproval() {
        val state = PairingLogic.start(nowMs = 1_000)
        val (next, outcome) = PairingLogic.onPairRequest(
            state, state.tokenHex, "DESKTOP-01", 2_000, storedTokenHex = null,
        )
        assertEquals(PairPhase.AwaitingApproval, next.phase)
        assertEquals("DESKTOP-01", (outcome as PairOutcome.AwaitApproval).name)
    }

    @Test fun approvePairsAndReconnectAuthenticates() {
        val state = PairingLogic.start(nowMs = 1_000)
        val (waiting, _) = PairingLogic.onPairRequest(
            state, state.tokenHex, "DESKTOP-01", 2_000, storedTokenHex = null,
        )
        val approved = PairingLogic.approve(waiting)
        assertEquals(PairPhase.Paired, approved.phase)
        val (_, outcome) = PairingLogic.onPairRequest(
            approved, token, "DESKTOP-01", 3_000, storedTokenHex = token,
        )
        assertEquals(PairOutcome.Authenticated, outcome)
    }

    @Test fun threeWrongTokensRejectAndForget() {
        val started = PairingLogic.start(nowMs = 1_000)
        val waiting = PairingLogic.onPairRequest(
            started, started.tokenHex, "DESKTOP-01", 2_000, storedTokenHex = null,
        ).first
        var state = PairingLogic.approve(waiting)
        repeat(2) {
            val (next, outcome) = PairingLogic.onPairRequest(
                state, "ffffffffffffffffffffffffffffffff", "BAD", 3_000, started.tokenHex,
            )
            assertFalse((outcome as PairOutcome.Rejected).forget)
            state = next
        }
        val (next, outcome) = PairingLogic.onPairRequest(
            state, "ffffffffffffffffffffffffffffffff", "BAD", 4_000, started.tokenHex,
        )
        assertTrue((outcome as PairOutcome.Rejected).forget)
        assertEquals(PairPhase.Idle, next.phase)
    }

    @Test fun expiresAfterSixtySeconds() {
        val state = PairingLogic.start(nowMs = 1_000)
        val (next, outcome) = PairingLogic.onPairRequest(
            state, state.tokenHex, "DESKTOP-01", 61_001, storedTokenHex = null,
        )
        assertEquals(PairOutcome.Expired, outcome)
        assertEquals(PairPhase.Idle, next.phase)
    }

    @Test fun wrongTokenDuringPairingIsRejectedWithoutApproval() {
        val state = PairingLogic.start(nowMs = 1_000)
        val (_, outcome) = PairingLogic.onPairRequest(
            state, "ffffffffffffffffffffffffffffffff", "BAD", 2_000, storedTokenHex = null,
        )
        assertFalse((outcome as PairOutcome.Rejected).forget)
    }

    @Test fun cancelReturnsToIdle() {
        val state = PairingLogic.start(nowMs = 1_000)
        assertEquals(PairPhase.Idle, PairingLogic.cancel(state).phase)
    }
}
