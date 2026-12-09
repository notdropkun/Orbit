package com.pieceofsheit.watchremote.wear

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.pieceofsheit.watchremote.shared.OrbitAccent
import com.pieceofsheit.watchremote.shared.Routine
import com.pieceofsheit.watchremote.shared.StepType
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface OrbitScreen {
    data object Hub : OrbitScreen
    data object Windows : OrbitScreen
    data object Android : OrbitScreen
    data object Tv : OrbitScreen
    data object AirMouse : OrbitScreen
    data object AirMouseTv : OrbitScreen
    data object Settings : OrbitScreen
}

@Composable
fun OrbitApp(
    requestedScreen: StateFlow<OrbitScreen?>,
    onRequestConsumed: () -> Unit,
    style: OrbitUiStyle = OrbitUiStyle.SPATIAL,
    onStyleChange: (OrbitUiStyle) -> Unit = {},
    accent: OrbitAccent = OrbitAccent.BLUE,
    onAccentChange: (OrbitAccent) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val sensitivityStore = remember(context) { SensitivityStore(context) }
    val tvTextSession = remember { AtomicInteger(1) }
    var screen by remember { mutableStateOf<OrbitScreen>(OrbitScreen.Hub) }
    val activeScreen by rememberUpdatedState(screen)
    var sensitivity by remember { mutableIntStateOf(sensitivityStore.level) }

    LaunchedEffect(screen) {
        if (screen == OrbitScreen.Windows) {
            sensitivity = sensitivityStore.level
        }
    }

    LaunchedEffect(requestedScreen) {
        requestedScreen.collect { requested ->
            if (requested != null) {
                screen = requested
                onRequestConsumed()
            }
        }
    }

    // Poll phone status lightly while resumed on Hub/Android; skip during PC/TV control.
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(300)
            WatchRemoteClient.sendCommand(context, StepType.GET_ROUTINES)
            WatchRemoteClient.sendCommand(context, StepType.GET_APPS)
            while (true) {
                if (activeScreen == OrbitScreen.Hub || activeScreen == OrbitScreen.Android) {
                    if (!WatchRemoteClient.sendCommand(context, StepType.GET_STATUS)) {
                        WatchRepository.setNotice("Phone not reachable")
                    }
                }
                delay(25_000)
            }
        }
    }

    AnimatedContent(
        targetState = screen,
        transitionSpec = {
            (fadeIn(tween(150)) togetherWith fadeOut(tween(110))).using(null)
        },
        label = "orbit-screen",
    ) { current ->
        when (current) {
            OrbitScreen.Hub -> {
                val pc by BleServer.state.collectAsStateWithLifecycle()
                val phone by WatchRepository.phone.collectAsStateWithLifecycle()
                val tv by WifiTvClient.state.collectAsStateWithLifecycle()
                HubScreen(
                    pc = pc,
                    phone = phone,
                    tv = tv,
                    onWindows = { screen = OrbitScreen.Windows },
                    onAndroid = { screen = OrbitScreen.Android },
                    onTv = {
                        WifiTvClient.connectIfPaired(context)
                        screen = OrbitScreen.Tv
                    },
                    onSettings = { screen = OrbitScreen.Settings },
                    onPairDiscoveredTv = { found -> WifiTvClient.startPairing(context, found) },
                    onApproveDiscoveredTv = { WifiTvClient.approvePairing() },
                    onCancelDiscoveredTv = { WifiTvClient.cancelPairing() },
                    onDismissDiscoveredTv = { id -> WifiTvClient.dismissDiscovered(id) },
                )
            }
            OrbitScreen.Windows -> {
                val pc by BleServer.state.collectAsStateWithLifecycle()
                val pcApps by BleServer.pcApps.collectAsStateWithLifecycle()
                WindowsScreen(
                    pc = pc,
                    onBack = { screen = OrbitScreen.Hub },
                    onPair = { BleServer.startPairing() },
                    onApprove = { BleServer.approvePairing() },
                    onCancel = { BleServer.cancelPairing() },
                    onForget = { BleServer.forgetPc() },
                    onCommand = { command -> BleServer.send(PcPacket.command(command)) },
                    onAirMouse = { screen = OrbitScreen.AirMouse },
                    sensitivity = sensitivity,
                    onSensitivity = { level ->
                        sensitivity = Sensitivity.clamp(level)
                        sensitivityStore.level = sensitivity
                        BleServer.sendHeartbeatNow()
                    },
                    pcApps = pcApps,
                    onLoadApps = { BleServer.send(PcPacket.command(PcCommand.GET_PC_APPS)) },
                    onOpenApp = { app -> BleServer.send(PcPacket.command(PcCommand.openApp(app.id))) },
                )
            }
            OrbitScreen.Android -> {
                val phone by WatchRepository.phone.collectAsStateWithLifecycle()
                val status by WatchRepository.status.collectAsStateWithLifecycle()
                val routines by WatchRepository.routines.collectAsStateWithLifecycle()
                val phoneApps by WatchRepository.apps.collectAsStateWithLifecycle()
                val notice by WatchRepository.notice.collectAsStateWithLifecycle()
                AndroidScreen(
                    status = status,
                    routines = routines,
                    phoneApps = phoneApps,
                    notice = notice,
                    phone = phone,
                    onBack = { screen = OrbitScreen.Hub },
                    onSend = { command, value, id, payload ->
                        scope.launch {
                            if (!WatchRemoteClient.sendCommand(context, command, value, id, payload)) {
                                WatchRepository.setNotice("Phone not reachable")
                            }
                        }
                    },
                    onSaveRoutine = { routine: Routine ->
                        scope.launch {
                            if (!WatchRemoteClient.sendCommand(
                                    context,
                                    StepType.SAVE_ROUTINE,
                                    payload = routine.toJson().toString(),
                                )
                            ) {
                                WatchRepository.setNotice("Phone not reachable")
                            }
                        }
                    },
                    onRefresh = {
                        scope.launch {
                            if (!WatchRemoteClient.sendCommand(context, StepType.GET_STATUS)) {
                                WatchRepository.setNotice("Phone not reachable")
                            } else {
                                WatchRemoteClient.sendCommand(context, StepType.GET_ROUTINES)
                                WatchRemoteClient.sendCommand(context, StepType.GET_APPS)
                            }
                        }
                    },
                    onPair = {
                        scope.launch {
                            val name = WatchRemoteClient.phoneName(context)
                            if (name == null) {
                                WatchRepository.setNotice("Phone not reachable")
                            } else {
                                PhoneStore(context).save(name)
                                WatchRepository.setPhone(true, name)
                                WatchRemoteClient.sendCommand(context, StepType.GET_STATUS)
                                WatchRemoteClient.sendCommand(context, StepType.GET_ROUTINES)
                                WatchRemoteClient.sendCommand(context, StepType.GET_APPS)
                                OrbitTiles.requestUpdate(context)
                            }
                        }
                    },
                    onForget = {
                        PhoneStore(context).clear()
                        WatchRepository.setPhone(false, null)
                        OrbitTiles.requestUpdate(context)
                    },
                )
            }
            OrbitScreen.Tv -> {
                val tv by WifiTvClient.state.collectAsStateWithLifecycle()
                val tvApps by WifiTvClient.tvApps.collectAsStateWithLifecycle()
                val pinnedShortcuts by WifiTvClient.pinnedShortcuts.collectAsStateWithLifecycle()
                LaunchedEffect(tv.paired) {
                    if (tv.paired) {
                        WifiTvClient.connectIfPaired(context)
                    } else {
                        WifiTvClient.startDiscovery(context)
                    }
                }
                TvScreen(
                    tv = tv,
                    tvApps = tvApps,
                    pinnedShortcuts = pinnedShortcuts,
                    onBack = { screen = OrbitScreen.Hub },
                    onPairTv = { found -> WifiTvClient.startPairing(context, found) },
                    onApprove = { WifiTvClient.approvePairing() },
                    onCancel = { WifiTvClient.cancelPairing() },
                    onForget = {
                        WifiTvClient.forgetTv()
                        screen = OrbitScreen.Hub
                    },
                    onAirMouse = { screen = OrbitScreen.AirMouseTv },
                    onNav = { key -> WifiTvClient.sendNav(key) },
                    onScroll = { dy -> WifiTvClient.sendScroll(0, dy) },
                    onSendText = { text ->
                        WifiTvClient.sendTextChunks(tvTextSession.getAndIncrement(), text)
                    },
                    onRefreshApps = { WifiTvClient.sendGetApps() },
                    onOpenApp = { pkg -> WifiTvClient.sendOpenApp(pkg) },
                    onToggleShortcut = { app -> WifiTvClient.togglePinnedShortcut(app) },
                    sensitivity = sensitivity,
                    onSensitivity = { level ->
                        sensitivity = Sensitivity.clamp(level)
                        sensitivityStore.level = sensitivity
                    },
                )
            }
            OrbitScreen.AirMouse -> AirMouseScreen(
                onBack = { screen = OrbitScreen.Hub },
                onSend = { packet -> BleServer.send(packet) },
                sensitivity = sensitivity,
                onSensitivity = { level ->
                    sensitivity = Sensitivity.clamp(level)
                    sensitivityStore.level = sensitivity
                    BleServer.sendHeartbeatNow()
                },
            )
            OrbitScreen.AirMouseTv -> AirMouseScreen(
                onBack = { screen = OrbitScreen.Tv },
                onSend = { packet ->
                    if (packet.size < 2) return@AirMouseScreen false
                    when (packet[1].toInt() and 0xFF) {
                        PcOpcode.MOUSE -> {
                            val (dx, dy) = PcPacket.parseMouse(packet)
                            WifiTvClient.sendMouseDelta(dx, dy)
                        }
                        PcOpcode.CLICK -> WifiTvClient.sendClick(right = packet.getOrNull(2)?.toInt() == 2)
                        PcOpcode.MOUSE_ABS -> {
                            val (u, v) = PcPacket.parseMouse(packet)
                            WifiTvClient.sendMouseAbsolute(u and 0xFFFF, v and 0xFFFF)
                        }
                        PcOpcode.MOUSE_BUTTON -> WifiTvClient.sendButton(
                            right = packet.getOrNull(2)?.toInt() == 2,
                            down = packet.getOrNull(3)?.toInt() == 1,
                        )
                        else -> false
                    }
                },
                sensitivity = sensitivity,
                onSensitivity = { level ->
                    sensitivity = Sensitivity.clamp(level)
                    sensitivityStore.level = sensitivity
                },
                isTv = true,
                onTvNav = { key -> WifiTvClient.sendNav(key) },
            )
            OrbitScreen.Settings -> {
                val tv by WifiTvClient.state.collectAsStateWithLifecycle()
                OrbitSettingsScreen(
                    onBack = { screen = OrbitScreen.Hub },
                    tvPaired = tv.paired,
                    tvName = tv.tvName,
                    onPairTv = { screen = OrbitScreen.Tv },
                    onForgetTv = { WifiTvClient.forgetTv() },
                    style = style,
                    onStyleChange = onStyleChange,
                    accent = accent,
                    onAccentChange = onAccentChange,
                )
            }
        }
    }

    BackHandler(enabled = screen != OrbitScreen.Hub) {
        screen = when (screen) {
            OrbitScreen.AirMouseTv -> OrbitScreen.Tv
            else -> OrbitScreen.Hub
        }
    }
}
