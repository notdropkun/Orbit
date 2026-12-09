package com.pieceofsheit.watchremote.phone

import android.content.Context
import com.pieceofsheit.watchremote.shared.WatchBattery
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object WatchBatteryStore {
    data class Entry(val percent: Int, val charging: Boolean, val atMs: Long)

    private const val PREFS = "watch_battery"
    private const val KEY_PERCENT = "percent"
    private const val KEY_CHARGING = "charging"
    private const val KEY_AT = "at"

    private val _state = MutableStateFlow<Entry?>(null)
    val state: StateFlow<Entry?> = _state.asStateFlow()

    @Synchronized
    fun update(context: Context, battery: WatchBattery) {
        val entry = Entry(
            percent = battery.percent.coerceIn(0, 100),
            charging = battery.charging,
            atMs = System.currentTimeMillis(),
        )
        prefs(context).edit()
            .putInt(KEY_PERCENT, entry.percent)
            .putBoolean(KEY_CHARGING, entry.charging)
            .putLong(KEY_AT, entry.atMs)
            .apply()
        _state.value = entry
    }

    @Synchronized
    fun current(context: Context): Entry? {
        val prefs = prefs(context)
        if (!prefs.contains(KEY_AT)) return null
        val entry = Entry(
            percent = prefs.getInt(KEY_PERCENT, 0).coerceIn(0, 100),
            charging = prefs.getBoolean(KEY_CHARGING, false),
            atMs = prefs.getLong(KEY_AT, 0L),
        )
        if (_state.value == null) _state.value = entry
        return entry
    }

    private fun prefs(context: Context) = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
