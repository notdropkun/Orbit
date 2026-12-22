package com.pieceofsheit.watchremote.shared

import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** Reliable command acknowledgement returned by the phone. */
data class CommandAck(
    val commandId: String,
    val cmd: String,
    val ok: Boolean,
    val message: String? = null,
    val duplicate: Boolean = false,
    val at: Long = System.currentTimeMillis(),
) {
    fun toJson(): String = JSONObject().apply {
        put("cid", commandId)
        put("cmd", cmd)
        put("ok", ok)
        message?.takeIf { it.isNotBlank() }?.let { put("message", it.take(240)) }
        put("duplicate", duplicate)
        put("at", at)
    }.toString()

    companion object {
        fun fromJson(raw: String?): CommandAck? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val cid = obj.optString("cid").trim()
                val cmd = obj.optString("cmd").trim()
                if (cid.isEmpty() || cmd.isEmpty()) return@runCatching null
                CommandAck(
                    commandId = cid.take(80),
                    cmd = cmd.take(80),
                    ok = obj.optBoolean("ok", false),
                    message = obj.optString("message").trim().takeIf { it.isNotEmpty() }?.take(240),
                    duplicate = obj.optBoolean("duplicate", false),
                    at = obj.optLong("at", System.currentTimeMillis()),
                )
            }.getOrNull()
        }
    }
}

object CommandIds {
    fun new(): String = "cmd-" + UUID.randomUUID().toString().replace("-", "").take(24)
}

data class NowPlaying(
    val title: String,
    val artist: String? = null,
    val playing: Boolean = false,
    val source: String = "phone",
    val packageName: String? = null,
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("title", title.take(160))
        artist?.takeIf { it.isNotBlank() }?.let { put("artist", it.take(160)) }
        put("playing", playing)
        put("source", source.take(24))
        packageName?.takeIf { it.isNotBlank() }?.let { put("packageName", it.take(120)) }
    }

    fun toJson(): String = toJsonObject().toString()

    companion object {
        fun fromJsonObject(obj: JSONObject?): NowPlaying? {
            if (obj == null) return null
            val title = obj.optString("title").trim()
            if (title.isEmpty()) return null
            return NowPlaying(
                title = title.take(160),
                artist = obj.optString("artist").trim().takeIf { it.isNotEmpty() }?.take(160),
                playing = obj.optBoolean("playing", false),
                source = obj.optString("source", "phone").trim().takeIf { it.isNotEmpty() }?.take(24) ?: "phone",
                packageName = obj.optString("packageName").trim().takeIf { it.isNotEmpty() }?.take(120),
            )
        }

        fun fromJson(raw: String?): NowPlaying? {
            if (raw.isNullOrBlank()) return null
            return runCatching { fromJsonObject(JSONObject(raw)) }.getOrNull()
        }
    }
}

data class DeviceInfo(
    val role: String,
    val name: String? = null,
    val paired: Boolean = false,
    val connected: Boolean = false,
    val batteryPercent: Int? = null,
    val charging: Boolean? = null,
    val detail: String? = null,
    val freeBytes: Long? = null,
    val lastSeen: Long = System.currentTimeMillis(),
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("role", role)
        name?.takeIf { it.isNotBlank() }?.let { put("name", it.take(80)) }
        put("paired", paired)
        put("connected", connected)
        batteryPercent?.let { put("battery", it.coerceIn(0, 100)) }
        charging?.let { put("charging", it) }
        detail?.takeIf { it.isNotBlank() }?.let { put("detail", it.take(160)) }
        freeBytes?.let { put("freeBytes", it.coerceAtLeast(0L)) }
        put("lastSeen", lastSeen)
    }

    companion object {
        fun fromJsonObject(obj: JSONObject?): DeviceInfo? {
            if (obj == null) return null
            val role = obj.optString("role").trim()
            if (role.isEmpty()) return null
            return DeviceInfo(
                role = role.take(16),
                name = obj.optString("name").trim().takeIf { it.isNotEmpty() }?.take(80),
                paired = obj.optBoolean("paired", false),
                connected = obj.optBoolean("connected", false),
                batteryPercent = if (obj.has("battery") && !obj.isNull("battery")) {
                    obj.optInt("battery").coerceIn(0, 100)
                } else {
                    null
                },
                charging = if (obj.has("charging") && !obj.isNull("charging")) {
                    obj.optBoolean("charging")
                } else {
                    null
                },
                detail = obj.optString("detail").trim().takeIf { it.isNotEmpty() }?.take(160),
                freeBytes = if (obj.has("freeBytes") && !obj.isNull("freeBytes")) {
                    obj.optLong("freeBytes").coerceAtLeast(0L)
                } else {
                    null
                },
                lastSeen = obj.optLong("lastSeen", System.currentTimeMillis()),
            )
        }

        fun fromJson(raw: String?): DeviceInfo? {
            if (raw.isNullOrBlank()) return null
            return runCatching { fromJsonObject(JSONObject(raw)) }.getOrNull()
        }
    }
}

