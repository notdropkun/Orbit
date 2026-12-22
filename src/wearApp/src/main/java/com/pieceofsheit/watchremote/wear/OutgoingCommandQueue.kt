package com.pieceofsheit.watchremote.wear

import android.content.Context
import com.pieceofsheit.watchremote.shared.CommandAck
import com.pieceofsheit.watchremote.shared.CommandIds
import com.pieceofsheit.watchremote.shared.PhoneStatus
import com.pieceofsheit.watchremote.shared.PowerPolicy
import com.pieceofsheit.watchremote.shared.RemoteCommand
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** User preference: default on, can be restricted to nearby-only. */
object CommandSettings {
    private const val PREFS = "orbit_command_settings"
    private const val KEY_INTERNET = "allow_internet"

    fun allowInternet(context: Context): Boolean =
        prefs(context).getBoolean(KEY_INTERNET, true)

    fun setAllowInternet(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_INTERNET, enabled).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

enum class PhoneTransport(val label: String) {
    Nearby("Nearby"),
    Internet("Internet"),
}

data class PhoneTarget(
    val nodeId: String,
    val displayName: String?,
    val transport: PhoneTransport,
)

data class PendingCommand(
    val cid: String,
    val cmd: String,
    val value: Int? = null,
    val id: String? = null,
    val payload: String? = null,
    val attempts: Int = 0,
    val nextAttemptAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val lastError: String? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("cid", cid)
        put("cmd", cmd)
        value?.let { put("value", it) }
        id?.let { put("id", it) }
        payload?.let { put("payload", it) }
        put("attempts", attempts)
        put("nextAttemptAt", nextAttemptAt)
        put("createdAt", createdAt)
        lastError?.let { put("lastError", it) }
    }

    companion object {
        fun fromJson(obj: JSONObject): PendingCommand? {
            val cid = obj.optString("cid").trim()
            val cmd = obj.optString("cmd").trim()
            if (cid.isEmpty() || cmd.isEmpty()) return null
            return PendingCommand(
                cid = cid,
                cmd = cmd,
                value = if (obj.has("value") && !obj.isNull("value")) obj.optInt("value") else null,
                id = obj.optString("id").takeIf { it.isNotBlank() },
                payload = obj.optString("payload").takeIf { it.isNotBlank() },
                attempts = obj.optInt("attempts", 0),
                nextAttemptAt = obj.optLong("nextAttemptAt", 0L),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                lastError = obj.optString("lastError").takeIf { it.isNotBlank() },
            )
        }
    }
}

/** Pure retry schedule, unit-testable without Android. */
object CommandRetryPolicy {
    const val MAX_ATTEMPTS = 8
    const val BASE_DELAY_MS = 2_000L
    const val MAX_DELAY_MS = 60_000L
    const val EXPIRE_MS = 10 * 60_000L

    fun nextDelayMs(attempt: Int): Long {
        val shift = (attempt - 1).coerceIn(0, 10)
        return (BASE_DELAY_MS shl shift).coerceAtMost(MAX_DELAY_MS)
    }

    fun isExpired(createdAt: Long, now: Long): Boolean = now - createdAt > EXPIRE_MS
}

/**
 * Persistent outgoing command queue with phone acknowledgements. Commands get a
 * stable command id before the first send so retries are de-duplicated on the phone.
 */
