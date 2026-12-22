package com.pieceofsheit.watchremote.wear

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.rotary.onPreRotaryScrollEvent
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import com.pieceofsheit.watchremote.shared.DiscoveredTv
import com.pieceofsheit.watchremote.shared.OrbitCue
import com.pieceofsheit.watchremote.shared.OrbitSoundEngine
import com.pieceofsheit.watchremote.shared.TvAppInfo
import com.pieceofsheit.watchremote.shared.TvNavKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class TvOverlay {
    None,
    AppsPicker,
    Keyboard,
}

@Composable
fun TvScreen(
    tv: TvClientState,
    tvApps: List<TvAppInfo> = emptyList(),
    pinnedShortcuts: List<TvAppInfo> = emptyList(),
    onBack: () -> Unit,
    onPairTv: (DiscoveredTv) -> Unit,
    onApprove: () -> Unit,
    onCancel: () -> Unit,
    onForget: () -> Unit,
    onAirMouse: () -> Unit,
    onNav: (String) -> Boolean,
    onScroll: (Int) -> Boolean = { false },
    onSendText: (String) -> Boolean = { false },
    onRefreshApps: () -> Boolean = { false },
    onOpenApp: (String) -> Boolean = { false },
    onToggleShortcut: (TvAppInfo) -> Boolean = { false },
    sensitivity: Int,
    onSensitivity: (Int) -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val accent = orbitAccentColor()
    val rotary = remember { RotaryClicks() }
    val bezelFocusRequester = remember { FocusRequester() }
    val listState = rememberScalingLazyListState()

    var sent by remember { mutableStateOf<String?>(null) }
    var wasConfirm by remember { mutableStateOf(false) }
    var overlay by remember { mutableStateOf(TvOverlay.None) }
    var textInput by remember { mutableStateOf("") }
    var focusTick by remember { mutableIntStateOf(0) }
    val connected = tv.link == LinkState.Connected
    val pairing = tv.pairing

    val view = LocalView.current
    val keepScreenOn = pairing !is PairingUi.None
    DisposableEffect(view, keepScreenOn) {
        val previous = view.keepScreenOn
        view.keepScreenOn = keepScreenOn
        onDispose { view.keepScreenOn = previous }
    }

    val bezelActive = tv.paired && overlay == TvOverlay.None

    LaunchedEffect(overlay, connected, focusTick) {
        if (bezelActive) {
            delay(60)
            runCatching { bezelFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(pairing, tv.paired) {
        if (pairing is PairingUi.Confirm) wasConfirm = true
        if (tv.paired && wasConfirm) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            delay(250)
            wasConfirm = false
        } else if (pairing is PairingUi.None && !tv.paired) {
            wasConfirm = false
        }
    }

    fun flashFeedback(ok: Boolean, okLabel: String = "Sent") {
        sent = if (ok) okLabel else "Not connected"
        scope.launch {
            delay(1_100)
            sent = null
        }
    }

    fun sendKey(key: String) {
        flashFeedback(onNav(key))
        focusTick++
    }

    fun handleBezelPixels(verticalScrollPixels: Float): Boolean {
        if (!bezelActive || !connected) return false
        val steps = rotary.onScroll(verticalScrollPixels)
        if (steps != 0) {
            onScroll(steps * 150)
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        return true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OrbitColor.Background)
            .onPreRotaryScrollEvent { event -> handleBezelPixels(event.verticalScrollPixels) }
            .onRotaryScrollEvent { event -> handleBezelPixels(event.verticalScrollPixels) }
            .then(
                if (bezelActive) {
                    Modifier.focusRequester(bezelFocusRequester).focusable()
                } else {
                    Modifier
                },
            ),
    ) {
        Scaffold(timeText = { TimeText() }) {
            ScalingLazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                rotaryScrollableBehavior = if (bezelActive) null else RotaryScrollableDefaults.behavior(listState),
                contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 34.dp, bottom = 34.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item {
                    OrbitHeaderBar(
                        title = tv.tvName ?: "Android TV",
                        link = tv.link,
                        accent = accent,
                        onBack = onBack,
                    )
                }

                when {
                    pairing is PairingUi.Confirm -> {
                        item {
                            OrbitCard(modifier = Modifier.fillMaxWidth(), accent = accent) {
                                Text(
                                    text = "Confirm TV code",
                                    fontSize = 11.sp,
                                    color = OrbitColor.Muted,
                                )
                                Text(
                                    text = pairing.code,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = accent,
                                )
                                Text(
                                    text = pairing.name,
                                    fontSize = 11.sp,
                                    color = OrbitColor.Text,
                                )
                            }
                        }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                OrbitActionChip(
                                    label = "Cancel",
                                    danger = true,
                                    onClick = onCancel,
                                    modifier = Modifier.weight(1f),
                                )
                                OrbitActionChip(
                                    label = "Approve",
                                    selected = true,
                                    accent = accent,
                                    onClick = onApprove,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    !tv.paired -> {
                        item {
                            OrbitCard(modifier = Modifier.fillMaxWidth(), accent = accent) {
                                Text(
                                    text = "Pair Android TV",
                                    color = OrbitColor.Text,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Open Orbit TV on the same Wi-Fi and select Pair New Device.",
                                    color = OrbitColor.Muted,
                                    fontSize = 11.sp,
                                )
                                if (tv.error != null) {
                                    Text(
                                        text = tv.error,
                                        color = OrbitColor.Error,
                                        fontSize = 11.sp,
                                    )
                                }
                            }
                        }
                        if (tv.availableTvs.isEmpty()) {
                            item {
                                Text(
                                    text = "Scanning Wi-Fi for Orbit TV…",
                                    color = OrbitColor.Muted,
                                    fontSize = 11.sp,
                                )
                            }
                        } else {
                            items(tv.availableTvs, key = { it.id }) { found ->
                                OrbitActionChip(
                                    label = "Pair ${found.name}",
                                    selected = true,
                                    accent = accent,
                                    onClick = { onPairTv(found) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }

                    else -> {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (connected) 1f else 0.55f),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                OrbitActionChip(
                                    label = "Air Mouse",
                                    glyph = OrbitGlyph.Crosshair,
                                    selected = false,
                                    accent = accent,
                                    onClick = onAirMouse,
                                    modifier = Modifier.weight(1.2f),
                                )
                                OrbitActionChip(
                                    label = "Type",
                                    glyph = OrbitGlyph.Keyboard,
                                    accent = accent,
                                    onClick = {
                                        textInput = ""
                                        overlay = TvOverlay.Keyboard
                                    },
                                    modifier = Modifier.weight(0.9f),
                                )
                            }
                        }

                        // Tactile D-pad remote; Watch6 Classic bezel continuously scrolls TV.
                        item {
                            OrbitCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (connected) 1f else 0.45f),
                                accent = accent,
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        OrbitActionChip(
                                            label = "Back",
                                            glyph = OrbitGlyph.Back,
                                            accent = accent,
                                            onClick = { sendKey(TvNavKey.BACK) },
                                            modifier = Modifier.weight(1f),
                                        )
                                        OrbitActionChip(
                                            label = "",
                                            glyph = OrbitGlyph.Up,
                                            accent = accent,
                                            onClick = { sendKey(TvNavKey.DPAD_UP) },
                                            modifier = Modifier.weight(1f),
                                        )
                                        OrbitActionChip(
                                            label = "Home",
                                            accent = accent,
                                            onClick = { sendKey(TvNavKey.HOME) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        OrbitActionChip(
                                            label = "",
                                            glyph = OrbitGlyph.Left,
                                            accent = accent,
                                            onClick = { sendKey(TvNavKey.DPAD_LEFT) },
                                            modifier = Modifier.weight(1f),
                                        )
                                        OrbitActionChip(
                                            label = "OK",
                                            selected = true,
                                            accent = accent,
                                            onClick = { sendKey(TvNavKey.DPAD_CENTER) },
                                            modifier = Modifier.weight(1f),
                                        )
                                        OrbitActionChip(
                                            label = "",
                                            glyph = OrbitGlyph.Right,
                                            accent = accent,
                                            onClick = { sendKey(TvNavKey.DPAD_RIGHT) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        OrbitActionChip(
                                            label = "",
                                            glyph = OrbitGlyph.VolumeDown,
                                            accent = accent,
                                            onClick = { sendKey(TvNavKey.VOL_DOWN) },
                                            modifier = Modifier.weight(1f),
                                        )
                                        OrbitActionChip(
                                            label = "",
                                            glyph = OrbitGlyph.Down,
                                            accent = accent,
                                            onClick = { sendKey(TvNavKey.DPAD_DOWN) },
                                            modifier = Modifier.weight(1f),
                                        )
                                        OrbitActionChip(
                                            label = "",
                                            glyph = OrbitGlyph.VolumeUp,
                                            accent = accent,
                                            onClick = { sendKey(TvNavKey.VOL_UP) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        OrbitActionChip(
                                            label = "Mute",
                                            glyph = OrbitGlyph.Mute,
                                            accent = accent,
                                            onClick = { sendKey(TvNavKey.MUTE) },
                                            modifier = Modifier.weight(1f),
                                        )
                                        OrbitActionChip(
                                            label = "Play",
                                            glyph = OrbitGlyph.PlayPause,
                                            accent = accent,
                                            onClick = { sendKey(TvNavKey.PLAY_PAUSE) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    Text(
                                        text = if (connected) "Turn bezel to scroll TV" else "Waiting for TV on Wi-Fi",
                                        color = OrbitColor.Muted,
                                        fontSize = 11.sp,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }

                        // Pinned TV App Shortcuts + TV Apps Picker
                        item { SectionLabel("App shortcuts") }

                        if (pinnedShortcuts.isEmpty()) {
                            item {
                                OrbitActionChip(
                                    label = "Pin TV shortcuts",
                                    glyph = OrbitGlyph.Apps,
                                    accent = accent,
                                    onClick = {
                                        onRefreshApps()
                                        overlay = TvOverlay.AppsPicker
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        } else {
                            val pairs = pinnedShortcuts.chunked(2)
                            items(pairs.size) { rowIndex ->
                                val rowApps = pairs[rowIndex]
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .alpha(if (connected) 1f else 0.45f),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    rowApps.forEach { app ->
                                        OrbitActionChip(
                                            label = app.label,
                                            accent = accent,
                                            onClick = {
                                                flashFeedback(onOpenApp(app.packageName), app.label)
                                                focusTick++
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (rowApps.size == 1) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        item {
                            OrbitActionChip(
                                label = if (pinnedShortcuts.isEmpty()) "All TV apps" else "Manage TV apps",
                                glyph = OrbitGlyph.Apps,
                                accent = accent,
                                onClick = {
                                    onRefreshApps()
                                    overlay = TvOverlay.AppsPicker
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (connected) 1f else 0.45f),
                            )
                        }

                        item { SectionLabel("Air Mouse speed") }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                OrbitActionChip(
                                    label = "Slow",
                                    selected = sensitivity == Sensitivity.SLOW,
                                    accent = accent,
                                    onClick = {
                                        onSensitivity(Sensitivity.SLOW)
                                        focusTick++
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                OrbitActionChip(
                                    label = "Norm",
                                    selected = sensitivity == Sensitivity.NORMAL,
                                    accent = accent,
                                    onClick = {
                                        onSensitivity(Sensitivity.NORMAL)
                                        focusTick++
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                OrbitActionChip(
                                    label = "Fast",
                                    selected = sensitivity == Sensitivity.FAST,
                                    accent = accent,
                                    onClick = {
                                        onSensitivity(Sensitivity.FAST)
                                        focusTick++
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        item {
                            OrbitActionChip(
                                label = "Forget TV",
                                glyph = OrbitGlyph.Trash,
                                danger = true,
                                onClick = onForget,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                if (sent != null) {
                    item {
                        Text(
                            text = sent.orEmpty(),
                            color = if (sent == "Not connected") OrbitColor.Error else accent,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                        )
                    }
                }
            }
        }

        // Overlay 1: TV App Launcher & Shortcuts Manager
        AnimatedVisibility(
            visible = overlay == TvOverlay.AppsPicker,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            TvAppsPickerOverlay(
                apps = tvApps,
                pinnedPackages = remember(pinnedShortcuts) {
                    pinnedShortcuts.map { it.packageName }.toSet()
                },
                accent = accent,
                onLaunch = { app ->
                    flashFeedback(onOpenApp(app.packageName), app.label)
                    overlay = TvOverlay.None
                },
                onTogglePin = { app ->
                    val added = onToggleShortcut(app)
                    OrbitSoundEngine.play(context, OrbitCue.TOGGLE, 0.30f)
                    flashFeedback(true, if (added) "Pinned ${app.label}" else "Unpinned")
                },
                onRefresh = { onRefreshApps() },
                onClose = { overlay = TvOverlay.None },
            )
        }

        // Overlay 2: Watch Keyboard -> TV text entry
        AnimatedVisibility(
            visible = overlay == TvOverlay.Keyboard,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            TvTextOverlay(
                text = textInput,
                accent = accent,
                onTextChange = { textInput = it },
                onSend = {
                    val value = textInput
                    textInput = ""
                    if (value.isNotBlank()) {
                        flashFeedback(onSendText(value), "Typed")
                    }
                    overlay = TvOverlay.None
                },
                onCancel = {
                    textInput = ""
                    overlay = TvOverlay.None
                },
            )
        }
    }
}

@Composable
private fun TvAppsPickerOverlay(
    apps: List<TvAppInfo>,
    pinnedPackages: Set<String>,
    accent: Color,
    onLaunch: (TvAppInfo) -> Unit,
    onTogglePin: (TvAppInfo) -> Unit,
    onRefresh: () -> Unit,
    onClose: () -> Unit,
) {
    val listState = rememberScalingLazyListState()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OrbitColor.Background.copy(alpha = 0.96f)),
    ) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 30.dp, bottom = 34.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                OrbitHeaderBar(
                    title = "TV apps",
                    accent = accent,
                    onBack = onClose,
                )
            }
            item {
                OrbitActionChip(
                    label = "Refresh list",
                    glyph = OrbitGlyph.Refresh,
                    accent = accent,
                    onClick = onRefresh,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (apps.isEmpty()) {
                item {
                    OrbitCard(modifier = Modifier.fillMaxWidth(), accent = accent) {
                        Text(
                            text = "No TV apps received yet",
                            color = OrbitColor.Text,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Ensure Wi-Fi connection is active and tap Refresh list.",
                            color = OrbitColor.Muted,
                            fontSize = 11.sp,
                        )
                    }
                }
            } else {
                items(apps, key = { it.packageName }) { app ->
                    val pinned = app.packageName in pinnedPackages
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(OrbitColor.ButtonShape)
                            .background(OrbitColor.SurfaceVariant)
                            .border(
                                width = 1.dp,
                                color = if (pinned) accent.copy(alpha = 0.6f) else OrbitColor.Border,
                                shape = OrbitColor.ButtonShape,
                            )
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = app.label,
                            color = OrbitColor.Text,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onLaunch(app) }
                                .padding(vertical = 4.dp),
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (pinned) accent else OrbitColor.CardMuted)
                                .clickable { onTogglePin(app) }
                                .padding(horizontal = 7.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = if (pinned) "Pinned" else "Pin",
                                color = if (pinned) onSelectedInk(accent) else OrbitColor.Muted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvTextOverlay(
    text: String,
    accent: Color,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onCancel: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val currentOnSend by rememberUpdatedState(onSend)

    LaunchedEffect(Unit) {
        delay(100)
        runCatching { focusRequester.requestFocus() }
        delay(140)
        keyboard?.show()
    }
    DisposableEffect(Unit) {
        onDispose { keyboard?.hide() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OrbitColor.Background.copy(alpha = 0.96f))
            .padding(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "Type to TV",
                color = OrbitColor.Text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Type or use mic, then tap Send.",
                color = OrbitColor.Muted,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                lineHeight = 13.sp,
            )
            val shape = RoundedCornerShape(8.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.95f)
                    .heightIn(min = 40.dp, max = 76.dp)
                    .clip(shape)
                    .background(OrbitColor.Surface)
                    .border(1.dp, accent.copy(alpha = 0.75f), shape)
                    .clickable {
                        focusRequester.requestFocus()
                        keyboard?.show()
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (text.isEmpty()) {
                    Text(
                        text = "Enter text…",
                        color = OrbitColor.Muted,
                        fontSize = 11.sp,
                    )
                }
                BasicTextField(
                    value = text,
                    onValueChange = onTextChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyUp &&
                                (event.key == Key.Enter || event.key == Key.NumPadEnter) &&
                                !event.isShiftPressed
                            ) {
                                keyboard?.hide()
                                currentOnSend()
                                true
                            } else {
                                false
                            }
                        },
                    textStyle = TextStyle(
                        color = OrbitColor.Text,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                    ),
                    cursorBrush = SolidColor(accent),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        autoCorrectEnabled = true,
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Send,
                    ),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            keyboard?.hide()
                            currentOnSend()
                        },
                        onDone = {
                            keyboard?.hide()
                            currentOnSend()
                        },
                        onGo = {
                            keyboard?.hide()
                            currentOnSend()
                        },
                    ),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(0.95f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OrbitActionChip(
                    label = "Cancel",
                    onClick = {
                        keyboard?.hide()
                        onCancel()
                    },
                    modifier = Modifier.weight(1f),
                )
                OrbitActionChip(
                    label = "Send",
                    selected = true,
                    accent = accent,
                    onClick = {
                        keyboard?.hide()
                        onSend()
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
