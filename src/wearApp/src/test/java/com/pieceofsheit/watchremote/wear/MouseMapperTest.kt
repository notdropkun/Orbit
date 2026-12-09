package com.pieceofsheit.watchremote.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MouseMapperTest {
    @Test
    fun deadZoneStopsDrift() {
        val mapper = MouseMapper()
        assertEquals(0 to 0, mapper.onAngularVelocity(0.01f, -0.01f, 10))
    }

    @Test
    fun accumulatesFractionalMovement() {
        val mapper = MouseMapper(Sensitivity.NORMAL)
        val first = mapper.onAngularVelocity(-0.1f, 0f, 10)
        var total = first.first
        repeat(3) { total += mapper.onAngularVelocity(-0.1f, 0f, 10).first }
        assertEquals(0, first.first)
        assertEquals(1, total)
    }

    @Test
    fun fastIsLargerThanSlow() {
        val slow = MouseMapper(Sensitivity.SLOW)
        val fast = MouseMapper(Sensitivity.FAST)
        var slowTotal = 0
        var fastTotal = 0
        repeat(20) {
            slowTotal += slow.onAngularVelocity(-0.5f, 0f, 10).first
            fastTotal += fast.onAngularVelocity(-0.5f, 0f, 10).first
        }
        assertTrue(fastTotal > slowTotal)
    }

    @Test
    fun horizontalYawMovesRight() {
        val (dx, dy) = MouseMapper().onAngularVelocity(-1f, 0f, 10)
        assertTrue(dx > 0)
        assertEquals(0, dy)
    }

    @Test
    fun pitchUpMovesCursorUp() {
        val (dx, dy) = MouseMapper().onAngularVelocity(0f, 1f, 10)
        assertEquals(0, dx)
        assertTrue(dy < 0)
    }

    @Test
    fun precisionReducesTheSameMovement() {
        val normal = MouseMapper(Sensitivity.NORMAL)
        val fine = MouseMapper(Sensitivity.NORMAL).apply { precision = true }
        var normalTotal = 0
        var fineTotal = 0
        repeat(30) {
            normalTotal += normal.onAngularVelocity(-0.6f, 0f, 10).first
            fineTotal += fine.onAngularVelocity(-0.6f, 0f, 10).first
        }
        assertTrue(fineTotal < normalTotal)
        assertTrue(fineTotal > 0)
    }

    @Test
    fun clampsExtremeRatesWithoutOverflow() {
        val extreme = MouseMapper(Sensitivity.FAST).onAngularVelocity(-1000f, 0f, 100)
        val maxRate = MouseMapper(Sensitivity.FAST).onAngularVelocity(-7f, 0f, 100)
        assertEquals(maxRate, extreme)
        assertTrue(extreme.first in 1..Short.MAX_VALUE)
    }

    @Test
    fun resetClearsFilter() {
        val mapper = MouseMapper()
        repeat(5) { mapper.onAngularVelocity(-1f, 0f, 10) }
        mapper.reset()
        assertEquals(0 to 0, mapper.onAngularVelocity(0.01f, -0.01f, 10))
    }
}
