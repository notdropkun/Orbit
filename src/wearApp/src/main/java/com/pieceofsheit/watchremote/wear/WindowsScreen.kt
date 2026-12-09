package com.pieceofsheit.watchremote.wear

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun WindowsScreen(
    pc: BleState,
    onBack: () -> Unit,
    onPair: () -> Unit,
    onApprove: () -> Unit,
    onCancel: () -> Unit,
    onForget: () -> Unit,
    onCommand: (String) -> Boolean,
    onAirMouse: () -> Unit,
    sensitivity: Int,
    onSensitivity: (Int) -> Unit,
    pcApps: List<PcApp> = emptyList(),
    onLoadApps: () -> Boolean = { false },
    onOpenApp: (PcApp) -> Boolean = { false },
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var sent by remember { mutableStateOf<String?>(null) }
    var wasConfirm by remember { mutableStateOf(false) }
    var showApps by remember { mutableStateOf(false) }
    val connected = pc.link == LinkState.Connected
    val pairing = pc.pairing

    // Pairing needs the screen on: when the watch sleeps, MainActivity pauses and
    // closes the GATT server, aborting the pairing handshake. Once paired, let
    // the watch screen sleep normally to save battery.
    val view = LocalView.current
    val keepScreenOn = pairing !is PairingUi.None
    DisposableEffect(view, keepScreenOn) {
        val previous = view.keepScreenOn
        view.keepScreenOn = keepScreenOn
        onDispose { view.keepScreenOn = previous }
    }

    LaunchedEffect(pairing, pc.paired) {
        if (pairing is PairingUi.Confirm) wasConfirm = true
        if (pc.paired && wasConfirm) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            delay(300)
            onBack()
        } else if (pairing is PairingUi.None && !pc.paired) {
            wasConfirm = false
        }
    }

    fun send(command: String) {
        sent = if (onCommand(command)) "Sent" else "Not connected"
        scope.launch {
            delay(1_200)
            sent = null
        }
    }

    if (showApps) {
        BackHandler { showApps = false }
        PcAppPickerScreen(
            apps = pcApps,
            connected = connected,
            onRefresh = { onLoadApps() },
            onSelect = { app ->
                val ok = onOpenApp(app)
                showApps = false
                sent = if (ok) "Opening ${app.name}" else "Not connected"
                scope.launch {
                    delay(1_500)
                    sent = null
                }
            },
            onBack = { showApps = false },
        )
        return
    }

    Scaffold(timeText = { TimeText() }) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = rememberScalingLazyListState(),
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 30.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                OrbitHeaderBar(
                    title = "win://pc",
                    link = pc.link,
                    accent = OrbitColor.Windows,
                    onBack = onBack,
                )
            }

            if (!pc.bluetoothEnabled || pc.error != null) {
                item {
                    OrbitCard(modifier = Modifier.fillMaxWidth(), accent = OrbitColor.Error) {
                        Text(
                            text = if (!pc.bluetoothEnabled) {
                                "Bluetooth is off. Turn on Bluetooth for Air Mouse & Windows."
                            } else {
                                pc.error.orEmpty()
                            },
                            color = OrbitColor.Error,
                            fontSize = 11.sp,
                        )
                    }
                }
            }

            when (pairing) {
                is PairingUi.Code -> {
                    item {
                        OrbitCard(modifier = Modifier.fillMaxWidth(), accent = OrbitColor.Windows) {
                            Text(
                                text = pairing.code,
                                fontSize = 30.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = OrbitColor.Windows,
                            )
                            Text("Pairing…", color = OrbitColor.Muted, fontSize = 11.sp)
                            Text(
                                "Enter this code on your PC",
                                color = OrbitColor.Muted,
                                fontSize = 10.sp,
                            )
                        }
                    }
                    item {
                        OrbitActionChip(
                            label = "Cancel",
                            onClick = onCancel,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                is PairingUi.Confirm -> {
                    item {
                        OrbitCard(modifier = Modifier.fillMaxWidth(), accent = OrbitColor.Windows) {
                            Text(
                                text = "Pair ${pairing.name}?",
                                style = MaterialTheme.typography.title3,
                                color = OrbitColor.Text,
                            )
                            Text(
                                text = pairing.code,
                                fontSize = 26.sp,
                                fontFamily = FontFamily.Monospace,
                                color = OrbitColor.Windows,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OrbitActionChip(
                                    label = "Approve",
                                    selected = true,
                                    accent = OrbitColor.Windows,
                                    onClick = onApprove,
                                    modifier = Modifier.weight(1f),
                                )
                                OrbitActionChip(
                                    label = "Cancel",
                                    onClick = onCancel,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
                PairingUi.None -> {
                    if (!pc.paired) {
                        item {
                            OrbitCard(modifier = Modifier.fillMaxWidth(), accent = OrbitColor.Windows) {
                                Text(
                                    text = "Pair Windows",
                                    style = MaterialTheme.typography.title3,
                                    color = OrbitColor.Text,
                                )
                                Text(
                                    text = "Start Orbit on your PC, then pair here.",
                                    color = OrbitColor.Muted,
                                    fontSize = 11.sp,
                                )
                                OrbitActionChip(
                                    label = "Pair Windows",
                                    selected = true,
                                    accent = OrbitColor.Windows,
                                    onClick = onPair,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    } else {
                        if (!connected) {
                            item {
                                OrbitCard(modifier = Modifier.fillMaxWidth(), accent = OrbitColor.Error) {
                                    Text("PC offline", color = OrbitColor.Error, fontSize = 11.sp)
                                    OrbitActionChip(
                                        label = "Reconnect",
                                        glyph = OrbitGlyph.Refresh,
                                        accent = OrbitColor.Windows,
                                        onClick = { BleServer.reconnect() },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }

                        item {
                            OrbitActionChip(
                                label = "Air mouse",
                                glyph = OrbitGlyph.Crosshair,
                                selected = true,
                                accent = OrbitColor.Windows,
                                onClick = onAirMouse,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (connected) 1f else 0.45f),
                            )
                        }

                        item { SectionLabel("media") }
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (connected) 1f else 0.4f),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                OrbitActionChip(
                                    label = "",
                                    glyph = OrbitGlyph.Prev,
                                    accent = OrbitColor.Windows,
                                    onClick = { send(PcCommand.MEDIA_PREV) },
                                    modifier = Modifier.weight(1f),
                                )
                                OrbitActionChip(
                                    label = "",
                                    glyph = OrbitGlyph.PlayPause,
                                    accent = OrbitColor.Windows,
                                    onClick = { send(PcCommand.MEDIA_PLAY_PAUSE) },
                                    modifier = Modifier.weight(1.3f),
                                )
                                OrbitActionChip(
                                    label = "",
                                    glyph = OrbitGlyph.Next,
                                    accent = OrbitColor.Windows,
                                    onClick = { send(PcCommand.MEDIA_NEXT) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        item { SectionLabel("system") }
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (connected) 1f else 0.4f),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                OrbitActionChip(
                                    label = "Close",
                                    glyph = OrbitGlyph.CloseAll,
                                    accent = OrbitColor.Windows,
                                    onClick = { send(PcCommand.CLOSE_ALL_PC) },
                                    modifier = Modifier.weight(1f),
                                )
                                OrbitActionChip(
                                    label = "Min",
                                    glyph = OrbitGlyph.Minimize,
                                    accent = OrbitColor.Windows,
                                    onClick = { send(PcCommand.MINIMIZE_ALL_PC) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        item {
                            OrbitActionChip(
                                label = "Open PC app",
                                glyph = OrbitGlyph.Apps,
                                accent = OrbitColor.Windows,
                                onClick = {
                                    if (connected && pcApps.isEmpty()) onLoadApps()
                                    showApps = true
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (connected) 1f else 0.4f),
                            )
                        }
                        item {
                            OrbitActionChip(
                                label = "Lock PC",
                                glyph = OrbitGlyph.Lock,
                                accent = OrbitColor.Windows,
                                onClick = { send(PcCommand.LOCK_PC) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (connected) 1f else 0.4f),
                            )
                        }

                        item { SectionLabel("sensitivity") }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                OrbitActionChip(
                                    label = "Slow",
                                    selected = sensitivity == Sensitivity.SLOW,
                                    accent = OrbitColor.Windows,
                                    onClick = { onSensitivity(Sensitivity.SLOW) },
                                    modifier = Modifier.weight(1f),
                                )
                                OrbitActionChip(
                                    label = "Norm",
                                    selected = sensitivity == Sensitivity.NORMAL,
                                    accent = OrbitColor.Windows,
                                    onClick = { onSensitivity(Sensitivity.NORMAL) },
                                    modifier = Modifier.weight(1f),
                                )
                                OrbitActionChip(
                                    label = "Fast",
                                    selected = sensitivity == Sensitivity.FAST,
                                    accent = OrbitColor.Windows,
                                    onClick = { onSensitivity(Sensitivity.FAST) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        item {
                            OrbitActionChip(
                                label = "Forget PC",
                                glyph = OrbitGlyph.Trash,
                                danger = true,
                                onClick = onForget,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            if (sent != null) {
                item {
                    Text(
                        text = sent.orEmpty(),
                        color = if (sent == "Sent" || sent?.startsWith("Opening") == true) {
                            OrbitColor.Android
                        } else {
                            OrbitColor.Error
                        },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun PcAppPickerScreen(
    apps: List<PcApp>,
    connected: Boolean,
    onRefresh: () -> Unit,
    onSelect: (PcApp) -> Unit,
    onBack: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(apps, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) apps
        else apps.filter { it.name.lowercase().contains(q) }
    }

    Scaffold(timeText = { TimeText() }) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = rememberScalingLazyListState(),
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 30.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                OrbitHeaderBar(
                    title = "pc://apps",
                    accent = OrbitColor.Windows,
                    onBack = onBack,
                )
            }
            if (!connected) {
                item {
                    OrbitCard(modifier = Modifier.fillMaxWidth(), accent = OrbitColor.Error) {
                        Text(
                            text = "PC offline",
                            color = OrbitColor.Error,
                            fontSize = 12.sp,
                        )
                        Text(
                            text = "Connect the PC via Bluetooth to load Windows apps.",
                            color = OrbitColor.Muted,
                            fontSize = 11.sp,
                        )
                    }
                }
            } else {
                item {
                    val shape = RoundedCornerShape(8.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(OrbitColor.Surface)
                            .border(1.dp, OrbitColor.SurfaceVariant, shape)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        if (query.isEmpty()) {
                            Text("Search PC apps…", color = OrbitColor.Muted, fontSize = 11.sp)
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = OrbitColor.Text, fontSize = 11.sp),
                            cursorBrush = SolidColor(OrbitColor.Windows),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                item {
                    OrbitActionChip(
                        label = "Refresh apps",
                        glyph = OrbitGlyph.Refresh,
                        accent = OrbitColor.Windows,
                        onClick = onRefresh,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (filtered.isEmpty()) {
                    item {
                        Text(
                            text = if (apps.isEmpty()) "Loading PC apps…" else "No matching apps",
                            color = OrbitColor.Muted,
                            fontSize = 11.sp,
                        )
                    }
                } else {
                    items(filtered, key = { it.id }) { app ->
                        OrbitActionChip(
                            label = app.name,
                            accent = OrbitColor.Windows,
                            onClick = { onSelect(app) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
