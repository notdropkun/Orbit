package com.pieceofsheit.watchremote.wear

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal data class Vec3(val x: Float, val y: Float, val z: Float) {
    val length: Float get() = sqrt(x * x + y * y + z * z)

    fun normalized(): Vec3? {
        val length = length
        if (!length.isFinite() || length < 0.0001f) return null
        return Vec3(x / length, y / length, z / length)
    }

    operator fun plus(other: Vec3) = Vec3(x + other.x, y + other.y, z + other.z)
    operator fun times(scale: Float) = Vec3(x * scale, y * scale, z * scale)
    fun dot(other: Vec3) = x * other.x + y * other.y + z * other.z
}

internal data class PointerFrame(
    val forward: Vec3,
    val right: Vec3,
    val neutralPitch: Float,
)

internal object PointerGeometry {
    /**
     * Device +Y is the watch's 12 o'clock axis and follows the forearm. Using it
     * as the pointing ray makes the cursor invariant to wrist roll.
     */
    fun pointer(rotation: FloatArray): Vec3? {
        if (rotation.size < 9) return null
        return Vec3(rotation[1], rotation[4], rotation[7]).normalized()
    }

    fun frame(neutral: Vec3): PointerFrame? {
        val p = neutral.normalized() ?: return null
        // Horizontal projection of the forearm ray.
        val forwardLength = hypot(p.x, p.y)
        if (forwardLength < 0.2f) return null // pointing nearly straight up/down
        val forward = Vec3(p.x / forwardLength, p.y / forwardLength, 0f)
        // forward × up = right. For forward = north this is east.
        val right = Vec3(forward.y, -forward.x, 0f)
        return PointerFrame(
            forward = forward,
            right = right,
            neutralPitch = asin(p.z.coerceIn(-1f, 1f)),
        )
    }

    fun yaw(p: Vec3, frame: PointerFrame): Float =
        atan2(p.dot(frame.right), p.dot(frame.forward))

    fun pitch(p: Vec3, frame: PointerFrame): Float =
        asin(p.z.coerceIn(-1f, 1f)) - frame.neutralPitch
}

/**
 * Angular position of the four screen corners, measured from the centre pose.
 *
 * The mapping walks the four angular sectors (TL-TR, TR-BR, BR-BL, BL-TL) and
 * interpolates each sector onto the matching screen quadrant. Because the
 * calibrated corners are the interpolation nodes, every captured corner lands
 * exactly on its screen edge, the centre maps exactly to the screen centre, and
 * an asymmetric or rotated wrist path is followed without a global fit that
 * would leave some corners short.
 */
data class CornerMap(
    val tlYaw: Float,
    val tlPitch: Float,
    val trYaw: Float,
    val trPitch: Float,
    val brYaw: Float,
    val brPitch: Float,
    val blYaw: Float,
    val blPitch: Float,
) {
    companion object {
        private val MIN_EDGE = Math.toRadians(2.5).toFloat()
        private val MAX_ANGLE = Math.toRadians(60.0).toFloat()

        /**
         * Every corner must sit clearly in its own quadrant and the four angular
         * directions must wind around the centre. Without that the sector walk
         * would not cover the screen and a touchpad-like feel is impossible.
         */
        internal fun valid(map: CornerMap): Boolean {
            val values = floatArrayOf(
                map.tlYaw, map.tlPitch,
                map.trYaw, map.trPitch,
                map.brYaw, map.brPitch,
                map.blYaw, map.blPitch,
            )
            if (values.any { !it.isFinite() || abs(it) > MAX_ANGLE }) return false
            if (map.tlYaw > -MIN_EDGE || map.tlPitch < MIN_EDGE) return false
            if (map.trYaw < MIN_EDGE || map.trPitch < MIN_EDGE) return false
            if (map.brYaw < MIN_EDGE || map.brPitch > -MIN_EDGE) return false
            if (map.blYaw > -MIN_EDGE || map.blPitch > -MIN_EDGE) return false

            var sign = 0
            for (index in 0 until 4) {
                val ay = values[index * 2]
                val ap = values[index * 2 + 1]
                val by = values[((index + 1) % 4) * 2]
                val bp = values[((index + 1) % 4) * 2 + 1]
                val cross = ay * bp - ap * by
                if (!cross.isFinite() || abs(cross) < 1e-5f) return false
                val current = if (cross > 0f) 1 else -1
                if (sign == 0) sign = current else if (sign != current) return false
            }
            return true
        }
    }
}

