package com.pieceofsheit.watchremote.phone

import android.content.Context
import com.pieceofsheit.watchremote.shared.Routine
import com.pieceofsheit.watchremote.shared.RoutineStep
import com.pieceofsheit.watchremote.shared.StepType

object RoutineText {
    fun describe(context: Context, step: RoutineStep): String = when (step.type) {
        StepType.VOLUME_UP -> "Volume up"
        StepType.VOLUME_DOWN -> "Volume down"
        StepType.VOLUME_SET -> "Volume to ${step.value ?: 50}%"
        StepType.VOLUME_MUTE -> "Mute volume"
        StepType.VOLUME_UNMUTE -> "Unmute volume"
        StepType.VOLUME_MUTE_TOGGLE -> "Toggle mute"
        StepType.RINGER_NORMAL -> "Ringer: normal"
        StepType.RINGER_VIBRATE -> "Ringer: vibrate"
        StepType.RINGER_SILENT -> "Ringer: silent"
        StepType.DND_ON -> "Do Not Disturb on"
        StepType.DND_OFF -> "Do Not Disturb off"
        StepType.FLASHLIGHT_ON -> "Flashlight on"
        StepType.FLASHLIGHT_OFF -> "Flashlight off"
        StepType.FLASHLIGHT_TOGGLE -> "Toggle flashlight"
        StepType.MEDIA_PLAY -> "Play"
        StepType.MEDIA_PAUSE -> "Pause"
        StepType.MEDIA_PLAY_PAUSE -> "Play/pause"
        StepType.MEDIA_NEXT -> "Next track"
        StepType.MEDIA_PREV -> "Previous track"
        StepType.MEDIA_STOP -> "Stop media"
        StepType.MEDIA_FAST_FORWARD -> "Fast forward"
        StepType.MEDIA_REWIND -> "Rewind"
        StepType.OPEN_APP -> "Open ${appLabel(context, step.text, step.label)}"
        StepType.OPEN_URL -> "Open ${step.text ?: "link"}"
        StepType.BRIGHTNESS_SET -> "Brightness to ${step.value ?: 50}%"
        StepType.FIND_PHONE_START -> "Ring phone"
        StepType.FIND_PHONE_STOP -> "Stop ringing"
        StepType.VIBRATE -> "Vibrate ${step.value ?: 500} ms"
        StepType.DELAY -> "Wait ${step.value ?: 1_000} ms"
        StepType.ACCESSIBILITY_CLICK -> "Tap ${tapLabel(step)}"
        StepType.ACCESSIBILITY_LONG_CLICK -> "Long-press ${tapLabel(step)}"
        StepType.ACCESSIBILITY_SET_TEXT -> "Type ${step.text ?: "text"}"
        StepType.ACCESSIBILITY_SCROLL_FORWARD -> "Scroll down"
        StepType.ACCESSIBILITY_SCROLL_BACKWARD -> "Scroll up"
        StepType.LOCK_PHONE -> "Lock phone"
        StepType.WAKE_PHONE -> "Wake phone"
        StepType.UNLOCK_PHONE -> "Unlock phone"
        else -> step.type
    }

    fun summary(context: Context, routine: Routine): String {
        val preview = routine.steps.take(3).joinToString(" → ") { describe(context, it) }
        val more = if (routine.steps.size > 3) " → …" else ""
        val repeat = if (routine.repeat > 1) "  ·  ×${routine.repeat}" else ""
        return preview + more + repeat
    }

    private fun tapLabel(step: RoutineStep): String {
        val selector = NodeSelector.fromJson(step.selector)
        return selector?.text
            ?: selector?.desc
            ?: selector?.viewId?.substringAfterLast('/')
            ?: selector?.cls?.substringAfterLast('.')
            ?: "element"
    }

    private fun appLabel(
        context: Context,
        packageName: String?,
        fallbackLabel: String? = null,
    ): String = when (val lookup = InstalledApps.resolve(context, packageName, fallbackLabel)) {
        is AppLookup.Available -> lookup.label
        is AppLookup.Unavailable -> "${lookup.displayName} (unavailable)"
    }
}
