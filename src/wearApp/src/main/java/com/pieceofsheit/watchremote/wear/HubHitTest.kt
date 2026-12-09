package com.pieceofsheit.watchremote.wear

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.tan

enum class HubTarget { Windows, Android, Tv, Settings, None }

object HubHitTest {
    private val SLASH_RADIANS = 35.0 * PI / 180.0

    fun target(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        hasTv: Boolean = false,
    ): HubTarget {
        if (width <= 0f || height <= 0f) return HubTarget.None
        val centerX = width / 2f
        val centerY = height / 2f
        val radius = min(width, height) * 0.49f
        val dist = hypot(x - centerX, y - centerY)
        if (dist > radius) return HubTarget.None

        if (!hasTv) {
            val gearX = width / 2f
            val gearY = height * 0.93f
            if (hypot(x - gearX, y - gearY) <= width * 0.09f) return HubTarget.Settings

            val lineY = centerY - (x - centerX) * tan(SLASH_RADIANS).toFloat()
            return if (y < lineY) HubTarget.Windows else HubTarget.Android
        }

        // 3-slice pie mode (left = Computer, right = Android, lower = TV, center = Settings).
        if (dist <= radius * 0.24f) return HubTarget.Settings
        val angleDeg = atan2(y - centerY, x - centerX) * 180.0 / PI
        return when {
            angleDeg in 32.0..148.0 -> HubTarget.Tv
            angleDeg > 148.0 || angleDeg < -90.0 -> HubTarget.Windows
            else -> HubTarget.Android
        }
    }
}
