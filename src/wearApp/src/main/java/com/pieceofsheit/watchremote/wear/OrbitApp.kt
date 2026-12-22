package com.pieceofsheit.watchremote.wear

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import com.pieceofsheit.watchremote.shared.BeamKind
import com.pieceofsheit.watchremote.shared.OrbitAccent
import com.pieceofsheit.watchremote.shared.Routine
import com.pieceofsheit.watchremote.shared.StepType
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface OrbitScreen {
    data object Hub : OrbitScreen
    data object Windows : OrbitScreen
    data object Android : OrbitScreen
    data object Tv : OrbitScreen
    data object AirMousePc : OrbitScreen
    data object AirMouseTv : OrbitScreen
    data object Settings : OrbitScreen
    data object Files : OrbitScreen
    data object Music : OrbitScreen
    data object Actions : OrbitScreen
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
    var filesReturnTo by remember { mutableStateOf<OrbitScreen>(OrbitScreen.Settings) }
    var musicReturnTo by remember { mutableStateOf<OrbitScreen>(OrbitScreen.Settings) }
    var actionsReturnTo by remember { mutableStateOf<OrbitScreen>(OrbitScreen.Settings) }
    val activeScreen by rememberUpdatedState(screen)
    var sensitivity by remember { mutableIntStateOf(sensitivityStore.level) }

    LaunchedEffect(screen) {
        if (screen == OrbitScreen.Windows) {
            sensitivity = sensitivityStore.level
        }
    }

    LaunchedEffect(Unit) {
        OutgoingCommandQueue.ensureInitialized(context)
        WatchActionController.ensureLoaded(context)
        BeamRepository.ensureLoaded(context)
        WatchMusicController.init(context)
    }

    LaunchedEffect(requestedScreen) {
        requestedScreen.collect { requested ->
            if (requested != null) {
                screen = requested
                onRequestConsumed()
            }
        }
    }

    LaunchedEffect(Unit) {
        WatchActionController.requestedScreen.collect { requested ->
            if (requested != null) {
                if (requested == OrbitScreen.Files) filesReturnTo = activeScreen
                if (requested == OrbitScreen.Music) musicReturnTo = activeScreen
                screen = requested
                WatchActionController.consumeScreen()
            }
        }
    }

    // Keep TV discovery alive while Orbit is in front so a TV that starts pairing
    // shows up on the hub and can be paired from the TV-found card.
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            WifiTvClient.startDiscovery(context)
            try {
                awaitCancellation()
            } finally {
                WifiTvClient.stopDiscovery()
            }
        }
    }

    // Poll phone status lightly while resumed on Hub/Android; skip during PC/TV control.
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(300)
            WatchRemoteClient.sendCommand(context, StepType.GET_ROUTINES)
            WatchRemoteClient.sendCommand(context, StepType.GET_APPS)
            WatchRemoteClient.sendCommand(context, StepType.GET_STATUS)
            WatchEcosystemPublisher.publish(context)
            while (true) {
                if (activeScreen == OrbitScreen.Hub || activeScreen == OrbitScreen.Android) {
                    WatchRemoteClient.sendCommand(context, StepType.GET_STATUS)
                }
                delay(25_000)
            }
        }
    }

    AnimatedContent(
        targetState = screen,
        transitionSpec = {
            (
                fadeIn(tween(170)) + scaleIn(tween(190), initialScale = 0.96f)
                ) togetherWith
                (fadeOut(tween(110)) + scaleOut(tween(140), targetScale = 1.02f)) using null
        },
        label = "orbit-screen",
    ) { current ->
        when (current) {
            OrbitScreen.Hub -> {
                val pc by BleServer.state.collectAsStateWithLifecycle()
                val phone by WatchRepository.phone.collectAsStateWithLifecycle()
                val tv by WifiTvClient.state.collectAsStateWithLifecycle()
                val transport by OutgoingCommandQueue.transport.collectAsStateWithLifecycle()
                val pendingCommands by OutgoingCommandQueue.pending.collectAsStateWithLifecycle()
                HubScreen(
                    pc = pc,
                    phone = phone,
                    tv = tv,
                    transport = transport,
                    pendingCount = pendingCommands.size,
                    onWindows = { screen = OrbitScreen.Windows },
                    onAndroid = { screen = OrbitScreen.Android },
                    onTv = {
                        if (tv.paired) WifiTvClient.connectIfPaired(context)
                        screen = OrbitScreen.Tv
                    },
                    onPairTv = { found -> WifiTvClient.startPairing(context, found) },
                    onApprovePairTv = { WifiTvClient.approvePairing() },
                    onCancelPairTv = { WifiTvClient.cancelPairing() },
                    onSettings = { screen = OrbitScreen.Settings },
                )
            }
            OrbitScreen.Windows -> {
                val pc by BleServer.state.collectAsStateWithLifecycle()
                val blePcApps by BleServer.pcApps.collectAsStateWithLifecycle()
                val lan by WifiPcClient.state.collectAsStateWithLifecycle()
                val lanPcApps by WifiPcClient.pcApps.collectAsStateWithLifecycle()
                LaunchedEffect(lan.paired) {
                    if (lan.paired) WifiPcClient.connectIfPaired(context)
                }
                val lanConnected = lan.link == LinkState.Connected
                val pcApps = if (lanConnected) lanPcApps else blePcApps
                WindowsScreen(
                    pc = pc,
                    onBack = { screen = OrbitScreen.Hub },
                    onPair = { BleServer.startPairing() },
                    onApprove = { BleServer.approvePairing() },
                    onCancel = { BleServer.cancelPairing() },
                    onForget = {
                        BleServer.forgetPc()
                        WifiPcClient.forgetPc()
                        WifiPcClient.stopDiscovery()
                    },
                    onCommand = { command ->
                        if (lanConnected) {
                            WifiPcClient.sendCommand(command)
                        } else {
                            BleServer.send(PcPacket.command(command))
                        }
                    },
                    onAirMouse = { screen = OrbitScreen.AirMousePc },
                    lan = lan,
                    onLanScan = { WifiPcClient.startDiscovery(context) },
                    onLanPair = { found -> WifiPcClient.startPairing(context, found) },
                    onLanApprove = { WifiPcClient.approvePairing() },
                    onLanCancel = { WifiPcClient.cancelPairing() },
                    onLanForget = {
                        WifiPcClient.forgetPc()
                        WifiPcClient.stopDiscovery()
                    },
                    onReconnect = {
                        BleServer.reconnect()
                        WifiPcClient.connectIfPaired(context)
                    },
                    sensitivity = sensitivity,
                    onSensitivity = { level ->
                        sensitivity = Sensitivity.clamp(level)
                        sensitivityStore.level = sensitivity
                        BleServer.sendHeartbeatNow()
                    },
                    pcApps = pcApps,
                    onLoadApps = {
                        if (lanConnected) {
                            WifiPcClient.sendCommand(PcCommand.GET_PC_APPS)
                        } else {
                            BleServer.send(PcPacket.command(PcCommand.GET_PC_APPS))
                        }
                    },
                    onOpenApp = { app ->
                        if (lanConnected) {
                            WifiPcClient.sendCommand(PcCommand.openApp(app.id))
                        } else {
                            BleServer.send(PcPacket.command(PcCommand.openApp(app.id)))
                        }
                    },
                )
            }
            OrbitScreen.Android -> {
                val phone by WatchRepository.phone.collectAsStateWithLifecycle()
                val status by WatchRepository.status.collectAsStateWithLifecycle()
                val routines by WatchRepository.routines.collectAsStateWithLifecycle()
                val phoneApps by WatchRepository.apps.collectAsStateWithLifecycle()
                val notice by WatchRepository.notice.collectAsStateWithLifecycle()
                val transport by OutgoingCommandQueue.transport.collectAsStateWithLifecycle()
                val pendingCommands by OutgoingCommandQueue.pending.collectAsStateWithLifecycle()
                LaunchedEffect(Unit) { BeamRepository.ensureLoaded(context) }
                val files by BeamRepository.items.collectAsStateWithLifecycle()
                AndroidScreen(
                    status = status,
                    routines = routines,
                    phoneApps = phoneApps,
                    notice = notice,
                    phone = phone,
                    fileCount = files.size,
                    transport = transport,
                    pendingCount = pendingCommands.size,
                    onOpenFiles = {
                        filesReturnTo = OrbitScreen.Android
                        screen = OrbitScreen.Files
                    },
                    onOpenActions = {
                        actionsReturnTo = OrbitScreen.Android
                        screen = OrbitScreen.Actions
                    },
                    onBack = { screen = OrbitScreen.Hub },
                    onSend = { command, value, id, payload ->
                        scope.launch {
                            WatchRemoteClient.sendCommand(context, command, value, id, payload)
                        }
                    },
                    onSaveRoutine = { routine: Routine ->
                        scope.launch {
                            WatchRemoteClient.sendCommand(
                                context,
                                StepType.SAVE_ROUTINE,
                                payload = routine.toJson().toString(),
                            )
                        }
                    },
                    onRefresh = {
                        scope.launch {
                            val sent = WatchRemoteClient.sendCommand(context, StepType.GET_STATUS)
                            if (sent) {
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
                    if (tv.paired) WifiTvClient.connectIfPaired(context)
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
            OrbitScreen.AirMousePc -> AirMouseScreen(
                onBack = { screen = OrbitScreen.Windows },
                onSend = { packet -> BleServer.send(packet) },
                sensitivity = sensitivity,
                onSensitivity = { level ->
                    sensitivity = Sensitivity.clamp(level)
                    sensitivityStore.level = sensitivity
                    BleServer.sendHeartbeatNow()
                },
                isTv = false,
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
                val pc by BleServer.state.collectAsStateWithLifecycle()
                val phone by WatchRepository.phone.collectAsStateWithLifecycle()
                val tv by WifiTvClient.state.collectAsStateWithLifecycle()
                LaunchedEffect(Unit) { BeamRepository.ensureLoaded(context) }
                val files by BeamRepository.items.collectAsStateWithLifecycle()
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
                    pc = pc,
                    phone = phone,
                    tv = tv,
                    fileCount = files.size,
                    audioCount = files.count { it.kind == BeamKind.AUDIO },
                    onOpenFiles = {
                        filesReturnTo = OrbitScreen.Settings
                        screen = OrbitScreen.Files
                    },
                    onOpenMusic = {
                        musicReturnTo = OrbitScreen.Settings
                        screen = OrbitScreen.Music
                    },
                    onOpenActions = {
                        actionsReturnTo = OrbitScreen.Settings
                        screen = OrbitScreen.Actions
                    },
                )
            }
            OrbitScreen.Files -> BeamFilesScreen(onBack = { screen = filesReturnTo })
            OrbitScreen.Music -> MusicScreen(onBack = { screen = musicReturnTo })
            OrbitScreen.Actions -> ActionsScreen(onBack = { screen = actionsReturnTo })
        }
    }

    BackHandler(enabled = screen != OrbitScreen.Hub) {
        screen = when (screen) {
            OrbitScreen.AirMousePc -> OrbitScreen.Windows
            OrbitScreen.AirMouseTv -> OrbitScreen.Tv
            OrbitScreen.Files -> filesReturnTo
            OrbitScreen.Music -> musicReturnTo
            OrbitScreen.Actions -> actionsReturnTo
            else -> OrbitScreen.Hub
        }
    }
}