/**
 * Calibrated angular ranges, directions and optional corner map. The neutral
 * pose is always captured at runtime so a change of posture or a restart never
 * needs a full recalibration.
 *
 * The corner map is the model produced by a full setup. The per-side yaw/pitch
 * ranges remain as a fallback for quick recentre and for profiles saved before
 * corner calibration existed.
 *
 * The noise figures are measured during calibration and drive a soft deadband
 * that removes the last pixel of shimmer at rest without a positional jump.
 */
data class PointerCalibration(
    val yawRangeRad: Float = DEFAULT_YAW,
    val pitchRangeRad: Float = DEFAULT_PITCH,
    val yawSign: Float = 1f,
    val pitchSign: Float = 1f,
    val yawPositiveRangeRad: Float = yawRangeRad,
    val yawNegativeRangeRad: Float = yawRangeRad,
    val pitchPositiveRangeRad: Float = pitchRangeRad,
    val pitchNegativeRangeRad: Float = pitchRangeRad,
    val yawNoiseRad: Float = DEFAULT_NOISE,
    val pitchNoiseRad: Float = DEFAULT_NOISE,
    val corners: CornerMap? = null,
) {
    val yawDeadbandRad: Float get() = deadbandFor(yawNoiseRad)
    val pitchDeadbandRad: Float get() = deadbandFor(pitchNoiseRad)
    val hasCornerMap: Boolean get() = corners != null

    companion object {
        private val DEFAULT_YAW = Math.toRadians(16.0).toFloat()
        private val DEFAULT_PITCH = Math.toRadians(9.0).toFloat()
        private const val DEFAULT_NOISE = 0.0008f
        private val MIN_RANGE = Math.toRadians(3.0).toFloat()
        private val MAX_RANGE = Math.toRadians(60.0).toFloat()
        private const val MIN_NOISE = 0.0004f
        private const val MAX_NOISE = 0.02f

        fun sanitized(
            yawRangeRad: Float = DEFAULT_YAW,
            pitchRangeRad: Float = DEFAULT_PITCH,
            yawSign: Float = 1f,
            pitchSign: Float = 1f,
            yawPositiveRangeRad: Float = yawRangeRad,
            yawNegativeRangeRad: Float = yawRangeRad,
            pitchPositiveRangeRad: Float = pitchRangeRad,
            pitchNegativeRangeRad: Float = pitchRangeRad,
            yawNoiseRad: Float = DEFAULT_NOISE,
            pitchNoiseRad: Float = DEFAULT_NOISE,
            corners: CornerMap? = null,
        ): PointerCalibration {
            val yaw = yawRangeRad.coerceIn(MIN_RANGE, MAX_RANGE)
            val pitch = pitchRangeRad.coerceIn(MIN_RANGE, MAX_RANGE)
            return PointerCalibration(
                yawRangeRad = yaw,
                pitchRangeRad = pitch,
                yawSign = if (yawSign < 0f) -1f else 1f,
                pitchSign = if (pitchSign < 0f) -1f else 1f,
                yawPositiveRangeRad = yawPositiveRangeRad.coerceIn(MIN_RANGE, MAX_RANGE),
                yawNegativeRangeRad = yawNegativeRangeRad.coerceIn(MIN_RANGE, MAX_RANGE),
                pitchPositiveRangeRad = pitchPositiveRangeRad.coerceIn(MIN_RANGE, MAX_RANGE),
                pitchNegativeRangeRad = pitchNegativeRangeRad.coerceIn(MIN_RANGE, MAX_RANGE),
                yawNoiseRad = yawNoiseRad.coerceIn(MIN_NOISE, MAX_NOISE),
                pitchNoiseRad = pitchNoiseRad.coerceIn(MIN_NOISE, MAX_NOISE),
                corners = corners?.takeIf { CornerMap.valid(it) },
            )
        }

        /** 2.5 sigma covers almost all standing noise without feeling sticky. */
        internal fun deadbandFor(noise: Float): Float =
            (noise * 2.5f).coerceIn(0.0008f, 0.005f)
    }
}

internal class AbsolutePointer(calibration: PointerCalibration) {
    var rangeScale: Float = 1f
        set(value) {
            field = value.coerceIn(0.4f, 2.5f)
        }

