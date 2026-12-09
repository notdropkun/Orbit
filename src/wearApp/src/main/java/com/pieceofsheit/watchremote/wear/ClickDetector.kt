package com.pieceofsheit.watchremote.wear

import kotlin.math.abs

enum class ClickKind { LEFT, RIGHT }

/**
 * Detects a deliberate wrist twist around the screen normal (Z). The cursor
 * mapper never uses Z, so clicking does not move the pointer.
 *
 * A fast twist one way is a left click; the other way is a right click. The
 * detector needs both speed and total angle, then waits for the wrist to slow
 * down before it can fire again. That rejects slow pointing motion and avoids
 * repeat clicks while the wrist is still turning.
 */
class ClickDetector(
    private val speedThreshold: Float = 2.2f,
    private val minAngle: Float = 0.12f,
    private val cooldownMs: Long = 400L,
    private val rearmSpeed: Float = 0.5f,
    private val rearmDwellMs: Long = 120L,
) {
    private var travel = 0f
    private var armed = true
    private var lastClickMs = -1L
    private var rearmSinceMs = -1L

    fun onAngularVelocity(omegaZ: Float, dtMs: Long, nowMs: Long): ClickKind? {
        if (lastClickMs >= 0 && nowMs - lastClickMs < cooldownMs) {
            travel = 0f
            return null
        }

        val speed = abs(omegaZ)
        if (speed < rearmSpeed) {
            // Require a short neutral dwell. Otherwise the return stroke of a
            // twist can immediately fire the opposite click.
            if (rearmSinceMs < 0) rearmSinceMs = nowMs
            if (nowMs - rearmSinceMs >= rearmDwellMs) armed = true
            travel = 0f
            return null
        }
        rearmSinceMs = -1L
        if (!armed || speed < speedThreshold) return null

        travel += omegaZ * (dtMs.coerceIn(1L, 100L) / 1000f)
        if (abs(travel) < minAngle) return null

        armed = false
        lastClickMs = nowMs
        val kind = if (travel > 0f) ClickKind.LEFT else ClickKind.RIGHT
        travel = 0f
        return kind
    }

    fun reset() {
        travel = 0f
        armed = true
        lastClickMs = -1L
        rearmSinceMs = -1L
    }
}
