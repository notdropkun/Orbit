package com.pieceofsheit.watchremote.wear

import org.junit.Assert.assertEquals
import org.junit.Test

class HubHitTestTest {
    @Test fun withoutTvUpperLeftIsPcLowerRightIsPhoneAndCentreIsSettings() {
        assertEquals(HubTarget.Windows, HubHitTest.target(80f, 80f, 400f, 400f))
        assertEquals(HubTarget.Android, HubHitTest.target(320f, 320f, 400f, 400f))
        assertEquals(HubTarget.Settings, HubHitTest.target(200f, 200f, 400f, 400f))
        assertEquals(HubTarget.Settings, HubHitTest.target(205f, 195f, 400f, 400f))
    }

    @Test fun centerRadiusScalesWithSmallerDimension() {
        assertEquals(34f, HubHitTest.centerRadius(400f, 400f), 0.001f)
        assertEquals(17f, HubHitTest.centerRadius(400f, 200f), 0.001f)
        // Just outside the centre button, upper-left.
        assertEquals(HubTarget.Windows, HubHitTest.target(170f, 60f, 400f, 200f))
        // Inside the centre button.
        assertEquals(HubTarget.Settings, HubHitTest.target(200f, 90f, 400f, 200f))
    }

    @Test fun withoutTvTvIsNeverReturned() {
        val targets = listOf(
            HubHitTest.target(80f, 320f, 400f, 400f),
            HubHitTest.target(200f, 340f, 400f, 400f),
            HubHitTest.target(320f, 200f, 400f, 400f),
            HubHitTest.target(80f, 200f, 400f, 400f),
        )
        targets.forEach { target ->
            assertEquals(false, target == HubTarget.Tv)
        }
    }

    @Test fun withTvWedgesArePcTopAndroidRightTvBottomSettingsLeft() {
        assertEquals(HubTarget.Windows, HubHitTest.target(200f, 80f, 400f, 400f, hasTv = true))
        assertEquals(HubTarget.Android, HubHitTest.target(320f, 200f, 400f, 400f, hasTv = true))
        assertEquals(HubTarget.Tv, HubHitTest.target(200f, 320f, 400f, 400f, hasTv = true))
        assertEquals(HubTarget.Settings, HubHitTest.target(80f, 200f, 400f, 400f, hasTv = true))
        assertEquals(HubTarget.Windows, HubHitTest.target(140f, 110f, 400f, 400f, hasTv = true))
        assertEquals(HubTarget.Tv, HubHitTest.target(270f, 290f, 400f, 400f, hasTv = true))
    }

    @Test fun outsideCircleInvalidAndZeroBoundsAreNone() {
        assertEquals(HubTarget.None, HubHitTest.target(4f, 4f, 400f, 400f))
        assertEquals(HubTarget.None, HubHitTest.target(4f, 4f, 400f, 400f, hasTv = true))
        assertEquals(HubTarget.None, HubHitTest.target(1f, 1f, 0f, 100f))
        assertEquals(HubTarget.None, HubHitTest.target(1f, 1f, 100f, -5f))
        assertEquals(HubTarget.None, HubHitTest.target(-1f, 50f, 200f, 200f))
        assertEquals(HubTarget.None, HubHitTest.target(250f, 50f, 200f, 200f))
        assertEquals(HubTarget.None, HubHitTest.target(50f, 250f, 200f, 200f))
    }
}
