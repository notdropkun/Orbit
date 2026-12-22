package com.pieceofsheit.watchremote.phone

import android.content.Context
import com.pieceofsheit.watchremote.shared.CommandAck
import org.json.JSONObject

/**
 * Remembers recently completed command ids so a retried watch command never
 * runs twice (for example, never starts a routine or flashlight toggle again).
 */
object CommandDeduplicator {
    private const val PREFS = "orbit_command_dedupe"
    private const val KEY_ACKS = "acks"
    private const val MAX_ENTRIES = 200

    @Synchronized
    fun cached(context: Context, commandId: String): CommandAck? {
        val raw = prefs(context).getString(KEY_ACKS, null) ?: return null
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val entry = obj.optString(commandId).takeIf { it.isNotBlank() } ?: return null
        return CommandAck.fromJson(entry)
    }

    @Synchronized
    fun remember(context: Context, ack: CommandAck) {
        val prefs = prefs(context)
        val obj = runCatching { JSONObject(prefs.getString(KEY_ACKS, null) ?: "{}") }
            .getOrNull() ?: JSONObject()
        obj.put(ack.commandId, JSONObject(ack.toJson()).toString())
        // Bound the history: keep the newest entries by insertion order.
        while (obj.length() > MAX_ENTRIES) {
            val first = obj.keys().asSequence().firstOrNull() ?: break
            obj.remove(first)
        }
        prefs.edit().putString(KEY_ACKS, obj.toString()).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
