package com.pieceofsheit.watchremote.phone

import android.content.Context
import com.pieceofsheit.watchremote.shared.CommandIds
import com.pieceofsheit.watchremote.shared.Paths
import com.pieceofsheit.watchremote.shared.RelayRequest

/**
 * Phone -> PC commands pass through the watch over the Wear data layer, so the
 * phone still needs no INTERNET permission. The watch forwards over its
 * encrypted LAN session.
 */
object PcRelay {
    private val allowed = setOf(
        "MEDIA_PLAY_PAUSE",
        "MEDIA_NEXT",
        "MEDIA_PREV",
        "CLOSE_ALL_PC",
        "MINIMIZE_ALL_PC",
        "LOCK_PC",
        "FIND_PC",
    )

    fun isAllowed(command: String): Boolean = command in allowed

    suspend fun sendCommand(context: Context, command: String, value: Int? = null, text: String? = null): Boolean {
        if (!isAllowed(command) && text == null) return false
        val request = RelayRequest(
            id = CommandIds.new(),
            source = "phone",
            command = command,
            value = value,
            text = text,
        )
        return runCatching {
            WearSync.sendToWatches(context, Paths.RELAY_PC, request.toJson().toByteArray(Charsets.UTF_8))
            true
        }.getOrDefault(false)
    }
}