/**
 * Small snapshot the watch shares with the phone and PC so every Orbit screen
 * can show the rest of the ecosystem without polling each device directly.
 */
data class EcosystemSnapshot(
    val watch: DeviceInfo,
    val phone: DeviceInfo? = null,
    val pc: DeviceInfo? = null,
    val tv: DeviceInfo? = null,
    val watchNowPlaying: NowPlaying? = null,
    val pcNowPlaying: NowPlaying? = null,
    val watchFiles: List<String> = emptyList(),
    val watchAudio: List<String> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    fun toJson(): String = JSONObject().apply {
        put("watch", watch.toJsonObject())
        phone?.let { put("phone", it.toJsonObject()) }
        pc?.let { put("pc", it.toJsonObject()) }
        tv?.let { put("tv", it.toJsonObject()) }
        watchNowPlaying?.let { put("watchNowPlaying", it.toJsonObject()) }
        pcNowPlaying?.let { put("pcNowPlaying", it.toJsonObject()) }
        put("watchFiles", JSONArray().apply { watchFiles.take(100).forEach { put(it.take(120)) } })
        put("watchAudio", JSONArray().apply { watchAudio.take(200).forEach { put(it.take(120)) } })
        put("updatedAt", updatedAt)
    }.toString()

    companion object {
        fun fromJson(raw: String?): EcosystemSnapshot? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val watch = DeviceInfo.fromJsonObject(obj.optJSONObject("watch")) ?: return@runCatching null
                EcosystemSnapshot(
                    watch = watch,
                    phone = DeviceInfo.fromJsonObject(obj.optJSONObject("phone")),
                    pc = DeviceInfo.fromJsonObject(obj.optJSONObject("pc")),
                    tv = DeviceInfo.fromJsonObject(obj.optJSONObject("tv")),
                    watchNowPlaying = NowPlaying.fromJsonObject(obj.optJSONObject("watchNowPlaying")),
                    pcNowPlaying = NowPlaying.fromJsonObject(obj.optJSONObject("pcNowPlaying")),
                    watchFiles = stringList(obj.optJSONArray("watchFiles")),
                    watchAudio = stringList(obj.optJSONArray("watchAudio")),
                    updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                )
            }.getOrNull()
        }

        private fun stringList(array: JSONArray?): List<String> {
            if (array == null) return emptyList()
            return (0 until array.length()).mapNotNull { index ->
                array.optString(index).trim().takeIf { it.isNotEmpty() }?.take(120)
            }
        }
    }
}

/** Fixed, approved set of watch actions a trusted controller may request. */
object WatchActionType {
    const val RING = "RING"
    const val SEND_TEXT = "SEND_TEXT"
    const val SET_TIMER = "SET_TIMER"
    const val OPEN_SCREEN = "OPEN_SCREEN"
    const val MUTE_CUES = "MUTE_CUES"
    const val MEDIA_CONTROL = "MEDIA_CONTROL"
    const val GET_STATUS = "GET_STATUS"
    const val WATCH_MUTE = "WATCH_MUTE"
    const val INSTALL_APK = "INSTALL_APK"
    const val CLEAN_RAM = "CLEAN_RAM"

    val ALL: Set<String> = setOf(
        RING,
        SEND_TEXT,
        SET_TIMER,
        OPEN_SCREEN,
        MUTE_CUES,
        MEDIA_CONTROL,
        GET_STATUS,
        WATCH_MUTE,
        INSTALL_APK,
        CLEAN_RAM,
    )
}

object WatchActionRules {
    const val MAX_TEXT_CHARS = 500
    const val MIN_TIMER_SECONDS = 1
    const val MAX_TIMER_SECONDS = 86_400
    const val MAX_ACTIONS_PER_MINUTE = 10
    const val MAX_ID_CHARS = 64

