package com.pieceofsheit.watchremote.phone

import com.pieceofsheit.watchremote.shared.StepType
import org.junit.Assert.assertEquals
import org.junit.Test

class RoutineTemplatesTest {
    @Test fun hasThreeTemplates() {
        assertEquals(listOf("sos", "hide", "find-phone"), RoutineTemplates.all.map { it.key })
    }

    @Test fun sosRingsBeforeFlashlight() {
        val types = RoutineTemplates.all.first { it.key == "sos" }.steps.map { it.type }
        assertEquals(
            listOf(
                StepType.VOLUME_SET,
                StepType.RINGER_NORMAL,
                StepType.FIND_PHONE_START,
                StepType.FLASHLIGHT_ON,
            ),
            types,
        )
        assertEquals(100, RoutineTemplates.all.first { it.key == "sos" }.steps[0].value)
    }

    @Test fun hideMutesBeforePermissionSteps() {
        val types = RoutineTemplates.all.first { it.key == "hide" }.steps.map { it.type }
        assertEquals(StepType.VOLUME_MUTE, types.first())
        assertEquals(StepType.RINGER_SILENT, types[1])
        assertEquals(StepType.BRIGHTNESS_SET, types[3])
        assertEquals(5, RoutineTemplates.all.first { it.key == "hide" }.steps[3].value)
    }

    @Test fun findPhoneRingsAtFullVolume() {
        val steps = RoutineTemplates.all.first { it.key == "find-phone" }.steps
        assertEquals(StepType.VOLUME_SET, steps[0].type)
        assertEquals(100, steps[0].value)
        assertEquals(StepType.RINGER_NORMAL, steps[1].type)
        assertEquals(StepType.FIND_PHONE_START, steps[2].type)
    }
}
