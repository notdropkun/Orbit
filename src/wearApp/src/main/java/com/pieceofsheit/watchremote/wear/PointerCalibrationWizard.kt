package com.pieceofsheit.watchremote.wear

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sqrt

enum class CalibrationMode { FULL, QUICK }

enum class CalibrationStep(val short: String, val prompt: String) {
    CENTRE("Centre", "Aim at the centre of your PC screen"),
    TOP_LEFT("Top left", "Aim at the top-left corner"),
    TOP_RIGHT("Top right", "Aim at the top-right corner"),
    BOTTOM_RIGHT("Bottom right", "Aim at the bottom-right corner"),
    BOTTOM_LEFT("Bottom left", "Aim at the bottom-left corner");

    fun next(mode: CalibrationMode): CalibrationStep? = when (mode) {
        CalibrationMode.QUICK -> null
        CalibrationMode.FULL -> when (this) {
            CENTRE -> TOP_LEFT
            TOP_LEFT -> TOP_RIGHT
            TOP_RIGHT -> BOTTOM_RIGHT
            BOTTOM_RIGHT -> BOTTOM_LEFT
            BOTTOM_LEFT -> null
        }
    }

    fun previous(mode: CalibrationMode): CalibrationStep? = when (mode) {
        CalibrationMode.QUICK -> null
        CalibrationMode.FULL -> when (this) {
            CENTRE -> null
            TOP_LEFT -> CENTRE
            TOP_RIGHT -> TOP_LEFT
            BOTTOM_RIGHT -> TOP_RIGHT
            BOTTOM_LEFT -> BOTTOM_RIGHT
        }
    }
}

internal data class PointerCalibrationResult(
    val neutral: Vec3,
    val calibration: PointerCalibration,
)

internal sealed interface PointerCalibrationEvent {
    data class Step(val step: CalibrationStep) : PointerCalibrationEvent
    data class Done(val result: PointerCalibrationResult) : PointerCalibrationEvent
    data class Failed(val message: String) : PointerCalibrationEvent
    data class Unstable(val spreadDeg: Float) : PointerCalibrationEvent
}

/**
 * Guided, user-confirmed calibration.
 *
 * The old wizard auto-captured each pose after a fixed 700 ms hold, which is
 * rushed and gives no way to fix one bad corner. This version keeps a short
 * rolling buffer and waits for an explicit Capture tap. Capture averages only
 * the recent stable window (before the tap, so the tap itself cannot pull the
 * pose), and the user can go back or redo a single step at any time.
 *
 * Full setup records the centre plus the four screen corners and fits a 2x2
 * angular-to-screen matrix. The fit absorbs wrist orientation, watch-wearing
 * position and cross-axis coupling, which a pair of independent yaw/pitch
 * ranges cannot represent. The centre pose is still the runtime neutral.
 */