object OutgoingCommandQueue {
    private const val PREFS = "orbit_command_queue"
    private const val KEY_PENDING = "pending"
    private const val KEY_FAILED = "failed"
    private const val MAX_PENDING = 50
    private const val MAX_FAILED = 20

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var retryJob: Job? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)

    @Volatile
    private var initialized = false

    private val _pending = MutableStateFlow<List<PendingCommand>>(emptyList())
    val pending: StateFlow<List<PendingCommand>> = _pending.asStateFlow()

    private val _failed = MutableStateFlow<CommandAck?>(null)
    val failed: StateFlow<CommandAck?> = _failed.asStateFlow()

    private val _transport = MutableStateFlow<PhoneTransport?>(null)
    val transport: StateFlow<PhoneTransport?> = _transport.asStateFlow()

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val app = context.applicationContext
            _pending.value = loadPending(app)
            _failed.value = loadFailed(app)
            initialized = true
            startRetryLoop(app)
        }
    }

    internal fun setTransport(transport: PhoneTransport?) {
        _transport.value = transport
    }

    internal fun enqueue(
        context: Context,
        command: RemoteCommand,
        cid: String,
        nextAttemptAt: Long = System.currentTimeMillis() + CommandRetryPolicy.nextDelayMs(1),
    ): RemoteCommand {
        ensureInitialized(context)
        val normalized = command.copy(commandId = cid)
        val pending = PendingCommand(
            cid = cid,
            cmd = normalized.cmd,
            value = normalized.value,
            id = normalized.id,
            payload = normalized.payload,
            attempts = 0,
            nextAttemptAt = nextAttemptAt,
            createdAt = System.currentTimeMillis(),
        )
        val current = _pending.value.filterNot { it.cid == cid }
        _pending.value = (current + pending).takeLast(MAX_PENDING)
        persist(context)
        wake.trySend(Unit)
        return normalized
    }

    internal fun markAttempt(context: Context, cid: String, error: String? = null) {
        ensureInitialized(context)
        val now = System.currentTimeMillis()
        val updated = _pending.value.map { item ->
            if (item.cid != cid) item else {
                val attempts = item.attempts + 1
                item.copy(
                    attempts = attempts,
                    lastError = error,
                    nextAttemptAt = now + CommandRetryPolicy.nextDelayMs(attempts),
                )
            }
        }
        _pending.value = updated
        persist(context)
        wake.trySend(Unit)
    }

    internal fun acknowledge(context: Context, raw: String) {
        ensureInitialized(context)
        val ack = CommandAck.fromJson(raw) ?: return
        val wasPending = _pending.value.any { it.cid == ack.commandId }
        _pending.value = _pending.value.filterNot { it.cid == ack.commandId }
        persist(context)
        wake.trySend(Unit)
        if (!ack.ok) {
            _failed.value = ack
            persist(context)
            WatchRepository.setNotice(ack.message ?: "Command failed on phone")
        } else if (wasPending) {
            WatchRepository.setNotice(null)
        }
        WatchRepository.onCommandAck(ack)
    }

    internal fun updateTransportForCommand(context: Context, cid: String, transport: PhoneTransport?) {
        // Transport is shared per phone link; kept as a separate flow.
        _transport.value = transport
    }

    private fun startRetryLoop(context: Context) {
        if (retryJob?.isActive == true) return
        retryJob = scope.launch {
            while (isActive) {
                val pending = _pending.value
                val nextDue = pending.mapNotNull { it.nextAttemptAt.takeIf { due -> due > 0L } }.minOrNull()
                val delayMs = PowerPolicy.nextWakeDelayMs(pending.size, nextDue, System.currentTimeMillis())
                when {
                    delayMs == null -> wake.receive()
                    delayMs > 0L -> withTimeoutOrNull(delayMs) { wake.receive() }
                }
                if (!isActive) break
                runCatching { retryDue(context) }
            }
        }
    }

    private suspend fun retryDue(context: Context) {
        val now = System.currentTimeMillis()
        val expired = _pending.value.filter { CommandRetryPolicy.isExpired(it.createdAt, now) }
        expired.forEach { fail(context, it, "No reply from phone") }
        val due = _pending.value.filter { it.nextAttemptAt in 1..now }
        for (item in due) {
            if (item.attempts >= CommandRetryPolicy.MAX_ATTEMPTS) {
                fail(context, item, item.lastError ?: "Timed out")
                continue
            }
            val command = RemoteCommand(item.cmd, item.value, item.id, item.payload, commandId = item.cid)
            when (WatchRemoteClient.transmitPending(context, command) { transport ->
                markAttempt(context, item.cid, null)
                _transport.value = transport
            }) {
                TransmitResult.DELIVERED -> Unit
                TransmitResult.FAILED -> markAttempt(context, item.cid, "Phone not reachable")
                TransmitResult.WAITING_LOCAL -> {
                    _pending.value = _pending.value.map {
                        if (it.cid == item.cid) it.copy(nextAttemptAt = now + 15_000L) else it
                    }
                    persist(context)
                }
            }
        }
    }

    private fun fail(context: Context, item: PendingCommand, message: String) {
        val ack = CommandAck(
            commandId = item.cid,
            cmd = item.cmd,
            ok = false,
            message = message.take(200),
        )
        _pending.value = _pending.value.filterNot { it.cid == item.cid }
        _failed.value = ack
        persist(context)
        WatchRepository.setNotice("Command failed: $message")
        WatchRepository.onCommandAck(ack)
    }

    private fun persist(context: Context) {
        val app = context.applicationContext
        val pendingJson = JSONArray().apply { _pending.value.forEach { put(it.toJson()) } }
        val failedJson = _failed.value?.toJson()?.let { JSONObject(it) }
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_PENDING, pendingJson.toString())
            .putString(KEY_FAILED, failedJson?.toString())
            .apply()
    }

    private fun loadPending(context: Context): List<PendingCommand> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PENDING, null) ?: return emptyList()
        val now = System.currentTimeMillis()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { PendingCommand.fromJson(it) }
            }.filterNot { CommandRetryPolicy.isExpired(it.createdAt, now) }
        }.getOrDefault(emptyList())
    }

    private fun loadFailed(context: Context): CommandAck? {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_FAILED, null) ?: return null
        return CommandAck.fromJson(raw)
    }

    internal fun newCommandId(): String = CommandIds.new()
}
