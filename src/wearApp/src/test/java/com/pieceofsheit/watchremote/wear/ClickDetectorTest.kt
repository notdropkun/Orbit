package com.pieceofsheit.watchremote.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClickDetectorTest {
    @Test
    fun positiveTwistIsLeftClick() {
        val detector = ClickDetector()
        var now = 0L
        var click: ClickKind? = null
        repeat(10) {
            now += 10
            if (click == null) click = detector.onAngularVelocity(3f, 10, now)
        }
        assertEquals(ClickKind.LEFT, click)
    }

    @Test
    fun negativeTwistIsRightClick() {
        val detector = ClickDetector()
        var now = 0L
        var click: ClickKind? = null
        repeat(10) {
            now += 10
            if (click == null) click = detector.onAngularVelocity(-3f, 10, now)
        }
        assertEquals(ClickKind.RIGHT, click)
    }

    @Test
    fun slowRotationDoesNotClick() {
        val detector = ClickDetector()
        var now = 0L
        repeat(30) {
            now += 10
            assertNull(detector.onAngularVelocity(1f, 10, now))
        }
    }

    @Test
    fun cooldownBlocksRepeatedClick() {
        val detector = ClickDetector()
        var now = 0L
        var click: ClickKind? = null
        repeat(10) {
            now += 10
            if (click == null) click = detector.onAngularVelocity(3f, 10, now)
        }
        assertEquals(ClickKind.LEFT, click)
        assertNull(detector.onAngularVelocity(3f, 10, now + 100))
    }

    @Test
    fun needsSlowWristBeforeClickingAgain() {
        val detector = ClickDetector()
        var now = 0L
        var click: ClickKind? = null
        repeat(10) {
            now += 10
            if (click == null) click = detector.onAngularVelocity(3f, 10, now)
        }
        assertEquals(ClickKind.LEFT, click)

        now += 500
        assertNull(detector.onAngularVelocity(3f, 10, now))

        repeat(13) {
            now += 10
            assertNull(detector.onAngularVelocity(0f, 10, now))
        }

        var again: ClickKind? = null
        repeat(6) {
            now += 10
            if (again == null) again = detector.onAngularVelocity(3f, 10, now)
        }
        assertEquals(ClickKind.LEFT, again)
    }
}
