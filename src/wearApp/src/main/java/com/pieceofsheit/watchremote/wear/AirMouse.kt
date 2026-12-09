package com.pieceofsheit.watchremote.wear

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** State consumed by the calibration overlay. */
internal data class CalibrationUiState(
    val mode: CalibrationMode,
    val step: WristCalibStep,
    val stability: Float,
    val captured: Set<WristCalibStep>,
    val previewing: Boolean,
    val message: String? = null,
)

/** Normalized 0..1 watch-screen position used by the live preview dot. */
internal data class PointerPreview(val x: Float, val y: Float)

/**
 * Wrist-relative Air Mouse using fused orientation quaternion deltas.
 *
 * Horizontal motion maps to rotation around World Up (gravity), and vertical
 * motion maps to rotation around the user's horizon lateral axis (or the
 * calibrated watch-local wrist hinge axis), so cursor movement works cleanly on
 * either wrist and any arm posture without gyro drift or edge lockups.
 */
internal class AirMouse(
    context: Context,
    private val calibrationStore: WristCalibrationStore,
    private val send: (ByteArray) -> Boolean,
    private val onError: () -> Unit,
    private val onCalibration: (WristCalibEvent) -> Unit,
    private val onDwellClick: () -> Unit = {},
    private val onTwistRightClick: () -> Unit = {},
) : SensorEventListener {
    private val sensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationSensor =
        sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val gyroSensor =
        if (rotationSensor == null) sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE) else null
    private val activeSensor = rotationSensor ?: gyroSensor

    private val mapper = MouseMapper()
    private val dwellDetector = DwellDetector().apply {
        enabled = calibrationStore.isDwellEnabled()
    }
    private val twistRightDetector = WristTwistRightDetector().apply {
        enabled = calibrationStore.isDwellEnabled()
    }
    private var profile = calibrationStore.load().sanitized()
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val rotation = FloatArray(9)
    private val quatBuf = FloatArray(4)

    private val _calibrationUi = MutableStateFlow<CalibrationUiState?>(null)
    val calibrationUi: StateFlow<CalibrationUiState?> = _calibrationUi.asStateFlow()

    private val _preview = MutableStateFlow<PointerPreview?>(null)
    val preview: StateFlow<PointerPreview?> = _preview.asStateFlow()

    private val _dwellProgress = MutableStateFlow(0f)
    val dwellProgress: StateFlow<Float> = _dwellProgress.asStateFlow()

    @Volatile
    private var running = false

    @Volatile
    private var frozen = false

    @Volatile
    private var wizard: WristCalibrationWizard? = null

    private sealed interface WizardCommand {
        data object Capture : WizardCommand
        data object Back : WizardCommand
        data class Reedit(val step: WristCalibStep) : WizardCommand
    }

    @Volatile
    private var wizardCommand: WizardCommand? = null

    /** Rotary detents waiting to be sent on the sensor thread. */
    @Volatile
    private var pendingNudge = 0
    private var nudgeVertical = false

    private var previewing = false
    private var previousProfile: WristProfile? = null

    private var prevQuat: Quat? = null
    private var lastHorizonRight: Vec3? = null
    private var lastSampleMs = 0L
    private var lastSendMs = 0L
    private var lastPreviewMs = 0L
    private var lastUiMs = 0L
    private var pendingDx = 0
    private var pendingDy = 0
    private var previewX = 0.5f
    private var previewY = 0.5f
    private var sendErrorShown = false
    private var armClickGrace = false
    private var clickGraceStartMs = -1L

    fun start() {
        if (running) return
        val sensor = activeSensor ?: run {
            onError()
            return
        }
        running = true
        frozen = false
        wizard = null
        wizardCommand = null
        pendingNudge = 0
        nudgeVertical = false
        previewing = false
        previousProfile = null
        prevQuat = null
        lastHorizonRight = null
        lastSampleMs = 0L
        lastSendMs = 0L
        lastPreviewMs = 0L
        lastUiMs = 0L
        pendingDx = 0
        pendingDy = 0
        previewX = 0.5f
        previewY = 0.5f
        sendErrorShown = false
        applyProfileToMapper(calibrationStore.load().sanitized())
        armClickGrace = true
        clickGraceStartMs = -1L
        val handsFree = calibrationStore.isDwellEnabled()
        dwellDetector.enabled = handsFree
        dwellDetector.reset(requireMove = true)
        twistRightDetector.enabled = handsFree
        twistRightDetector.reset()
        _dwellProgress.value = 0f
        _calibrationUi.value = null
        _preview.value = null

        val sensorThread = HandlerThread("orbit-air-mouse").also { it.start() }
        thread = sensorThread
        val sensorHandler = Handler(sensorThread.looper)
        handler = sensorHandler
        sensorManager.registerListener(this, sensor, SENSOR_PERIOD_US, sensorHandler)
    }

    fun stop() {
        if (!running) return
        running = false
        frozen = false
        armClickGrace = false
        clickGraceStartMs = -1L
        wizard = null
        wizardCommand = null
        pendingNudge = 0
        previewing = false
        previousProfile = null
        prevQuat = null
        lastHorizonRight = null
        pendingDx = 0
        pendingDy = 0
        _calibrationUi.value = null
        _preview.value = null
        dwellDetector.reset(requireMove = true)
        twistRightDetector.reset()
        _dwellProgress.value = 0f
        sensorManager.unregisterListener(this)
        handler?.removeCallbacksAndMessages(null)
        handler = null
        thread?.quitSafely()
        thread = null
    }

    fun setSensitivity(level: Int) {
        mapper.sensitivity = Sensitivity.clamp(level)
    }

    fun isDwellEnabled(): Boolean = dwellDetector.enabled

    fun setDwellEnabled(enabled: Boolean) {
        calibrationStore.setDwellEnabled(enabled)
        dwellDetector.enabled = enabled
        twistRightDetector.enabled = enabled
        _dwellProgress.value = 0f
    }

    /** Pause cursor output cleanly before a touch click or keyboard entry. */
    fun freeze() {
        frozen = true
        pendingDx = 0
        pendingDy = 0
        dwellDetector.reset(requireMove = true)
        twistRightDetector.reset()
        _dwellProgress.value = 0f
    }

    /** Resume immediately from the wrist's current pose without jumping. */
    fun resume() {
        if (!running) return
        frozen = false
        armClickGrace = true
        clickGraceStartMs = -1L
        prevQuat = null
        pendingDx = 0
        pendingDy = 0
        mapper.reset()
        dwellDetector.reset(requireMove = true)
        twistRightDetector.reset()
        _dwellProgress.value = 0f
    }

    fun resumeFree() = resume()

    /** Snap the Windows cursor to screen centre and reset the wrist frame. */
    fun recenter() {
        if (!running || wizard != null || previewing) return
        frozen = false
        prevQuat = null
        lastHorizonRight = null
        pendingDx = 0
        pendingDy = 0
        pendingNudge = 0
        mapper.reset()
        dwellDetector.reset(requireMove = true)
        twistRightDetector.reset()
        _dwellProgress.value = 0f
        sendPacket(PcPacket.mouseAbsolute(32768, 32768))
    }

    /** Fine cursor nudge from the watch bezel along the last movement axis. */
    fun nudge(steps: Int) {
        if (!running || wizard != null || previewing || steps == 0) return
        pendingNudge = (pendingNudge + steps).coerceIn(-MAX_PENDING_NUDGE, MAX_PENDING_NUDGE)
    }

    fun click(right: Boolean = false): Boolean {
        if (wizard != null || previewing) return false
        dwellDetector.reset(requireMove = true)
        _dwellProgress.value = 0f
        return sendPacket(PcPacket.click(right))
    }

    fun button(right: Boolean = false, down: Boolean): Boolean {
        if (wizard != null || previewing) return false
        dwellDetector.reset(requireMove = true)
        _dwellProgress.value = 0f
        return sendPacket(PcPacket.mouseButton(right = right, down = down))
    }

    fun startCalibration(mode: CalibrationMode) {
        if (!running || wizard != null || previewing || rotationSensor == null) return
        previousProfile = profile
        wizard = WristCalibrationWizard(mode, profile)
        wizardCommand = null
        frozen = false
        prevQuat = null
        pendingDx = 0
        pendingDy = 0
        pendingNudge = 0
        lastPreviewMs = 0L
        lastUiMs = 0L
        previewX = 0.5f
        previewY = 0.5f
        mapper.reset()
        dwellDetector.reset(requireMove = true)
        _dwellProgress.value = 0f
        _preview.value = null
        _calibrationUi.value = CalibrationUiState(
            mode = mode,
            step = WristCalibStep.CENTRE,
            stability = 0f,
            captured = emptySet(),
            previewing = false,
        )
        mainHandler.post {
            onCalibration(WristCalibEvent.Step(WristCalibStep.CENTRE))
        }
    }

    fun captureCalibrationStep() {
        if (wizard == null || previewing) return
        wizardCommand = WizardCommand.Capture
    }

    fun backCalibrationStep() {
        if (wizard == null || previewing) return
        wizardCommand = WizardCommand.Back
    }

    fun reeditCalibrationStep(step: WristCalibStep) {
        if (wizard == null || !previewing) return
        wizardCommand = WizardCommand.Reedit(step)
    }

    fun commitCalibration() {
        if (wizard == null && !previewing) return
        wizard = null
        wizardCommand = null
        previewing = false
        previousProfile = null
        calibrationStore.save(profile)
        _calibrationUi.value = null
        _preview.value = null
        pendingDx = 0
        pendingDy = 0
    }

    fun restartCalibration() {
        val mode = _calibrationUi.value?.mode ?: return
        if (wizard == null && !previewing) return
        wizard = null
        wizardCommand = null
        previewing = false
        previousProfile?.let { applyProfileToMapper(it) }
        previousProfile = null
        startCalibration(mode)
    }

    fun cancelCalibration() {
        if (wizard == null && !previewing) return
        wizard = null
        wizardCommand = null
        previewing = false
        previousProfile?.let { applyProfileToMapper(it) }
        previousProfile = null
        prevQuat = null
        pendingDx = 0
        pendingDy = 0
        mapper.reset()
        _calibrationUi.value = null
        _preview.value = null
    }

    fun profileCalibration(slot: Int): WristProfile? =
        calibrationStore.loadProfile(slot)

    fun activeProfileSlot(): Int = calibrationStore.activeSlot()

    fun selectProfileSlot(slot: Int) {
        calibrationStore.setActiveSlot(slot)
    }

    fun applyProfile(slot: Int) {
        val loaded = calibrationStore.loadProfile(slot) ?: return
        if (wizard != null || previewing) return
        calibrationStore.setActiveSlot(slot)
        applyProfileToMapper(loaded)
        frozen = false
        prevQuat = null
        lastHorizonRight = null
        pendingDx = 0
        pendingDy = 0
        pendingNudge = 0
        sendPacket(PcPacket.mouseAbsolute(32768, 32768))
    }

    private fun applyProfileToMapper(next: WristProfile) {
        profile = next.sanitized()
        mapper.horizontalScale = profile.horizontalScale
        mapper.verticalScale = profile.verticalScale
        mapper.deadZoneRadPerSec = profile.deadZoneRadPerSec
        mapper.reset()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!running || event.sensor.type != activeSensor?.type) return
        val nowMs = event.timestamp / 1_000_000L
        val dtMs = if (lastSampleMs == 0L) 10L else (nowMs - lastSampleMs).coerceIn(5L, 100L)
        lastSampleMs = nowMs

        if (event.sensor.type == Sensor.TYPE_GYROSCOPE) {
            if (frozen) return
            val (dx, dy) = mapper.onAngularVelocity(event.values[2], event.values[0], dtMs)
            val rate = MotionMath.magnitude(event.values[0], event.values[1], event.values[2])
            handleDwell(dx, dy, rate, nowMs)
            dispatchDelta(dx, dy, nowMs)
            return
        }

        SensorManager.getRotationMatrixFromVector(rotation, event.values)
        SensorManager.getQuaternionFromVector(quatBuf, event.values)
        val currQuat = MotionMath.fromSensorQuat(quatBuf) ?: return

        val activeWizard = wizard
        if (activeWizard != null) {
            activeWizard.onSample(currQuat, nowMs)
            val command = wizardCommand
            if (command != null) {
                wizardCommand = null
                when (command) {
                    WizardCommand.Capture -> {
                        val result = activeWizard.capture(nowMs)
                        if (result != null) handleCalibration(result)
                    }
                    WizardCommand.Back -> {
                        val previous = activeWizard.back()
                        if (previous != null) {
                            _calibrationUi.update {
                                it?.copy(
                                    step = previous,
                                    captured = activeWizard.capturedSteps,
                                    message = "Recapture ${previous.short}",
                                )
                            }
                            mainHandler.post {
                                onCalibration(WristCalibEvent.Step(previous))
                            }
                        }
                    }
                    is WizardCommand.Reedit -> {
                        if (activeWizard.reedit(command.step)) {
                            previewing = false
                            prevQuat = null
                            pendingDx = 0
                            pendingDy = 0
                            _calibrationUi.update {
                                it?.copy(
                                    step = command.step,
                                    captured = activeWizard.capturedSteps,
                                    previewing = false,
                                    message = "Recapture ${command.step.short}",
                                )
                            }
                            mainHandler.post {
                                onCalibration(WristCalibEvent.Step(command.step))
                            }
                        }
                    }
                }
            }
            if (!previewing) {
                publishCalibration(activeWizard, nowMs)
                prevQuat = currQuat
                return
            }
        } else if (frozen) {
            prevQuat = currQuat
            return
        }

        val lastQ = prevQuat
        prevQuat = currQuat
        if (lastQ == null) return

        val (wx, wy, wz) = MotionMath.angularVelocity(
            lastQ.x, lastQ.y, lastQ.z, lastQ.w,
            currQuat.x, currQuat.y, currQuat.z, currQuat.w,
            dtMs,
        )
        val (worldWx, worldWy, worldWz) = MotionMath.toWorld(wx, wy, wz, rotation)
        val horizon = MotionMath.horizonFrame(rotation)

        val horizontal = worldWz
        val vertical = if (profile.hasPitchAxis) {
            wx * profile.pitchAxisX + wy * profile.pitchAxisY + wz * profile.pitchAxisZ
        } else {
            val right = horizon?.second ?: lastHorizonRight
            if (right != null) {
                lastHorizonRight = right
                worldWx * right.x + worldWy * right.y
            } else {
                wx
            }
        }

        val clickGraceActive = if (armClickGrace) {
            armClickGrace = false
            clickGraceStartMs = nowMs
            true
        } else {
            clickGraceStartMs >= 0L && nowMs - clickGraceStartMs < CLICK_GRACE_MS
        }

        if (!previewing && !clickGraceActive && horizon != null) {
            val forward = horizon.first
            val rollRate = worldWx * forward.x + worldWy * forward.y
            val aimRate = MotionMath.magnitude(horizontal, vertical, 0f)
            val twist = twistRightDetector.onFrame(rollRate, aimRate, dtMs, nowMs)
            if (twist.clicked) {
                pendingDx = 0
                pendingDy = 0
                mapper.reset()
                dwellDetector.reset(requireMove = true)
                _dwellProgress.value = 0f
                if (sendPacket(PcPacket.click(right = true))) {
                    mainHandler.post(onTwistRightClick)
                }
                return
            }
            if (twist.suppressCursor) {
                pendingDx = 0
                pendingDy = 0
                dwellDetector.reset(requireMove = true)
                if (_dwellProgress.value != 0f) _dwellProgress.value = 0f
                return
            }
        }

        val (dx, dy) = mapper.onAngularVelocity(horizontal, vertical, dtMs)
        if (previewing) {
            previewX = (previewX + dx / 1100f).coerceIn(0f, 1f)
            previewY = (previewY + dy / 680f).coerceIn(0f, 1f)
            publishPreviewValue(nowMs)
        } else if (!clickGraceActive) {
            val rate = MotionMath.magnitude(wx, wy, wz)
            handleDwell(dx, dy, rate, nowMs)
        }
        dispatchDelta(dx, dy, nowMs)
    }

    private fun handleDwell(dx: Int, dy: Int, rate: Float, nowMs: Long) {
        val update = dwellDetector.onFrame(dx, dy, rate, nowMs)
        if (update.clicked) {
            _dwellProgress.value = 0f
            if (sendPacket(PcPacket.click(right = false))) {
                mainHandler.post(onDwellClick)
            }
        } else if (abs(_dwellProgress.value - update.progress) >= 0.04f || update.progress == 0f) {
            _dwellProgress.value = update.progress
        }
    }

    private fun dispatchDelta(dx: Int, dy: Int, nowMs: Long) {
        if (dx != 0 || dy != 0) {
            if (abs(dx) + abs(dy) >= 2) nudgeVertical = abs(dy) > abs(dx)
            pendingDx = (pendingDx + dx).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            pendingDy = (pendingDy + dy).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        }

        val nudgeSteps = if (!previewing) pendingNudge else 0
        if (nudgeSteps != 0) {
            pendingNudge = 0
            val delta = nudgeSteps * NUDGE_PX
            if (nudgeVertical) {
                pendingDy = (pendingDy + delta).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            } else {
                pendingDx = (pendingDx + delta).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            }
        }

        if (nowMs - lastSendMs < SEND_INTERVAL_MS) return
        if (pendingDx == 0 && pendingDy == 0) return
        lastSendMs = nowMs
        if (sendPacket(PcPacket.mouse(pendingDx, pendingDy))) {
            pendingDx = 0
            pendingDy = 0
        } else {
            pendingDx = 0
            pendingDy = 0
        }
    }

    private fun publishPreviewValue(nowMs: Long) {
        if (nowMs - lastPreviewMs < PREVIEW_INTERVAL_MS) return
        lastPreviewMs = nowMs
        _preview.value = PointerPreview(x = previewX, y = previewY)
    }

    private fun publishCalibration(wizard: WristCalibrationWizard, nowMs: Long) {
        if (nowMs - lastUiMs < UI_INTERVAL_MS) return
        lastUiMs = nowMs
        val stable = wizard.isStable(nowMs)
        _calibrationUi.update { state ->
            state?.copy(
                stability = wizard.stability(nowMs),
                captured = wizard.capturedSteps,
                message = if (stable) null else state.message,
            )
        }
    }

    private fun handleCalibration(event: WristCalibEvent) {
        when (event) {
            is WristCalibEvent.Step -> {
                _calibrationUi.update { state ->
                    (state ?: CalibrationUiState(
                        mode = CalibrationMode.FULL,
                        step = event.step,
                        stability = 0f,
                        captured = emptySet(),
                        previewing = false,
                    )).copy(
                        step = event.step,
                        stability = 0f,
                        captured = wizard?.capturedSteps ?: emptySet(),
                        previewing = false,
                        message = null,
                    )
                }
                mainHandler.post { onCalibration(event) }
            }
            is WristCalibEvent.Done -> {
                val mode = _calibrationUi.value?.mode ?: CalibrationMode.FULL
                applyProfileToMapper(event.profile)
                previewing = true
                prevQuat = null
                pendingDx = 0
                pendingDy = 0
                previewX = 0.5f
                previewY = 0.5f
                lastSendMs = 0L
                lastPreviewMs = 0L
                _preview.value = PointerPreview(0.5f, 0.5f)
                _calibrationUi.update { state ->
                    (state ?: CalibrationUiState(
                        mode = mode,
                        step = WristCalibStep.TOP,
                        stability = 1f,
                        captured = emptySet(),
                        previewing = true,
                    )).copy(
                        previewing = true,
                        stability = 1f,
                        captured = wizard?.capturedSteps ?: emptySet(),
                        message = null,
                    )
                }
                mainHandler.post { onCalibration(event) }
            }
            is WristCalibEvent.Unstable -> {
                _calibrationUi.update { it?.copy(message = event.message) }
            }
            is WristCalibEvent.Failed -> {
                wizard = null
                wizardCommand = null
                previewing = false
                previousProfile?.let { applyProfileToMapper(it) }
                previousProfile = null
                prevQuat = null
                _calibrationUi.value = null
                _preview.value = null
                mainHandler.post { onCalibration(event) }
            }
        }
    }

    private fun sendPacket(packet: ByteArray): Boolean {
        val sent = send(packet)
        if (sent) {
            sendErrorShown = false
        } else if (!sendErrorShown) {
            sendErrorShown = true
            mainHandler.post(onError)
        }
        return sent
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private companion object {
        const val SENSOR_PERIOD_US = 15_000
        const val SEND_INTERVAL_MS = 16L
        const val PREVIEW_INTERVAL_MS = 33L
        const val UI_INTERVAL_MS = 80L
        const val CLICK_GRACE_MS = 450L
        const val NUDGE_PX = 3
        const val MAX_PENDING_NUDGE = 8
    }
}
