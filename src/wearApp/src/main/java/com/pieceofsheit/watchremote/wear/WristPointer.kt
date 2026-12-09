package com.pieceofsheit.watchremote.wear

import android.content.Context
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sqrt

enum class WristCalibStep(val short: String, val prompt: String) {
    CENTRE("Centre", "Hold comfortably aiming at the screen centre"),
    RIGHT("Right", "Sweep comfortably right and hold"),
    TOP("Top", "Tilt comfortably up from centre and hold");

    fun next(mode: CalibrationMode): WristCalibStep? = when (mode) {
        CalibrationMode.QUICK -> null
        CalibrationMode.FULL -> when (this) {
            CENTRE -> RIGHT
            RIGHT -> TOP
            TOP -> null
        }
    }

    fun previous(mode: CalibrationMode): WristCalibStep? = when (mode) {
        CalibrationMode.QUICK -> null
        CalibrationMode.FULL -> when (this) {
            CENTRE -> null
            RIGHT -> CENTRE
            TOP -> RIGHT
        }
    }
}

internal data class WristProfile(
    val horizontalScale: Float = 1f,
    val verticalScale: Float = 1f,
    val deadZoneRadPerSec: Float = 0.032f,
    val hasPitchAxis: Boolean = false,
    val pitchAxisX: Float = 0f,
    val pitchAxisY: Float = 0f,
    val pitchAxisZ: Float = 0f,
) {
    fun sanitized(): WristProfile {
        val axisLen = sqrt(pitchAxisX * pitchAxisX + pitchAxisY * pitchAxisY + pitchAxisZ * pitchAxisZ)
        val validAxis = hasPitchAxis && axisLen > 0.5f &&
            pitchAxisX.isFinite() && pitchAxisY.isFinite() && pitchAxisZ.isFinite()
        return WristProfile(
            horizontalScale = horizontalScale.coerceIn(0.5f, 2.2f),
            verticalScale = verticalScale.coerceIn(0.5f, 2.4f),
            deadZoneRadPerSec = deadZoneRadPerSec.coerceIn(0.018f, 0.16f),
            hasPitchAxis = validAxis,
            pitchAxisX = if (validAxis) pitchAxisX / axisLen else 0f,
            pitchAxisY = if (validAxis) pitchAxisY / axisLen else 0f,
            pitchAxisZ = if (validAxis) pitchAxisZ / axisLen else 0f,
        )
    }
}

internal sealed interface WristCalibEvent {
    data class Step(val step: WristCalibStep) : WristCalibEvent
    data class Done(val profile: WristProfile) : WristCalibEvent
    data class Failed(val message: String) : WristCalibEvent
    data class Unstable(val message: String) : WristCalibEvent
}

/**
 * Guided, untimed, user-confirmed calibration for smartwatch wrist pointing.
 *
 * Works for left wrist, right wrist, or handheld remote posture by learning the
 * user's standing tremor floor, comfortable horizontal/vertical sweep scales,
 * and watch-local vertical wrist hinge axis directly from confirmed poses.
 */
