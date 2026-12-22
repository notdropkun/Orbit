package com.pieceofsheit.watchremote.wear

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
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
    val absolute: Boolean = false,
    val absoluteStep: CalibrationStep = CalibrationStep.CENTRE,
    val absoluteCaptured: Set<CalibrationStep> = emptySet(),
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
    private val absolute: Boolean = false,
    private val onAbsoluteCalibration: (PointerCalibrationEvent) -> Unit = {},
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
    private val absoluteStore = if (absolute) AirMouseCalibrationStore(context) else null
    private val absolutePointer = AbsolutePointer(
        absoluteStore?.load() ?: PointerCalibration(),
    )
    private var profile = calibrationStore.load().sanitized()
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val rotation = FloatArray(9)
    private val quatBuf = FloatArray(4)

    @Volatile
    private var sensitivityLevel = Sensitivity.NORMAL

    @Volatile
    private var absoluteWizard: PointerCalibrationWizard? = null
    private var absolutePrevious: PointerCalibration? = null

    private sealed interface AbsoluteWizardCommand {
        data object Capture : AbsoluteWizardCommand
        data object Back : AbsoluteWizardCommand
        data class Reedit(val step: CalibrationStep) : AbsoluteWizardCommand
    }

    @Volatile
    private var absoluteWizardCommand: AbsoluteWizardCommand? = null

    private var hasPendingAbs = false
    private var pendingAbsU = -1
    private var pendingAbsV = -1
    private var lastSentAbsU = -1
    private var lastSentAbsV = -1

    private val _calibrationUi = MutableStateFlow<CalibrationUiState?>(null)
    val calibrationUi: StateFlow<CalibrationUiState?> = _calibrationUi.asStateFlow()

    private val _preview = MutableStateFlow<PointerPreview?>(null)
    val preview: StateFlow<PointerPreview?> = _preview.asStateFlow()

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

    fun start() {
        if (running) return
        if (absolute && rotationSensor == null) {
            onError()
            return
        }
        val sensor = activeSensor ?: run {
            onError()
            return
        }
        running = true
        frozen = false
        wizard = null
        wizardCommand = null
        absoluteWizard = null
        absoluteWizardCommand = null
        absolutePrevious = null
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
        clearPendingAbsolute()
        lastSentAbsU = -1
        lastSentAbsV = -1
        if (absolute) {
            absolutePointer.setCalibration(absoluteStore!!.load())
            absolutePointer.rangeScale = Sensitivity.rangeScale(sensitivityLevel)
            absolutePointer.clearAnchor()
        }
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
        wizard = null
        wizardCommand = null
        absoluteWizard = null
        absoluteWizardCommand = null
        absolutePrevious = null
        previewing = false
        previousProfile = null
        prevQuat = null
        lastHorizonRight = null
        pendingDx = 0
        pendingDy = 0
        clearPendingAbsolute()
        lastSentAbsU = -1
        lastSentAbsV = -1
        _calibrationUi.value = null
        _preview.value = null
        sensorManager.unregisterListener(this)
        handler?.removeCallbacksAndMessages(null)
        handler = null
        thread?.quitSafely()
        thread = null
    }

    fun setSensitivity(level: Int) {
        val clamped = Sensitivity.clamp(level)
        sensitivityLevel = clamped
        mapper.sensitivity = clamped
        absolutePointer.rangeScale = Sensitivity.rangeScale(clamped)
    }

    /** Pause cursor output cleanly before a touch click or keyboard entry. */
    fun freeze() {
        frozen = true
        pendingDx = 0
        pendingDy = 0
        clearPendingAbsolute()
    }

    /** Resume immediately without re-anchoring the absolute pointer frame. */
    fun resume() {
        if (!running) return
        frozen = false
        prevQuat = null
        pendingDx = 0
        pendingDy = 0
        clearPendingAbsolute()
        mapper.reset()
    }

    /** Snap the cursor to screen centre and re-anchor the wrist frame. */
    fun recenter() {
        if (!running || wizard != null || absoluteWizard != null || previewing) return
        frozen = false
        prevQuat = null
        lastHorizonRight = null
        pendingDx = 0
        pendingDy = 0
        if (absolute) {
            clearPendingAbsolute()
            absolutePointer.clearAnchor()
            lastSentAbsU = -1
            lastSentAbsV = -1
            if (sendPacket(PcPacket.mouseAbsolute(CENTRE, CENTRE))) {
                lastSentAbsU = CENTRE
                lastSentAbsV = CENTRE
            }
        } else {
            mapper.reset()
            sendPacket(PcPacket.mouseAbsolute(32768, 32768))
        }
    }

    fun click(right: Boolean = false): Boolean {
        if (wizard != null || absoluteWizard != null || previewing) return false
        return sendPacket(PcPacket.click(right))
    }

    fun button(right: Boolean = false, down: Boolean): Boolean {
        if (wizard != null || absoluteWizard != null || previewing) return false
        return sendPacket(PcPacket.mouseButton(right = right, down = down))
    }

    fun startCalibration(mode: CalibrationMode) {
        if (!running || wizard != null || absoluteWizard != null || previewing || rotationSensor == null) return
        frozen = false
        prevQuat = null
        pendingDx = 0
        pendingDy = 0
        lastPreviewMs = 0L
        lastUiMs = 0L
        previewX = 0.5f
        previewY = 0.5f
        _preview.value = null
        if (absolute) {
            absolutePrevious = absolutePointer.calibration
            val next = PointerCalibrationWizard(mode, absolutePointer.calibration)
            absoluteWizard = next
            absoluteWizardCommand = null
            clearPendingAbsolute()
            _calibrationUi.value = CalibrationUiState(
                mode = mode,
                step = WristCalibStep.CENTRE,
                stability = 0f,
                captured = emptySet(),
                previewing = false,
                absolute = true,
                absoluteStep = CalibrationStep.CENTRE,
                absoluteCaptured = emptySet(),
            )
            mainHandler.post {
                onAbsoluteCalibration(PointerCalibrationEvent.Step(CalibrationStep.CENTRE))
            }
            return
        }
        previousProfile = profile
        wizard = WristCalibrationWizard(mode, profile)
        wizardCommand = null
        mapper.reset()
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
        if (absolute) {
            if (absoluteWizard == null || previewing) return
            absoluteWizardCommand = AbsoluteWizardCommand.Capture
            return
        }
        if (wizard == null || previewing) return
        wizardCommand = WizardCommand.Capture
    }

    fun backCalibrationStep() {
        if (absolute) {
            if (absoluteWizard == null || previewing) return
            absoluteWizardCommand = AbsoluteWizardCommand.Back
            return
        }
        if (wizard == null || previewing) return
        wizardCommand = WizardCommand.Back
    }

    fun reeditCalibrationStep(step: WristCalibStep) {
        if (wizard == null || !previewing) return
        wizardCommand = WizardCommand.Reedit(step)
    }

    fun reeditCalibrationStep(step: CalibrationStep) {
        if (absoluteWizard == null || !previewing) return
        absoluteWizardCommand = AbsoluteWizardCommand.Reedit(step)
    }

    fun commitCalibration() {
        if (absolute) {
            if (absoluteWizard == null && !previewing) return
            absoluteWizard = null
            absoluteWizardCommand = null
            previewing = false
            absolutePrevious = null
            absoluteStore?.save(absolutePointer.calibration)
            clearPendingAbsolute()
            _calibrationUi.value = null
            _preview.value = null
            return
        }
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
        if (absolute) {
            if (absoluteWizard == null && !previewing) return
            absoluteWizard = null
            absoluteWizardCommand = null
            previewing = false
            absolutePrevious?.let {
                absolutePointer.setCalibration(it)
                absolutePointer.clearAnchor()
            }
            absolutePrevious = null
            lastSentAbsU = -1
            lastSentAbsV = -1
            startCalibration(mode)
            return
        }
        if (wizard == null && !previewing) return
        wizard = null
        wizardCommand = null
        previewing = false
        previousProfile?.let { applyProfileToMapper(it) }
        previousProfile = null
        startCalibration(mode)
    }

    fun cancelCalibration() {
        if (absolute) {
            if (absoluteWizard == null && !previewing) return
            absoluteWizard = null
            absoluteWizardCommand = null
            previewing = false
            absolutePrevious?.let {
                absolutePointer.setCalibration(it)
                absolutePointer.clearAnchor()
            }
            absolutePrevious = null
            prevQuat = null
            clearPendingAbsolute()
            lastSentAbsU = -1
            lastSentAbsV = -1
            _calibrationUi.value = null
            _preview.value = null
            return
        }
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

    fun absoluteProfileCalibration(slot: Int): PointerCalibration? =
        absoluteStore?.loadProfile(slot)

    fun hasCalibrationProfile(slot: Int): Boolean =
        if (absolute) absoluteStore?.hasProfile(slot) == true
        else calibrationStore.loadProfile(slot) != null

    fun profileSlotCount(): Int =
        if (absolute) AirMouseCalibrationStore.SLOT_COUNT else WristCalibrationStore.SLOT_COUNT

    fun activeProfileSlot(): Int =
        if (absolute) absoluteStore?.activeSlot() ?: 0 else calibrationStore.activeSlot()

    fun selectProfileSlot(slot: Int) {
        if (absolute) absoluteStore?.setActiveSlot(slot) else calibrationStore.setActiveSlot(slot)
    }

    fun applyProfile(slot: Int) {
        if (wizard != null || absoluteWizard != null || previewing) return
        if (absolute) {
            val loaded = absoluteStore?.loadProfile(slot) ?: return
            absoluteStore.setActiveSlot(slot)
            absolutePointer.setCalibration(loaded)
            absolutePointer.rangeScale = Sensitivity.rangeScale(sensitivityLevel)
            absolutePointer.clearAnchor()
            frozen = false
            prevQuat = null
            pendingDx = 0
            pendingDy = 0
            clearPendingAbsolute()
            lastSentAbsU = -1
            lastSentAbsV = -1
            if (sendPacket(PcPacket.mouseAbsolute(CENTRE, CENTRE))) {
                lastSentAbsU = CENTRE
                lastSentAbsV = CENTRE
            }
            return
        }
        val loaded = calibrationStore.loadProfile(slot) ?: return
        calibrationStore.setActiveSlot(slot)
        applyProfileToMapper(loaded)
        frozen = false
        prevQuat = null
        lastHorizonRight = null
        pendingDx = 0
        pendingDy = 0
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
            dispatchDelta(dx, dy, nowMs)
            return
        }

        SensorManager.getRotationMatrixFromVector(rotation, event.values)
        SensorManager.getQuaternionFromVector(quatBuf, event.values)
        val currQuat = MotionMath.fromSensorQuat(quatBuf) ?: return
        if (absolute) {
            handleAbsoluteSensor(rotation, currQuat, nowMs, dtMs)
            return
        }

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

        val (dx, dy) = mapper.onAngularVelocity(horizontal, vertical, dtMs)
        if (previewing) {
            previewX = (previewX + dx / 1100f).coerceIn(0f, 1f)
            previewY = (previewY + dy / 680f).coerceIn(0f, 1f)
            publishPreviewValue(nowMs)
        }
        dispatchDelta(dx, dy, nowMs)
    }

    private fun dispatchDelta(dx: Int, dy: Int, nowMs: Long) {
        if (dx != 0 || dy != 0) {
            pendingDx = (pendingDx + dx).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            pendingDy = (pendingDy + dy).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        }

        if (nowMs - lastSendMs < SEND_INTERVAL_MS) return
        if (pendingDx == 0 && pendingDy == 0) return
        lastSendMs = nowMs
        sendPacket(PcPacket.mouse(pendingDx, pendingDy))
        pendingDx = 0
        pendingDy = 0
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

    private fun clearPendingAbsolute() {
        hasPendingAbs = false
        pendingAbsU = -1
        pendingAbsV = -1
    }

    private fun handleAbsoluteSensor(
        rotation: FloatArray,
        currQuat: Quat,
        nowMs: Long,
        dtMs: Long,
    ) {
        val activeWizard = absoluteWizard
        if (activeWizard != null) {
            val point = PointerGeometry.pointer(rotation)
            if (point != null) activeWizard.onSample(point, nowMs)
            val command = absoluteWizardCommand
            if (command != null) {
                absoluteWizardCommand = null
                when (command) {
                    AbsoluteWizardCommand.Capture -> {
                        val result = activeWizard.capture(nowMs)
                        if (result != null) handleAbsoluteCalibration(result)
                    }
                    AbsoluteWizardCommand.Back -> {
                        val previous = activeWizard.back()
                        if (previous != null) {
                            _calibrationUi.update {
                                it?.copy(
                                    absoluteStep = previous,
                                    absoluteCaptured = activeWizard.capturedSteps,
                                    message = "Recapture ${previous.short}",
                                )
                            }
                            mainHandler.post {
                                onAbsoluteCalibration(PointerCalibrationEvent.Step(previous))
                            }
                        }
                    }
                    is AbsoluteWizardCommand.Reedit -> {
                        if (activeWizard.reedit(command.step)) {
                            previewing = false
                            prevQuat = null
                            clearPendingAbsolute()
                            _calibrationUi.update {
                                it?.copy(
                                    absoluteStep = command.step,
                                    absoluteCaptured = activeWizard.capturedSteps,
                                    previewing = false,
                                    message = "Recapture ${command.step.short}",
                                )
                            }
                            mainHandler.post {
                                onAbsoluteCalibration(PointerCalibrationEvent.Step(command.step))
                            }
                        }
                    }
                }
            }
            if (!previewing) {
                publishAbsoluteCalibration(activeWizard, nowMs)
                prevQuat = currQuat
                return
            }
        }
        if (frozen) {
            prevQuat = currQuat
            return
        }

        val pointer = PointerGeometry.pointer(rotation)
        if (pointer == null) {
            prevQuat = currQuat
            return
        }
        prevQuat = currQuat
        if (!absolutePointer.anchored) {
            if (!absolutePointer.reanchor(pointer)) return
            clearPendingAbsolute()
        }

        val (u, v) = absolutePointer.update(pointer, dtMs) ?: return
        if (previewing) {
            previewX = (u / 65535f).coerceIn(0f, 1f)
            previewY = (v / 65535f).coerceIn(0f, 1f)
            publishPreviewValue(nowMs)
        }
        dispatchAbsolute(u, v, nowMs)
    }

    private fun dispatchAbsolute(u: Int, v: Int, nowMs: Long) {
        pendingAbsU = u
        pendingAbsV = v
        hasPendingAbs = true
        if (nowMs - lastSendMs < SEND_INTERVAL_MS) return
        if (lastSentAbsU == pendingAbsU && lastSentAbsV == pendingAbsV) {
            hasPendingAbs = false
            return
        }
        lastSendMs = nowMs
        val targetU = pendingAbsU
        val targetV = pendingAbsV
        hasPendingAbs = false
        if (sendPacket(PcPacket.mouseAbsolute(targetU, targetV))) {
            lastSentAbsU = targetU
            lastSentAbsV = targetV
        }
    }

    private fun publishAbsoluteCalibration(wizard: PointerCalibrationWizard, nowMs: Long) {
        if (nowMs - lastUiMs < UI_INTERVAL_MS) return
        lastUiMs = nowMs
        val stable = wizard.isStable(nowMs)
        _calibrationUi.update { state ->
            state?.copy(
                stability = wizard.stability(nowMs),
                absoluteCaptured = wizard.capturedSteps,
                message = if (stable) null else state.message,
            )
        }
    }

    private fun handleAbsoluteCalibration(event: PointerCalibrationEvent) {
        when (event) {
            is PointerCalibrationEvent.Step -> {
                _calibrationUi.update { state ->
                    (state ?: CalibrationUiState(
                        mode = CalibrationMode.FULL,
                        step = WristCalibStep.CENTRE,
                        stability = 0f,
                        captured = emptySet(),
                        previewing = false,
                        absolute = true,
                    )).copy(
                        absoluteStep = event.step,
                        stability = 0f,
                        absoluteCaptured = absoluteWizard?.capturedSteps ?: emptySet(),
                        previewing = false,
                        message = null,
                    )
                }
                mainHandler.post { onAbsoluteCalibration(event) }
            }
            is PointerCalibrationEvent.Done -> {
                val result = event.result
                absolutePointer.setCalibration(result.calibration)
                absolutePointer.rangeScale = Sensitivity.rangeScale(sensitivityLevel)
                absolutePointer.reanchor(result.neutral)
                previewing = true
                prevQuat = null
                clearPendingAbsolute()
                lastSentAbsU = -1
                lastSentAbsV = -1
                lastSendMs = 0L
                lastPreviewMs = 0L
                previewX = 0.5f
                previewY = 0.5f
                _preview.value = PointerPreview(0.5f, 0.5f)
                _calibrationUi.update { state ->
                    (state ?: CalibrationUiState(
                        mode = CalibrationMode.FULL,
                        step = WristCalibStep.CENTRE,
                        stability = 0f,
                        captured = emptySet(),
                        previewing = true,
                        absolute = true,
                    )).copy(
                        absolute = true,
                        previewing = true,
                        stability = 1f,
                        absoluteCaptured = absoluteWizard?.capturedSteps ?: emptySet(),
                        message = null,
                    )
                }
                mainHandler.post { onAbsoluteCalibration(event) }
            }
            is PointerCalibrationEvent.Unstable -> {
                val message = if (event.spreadDeg.isFinite()) {
                    "Hold still (%.1f° off)".format(event.spreadDeg)
                } else {
                    "Hold still, then tap Capture"
                }
                _calibrationUi.update { it?.copy(message = message) }
            }
            is PointerCalibrationEvent.Failed -> {
                absoluteWizard = null
                absoluteWizardCommand = null
                previewing = false
                absolutePrevious?.let {
                    absolutePointer.setCalibration(it)
                    absolutePointer.rangeScale = Sensitivity.rangeScale(sensitivityLevel)
                }
                absolutePrevious = null
                absolutePointer.clearAnchor()
                prevQuat = null
                clearPendingAbsolute()
                lastSentAbsU = -1
                lastSentAbsV = -1
                _calibrationUi.value = null
                _preview.value = null
                mainHandler.post { onAbsoluteCalibration(event) }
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
        const val CENTRE = 32768
    }
}
