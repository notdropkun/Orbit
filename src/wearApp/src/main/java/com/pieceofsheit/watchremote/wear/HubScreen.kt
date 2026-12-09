package com.pieceofsheit.watchremote.wear

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun HubScreen(
    pc: BleState,
    phone: DeviceState,
    tv: TvClientState = TvClientState(),
    onWindows: () -> Unit,
    onAndroid: () -> Unit,
    onTv: () -> Unit = {},
    onSettings: () -> Unit,
    onPairDiscoveredTv: (DiscoveredTv) -> Unit = {},
    onApproveDiscoveredTv: () -> Unit = {},
    onCancelDiscoveredTv: () -> Unit = {},
    onDismissDiscoveredTv: (String) -> Unit = {},
) {
    val context = LocalContext.current
    var pressed by remember { mutableStateOf(HubTarget.None) }
    val haptics = LocalHapticFeedback.current
    val hasTv = tv.paired

    // Passively listen for Android TVs broadcasting "Pair New Device" only while
    // on Home and no TV is paired yet, avoiding continuous Wi-Fi multicast locks.
    DisposableEffect(hasTv) {
        if (!hasTv) WifiTvClient.startDiscovery(context)
        onDispose { WifiTvClient.stopDiscovery() }
    }

    fun activate(target: HubTarget) {
        val action = when (target) {
            HubTarget.Windows -> onWindows
            HubTarget.Android -> onAndroid
            HubTarget.Tv -> onTv
            HubTarget.Settings -> onSettings
            HubTarget.None -> null
        }
        if (action != null) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            action()
        }
    }

    val pendingTvConfirm = tv.pairing as? PairingUi.Confirm
    val discoveredCandidate = if (!hasTv && pendingTvConfirm == null) {
        tv.availableTvs.firstOrNull { it.pairingActive }
    } else {
        null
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
                            hasTv = hasTv,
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
                                hasTv = hasTv,
                            ),
                        )
                    },
                )
            }
            .semantics {
                contentDescription =
                    "Orbit. Windows ${pc.pcName ?: "not paired"}, ${statusLabel(pc.link)}. " +
                    "Android ${phone.name ?: "not paired"}, ${statusLabel(phone.link)}." +
                    if (hasTv) " TV ${tv.tvName ?: "paired"}, ${statusLabel(tv.link)}." else ""
                customActions = buildList {
                    add(CustomAccessibilityAction("Windows") { onWindows(); true })
                    add(CustomAccessibilityAction("Android") { onAndroid(); true })
                    if (hasTv) add(CustomAccessibilityAction("Android TV") { onTv(); true })
                    add(CustomAccessibilityAction("Settings") { onSettings(); true })
                }
            },
    ) {
        val activeAccent = orbitAccentColor()
        HubCanvas(pressed = pressed, hasTv = hasTv, accent = activeAccent)

        if (!hasTv) {
            OrbitRing(modifier = Modifier.align(Alignment.Center))

            DeviceBlock(
                label = "Windows",
                name = pc.pcName ?: "Not paired",
                link = pc.link,
                paired = pc.paired,
                accent = activeAccent,
                glyph = DeviceGlyph.Monitor,
                alignEnd = false,
                pressed = pressed == HubTarget.Windows,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 32.dp, top = 30.dp)
                    .widthIn(max = 150.dp),
            )

            DeviceBlock(
                label = "Android",
                name = phone.name ?: "Not paired",
                link = phone.link,
                paired = phone.paired,
                accent = activeAccent,
                glyph = DeviceGlyph.Phone,
                alignEnd = true,
                pressed = pressed == HubTarget.Android,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 32.dp, bottom = 44.dp)
                    .widthIn(max = 150.dp),
            )
        } else {
            // 3-slice pie layout: Left = Computer, Right = Android, Lower = Android TV.
            DeviceBlock(
                label = "PC",
                name = pc.pcName ?: "Windows",
                link = pc.link,
                paired = pc.paired,
                accent = activeAccent,
                glyph = DeviceGlyph.Monitor,
                alignEnd = false,
                compact = true,
                pressed = pressed == HubTarget.Windows,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 24.dp, top = 46.dp)
                    .widthIn(max = 94.dp),
            )

            DeviceBlock(
                label = "Phone",
                name = phone.name ?: "Android",
                link = phone.link,
                paired = phone.paired,
                accent = activeAccent,
                glyph = DeviceGlyph.Phone,
                alignEnd = true,
                compact = true,
                pressed = pressed == HubTarget.Android,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 24.dp, top = 46.dp)
                    .widthIn(max = 94.dp),
            )

            DeviceBlock(
                label = "TV",
                name = tv.tvName ?: "Android TV",
                link = tv.link,
                paired = tv.paired,
                accent = activeAccent,
                glyph = DeviceGlyph.Tv,
                alignEnd = false,
                centerHorizontal = true,
                compact = true,
                pressed = pressed == HubTarget.Tv,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp)
                    .widthIn(max = 122.dp),
            )

            // Center settings ring inside the pie hub.
            val ringScale by animateFloatAsState(
                targetValue = if (pressed == HubTarget.Settings) 0.90f else 1f,
                animationSpec = spring(dampingRatio = 0.65f, stiffness = 450f),
                label = "center-gear-scale",
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .graphicsLayer { scaleX = ringScale; scaleY = ringScale },
                contentAlignment = Alignment.Center,
            ) {
                OrbitIcon(
                    glyph = OrbitGlyph.Settings,
                    tint = if (pressed == HubTarget.Settings) OrbitColor.Text else OrbitColor.Muted,
                    size = 16.dp,
                )
            }
        }

        // Proactive Home discovery banner when TV clicks "Pair New Device" over Wi-Fi.
        AnimatedVisibility(
            visible = discoveredCandidate != null,
            enter = fadeIn(tween(180)) + slideInVertically(
                initialOffsetY = { -it / 2 },
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
            ),
            exit = fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 18.dp, start = 22.dp, end = 22.dp),
        ) {
            if (discoveredCandidate != null) {
                OrbitCard(modifier = Modifier.fillMaxWidth(), accent = activeAccent) {
                    Text(
                        text = "TV available to pair",
                        color = activeAccent,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = discoveredCandidate.name,
                        color = OrbitColor.Text,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        OrbitActionChip(
                            label = "Skip",
                            onClick = { onDismissDiscoveredTv(discoveredCandidate.id) },
                            modifier = Modifier.weight(1f),
                        )
                        OrbitActionChip(
                            label = "Pair",
                            selected = true,
                            accent = activeAccent,
                            onClick = { onPairDiscoveredTv(discoveredCandidate) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Watch-side Approve dialog directly on Hub if paired from the Home popup.
        AnimatedVisibility(
            visible = pendingTvConfirm != null,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(120)),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 24.dp),
        ) {
            if (pendingTvConfirm != null) {
                OrbitCard(modifier = Modifier.fillMaxWidth(), accent = activeAccent) {
                    Text(
                        text = "Pair ${pendingTvConfirm.name}",
                        color = OrbitColor.Text,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = pendingTvConfirm.code,
                        color = activeAccent,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        OrbitActionChip(
                            label = "Cancel",
                            danger = true,
                            onClick = onCancelDiscoveredTv,
                            modifier = Modifier.weight(1f),
                        )
                        OrbitActionChip(
                            label = "Approve",
                            selected = true,
                            accent = activeAccent,
                            onClick = onApproveDiscoveredTv,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HubCanvas(pressed: HubTarget, hasTv: Boolean, accent: Color) {
    val spatial = LocalOrbitStyle.current == OrbitUiStyle.SPATIAL
    val winGlowAlpha by animateFloatAsState(
        targetValue = if (pressed == HubTarget.Windows) 0.24f else 0.06f,
        animationSpec = tween(140),
        label = "win-glow",
    )
    val andGlowAlpha by animateFloatAsState(
        targetValue = if (pressed == HubTarget.Android) 0.24f else 0.06f,
        animationSpec = tween(140),
        label = "and-glow",
    )
    val tvGlowAlpha by animateFloatAsState(
        targetValue = if (pressed == HubTarget.Tv) 0.24f else 0.06f,
        animationSpec = tween(140),
        label = "tv-glow",
    )
    Canvas(
        Modifier
            .fillMaxSize()
            .drawWithCache {
                val radius = size.minDimension * 0.49f
                val center = Offset(size.width / 2f, size.height / 2f)
                val ringRadius = if (hasTv) 18.dp.toPx() else 11.dp.toPx()
                val ringColor = OrbitColor.Background
                val slashWidth = 3.dp.toPx()

                // 2-slice coordinates
                val slash = Offset(
                    x = cos(35.0 * PI / 180.0).toFloat(),
                    y = -sin(35.0 * PI / 180.0).toFloat(),
                )
                val slashStart = center - slash * radius
                val slashEnd = center + slash * radius

                // 3-slice pie spokes (-90 deg up, 32 deg lower-right, 148 deg lower-left)
                fun ray(deg: Double): Offset = Offset(
                    cos(deg * PI / 180.0).toFloat(),
                    sin(deg * PI / 180.0).toFloat(),
                ) * radius
                val upEnd = center + ray(-90.0)
                val rightEnd = center + ray(32.0)
                val leftEnd = center + ray(148.0)

                val gearCenter = Offset(size.width / 2f, size.height * 0.93f)
                val gearInner = 4.5.dp.toPx()
                val gearOuter = 7.dp.toPx()
                val gearStroke = 1.4.dp.toPx()
                val tickGap = gearInner + 0.8.dp.toPx()
                val tickWidth = 1.6.dp.toPx()
                val ticks = (0 until 8).map { i ->
                    val direction = Offset(
                        cos(i * PI / 4.0).toFloat(),
                        sin(i * PI / 4.0).toFloat(),
                    )
                    (gearCenter + direction * tickGap) to (gearCenter + direction * gearOuter)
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
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accent.copy(alpha = winGlowAlpha),
                                Color.Transparent,
                            ),
                            center = if (hasTv) {
                                Offset(size.width * 0.24f, size.height * 0.36f)
                            } else {
                                Offset(size.width * 0.30f, size.height * 0.28f)
                            },
                            radius = radius * 1.1f,
                        ),
                        radius = radius,
                        center = center,
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accent.copy(alpha = andGlowAlpha),
                                Color.Transparent,
                            ),
                            center = if (hasTv) {
                                Offset(size.width * 0.76f, size.height * 0.36f)
                            } else {
                                Offset(size.width * 0.72f, size.height * 0.72f)
                            },
                            radius = radius * 1.1f,
                        ),
                        radius = radius,
                        center = center,
                    )

                    if (!hasTv) {
                        drawLine(
                            color = ringColor,
                            start = slashStart,
                            end = slashEnd,
                            strokeWidth = slashWidth,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = OrbitColor.Border,
                            start = slashStart,
                            end = slashEnd,
                            strokeWidth = 1.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        drawCircle(color = ringColor, radius = ringRadius, center = center)

                        val gearColor = if (pressed == HubTarget.Settings) {
                            OrbitColor.Text
                        } else {
                            OrbitColor.Muted.copy(alpha = 0.85f)
                        }
                        drawCircle(
                            color = gearColor,
                            radius = gearInner,
                            center = gearCenter,
                            style = Stroke(width = gearStroke),
                        )
                        ticks.forEach { (start, end) ->
                            drawLine(
                                color = gearColor,
                                start = start,
                                end = end,
                                strokeWidth = tickWidth,
                                cap = StrokeCap.Round,
                            )
                        }
                        drawCircle(color = gearColor, radius = 1.2.dp.toPx(), center = gearCenter)
                    } else {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    accent.copy(alpha = tvGlowAlpha),
                                    Color.Transparent,
                                ),
                                center = Offset(size.width * 0.50f, size.height * 0.78f),
                                radius = radius * 0.95f,
                            ),
                            radius = radius,
                            center = center,
                        )
                        listOf(upEnd, rightEnd, leftEnd).forEach { end ->
                            drawLine(
                                color = ringColor,
                                start = center,
                                end = end,
                                strokeWidth = slashWidth,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = if (spatial) Color.White.copy(alpha = 0.16f) else OrbitColor.Border,
                                start = center,
                                end = end,
                                strokeWidth = 1.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                        drawCircle(color = OrbitColor.SurfaceVariant, radius = ringRadius, center = center)
                        drawCircle(
                            color = if (pressed == HubTarget.Settings) OrbitColor.Text else Color.White.copy(alpha = 0.22f),
                            radius = ringRadius,
                            center = center,
                            style = Stroke(width = 1.2.dp.toPx()),
                        )
                    }
                }
            },
    ) {}
}

private enum class DeviceGlyph { Monitor, Phone, Tv }

@Composable
private fun DeviceBlock(
    label: String,
    name: String,
    link: LinkState,
    paired: Boolean,
    accent: Color,
    glyph: DeviceGlyph,
    alignEnd: Boolean,
    centerHorizontal: Boolean = false,
    compact: Boolean = false,
    pressed: Boolean,
    modifier: Modifier,
) {
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 460f),
        label = "device-press",
    )
    val align = when {
        centerHorizontal -> Alignment.CenterHorizontally
        alignEnd -> Alignment.End
        else -> Alignment.Start
    }
    Column(
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
        horizontalAlignment = align,
    ) {
        DeviceGlyphCanvas(glyph = glyph, accent = accent)
        Spacer(Modifier.height(if (compact) 2.dp else 4.dp))
        Text(
            text = label.uppercase(),
            color = accent,
            fontSize = if (compact) 10.sp else 11.sp,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 1.2.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = name,
            color = OrbitColor.Text,
            fontSize = if (compact) 12.sp else 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = when {
                centerHorizontal -> TextAlign.Center
                alignEnd -> TextAlign.End
                else -> TextAlign.Start
            },
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (alignEnd) {
                Text(
                    text = statusLabel(link),
                    color = OrbitColor.Muted,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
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
                )
            }
        }
        if (!compact) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = "[${actionLabel(paired = paired, link = link)}]",
                color = accent,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(OrbitColor.BadgeShape)
                    .background(accent.copy(alpha = 0.12f))
                    .border(1.dp, accent.copy(alpha = 0.35f), OrbitColor.BadgeShape)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
private fun DeviceGlyphCanvas(glyph: DeviceGlyph, accent: Color) {
    val width = when (glyph) {
        DeviceGlyph.Monitor -> 22.dp
        DeviceGlyph.Phone -> 14.dp
        DeviceGlyph.Tv -> 24.dp
    }
    val height = when (glyph) {
        DeviceGlyph.Monitor -> 18.dp
        DeviceGlyph.Phone -> 20.dp
        DeviceGlyph.Tv -> 16.dp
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
        }
    }
}

private fun statusLabel(link: LinkState): String = when (link) {
    LinkState.Connected -> "Connected"
    LinkState.Connecting -> "Connecting"
    LinkState.Disconnected -> "Disconnected"
    LinkState.NotPaired -> "Not paired"
}

private fun actionLabel(paired: Boolean, link: LinkState): String = when {
    !paired -> "PAIR"
    link == LinkState.Connected -> "OPEN"
    link == LinkState.Connecting -> "SYNC"
    else -> "LINK"
}