    private var current = calibration
    private var frame: PointerFrame? = null
    private val filterYaw = OneEuroFilter(MIN_CUTOFF_HZ, BETA, D_CUTOFF_HZ)
    private val filterPitch = OneEuroFilter(MIN_CUTOFF_HZ, BETA, D_CUTOFF_HZ)

    private var lastRawYaw = 0f
    private var hasRawYaw = false
    private var held = 32768 to 32768
    private var heldMs = 0L
    private var frozenAtRest = false
    private val sectorUv = FloatArray(2)

    val calibration: PointerCalibration get() = current
    val anchored: Boolean get() = frame != null

    fun setCalibration(value: PointerCalibration) {
        current = value
        resetFilters()
    }

    fun reanchor(p: Vec3): Boolean {
        val next = PointerGeometry.frame(p) ?: return false
        frame = next
        resetFilters()
        held = CENTRE to CENTRE
        heldMs = 0L
        return true
    }

    /** Drop the neutral frame so the next sample re-anchors at the current pose. */
    fun clearAnchor() {
        frame = null
        resetFilters()
        held = CENTRE to CENTRE
    }

    fun resetFilters() {
        filterYaw.reset()
        filterPitch.reset()
        lastRawYaw = 0f
        hasRawYaw = false
        heldMs = 0L
        frozenAtRest = false
    }

    fun update(p: Vec3, dtMs: Long): Pair<Int, Int>? {
        val currentFrame = frame ?: return null
        val dt = dtMs.coerceIn(5L, 100L) / 1000f

        var rawYaw = PointerGeometry.yaw(p, currentFrame)
        if (hasRawYaw) {
            // Unwrap the atan2 seam so a full turn cannot throw the cursor.
            if (rawYaw - lastRawYaw > PI) rawYaw -= (2.0 * PI).toFloat()
            else if (rawYaw - lastRawYaw < -PI) rawYaw += (2.0 * PI).toFloat()
        }
        lastRawYaw = rawYaw
        hasRawYaw = true
        val rawPitch = PointerGeometry.pitch(p, currentFrame)

        // A soft deadband subtracts the noise band instead of zeroing the angle.
        // Zeroing made the cursor jump by the band width when leaving the centre;
        // subtraction is continuous, so slow small-target moves stay predictable.
        val yaw = softDeadband(filterYaw.filter(rawYaw, dt), current.yawDeadbandRad)
        val pitch = softDeadband(filterPitch.filter(rawPitch, dt), current.pitchDeadbandRad)

        val u: Float
        val v: Float
        val corners = current.corners
        if (corners != null && mapCorners(yaw, pitch, corners)) {
            u = sectorUv[0]
            v = sectorUv[1]
        } else {
            u = normalize(
                yaw,
                current.yawSign,
                current.yawPositiveRangeRad,
                current.yawNegativeRangeRad,
                current.yawDeadbandRad,
            )
            v = normalize(
                pitch,
                current.pitchSign,
                current.pitchPositiveRangeRad,
                current.pitchNegativeRangeRad,
                current.pitchDeadbandRad,
            )
        }

        val shapedU = curve(u.coerceIn(-1f, 1f))
        val shapedV = curve(v.coerceIn(-1f, 1f))
        val mapped = (CENTRE + shapedU * CENTRE).roundToInt().coerceIn(0, 65535) to
            (CENTRE - shapedV * CENTRE).roundToInt().coerceIn(0, 65535)

        // Once the hand is truly still, latch the newest pixel and ignore the
        // residual filter tremor. The latch uses a small per-frame step so a
        // slow final approach is not cut short: only after the movement itself
        // has almost stopped does the timer run, and the latch adopts the latest
        // position rather than an older one. A wider radius keeps the cursor
        // from unfreezing on a single noisy sample.
        val dx = abs(mapped.first - held.first)
        val dy = abs(mapped.second - held.second)
        if (frozenAtRest) {
            if (dx <= STILL_RADIUS_UNITS && dy <= STILL_RADIUS_UNITS) return held
            frozenAtRest = false
            heldMs = 0L
        }
        if (dx <= STILL_STEP_UNITS && dy <= STILL_STEP_UNITS) {
            heldMs += dtMs
            if (heldMs >= STILL_HOLD_MS) {
                frozenAtRest = true
                held = mapped
                return held
            }
        } else {
            heldMs = 0L
        }
        held = mapped
        return mapped
    }

