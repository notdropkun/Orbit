package com.pieceofsheit.watchremote.shared

import org.json.JSONArray
import org.json.JSONObject

/** Data Layer paths. Both apps must use the same values. */
object Paths {
    const val COMMAND = "/remote/command"
    const val COMMAND_ACK = "/remote/command/ack"
    const val STATUS = "/remote/status"
    const val ROUTINES = "/remote/routines"
    const val APPS = "/remote/apps"
    const val BATTERY_REQUEST = "/remote/battery/request"
    const val BATTERY = "/remote/battery"
    const val ECOSYSTEM = "/remote/ecosystem"
    const val WATCH_ACTION = "/remote/watch/action"
    const val WATCH_ACTION_ACK = "/remote/watch/action/ack"
    const val RELAY_PC = "/remote/relay/pc"
    const val RELAY_PHONE = "/remote/relay/phone"
}

/** Wear OS capabilities declared in each app's res/values/wear.xml. */
object Capabilities {
    const val PHONE = "watch_remote_phone"
    const val WATCH = "watch_remote_watch"
}

/** Every command the watch can send, plus every step a routine can contain. */
object StepType {
    const val VOLUME_UP = "VOLUME_UP"
    const val VOLUME_DOWN = "VOLUME_DOWN"
    const val VOLUME_SET = "VOLUME_SET"
    const val VOLUME_MUTE = "VOLUME_MUTE"
    const val VOLUME_UNMUTE = "VOLUME_UNMUTE"
    const val VOLUME_MUTE_TOGGLE = "VOLUME_MUTE_TOGGLE"

    const val RINGER_NORMAL = "RINGER_NORMAL"
    const val RINGER_VIBRATE = "RINGER_VIBRATE"
    const val RINGER_SILENT = "RINGER_SILENT"

    const val DND_ON = "DND_ON"
    const val DND_OFF = "DND_OFF"

    const val FLASHLIGHT_ON = "FLASHLIGHT_ON"
    const val FLASHLIGHT_OFF = "FLASHLIGHT_OFF"
    const val FLASHLIGHT_TOGGLE = "FLASHLIGHT_TOGGLE"

    const val MEDIA_PLAY = "MEDIA_PLAY"
    const val MEDIA_PAUSE = "MEDIA_PAUSE"
    const val MEDIA_PLAY_PAUSE = "MEDIA_PLAY_PAUSE"
    const val MEDIA_NEXT = "MEDIA_NEXT"
    const val MEDIA_PREV = "MEDIA_PREV"
    const val MEDIA_STOP = "MEDIA_STOP"
    const val MEDIA_FAST_FORWARD = "MEDIA_FAST_FORWARD"
    const val MEDIA_REWIND = "MEDIA_REWIND"

    const val OPEN_APP = "OPEN_APP"
    const val OPEN_URL = "OPEN_URL"
    const val BRIGHTNESS_SET = "BRIGHTNESS_SET"

    const val FIND_PHONE_START = "FIND_PHONE_START"
    const val FIND_PHONE_STOP = "FIND_PHONE_STOP"

    const val VIBRATE = "VIBRATE"
    const val DELAY = "DELAY"

    const val ACCESSIBILITY_CLICK = "ACCESSIBILITY_CLICK"
    const val ACCESSIBILITY_LONG_CLICK = "ACCESSIBILITY_LONG_CLICK"
    const val ACCESSIBILITY_SET_TEXT = "ACCESSIBILITY_SET_TEXT"
    const val ACCESSIBILITY_SCROLL_FORWARD = "ACCESSIBILITY_SCROLL_FORWARD"
    const val ACCESSIBILITY_SCROLL_BACKWARD = "ACCESSIBILITY_SCROLL_BACKWARD"
    const val LOCK_PHONE = "LOCK_PHONE"
    const val WAKE_PHONE = "WAKE_PHONE"
    const val UNLOCK_PHONE = "UNLOCK_PHONE"
    const val CLOSE_ALL_APPS = "CLOSE_ALL_APPS"
    const val MINIMIZE_ALL_APPS = "MINIMIZE_ALL_APPS"

