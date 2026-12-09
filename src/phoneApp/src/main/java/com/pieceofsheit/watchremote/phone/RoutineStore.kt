package com.pieceofsheit.watchremote.phone

import android.content.Context
import com.pieceofsheit.watchremote.shared.Routine

class RoutineStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("watch_remote_routines", Context.MODE_PRIVATE)

    fun load(): MutableList<Routine> = synchronized(LOCK) {
        Routine.listFromJson(prefs.getString(KEY_ROUTINES, "[]")).toMutableList()
    }

    fun save(routines: List<Routine>) = synchronized(LOCK) {
        prefs.edit().putString(KEY_ROUTINES, Routine.listToJson(routines)).apply()
    }

    fun find(id: String): Routine? = synchronized(LOCK) {
        load().firstOrNull { it.id == id }
    }

    fun upsert(routine: Routine) = synchronized(LOCK) {
        val routines = load()
        val index = routines.indexOfFirst { it.id == routine.id }
        if (index >= 0) routines[index] = routine else routines.add(routine)
        save(routines)
    }

    fun delete(id: String) = synchronized(LOCK) {
        save(load().filterNot { it.id == id })
    }

    private companion object {
        const val KEY_ROUTINES = "routines"

        /** One lock for every instance: recorder, editor, UI and wear listener all write here. */
        val LOCK = Any()
    }
}
