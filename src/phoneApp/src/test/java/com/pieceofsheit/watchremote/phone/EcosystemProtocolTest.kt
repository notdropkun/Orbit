package com.pieceofsheit.watchremote.phone

import com.pieceofsheit.watchremote.shared.*
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EcosystemProtocolTest {
    @Test fun commandAckRoundTripsAndRejectsMissingIds() {
        val ack = CommandAck(
            commandId = "cmd-123",
            cmd = StepType.MEDIA_PLAY_PAUSE,
            ok = true,
            message = "Sent",
            duplicate = true,
            at = 1_700_000_000_000L,
        )
        val parsed = CommandAck.fromJson(ack.toJson())
        assertNotNull(parsed)
        assertEquals(ack, parsed)

        val minimal = CommandAck.fromJson("""{"cid":"cmd-9","cmd":"GET_STATUS"}""")
        assertNotNull(minimal)
        assertFalse(minimal!!.ok)
        assertFalse(minimal.duplicate)
        assertNull(minimal.message)

        assertNull(CommandAck.fromJson(""))
        assertNull(CommandAck.fromJson("not json"))
        assertNull(CommandAck.fromJson("""{"cmd":"GET_STATUS"}"""))
        assertNull(CommandAck.fromJson("""{"cid":"cmd-9"}"""))
    }

    @Test fun commandIdsAreDistinctAndPrefixed() {
        val ids = List(25) { CommandIds.new() }
        assertEquals(25, ids.toSet().size)
        assertTrue(ids.all { it.startsWith("cmd-") && it.length <= 32 })
    }

    @Test fun nowPlayingRoundTripsAndRequiresTitle() {
        val playing = NowPlaying(
            title = "Track",
            artist = "Artist",
            playing = true,
            source = "watch",
            packageName = "com.example.music",
        )
        assertEquals(playing, NowPlaying.fromJson(playing.toJson()))
        val minimal = NowPlaying.fromJson("""{"title":"One"}""")
        assertEquals(NowPlaying(title = "One", playing = false, source = "phone"), minimal)
        assertNull(NowPlaying.fromJson("""{"title":"   "}"""))
        assertNull(NowPlaying.fromJson(null))
        assertNull(NowPlaying.fromJson("{}"))
    }

    @Test fun deviceInfoRoundTripsAndValidatesBattery() {
        val watch = DeviceInfo(
            role = "watch",
            name = "Galaxy Watch",
            paired = true,
            connected = true,
            batteryPercent = 74,
            charging = false,
            detail = "Wi-Fi · 2 queued",
            freeBytes = 4_096_000L,
            lastSeen = 42L,
        )
        assertEquals(watch, DeviceInfo.fromJson(watch.toJsonObject().toString()))
        val clamped = DeviceInfo.fromJson("""{"role":"phone","battery":250,"charging":true}""")
        assertEquals(100, clamped?.batteryPercent)
        assertEquals(true, clamped?.charging)
        val noBattery = DeviceInfo.fromJson("""{"role":"tv"}""")
        assertNull(noBattery?.batteryPercent)
        assertNull(noBattery?.charging)
        assertNull(DeviceInfo.fromJson("""{"name":"No role"}"""))
    }

    @Test fun ecosystemSnapshotRoundTripsWithLists() {
        val snapshot = EcosystemSnapshot(
            watch = DeviceInfo(role = "watch", name = "Watch", paired = true, connected = true, batteryPercent = 80),
            phone = DeviceInfo(role = "phone", name = "Pixel 9", paired = true, connected = false, batteryPercent = 50),
            pc = DeviceInfo(role = "pc", name = "Desk PC", paired = true, connected = true, detail = "Wi-Fi"),
            tv = DeviceInfo(role = "tv", name = "Living Room TV", paired = false, connected = false),
            watchNowPlaying = NowPlaying(title = "Song", playing = true, source = "watch"),
            pcNowPlaying = NowPlaying(title = "Video", playing = false, source = "pc"),
            watchFiles = listOf("photo.jpg", "note.txt"),
            watchAudio = listOf("song.mp3"),
            updatedAt = 99L,
        )
        val parsed = EcosystemSnapshot.fromJson(snapshot.toJson())
        assertEquals(snapshot, parsed)
        assertNull(EcosystemSnapshot.fromJson("""{"phone":{"role":"phone"}}"""))
        assertNull(EcosystemSnapshot.fromJson("garbage"))

        val legacy = EcosystemSnapshot.fromJson(
            """{"watch":{"role":"watch","name":"Old Watch"},"phone":{"role":"phone","name":"Old Phone"},"updatedAt":5}""",
        )
        assertNotNull(legacy)
        assertEquals("Old Watch", legacy!!.watch.name)
        assertEquals("Old Phone", legacy.phone?.name)
    }

    @Test fun watchActionRulesAllowOnlySafeActions() {
        val ok = WatchActionRules.validationError(
            WatchActionRequest.create("phone-1", "Phone", WatchActionType.RING),
        )
        assertNull(ok)
        assertNotNull(
            WatchActionRules.validationError(
                WatchActionRequest.create("phone-1", "Phone", "UNLOCK_WATCH"),
            ),
        )
        assertNotNull(
            WatchActionRules.validationError(
                WatchActionRequest.create("phone-1", "Phone", WatchActionType.SEND_TEXT, payload = "   "),
            ),
        )
        assertNotNull(
            WatchActionRules.validationError(
                WatchActionRequest.create("phone-1", "Phone", WatchActionType.SEND_TEXT, payload = "x".repeat(501)),
            ),
        )
        assertNotNull(
            WatchActionRules.validationError(
                WatchActionRequest.create("phone-1", "Phone", WatchActionType.SET_TIMER, value = 0),
            ),
        )
        assertNull(
            WatchActionRules.validationError(
                WatchActionRequest.create("phone-1", "Phone", WatchActionType.SET_TIMER, value = 90),
            ),
        )
        assertNotNull(
            WatchActionRules.validationError(
                WatchActionRequest.create("phone-1", "Phone", WatchActionType.OPEN_SCREEN, payload = "camera"),
            ),
        )
        assertNull(
            WatchActionRules.validationError(
                WatchActionRequest.create("phone-1", "Phone", WatchActionType.OPEN_SCREEN, payload = "music"),
            ),
        )
        assertNotNull(
            WatchActionRules.validationError(
                WatchActionRequest.create("pc-1", "PC", WatchActionType.MEDIA_CONTROL, payload = "rewind"),
            ),
        )
        assertNull(
            WatchActionRules.validationError(
                WatchActionRequest.create("pc-1", "PC", WatchActionType.MEDIA_CONTROL, payload = "next"),
            ),
        )
    }

    @Test fun watchActionRequestAndResponseRoundTrip() {
        val request = WatchActionRequest.create(
            controllerId = "phone-1",
            controllerName = "Android phone",
            action = WatchActionType.SET_TIMER,
            value = 300,
            payload = "Tea",
        )
        assertEquals(request, WatchActionRequest.fromJson(request.toJson()))
        assertNull(WatchActionRequest.fromJson("""{"action":"RING"}"""))

        val response = WatchActionResponse(
            id = request.id,
            action = request.action,
            ok = true,
            message = "Timer set for 5m",
            data = "{}",
            pendingApproval = false,
        )
        assertEquals(response, WatchActionResponse.fromJson(response.toJson()))
        val pending = WatchActionResponse.fromJson(
            """{"id":"a1","action":"RING","ok":false,"pendingApproval":true}""",
        )
        assertTrue(pending!!.pendingApproval)
        assertNull(WatchActionResponse.fromJson("""{"id":"a1"}"""))
    }

    @Test fun controllerGrantRoundTrips() {
        val grant = ControllerGrant(controllerId = "phone-1", name = "Android phone", grantedAt = 1234L)
        assertEquals(grant, ControllerGrant.fromJsonObject(grant.toJsonObject()))
        assertNull(ControllerGrant.fromJsonObject(null))
        assertNull(ControllerGrant.fromJsonObject(org.json.JSONObject("""{"name":"x"}""")))
    }

    @Test fun rateLimiterCapsPerControllerWithinWindow() {
        val limiter = WatchActionRateLimiter(maxActions = 3, windowMs = 1_000L)
        assertTrue(limiter.allow("phone", 0L))
        assertTrue(limiter.allow("phone", 100L))
        assertTrue(limiter.allow("phone", 200L))
        assertFalse(limiter.allow("phone", 300L))
        assertTrue(limiter.allow("pc", 300L))
        assertTrue(limiter.allow("phone", 1_050L))
        limiter.clear("phone")
        assertTrue(limiter.allow("phone", 1_060L))
    }

    @Test fun relayRequestRoundTripsAndValidates() {
        val relay = RelayRequest(
            id = "r1",
            source = "phone",
            command = StepType.MEDIA_PLAY_PAUSE,
            value = 2,
            text = "hello",
        )
        assertEquals(relay, RelayRequest.fromJson(relay.toJson()))
        assertNull(RelayRequest.fromJson("""{"source":"phone","command":"X"}"""))
        assertNull(RelayRequest.fromJson("""{"id":"r1","command":""}"""))
    }
}

