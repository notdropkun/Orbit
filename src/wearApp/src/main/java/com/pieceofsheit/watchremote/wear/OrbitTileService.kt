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
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Single Orbit launcher tile: shows direct shortcuts (max 3: TV, Phone, PC)
 * ONLY for devices that are currently connected, styled with True Black +
 * the active accent theme.
 */
class OrbitTileService : Material3TileService() {
    override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile {
        val scope = protoLayoutScope
        val pcConnected = BleServer.state.value.link == LinkState.Connected
        val phoneConnected = WatchRepository.phone.value.link == LinkState.Connected ||
            (PhoneStore(this@OrbitTileService).paired &&
                withTimeoutOrNull(350L) { WatchRemoteClient.phoneName(this@OrbitTileService) } != null)
        val tvConnected = WifiTvClient.state.value.link == LinkState.Connected

        val targets = OrbitTileTargets.visibleTargets(
            pcConnected = pcConnected,
            phoneConnected = phoneConnected,
            tvConnected = tvConnected,
        )

        val accentColor = tileActiveAccentColor(this@OrbitTileService)
        val primaryColors = tileAccentButtonColors(this@OrbitTileService)
        val surfaceColors = tileSurfaceButtonColors()
        val boxyShape = shapes.small

        fun targetClick(target: OrbitTileTarget) = scope.clickable(
            activityPending(
                this@OrbitTileService,
                MainActivity::class.java,
                target.requestCode,
                target.route,
            ),
            "launch_${target.id}",
        )

        val hubClick = scope.clickable(
            activityPending(this@OrbitTileService, MainActivity::class.java, 499, QuickRoute.Hub),
            "launch_hub",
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
                                if (targets.isEmpty()) {
                                    addContent(
                                        text(
                                            "No connected devices".layoutString,
                                            color = TileMutedColor,
                                        ),
                                    )
                                    addContent(
                                        compactButton(
                                            onClick = hubClick,
                                            shape = boxyShape,
                                            colors = primaryColors,
                                            labelContent = { text("Open Orbit".layoutString) },
                                        ),
                                    )
                                } else {
                                    addContent(
                                        text(
                                            "${targets.size} connected".layoutString,
                                            color = TileMutedColor,
                                        ),
                                    )
                                    val first = targets.first()
                                    val rest = targets.drop(1)
                                    addContent(
                                        compactButton(
                                            onClick = targetClick(first),
                                            shape = boxyShape,
                                            colors = primaryColors,
                                            labelContent = { text(first.label.layoutString) },
                                        ),
                                    )
                                    if (rest.isNotEmpty()) {
                                        addContent(
                                            Row.Builder().apply {
                                                rest.forEach { target ->
                                                    addContent(
                                                        compactButton(
                                                            onClick = targetClick(target),
                                                            shape = boxyShape,
                                                            colors = surfaceColors,
                                                            labelContent = { text(target.label.layoutString) },
                                                        ),
                                                    )
                                                }
                                            }.build(),
                                        )
                                    }
                                }
                            }.build()
                        },
                        onClick = hubClick,
                    ),
                ),
            ).build()
    }
}
