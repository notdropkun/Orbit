package com.pieceofsheit.watchremote.wear

import org.junit.Assert.assertEquals
import org.junit.Test

class HubHitTestTest {
    @Test fun topLeftIsWindowsAndBottomRightIsAndroid() {
        assertEquals(HubTarget.Windows, HubHitTest.target(80f, 80f, 400f, 400f))
        assertEquals(HubTarget.Android, HubHitTest.target(320f, 320f, 400f, 400f))
    }

    @Test fun gearWinsAtTheBottomEdge() {
        assertEquals(HubTarget.Settings, HubHitTest.target(200f, 372f, 400f, 400f))
    }

    @Test fun outsideTheCircleIsNone() {
        assertEquals(HubTarget.None, HubHitTest.target(4f, 4f, 400f, 400f))
    }

    @Test fun threeSlicePieSplitsLeftComputerRightAndroidLowerTvAndCenterSettings() {
        assertEquals(HubTarget.Windows, HubHitTest.target(70f, 150f, 400f, 400f, hasTv = true))
        assertEquals(HubTarget.Android, HubHitTest.target(330f, 150f, 400f, 400f, hasTv = true))
        assertEquals(HubTarget.Tv, HubHitTest.target(200f, 340f, 400f, 400f, hasTv = true))
        assertEquals(HubTarget.Settings, HubHitTest.target(200f, 200f, 400f, 400f, hasTv = true))
        assertEquals(HubTarget.None, HubHitTest.target(4f, 4f, 400f, 400f, hasTv = true))
    }
}
