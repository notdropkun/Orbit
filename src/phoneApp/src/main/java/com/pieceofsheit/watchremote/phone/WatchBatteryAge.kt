package com.pieceofsheit.watchremote.phone

object WatchBatteryAge {
    private const val MINUTE_MS = 60_000L
    private const val HOUR_MS = 60 * MINUTE_MS
    private const val FRESH_MS = 30 * MINUTE_MS

    fun label(ageMs: Long): String = when {
        ageMs < FRESH_MS -> "just now"
        ageMs < HOUR_MS -> "last seen ${ageMs / MINUTE_MS}m ago"
        else -> "last seen ${ageMs / HOUR_MS}h ago"
    }
}