    // Control messages (not routine steps).
    const val GET_STATUS = "GET_STATUS"
    const val GET_ROUTINES = "GET_ROUTINES"
    const val GET_APPS = "GET_APPS"
    const val RUN_ROUTINE = "RUN_ROUTINE"
    const val SAVE_ROUTINE = "SAVE_ROUTINE"
    const val DELETE_ROUTINE = "DELETE_ROUTINE"
    const val START_RECORD = "START_RECORD"
    const val STOP_RECORD = "STOP_RECORD"
}

data class RemoteCommand(
    val cmd: String,
    val value: Int? = null,
    val id: String? = null,
    val payload: String? = null,
    val watchBatteryPercent: Int? = null,
    val watchCharging: Boolean? = null,
    /** Per-transmission id used for acknowledgement and duplicate suppression. */
    val commandId: String? = null,
) {
    fun toJson(): String = JSONObject().apply {
        put("cmd", cmd)
        value?.let { put("value", it) }
        id?.let { put("id", it) }
        payload?.let { put("payload", it) }
        watchBatteryPercent?.let { put("battery", it) }
        watchCharging?.let { put("charging", it) }
        commandId?.let { put("cid", it) }
    }.toString()

    companion object {
        fun fromJson(raw: String): RemoteCommand? = runCatching {
            val obj = JSONObject(raw)
            val cmd = obj.optString("cmd").trim()
            if (cmd.isEmpty()) {
                null
            } else {
                RemoteCommand(
                    cmd = cmd,
                    value = if (obj.has("value") && !obj.isNull("value")) obj.optInt("value") else null,
                    id = obj.optString("id").takeIf { it.isNotBlank() },
                    payload = obj.optString("payload").takeIf { it.isNotBlank() },
                    watchBatteryPercent = if (obj.has("battery") && !obj.isNull("battery")) {
                        obj.optInt("battery")
                    } else {
                        null
                    },
                    watchCharging = if (obj.has("charging") && !obj.isNull("charging")) {
                        obj.optBoolean("charging")
                    } else {
                        null
                    },
                    commandId = obj.optString("cid").takeIf { it.isNotBlank() },
                )
            }
        }.getOrNull()
    }
}

data class PhoneStatus(
    val connected: Boolean = false,
    val volumePercent: Int = 0,
    val ringerMode: String = "normal",
    val torchOn: Boolean = false,
    val mediaPlaying: Boolean = false,
    val notificationAccess: Boolean = false,
    val dndAccess: Boolean = false,
    val cameraPermission: Boolean = false,
    val batteryPercent: Int = -1,
    val batteryCharging: Boolean = false,
    val secureLock: Boolean = false,
    val recording: Boolean = false,
    val recordedSteps: Int = 0,
    val message: String? = null,
    val dndOn: Boolean = false,
    val mediaTitle: String? = null,
    val mediaArtist: String? = null,
    val mediaSource: String? = null,
    val freeBytes: Long? = null,
    val name: String? = null,
) {
    fun toJson(): String = JSONObject().apply {
        put("connected", connected)
        put("volumePercent", volumePercent)
        put("ringerMode", ringerMode)
        put("torchOn", torchOn)
        put("mediaPlaying", mediaPlaying)
        put("notificationAccess", notificationAccess)
        put("dndAccess", dndAccess)
        put("cameraPermission", cameraPermission)
        put("battery", batteryPercent)
        put("charging", batteryCharging)
        put("secureLock", secureLock)
        put("recording", recording)
        put("recordedSteps", recordedSteps)
        message?.let { put("message", it) }
        put("dndOn", dndOn)
        mediaTitle?.takeIf { it.isNotBlank() }?.let { put("mediaTitle", it.take(160)) }
        mediaArtist?.takeIf { it.isNotBlank() }?.let { put("mediaArtist", it.take(160)) }
        mediaSource?.takeIf { it.isNotBlank() }?.let { put("mediaSource", it.take(80)) }
        freeBytes?.let { put("freeBytes", it.coerceAtLeast(0L)) }
        name?.takeIf { it.isNotBlank() }?.let { put("name", it.trim().take(80)) }
    }.toString()

    companion object {
        fun fromJson(raw: String): PhoneStatus? = runCatching {
            val obj = JSONObject(raw)
            PhoneStatus(
                connected = obj.optBoolean("connected", false),
                volumePercent = obj.optInt("volumePercent", 0),
                ringerMode = obj.optString("ringerMode", "normal"),
                torchOn = obj.optBoolean("torchOn", false),
                mediaPlaying = obj.optBoolean("mediaPlaying", false),
                notificationAccess = obj.optBoolean("notificationAccess", false),
                dndAccess = obj.optBoolean("dndAccess", false),
                cameraPermission = obj.optBoolean("cameraPermission", false),
                batteryPercent = obj.optInt("battery", -1),
                batteryCharging = obj.optBoolean("charging", false),
                secureLock = obj.optBoolean("secureLock", false),
                recording = obj.optBoolean("recording", false),
                recordedSteps = obj.optInt("recordedSteps", 0),
                message = obj.optString("message").takeIf { it.isNotBlank() },
                dndOn = obj.optBoolean("dndOn", false),
                mediaTitle = obj.optString("mediaTitle").takeIf { it.isNotBlank() },
                mediaArtist = obj.optString("mediaArtist").takeIf { it.isNotBlank() },
                mediaSource = obj.optString("mediaSource").takeIf { it.isNotBlank() },
                freeBytes = if (obj.has("freeBytes") && !obj.isNull("freeBytes")) {
                    obj.optLong("freeBytes").coerceAtLeast(0L)
                } else {
                    null
                },
                name = obj.optString("name").trim().takeIf { it.isNotEmpty() }?.take(80),
            )
        }.getOrNull()
    }
}

