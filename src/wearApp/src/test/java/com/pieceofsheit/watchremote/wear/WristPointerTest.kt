package com.pieceofsheit.watchremote.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class WristPointerTest {
    private fun quatFromAxisAngle(ax: Float, ay: Float, az: Float, angleRad: Float): Quat {
        val len = kotlin.math.sqrt(ax * ax + ay * ay + az * az)
        val nx = ax / len
        val ny = ay / len
        val nz = az / len
        val half = angleRad * 0.5f
        val s = sin(half)
        return Quat(cos(half), nx * s, ny * s, nz * s)
    }

    @Test fun fullCalibrationLearnsCustomPitchAxisAndScales() {
        val wizard = WristCalibrationWizard(mode = CalibrationMode.FULL, captureWindowMs = 200L)
        // Watch rotated around World Z (compass heading / horizontal wrist hinge in room)
        val centre = quatFromAxisAngle(0f, 0f, 1f, 0.64f)
        // Feed stable centre samples for 500ms
        var t = 1_000L
        repeat(20) {
            wizard.onSample(centre, t)
            t += 25L
        }
        assertTrue(wizard.isStable(t))
        val afterCentre = wizard.capture(t)
        assertEquals(WristCalibEvent.Step(WristCalibStep.RIGHT), afterCentre)

        // Rotate 28 deg around World Z for Right pose
        t += 500L
        val yaw = Math.toRadians(28.0).toFloat()
        val right = (quatFromAxisAngle(0f, 0f, 1f, -yaw) * centre).normalized()!!
        repeat(20) {
            wizard.onSample(right, t)
            t += 25L
        }
        assertEquals(WristCalibEvent.Step(WristCalibStep.TOP), wizard.capture(t))

        // Rotate 22 deg around watch diagonal axis (e.g. angled forearm) for Top pose
        t += 500L
        val tilt = Math.toRadians(22.0).toFloat()
        val top = (centre * quatFromAxisAngle(0.8f, 0.6f, 0f, tilt)).normalized()!!
        repeat(20) {
            wizard.onSample(top, t)
            t += 25L
        }
        val done = wizard.capture(t) as? WristCalibEvent.Done
        assertNotNull(done)
        val profile = done!!.profile
        assertTrue(profile.hasPitchAxis)
        assertEquals(0.8f, abs(profile.pitchAxisX), 0.05f)
        assertEquals(0.6f, abs(profile.pitchAxisY), 0.05f)
        assertTrue(profile.horizontalScale in 0.6f..2.0f)
        assertTrue(profile.verticalScale in 0.6f..2.2f)
    }

    @Test fun fullCalibrationOrthogonalizesPitchAxisAgainstGravity() {
        val wizard = WristCalibrationWizard(mode = CalibrationMode.FULL, captureWindowMs = 200L)
        val centre = quatFromAxisAngle(1f, 0f, 0f, 0.35f)
        var t = 1_000L
        repeat(20) { wizard.onSample(centre, t); t += 25L }
        assertEquals(WristCalibEvent.Step(WristCalibStep.RIGHT), wizard.capture(t))

        t += 500L
        val right = (quatFromAxisAngle(0f, 0f, 1f, -0.45f) * centre).normalized()!!
        repeat(20) { wizard.onSample(right, t); t += 25L }
        assertEquals(WristCalibEvent.Step(WristCalibStep.TOP), wizard.capture(t))

        t += 500L
        val top = (centre * quatFromAxisAngle(0.8f, 0.6f, 0f, 0.38f)).normalized()!!
        repeat(20) { wizard.onSample(top, t); t += 25L }
        val profile = (wizard.capture(t) as WristCalibEvent.Done).profile
        val gx = 2f * (centre.x * centre.z - centre.w * centre.y)
        val gy = 2f * (centre.y * centre.z + centre.w * centre.x)
        val gz = 1f - 2f * (centre.x * centre.x + centre.y * centre.y)
        val dotGravity = profile.pitchAxisX * gx + profile.pitchAxisY * gy + profile.pitchAxisZ * gz
        assertEquals(0f, dotGravity, 0.02f)
    }

    @Test fun unstableSamplesBlockCaptureUntilSteady() {
        val wizard = WristCalibrationWizard(mode = CalibrationMode.QUICK, captureWindowMs = 200L)
        var t = 1_000L
        repeat(15) { i ->
            val wobble = quatFromAxisAngle(0f, 0f, 1f, if (i % 2 == 0) 0f else 0.14f)
            wizard.onSample(wobble, t)
            t += 25L
        }
        assertFalse(wizard.isStable(t))
        assertTrue(wizard.capture(t) is WristCalibEvent.Unstable)
    }

    @Test fun horizonFrameFallsBackWhenWatchIsFlat() {
        // Identity rotation: +Z_dev = (0,0,1), +Y_dev = (0,1,0) -> -Z horizontal projection is 0
        val identity = floatArrayOf(
            1f, 0f, 0f,
            0f, 1f, 0f,
            0f, 0f, 1f,
        )
        val frame = MotionMath.horizonFrame(identity)
        assertNotNull(frame)
        val (forward, right) = frame!!
        assertEquals(0f, forward.x, 1e-4f)
        assertEquals(1f, forward.y, 1e-4f)
        assertEquals(1f, right.x, 1e-4f)
        assertEquals(0f, right.y, 1e-4f)
    }

    @Test fun mouseMapperStaysZeroBelowDeadZoneAndBoostsOnFlick() {
        val mapper = MouseMapper(Sensitivity.NORMAL)
        mapper.deadZoneRadPerSec = 0.04f
        repeat(10) {
            val (dx, dy) = mapper.onAngularVelocity(0.01f, -0.01f, 15L)
            assertEquals(0, dx)
            assertEquals(0, dy)
        }

        mapper.reset()
        var slowSum = 0
        repeat(20) {
            val (dx, _) = mapper.onAngularVelocity(-0.25f, 0f, 15L)
            slowSum += dx
        }

        mapper.reset()
        var fastSum = 0
        repeat(20) {
            val (dx, _) = mapper.onAngularVelocity(-1.5f, 0f, 15L)
            fastSum += dx
        }
        // 6x angular rate produces well over 12x pixels thanks to nonlinear acceleration.
        assertTrue("slowSum=$slowSum fastSum=$fastSum", fastSum > slowSum * 10)
    }

    @Test fun dwellDetectorRequiresMovementToArmAndFiresOnceWhenSteady() {
        val dwell = DwellDetector(holdMs = 950L, maxDriftPx = 6f, rearmMovePx = 18f, maxRateRadPerSec = 0.2f)
        var t = 1_000L
        // Resting on initial load should never click until cursor moves.
        repeat(20) {
            val res = dwell.onFrame(0, 0, 0.01f, t)
            assertFalse(res.clicked)
            assertEquals(0f, res.progress, 1e-4f)
            t += 100L
        }

        // Move 24 pixels onto a button -> arms detector.
        repeat(4) {
            val res = dwell.onFrame(6, 0, 0.4f, t)
            assertFalse(res.clicked)
            t += 15L
        }

        // Hold steady: progress builds up, then fires left click once at >= 950 ms.
        var clickedCount = 0
        var maxProg = 0f
        repeat(15) {
            val res = dwell.onFrame(0, 0, 0.01f, t)
            if (res.clicked) clickedCount++
            if (!res.clicked) maxProg = maxOf(maxProg, res.progress)
            t += 100L
        }
        assertEquals(1, clickedCount)
        assertTrue(maxProg > 0.7f)

        // Continuing to stay still must NOT spam second clicks until moving again.
        repeat(15) {
            assertFalse(dwell.onFrame(0, 0, 0.01f, t).clicked)
            t += 100L
        }
    }

    @Test fun twistRightDetectorFiresOnceOnDominantRollAndIgnoresAiming() {
        val twist = WristTwistRightDetector()
        var t = 1_000L

        // Normal rapid cursor sweep (aimRate high, rollRate low) never fires.
        repeat(20) {
            val res = twist.onFrame(rollRate = 0.6f, aimRate = 3.2f, dtMs = 15L, nowMs = t)
            assertFalse(res.clicked)
            assertFalse(res.suppressCursor)
            t += 15L
        }

        // Crisp forearm roll above 3.4 rad/s fires once and suppresses cursor during twist + return stroke.
        var triggers = 0
        var suppressed = false
        repeat(10) {
            val res = twist.onFrame(rollRate = 4.2f, aimRate = 0.5f, dtMs = 15L, nowMs = t)
            if (res.clicked) triggers++
            if (res.suppressCursor) suppressed = true
            t += 15L
        }
        assertEquals(1, triggers)
        assertTrue(suppressed)

        // Return flick immediately after must NOT trigger a second click inside cooldown.
        repeat(15) {
            val res = twist.onFrame(rollRate = -4.2f, aimRate = 0.3f, dtMs = 15L, nowMs = t)
            assertFalse(res.clicked)
            t += 15L
        }
    }
}
