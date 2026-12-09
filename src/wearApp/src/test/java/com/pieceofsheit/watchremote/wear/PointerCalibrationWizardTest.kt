package com.pieceofsheit.watchremote.wear

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PointerCalibrationWizardTest {
    @Test fun fullSetupFitsCornersAndReachesEveryEdge() {
        val driver = Driver()
        driver.hold(0f, 0f, samples = 60)
        assertEquals(CalibrationStep.TOP_LEFT, driver.captureStep())
        driver.hold(-18f, 10f)
        assertEquals(CalibrationStep.TOP_RIGHT, driver.captureStep())
        driver.hold(16f, 11f)
        assertEquals(CalibrationStep.BOTTOM_RIGHT, driver.captureStep())
        driver.hold(20f, -7f)
        assertEquals(CalibrationStep.BOTTOM_LEFT, driver.captureStep())
        driver.hold(-22f, -6f)
        val done = driver.capture() as PointerCalibrationEvent.Done
        val calibration = done.result.calibration

        assertTrue(calibration.hasCornerMap)
        assertTrue(calibration.yawNoiseRad > 0f)
        assertTrue(abs(done.result.neutral.y - 1f) < 0.01f)

        val pointer = AbsolutePointer(calibration)
        assertTrue(pointer.reanchor(done.result.neutral))
        assertNear(0 to 0, pointer.settle(driver.pose(-18f, 10f)))
        assertNear(65535 to 0, pointer.settle(driver.pose(16f, 11f)))
        assertNear(65535 to 65535, pointer.settle(driver.pose(20f, -7f)))
        assertNear(0 to 65535, pointer.settle(driver.pose(-22f, -6f)))
        assertNear(32768 to 32768, pointer.settle(driver.pose(0f, 0f)))
    }

    @Test fun quickTuneKeepsTheSavedCornerMapAndReMeasuresNoise() {
        val corners = CornerMap(
            tlYaw = Math.toRadians(-16.0).toFloat(),
            tlPitch = Math.toRadians(9.0).toFloat(),
            trYaw = Math.toRadians(17.0).toFloat(),
            trPitch = Math.toRadians(10.0).toFloat(),
            brYaw = Math.toRadians(18.0).toFloat(),
            brPitch = Math.toRadians(-8.0).toFloat(),
            blYaw = Math.toRadians(-15.0).toFloat(),
            blPitch = Math.toRadians(-9.0).toFloat(),
        )
        val existing = PointerCalibration.sanitized(
            corners = corners,
            yawNoiseRad = 0.002f,
            pitchNoiseRad = 0.003f,
        )
        val driver = Driver(mode = CalibrationMode.QUICK, existing = existing)
        driver.hold(0f, 0f, samples = 80)
        val done = driver.capture() as PointerCalibrationEvent.Done

        assertEquals(corners, done.result.calibration.corners)
        assertTrue(done.result.calibration.yawNoiseRad > 0f)
        assertEquals(CalibrationStep.CENTRE, driver.wizard.currentStep)
    }

    @Test fun unstablePoseNeverAdvances() {
        val driver = Driver()
        // Jitter inside the capture window: the stability gate must refuse it.
        repeat(30) { index ->
            val sign = if (index % 2 == 0) 1f else -1f
            driver.hold(sign * 1.4f, sign * 1.0f, samples = 1)
        }
        val event = driver.capture()
        assertTrue(event is PointerCalibrationEvent.Unstable)
        assertEquals(CalibrationStep.CENTRE, driver.wizard.currentStep)
        assertFalse(driver.wizard.isStable(driver.now))
    }

    @Test fun captureIgnoresTheTapJolt() {
        val driver = Driver()
        driver.hold(0f, 0f, samples = 60)
        // Four samples at 20 ms are the finger hitting the screen; the 80 ms
        // tap guard must keep them out of the captured pose.
        driver.hold(30f, 20f, samples = 4)
        val event = driver.capture()
        assertTrue(event is PointerCalibrationEvent.Step)
        assertEquals(CalibrationStep.TOP_LEFT, driver.wizard.currentStep)
        assertTrue(driver.wizard.capturedSteps.contains(CalibrationStep.CENTRE))
    }

    @Test fun userCanGoBackAndRedoOneStep() {
        val driver = Driver()
        driver.hold(0f, 0f, samples = 60)
        driver.captureStep()
        driver.hold(-18f, 10f)
        driver.captureStep()
        assertEquals(CalibrationStep.TOP_RIGHT, driver.wizard.currentStep)

        assertEquals(CalibrationStep.TOP_LEFT, driver.wizard.back())
        assertEquals(CalibrationStep.TOP_LEFT, driver.wizard.currentStep)

        driver.hold(-19f, 9f)
        assertEquals(CalibrationStep.TOP_RIGHT, driver.captureStep())
    }

    @Test fun reeditOneCornerRebuildsWithoutWalkingTheRest() {
        val driver = Driver()
        driver.completeFull()
        assertTrue(driver.wizard.reedit(CalibrationStep.TOP_RIGHT))
        driver.hold(19f, 12f)
        val done = driver.capture() as PointerCalibrationEvent.Done
        assertEquals(CalibrationStep.TOP_RIGHT, driver.wizard.currentStep)
        assertTrue(done.result.calibration.hasCornerMap)
    }

    @Test fun tinyCornersAreRejected() {
        val driver = Driver()
        driver.hold(0f, 0f, samples = 60)
        driver.captureStep()
        driver.hold(-1f, 0.5f)
        driver.captureStep()
        driver.hold(1f, 0.5f)
        driver.captureStep()
        driver.hold(1f, -0.5f)
        driver.captureStep()
        driver.hold(-1f, -0.5f)
        val event = driver.capture()
        assertTrue(event is PointerCalibrationEvent.Failed)
    }

    private class Driver(
        mode: CalibrationMode = CalibrationMode.FULL,
        existing: PointerCalibration = PointerCalibration(),
    ) {
        var now = 1_000L
        val wizard = PointerCalibrationWizard(mode = mode, existing = existing)

        fun hold(yawDeg: Float, pitchDeg: Float, samples: Int = 40) {
            repeat(samples) {
                wizard.onSample(pose(yawDeg, pitchDeg), now)
                now += 20L
            }
        }

        fun capture(): PointerCalibrationEvent? {
            val event = wizard.capture(now)
            now += 20L
            return event
        }

        fun captureStep(): CalibrationStep? {
            val event = capture() as? PointerCalibrationEvent.Step
            return event?.step
        }

        fun completeFull() {
            hold(0f, 0f, samples = 60)
            captureStep()
            hold(-18f, 10f)
            captureStep()
            hold(16f, 11f)
            captureStep()
            hold(20f, -7f)
            captureStep()
            hold(-22f, -6f)
            assertNotNull(capture() as? PointerCalibrationEvent.Done)
        }

        fun pose(yawDeg: Float, pitchDeg: Float): Vec3 {
            val yaw = Math.toRadians(yawDeg.toDouble()).toFloat()
            val pitch = Math.toRadians(pitchDeg.toDouble()).toFloat()
            return Vec3(
                x = sin(yaw) * cos(pitch),
                y = cos(yaw) * cos(pitch),
                z = sin(pitch),
            )
        }
    }

    private fun AbsolutePointer.settle(pose: Vec3): Pair<Int, Int> {
        var result: Pair<Int, Int>? = null
        repeat(240) { result = update(pose, 20L) }
        return result ?: error("pointer was not anchored")
    }

    private fun assertNear(expected: Pair<Int, Int>, actual: Pair<Int, Int>) {
        assertEquals(expected.first.toFloat(), actual.first.toFloat(), 2f)
        assertEquals(expected.second.toFloat(), actual.second.toFloat(), 2f)
    }
}