data class RoutineStep(
    val type: String,
    val value: Int? = null,
    val text: String? = null,
    val label: String? = null,
    val x: Int? = null,
    val y: Int? = null,
    val selector: String? = null,
    val action: String? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("type", type)
        value?.let { put("value", it) }
        text?.let { put("text", it) }
        label?.let { put("label", it) }
        x?.let { put("x", it) }
        y?.let { put("y", it) }
        selector?.let { put("selector", it) }
        action?.let { put("action", it) }
    }

    companion object {
        fun fromJson(obj: JSONObject): RoutineStep? {
            val type = obj.optString("type").trim()
            if (type.isEmpty()) return null
            return RoutineStep(
                type = type,
                value = if (obj.has("value") && !obj.isNull("value")) obj.optInt("value") else null,
                text = obj.optString("text").takeIf { it.isNotBlank() },
                label = obj.optString("label").takeIf { it.isNotBlank() },
                x = if (obj.has("x") && !obj.isNull("x")) obj.optInt("x").coerceIn(0, 10_000) else null,
                y = if (obj.has("y") && !obj.isNull("y")) obj.optInt("y").coerceIn(0, 10_000) else null,
                selector = obj.optString("selector").takeIf { it.isNotBlank() },
                action = obj.optString("action").takeIf { it.isNotBlank() },
            )
        }
    }
}

data class WatchBattery(
    val percent: Int,
    val charging: Boolean,
) {
    fun toJson(): String = JSONObject().apply {
        put("percent", percent.coerceIn(0, 100))
        put("charging", charging)
    }.toString()

    companion object {
        fun fromJson(raw: String?): WatchBattery? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                if (!obj.has("percent")) return@runCatching null
                WatchBattery(
                    percent = obj.optInt("percent").coerceIn(0, 100),
                    charging = obj.optBoolean("charging", false),
                )
            }.getOrNull()
        }
    }
}

