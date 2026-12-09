package com.pieceofsheit.watchremote.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SensitivityTest {
    @Test fun clampsOutOfRange() {
        assertEquals(Sensitivity.SLOW, Sensitivity.clamp(-1))
        assertEquals(Sensitivity.FAST, Sensitivity.clamp(9))
    }

    @Test fun fastIsLargerThanNormalAndSlow() {
        assertTrue(Sensitivity.scale(Sensitivity.FAST) > Sensitivity.scale(Sensitivity.NORMAL))
        assertTrue(Sensitivity.scale(Sensitivity.NORMAL) > Sensitivity.scale(Sensitivity.SLOW))
    }
}
