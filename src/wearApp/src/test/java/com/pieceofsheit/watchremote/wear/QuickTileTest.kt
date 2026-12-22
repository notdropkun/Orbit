package com.pieceofsheit.watchremote.wear

import com.pieceofsheit.watchremote.shared.StepType
import com.pieceofsheit.watchremote.shared.TvNavKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickTileTest {
    @Test fun everyDeviceHasCuratedUniqueCommands() {
        QuickTileDevice.entries.forEach { device ->
            val commands = QuickTileCommands.forDevice(device)
            assertTrue(commands.isNotEmpty())
            assertEquals(commands.size, commands.map { it.id }.toSet().size)
            assertTrue(commands.all { it.label.isNotBlank() })
        }
    }

    @Test fun windowsCommandsStayInsideTheKnownCommandSet() {
        QuickTileCommands.forDevice(QuickTileDevice.PC).forEach { command ->
            assertTrue(command.id, command.id in PcCommand.ALL)
        }
    }

    @Test fun tvCommandsStayInsideTheKnownNavKeys() {
        QuickTileCommands.forDevice(QuickTileDevice.TV).forEach { command ->
            assertTrue(command.id, command.id in TvNavKey.ALL)
        }
    }

    @Test fun phoneCommandsStayInsideTheSupportedStepTypes() {
        val allowed = setOf(
            StepType.FIND_PHONE_START,
            StepType.MEDIA_PLAY_PAUSE,
            StepType.FLASHLIGHT_TOGGLE,
            StepType.DND_ON,
            StepType.LOCK_PHONE,
        )
        QuickTileCommands.forDevice(QuickTileDevice.PHONE).forEach { command ->
            assertTrue(command.id, command.id in allowed)
        }
    }

    @Test fun unknownCommandFallsBackToTheFirstCuratedCommand() {
        val first = QuickTileCommands.forDevice(QuickTileDevice.PC).first()
        assertEquals(first, QuickTileCommands.resolve(QuickTileDevice.PC, null))
        assertEquals(first, QuickTileCommands.resolve(QuickTileDevice.PC, "NOT_A_COMMAND"))
    }

    @Test fun unknownDeviceIdFallsBackToWindows() {
        assertEquals(QuickTileDevice.PC, QuickTileDevice.fromId("nope"))
        assertEquals(QuickTileDevice.TV, QuickTileDevice.fromId("tv"))
    }
}