data class Routine(
    val id: String,
    val name: String,
    val steps: List<RoutineStep>,
    val repeat: Int = 1,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("repeat", repeat)
        put("steps", JSONArray().apply { steps.forEach { put(it.toJson()) } })
    }

    companion object {
        fun fromJson(obj: JSONObject): Routine? {
            val id = obj.optString("id").trim()
            val name = obj.optString("name").trim()
            if (id.isEmpty() || name.isEmpty()) return null
            val array = obj.optJSONArray("steps") ?: JSONArray()
            val steps = (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { RoutineStep.fromJson(it) }
            }
            return Routine(
                id = id,
                name = name,
                steps = steps,
                repeat = obj.optInt("repeat", 1).coerceIn(1, 20),
            )
        }

        fun listToJson(routines: List<Routine>): String =
            JSONArray().apply { routines.forEach { put(it.toJson()) } }.toString()

        fun listFromJson(raw: String?): List<Routine> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(raw)
                (0 until array.length()).mapNotNull { index ->
                    array.optJSONObject(index)?.let { fromJson(it) }
                }
            }.getOrDefault(emptyList())
        }
    }
}

data class InstalledApp(
    val packageName: String,
    val label: String,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("pkg", packageName)
        put("label", label)
    }

    companion object {
        fun fromJson(obj: JSONObject): InstalledApp? {
            val pkg = obj.optString("pkg").trim()
            val label = obj.optString("label").trim()
            if (pkg.isEmpty() || label.isEmpty()) return null
            return InstalledApp(packageName = pkg, label = label)
        }

        fun listToJson(apps: List<InstalledApp>): String =
            JSONArray().apply { apps.forEach { put(it.toJson()) } }.toString()

        fun listFromJson(raw: String?): List<InstalledApp> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(raw)
                (0 until array.length()).mapNotNull { index ->
                    array.optJSONObject(index)?.let { fromJson(it) }
                }
            }.getOrDefault(emptyList())
        }
    }
}

object RoutineValidator {
    const val MIN_DELAY_MS = 100
    const val MAX_DELAY_MS = 60_000
    const val MIN_VIBRATE_MS = 50
    const val MAX_VIBRATE_MS = 5_000

    fun validate(routine: Routine): String? {
        if (routine.name.isBlank()) return "Enter a routine name"
        if (routine.steps.isEmpty()) return "Add at least one step"
        if (routine.repeat !in 1..20) return "Repeat count must be between 1 and 20"
        routine.steps.forEachIndexed { index, step ->
            val err = validateStep(step, index + 1)
            if (err != null) return err
        }
        return null
    }

    fun validateStep(step: RoutineStep, stepNumber: Int = 1): String? = when (step.type) {
        StepType.DELAY -> {
            val ms = step.value
            if (ms == null || ms !in MIN_DELAY_MS..MAX_DELAY_MS) {
                "Step $stepNumber: wait must be $MIN_DELAY_MS–$MAX_DELAY_MS ms"
            } else null
        }
        StepType.VIBRATE -> {
            val ms = step.value
            if (ms == null || ms !in MIN_VIBRATE_MS..MAX_VIBRATE_MS) {
                "Step $stepNumber: vibrate must be $MIN_VIBRATE_MS–$MAX_VIBRATE_MS ms"
            } else null
        }
        StepType.VOLUME_SET, StepType.BRIGHTNESS_SET -> {
            val pct = step.value
            if (pct == null || pct !in 0..100) {
                "Step $stepNumber: percent must be 0–100"
            } else null
        }
        StepType.OPEN_APP -> {
            if (step.text.isNullOrBlank()) "Step $stepNumber: select an app" else null
        }
        StepType.OPEN_URL -> {
            val url = step.text?.trim().orEmpty()
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                "Step $stepNumber: link must start with http:// or https://"
            } else null
        }
        StepType.ACCESSIBILITY_SET_TEXT -> {
            if (step.text.isNullOrBlank()) "Step $stepNumber: enter text to type" else null
        }
        StepType.ACCESSIBILITY_CLICK,
        StepType.ACCESSIBILITY_LONG_CLICK,
        StepType.ACCESSIBILITY_SCROLL_FORWARD,
        StepType.ACCESSIBILITY_SCROLL_BACKWARD -> {
            if (step.selector.isNullOrBlank() && (step.x == null || step.y == null)) {
                "Step $stepNumber: recorded target is missing"
            } else null
        }
        else -> null
    }
}
