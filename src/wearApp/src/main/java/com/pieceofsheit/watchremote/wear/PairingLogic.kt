package com.pieceofsheit.watchremote.wear

import kotlin.random.Random

enum class PairPhase { Idle, Advertising, AwaitingApproval, Paired }

data class PairingState(
    val phase: PairPhase = PairPhase.Idle,
    val code: String = "",
    val tokenHex: String = "",
    val pendingName: String = "",
    val startedAtMs: Long = 0,
    val wrongTokens: Int = 0,
)

sealed interface PairOutcome {
    data class AwaitApproval(val name: String) : PairOutcome
    data object Authenticated : PairOutcome
    data class Rejected(val forget: Boolean) : PairOutcome
    data object Expired : PairOutcome
    data object Ignored : PairOutcome
}

object PairingLogic {
    const val MAX_WRONG_TOKENS = 3
    const val TIMEOUT_MS = 60_000L

    fun start(nowMs: Long): PairingState =
        PairingState(
            phase = PairPhase.Advertising,
            code = Random.nextInt(1_000_000).toString().padStart(6, '0'),
            tokenHex = ByteArray(16) { Random.nextInt(256).toByte() }.toHex(),
            startedAtMs = nowMs,
        )

    fun onPairRequest(
        state: PairingState,
        tokenHex: String,
        name: String,
        nowMs: Long,
        storedTokenHex: String?,
    ): Pair<PairingState, PairOutcome> {
        if (isExpired(state, nowMs)) {
            return state.copy(phase = PairPhase.Idle) to PairOutcome.Expired
        }
        if (storedTokenHex != null) {
            return if (tokenHex.equals(storedTokenHex, ignoreCase = true)) {
                state.copy(phase = PairPhase.Paired, wrongTokens = 0) to PairOutcome.Authenticated
            } else {
                val wrong = state.wrongTokens + 1
                if (wrong >= MAX_WRONG_TOKENS) {
                    state.copy(phase = PairPhase.Idle, tokenHex = "", pendingName = "") to
                        PairOutcome.Rejected(forget = true)
                } else {
                    state.copy(wrongTokens = wrong) to PairOutcome.Rejected(forget = false)
                }
            }
        }
        if (state.phase == PairPhase.Advertising || state.phase == PairPhase.AwaitingApproval) {
            return if (tokenHex == state.tokenHex) {
                state.copy(phase = PairPhase.AwaitingApproval, pendingName = name) to
                    PairOutcome.AwaitApproval(name)
            } else {
                state to PairOutcome.Rejected(forget = false)
            }
        }
        return state to PairOutcome.Ignored
    }

    fun approve(state: PairingState): PairingState =
        if (state.phase == PairPhase.AwaitingApproval) state.copy(phase = PairPhase.Paired) else state

    fun cancel(state: PairingState): PairingState = state.copy(phase = PairPhase.Idle)

    fun isExpired(state: PairingState, nowMs: Long): Boolean =
        (state.phase == PairPhase.Advertising || state.phase == PairPhase.AwaitingApproval) &&
            nowMs - state.startedAtMs >= TIMEOUT_MS
}
