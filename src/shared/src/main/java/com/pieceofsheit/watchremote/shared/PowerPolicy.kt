package com.pieceofsheit.watchremote.shared

/** Which Orbit screen is currently visible; drives status polling decisions. */
enum class LinkSurface { Hub, Android, Other }

/** Shared connectivity/battery timing policy for watch links and the command queue. */
object PowerPolicy {
    const val HEARTBEAT_INTERVAL_MS = 4_000L
    const val PEER_TIMEOUT_MS = 16_000L
    const val POLL_CONNECTED_MS = 25_000L
    const val POLL_DISCONNECTED_MS = 60_000L

    private val RECONNECT_MS = longArrayOf(3_000L, 6_000L, 12_000L, 24_000L, 30_000L)

    fun reconnectDelayMs(attempt: Int): Long =
        RECONNECT_MS[attempt.coerceIn(0, RECONNECT_MS.size - 1)]

    fun pollIntervalMs(surface: LinkSurface, connected: Boolean): Long? =
        when (surface) {
            LinkSurface.Hub, LinkSurface.Android ->
                if (connected) POLL_CONNECTED_MS else POLL_DISCONNECTED_MS
            LinkSurface.Other -> null
        }

    /** Null means "no pending work; suspend until a new event arrives". */
    fun nextWakeDelayMs(pendingCount: Int, nextDueAtMs: Long?, nowMs: Long): Long? {
        if (pendingCount <= 0) return null
        if (nextDueAtMs == null) return 0L
        return (nextDueAtMs - nowMs).coerceAtLeast(0L)
    }
}
