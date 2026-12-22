package com.pieceofsheit.watchremote.wear

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

enum class HubTarget { Windows, Android, Tv, Settings, None }

/**
 * Hub geometry.
 *
 * Without a TV: one diagonal slash (bottom-left to top-right) splits the circle
 * into PC (upper-left) and Phone (lower-right); the small centre circle opens
 * Settings.
 *
 * With a TV discovered or paired: an X splits the circle into four wedges:
 * PC top, Android right, TV bottom, Settings left.
 */
object HubHitTest {
    const val OUTER_RADIUS_FRACTION = 0.49f
    const val CENTER_RADIUS_FRACTION = 0.085f

    fun centerRadius(width: Float, height: Float): Float =
        if (width <= 0f || height <= 0f) 0f else min(width, height) * CENTER_RADIUS_FRACTION

    fun target(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        hasTv: Boolean = false,
    ): HubTarget {
        if (width <= 0f || height <= 0f) return HubTarget.None
        if (x < 0f || y < 0f || x > width || y > height) return HubTarget.None
        val dx = x - width / 2f
        val dy = y - height / 2f
        val dist = hypot(dx, dy)
        val radius = min(width, height) * OUTER_RADIUS_FRACTION
        if (dist > radius) return HubTarget.None

        if (!hasTv) {
            if (dist <= centerRadius(width, height)) return HubTarget.Settings
            return if (dx + dy < 0f) HubTarget.Windows else HubTarget.Android
        }

        val angle = atan2(dy, dx) * 180.0 / PI
        return when {
            angle >= -135.0 && angle < -45.0 -> HubTarget.Windows
            angle >= -45.0 && angle < 45.0 -> HubTarget.Android
            angle >= 45.0 && angle < 135.0 -> HubTarget.Tv
            else -> HubTarget.Settings
        }
    }
}