    val ALLOWED_SCREENS = setOf("music", "files", "voice", "settings", "hub", "android", "windows")
    val ALLOWED_MEDIA = setOf("play_pause", "play", "pause", "next", "prev")
    val ALLOWED_MUTE_MODES = setOf("on", "off", "toggle")

    fun validationError(request: WatchActionRequest): String? {
        if (request.id.isBlank() || request.id.length > MAX_ID_CHARS) return "Invalid action id"
        if (request.controllerId.isBlank() || request.controllerId.length > 80) return "Invalid controller"
        if (request.action !in WatchActionType.ALL) return "Action not allowed"
        return when (request.action) {
            WatchActionType.SEND_TEXT -> {
                val text = request.payload.orEmpty()
                when {
                    text.isBlank() -> "Text is empty"
                    text.length > MAX_TEXT_CHARS -> "Text is too long"
                    else -> null
                }
            }
            WatchActionType.SET_TIMER -> {
                val seconds = request.value
                if (seconds == null || seconds !in MIN_TIMER_SECONDS..MAX_TIMER_SECONDS) {
                    "Timer must be between 1 second and 24 hours"
                } else {
                    null
                }
            }
            WatchActionType.OPEN_SCREEN -> {
                if (request.payload?.trim()?.lowercase() !in ALLOWED_SCREENS) "Screen not allowed" else null
            }
            WatchActionType.MEDIA_CONTROL -> {
                if (request.payload?.trim()?.lowercase() !in ALLOWED_MEDIA) "Media command not allowed" else null
            }
            WatchActionType.MUTE_CUES, WatchActionType.WATCH_MUTE -> {
                val mode = request.payload?.trim()?.lowercase()
                if (mode != null && mode !in ALLOWED_MUTE_MODES) "Mute mode not allowed" else null
            }
            WatchActionType.INSTALL_APK -> {
                val id = request.payload?.trim().orEmpty()
                if (id.isEmpty() || !BeamPaths.isSafeId(id)) "Invalid APK id" else null
            }
            else -> null
        }
    }
}

data class WatchActionRequest(
    val id: String,
    val controllerId: String,
    val controllerName: String? = null,
    val action: String,
    val value: Int? = null,
    val payload: String? = null,
    val at: Long = System.currentTimeMillis(),
) {
    fun toJson(): String = JSONObject().apply {
        put("id", id.take(WatchActionRules.MAX_ID_CHARS))
        put("controllerId", controllerId.take(80))
        controllerName?.takeIf { it.isNotBlank() }?.let { put("controllerName", it.take(80)) }
        put("action", action)
        value?.let { put("value", it) }
        payload?.take(4000)?.let { put("payload", it) }
        put("at", at)
    }.toString()

    companion object {
        fun fromJson(raw: String?): WatchActionRequest? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val id = obj.optString("id").trim()
                val controllerId = obj.optString("controllerId").trim()
                val action = obj.optString("action").trim().uppercase()
                if (id.isEmpty() || controllerId.isEmpty() || action.isEmpty()) return@runCatching null
                WatchActionRequest(
                    id = id,
                    controllerId = controllerId,
                    controllerName = obj.optString("controllerName").trim().takeIf { it.isNotEmpty() },
                    action = action,
                    value = if (obj.has("value") && !obj.isNull("value")) obj.optInt("value") else null,
                    payload = if (obj.has("payload") && !obj.isNull("payload")) obj.optString("payload") else null,
                    at = obj.optLong("at", System.currentTimeMillis()),
                )
            }.getOrNull()
        }

        fun create(controllerId: String, controllerName: String?, action: String, value: Int? = null, payload: String? = null): WatchActionRequest =
            WatchActionRequest(
                id = "act-" + UUID.randomUUID().toString().replace("-", "").take(20),
                controllerId = controllerId,
                controllerName = controllerName,
                action = action,
                value = value,
                payload = payload,
            )
    }
}

