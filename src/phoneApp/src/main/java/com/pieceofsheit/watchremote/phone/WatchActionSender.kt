package com.pieceofsheit.watchremote.phone

import android.content.Context
import android.os.Build
import com.google.android.gms.wearable.Wearable
import com.pieceofsheit.watchremote.shared.Paths
import com.pieceofsheit.watchremote.shared.WatchActionRequest
import com.pieceofsheit.watchremote.shared.WatchActionResponse
import com.pieceofsheit.watchremote.shared.WatchActionRules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Phone -> watch requests for the fixed, approved watch action set (Part 4A).
 * The watch must approve this phone once under Settings, Controller access.
 * Requests go over the Wear OS data layer; no phone INTERNET permission.
 */
object WatchActionSender {
    private const val PREFS = "orbit_phone_actions"
    private const val KEY_CONTROLLER = "controller_id"

    private val _lastResponse = MutableStateFlow<WatchActionResponse?>(null)
    val lastResponse: StateFlow<WatchActionResponse?> = _lastResponse.asStateFlow()

    private fun controllerId(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(KEY_CONTROLLER, null)?.takeIf { it.isNotBlank() }?.let { return it }
        val id = "phone-" + UUID.randomUUID().toString().replace("-", "").take(20)
        prefs.edit().putString(KEY_CONTROLLER, id).apply()
        return id
    }

    suspend fun send(
        context: Context,
        action: String,
        value: Int? = null,
        payload: String? = null,
    ): Boolean {
        val request = WatchActionRequest(
            id = "act-" + UUID.randomUUID().toString().replace("-", "").take(20),
            controllerId = controllerId(context),
            controllerName = PhoneIdentity.name(context).take(80),
            action = action,
            value = value,
            payload = payload,
        )
        if (WatchActionRules.validationError(request) != null) return false

        val node = WearSync.watchNodes(context).firstOrNull()
        if (node == null) {
            _lastResponse.value = WatchActionResponse(
                request.id,
                request.action,
                ok = false,
                message = "Watch is not connected",
            )
            return false
        }

        val sent = runCatching {
            Wearable.getMessageClient(context)
                .sendMessage(node.id, Paths.WATCH_ACTION, request.toJson().toByteArray(Charsets.UTF_8))
                .awaitResult()
        }.isSuccess
        if (!sent) {
            _lastResponse.value = WatchActionResponse(
                request.id,
                request.action,
                ok = false,
                message = "Could not reach the watch",
            )
        }
        return sent
    }

    fun onAck(raw: String) {
        val response = WatchActionResponse.fromJson(raw) ?: return
        _lastResponse.value = response
    }
}
