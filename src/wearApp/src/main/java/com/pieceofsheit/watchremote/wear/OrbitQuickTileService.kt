package com.pieceofsheit.watchremote.wear

import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.Row
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.compactButton
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.modifiers.clickable
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.Material3TileService
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile

/**
 * Second Orbit tile: one user-chosen device + command. It only reads in-memory
 * link state (no polling) and degrades to an "offline" card with an Orbit
 * launcher button when the target cannot be reached.
 */
class OrbitQuickTileService : Material3TileService() {
    override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile {
        val scope = protoLayoutScope
        val store = QuickTileStore(this@OrbitQuickTileService)
        val device = store.device
        val command = QuickTileCommands.resolve(device, store.commandId)
        val online = isOnline(device)

        val accentColor = tileActiveAccentColor(this@OrbitQuickTileService)
        val primaryColors = tileAccentButtonColors(this@OrbitQuickTileService)
        val surfaceColors = tileSurfaceButtonColors()
        val shape = shapes.small

        val hubClick = scope.clickable(
            activityPending(this@OrbitQuickTileService, MainActivity::class.java, 498, QuickRoute.Hub),
            "quick_hub",
        )
        val commandClick = scope.clickable(
            quickActionPending(
                this@OrbitQuickTileService,
                requestCode = 520 + device.ordinal,
                device = device,
                command = command,
            ),
            "quick_command_${device.id}",
        )

        return Tile.Builder()
            .setTileTimeline(
                Timeline.fromLayoutElement(
                    primaryLayout(
                        mainSlot = {
                            Column.Builder().apply {
                                addContent(
                                    Row.Builder().apply {
                                        addContent(text("● ".layoutString, color = accentColor))
                                        addContent(text("Orbit".layoutString, color = TileTextColor))
                                    }.build(),
                                )
                                addContent(text(device.label.layoutString, color = TileMutedColor))
                                if (online) {
                                    addContent(
                                        compactButton(
                                            onClick = commandClick,
                                            shape = shape,
                                            colors = primaryColors,
                                            labelContent = { text(shortLabel(command.label).layoutString) },
                                        ),
                                    )
                                } else {
                                    addContent(
                                        text(
                                            "${device.label} offline".layoutString,
                                            color = TileMutedColor,
                                        ),
                                    )
                                    addContent(
                                        compactButton(
                                            onClick = hubClick,
                                            shape = shape,
                                            colors = surfaceColors,
                                            labelContent = { text("Open Orbit".layoutString) },
                                        ),
                                    )
                                }
                            }.build()
                        },
                        onClick = if (online) commandClick else hubClick,
                    ),
                ),
            ).build()
    }

    private fun isOnline(device: QuickTileDevice): Boolean = when (device) {
        QuickTileDevice.PC -> WifiPcClient.state.value.link == LinkState.Connected
        QuickTileDevice.PHONE -> WatchRepository.phone.value.link == LinkState.Connected
        QuickTileDevice.TV -> WifiTvClient.state.value.link == LinkState.Connected
    }

    private fun shortLabel(label: String): String = when (label) {
        "Previous track" -> "Previous"
        "Close windows" -> "Close all"
        "Do not disturb" -> "DND on"
        else -> label
    }
}
