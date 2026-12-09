package com.pieceofsheit.watchremote.wear

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.truncate

/**
 * Converts angular velocity in the wrist/world frame to relative cursor deltas.
 *
 * A radial soft dead zone removes standing sensor tremor without a step jump,
 * a 1 euro filter smooths jitter with near-zero phase lag, and a smooth
 * power-law speed boost lets tiny wrist adjustments land on small UI targets
 * while a small, comfortable flick crosses the entire screen.
 *
 * [precision] halves the gain and tightens the filter for fine target picking.
 */
class MouseMapper(sensitivity: Int = Sensitivity.NORMAL) {
    var sensitivity: Int = Sensitivity.clamp(sensitivity)
    var horizontalScale: Float = 1f
        set(value) { field = value.coerceIn(0.4f, 2.5f) }
    var verticalScale: Float = 1f
        set(value) { field = value.coerceIn(0.4f, 2.5f) }
    var deadZoneRadPerSec: Float = DEFAULT_DEAD_ZONE
        set(value) { field = value.coerceIn(0.015f, 0.25f) }

    var precision: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            filterH.configure(if (value) PRECISION_MIN_CUTOFF else MIN_CUTOFF, if (value) PRECISION_BETA else BETA)
            filterV.configure(if (value) PRECISION_MIN_CUTOFF else MIN_CUTOFF, if (value) PRECISION_BETA else BETA)
        }

    private val filterH = OneEuroFilter(MIN_CUTOFF, BETA, D_CUTOFF)
    private val filterV = OneEuroFilter(MIN_CUTOFF, BETA, D_CUTOFF)
    private var remainderX = 0f
    private var remainderY = 0f

    fun onAngularVelocity(horizontal: Float, vertical: Float, dtMs: Long): Pair<Int, Int> {
        val dt = dtMs.coerceIn(1L, 100L) / 1000f
        val h = filterH.filter(clampRate(horizontal), dt)
        val v = filterV.filter(clampRate(vertical), dt)

        val magnitude = hypot(h, v)
        val deadZone = deadZoneRadPerSec
        if (magnitude < deadZone) {
            // Do not carry stale sub-pixel movement across a pause.
            remainderX *= REMAINDER_DECAY
            remainderY *= REMAINDER_DECAY
            return 0 to 0
        }

        // Radial dead zone: subtract the threshold along the movement direction
        // instead of clipping each axis independently.
        val scale = (magnitude - deadZone) / magnitude
        val vx = h * scale
        val vy = v * scale
        val speed = hypot(vx, vy)
        val fine = if (precision) PRECISION_GAIN else 1f
        val accel = 1f + SPEED_BOOST * speed.pow(ACCEL_EXPONENT)
        val gain = BASE_GAIN * Sensitivity.scale(sensitivity) * fine * accel

        val rawDx = -vx * horizontalScale * gain * dt + remainderX
        val rawDy = -vy * verticalScale * gain * dt + remainderY
        val dx = rawDx.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        val dy = rawDy.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        remainderX = (rawDx - truncate(rawDx)).coerceIn(-1f, 1f)
        remainderY = (rawDy - truncate(rawDy)).coerceIn(-1f, 1f)
        return dx to dy
    }

    fun reset() {
        filterH.reset()
        filterV.reset()
        remainderX = 0f
        remainderY = 0f
    }

    private fun clampRate(value: Float): Float =
        if (abs(value) > MAX_RATE) value.coerceIn(-MAX_RATE, MAX_RATE) else value

    private companion object {
        const val DEFAULT_DEAD_ZONE = 0.032f
        const val BASE_GAIN = 440f
        const val SPEED_BOOST = 1.45f
        const val ACCEL_EXPONENT = 1.1f
        const val REMAINDER_DECAY = 0.5f
        const val MAX_RATE = 7f
        const val MIN_CUTOFF = 1.6f
        const val BETA = 0.08f
        const val D_CUTOFF = 1.2f
        const val PRECISION_MIN_CUTOFF = 1.0f
        const val PRECISION_BETA = 0.02f
        const val PRECISION_GAIN = 0.45f
    }
}

/**
 * Adaptive low-pass filter (Casiez et al., 1 euro filter). The cutoff rises with
 * speed, so slow movement is smoothed heavily and fast movement is not lagged.
 */
internal class OneEuroFilter(
    private var minCutoff: Float = 1.6f,
    private var beta: Float = 0.08f,
    private val dCutoff: Float = 1.2f,
) {
    private var xPrev = 0f
    private var dxPrev = 0f
    private var initialized = false

    fun configure(cutoff: Float, speedCoefficient: Float) {
        if (minCutoff == cutoff && beta == speedCoefficient) return
        minCutoff = cutoff
        beta = speedCoefficient
    }

    fun filter(value: Float, dt: Float): Float {
        if (!initialized) {
            initialized = true
            xPrev = value
            return value
        }
        val dx = (value - xPrev) / dt
        val edx = lowPass(dx, alpha(dCutoff, dt), dxPrev)
        dxPrev = edx
        val cutoff = minCutoff + beta * abs(edx)
        val y = lowPass(value, alpha(cutoff, dt), xPrev)
        xPrev = y
        return y
    }

    fun reset() {
        initialized = false
        xPrev = 0f
        dxPrev = 0f
    }

    private fun alpha(cutoff: Float, dt: Float): Float {
        val tau = 1f / (2f * PI.toFloat() * cutoff)
        return dt / (dt + tau)
    }

    private fun lowPass(value: Float, alpha: Float, previous: Float): Float =
        alpha * value + (1f - alpha) * previous
}
