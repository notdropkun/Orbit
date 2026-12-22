package com.pieceofsheit.watchremote.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class QuickRouteTest {
    @Test
    fun parsesPcCommands() {
        assertEquals(QuickRoute.PcCommand("MEDIA_NEXT"), QuickRouteParser.parse("orbit://pc/MEDIA_NEXT"))
        assertEquals(QuickRoute.PcCommand("LOCK_PC"), QuickRouteParser.parse("orbit://pc/LOCK_PC"))
    }

    @Test
    fun parsesAirMouseAndHub() {
        assertEquals(QuickRoute.AirMouse, QuickRouteParser.parse("orbit://airmouse"))
        assertEquals(QuickRoute.Hub, QuickRouteParser.parse("orbit://open"))
    }

    @Test
    fun rejectsUnknownTargetsAndCommands() {
        assertNull(QuickRouteParser.parse("orbit://pc/DELETE_EVERYTHING"))
        assertNull(QuickRouteParser.parse("https://example.com"))
        assertNull(QuickRouteParser.parse("orbit://android/NOT_A_COMMAND"))
    }

    @Test
    fun acceptsOnlyAndroidAllowlist() {
        assertEquals(
            QuickRoute.AndroidCommand("MEDIA_PLAY_PAUSE"),
            QuickRouteParser.parse("orbit://android/MEDIA_PLAY_PAUSE"),
        )
        assertEquals(
            QuickRoute.AndroidCommand("MEDIA_PREV"),
            QuickRouteParser.parse("orbit://android/MEDIA_PREV"),
        )
        assertEquals(
            QuickRoute.AndroidCommand("CLOSE_ALL_APPS"),
            QuickRouteParser.parse("orbit://android/CLOSE_ALL_APPS"),
        )
        assertEquals(
            QuickRoute.AndroidCommand("FIND_PHONE_START"),
            QuickRouteParser.parse("orbit://android/FIND_PHONE_START"),
        )
        assertEquals(
            QuickRoute.AndroidCommand("FLASHLIGHT_TOGGLE"),
            QuickRouteParser.parse("orbit://android/FLASHLIGHT_TOGGLE"),
        )
        assertNull(QuickRouteParser.parse("orbit://android/CLOSE_ALL_PC"))
    }

    @Test
    fun routesRoundTripThroughUri() {
        val routes = listOf(
            QuickRoute.PcCommand("MEDIA_PREV"),
            QuickRoute.AndroidCommand("CLOSE_ALL_APPS"),
            QuickRoute.Windows,
            QuickRoute.Android,
            QuickRoute.AirMouse,
            QuickRoute.Tv,
            QuickRoute.TvAirMouse,
            QuickRoute.TvNav("MUTE"),
            QuickRoute.TvApp("com.google.android.youtube.tv"),
            QuickRoute.Hub,
        )
        routes.forEach { assertEquals(it, QuickRouteParser.parse(it.toUri())) }
    }

    @Test
    fun parsesDirectDeviceRoutes() {
        assertEquals(QuickRoute.Windows, QuickRouteParser.parse("orbit://windows"))
        assertEquals(QuickRoute.Android, QuickRouteParser.parse("orbit://android"))
        assertEquals(QuickRoute.Tv, QuickRouteParser.parse("orbit://tv"))
        assertNull(QuickRouteParser.parse("orbit://windows/extra"))
    }

    @Test
    fun tileTargetsShowOnlyConnectedDevicesMaxThree() {
        assertEquals(
            listOf(OrbitTileTarget.TV, OrbitTileTarget.PHONE),
            OrbitTileTargets.visibleTargets(pcConnected = false, phoneConnected = true, tvConnected = true),
        )
        assertEquals(
            listOf(OrbitTileTarget.TV, OrbitTileTarget.PHONE, OrbitTileTarget.PC),
            OrbitTileTargets.visibleTargets(pcConnected = true, phoneConnected = true, tvConnected = true),
        )
        assertEquals(
            emptyList<OrbitTileTarget>(),
            OrbitTileTargets.visibleTargets(pcConnected = false, phoneConnected = false, tvConnected = false),
        )
    }

    @Test
    fun validatesTvNavAndAppPackages() {
        assertEquals(QuickRoute.Tv, QuickRouteParser.parse("orbit://tv"))
        assertEquals(QuickRoute.TvAirMouse, QuickRouteParser.parse("orbit://tv/airmouse"))
        assertEquals(QuickRoute.TvNav("PLAY_PAUSE"), QuickRouteParser.parse("orbit://tv/nav/PLAY_PAUSE"))
        assertEquals(
            QuickRoute.TvApp("org.videolan.vlc"),
            QuickRouteParser.parse("orbit://tv/app/org.videolan.vlc"),
        )
        assertNull(QuickRouteParser.parse("orbit://tv/nav/BAD_KEY"))
        assertNull(QuickRouteParser.parse("orbit://tv/app/not_a_package"))
        assertNull(QuickRouteParser.parse("orbit://tv/unknown"))
    }

    @Test
    fun airMouseOpensPcAirMouse() {
        assertSame(OrbitScreen.AirMousePc, OrbitRoutes.screenFor(QuickRoute.AirMouse))
    }

    @Test
    fun tvAirMouseOpensTvAirMouse() {
        assertSame(OrbitScreen.AirMouseTv, OrbitRoutes.screenFor(QuickRoute.TvAirMouse))
    }

    @Test
    fun hubRouteOpensHub() {
        assertSame(OrbitScreen.Hub, OrbitRoutes.screenFor(QuickRoute.Hub))
        assertSame(OrbitScreen.Windows, OrbitRoutes.screenFor(QuickRoute.Windows))
        assertSame(OrbitScreen.Android, OrbitRoutes.screenFor(QuickRoute.Android))
        assertSame(OrbitScreen.Tv, OrbitRoutes.screenFor(QuickRoute.Tv))
    }

    @Test
    fun commandRoutesHaveNoDirectScreen() {
        assertNull(OrbitRoutes.screenFor(QuickRoute.PcCommand("MEDIA_NEXT")))
        assertNull(OrbitRoutes.screenFor(QuickRoute.AndroidCommand("MEDIA_NEXT")))
        assertNull(OrbitRoutes.screenFor(QuickRoute.TvNav("MUTE")))
        assertNull(OrbitRoutes.screenFor(QuickRoute.TvApp("com.google.android.youtube.tv")))
    }

    @Test
    fun rejectsMissingAndMalformedRoutes() {
        assertNull(QuickRouteParser.parse(null))
        assertNull(QuickRouteParser.parse(""))
        assertNull(QuickRouteParser.parse("orbit://pc"))
        assertNull(QuickRouteParser.parse("orbit://pc/MEDIA_NEXT/extra"))
        assertNull(QuickRouteParser.parse("not a uri"))
    }
}
