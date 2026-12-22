package com.pieceofsheit.watchremote.wear

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import com.pieceofsheit.watchremote.shared.DiscoveredTv
import com.pieceofsheit.watchremote.shared.OrbitCue
import com.pieceofsheit.watchremote.shared.OrbitMotion
import com.pieceofsheit.watchremote.shared.OrbitSoundEngine
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun HubScreen(
    pc: BleState,
    phone: DeviceState,
    tv: TvClientState = TvClientState(),
    transport: PhoneTransport? = null,
    pendingCount: Int = 0,
    onWindows: () -> Unit,
    onAndroid: () -> Unit,
    onTv: () -> Unit = {},
    onPairTv: (DiscoveredTv) -> Unit = {},
    onApprovePairTv: () -> Unit = {},
    onCancelPairTv: () -> Unit = {},
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    var pressed by remember { mutableStateOf(HubTarget.None) }
    var dismissedTvIds by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val haptics = LocalHapticFeedback.current
    val hasTv = tv.paired || tv.availableTvs.isNotEmpty()
    val live = pc.link == LinkState.Connected ||
        phone.link == LinkState.Connected ||
        (hasTv && tv.link == LinkState.Connected)
    val connecting = !live && (
        pc.link == LinkState.Connecting ||
            phone.link == LinkState.Connecting ||
            (hasTv && tv.link == LinkState.Connecting)
        )

    LaunchedEffect(tv.availableTvs, tv.paired) {
        if (tv.paired || tv.availableTvs.isEmpty()) dismissedTvIds = arrayListOf()
    }
    val foundTv = if (!tv.paired) {
        tv.availableTvs.firstOrNull { it.id !in dismissedTvIds }
    } else {
        null
    }

    fun activate(target: HubTarget) {
        val action = when (target) {
            HubTarget.Windows -> onWindows
            HubTarget.Android -> onAndroid
            HubTarget.Tv -> if (hasTv) onTv else null
            HubTarget.Settings -> onSettings
            HubTarget.None -> null
        }
        if (action != null) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            OrbitSoundEngine.play(context, OrbitCue.TAP, 0.25f)
            action()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OrbitColor.Background)
            .pointerInput(hasTv) {
                detectTapGestures(
                    onPress = { offset ->
                        val target = HubHitTest.target(
                            offset.x,
                            offset.y,
                            size.width.toFloat(),
                            size.height.toFloat(),
                            hasTv,
                        )
                        pressed = target
                        if (target != HubTarget.None) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        tryAwaitRelease()
                        pressed = HubTarget.None
                    },
                    onTap = { offset ->
                        activate(
                            HubHitTest.target(
                                offset.x,
                                offset.y,
                                size.width.toFloat(),
                                size.height.toFloat(),
                                hasTv,
                            ),
                        )
                    },
                )
            }
            .semantics {
                contentDescription = buildString {
                    append("Orbit. PC ${pc.pcName ?: "not paired"}, ${statusLabel(pc.link)}. ")
                    append("Phone ${phone.name ?: "not paired"}, ${statusLabel(phone.link)}. ")
                    if (hasTv) {
                        append("Android TV ${tv.tvName ?: "not paired"}, ${statusLabel(tv.link)}. ")
                    }
                    append("Settings.")
                }
                customActions = buildList {
                    add(CustomAccessibilityAction("PC") { onWindows(); true })
                    add(CustomAccessibilityAction("Phone") { onAndroid(); true })
                    if (hasTv) add(CustomAccessibilityAction("Android TV") { onTv(); true })
                    add(CustomAccessibilityAction("Settings") { onSettings(); true })
                }
            },
    ) {
        val activeAccent = orbitAccentColor()
        HubCanvas(
            pressed = pressed,
            accent = activeAccent,
            live = live,
            connecting = connecting,
            hasTv = hasTv,
        )

        if (hasTv) {
            // Four wedges: PC top, Android right, TV bottom, Settings left.
            DeviceBlock(
                label = "PC",
                name = pc.pcName ?: "PC",
                link = pc.link,
                accent = activeAccent,
                glyph = DeviceGlyph.Monitor,
                alignEnd = false,
                textAlign = TextAlign.Center,
                dimmed = false,
                pressed = pressed == HubTarget.Windows,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 22.dp)
                    .widthIn(max = 108.dp),
            )

            DeviceBlock(
                label = "Android",
                name = phone.name ?: "Phone",
                link = phone.link,
                accent = activeAccent,
                glyph = DeviceGlyph.Phone,
                alignEnd = true,
                textAlign = TextAlign.End,
                dimmed = false,
                pressed = pressed == HubTarget.Android,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 16.dp)
                    .widthIn(max = 92.dp),
            )

            DeviceBlock(
                label = "TV",
                name = tv.tvName ?: "TV",
                link = if (tv.paired) tv.link else LinkState.NotPaired,
                accent = activeAccent,
                glyph = DeviceGlyph.Tv,
                alignEnd = false,
                textAlign = TextAlign.Center,
                dimmed = !tv.paired,
                pressed = pressed == HubTarget.Tv,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp)
                    .widthIn(max = 108.dp),
            )

            DeviceBlock(
                label = "Settings",
                name = null,
                link = null,
                accent = activeAccent,
                glyph = DeviceGlyph.Settings,
                alignEnd = false,
                textAlign = TextAlign.Start,
                dimmed = false,
                pressed = pressed == HubTarget.Settings,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 16.dp)
                    .widthIn(max = 90.dp),
            )
        } else {
            // No TV yet: PC upper-left, Phone lower-right, small settings button in the centre.
            DeviceBlock(
                label = "PC",
                name = pc.pcName ?: "PC",
                link = pc.link,
                accent = activeAccent,
                glyph = DeviceGlyph.Monitor,
                alignEnd = false,
                textAlign = TextAlign.Start,
                dimmed = false,
                pressed = pressed == HubTarget.Windows,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 30.dp, top = 38.dp)
                    .widthIn(max = 116.dp),
            )

            DeviceBlock(
                label = "Phone",
                name = phone.name ?: "Phone",
                link = phone.link,
                accent = activeAccent,
                glyph = DeviceGlyph.Phone,
                alignEnd = true,
                textAlign = TextAlign.End,
                dimmed = false,
                pressed = pressed == HubTarget.Android,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 30.dp, bottom = 38.dp)
                    .widthIn(max = 116.dp),
            )

            val gearScale by animateFloatAsState(
                targetValue = if (pressed == HubTarget.Settings) 0.86f else 1f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = 460f),
                label = "gear-press",
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(22.dp)
                    .graphicsLayer {
                        scaleX = gearScale
                        scaleY = gearScale
                    },
                contentAlignment = Alignment.Center,
            ) {
                DeviceGlyphCanvas(glyph = DeviceGlyph.Settings, accent = activeAccent)
            }
        }

        // Phone transport badge: Nearby / Internet plus queued command count.
        val badge = buildString {
            if (phone.paired && transport != null) append("PHONE · ${transport.label.uppercase()}")
            if (pendingCount > 0) {
                if (isNotEmpty()) append(" · ")
                append("$pendingCount QUEUED")
            }
        }
        if (badge.isNotEmpty()) {
            Text(
                text = badge,
                color = if (pendingCount > 0) OrbitColor.Warn else OrbitColor.Muted,
                fontSize = 7.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 10.dp, bottom = 8.dp),
            )
        }

        val pairing = tv.pairing
        if (pairing is PairingUi.Confirm) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(OrbitColor.Background.copy(alpha = 0.72f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                contentAlignment = Alignment.Center,
            ) {
                OrbitCard(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .widthIn(max = 190.dp),
                    accent = activeAccent,
                ) {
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
                        color = activeAccent,
                    )
                    Text(
                        text = pairing.name,
                        fontSize = 11.sp,
                        color = OrbitColor.Text,
                    )
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 46.dp)
                        .widthIn(max = 190.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OrbitActionChip(
                        label = "Cancel",
                        danger = true,
                        onClick = onCancelPairTv,
                        modifier = Modifier.weight(1f),
                    )
                    OrbitActionChip(
                        label = "Approve",
                        selected = true,
                        accent = activeAccent,
                        onClick = onApprovePairTv,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        } else if (foundTv != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(OrbitColor.Background.copy(alpha = 0.72f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                contentAlignment = Alignment.Center,
            ) {
                OrbitCard(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .widthIn(max = 190.dp),
                    accent = activeAccent,
                ) {
                    Text(
                        text = "TV found",
                        fontSize = 11.sp,
                        color = OrbitColor.Muted,
                    )
                    Text(
                        text = foundTv.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = OrbitColor.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Pair this TV?",
                        fontSize = 11.sp,
                        color = OrbitColor.Muted,
                    )
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 46.dp)
                        .widthIn(max = 190.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OrbitActionChip(
                        label = "Later",
                        onClick = {
                            dismissedTvIds = ArrayList(dismissedTvIds).apply { add(foundTv.id) }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    OrbitActionChip(
                        label = "Pair",
                        selected = true,
                        accent = activeAccent,
                        onClick = { onPairTv(foundTv) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun HubCanvas(
    pressed: HubTarget,
    accent: Color,
    live: Boolean,
    connecting: Boolean,
    hasTv: Boolean,
) {
    val spatial = LocalOrbitStyle.current == OrbitUiStyle.SPATIAL
    val context = LocalContext.current
    val reduceMotion = remember(context) { OrbitMotion.isReduced(context) }
    val sweepActive = live || connecting
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(sweepActive, live, reduceMotion) {
        if (!sweepActive || reduceMotion) {
            sweep.snapTo(0f)
            return@LaunchedEffect
        }
        val durationMillis = if (live) 16_000 else 2_600
        while (true) {
            sweep.snapTo(0f)
            sweep.animateTo(
                targetValue = 360f,
                animationSpec = tween(durationMillis = durationMillis, easing = LinearEasing),
            )
        }
    }
    val pcGlowAlpha by animateFloatAsState(
        targetValue = if (pressed == HubTarget.Windows) 0.24f else 0.06f,
        animationSpec = tween(140),
        label = "pc-glow",
    )
    val androidGlowAlpha by animateFloatAsState(
        targetValue = if (pressed == HubTarget.Android) 0.24f else 0.06f,
        animationSpec = tween(140),
        label = "android-glow",
    )
    val tvGlowAlpha by animateFloatAsState(
        targetValue = if (pressed == HubTarget.Tv) 0.24f else 0.06f,
        animationSpec = tween(140),
        label = "tv-glow",
    )
    val settingsGlowAlpha by animateFloatAsState(
        targetValue = if (pressed == HubTarget.Settings) 0.24f else 0.06f,
        animationSpec = tween(140),
        label = "settings-glow",
    )
    Canvas(
        Modifier
            .fillMaxSize()
            .drawWithCache {
                val radius = size.minDimension * HubHitTest.OUTER_RADIUS_FRACTION
                val center = Offset(size.width / 2f, size.height / 2f)
                val ringRadius = HubHitTest.centerRadius(size.width, size.height)
                val gapWidth = 4.dp.toPx()
                val rimRadius = radius * 0.945f
                val cometColor = if (live) accent else OrbitColor.Warn
                val cometAlpha = if (live) 0.82f else 0.6f
                val cometStroke = 1.5.dp.toPx()
                val cometStep = 4.2f
                val cometTail = 7
                val statusStroke = when {
                    live -> accent
                    connecting -> OrbitColor.Warn
                    else -> OrbitColor.Border
                }

                onDrawBehind {
                    drawCircle(
                        color = OrbitColor.Surface.copy(alpha = if (spatial) 0.90f else 0.85f),
                        radius = radius,
                        center = center,
                    )
                    drawCircle(
                        color = accent.copy(alpha = if (spatial) 0.42f else 0.34f),
                        radius = radius,
                        center = center,
                        style = Stroke(width = 1.4.dp.toPx()),
                    )

                    fun wedgeGlow(alpha: Float, fx: Float, fy: Float) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(accent.copy(alpha = alpha), Color.Transparent),
                                center = Offset(size.width * fx, size.height * fy),
                                radius = radius * 1.1f,
                            ),
                            radius = radius,
                            center = center,
                        )
                    }

                    if (hasTv) {
                        wedgeGlow(pcGlowAlpha, 0.50f, 0.22f)
                        wedgeGlow(androidGlowAlpha, 0.78f, 0.50f)
                        wedgeGlow(tvGlowAlpha, 0.50f, 0.78f)
                        wedgeGlow(settingsGlowAlpha, 0.22f, 0.50f)

                        // Sharp X: PC top, Android right, TV bottom, Settings left.
                        listOf(45.0, 135.0, 225.0, 315.0).forEach { deg ->
                            val rad = deg * PI / 180.0
                            val dir = Offset(cos(rad).toFloat(), sin(rad).toFloat())
                            val end = center + dir * radius
                            drawLine(
                                color = OrbitColor.Background,
                                start = center,
                                end = end,
                                strokeWidth = gapWidth,
                                cap = StrokeCap.Butt,
                            )
                            drawLine(
                                color = if (spatial) Color.White.copy(alpha = 0.14f) else OrbitColor.Border,
                                start = center,
                                end = end,
                                strokeWidth = 1.dp.toPx(),
                                cap = StrokeCap.Butt,
                            )
                        }
                    } else {
                        wedgeGlow(pcGlowAlpha, 0.28f, 0.28f)
                        wedgeGlow(androidGlowAlpha, 0.72f, 0.72f)
                        wedgeGlow(settingsGlowAlpha, 0.50f, 0.50f)

                        // One sharp diagonal slash from bottom-left to top-right.
                        listOf(-45.0, 135.0).forEach { deg ->
                            val rad = deg * PI / 180.0
                            val dir = Offset(cos(rad).toFloat(), sin(rad).toFloat())
                            val end = center + dir * radius
                            drawLine(
                                color = OrbitColor.Background,
                                start = center,
                                end = end,
                                strokeWidth = gapWidth,
                                cap = StrokeCap.Butt,
                            )
                            drawLine(
                                color = if (spatial) Color.White.copy(alpha = 0.14f) else OrbitColor.Border,
                                start = center,
                                end = end,
                                strokeWidth = 1.dp.toPx(),
                                cap = StrokeCap.Butt,
                            )
                        }

                        // Small centre settings button.
                        drawCircle(color = OrbitColor.SurfaceVariant, radius = ringRadius, center = center)
                        drawCircle(
                            color = statusStroke,
                            radius = ringRadius,
                            center = center,
                            style = Stroke(width = 1.6.dp.toPx()),
                        )
                        if (live || connecting) {
                            drawCircle(
                                color = statusStroke.copy(alpha = 0.35f),
                                radius = ringRadius * 0.62f,
                                center = center,
                                style = Stroke(width = 1.2.dp.toPx()),
                            )
                        }
                    }

                    // Live "orbit" comet hugging the rim whenever a link is up.
                    if (sweepActive) {
                        val head = if (reduceMotion) 0f else sweep.value
                        for (i in cometTail downTo 0) {
                            val fade = 1f - i / (cometTail + 1f)
                            rotate(degrees = head - i * cometStep, pivot = center) {
                                drawArc(
                                    color = cometColor.copy(alpha = cometAlpha * fade * fade),
                                    startAngle = -cometStep / 2f,
                                    sweepAngle = cometStep * 1.12f,
                                    useCenter = false,
                                    topLeft = Offset(center.x - rimRadius, center.y - rimRadius),
                                    size = Size(rimRadius * 2f, rimRadius * 2f),
                                    style = Stroke(width = cometStroke, cap = StrokeCap.Round),
                                )
                            }
                        }
                    }
                }
            },
    ) {}
}

private enum class DeviceGlyph { Monitor, Phone, Tv, Settings }

@Composable
private fun DeviceBlock(
    label: String,
    name: String?,
    link: LinkState?,
    accent: Color,
    glyph: DeviceGlyph,
    alignEnd: Boolean,
    textAlign: TextAlign,
    dimmed: Boolean,
    pressed: Boolean,
    modifier: Modifier,
) {
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 460f),
        label = "device-press",
    )
    val horizontal = when (textAlign) {
        TextAlign.Center -> Alignment.CenterHorizontally
        TextAlign.End -> Alignment.End
        else -> Alignment.Start
    }
    Column(
        modifier = modifier
            .alpha(if (dimmed) 0.45f else 1f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        horizontalAlignment = horizontal,
    ) {
        DeviceGlyphCanvas(glyph = glyph, accent = accent)
        Spacer(Modifier.size(3.dp))
        Text(
            text = label.uppercase(),
            color = accent,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 1.1.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
            modifier = Modifier.fillMaxWidth(),
        )
        if (name != null) {
            Text(
                text = name,
                color = OrbitColor.Text,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (link != null) {
            Row(
                modifier = if (textAlign == TextAlign.Center) Modifier.fillMaxWidth() else Modifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (textAlign == TextAlign.Center) {
                    Arrangement.Center
                } else {
                    Arrangement.Start
                },
            ) {
                if (alignEnd) {
                    Text(
                        text = statusLabel(link),
                        color = OrbitColor.Muted,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.size(4.dp))
                    StatusDot(link = link, diameter = 6.dp)
                } else {
                    StatusDot(link = link, diameter = 6.dp)
                    Spacer(Modifier.size(4.dp))
                    Text(
                        text = statusLabel(link),
                        color = OrbitColor.Muted,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun DeviceGlyphCanvas(glyph: DeviceGlyph, accent: Color) {
    val width = when (glyph) {
        DeviceGlyph.Monitor -> 22.dp
        DeviceGlyph.Phone -> 14.dp
        DeviceGlyph.Tv -> 24.dp
        DeviceGlyph.Settings -> 16.dp
    }
    val height = when (glyph) {
        DeviceGlyph.Monitor -> 18.dp
        DeviceGlyph.Phone -> 20.dp
        DeviceGlyph.Tv -> 16.dp
        DeviceGlyph.Settings -> 16.dp
    }
    Canvas(Modifier.size(width, height)) {
        val stroke = 1.4.dp.toPx()
        when (glyph) {
            DeviceGlyph.Monitor -> {
                val screenHeight = size.height * 0.68f
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(0f, 0f),
                    size = Size(size.width, screenHeight),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                    style = Stroke(width = stroke),
                )
                drawLine(
                    color = accent,
                    start = Offset(size.width / 2f, screenHeight),
                    end = Offset(size.width / 2f, size.height * 0.86f),
                    strokeWidth = stroke,
                )
                drawLine(
                    color = accent,
                    start = Offset(size.width * 0.28f, size.height * 0.94f),
                    end = Offset(size.width * 0.72f, size.height * 0.94f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Square,
                )
            }
            DeviceGlyph.Phone -> {
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(0f, 0f),
                    size = Size(size.width, size.height),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                    style = Stroke(width = stroke),
                )
                drawLine(
                    color = accent,
                    start = Offset(size.width * 0.36f, size.height * 0.14f),
                    end = Offset(size.width * 0.64f, size.height * 0.14f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Square,
                )
                drawCircle(
                    color = accent,
                    radius = 1.dp.toPx(),
                    center = Offset(size.width / 2f, size.height * 0.88f),
                )
            }
            DeviceGlyph.Tv -> {
                val screenH = size.height * 0.78f
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(0f, 0f),
                    size = Size(size.width, screenH),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                    style = Stroke(width = stroke),
                )
                drawLine(
                    color = accent,
                    start = Offset(size.width * 0.22f, size.height * 0.95f),
                    end = Offset(size.width * 0.78f, size.height * 0.95f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
            DeviceGlyph.Settings -> {
                val c = Offset(size.width / 2f, size.height / 2f)
                val inner = size.minDimension * 0.24f
                val outer = size.minDimension * 0.40f
                drawCircle(color = accent, radius = inner, center = c, style = Stroke(width = stroke))
                for (i in 0 until 8) {
                    val rad = i * PI / 4.0
                    val dir = Offset(cos(rad).toFloat(), sin(rad).toFloat())
                    drawLine(
                        color = accent,
                        start = c + dir * (inner + 0.8.dp.toPx()),
                        end = c + dir * outer,
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                }
                drawCircle(color = accent, radius = 1.1.dp.toPx(), center = c)
            }
        }
    }
}

private fun statusLabel(link: LinkState): String = link.statusLabel()