internal class PointerCalibrationWizard(
    private val mode: CalibrationMode = CalibrationMode.FULL,
    private val existing: PointerCalibration = PointerCalibration(),
    private val captureWindowMs: Long = 320L,
    private val centreNoiseWindowMs: Long = 1_200L,
    private val stabilityDegrees: Float = 1.2f,
) {
    var step: CalibrationStep = CalibrationStep.CENTRE
        private set

    private data class Sample(val point: Vec3, val atMs: Long)

    private val samples = ArrayDeque<Sample>()
    private val captured = mutableMapOf<CalibrationStep, Vec3>()
    private var centreNoiseYaw = existing.yawNoiseRad
    private var centreNoisePitch = existing.pitchNoiseRad
    private var reEditing = false

    val currentStep: CalibrationStep get() = step
    val isQuick: Boolean get() = mode == CalibrationMode.QUICK
    val capturedCount: Int get() = captured.size
    val capturedSteps: Set<CalibrationStep> get() = captured.keys.toSet()

    fun capture(): Vec3? = captured[step]

    /** Feed every sensor sample; cheap and allocation-free apart from the ring. */
    fun onSample(point: Vec3, nowMs: Long) {
        val normalized = point.normalized() ?: return
        if (abs(normalized.z) > 0.97f) return // nearly straight up/down
        samples.addLast(Sample(normalized, nowMs))
        while (samples.isNotEmpty() && nowMs - samples.first().atMs > MAX_BUFFER_MS) {
            samples.removeFirst()
        }
    }

    /**
     * 0..1 confidence that the wrist is still. Used for the ring and to enable
     * the Capture chip; the chip still works when low, so the user is never
     * blocked by a timer.
     */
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

    /**
     * Capture the current step from the pre-tap stable window. Returns an event
     * when the step advanced or the profile completed; [PointerCalibrationEvent.Unstable]
     * means "hold still and tap again" and never advances.
     */
    fun capture(nowMs: Long): PointerCalibrationEvent? {
        val window = stableWindow(nowMs)
            ?: return PointerCalibrationEvent.Unstable(Float.POSITIVE_INFINITY)
        val spread = spreadDegrees(window)
        if (spread > stabilityDegrees) return PointerCalibrationEvent.Unstable(spread)

        val point = average(window) ?: return PointerCalibrationEvent.Unstable(spread)
        captured[step] = point

        if (step == CalibrationStep.CENTRE) {
            measureNoise(point, nowMs)
        }

        if (reEditing) {
            reEditing = false
            return finish()
        }

        val next = step.next(mode)
        if (next != null) {
            step = next
            return PointerCalibrationEvent.Step(next)
        }

        return finish()
    }

    /** Move back one step and clear that pose so it can be captured again. */
    fun back(): CalibrationStep? {
        val previous = step.previous(mode) ?: return null
        captured.remove(previous)
        step = previous
        return previous
    }

    /** Re-capture a single step; other captured poses are kept. */
    fun reedit(target: CalibrationStep): Boolean {
        if (mode == CalibrationMode.QUICK) return false
        if (target == CalibrationStep.CENTRE && !captured.containsKey(CalibrationStep.CENTRE)) {
            return false
        }
        captured.remove(target)
        step = target
        reEditing = true
        return true
    }

    private fun finish(): PointerCalibrationEvent {
        val result = buildResult()
        return if (result == null) {
            PointerCalibrationEvent.Failed("Could not read the poses. Try again.")
        } else {
            PointerCalibrationEvent.Done(result)
        }
    }

    private fun stableWindow(nowMs: Long): List<Vec3>? {
        // Ignore the last ~80 ms: the Capture tap itself moves the wrist. The
        // pose the user confirmed is the one they were holding just before it.
        val end = nowMs - TAP_GUARD_MS
        val cutoff = end - captureWindowMs
        val window = samples
            .filter { it.atMs in cutoff..end }
            .map { it.point }
        if (window.size < MIN_WINDOW_SAMPLES) return null
        return window
    }

    private fun buildResult(): PointerCalibrationResult? {
        val centre = captured[CalibrationStep.CENTRE] ?: return null
        val frame = PointerGeometry.frame(centre) ?: return null
        val noiseYaw = centreNoiseYaw.coerceAtLeast(MIN_NOISE)
        val noisePitch = centreNoisePitch.coerceAtLeast(MIN_NOISE)

        if (mode == CalibrationMode.QUICK) {
            return PointerCalibrationResult(
                neutral = centre,
                calibration = existing.copy(
                    yawNoiseRad = noiseYaw,
                    pitchNoiseRad = noisePitch,
                ),
            )
        }

        val tl = captured[CalibrationStep.TOP_LEFT] ?: return null
        val tr = captured[CalibrationStep.TOP_RIGHT] ?: return null
        val br = captured[CalibrationStep.BOTTOM_RIGHT] ?: return null
        val bl = captured[CalibrationStep.BOTTOM_LEFT] ?: return null

        val agreed = listOf(
            Corner(tl, targetU = -1f, targetV = 1f),
            Corner(tr, targetU = 1f, targetV = 1f),
            Corner(br, targetU = 1f, targetV = -1f),
            Corner(bl, targetU = -1f, targetV = -1f),
        ).map { corner ->
            corner.copy(
                yaw = PointerGeometry.yaw(corner.point, frame),
                pitch = PointerGeometry.pitch(corner.point, frame),
            )
        }

        val yawSpan = agreed.maxOf { it.yaw } - agreed.minOf { it.yaw }
        val pitchSpan = agreed.maxOf { it.pitch } - agreed.minOf { it.pitch }
        if (yawSpan < Math.toRadians(8.0).toFloat()) return null
        if (pitchSpan < Math.toRadians(5.0).toFloat()) return null
        if (agreed.any { abs(it.yaw) < Math.toRadians(3.0).toFloat() &&
                abs(it.pitch) < Math.toRadians(2.0).toFloat() }) {
            return null
        }

        // The runtime mapping receives deadband-corrected angles. Use those same
        // corrected angles as the map nodes so every captured corner lands
        // exactly on the screen edge instead of one band short.
        val bandYaw = PointerCalibration.deadbandFor(noiseYaw)
        val bandPitch = PointerCalibration.deadbandFor(noisePitch)
        val effective = agreed.map {
            it.copy(
                yaw = softDeadband(it.yaw, bandYaw),
                pitch = softDeadband(it.pitch, bandPitch),
            )
        }
        val map = CornerMap(
            tlYaw = effective[0].yaw,
            tlPitch = effective[0].pitch,
            trYaw = effective[1].yaw,
            trPitch = effective[1].pitch,
            brYaw = effective[2].yaw,
            brPitch = effective[2].pitch,
            blYaw = effective[3].yaw,
            blPitch = effective[3].pitch,
        )
        if (!CornerMap.valid(map)) return null

        // Legacy per-side ranges for the fallback display; the corner map is
        // the mapping that actually runs.
        val rightYaw = agreed.filter { it.targetU > 0f }.maxOfOrNull { abs(it.yaw) }
            ?: abs(agreed.first().yaw)
        val leftYaw = agreed.filter { it.targetU < 0f }.maxOfOrNull { abs(it.yaw) }
            ?: rightYaw
        val topPitch = agreed.filter { it.targetV > 0f }.maxOfOrNull { abs(it.pitch) }
            ?: abs(agreed.first().pitch)
        val bottomPitch = agreed.filter { it.targetV < 0f }.maxOfOrNull { abs(it.pitch) }
            ?: topPitch

        return PointerCalibrationResult(
            neutral = centre,
            calibration = PointerCalibration.sanitized(
                yawRangeRad = max(rightYaw, leftYaw),
                pitchRangeRad = max(topPitch, bottomPitch),
                yawPositiveRangeRad = rightYaw,
                yawNegativeRangeRad = leftYaw,
                pitchPositiveRangeRad = topPitch,
                pitchNegativeRangeRad = bottomPitch,
                yawNoiseRad = noiseYaw,
                pitchNoiseRad = noisePitch,
                corners = map,
            ),
        )
    }

    private data class Corner(
        val point: Vec3,
        val targetU: Float,
        val targetV: Float,
        val yaw: Float = 0f,
        val pitch: Float = 0f,
    )

    private fun measureNoise(centre: Vec3, nowMs: Long) {
        val frame = PointerGeometry.frame(centre) ?: return
        val cutoff = nowMs - centreNoiseWindowMs
        val window = samples
            .filter { it.atMs >= cutoff }
            .filter { it.point.dot(centre) >= cos(Math.toRadians(2.5)) }
            .map { it.point }
        if (window.size < 10) return

        var sumYaw = 0f
        var sumYawSq = 0f
        var sumPitch = 0f
        var sumPitchSq = 0f
        for (point in window) {
            val yaw = PointerGeometry.yaw(point, frame)
            val pitch = PointerGeometry.pitch(point, frame)
            sumYaw += yaw
            sumYawSq += yaw * yaw
            sumPitch += pitch
            sumPitchSq += pitch * pitch
        }
        val count = window.size.toFloat()
        centreNoiseYaw = sqrt((sumYawSq / count - (sumYaw / count) * (sumYaw / count))
            .coerceAtLeast(0f))
        centreNoisePitch = sqrt((sumPitchSq / count - (sumPitch / count) * (sumPitch / count))
            .coerceAtLeast(0f))
    }

    private fun softDeadband(value: Float, band: Float): Float {
        val magnitude = abs(value)
        if (magnitude <= band) return 0f
        val adjusted = magnitude - band
        return if (value < 0f) -adjusted else adjusted
    }

    private fun spreadDegrees(points: List<Vec3>): Float {
        val mean = average(points) ?: return Float.POSITIVE_INFINITY
        var worst = 1f
        for (point in points) {
            worst = minOf(worst, point.dot(mean))
        }
        return Math.toDegrees(acos(worst.coerceIn(-1f, 1f)).toDouble()).toFloat()
    }

    private fun average(points: List<Vec3>): Vec3? {
        if (points.isEmpty()) return null
        var x = 0f
        var y = 0f
        var z = 0f
        for (point in points) {
            x += point.x
            y += point.y
            z += point.z
        }
        return Vec3(x, y, z).normalized()
    }

    private companion object {
        const val MAX_BUFFER_MS = 2_000L
        const val MIN_WINDOW_SAMPLES = 6
        const val MIN_NOISE = 0.0004f
        const val TAP_GUARD_MS = 150L
    }
}