internal class WristCalibrationWizard(
    private val mode: CalibrationMode = CalibrationMode.FULL,
    private val existing: WristProfile = WristProfile(),
    private val captureWindowMs: Long = 320L,
    private val noiseWindowMs: Long = 1_200L,
    private val stabilityDegrees: Float = 1.8f,
) {
    var step: WristCalibStep = WristCalibStep.CENTRE
        private set

    private data class PoseSample(val quat: Quat, val atMs: Long)
    private data class RateSample(val rateMag: Float, val atMs: Long)

    private val samples = ArrayDeque<PoseSample>()
    private val rates = ArrayDeque<RateSample>()
    private val captured = mutableMapOf<WristCalibStep, Quat>()
    private var prevQuat: Quat? = null
    private var prevMs = 0L
    private var measuredDeadZone = existing.deadZoneRadPerSec
    private var reEditing = false

    val currentStep: WristCalibStep get() = step
    val capturedSteps: Set<WristCalibStep> get() = captured.keys.toSet()

    fun onSample(quat: Quat, nowMs: Long) {
        val norm = quat.normalized() ?: return
        samples.addLast(PoseSample(norm, nowMs))
        while (samples.isNotEmpty() && nowMs - samples.first().atMs > MAX_BUFFER_MS) {
            samples.removeFirst()
        }

        val last = prevQuat
        if (last != null && nowMs > prevMs) {
            val dtMs = (nowMs - prevMs).coerceIn(5L, 100L)
            val (wx, wy, wz) = MotionMath.angularVelocity(
                last.x, last.y, last.z, last.w,
                norm.x, norm.y, norm.z, norm.w,
                dtMs,
            )
            val mag = MotionMath.magnitude(wx, wy, wz)
            rates.addLast(RateSample(mag, nowMs))
            while (rates.isNotEmpty() && nowMs - rates.first().atMs > MAX_BUFFER_MS) {
                rates.removeFirst()
            }
        }
        prevQuat = norm
        prevMs = nowMs
    }

    fun stability(nowMs: Long): Float {
        val window = stableWindow(nowMs) ?: return 0f
        val spread = spreadDegrees(window)
        if (!spread.isFinite()) return 0f
        return (1f - spread / stabilityDegrees).coerceIn(0f, 1f)
    }

    fun isStable(nowMs: Long): Boolean {
        val window = stableWindow(nowMs) ?: return false
        return spreadDegrees(window) <= stabilityDegrees
    }

    fun capture(nowMs: Long): WristCalibEvent? {
        val window = stableWindow(nowMs)
            ?: return WristCalibEvent.Unstable("Hold still, then tap Capture")
        val spread = spreadDegrees(window)
        if (spread > stabilityDegrees) {
            return WristCalibEvent.Unstable("Hold still (%.1f° off)".format(spread))
        }
        val pose = averageQuat(window)
            ?: return WristCalibEvent.Unstable("Hold still, then tap Capture")

        when (step) {
            WristCalibStep.CENTRE -> measureNoise(nowMs)
            WristCalibStep.RIGHT -> {
                val centre = captured[WristCalibStep.CENTRE]
                if (centre != null) {
                    val yaw = MotionMath.worldYawAngle(centre, pose)
                    val total = MotionMath.relativeAxisAngle(centre, pose)?.second ?: 0f
                    if (maxOf(yaw, total) < MIN_SWEEP_RAD) {
                        return WristCalibEvent.Unstable("Turn further right, then tap Capture")
                    }
                }
            }
            WristCalibStep.TOP -> {
                val centre = captured[WristCalibStep.CENTRE]
                if (centre != null) {
                    val angle = MotionMath.relativeAxisAngle(centre, pose)?.second ?: 0f
                    if (angle < MIN_TILT_RAD) {
                        return WristCalibEvent.Unstable("Tilt further up, then tap Capture")
                    }
                }
            }
        }

        captured[step] = pose

        if (reEditing) {
            reEditing = false
            return finish()
        }

        val next = step.next(mode)
        if (next != null) {
            step = next
            return WristCalibEvent.Step(next)
        }
        return finish()
    }

    fun back(): WristCalibStep? {
        val previous = step.previous(mode) ?: return null
        captured.remove(previous)
        step = previous
        return previous
    }

    fun reedit(target: WristCalibStep): Boolean {
        if (mode == CalibrationMode.QUICK) return false
        if (target == WristCalibStep.CENTRE && !captured.containsKey(WristCalibStep.CENTRE)) {
            return false
        }
        captured.remove(target)
        step = target
        reEditing = true
        return true
    }

    private fun finish(): WristCalibEvent {
        val profile = buildResult()
        return if (profile == null) {
            WristCalibEvent.Failed("Could not measure wrist range. Try again.")
        } else {
            WristCalibEvent.Done(profile)
        }
    }

    private fun buildResult(): WristProfile? {
        captured[WristCalibStep.CENTRE] ?: return null
        if (mode == CalibrationMode.QUICK) {
            return existing.copy(deadZoneRadPerSec = measuredDeadZone).sanitized()
        }
        val centre = captured[WristCalibStep.CENTRE] ?: return null
        val right = captured[WristCalibStep.RIGHT] ?: return null
        val top = captured[WristCalibStep.TOP] ?: return null

        val yawWorld = MotionMath.worldYawAngle(centre, right)
        val yawTotal = MotionMath.relativeAxisAngle(centre, right)?.second ?: 0f
        val yawAngle = maxOf(yawWorld, yawTotal)
        if (yawAngle < MIN_SWEEP_RAD) return null

        val (rawAxis, pitchAngle) = MotionMath.relativeAxisAngle(centre, top) ?: return null
        if (pitchAngle < MIN_TILT_RAD) return null

        // Project the learned wrist-hinge axis orthogonal to World Up in the centre pose so
        // horizontal yaw turns never leak into vertical cursor drift.
        val gx = 2f * (centre.x * centre.z - centre.w * centre.y)
        val gy = 2f * (centre.y * centre.z + centre.w * centre.x)
        val gz = 1f - 2f * (centre.x * centre.x + centre.y * centre.y)
        val dotUp = rawAxis.x * gx + rawAxis.y * gy + rawAxis.z * gz
        val ox = rawAxis.x - dotUp * gx
        val oy = rawAxis.y - dotUp * gy
        val oz = rawAxis.z - dotUp * gz
        val oLen = sqrt(ox * ox + oy * oy + oz * oz)
        val vAxis = if (oLen > 0.35f) Vec3(ox / oLen, oy / oLen, oz / oLen) else rawAxis

        val hScale = (REF_YAW_RAD / yawAngle).coerceIn(0.6f, 2.0f)
        val vScale = (REF_PITCH_RAD / pitchAngle).coerceIn(0.6f, 2.2f)
        return WristProfile(
            horizontalScale = hScale,
            verticalScale = vScale,
            deadZoneRadPerSec = measuredDeadZone,
            hasPitchAxis = true,
            pitchAxisX = vAxis.x,
            pitchAxisY = vAxis.y,
            pitchAxisZ = vAxis.z,
        ).sanitized()
    }

    private fun measureNoise(nowMs: Long) {
        val cutoff = nowMs - noiseWindowMs
        val vals = rates.filter { it.atMs >= cutoff }.map { it.rateMag }.filter { it < 0.35f }
        if (vals.size < 8) return
        val mean = vals.average().toFloat()
        val sq = vals.map { (it - mean) * (it - mean) }.average().toFloat()
        val sigma = sqrt(sq.coerceAtLeast(0f))
        measuredDeadZone = (mean + 2.2f * sigma).coerceIn(0.022f, 0.12f)
    }

    private fun stableWindow(nowMs: Long): List<Quat>? {
        val end = nowMs - TAP_GUARD_MS
        val cutoff = end - captureWindowMs
        val window = samples.filter { it.atMs in cutoff..end }.map { it.quat }
        return if (window.size < MIN_WINDOW_SAMPLES) null else window
    }

    private fun spreadDegrees(quats: List<Quat>): Float {
        val mean = averageQuat(quats) ?: return Float.POSITIVE_INFINITY
        var worstDot = 1f
        for (q in quats) {
            val dot = abs(q.w * mean.w + q.x * mean.x + q.y * mean.y + q.z * mean.z).coerceIn(0f, 1f)
            if (dot < worstDot) worstDot = dot
        }
        val angleRad = 2.0 * acos(worstDot.toDouble())
        return Math.toDegrees(angleRad).toFloat()
    }

    private fun averageQuat(quats: List<Quat>): Quat? {
        if (quats.isEmpty()) return null
        val ref = quats.first()
        var w = 0f
        var x = 0f
        var y = 0f
        var z = 0f
        for (q in quats) {
            val sign = if (q.w * ref.w + q.x * ref.x + q.y * ref.y + q.z * ref.z < 0f) -1f else 1f
            w += q.w * sign
            x += q.x * sign
            y += q.y * sign
            z += q.z * sign
        }
        return Quat(w, x, y, z).normalized()
    }

    private companion object {
        const val MAX_BUFFER_MS = 2_000L
        const val MIN_WINDOW_SAMPLES = 6
        const val TAP_GUARD_MS = 150L
        val MIN_SWEEP_RAD = Math.toRadians(4.0).toFloat()
        val MIN_TILT_RAD = Math.toRadians(3.0).toFloat()
        val REF_YAW_RAD = Math.toRadians(18.0).toFloat()
        val REF_PITCH_RAD = Math.toRadians(12.0).toFloat()
    }
}

