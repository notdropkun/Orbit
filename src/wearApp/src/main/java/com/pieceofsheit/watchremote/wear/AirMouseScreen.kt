package com.pieceofsheit.watchremote.wear

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CompactChip
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.pieceofsheit.watchremote.shared.OrbitCue
import com.pieceofsheit.watchremote.shared.OrbitSoundEngine
import com.pieceofsheit.watchremote.shared.TvNavKey
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AirMouseScreen(
    onBack: () -> Unit,
    onSend: (ByteArray) -> Boolean,
    sensitivity: Int,
    onSensitivity: (Int) -> Unit,
    isTv: Boolean = false,
    onTvNav: (String) -> Boolean = { false },
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val pc by BleServer.state.collectAsStateWithLifecycle()
    val tv by WifiTvClient.state.collectAsStateWithLifecycle()
    val pcTextStatus by BleServer.textStatus.collectAsStateWithLifecycle()
    val tvTextStatus by WifiTvClient.textStatus.collectAsStateWithLifecycle()
    val activeLink = if (isTv) tv.link else pc.link
    val activeAccent = orbitAccentColor()
    val textStatusCode = if (isTv) tvTextStatus else pcTextStatus
    val focusRequester = remember { FocusRequester() }
    val rotary = remember { RotaryClicks() }

    var notice by remember { mutableStateOf<String?>(null) }
    var hint by remember { mutableStateOf<String?>(null) }
    var calibrationChooser by remember { mutableStateOf(false) }
    var fixStepChooser by remember { mutableStateOf(false) }
    var typingOpen by remember { mutableStateOf(false) }
    var draftText by remember { mutableStateOf("") }
    var textSession by remember { mutableStateOf(1) }
    var dragHeld by remember { mutableStateOf(false) }
    var twoFingerActive by remember { mutableStateOf(false) }
    var holdJob by remember { mutableStateOf<Job?>(null) }
    var rotaryFocusTick by remember { mutableStateOf(0) }

    val airMouse = remember {
        AirMouse(
            context = context,
            calibrationStore = WristCalibrationStore(context),
            send = onSend,
            onError = {
                notice = "Not connected"
                scope.launch {
                    delay(1_200)
                    if (notice == "Not connected") notice = null
                }
            },
            onCalibration = { event ->
                when (event) {
                    is WristCalibEvent.Done -> {
                        hint = "Test the response"
                        rotaryFocusTick++
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    is WristCalibEvent.Failed -> {
                        hint = null
                        notice = event.message
                        rotaryFocusTick++
                    }
                    else -> Unit
                }
            },
            onDwellClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                hint = "Dwell click"
                scope.launch {
                    delay(900)
                    if (hint == "Dwell click") hint = null
                }
            },
            onTwistRightClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                hint = "Right click"
                scope.launch {
                    delay(900)
                    if (hint == "Right click") hint = null
                }
            },
        )
    }

    val calibrationUi by airMouse.calibrationUi.collectAsStateWithLifecycle()
    val previewPoint by airMouse.preview.collectAsStateWithLifecycle()
    val dwellProgress by airMouse.dwellProgress.collectAsStateWithLifecycle()
    var dwellEnabled by remember { mutableStateOf(airMouse.isDwellEnabled()) }
    val overlayActive by rememberUpdatedState(
        typingOpen || calibrationUi != null || calibrationChooser,
    )

    LaunchedEffect(sensitivity) {
        airMouse.setSensitivity(sensitivity)
    }
    LaunchedEffect(rotaryFocusTick) {
        if (rotaryFocusTick > 0) runCatching { focusRequester.requestFocus() }
    }
    LaunchedEffect(textStatusCode) {
        val code = textStatusCode ?: return@LaunchedEffect
        if (isTv) WifiTvClient.clearTextStatus() else BleServer.clearTextStatus()
        notice = when (code) {
            PcTextStatus.INSERTED -> "Inserted"
            PcTextStatus.COPIED -> "Text copied (no field)"
            PcTextStatus.PASSWORD_FIELD -> "Password field — not filled"
            PcTextStatus.TOO_LONG -> "Text too long"
            PcTextStatus.ERROR -> "Text transfer failed"
            else -> null
        }
        delay(2_600)
        notice = null
    }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
    DisposableEffect(airMouse, lifecycleOwner) {
        fun releaseHoldAndFreeze() {
            holdJob?.cancel()
            holdJob = null
            twoFingerActive = false
            if (dragHeld) {
                airMouse.button(down = false)
                dragHeld = false
            }
            airMouse.freeze()
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> airMouse.start()
                Lifecycle.Event.ON_RESUME -> if (!overlayActive) airMouse.resume()
                Lifecycle.Event.ON_PAUSE -> releaseHoldAndFreeze()
                Lifecycle.Event.ON_STOP -> {
                    releaseHoldAndFreeze()
                    airMouse.stop()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            airMouse.start()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            holdJob?.cancel()
            if (dragHeld) onSend(PcPacket.mouseButton(down = false))
            airMouse.stop()
        }
    }
    DisposableEffect(view, typingOpen) {
        val previous = view.keepScreenOn
        view.keepScreenOn = !typingOpen
        onDispose { view.keepScreenOn = previous }
    }

    fun openTyping() {
        if (typingOpen || calibrationUi != null || calibrationChooser) return
        if (activeLink != LinkState.Connected) {
            notice = if (isTv) "Connect to TV first" else "Connect to PC first"
            return
        }
        holdJob?.cancel()
        holdJob = null
        twoFingerActive = false
        if (dragHeld) {
            airMouse.button(down = false)
            dragHeld = false
        }
        airMouse.freeze()
        draftText = ""
        typingOpen = true
    }

    fun closeTyping() {
        if (!typingOpen) return
        typingOpen = false
        draftText = ""
        airMouse.resume()
        rotaryFocusTick++
    }

    fun submitTyping(text: String) {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val utf8 = normalized.toByteArray(Charsets.UTF_8)
        if (utf8.isEmpty()) {
            closeTyping()
            return
        }
        if (utf8.size > PcPacket.MAX_TEXT_BYTES) {
            notice = "Text too long (${PcPacket.MAX_TEXT_BYTES} B max)"
            return
        }
        if (activeLink != LinkState.Connected) {
            notice = if (isTv) "Connect to TV first" else "Connect to PC first"
            closeTyping()
            return
        }
        val sentAll = if (isTv) {
            WifiTvClient.sendTextChunks(textSession, normalized)
        } else {
            val chunks = PcPacket.textChunks(
                session = textSession,
                text = normalized,
                maxChunkBytes = PcPacket.maxTextChunkBytes(pc.mtu),
            )
            chunks.isNotEmpty() && chunks.all { onSend(it) }
        }
        if (sentAll) {
            textSession = (textSession + 1) and 0xFFFF
            OrbitSoundEngine.play(context, OrbitCue.TAP, 0.4f)
            hint = "Text sent"
            scope.launch {
                delay(1_400)
                if (hint == "Text sent") hint = null
            }
        } else {
            notice = "Not connected"
        }
        closeTyping()
    }

    BackHandler(enabled = typingOpen) {
        closeTyping()
    }

    fun resumeAfterClick() {
        scope.launch {
            delay(CLICK_RESUME_MS)
            if (!twoFingerActive && !typingOpen) airMouse.resumeFree()
        }
    }

    fun onTwoFingerDown() {
        if (twoFingerActive || typingOpen || calibrationUi != null || calibrationChooser) return
        twoFingerActive = true
        airMouse.freeze()
        holdJob?.cancel()
        holdJob = scope.launch {
            delay(HOLD_GATE_MS)
            if (!twoFingerActive || dragHeld) return@launch
            dragHeld = airMouse.button(down = true)
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            delay(SETTLE_MS)
            if (twoFingerActive) airMouse.resumeFree()
        }
    }

    fun onTwoFingerUp() {
        if (!twoFingerActive) return
        twoFingerActive = false
        holdJob?.cancel()
        holdJob = null
        if (dragHeld) {
            airMouse.button(down = false)
            dragHeld = false
            airMouse.resumeFree()
        } else if (airMouse.click(right = true)) {
            resumeAfterClick()
        } else {
            airMouse.resumeFree()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OrbitColor.Background)
            .onRotaryScrollEvent { event ->
                if (overlayActive) {
                    return@onRotaryScrollEvent true
                }
                val steps = rotary.onScroll(event.verticalScrollPixels)
                if (steps != 0) {
                    if (isTv) {
                        WifiTvClient.sendScroll(0, steps * 150)
                    } else {
                        airMouse.nudge(steps)
                    }
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                true
            }
            .focusRequester(focusRequester)
            .focusable(),
    ) {
        // Sibling touch-click surface behind buttons so button taps never freeze or ghost-click.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (down.isConsumed || overlayActive) {
                            waitForUpOrCancellation()
                            return@awaitEachGesture
                        }
                        airMouse.freeze()
                        var second = false
                        var cancelled = false
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.any { it.isConsumed }) {
                                cancelled = true
                            }
                            val pressedNow = event.changes.count { it.pressed }
                            val now = event.changes.firstOrNull()?.uptimeMillis
                                ?: down.uptimeMillis
                            if (!cancelled && !second && pressedNow >= 2 &&
                                now - down.uptimeMillis <= SECOND_FINGER_MS
                            ) {
                                second = true
                                onTwoFingerDown()
                            }
                            if (pressedNow == 0) {
                                val elapsed = now - down.uptimeMillis
                                val tap = !cancelled && !second && elapsed in MIN_TAP_MS..TAP_MAX_MS
                                when {
                                    cancelled -> {
                                        holdJob?.cancel()
                                        holdJob = null
                                        twoFingerActive = false
                                        if (dragHeld) {
                                            airMouse.button(down = false)
                                            dragHeld = false
                                        }
                                        airMouse.resumeFree()
                                    }
                                    second && elapsed < MIN_TWO_FINGER_MS -> {
                                        holdJob?.cancel()
                                        holdJob = null
                                        twoFingerActive = false
                                        airMouse.resumeFree()
                                    }
                                    second -> onTwoFingerUp()
                                    tap -> {
                                        airMouse.click(right = false)
                                        resumeAfterClick()
                                    }
                                    else -> airMouse.resumeFree()
                                }
                                return@awaitEachGesture
                            }
                        }
                    }
                },
        )
        Canvas(modifier = Modifier.fillMaxSize()) {
            val color = OrbitColor.Text.copy(alpha = 0.18f)
            val arm = size.minDimension * 0.05f
            val gap = size.minDimension * 0.016f
            drawLine(color, Offset(center.x - arm, center.y), Offset(center.x - gap, center.y))
            drawLine(color, Offset(center.x + gap, center.y), Offset(center.x + arm, center.y))
            drawLine(color, Offset(center.x, center.y - arm), Offset(center.x, center.y - gap))
            drawLine(color, Offset(center.x, center.y + gap), Offset(center.x, center.y + arm))
            drawCircle(
                color = color,
                radius = gap,
                style = Stroke(1.dp.toPx()),
            )
            if (dwellEnabled && dwellProgress > 0.02f && !overlayActive) {
                val ringRadius = size.minDimension * 0.145f
                val strokeWidth = 2.5.dp.toPx()
                drawCircle(
                    color = activeAccent.copy(alpha = 0.18f),
                    radius = ringRadius,
                    style = Stroke(strokeWidth),
                )
                drawArc(
                    color = activeAccent,
                    startAngle = -90f,
                    sweepAngle = 360f * dwellProgress.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                    size = Size(ringRadius * 2f, ringRadius * 2f),
                    style = Stroke(strokeWidth),
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            OrbitHeaderBar(
                title = if (isTv) "tv://mouse" else "win://mouse",
                link = activeLink,
                accent = activeAccent,
                onBack = onBack,
            )

            Text(
                text = when {
                    !isTv && !pc.bluetoothEnabled ->
                        "Bluetooth is off.\nBluetooth is required for Air Mouse."
                    isTv && !tv.wifiReady ->
                        "Wi-Fi is required for Android TV control."
                    notice != null -> notice!!
                    hint != null -> hint!!
                    isTv && dwellEnabled -> "Hold ~1s: click · Twist: right\nBezel: scroll web page"
                    isTv -> "Bezel: scroll web page\nTap: left · 2-finger: right/drag"
                    dwellEnabled -> "Hold ~1s: left · Twist: right\nTap: left · 2-finger: right/drag"
                    else -> "Point to move\nTap: left · 2-finger tap: right\n2-finger hold: drag · Bezel: nudge"
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, start = 12.dp, end = 12.dp),
                color = when {
                    (!isTv && !pc.bluetoothEnabled) || (isTv && !tv.wifiReady) || notice != null -> OrbitColor.Error
                    hint != null -> activeAccent
                    else -> OrbitColor.Muted
                },
                fontSize = 9.sp,
                textAlign = TextAlign.Center,
                lineHeight = 11.sp,
            )

            if (isTv) {
                Row(
                    modifier = Modifier.fillMaxWidth(0.76f).padding(top = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OrbitActionChip(
                        label = "Back",
                        glyph = OrbitGlyph.Back,
                        accent = OrbitColor.Tv,
                        onClick = { onTvNav(TvNavKey.BACK) },
                        modifier = Modifier.weight(1f),
                    )
                    OrbitActionChip(
                        label = "Home",
                        accent = OrbitColor.Tv,
                        onClick = { onTvNav(TvNavKey.HOME) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            TypeButton(
                enabled = activeLink == LinkState.Connected,
                onClick = { openTyping() },
            )
            Text(
                text = "Keyboard / Gboard voice",
                color = OrbitColor.Muted,
                fontSize = 9.sp,
                modifier = Modifier.padding(top = 2.dp),
            )

            Spacer(Modifier.weight(1f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ActionChip(
                    label = "Center",
                    modifier = Modifier.weight(1f),
                ) {
                    airMouse.recenter()
                    rotaryFocusTick++
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                ActionChip(
                    label = "Dwell",
                    selected = dwellEnabled,
                    modifier = Modifier.weight(1f),
                ) {
                    val next = !dwellEnabled
                    dwellEnabled = next
                    airMouse.setDwellEnabled(next)
                    hint = if (next) "Dwell click on" else "Dwell click off"
                    scope.launch {
                        delay(1_100)
                        if (hint?.startsWith("Dwell click") == true) hint = null
                    }
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                ActionChip(
                    label = if (calibrationUi != null) "Calib" else "Setup",
                    selected = calibrationUi != null,
                    modifier = Modifier.weight(1f),
                ) {
                    if (calibrationUi == null) calibrationChooser = true
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ActionChip(
                    label = "Slow",
                    selected = sensitivity == Sensitivity.SLOW,
                    modifier = Modifier.weight(1f),
                ) { onSensitivity(Sensitivity.SLOW) }
                ActionChip(
                    label = "Normal",
                    selected = sensitivity == Sensitivity.NORMAL,
                    modifier = Modifier.weight(1f),
                ) { onSensitivity(Sensitivity.NORMAL) }
                ActionChip(
                    label = "Fast",
                    selected = sensitivity == Sensitivity.FAST,
                    modifier = Modifier.weight(1f),
                ) { onSensitivity(Sensitivity.FAST) }
            }
        }

        if (calibrationChooser) {
            CalibrationChooser(
                activeSlot = airMouse.activeProfileSlot(),
                profiles = List(WristCalibrationStore.SLOT_COUNT) { slot ->
                    airMouse.profileCalibration(slot) != null
                },
                onProfile = { slot ->
                    if (airMouse.profileCalibration(slot) != null) {
                        airMouse.applyProfile(slot)
                        calibrationChooser = false
                        hint = "Profile ${slot + 1} loaded"
                        rotaryFocusTick++
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    } else {
                        airMouse.selectProfileSlot(slot)
                        calibrationChooser = false
                        hint = "Profile ${slot + 1} selected"
                        rotaryFocusTick++
                    }
                },
                onFull = {
                    calibrationChooser = false
                    airMouse.startCalibration(CalibrationMode.FULL)
                },
                onQuick = {
                    calibrationChooser = false
                    airMouse.startCalibration(CalibrationMode.QUICK)
                },
                onDismiss = { calibrationChooser = false },
            )
        }

        val calibration = calibrationUi
        if (calibration != null) {
            CalibrationOverlay(
                state = calibration,
                preview = previewPoint,
                sensitivity = sensitivity,
                onSensitivity = onSensitivity,
                onCapture = { airMouse.captureCalibrationStep() },
                onBack = { airMouse.backCalibrationStep() },
                onCancel = {
                    fixStepChooser = false
                    airMouse.cancelCalibration()
                    rotaryFocusTick++
                },
                onCommit = {
                    airMouse.commitCalibration()
                    hint = "Calibrated"
                    rotaryFocusTick++
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                },
                onFix = { fixStepChooser = true },
                onRestart = {
                    fixStepChooser = false
                    airMouse.restartCalibration()
                },
            )
        }

        if (fixStepChooser && calibration?.previewing == true) {
            StepFixChooser(
                onStep = { step ->
                    fixStepChooser = false
                    airMouse.reeditCalibrationStep(step)
                    rotaryFocusTick++
                },
                onRetryAll = {
                    fixStepChooser = false
                    airMouse.restartCalibration()
                },
                onDismiss = { fixStepChooser = false },
            )
        }

        if (typingOpen) {
            TypingOverlay(
                text = draftText,
                onTextChange = { draftText = it },
                onSend = { submitTyping(draftText) },
                onCancel = { closeTyping() },
            )
        }
    }
}

@Composable
private fun CalibrationChooser(
    activeSlot: Int,
    profiles: List<Boolean>,
    onProfile: (Int) -> Unit,
    onFull: () -> Unit,
    onQuick: () -> Unit,
    onDismiss: () -> Unit,
) {
    CalibrationScrim {
        Text(
            text = "Calibrate",
            style = MaterialTheme.typography.title3,
            color = OrbitColor.Text,
        )
        Text(
            text = "Aim at each target, then tap Capture when steady. Nothing is timed.",
            color = OrbitColor.Muted,
            fontSize = 9.sp,
            textAlign = TextAlign.Center,
            lineHeight = 11.sp,
        )
        Row(
            modifier = Modifier.fillMaxWidth(0.92f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            profiles.forEachIndexed { slot, saved ->
                ActionChip(
                    label = if (saved) "P${slot + 1} •" else "P${slot + 1}",
                    selected = slot == activeSlot,
                    modifier = Modifier.weight(1f),
                ) { onProfile(slot) }
            }
        }
        Text(
            text = "Tap a saved slot to use it, or an empty slot to choose where a new setup is saved.",
            color = OrbitColor.Muted,
            fontSize = 8.sp,
            textAlign = TextAlign.Center,
            lineHeight = 10.sp,
        )
        OrbitActionChip(
            label = "Quick recentre",
            onClick = onQuick,
            modifier = Modifier.fillMaxWidth(0.88f),
        )
        OrbitActionChip(
            label = "Full setup (3 poses)",
            selected = true,
            accent = OrbitColor.Windows,
            onClick = onFull,
            modifier = Modifier.fillMaxWidth(0.88f),
        )
        OrbitActionChip(
            label = "Cancel",
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(0.6f),
        )
    }
}

@Composable
private fun CalibrationOverlay(
    state: CalibrationUiState,
    preview: PointerPreview?,
    sensitivity: Int,
    onSensitivity: (Int) -> Unit,
    onCapture: () -> Unit,
    onBack: () -> Unit,
    onCancel: () -> Unit,
    onCommit: () -> Unit,
    onFix: () -> Unit,
    onRestart: () -> Unit,
) {
    val steps = if (state.mode == CalibrationMode.FULL) {
        listOf(
            WristCalibStep.CENTRE,
            WristCalibStep.RIGHT,
            WristCalibStep.TOP,
        )
    } else {
        listOf(WristCalibStep.CENTRE)
    }
    val index = steps.indexOf(state.step).coerceAtLeast(0)
    val stability by animateFloatAsState(
        targetValue = state.stability.coerceIn(0f, 1f),
        animationSpec = tween(140),
        label = "calibration-stability",
    )

    CalibrationScrim {
        if (state.previewing) {
            Text(
                text = "Test it",
                style = MaterialTheme.typography.title3,
                color = OrbitColor.Text,
            )
            Text(
                text = "Move your wrist. Both this dot and the PC cursor should glide smoothly.",
                color = OrbitColor.Windows,
                fontSize = 9.sp,
                textAlign = TextAlign.Center,
                lineHeight = 12.sp,
            )
            PreviewScreen(preview, Modifier.size(176.dp, 96.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ActionChip(
                    label = "Slow",
                    selected = sensitivity == Sensitivity.SLOW,
                    modifier = Modifier.weight(1f),
                ) { onSensitivity(Sensitivity.SLOW) }
                ActionChip(
                    label = "Normal",
                    selected = sensitivity == Sensitivity.NORMAL,
                    modifier = Modifier.weight(1f),
                ) { onSensitivity(Sensitivity.NORMAL) }
                ActionChip(
                    label = "Fast",
                    selected = sensitivity == Sensitivity.FAST,
                    modifier = Modifier.weight(1f),
                ) { onSensitivity(Sensitivity.FAST) }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ActionChip(
                    label = "Save",
                    selected = true,
                    modifier = Modifier.weight(1f),
                ) { onCommit() }
                ActionChip(
                    label = "Fix step",
                    modifier = Modifier.weight(1f),
                ) { onFix() }
                ActionChip(
                    label = "Cancel",
                    modifier = Modifier.weight(1f),
                ) { onCancel() }
            }
        } else {
            Text(
                text = "${state.step.short} · ${index + 1}/${steps.size}",
                style = MaterialTheme.typography.title3,
                color = OrbitColor.Text,
            )
            Text(
                text = state.step.prompt,
                color = OrbitColor.Windows,
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
                lineHeight = 13.sp,
            )
            CalibrationTarget(
                step = state.step,
                captured = state.captured,
                modifier = Modifier.size(150.dp, 84.dp),
            )
            StabilityBar(stability)
            Text(
                text = when {
                    state.message != null -> state.message
                    stability >= 0.8f -> "Steady — tap Capture"
                    stability > 0.2f -> "Hold the pose still"
                    else -> "Hold naturally, then tap Capture"
                },
                color = if (state.message != null) OrbitColor.Error else OrbitColor.Muted,
                fontSize = 9.sp,
                textAlign = TextAlign.Center,
                lineHeight = 11.sp,
            )
            OrbitActionChip(
                label = "Capture",
                selected = true,
                accent = OrbitColor.Windows,
                onClick = onCapture,
                modifier = Modifier.fillMaxWidth(0.72f),
            )
            Row(
                modifier = Modifier.fillMaxWidth(0.86f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ActionChip(
                    label = "Back",
                    modifier = Modifier.weight(1f),
                ) { onBack() }
                ActionChip(
                    label = "Cancel",
                    modifier = Modifier.weight(1f),
                ) { onCancel() }
            }
        }
    }
}

@Composable
private fun StepFixChooser(
    onStep: (WristCalibStep) -> Unit,
    onRetryAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    CalibrationScrim {
        Text(
            text = "Fix a step",
            style = MaterialTheme.typography.title3,
            color = OrbitColor.Text,
        )
        Text(
            text = "Only the chosen pose is replaced; the others are kept.",
            color = OrbitColor.Muted,
            fontSize = 9.sp,
            textAlign = TextAlign.Center,
            lineHeight = 11.sp,
        )
        Row(
            modifier = Modifier.fillMaxWidth(0.92f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ActionChip(label = "Centre", modifier = Modifier.weight(1f)) {
                onStep(WristCalibStep.CENTRE)
            }
            ActionChip(label = "Right", modifier = Modifier.weight(1f)) {
                onStep(WristCalibStep.RIGHT)
            }
            ActionChip(label = "Top", modifier = Modifier.weight(1f)) {
                onStep(WristCalibStep.TOP)
            }
        }
        OrbitActionChip(
            label = "Redo all",
            onClick = onRetryAll,
            modifier = Modifier.fillMaxWidth(0.7f),
        )
        OrbitActionChip(
            label = "Cancel",
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(0.6f),
        )
    }
}

@Composable
private fun CalibrationTarget(
    step: WristCalibStep,
    captured: Set<WristCalibStep>,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val radius = CornerRadius(8.dp.toPx())
        drawRoundRect(color = OrbitColor.Surface, cornerRadius = radius)
        drawRoundRect(
            color = OrbitColor.Border,
            cornerRadius = radius,
            style = Stroke(1.dp.toPx()),
        )
        val grid = OrbitColor.Text.copy(alpha = 0.08f)
        val inset = 10.dp.toPx()
        for (i in 1..3) {
            val gx = inset + (size.width - inset * 2f) * i / 4f
            drawLine(grid, Offset(gx, inset), Offset(gx, size.height - inset), 1.dp.toPx())
        }
        for (i in 1..2) {
            val gy = inset + (size.height - inset * 2f) * i / 3f
            drawLine(grid, Offset(inset, gy), Offset(size.width - inset, gy), 1.dp.toPx())
        }
        drawRect(
            color = OrbitColor.Text.copy(alpha = 0.12f),
            topLeft = Offset(inset, inset),
            size = Size(size.width - inset * 2f, size.height - inset * 2f),
            style = Stroke(1.dp.toPx()),
        )

        fun dot(step: WristCalibStep): Offset = when (step) {
            WristCalibStep.CENTRE -> center
            WristCalibStep.RIGHT -> Offset(size.width - inset, center.y)
            WristCalibStep.TOP -> Offset(center.x, inset)
        }

        for (done in captured) {
            drawCircle(OrbitColor.Muted.copy(alpha = 0.65f), 3.dp.toPx(), dot(done))
        }
        val target = dot(step)
        drawCircle(OrbitColor.Windows.copy(alpha = 0.22f), 12.dp.toPx(), target)
        drawCircle(OrbitColor.Windows, 4.dp.toPx(), target)
        if (step == WristCalibStep.CENTRE) {
            drawCircle(
                OrbitColor.Windows.copy(alpha = 0.5f),
                20.dp.toPx(),
                center,
                style = Stroke(1.dp.toPx()),
            )
        }
    }
}

@Composable
private fun StabilityBar(stability: Float) {
    Box(
        modifier = Modifier
            .size(170.dp, 5.dp)
            .clip(CircleShape)
            .background(OrbitColor.SurfaceVariant),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(stability.coerceIn(0f, 1f))
                .background(if (stability >= 0.85f) OrbitColor.Windows else OrbitColor.Muted),
        )
    }
}

@Composable
private fun CalibrationScrim(content: @Composable ColumnScope.() -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OrbitColor.Background.copy(alpha = 0.97f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 18.dp),
            content = content,
        )
    }
}

@Composable
private fun PreviewScreen(
    point: PointerPreview?,
    modifier: Modifier = Modifier.size(200.dp, 112.dp),
) {
    val x = (point?.x ?: 0.5f).coerceIn(0f, 1f)
    val y = (point?.y ?: 0.5f).coerceIn(0f, 1f)
    Canvas(modifier) {
        val radius = CornerRadius(15.dp.toPx())
        drawRoundRect(color = OrbitColor.Surface, cornerRadius = radius)
        drawRoundRect(
            color = OrbitColor.SurfaceVariant,
            cornerRadius = radius,
            style = Stroke(1.dp.toPx()),
        )
        val grid = OrbitColor.Text.copy(alpha = 0.08f)
        for (i in 1..3) {
            val gx = size.width * i / 4f
            drawLine(grid, Offset(gx, 0f), Offset(gx, size.height), 1.dp.toPx())
        }
        for (i in 1..2) {
            val gy = size.height * i / 3f
            drawLine(grid, Offset(0f, gy), Offset(size.width, gy), 1.dp.toPx())
        }
        drawCircle(
            color = OrbitColor.Text.copy(alpha = 0.16f),
            radius = size.minDimension * 0.035f,
            center = center,
            style = Stroke(1.dp.toPx()),
        )

        val inset = 5.dp.toPx()
        val dot = Offset(
            x = inset + (size.width - inset * 2f) * x,
            y = inset + (size.height - inset * 2f) * y,
        )
        drawCircle(OrbitColor.Windows.copy(alpha = 0.24f), 9.dp.toPx(), dot)
        drawCircle(OrbitColor.Windows, 4.dp.toPx(), dot)
        drawCircle(OrbitColor.Background, 1.4.dp.toPx(), dot)
    }
}

@Composable
private fun TypeButton(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = OrbitColor.ButtonShape
    Row(
        modifier = Modifier
            .height(40.dp)
            .fillMaxWidth(0.56f)
            .clip(shape)
            .background(if (enabled) OrbitColor.SurfaceVariant else OrbitColor.Surface)
            .border(
                width = 1.dp,
                color = if (enabled) OrbitColor.Windows.copy(alpha = 0.7f) else OrbitColor.Border,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Type text to PC" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        OrbitIcon(
            glyph = OrbitGlyph.Keyboard,
            tint = if (enabled) OrbitColor.Windows else OrbitColor.Muted,
            size = 15.dp,
        )
        Text(
            text = "TYPE",
            color = if (enabled) OrbitColor.Text else OrbitColor.Muted,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.4.sp,
        )
    }
}

@Composable
private fun TypingOverlay(
    text: String,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onCancel: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val currentOnSend by rememberUpdatedState(onSend)

    LaunchedEffect(Unit) {
        delay(60)
        runCatching { focusRequester.requestFocus() }
        keyboard?.show()
    }
    DisposableEffect(Unit) {
        onDispose { keyboard?.hide() }
    }

    CalibrationScrim {
        Text(
            text = "Type to PC",
            style = MaterialTheme.typography.title3,
            color = OrbitColor.Text,
        )
        Text(
            text = "Type or use Gboard mic, then tap Send.",
            color = OrbitColor.Muted,
            fontSize = 9.sp,
            textAlign = TextAlign.Center,
            lineHeight = 11.sp,
        )
        val fieldShape = RoundedCornerShape(8.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(min = 42.dp, max = 82.dp)
                .clip(fieldShape)
                .background(OrbitColor.Surface)
                .border(1.dp, OrbitColor.Windows.copy(alpha = 0.7f), fieldShape)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (text.isEmpty()) {
                Text(
                    text = "Enter text…",
                    color = OrbitColor.Muted,
                    fontSize = 12.sp,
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
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                ),
                cursorBrush = SolidColor(OrbitColor.Windows),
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
                    onNext = {
                        keyboard?.hide()
                        currentOnSend()
                    },
                ),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(0.92f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ActionChip(
                label = "Cancel",
                modifier = Modifier.weight(1f),
            ) {
                keyboard?.hide()
                onCancel()
            }
            OrbitActionChip(
                label = "Send",
                selected = true,
                accent = OrbitColor.Windows,
                enabled = text.isNotEmpty(),
                onClick = {
                    if (text.isNotEmpty()) {
                        keyboard?.hide()
                        onSend()
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ActionChip(
    label: String,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    OrbitActionChip(
        label = label,
        selected = selected,
        accent = OrbitColor.Windows,
        onClick = onClick,
        modifier = modifier,
    )
}

private const val SECOND_FINGER_MS = 250L
private const val HOLD_GATE_MS = 220L
private const val MIN_TAP_MS = 25L
private const val MIN_TWO_FINGER_MS = 35L
private const val TAP_MAX_MS = 250L
private const val CLICK_RESUME_MS = 90L
private const val SETTLE_MS = 120L