    /**
     * Locate the angular sector that contains the pose and interpolate it onto
     * the matching screen quadrant. The four sectors share the centre node, so
     * u and v are exactly zero there, and the captured corners are the outer
     * nodes, so a corner is exactly one edge intersection. Outside the captured
     * range the result is clamped, which saturates smoothly instead of sticking
     * before the edge.
     */
    private fun mapCorners(yaw: Float, pitch: Float, c: CornerMap): Boolean {
        // TL -> TR -> BR -> BL -> TL, clockwise on screen.
        if (sector(yaw, pitch, c.tlYaw, c.tlPitch, c.trYaw, c.trPitch, -1f, 1f, 1f, 1f)) return true
        if (sector(yaw, pitch, c.trYaw, c.trPitch, c.brYaw, c.brPitch, 1f, 1f, 1f, -1f)) return true
        if (sector(yaw, pitch, c.brYaw, c.brPitch, c.blYaw, c.blPitch, 1f, -1f, -1f, -1f)) return true
        return sector(yaw, pitch, c.blYaw, c.blPitch, c.tlYaw, c.tlPitch, -1f, -1f, -1f, 1f)
    }

    private fun sector(
        yaw: Float,
        pitch: Float,
        ay: Float,
        ap: Float,
        by: Float,
        bp: Float,
        au: Float,
        av: Float,
        bu: Float,
        bv: Float,
    ): Boolean {
        val det = ay * bp - ap * by
        if (abs(det) < 1e-8f) return false
        val alpha = (yaw * bp - pitch * by) / det
        val beta = (ay * pitch - ap * yaw) / det
        if (alpha < -1e-4f || beta < -1e-4f) return false
        sectorUv[0] = (alpha * au + beta * bu).coerceIn(-1f, 1f)
        sectorUv[1] = (alpha * av + beta * bv).coerceIn(-1f, 1f)
        return true
    }

    /**
     * Subtracts the measured noise band and keeps the response continuous at the
     * threshold. Values inside the band map to the neutral pose.
     */
    private fun softDeadband(value: Float, band: Float): Float {
        val magnitude = abs(value)
        if (magnitude <= band) return 0f
        val adjusted = magnitude - band
        return if (value < 0f) -adjusted else adjusted
    }

    private fun normalize(
        angle: Float,
        sign: Float,
        positiveRange: Float,
        negativeRange: Float,
        band: Float,
    ): Float {
        val signed = angle * sign
        // Subtract the deadband from the scaled range: the captured edge pose
        // has the band removed from its angle, so keeping the full range would
        // make the cursor stop one band short of every screen edge. The band is
        // an angular quantity, so it must be subtracted after applying the
        // sensitivity scale, not before.
        val range = (if (signed >= 0f) positiveRange else negativeRange) * rangeScale - band
        if (range <= 0.0001f) return 0f
        return (signed / range).coerceIn(-1f, 1f)
    }

    /**
     * Gentle acceleration instead of the old cubic. The cubic was 13x faster at
     * the edge than at the centre (2.6 vs 0.2 slope), which made edge targets
     * twitchy; this quadratic is 3.4x (1.55 vs 0.45) and still gives the centre
     * extra precision for small targets.
     */
    private fun curve(value: Float): Float {
        val magnitude = abs(value)
        val shaped = CURVE_LINEAR_WEIGHT * magnitude +
            (1f - CURVE_LINEAR_WEIGHT) * magnitude * magnitude
        return if (value < 0f) -shaped else shaped
    }

    private companion object {
        const val CURVE_LINEAR_WEIGHT = 0.45f
        const val CENTRE = 32768

        /**
         * About 0.8 px on a 1366 px-wide screen: below this per-frame move the
         * hand is settling, not aiming. The wider latch radius covers the
         * residual tremor once frozen.
         */
        const val STILL_STEP_UNITS = 40
        const val STILL_RADIUS_UNITS = 180
        const val STILL_HOLD_MS = 300L

        /**
         * 1 euro filter tuned for radians and rad/s. A lower beta left a 16
         * degree step at roughly 300 ms to settle; this reaches 90% in about
         * 80 ms while the deadband and still-hold keep rest calm.
         */
        const val MIN_CUTOFF_HZ = 2.2f
        const val BETA = 6.0f
        const val D_CUTOFF_HZ = 1.5f
    }
}
