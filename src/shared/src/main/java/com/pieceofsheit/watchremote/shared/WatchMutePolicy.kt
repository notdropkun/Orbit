package com.pieceofsheit.watchremote.shared

enum class RingerState { NORMAL, VIBRATE, SILENT }
enum class DndState { OFF, PRIORITY, NONE }

data class SystemMuteSnapshot(val ringer: RingerState, val dnd: DndState)
data class MuteSession(val previous: SystemMuteSnapshot, val applied: SystemMuteSnapshot)

sealed interface MuteDecision {
    data class Apply(val target: SystemMuteSnapshot, val session: MuteSession) : MuteDecision
    data class Restore(val snapshot: SystemMuteSnapshot) : MuteDecision
    data object ClearSession : MuteDecision
    data object NoChange : MuteDecision
}

/** Pure full-mute state machine: Orbit restores only state it still owns. */
object WatchMutePolicy {
    val MUTED_TARGET = SystemMuteSnapshot(RingerState.SILENT, DndState.NONE)

    fun isMuted(session: MuteSession?, current: SystemMuteSnapshot): Boolean =
        session != null && current == session.applied

    fun decide(mode: String?, current: SystemMuteSnapshot, session: MuteSession?): MuteDecision {
        return when (mode?.trim()?.lowercase()) {
            "on" -> turnOn(current, session)
            "off" -> turnOff(current, session)
            null, "", "toggle" -> if (session == null) turnOn(current, session) else turnOff(current, session)
            else -> MuteDecision.NoChange
        }
    }

    fun onExternalChange(current: SystemMuteSnapshot, session: MuteSession?): MuteDecision =
        if (session != null && current != session.applied) MuteDecision.ClearSession else MuteDecision.NoChange

    private fun turnOn(current: SystemMuteSnapshot, session: MuteSession?): MuteDecision {
        if (isMuted(session, current)) return MuteDecision.NoChange
        return MuteDecision.Apply(MUTED_TARGET, MuteSession(previous = current, applied = MUTED_TARGET))
    }

    private fun turnOff(current: SystemMuteSnapshot, session: MuteSession?): MuteDecision {
        if (session == null) return MuteDecision.NoChange
        if (current != session.applied) return MuteDecision.ClearSession
        return MuteDecision.Restore(session.previous)
    }
}
