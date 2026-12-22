package com.pieceofsheit.watchremote.wear

/**
 * Turns rotary deltas into discrete detents. One Galaxy Watch bezel detent is
 * about 120 Compose pixels; the remainder keeps slow turns from being lost.
 */
internal class RotaryClicks(private val detentPixels: Float = 120f) {
    private var remainder = 0f

    fun onScroll(delta: Float): Int {
        if (!delta.isFinite() || delta == 0f) return 0
        remainder += delta
        val steps = (remainder / detentPixels).toInt()
        if (steps != 0) remainder -= steps * detentPixels
        return steps.coerceIn(-4, 4)
    }

    fun reset() {
        remainder = 0f
    }

    /**
     * Bezel direction to click: turning left (negative steps) is a left click,
     * turning right (positive steps) is a right click.
     */
    fun clickRightForSteps(steps: Int): Boolean? = when {
        steps < 0 -> false
        steps > 0 -> true
        else -> null
    }
}
