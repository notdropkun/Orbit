package com.pieceofsheit.watchremote.wear

import android.content.Context
import com.pieceofsheit.watchremote.shared.StepType
import com.pieceofsheit.watchremote.shared.TvNavKey

enum class QuickTileDevice(val id: String, val label: String) {
    PC("pc", "Windows"),
    PHONE("phone", "Phone"),
    TV("tv", "Android TV"),
    ;

    companion object {
        fun fromId(id: String?): QuickTileDevice =
            entries.firstOrNull { it.id == id } ?: PC
    }
}

data class QuickTileCommand(val id: String, val label: String)

/**
 * Curated commands only — the tile must never send arbitrary strings from
 * storage, so every id maps to a known, already-supported command.
 */
object QuickTileCommands {
    fun forDevice(device: QuickTileDevice): List<QuickTileCommand> = when (device) {
        QuickTileDevice.PC -> listOf(
            QuickTileCommand(PcCommand.MEDIA_PLAY_PAUSE, "Play / pause"),
            QuickTileCommand(PcCommand.MEDIA_NEXT, "Next track"),
            QuickTileCommand(PcCommand.MEDIA_PREV, "Previous track"),
            QuickTileCommand(PcCommand.LOCK_PC, "Lock PC"),
            QuickTileCommand(PcCommand.CLOSE_ALL_PC, "Close windows"),
        )
        QuickTileDevice.PHONE -> listOf(
            QuickTileCommand(StepType.FIND_PHONE_START, "Find phone"),
            QuickTileCommand(StepType.MEDIA_PLAY_PAUSE, "Play / pause"),
            QuickTileCommand(StepType.FLASHLIGHT_TOGGLE, "Flashlight"),
            QuickTileCommand(StepType.DND_ON, "Do not disturb"),
            QuickTileCommand(StepType.LOCK_PHONE, "Lock phone"),
        )
        QuickTileDevice.TV -> listOf(
            QuickTileCommand(TvNavKey.PLAY_PAUSE, "Play / pause"),
            QuickTileCommand(TvNavKey.BACK, "Back"),
            QuickTileCommand(TvNavKey.HOME, "Home"),
            QuickTileCommand(TvNavKey.MUTE, "Mute"),
            QuickTileCommand(TvNavKey.VOL_UP, "Volume up"),
        )
    }

    fun resolve(device: QuickTileDevice, id: String?): QuickTileCommand {
        val commands = forDevice(device)
        return commands.firstOrNull { it.id == id } ?: commands.first()
    }
}

class QuickTileStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var device: QuickTileDevice
        get() = QuickTileDevice.fromId(prefs.getString(KEY_DEVICE, null))
        set(value) = prefs.edit().putString(KEY_DEVICE, value.id).apply()

    val commandId: String?
        get() = prefs.getString(KEY_COMMAND, null)

    val command: QuickTileCommand
        get() = QuickTileCommands.resolve(device, commandId)

    fun setCommand(device: QuickTileDevice, command: QuickTileCommand) {
        prefs.edit()
            .putString(KEY_DEVICE, device.id)
            .putString(KEY_COMMAND, command.id)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "orbit_quick_tile"
        const val KEY_DEVICE = "device"
        const val KEY_COMMAND = "command"
    }
}
