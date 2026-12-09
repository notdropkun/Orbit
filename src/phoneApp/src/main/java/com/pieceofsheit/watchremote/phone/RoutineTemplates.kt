package com.pieceofsheit.watchremote.phone

import com.pieceofsheit.watchremote.shared.RoutineStep
import com.pieceofsheit.watchremote.shared.StepType

data class RoutineTemplate(
    val key: String,
    val name: String,
    val description: String,
    val steps: List<RoutineStep>,
)

object RoutineTemplates {
    val all: List<RoutineTemplate> = listOf(
        RoutineTemplate(
            key = "sos",
            name = "SOS",
            description = "Full volume, normal ringer, ring the phone, then flashlight.",
            steps = listOf(
                RoutineStep(StepType.VOLUME_SET, 100),
                RoutineStep(StepType.RINGER_NORMAL),
                RoutineStep(StepType.FIND_PHONE_START),
                RoutineStep(StepType.FLASHLIGHT_ON),
            ),
        ),
        RoutineTemplate(
            key = "hide",
            name = "Hide",
            description = "Mute first, then silence, DND, dim screen and stop playback.",
            steps = listOf(
                RoutineStep(StepType.VOLUME_MUTE),
                RoutineStep(StepType.RINGER_SILENT),
                RoutineStep(StepType.DND_ON),
                RoutineStep(StepType.BRIGHTNESS_SET, 5),
                RoutineStep(StepType.FLASHLIGHT_OFF),
                RoutineStep(StepType.MEDIA_PAUSE),
            ),
        ),
        RoutineTemplate(
            key = "find-phone",
            name = "Can't Find My Phone",
            description = "Full volume, normal ringer, then ring the phone.",
            steps = listOf(
                RoutineStep(StepType.VOLUME_SET, 100),
                RoutineStep(StepType.RINGER_NORMAL),
                RoutineStep(StepType.FIND_PHONE_START),
            ),
        ),
    )
}