internal data class DwellUpdate(val progress: Float, val clicked: Boolean)

/**
 * Triggers a hands-free left click when the wrist slows cleanly onto a target.
 *
 * Requires at least [rearmMovePx] of movement after startup or after a click
 * before arming, preventing accidental clicks while resting at screen centre or
 * repeatedly clicking the same target.
 */
internal class DwellDetector(
    private val holdMs: Long = 950L,
    private val maxDriftPx: Float = 6f,
    private val rearmMovePx: Float = 18f,
    private val maxRateRadPerSec: Float = 0.20f,
) {
    var enabled: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            reset(requireMove = true)
        }

    private var armed = false
    private var rearmDistance = 0f
    private var dwellStartMs = 0L
    private var drift = 0f

    fun reset(requireMove: Boolean = true) {
        armed = !requireMove
        rearmDistance = 0f
        dwellStartMs = 0L
        drift = 0f
    }

    fun onFrame(dx: Int, dy: Int, rateMagRadPerSec: Float, nowMs: Long): DwellUpdate {
        if (!enabled) return DwellUpdate(0f, false)
        val step = hypot(dx.toFloat(), dy.toFloat())
        if (!armed) {
            if (step > 0f) {
                rearmDistance += step
                if (rearmDistance >= rearmMovePx) {
                    armed = true
                    dwellStartMs = 0L
                    drift = 0f
                }
            }
            return DwellUpdate(0f, false)
        }

        val nextDrift = drift + step
        if (rateMagRadPerSec > maxRateRadPerSec || nextDrift > maxDriftPx) {
            dwellStartMs = 0L
            drift = 0f
            return DwellUpdate(0f, false)
        }

        drift = nextDrift
        if (dwellStartMs == 0L) {
            dwellStartMs = nowMs
            return DwellUpdate(0f, false)
        }

        val elapsed = (nowMs - dwellStartMs).coerceAtLeast(0L)
        if (elapsed >= holdMs) {
            reset(requireMove = true)
            return DwellUpdate(1f, true)
        }
        return DwellUpdate((elapsed.toFloat() / holdMs).coerceIn(0f, 1f), false)
    }
}

