package com.pieceofsheit.watchremote.wear

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.pieceofsheit.watchremote.shared.DndState
import com.pieceofsheit.watchremote.shared.MuteDecision
import com.pieceofsheit.watchremote.shared.MuteSession
import com.pieceofsheit.watchremote.shared.RingerState
import com.pieceofsheit.watchremote.shared.SystemMuteSnapshot
import com.pieceofsheit.watchremote.shared.WatchActionRequest
import com.pieceofsheit.watchremote.shared.WatchActionResponse
import com.pieceofsheit.watchremote.shared.WatchMutePolicy

/**
 * Full watch mute: DND NONE + silent ringer. Records only what Orbit changed and
 * restores it only while the system still matches the applied state.
 */
object WatchMuteController {
    private const val PREFS = "orbit_mute_session"
    private const val KEY_ACTIVE = "active"
    private const val KEY_PREV_RINGER = "prev_ringer"
    private const val KEY_PREV_DND = "prev_dnd"
    private const val KEY_APPLIED_RINGER = "applied_ringer"
    private const val KEY_APPLIED_DND = "applied_dnd"

    @Volatile
    private var receiverRegistered = false

    fun currentSnapshot(context: Context): SystemMuteSnapshot {
        val app = context.applicationContext
        val audio = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val notif = app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val ringer = when (audio?.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> RingerState.NORMAL
            AudioManager.RINGER_MODE_VIBRATE -> RingerState.VIBRATE
            else -> RingerState.SILENT
        }
        val dnd = when (notif?.currentInterruptionFilter) {
            NotificationManager.INTERRUPTION_FILTER_ALL -> DndState.OFF
            NotificationManager.INTERRUPTION_FILTER_PRIORITY -> DndState.PRIORITY
            NotificationManager.INTERRUPTION_FILTER_NONE -> DndState.NONE
            else -> DndState.OFF
        }
        return SystemMuteSnapshot(ringer = ringer, dnd = dnd)
    }

    fun canChangeDnd(context: Context): Boolean {
        val notif = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        return notif?.isNotificationPolicyAccessGranted == true
    }

    fun openDndAccessSettings(context: Context) {
        runCatching {
            context.applicationContext.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    fun isMuted(context: Context): Boolean {
        val session = loadSession(context) ?: return false
        return WatchMutePolicy.isMuted(session, currentSnapshot(context))
    }

    suspend fun execute(context: Context, request: WatchActionRequest): WatchActionResponse =
        setMuted(context, request.payload, request.id, request.action)

    suspend fun setMuted(
        context: Context,
        mode: String?,
        id: String = "local",
        action: String = "WATCH_MUTE",
    ): WatchActionResponse {
        val app = context.applicationContext
        ensureReceiver(app)
        val current = currentSnapshot(app)
        val session = loadSession(app)
        return when (val decision = WatchMutePolicy.decide(mode, current, session)) {
            is MuteDecision.Apply -> {
                if (!canChangeDnd(app)) {
                    WatchActionResponse(
                        id,
                        action,
                        ok = false,
                        message = "Allow Do Not Disturb access for Orbit in Settings",
                        data = "dnd_access_required",
                    )
                } else if (!applySnapshot(app, decision.target)) {
                    WatchActionResponse(
                        id,
                        action,
                        ok = false,
                        message = "Allow Do Not Disturb access for Orbit in Settings",
                        data = "dnd_access_required",
                    )
                } else {
                    saveSession(app, decision.session)
                    WatchActionResponse(id, action, ok = true, message = "Watch muted", data = "muted")
                }
            }
            is MuteDecision.Restore -> {
                if (!applySnapshot(app, decision.snapshot)) {
                    WatchActionResponse(
                        id,
                        action,
                        ok = false,
                        message = "Allow Do Not Disturb access for Orbit in Settings",
                        data = "dnd_access_required",
                    )
                } else {
                    clearSession(app)
                    WatchActionResponse(id, action, ok = true, message = "Watch unmuted", data = "unmuted")
                }
            }
            MuteDecision.ClearSession -> {
                clearSession(app)
                WatchActionResponse(id, action, ok = true, message = "Watch unmuted", data = "unmuted")
            }
            MuteDecision.NoChange -> {
                val muted = isMuted(app)
                WatchActionResponse(
                    id,
                    action,
                    ok = true,
                    message = if (muted) "Watch already muted" else "Watch not muted",
                    data = if (muted) "muted" else "unmuted",
                )
            }
        }
    }

    /** Reconcile a stored session after the user (or the system) changes ringer/DND. */
    fun onSystemStateChanged(context: Context) {
        val app = context.applicationContext
        val session = loadSession(app) ?: return
        val decision = WatchMutePolicy.onExternalChange(currentSnapshot(app), session)
        if (decision is MuteDecision.ClearSession) clearSession(app)
    }

    private fun ensureReceiver(context: Context) {
        if (receiverRegistered) return
        synchronized(this) {
            if (receiverRegistered) return
            val filter = IntentFilter().apply {
                addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
                addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
            }
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    onSystemStateChanged(context)
                }
            }
            runCatching {
                ContextCompat.registerReceiver(
                    context.applicationContext,
                    receiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                receiverRegistered = true
            }
        }
    }

    private fun applySnapshot(context: Context, snapshot: SystemMuteSnapshot): Boolean {
        val notif = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (notif == null || audio == null) return false
        if (!notif.isNotificationPolicyAccessGranted) return false
        val filter = when (snapshot.dnd) {
            DndState.OFF -> NotificationManager.INTERRUPTION_FILTER_ALL
            DndState.PRIORITY -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
            DndState.NONE -> NotificationManager.INTERRUPTION_FILTER_NONE
        }
        return runCatching {
            notif.setInterruptionFilter(filter)
            val mode = when (snapshot.ringer) {
                RingerState.NORMAL -> AudioManager.RINGER_MODE_NORMAL
                RingerState.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
                RingerState.SILENT -> AudioManager.RINGER_MODE_SILENT
            }
            audio.ringerMode = mode
            true
        }.getOrDefault(false)
    }

    private fun loadSession(context: Context): MuteSession? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ACTIVE, false)) return null
        val prev = SystemMuteSnapshot(
            ringer = enumOrNull<RingerState>(prefs.getString(KEY_PREV_RINGER, null)) ?: return null,
            dnd = enumOrNull<DndState>(prefs.getString(KEY_PREV_DND, null)) ?: return null,
        )
        val applied = SystemMuteSnapshot(
            ringer = enumOrNull<RingerState>(prefs.getString(KEY_APPLIED_RINGER, null)) ?: return null,
            dnd = enumOrNull<DndState>(prefs.getString(KEY_APPLIED_DND, null)) ?: return null,
        )
        return MuteSession(previous = prev, applied = applied)
    }

    private fun saveSession(context: Context, session: MuteSession) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ACTIVE, true)
            .putString(KEY_PREV_RINGER, session.previous.ringer.name)
            .putString(KEY_PREV_DND, session.previous.dnd.name)
            .putString(KEY_APPLIED_RINGER, session.applied.ringer.name)
            .putString(KEY_APPLIED_DND, session.applied.dnd.name)
            .apply()
    }

    private fun clearSession(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    private inline fun <reified T : Enum<T>> enumOrNull(raw: String?): T? =
        enumValues<T>().firstOrNull { it.name == raw }
}
