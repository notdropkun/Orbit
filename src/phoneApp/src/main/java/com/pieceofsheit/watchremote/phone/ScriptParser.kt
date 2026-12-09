package com.pieceofsheit.watchremote.phone

import com.pieceofsheit.watchremote.shared.RoutineStep
import com.pieceofsheit.watchremote.shared.StepType

/**
 * Parses the optional text-script import in the routine editor.
 * One command per line; blank lines and lines starting with # are ignored.
 */
object ScriptParser {
    class ScriptException(message: String) : Exception(message)

    fun parse(text: String): List<RoutineStep> {
        val steps = mutableListOf<RoutineStep>()

        text.lineSequence().forEachIndexed { index, raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed

            val parts = line.split(Regex("\\s+"))
            val command = parts[0].lowercase()
            val arg = parts.getOrNull(1)?.lowercase()

            fun rest(): String = line.substringAfter(' ', "").trim()

            fun number(default: Int? = null): Int {
                val rawNumber = parts.getOrNull(1)
                if (rawNumber == null) {
                    return default ?: throw ScriptException(
                        "Line ${index + 1}: '$command' needs a number",
                    )
                }
                return rawNumber.toIntOrNull() ?: throw ScriptException(
                    "Line ${index + 1}: '$rawNumber' is not a number",
                )
            }

            when (command) {
                "volume" -> when (arg) {
                    "up" -> steps += RoutineStep(StepType.VOLUME_UP)
                    "down" -> steps += RoutineStep(StepType.VOLUME_DOWN)
                    "mute" -> steps += RoutineStep(StepType.VOLUME_MUTE)
                    "unmute" -> steps += RoutineStep(StepType.VOLUME_UNMUTE)
                    "toggle" -> steps += RoutineStep(StepType.VOLUME_MUTE_TOGGLE)
                    else -> steps += RoutineStep(
                        StepType.VOLUME_SET,
                        number().coerceIn(0, 100),
                    )
                }

                "dnd" -> steps += when (arg) {
                    "on" -> RoutineStep(StepType.DND_ON)
                    "off" -> RoutineStep(StepType.DND_OFF)
                    else -> throw ScriptException(
                        "Line ${index + 1}: dnd must be on or off",
                    )
                }

                "ringer" -> steps += when (arg) {
                    "normal" -> RoutineStep(StepType.RINGER_NORMAL)
                    "vibrate" -> RoutineStep(StepType.RINGER_VIBRATE)
                    "silent" -> RoutineStep(StepType.RINGER_SILENT)
                    else -> throw ScriptException(
                        "Line ${index + 1}: ringer must be normal, vibrate or silent",
                    )
                }

                "flashlight", "torch" -> steps += when (arg) {
                    "on" -> RoutineStep(StepType.FLASHLIGHT_ON)
                    "off" -> RoutineStep(StepType.FLASHLIGHT_OFF)
                    "toggle" -> RoutineStep(StepType.FLASHLIGHT_TOGGLE)
                    else -> throw ScriptException(
                        "Line ${index + 1}: flashlight must be on, off or toggle",
                    )
                }

                "media" -> steps += when (arg) {
                    "play" -> RoutineStep(StepType.MEDIA_PLAY)
                    "pause" -> RoutineStep(StepType.MEDIA_PAUSE)
                    "playpause", "toggle" -> RoutineStep(StepType.MEDIA_PLAY_PAUSE)
                    "next" -> RoutineStep(StepType.MEDIA_NEXT)
                    "prev", "previous" -> RoutineStep(StepType.MEDIA_PREV)
                    "stop" -> RoutineStep(StepType.MEDIA_STOP)
                    "ff", "forward" -> RoutineStep(StepType.MEDIA_FAST_FORWARD)
                    "rewind", "rw" -> RoutineStep(StepType.MEDIA_REWIND)
                    else -> throw ScriptException(
                        "Line ${index + 1}: media must be play, pause, playpause, next, " +
                            "prev, stop, ff or rewind",
                    )
                }

                "findphone", "find" -> steps += when (arg) {
                    "start", "on" -> RoutineStep(StepType.FIND_PHONE_START)
                    "stop", "off" -> RoutineStep(StepType.FIND_PHONE_STOP)
                    else -> throw ScriptException(
                        "Line ${index + 1}: findphone must be start or stop",
                    )
                }

                "vibrate" -> steps += RoutineStep(
                    StepType.VIBRATE,
                    number(500).coerceIn(50, 5_000),
                )

                "delay", "wait" -> steps += RoutineStep(
                    StepType.DELAY,
                    number(1_000).coerceIn(100, 10_000),
                )

                "brightness" -> steps += RoutineStep(
                    StepType.BRIGHTNESS_SET,
                    number().coerceIn(0, 100),
                )

                "openapp", "app" -> {
                    val packageName = rest()
                    if (packageName.isBlank()) {
                        throw ScriptException("Line ${index + 1}: openapp needs a package name")
                    }
                    steps += RoutineStep(StepType.OPEN_APP, text = packageName)
                }

                "openurl", "url" -> {
                    val url = rest()
                    if (url.isBlank()) {
                        throw ScriptException("Line ${index + 1}: openurl needs a link")
                    }
                    steps += RoutineStep(StepType.OPEN_URL, text = url)
                }

                else -> throw ScriptException("Line ${index + 1}: unknown command '$command'")
            }
        }

        if (steps.isEmpty()) throw ScriptException("No commands found.")
        return steps
    }
}