internal data class TwistUpdate(val clicked: Boolean, val suppressCursor: Boolean)

/**
 * Detects a crisp, intentional forearm roll (twist around the watch's forward
 * horizon axis, orthogonal to both horizontal yaw and vertical pitch) for
 * hands-free right-click, suppressing cursor movement during the roll and return
 * stroke so the pointer stays parked on the target.
 */
internal class WristTwistRightDetector(
    private val speedThreshold: Float = 4.0f,
    private val minAngle: Float = 0.34f,
    private val dominanceRatio: Float = 2.1f,
    private val suppressSpeed: Float = 2.2f,
    private val cooldownMs: Long = 900L,
    private val rearmSpeed: Float = 0.7f,
    private val rearmNeutralMs: Long = 160L,
) {
    var enabled: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            reset()
        }

    private var armed = true
    private var travel = 0f
    private var lastTriggerMs = -1L
    private var neutralSinceMs = -1L

    fun reset() {
        armed = true
        travel = 0f
        lastTriggerMs = -1L
        neutralSinceMs = -1L
    }

    fun onFrame(
        rollRate: Float,
        aimRate: Float,
        dtMs: Long,
        nowMs: Long,
    ): TwistUpdate {
        if (!enabled) return TwistUpdate(clicked = false, suppressCursor = false)
        val absRoll = abs(rollRate)
        if (lastTriggerMs >= 0L && nowMs - lastTriggerMs < cooldownMs) {
            travel = 0f
            return TwistUpdate(
                clicked = false,
                suppressCursor = absRoll >= suppressSpeed || nowMs - lastTriggerMs < POST_CLICK_FREEZE_MS,
            )
        }

        if (absRoll < rearmSpeed) {
            if (neutralSinceMs < 0L) neutralSinceMs = nowMs
            if (nowMs - neutralSinceMs >= rearmNeutralMs) armed = true
            travel = 0f
            return TwistUpdate(clicked = false, suppressCursor = false)
        }
        neutralSinceMs = -1L

        val dominant = absRoll >= speedThreshold && absRoll >= aimRate * dominanceRatio
        val suppress = absRoll >= suppressSpeed && absRoll >= aimRate * 1.4f
        if (!armed || !dominant) {
            travel *= 0.6f
            return TwistUpdate(clicked = false, suppressCursor = suppress)
        }

        if (travel * rollRate < 0f) travel = 0f
        travel += rollRate * (dtMs.coerceIn(1L, 100L) / 1000f)
        if (abs(travel) < minAngle) {
            return TwistUpdate(clicked = false, suppressCursor = true)
        }

        armed = false
        lastTriggerMs = nowMs
        travel = 0f
        return TwistUpdate(clicked = true, suppressCursor = true)
    }

    private companion object {
        const val POST_CLICK_FREEZE_MS = 220L
    }
}

