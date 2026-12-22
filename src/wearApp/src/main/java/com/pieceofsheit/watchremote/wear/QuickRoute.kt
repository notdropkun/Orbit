package com.pieceofsheit.watchremote.wear

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.pieceofsheit.watchremote.shared.StepType
import com.pieceofsheit.watchremote.shared.TvNavKey
import java.net.URI

sealed interface QuickRoute {
    data class PcCommand(val command: String) : QuickRoute
    data class AndroidCommand(val command: String) : QuickRoute
    data class TvNav(val key: String) : QuickRoute
    data class TvApp(val packageName: String) : QuickRoute
    data object Windows : QuickRoute
    data object Android : QuickRoute
    data object AirMouse : QuickRoute
    data object Tv : QuickRoute
    data object TvAirMouse : QuickRoute
    data object Hub : QuickRoute

    fun toUri(): String = when (this) {
        is PcCommand -> "orbit://pc/$command"
        is AndroidCommand -> "orbit://android/$command"
        is TvNav -> "orbit://tv/nav/$key"
        is TvApp -> "orbit://tv/app/$packageName"
        Windows -> "orbit://windows"
        Android -> "orbit://android"
        AirMouse -> "orbit://airmouse"
        Tv -> "orbit://tv"
        TvAirMouse -> "orbit://tv/airmouse"
        Hub -> "orbit://open"
    }
}

/** Maps a deep-link route to the Orbit screen it opens, or null for one-shot commands. */
object OrbitRoutes {
    fun screenFor(route: QuickRoute): OrbitScreen? = when (route) {
        QuickRoute.Hub -> OrbitScreen.Hub
        QuickRoute.Windows -> OrbitScreen.Windows
        QuickRoute.Android -> OrbitScreen.Android
        QuickRoute.AirMouse -> OrbitScreen.AirMousePc
        QuickRoute.Tv -> OrbitScreen.Tv
        QuickRoute.TvAirMouse -> OrbitScreen.AirMouseTv
        is QuickRoute.PcCommand,
        is QuickRoute.AndroidCommand,
        is QuickRoute.TvNav,
        is QuickRoute.TvApp,
        -> null
    }
}

object QuickRouteParser {
    private val ANDROID_ALLOWLIST = setOf(
        StepType.MEDIA_PLAY_PAUSE,
        StepType.MEDIA_NEXT,
        StepType.MEDIA_PREV,
        StepType.LOCK_PHONE,
        StepType.CLOSE_ALL_APPS,
        StepType.MINIMIZE_ALL_APPS,
        StepType.FIND_PHONE_START,
        StepType.FLASHLIGHT_TOGGLE,
    )

    private val PACKAGE_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$")

    fun parse(uri: String?): QuickRoute? {
        if (uri.isNullOrBlank()) return null
        val parsed = runCatching { URI(uri) }.getOrNull() ?: return null
        if (!parsed.scheme.equals("orbit", ignoreCase = true)) return null
        val segments = parsed.path.orEmpty().split('/').filter { it.isNotEmpty() }

        return when (parsed.host?.lowercase()) {
            "windows" -> if (segments.isEmpty()) QuickRoute.Windows else null
            "pc" -> segments.singleOrNull()
                ?.takeIf { it in PcCommand.ALL }
                ?.let { QuickRoute.PcCommand(it) }
            "android" -> when {
                segments.isEmpty() -> QuickRoute.Android
                else -> segments.singleOrNull()
                    ?.takeIf { it in ANDROID_ALLOWLIST }
                    ?.let { QuickRoute.AndroidCommand(it) }
            }
            "tv" -> when {
                segments.isEmpty() -> QuickRoute.Tv
                segments == listOf("airmouse") -> QuickRoute.TvAirMouse
                segments.size == 2 && segments[0] == "nav" && segments[1] in TvNavKey.ALL ->
                    QuickRoute.TvNav(segments[1])
                segments.size == 2 && segments[0] == "app" && PACKAGE_REGEX.matches(segments[1]) ->
                    QuickRoute.TvApp(segments[1])
                else -> null
            }
            "airmouse" -> if (segments.isEmpty()) QuickRoute.AirMouse else null
            "open" -> if (segments.isEmpty()) QuickRoute.Hub else null
            else -> null
        }
    }
}

fun activityPending(
    context: Context,
    target: Class<out Activity>,
    requestCode: Int,
    route: QuickRoute,
): PendingIntent = PendingIntent.getActivity(
    context,
    requestCode,
    Intent(context, target).setData(Uri.parse(route.toUri())),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

fun quickActionPending(
    context: Context,
    requestCode: Int,
    device: QuickTileDevice,
    command: QuickTileCommand,
): PendingIntent = PendingIntent.getActivity(
    context,
    requestCode,
    Intent(context, TileActionActivity::class.java)
        .putExtra(TileActionActivity.EXTRA_DEVICE, device.id)
        .putExtra(TileActionActivity.EXTRA_COMMAND, command.id),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)
