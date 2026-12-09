package com.pieceofsheit.watchremote.wear

import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionMathTest {
    @Test
    fun identityDeltaIsZero() {
        val (x, y, z) = MotionMath.angularVelocity(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 10)
        assertEquals(0f, x, 0.0001f)
        assertEquals(0f, y, 0.0001f)
        assertEquals(0f, z, 0.0001f)
    }

    @Test
    fun smallPitchIsAngularVelocityAboutX() {
        val angle = Math.toRadians(2.0).toFloat()
        val (x, y, z) = MotionMath.angularVelocity(
            previousX = 0f,
            previousY = 0f,
            previousZ = 0f,
            previousW = 1f,
            x = sin(angle / 2f),
            y = 0f,
            z = 0f,
            w = cos(angle / 2f),
            dtMs = 10,
        )
        assertTrue(x > 3f)
        assertEquals(0f, y, 0.0001f)
        assertEquals(0f, z, 0.0001f)
    }

    @Test
    fun deviceFrameDeltaDoesNotFollowWorldHeading() {
        // Previous orientation: 90 degrees of yaw about Z. Then pitch the device
        // 2 degrees about its own X axis. The delta must stay on X; a world-frame
        // delta would wrongly appear on Y.
        val yaw = Math.toRadians(90.0).toFloat()
        val pitch = Math.toRadians(2.0).toFloat()
        val previous = floatArrayOf(0f, 0f, sin(yaw / 2f), cos(yaw / 2f))
        val delta = floatArrayOf(sin(pitch / 2f), 0f, 0f, cos(pitch / 2f))
        val current = multiply(previous, delta)

        val (x, y, z) = MotionMath.angularVelocity(
            previousX = previous[0],
            previousY = previous[1],
            previousZ = previous[2],
            previousW = previous[3],
            x = current[0],
            y = current[1],
            z = current[2],
            w = current[3],
            dtMs = 10,
        )
        assertTrue(x > 3f)
        assertEquals(0f, y, 0.001f)
        assertEquals(0f, z, 0.001f)
    }

    private fun multiply(a: FloatArray, b: FloatArray): FloatArray = floatArrayOf(
        a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
        a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
        a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
        a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2],
    )

    @Test
    fun toWorldLeavesIdentityAlone() {
        val identity = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        val (x, y, z) = MotionMath.toWorld(0.3f, -0.4f, 0.5f, identity)
        assertEquals(0.3f, x, 0.0001f)
        assertEquals(-0.4f, y, 0.0001f)
        assertEquals(0.5f, z, 0.0001f)
    }

    @Test
    fun toWorldRotatesDeviceXIntoWorldY() {
        // +90 degrees about Z.
        val rotation = floatArrayOf(
            0f, -1f, 0f,
            1f, 0f, 0f,
            0f, 0f, 1f,
        )
        val (x, y, z) = MotionMath.toWorld(1f, 0f, 0f, rotation)
        assertEquals(0f, x, 0.0001f)
        assertEquals(1f, y, 0.0001f)
        assertEquals(0f, z, 0.0001f)
    }

    @Test
    fun twistClicksAreIgnoredWhenTheScreenFacesUp() {
        val screenUp = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        val screenForward = floatArrayOf(
            1f, 0f, 0f,
            0f, 0f, -1f,
            0f, 1f, 0f,
        )
        assertTrue(!MotionMath.clickPoseEligible(screenUp))
        assertTrue(MotionMath.clickPoseEligible(screenForward))
    }
}