data class WatchActionResponse(
    val id: String,
    val action: String,
    val ok: Boolean,
    val message: String? = null,
    val data: String? = null,
    val pendingApproval: Boolean = false,
) {
    fun toJson(): String = JSONObject().apply {
        put("id", id)
        put("action", action)
        put("ok", ok)
        message?.takeIf { it.isNotBlank() }?.let { put("message", it.take(240)) }
        data?.takeIf { it.isNotBlank() }?.let { put("data", it.take(4000)) }
        put("pendingApproval", pendingApproval)
    }.toString()

    companion object {
        fun fromJson(raw: String?): WatchActionResponse? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val id = obj.optString("id").trim()
                val action = obj.optString("action").trim()
                if (id.isEmpty() || action.isEmpty()) return@runCatching null
                WatchActionResponse(
                    id = id,
                    action = action,
                    ok = obj.optBoolean("ok", false),
                    message = obj.optString("message").trim().takeIf { it.isNotEmpty() },
                    data = obj.optString("data").takeIf { it.isNotEmpty() },
                    pendingApproval = obj.optBoolean("pendingApproval", false),
                )
            }.getOrNull()
        }
    }
}

data class ControllerGrant(
    val controllerId: String,
    val name: String? = null,
    val grantedAt: Long = System.currentTimeMillis(),
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("controllerId", controllerId)
        name?.let { put("name", it) }
        put("grantedAt", grantedAt)
    }

    companion object {
        fun fromJsonObject(obj: JSONObject?): ControllerGrant? {
            if (obj == null) return null
            val id = obj.optString("controllerId").trim()
            if (id.isEmpty()) return null
            return ControllerGrant(
                controllerId = id,
                name = obj.optString("name").trim().takeIf { it.isNotEmpty() },
                grantedAt = obj.optLong("grantedAt", System.currentTimeMillis()),
            )
        }
    }
}

/** Token-bucket style limiter shared by the watch action handler. */
class WatchActionRateLimiter(
    private val maxActions: Int = WatchActionRules.MAX_ACTIONS_PER_MINUTE,
    private val windowMs: Long = 60_000L,
) {
    private val attempts = mutableMapOf<String, ArrayDeque<Long>>()

    @Synchronized
    fun allow(key: String, now: Long = System.currentTimeMillis()): Boolean {
        val queue = attempts.getOrPut(key) { ArrayDeque() }
        while (queue.isNotEmpty() && now - queue.first() >= windowMs) queue.removeFirst()
        if (queue.size >= maxActions) return false
        queue.addLast(now)
        return true
    }

    @Synchronized
    fun clear(key: String) {
        attempts.remove(key)
    }
}

/** Relay allowlists shared by the watch relay and the PC/phone senders. */
object RelayRules {
    val TO_PC: Set<String> = setOf(
        "MEDIA_PLAY_PAUSE",
        "MEDIA_NEXT",
        "MEDIA_PREV",
        "CLOSE_ALL_PC",
        "MINIMIZE_ALL_PC",
        "LOCK_PC",
        "FIND_PC",
    )

    val TO_PHONE: Set<String> = setOf(
        "LOCK_PHONE",
        "WAKE_PHONE",
        "FIND_PHONE_START",
        "FIND_PHONE_STOP",
        "MEDIA_PLAY_PAUSE",
        "MEDIA_NEXT",
        "MEDIA_PREV",
        "VOLUME_UP",
        "VOLUME_DOWN",
        "RINGER_SILENT",
        "RINGER_NORMAL",
        "DND_ON",
        "DND_OFF",
    )
}

/** Phone -> PC command relay passed through the watch while LAN is connected. */
data class RelayRequest(
    val id: String,
    val source: String,
    val command: String,
    val value: Int? = null,
    val text: String? = null,
) {
    fun toJson(): String = JSONObject().apply {
        put("id", id.take(80))
        put("source", source.take(24))
        put("command", command.take(80))
        value?.let { put("value", it) }
        text?.let { put("text", it.take(8192)) }
    }.toString()

    companion object {
        fun fromJson(raw: String?): RelayRequest? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val id = obj.optString("id").trim()
                val command = obj.optString("command").trim()
                if (id.isEmpty() || command.isEmpty()) return@runCatching null
                RelayRequest(
                    id = id.take(80),
                    source = obj.optString("source", "phone").take(24),
                    command = command.take(80),
                    value = if (obj.has("value") && !obj.isNull("value")) obj.optInt("value") else null,
                    text = if (obj.has("text") && !obj.isNull("text")) obj.optString("text").take(8192) else null,
                )
            }.getOrNull()
        }
    }
}
