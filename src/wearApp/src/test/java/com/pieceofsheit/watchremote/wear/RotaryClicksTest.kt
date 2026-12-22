package com.pieceofsheit.watchremote.wear

import org.junit.Assert.assertEquals
import org.junit.Test

class RotaryClicksTest {
    @Test fun oneDetentIsOneClick() {
        val rotary = RotaryClicks(detentPixels = 120f)
        assertEquals(1, rotary.onScroll(120f))
        assertEquals(0, rotary.onScroll(20f))
    }

    @Test fun fastTurnYieldsSeveralDetents() {
        val rotary = RotaryClicks(detentPixels = 120f)
        assertEquals(2, rotary.onScroll(240f))
        assertEquals(4, rotary.onScroll(600f))
    }

    @Test fun slowTurnAccumulates() {
        val rotary = RotaryClicks(detentPixels = 120f)
        assertEquals(0, rotary.onScroll(60f))
        assertEquals(1, rotary.onScroll(60f))
    }

    @Test fun counterClockwiseIsNegative() {
        val rotary = RotaryClicks(detentPixels = 120f)
        assertEquals(-1, rotary.onScroll(-120f))
        assertEquals(-2, rotary.onScroll(-240f))
    }

    @Test fun leftTurnIsLeftClickAndRightTurnIsRightClick() {
        val rotary = RotaryClicks(detentPixels = 120f)
        assertEquals(false, rotary.clickRightForSteps(rotary.onScroll(-120f)))
        assertEquals(true, rotary.clickRightForSteps(rotary.onScroll(120f)))
        assertEquals(null, rotary.clickRightForSteps(0))
    }

    @Test fun ignoresNoise() {
        val rotary = RotaryClicks(detentPixels = 120f)
        assertEquals(0, rotary.onScroll(Float.NaN))
        assertEquals(0, rotary.onScroll(0f))
    }
}