internal class WristCalibrationStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("orbit_settings", Context.MODE_PRIVATE)

    fun load(): WristProfile = loadProfile(activeSlot()) ?: WristProfile()

    fun save(profile: WristProfile) {
        saveProfile(activeSlot(), profile)
    }

    fun activeSlot(): Int = prefs.getInt(KEY_ACTIVE_SLOT, 0).coerceIn(0, SLOT_COUNT - 1)

    fun setActiveSlot(slot: Int) {
        prefs.edit().putInt(KEY_ACTIVE_SLOT, slot.coerceIn(0, SLOT_COUNT - 1)).apply()
    }

    fun loadProfile(slot: Int): WristProfile? {
        val raw = prefs.getString(profileKey(slot), null) ?: return null
        val parts = raw.split(',').mapNotNull { it.toFloatOrNull() }
        if (parts.size != FIELD_COUNT || parts[0].toInt() != VERSION) return null
        return WristProfile(
            horizontalScale = parts[1],
            verticalScale = parts[2],
            deadZoneRadPerSec = parts[3],
            hasPitchAxis = parts[4] >= 0.5f,
            pitchAxisX = parts[5],
            pitchAxisY = parts[6],
            pitchAxisZ = parts[7],
        ).sanitized()
    }

    fun saveProfile(slot: Int, profile: WristProfile) {
        val clean = profile.sanitized()
        val encoded = listOf(
            VERSION.toFloat(),
            clean.horizontalScale,
            clean.verticalScale,
            clean.deadZoneRadPerSec,
            if (clean.hasPitchAxis) 1f else 0f,
            clean.pitchAxisX,
            clean.pitchAxisY,
            clean.pitchAxisZ,
        ).joinToString(",")
        prefs.edit().putString(profileKey(slot), encoded).apply()
    }

    fun isDwellEnabled(): Boolean = prefs.getBoolean(KEY_DWELL_ENABLED, true)

    fun setDwellEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DWELL_ENABLED, enabled).apply()
    }

    private fun profileKey(slot: Int) = "$KEY_PREFIX${slot.coerceIn(0, SLOT_COUNT - 1)}"

    companion object {
        const val SLOT_COUNT = 3
        private const val VERSION = 1
        private const val FIELD_COUNT = 8
        private const val KEY_PREFIX = "wrist_profile_"
        private const val KEY_ACTIVE_SLOT = "wrist_active_profile"
        private const val KEY_DWELL_ENABLED = "air_mouse_dwell_enabled"
    }
}
