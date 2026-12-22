package com.pieceofsheit.watchremote.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchMutePolicyTest {
    private val normal = SystemMuteSnapshot(RingerState.NORMAL, DndState.OFF)
    private val priority = SystemMuteSnapshot(RingerState.VIBRATE, DndState.PRIORITY)
    private val target = WatchMutePolicy.MUTED_TARGET

    @Test
    fun turnOnCapturesPreviousAndIsIdempotent() {
        val decision = WatchMutePolicy.decide("on", normal, null)
        assertTrue(decision is MuteDecision.Apply)
        val apply = decision as MuteDecision.Apply
        assertEquals(target, apply.target)
        assertEquals(normal, apply.session.previous)
        assertEquals(MuteDecision.NoChange, WatchMutePolicy.decide("on", target, apply.session))
    }

    @Test
    fun toggleOffRestoresPreviousWhenUnchanged() {
        val session = MuteSession(previous = priority, applied = target)
        assertEquals(MuteDecision.Restore(priority), WatchMutePolicy.decide("off", target, session))
        assertEquals(MuteDecision.Restore(priority), WatchMutePolicy.decide("toggle", target, session))
        assertTrue(WatchMutePolicy.isMuted(session, target))
    }

    @Test
    fun userChangeWhileMutedWinsAndClearsSession() {
        val session = MuteSession(previous = normal, applied = target)
        val changed = target.copy(ringer = RingerState.VIBRATE)
        assertEquals(MuteDecision.ClearSession, WatchMutePolicy.decide("off", changed, session))
        assertEquals(MuteDecision.ClearSession, WatchMutePolicy.onExternalChange(changed, session))
        assertFalse(WatchMutePolicy.isMuted(session, changed))
    }

    @Test
    fun blankTogglesOnAndUnknownModeIsNoOp() {
        val on = WatchMutePolicy.decide(null, normal, null)
        assertTrue(on is MuteDecision.Apply)
        assertEquals(MuteDecision.NoChange, WatchMutePolicy.decide("max", normal, null))
        assertEquals(MuteDecision.NoChange, WatchMutePolicy.decide("off", normal, null))
    }
}

class WatchActionRulesTest {
    private fun request(action: String, payload: String? = null) =
        WatchActionRequest(id = "act-12345678", controllerId = "pc-1", action = action, payload = payload)

    @Test
    fun newActionsAreAllowlisted() {
        assertTrue(WatchActionType.ALL.contains(WatchActionType.WATCH_MUTE))
        assertTrue(WatchActionType.ALL.contains(WatchActionType.INSTALL_APK))
        assertTrue(WatchActionType.ALL.contains(WatchActionType.CLEAN_RAM))
        assertEquals(WatchActionType.ALL.size, WatchActionType.ALL.toSet().size)
    }

    @Test
    fun cleanRamIsAllowlistedWithoutPayload() {
        assertEquals(null, WatchActionRules.validationError(request(WatchActionType.CLEAN_RAM)))
        assertEquals(null, WatchActionRules.validationError(request("CLEAN_RAM")))
    }

    @Test
    fun watchMuteModesAreValidated() {
        assertEquals(null, WatchActionRules.validationError(request(WatchActionType.WATCH_MUTE)))
        assertEquals(null, WatchActionRules.validationError(request(WatchActionType.WATCH_MUTE, " OFF ")))
        assertEquals(null, WatchActionRules.validationError(request(WatchActionType.WATCH_MUTE, "toggle")))
        assertEquals("Mute mode not allowed", WatchActionRules.validationError(request(WatchActionType.WATCH_MUTE, "max")))
        assertEquals("Mute mode not allowed", WatchActionRules.validationError(request(WatchActionType.MUTE_CUES, "max")))
        assertEquals(null, WatchActionRules.validationError(request(WatchActionType.MUTE_CUES, "on")))
    }

    @Test
    fun installApkRequiresSafeStoredId() {
        val id = BeamPaths.newId()
        assertEquals(null, WatchActionRules.validationError(request(WatchActionType.INSTALL_APK, id)))
        assertEquals("Invalid APK id", WatchActionRules.validationError(request(WatchActionType.INSTALL_APK)))
        assertEquals("Invalid APK id", WatchActionRules.validationError(request(WatchActionType.INSTALL_APK, "../x")))
        assertEquals("Invalid APK id", WatchActionRules.validationError(request(WatchActionType.INSTALL_APK, "short")))
    }

    @Test
    fun existingActionsStillValidate() {
        assertEquals("Text is empty", WatchActionRules.validationError(request(WatchActionType.SEND_TEXT)))
        assertEquals(null, WatchActionRules.validationError(request(WatchActionType.SEND_TEXT, "hello")))
        assertEquals(null, WatchActionRules.validationError(request(WatchActionType.MEDIA_CONTROL, "play_pause")))
        assertEquals("Media command not allowed", WatchActionRules.validationError(request(WatchActionType.MEDIA_CONTROL, "stop")))
        assertEquals("Screen not allowed", WatchActionRules.validationError(request(WatchActionType.OPEN_SCREEN, "root")))
        assertEquals(null, WatchActionRules.validationError(request(WatchActionType.GET_STATUS)))
    }
}
