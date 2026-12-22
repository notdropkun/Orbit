package com.pieceofsheit.watchremote.tv

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.pieceofsheit.watchremote.shared.OrbitAccent
import com.pieceofsheit.watchremote.shared.OrbitCue
import com.pieceofsheit.watchremote.shared.OrbitMotion
import com.pieceofsheit.watchremote.shared.OrbitPaletteTokens
import com.pieceofsheit.watchremote.shared.OrbitSoundEngine
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

private object TvStudio {
    val BgBlack = Color(OrbitPaletteTokens.BG_PRIMARY)
    val BgElevated = Color(OrbitPaletteTokens.BG_ELEVATED)
    val Panel = Color(OrbitPaletteTokens.SURFACE)
    val Keycap = Color(OrbitPaletteTokens.SURFACE_MUTED)
    val Divider = Color(OrbitPaletteTokens.HAIRLINE)

    val Ink = Color(OrbitPaletteTokens.TEXT_PRIMARY)
    val InkSecondary = Color(OrbitPaletteTokens.TEXT_SECONDARY)
    val InkMuted = Color(OrbitPaletteTokens.TEXT_MUTED)

    val Green = Color(OrbitPaletteTokens.SUCCESS)
    val Amber = Color(OrbitPaletteTokens.WARNING)
    val Coral = Color(OrbitPaletteTokens.DANGER)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvHomeScreen(
    state: TvServerState,
    accent: OrbitAccent,
    accessibilityReady: Boolean,
    soundEnabled: Boolean,
    onPairClick: () -> Unit,
    onStopPairClick: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onForgetWatch: () -> Unit,
    onToggleSound: () -> Unit,
    onCycleAccent: () -> Unit,
    onRenameTv: () -> Unit,
) {
    val context = LocalContext.current
    val reduceMotion = remember(context) { OrbitMotion.isReduced(context) }
    val primaryFocus = remember { FocusRequester() }
    var focusAudioArmed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { primaryFocus.requestFocus() }
        delay(250)
        focusAudioArmed = true
    }

    fun onFocusTick(focused: Boolean) {
        if (focused && focusAudioArmed) {
            OrbitSoundEngine.play(context, OrbitCue.FOCUS, 0.30f)
        }
    }

    val accentPrimary by animateColorAsState(
        targetValue = Color(accent.primaryArgb),
        animationSpec = tween(220),
        label = "tv-accent-primary",
    )
    val accentSoft by animateColorAsState(
        targetValue = Color(accent.softSurfaceArgb),
        animationSpec = tween(220),
        label = "tv-accent-soft",
    )
    val inkOnAccent by animateColorAsState(
        targetValue = Color(accent.inkOnPrimaryArgb),
        animationSpec = tween(220),
        label = "tv-ink-on-accent",
    )

    val linkDotColor by animateColorAsState(
        targetValue = when {
            state.pairingMode -> TvStudio.Amber
            state.connected -> TvStudio.Green
            state.paired -> accentPrimary
            else -> TvStudio.InkMuted
        },
        animationSpec = tween(220),
        label = "link-dot-color",
    )

