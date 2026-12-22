package com.pieceofsheit.watchremote.wear

import android.content.Context
import androidx.wear.protolayout.material3.ButtonColors
import androidx.wear.protolayout.types.LayoutColor
import androidx.wear.protolayout.types.argb
import androidx.wear.tiles.TileService
import com.pieceofsheit.watchremote.shared.OrbitPaletteTokens
import com.pieceofsheit.watchremote.shared.OrbitThemeStore

internal val TileBgColor: LayoutColor = OrbitPaletteTokens.BG_PRIMARY.toInt().argb
internal val TileSurfaceColor: LayoutColor = OrbitPaletteTokens.SURFACE.toInt().argb
internal val TileTextColor: LayoutColor = OrbitPaletteTokens.TEXT_PRIMARY.toInt().argb
internal val TileMutedColor: LayoutColor = OrbitPaletteTokens.TEXT_MUTED.toInt().argb
internal val TileGoodColor: LayoutColor = OrbitPaletteTokens.SUCCESS.toInt().argb

enum class OrbitTileTarget(
    val id: String,
    val label: String,
    val route: QuickRoute,
    val requestCode: Int,
) {
    PC("pc", "PC", QuickRoute.Windows, 401),
    PHONE("phone", "Phone", QuickRoute.Android, 402),
    TV("tv", "TV", QuickRoute.Tv, 403),
}

object OrbitTileTargets {
    fun visibleTargets(
        pcConnected: Boolean,
        phoneConnected: Boolean,
        tvConnected: Boolean,
    ): List<OrbitTileTarget> = buildList {
        if (tvConnected) add(OrbitTileTarget.TV)
        if (phoneConnected) add(OrbitTileTarget.PHONE)
        if (pcConnected) add(OrbitTileTarget.PC)
    }
}

internal fun tileSurfaceButtonColors(): ButtonColors = ButtonColors(
    containerColor = OrbitPaletteTokens.SURFACE_MUTED.toInt().argb,
    labelColor = TileTextColor,
    secondaryLabelColor = TileMutedColor,
    iconColor = TileTextColor,
)

internal fun tileAccentButtonColors(context: Context): ButtonColors {
    val accent = OrbitThemeStore.load(context)
    val bg = accent.primaryArgb.toInt().argb
    val ink = accent.inkOnPrimaryArgb.toInt().argb
    return ButtonColors(
        containerColor = bg,
        labelColor = ink,
        secondaryLabelColor = ink,
        iconColor = ink,
    )
}

internal fun tileActiveAccentColor(context: Context): LayoutColor =
    OrbitThemeStore.load(context).primaryArgb.toInt().argb

/** Refreshes the Orbit tiles; safe if they are not currently added on the watch. */
object OrbitTiles {
    fun requestUpdate(context: Context) {
        val updater = runCatching { TileService.getUpdater(context.applicationContext) }
            .getOrNull() ?: return
        runCatching { updater.requestUpdate(OrbitTileService::class.java) }
        runCatching { updater.requestUpdate(OrbitQuickTileService::class.java) }
    }

    fun requestQuickUpdate(context: Context) {
        val updater = runCatching { TileService.getUpdater(context.applicationContext) }
            .getOrNull() ?: return
        runCatching { updater.requestUpdate(OrbitQuickTileService::class.java) }
    }
}
