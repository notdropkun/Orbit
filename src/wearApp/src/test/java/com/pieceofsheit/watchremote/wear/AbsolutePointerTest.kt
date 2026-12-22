package com.pieceofsheit.watchremote.wear

import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AbsolutePointerTest {
    @Test fun neutralPoseIsScreenCentre() {
        val pointer = AbsolutePointer(PointerCalibration())
        assertTrue(pointer.reanchor(pose(0f, 0f)))
        assertEquals(32768 to 32768, pointer.update(pose(0f, 0f), 20L))
    }

    @Test fun calibratedEdgesReachTheCorners() {
        val pointer = AbsolutePointer(PointerCalibration())
        assertTrue(pointer.reanchor(pose(0f, 0f)))
        assertNear(65535 to 32768, settle(pointer, pose(16f, 0f)))
        assertNear(0 to 32768, settle(pointer, pose(-16f, 0f)))
        assertNear(32768 to 0, settle(pointer, pose(0f, 9f)))
        assertNear(32768 to 65535, settle(pointer, pose(0f, -9f)))
    }

    @Test fun centreKeepsFineControlButIsNotSluggish() {
        val pointer = AbsolutePointer(PointerCalibration())
        assertTrue(pointer.reanchor(pose(0f, 0f)))
        // Half the calibrated range must move the cursor less than half the
        // screen (precision near the centre) but clearly more than a quarter.
        val (u, _) = settle(pointer, pose(8f, 0f))
        val linear = 32768 + 16384
        assertTrue("u=$u should be below linear $linear", u < linear)
        assertTrue("u=$u should still move", u > 40000)
    }

    @Test fun smallNoiseDoesNotMoveTheCursor() {
        val pointer = AbsolutePointer(PointerCalibration(yawNoiseRad = 0.003f))
        assertTrue(pointer.reanchor(pose(0f, 0f)))
        // A third of the deadband is ordinary sensor noise and must be ignored.
        assertEquals(32768 to 32768, settle(pointer, pose(0.05f, 0f)))
    }

    @Test fun stillHoldStopsOffCentreShimmer() {
        val pointer = AbsolutePointer(PointerCalibration(yawNoiseRad = 0.0004f))
        assertTrue(pointer.reanchor(pose(0f, 0f)))
        val settled = settle(pointer, pose(8f, 0f))
        // A tiny tremor stays under the 3 px hold window once the hand is still.
        var held: Pair<Int, Int>? = null
        repeat(80) { index ->
            val tremor = if (index % 2 == 0) 0.01f else -0.01f
            held = pointer.update(pose(8f + tremor, 0f), 20L)
        }
        assertNotNull(held)
        assertNear(settled, held!!)
    }

    @Test fun mirroredCalibrationFlipsDirection() {
        val pointer = AbsolutePointer(
            PointerCalibration(yawSign = -1f, pitchSign = -1f),
        )
        assertTrue(pointer.reanchor(pose(0f, 0f)))
        assertNear(0 to 65535, settle(pointer, pose(16f, 9f)))
    }

    @Test fun asymmetricRangesReachBothEdges() {
        val pointer = AbsolutePointer(
            PointerCalibration(
                yawPositiveRangeRad = Math.toRadians(20.0).toFloat(),
                yawNegativeRangeRad = Math.toRadians(28.0).toFloat(),
            ),
        )
        assertTrue(pointer.reanchor(pose(0f, 0f)))
        assertNear(65535 to 32768, settle(pointer, pose(20f, 0f)))
        assertNear(0 to 32768, settle(pointer, pose(-28f, 0f)))
    }

    @Test fun cornerMapReachesEveryCapturedCornerExactly() {
        val map = cornerMap(
            tl = -21f to 7f,
            tr = 17f to 10f,
            br = 20f to -6f,
            bl = -19f to -8f,
        )
        val pointer = AbsolutePointer(
            PointerCalibration(
                corners = map,
                yawNoiseRad = 0.0004f,
                pitchNoiseRad = 0.0004f,
            ),
        )
        assertTrue(pointer.reanchor(pose(0f, 0f)))
        assertNear(0 to 0, settle(pointer, pose(-21f, 7f)))
        assertNear(65535 to 0, settle(pointer, pose(17f, 10f)))
        assertNear(65535 to 65535, settle(pointer, pose(20f, -6f)))
        assertNear(0 to 65535, settle(pointer, pose(-19f, -8f)))
        assertEquals(32768 to 32768, settle(pointer, pose(0f, 0f)))
    }

    @Test fun cornerMapFollowsARotatedWristPath() {
        // The whole corner pattern is rotated 10 degrees in the yaw/pitch plane,
        // as happens when the watch sits at an angle on the wrist. A global
        // yaw/pitch range cannot follow this without shortening a corner.
        val angle = Math.toRadians(10.0).toFloat()
        val c = cos(angle)
        val s = sin(angle)
        fun rotate(yawDeg: Float, pitchDeg: Float): Pair<Float, Float> {
            val y = Math.toRadians(yawDeg.toDouble()).toFloat()
            val p = Math.toRadians(pitchDeg.toDouble()).toFloat()
            return (y * c - p * s) to (y * s + p * c)
        }
        val tl = rotate(-16f, 9f)
        val tr = rotate(16f, 9f)
        val br = rotate(16f, -9f)
        val bl = rotate(-16f, -9f)
        val map = cornerMapDegrees(tl, tr, br, bl)
        val pointer = AbsolutePointer(
            PointerCalibration(
                corners = map,
                yawNoiseRad = 0.0004f,
                pitchNoiseRad = 0.0004f,
            ),
        )
        assertTrue(pointer.reanchor(pose(0f, 0f)))
        assertNear(0 to 0, settle(pointer, anglePose(tl)))
        assertNear(65535 to 0, settle(pointer, anglePose(tr)))
        assertNear(65535 to 65535, settle(pointer, anglePose(br)))
        assertNear(0 to 65535, settle(pointer, anglePose(bl)))
    }

    @Test fun cornerMapIsIgnoredWhenTheCornersDoNotSurroundTheCentre() {
        // Right corners captured below the horizon: the map is invalid and the
        // save layer must keep the legacy range mapping instead.
        val bad = CornerMap(
            tlYaw = rad(-16f), tlPitch = rad(9f),
            trYaw = rad(16f), trPitch = rad(-1f),
            brYaw = rad(18f), brPitch = rad(-9f),
            blYaw = rad(-18f), blPitch = rad(-9f),
        )
        val calibration = PointerCalibration.sanitized(corners = bad)
        assertTrue(!calibration.hasCornerMap)

        val pointer = AbsolutePointer(calibration)
        assertTrue(pointer.reanchor(pose(0f, 0f)))
        // Falls back to the range mapping and still reaches the right edge.
        assertNear(65535 to 32768, settle(pointer, pose(16f, 0f)))
    }

    @Test fun rangeScaleChangesReach() {
        val pointer = AbsolutePointer(PointerCalibration())
        assertTrue(pointer.reanchor(pose(0f, 0f)))
        pointer.rangeScale = 0.5f
        // A narrower effective range saturates sooner.
        assertNear(65535 to 32768, settle(pointer, pose(8f, 0f)))
        pointer.rangeScale = 2f
        val (u, _) = settle(pointer, pose(8f, 0f))
        assertTrue("wider range should not saturate, u=$u", u in 33000..39000)
    }

    @Test fun rollDoesNotMoveTheCursor() {
        val pointer = AbsolutePointer(PointerCalibration())
        assertTrue(pointer.reanchor(Vec3(0f, 1f, 0f)))
        assertEquals(32768 to 32768, pointer.update(Vec3(0f, 1f, 0f), 20L))
    }

    @Test fun clearAnchorDropsTheFrameUntilReanchored() {
        val pointer = AbsolutePointer(PointerCalibration())
        assertTrue(pointer.reanchor(pose(0f, 0f)))
        assertNear(0 to 32768, settle(pointer, pose(-16f, 0f)))

        pointer.clearAnchor()
        assertFalse(pointer.anchored)
        assertNull(pointer.update(pose(0f, 0f), 20L))

        assertTrue(pointer.reanchor(pose(0f, 0f)))
        assertEquals(32768 to 32768, pointer.update(pose(0f, 0f), 20L))
    }

    @Test fun invalidPoseCannotAnchor() {
        val pointer = AbsolutePointer(PointerCalibration())
        assertTrue(!pointer.reanchor(Vec3(0f, 0f, 1f)))
    }

    private fun assertNear(expected: Pair<Int, Int>, actual: Pair<Int, Int>) {
        // The corner nodes are stored after deadband subtraction, so a captured
        // corner lands exactly on the edge; allow two units for rounding.
        assertEquals(expected.first.toFloat(), actual.first.toFloat(), 2f)
        assertEquals(expected.second.toFloat(), actual.second.toFloat(), 2f)
    }

    private fun settle(pointer: AbsolutePointer, pose: Vec3): Pair<Int, Int> {
        var result: Pair<Int, Int>? = null
        repeat(240) { result = pointer.update(pose, 20L) }
        return result ?: error("pointer was not anchored")
    }

    private fun cornerMap(
        tl: Pair<Float, Float>,
        tr: Pair<Float, Float>,
        br: Pair<Float, Float>,
        bl: Pair<Float, Float>,
        noise: Float = 0.0004f,
    ): CornerMap = cornerMapDegrees(
        rad(tl.first) to rad(tl.second),
        rad(tr.first) to rad(tr.second),
        rad(br.first) to rad(br.second),
        rad(bl.first) to rad(bl.second),
        noise,
    )

    /**
     * Build map nodes from the raw corner angles the way the wizard does:
     * subtract the runtime deadband so a captured corner is exactly a node.
     */
    private fun cornerMapDegrees(
        tl: Pair<Float, Float>,
        tr: Pair<Float, Float>,
        br: Pair<Float, Float>,
        bl: Pair<Float, Float>,
        noise: Float = 0.0004f,
    ): CornerMap {
        val yawBand = PointerCalibration.deadbandFor(noise)
        val pitchBand = yawBand
        fun node(value: Float, band: Float): Float =
            if (value >= 0f) value - band else value + band
        return CornerMap(
            tlYaw = node(tl.first, yawBand),
            tlPitch = node(tl.second, pitchBand),
            trYaw = node(tr.first, yawBand),
            trPitch = node(tr.second, pitchBand),
            brYaw = node(br.first, yawBand),
            brPitch = node(br.second, pitchBand),
            blYaw = node(bl.first, yawBand),
            blPitch = node(bl.second, pitchBand),
        )
    }

    private fun rad(degrees: Float): Float = Math.toRadians(degrees.toDouble()).toFloat()

    private fun anglePose(angles: Pair<Float, Float>): Vec3 =
        pose(Math.toDegrees(angles.first.toDouble()).toFloat(),
            Math.toDegrees(angles.second.toDouble()).toFloat())

    private fun pose(yawDeg: Float, pitchDeg: Float): Vec3 {
        val yaw = Math.toRadians(yawDeg.toDouble()).toFloat()
        val pitch = Math.toRadians(pitchDeg.toDouble()).toFloat()
        return Vec3(
            x = sin(yaw) * cos(pitch),
            y = cos(yaw) * cos(pitch),
            z = sin(pitch),
        )
    }
}