    val statusDotAlpha = if (state.pairingMode && !reduceMotion) {
        val pulse = rememberInfiniteTransition(label = "pair-dot")
        val a by pulse.animateFloat(
            initialValue = 0.40f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(750, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "pair-alpha",
        )
        a
    } else {
        1f
    }

    val heroModeKey = when {
        state.pairingCode != null -> "code"
        state.pairingMode -> "searching"
        state.connected -> "connected"
        state.paired -> "ready"
        else -> "idle"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(accentPrimary.copy(alpha = 0.14f), TvStudio.BgBlack),
                    center = Offset(180f, 120f),
                    radius = 900f,
                ),
            )
            .padding(horizontal = 56.dp, vertical = 40.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(52.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left anchor column.
            Column(
                modifier = Modifier
                    .weight(0.42f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AnimatedOrbitMark(
                        pairingActive = state.pairingMode && !reduceMotion,
                        connected = state.connected,
                        accentPrimary = accentPrimary,
                    )
                    Text(
                        text = "Orbit",
                        color = TvStudio.Ink,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.4).sp,
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(accentSoft)
                            .border(1.dp, accentPrimary.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = "TV",
                            color = accentPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    AnimatedContent(
                        targetState = heroModeKey,
                        transitionSpec = {
                            if (reduceMotion) {
                                fadeIn(tween(80)) togetherWith fadeOut(tween(80))
                            } else {
                                (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                                    slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it / 5 })
                                    .togetherWith(
                                        fadeOut(tween(140)) +
                                            slideOutVertically(tween(140)) { -it / 6 },
                                    )
                            }
                        },
                        label = "hero-copy",
                    ) { mode ->
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = when (mode) {
                                    "code" -> "Confirm code on watch"
                                    "searching" -> "Waiting for watch"
                                    "connected" -> state.watchName ?: "Watch connected"
                                    "ready" -> "Ready for ${state.watchName ?: "watch"}"
                                    else -> "Control your TV from your watch"
                                },
                                color = TvStudio.Ink,
                                fontSize = 32.sp,
                                lineHeight = 38.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.6).sp,
                            )

                            Text(
                                text = when (mode) {
                                    "code" ->
                                        "Check that this code matches the prompt on your Galaxy Watch."
                                    "searching" ->
                                        "Stay on your watch Home screen and tap Pair when ${Build.MODEL} appears."
                                    "connected" ->
                                        "Remote D-pad, Air Mouse, bezel scrolling, and watch keyboard are active."
                                    "ready" ->
                                        "Open TV mode on your watch on this Wi-Fi network to connect."
                                    else ->
                                        "Keep your Galaxy Watch and TV on the same Wi-Fi network."
                                },
                                color = TvStudio.InkSecondary,
                                fontSize = 15.sp,
                                lineHeight = 22.sp,
                                modifier = Modifier.widthIn(max = 380.dp),
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = state.pairingCode != null,
                        enter = fadeIn(tween(180)) + scaleIn(
                            initialScale = 0.94f,
                            animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
                        ),
                        exit = fadeOut(tween(130)),
                    ) {
                        val digits = state.pairingCode.orEmpty()
                        Row(
                            modifier = Modifier.padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            digits.forEach { ch ->
                                Box(
                                    modifier = Modifier
                                        .size(width = 44.dp, height = 56.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(accentSoft)
                                        .border(1.dp, accentPrimary.copy(alpha = 0.6f), RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = ch.toString(),
                                        color = accentPrimary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 26.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TvPillButton(
                            label = if (state.pairingMode) "Cancel pairing" else "Pair new device",
                            primary = true,
                            accentPrimary = accentPrimary,
                            accentSoft = accentSoft,
                            inkOnAccent = inkOnAccent,
                            modifier = Modifier.focusRequester(primaryFocus),
                            onFocusMove = ::onFocusTick,
                            onClick = {
                                if (state.pairingMode) onStopPairClick() else onPairClick()
                            },
                        )
                        if (state.paired && !state.pairingMode) {
                            TvPillButton(
                                label = "Forget",
                                primary = false,
                                accentPrimary = accentPrimary,
                                accentSoft = accentSoft,
                                inkOnAccent = inkOnAccent,
                                onFocusMove = ::onFocusTick,
                                onClick = onForgetWatch,
                            )
                        }
                    }
                }

                Text(
                    text = state.localIp?.let { "Wi-Fi  $it · Auto-start active" } ?: "Wi-Fi disconnected",
                    color = TvStudio.InkMuted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                )
            }

            // Right grouped black/obsidian panel framed by a subtle accent hairline.
            Column(
                modifier = Modifier
                    .weight(0.58f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(TvStudio.BgElevated)
                    .border(1.dp, accentPrimary.copy(alpha = 0.28f), RoundedCornerShape(18.dp)),
            ) {
                StaticStatusRow(
                    title = "Watch connection",
                    subtitle = when {
                        state.connected -> "Connected over Wi-Fi"
                        state.pairingMode -> "Discoverable on local Wi-Fi"
                        state.paired -> "Paired · waiting on ${state.watchName ?: "watch"}"
                        else -> "Not paired"
                    },
                    value = when {
                        state.connected -> "Connected"
                        state.pairingMode -> "Pairing"
                        state.paired -> "Standby"
                        else -> "Idle"
                    },
                    dotColor = linkDotColor.copy(alpha = statusDotAlpha),
                    accentPrimary = accentPrimary,
                    accentSoft = accentSoft,
                )

                RowDivider()

                SelectableSettingRow(
                    title = "Cursor, clicks & bezel scroll",
                    subtitle = if (accessibilityReady) {
                        "Accessibility service active across TV apps and browsers"
                    } else {
                        "Turn on Accessibility so clicks, D-pad, and bezel work"
                    },
                    value = if (accessibilityReady) "Enabled" else "Turn on",
                    dotColor = if (accessibilityReady) TvStudio.Green else TvStudio.Coral,
                    accentPrimary = accentPrimary,
                    accentSoft = accentSoft,
                    onFocusMove = ::onFocusTick,
                    onClick = onOpenAccessibility,
                )

                RowDivider()

                AccentPickerRow(
                    activeAccent = accent,
                    accentPrimary = accentPrimary,
                    accentSoft = accentSoft,
                    onFocusMove = ::onFocusTick,
                    onClick = onCycleAccent,
                )

                RowDivider()

                SelectableSettingRow(
                    title = "TV name",
                    subtitle = "Shown on your watch and phone when this TV is found",
                    value = state.tvName,
                    dotColor = null,
                    accentPrimary = accentPrimary,
                    accentSoft = accentSoft,
                    onFocusMove = ::onFocusTick,
                    onClick = onRenameTv,
                )

                RowDivider()

                SelectableSettingRow(
                    title = "Sound feedback",
                    subtitle = "Chimes when devices appear, connect, or disconnect",
                    value = if (soundEnabled) "On" else "Muted",
                    dotColor = if (soundEnabled) accentPrimary else null,
                    accentPrimary = accentPrimary,
                    accentSoft = accentSoft,
                    onFocusMove = ::onFocusTick,
                    onClick = onToggleSound,
                )

                RowDivider()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Watch controls",
                        color = accentPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        ControlHint("Point", "Air Mouse")
                        ControlHint("Bezel", "Scroll wheel")
                        ControlHint("D-pad", "Remote")
                        ControlHint("Pinned", "App shortcuts")
                        ControlHint("Type", "Keyboard")
                    }
                }
            }
        }
    }
}

@Composable
private fun RowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .height(1.dp)
            .background(TvStudio.Divider),
    )
}

@Composable
private fun StaticStatusRow(
    title: String,
    subtitle: String,
    value: String,
    dotColor: Color,
    accentPrimary: Color,
    accentSoft: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f).padding(end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = title,
                color = TvStudio.Ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                color = TvStudio.InkSecondary,
                fontSize = 13.sp,
            )
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(accentSoft)
                .border(1.dp, accentPrimary.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                .padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = value,
                color = TvStudio.Ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun SelectableSettingRow(
    title: String,
    subtitle: String,
    value: String,
    dotColor: Color?,
    accentPrimary: Color,
    accentSoft: Color,
    onFocusMove: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.985f
            focused -> 1.015f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 460f),
        label = "row-scale",
    )
    val bg by animateColorAsState(
        targetValue = if (focused) accentSoft else Color.Transparent,
        animationSpec = tween(140),
        label = "row-bg",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .background(bg)
            .then(
                if (focused) {
                    Modifier.border(1.5.dp, accentPrimary, RoundedCornerShape(4.dp))
                } else {
                    Modifier
                },
            )
            .onFocusChanged {
                if (focused != it.isFocused) {
                    focused = it.isFocused
                    onFocusMove(it.isFocused)
                }
            }
            .focusable(interactionSource = interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 24.dp, vertical = 17.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f).padding(end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = title,
                color = TvStudio.Ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                color = if (focused) TvStudio.Ink.copy(alpha = 0.8f) else TvStudio.InkSecondary,
                fontSize = 13.sp,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
            Text(
                text = value,
                color = if (focused) accentPrimary else TvStudio.Ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun AccentPickerRow(
    activeAccent: OrbitAccent,
    accentPrimary: Color,
    accentSoft: Color,
    onFocusMove: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.985f
            focused -> 1.015f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 460f),
        label = "accent-row-scale",
    )
    val bg by animateColorAsState(
        targetValue = if (focused) accentSoft else Color.Transparent,
        animationSpec = tween(140),
        label = "accent-row-bg",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .background(bg)
            .then(
                if (focused) {
                    Modifier.border(1.5.dp, accentPrimary, RoundedCornerShape(4.dp))
                } else {
                    Modifier
                },
            )
            .onFocusChanged {
                if (focused != it.isFocused) {
                    focused = it.isFocused
                    onFocusMove(it.isFocused)
                }
            }
            .focusable(interactionSource = interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 24.dp, vertical = 17.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f).padding(end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = "Theme accent",
                color = TvStudio.Ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = "True Black UI · tap to cycle Blue, Pink, Purple, or Teal",
                color = if (focused) TvStudio.Ink.copy(alpha = 0.8f) else TvStudio.InkSecondary,
                fontSize = 13.sp,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OrbitAccent.entries.forEach { option ->
                val isCurrent = option == activeAccent
                Box(
                    modifier = Modifier
                        .size(if (isCurrent) 14.dp else 10.dp)
                        .clip(CircleShape)
                        .background(Color(option.primaryArgb))
                        .then(
                            if (isCurrent) {
                                Modifier.border(2.dp, TvStudio.Ink, CircleShape)
                            } else {
                                Modifier
                            },
                        ),
                )
            }
            Text(
                text = activeAccent.label,
                color = accentPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

@Composable
private fun ControlHint(action: String, result: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = result,
            color = TvStudio.Ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = action,
            color = TvStudio.InkMuted,
            fontSize = 12.sp,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvPillButton(
    label: String,
    primary: Boolean,
    accentPrimary: Color,
    accentSoft: Color,
    inkOnAccent: Color,
    modifier: Modifier = Modifier,
    onFocusMove: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.96f
            focused -> 1.04f
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = 0.70f,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "tv-btn-scale",
    )
    Button(
        onClick = onClick,
        interactionSource = interaction,
        modifier = modifier
            .onFocusChanged {
                if (focused != it.isFocused) {
                    focused = it.isFocused
                    onFocusMove(it.isFocused)
                }
            }
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .then(
                if (primary) {
                    Modifier.border(
                        width = if (focused) 0.dp else 1.dp,
                        color = accentPrimary.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                    )
                } else {
                    Modifier.border(
                        width = 1.dp,
                        color = if (focused) accentPrimary else TvStudio.Divider,
                        shape = RoundedCornerShape(12.dp),
                    )
                },
            ),
        shape = ButtonDefaults.shape(shape = RoundedCornerShape(12.dp)),
        colors = ButtonDefaults.colors(
            containerColor = if (primary) accentSoft else TvStudio.Panel,
            contentColor = if (primary) accentPrimary else TvStudio.Ink,
            focusedContainerColor = accentPrimary,
            focusedContentColor = inkOnAccent,
        ),
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun AnimatedOrbitMark(
    pairingActive: Boolean,
    connected: Boolean,
    accentPrimary: Color,
) {
    val angle = if (pairingActive) {
        val inf = rememberInfiniteTransition(label = "orbit-sweep")
        val deg by inf.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(2_200, easing = LinearEasing)),
            label = "orbit-angle",
        )
        deg
    } else {
        -35f
    }
    val dotColor by animateColorAsState(
        targetValue = when {
            connected -> TvStudio.Green
            pairingActive -> TvStudio.Amber
            else -> accentPrimary
        },
        animationSpec = tween(220),
        label = "mark-dot",
    )

    Canvas(modifier = Modifier.size(28.dp)) {
        val r = size.minDimension * 0.40f
        drawCircle(
            color = accentPrimary.copy(alpha = 0.90f),
            radius = r,
            style = Stroke(width = 2.4.dp.toPx()),
        )
        drawLine(
            color = TvStudio.BgBlack,
            start = Offset(center.x - r * 0.8f, center.y + r * 0.5f),
            end = Offset(center.x + r * 0.8f, center.y - r * 0.5f),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round,
        )
        val rad = angle * (PI / 180.0)
        drawCircle(
            color = dotColor,
            radius = 2.8.dp.toPx(),
            center = Offset(
                center.x + (r * cos(rad)).toFloat(),
                center.y + (r * sin(rad)).toFloat(),
            ),
        )
    }
}
