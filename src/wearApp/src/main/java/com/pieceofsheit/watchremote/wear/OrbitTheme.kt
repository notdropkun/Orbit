package com.pieceofsheit.watchremote.wear

import android.content.Context
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import com.pieceofsheit.watchremote.shared.OrbitAccent
import com.pieceofsheit.watchremote.shared.OrbitCue
import com.pieceofsheit.watchremote.shared.OrbitMotion
import com.pieceofsheit.watchremote.shared.OrbitPaletteTokens
import com.pieceofsheit.watchremote.shared.OrbitSoundEngine
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.ChipColors
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object OrbitColor {
    val Background = Color(OrbitPaletteTokens.BG_PRIMARY)
    val Surface = Color(OrbitPaletteTokens.BG_ELEVATED)
    val SurfaceVariant = Color(OrbitPaletteTokens.SURFACE)
    val CardMuted = Color(OrbitPaletteTokens.SURFACE_MUTED)
    val Border = Color(OrbitPaletteTokens.HAIRLINE)
    val Text = Color(OrbitPaletteTokens.TEXT_PRIMARY)
    val Muted = Color(OrbitPaletteTokens.TEXT_SECONDARY)
    val Good = Color(OrbitPaletteTokens.SUCCESS)
    val Warn = Color(OrbitPaletteTokens.WARNING)
    val Error = Color(OrbitPaletteTokens.DANGER)

    var Accent by mutableStateOf(Color(OrbitAccent.BLUE.primaryArgb))
        private set
    val Windows: Color get() = Accent
    val Android: Color get() = Accent
    val Tv: Color get() = Accent

    val CardShape = RoundedCornerShape(10.dp)
    val ButtonShape = RoundedCornerShape(8.dp)
    val SpatialCardShape = RoundedCornerShape(14.dp)
    val SpatialButtonShape = RoundedCornerShape(11.dp)
    val BadgeShape = RoundedCornerShape(4.dp)

    fun applyAccent(accent: OrbitAccent) {
        Accent = Color(accent.primaryArgb)
    }

    fun paletteFor(accent: OrbitAccent): Colors {
        val primary = Color(accent.primaryArgb)
        val onPrimary = Color(accent.inkOnPrimaryArgb)
        return Colors(
            primary = primary,
            primaryVariant = primary,
            secondary = Good,
            secondaryVariant = Good,
            background = Background,
            surface = Surface,
            error = Error,
            onPrimary = onPrimary,
            onSecondary = Background,
            onBackground = Text,
            onSurface = Text,
            onSurfaceVariant = Muted,
            onError = Background,
        )
    }

    val palette = paletteFor(OrbitAccent.BLUE)
}

fun onSelectedInk(accent: Color): Color {
    val luminance = 0.299f * accent.red + 0.587f * accent.green + 0.114f * accent.blue
    return if (luminance > 0.56f) Color(0xFF0B0C10) else Color(0xFFF5F6FA)
}

enum class OrbitGlyph {
    Back,
    Prev,
    PlayPause,
    Next,
    CloseAll,
    Minimize,
    Lock,
    Unlock,
    Crosshair,
    Keyboard,
    VolumeDown,
    VolumeUp,
    Mute,
    Download,
    Up,
    Down,
    Left,
    Right,
    Flashlight,
    Ring,
    Stop,
    Record,
    Apps,
    Refresh,
    Settings,
    Edit,
    Trash,
}

enum class OrbitUiStyle { SPATIAL, CLASSIC }

val LocalOrbitStyle = compositionLocalOf { OrbitUiStyle.SPATIAL }
val LocalOrbitAccent = compositionLocalOf { OrbitAccent.BLUE }

@Composable
fun orbitAccentColor(): Color = Color(LocalOrbitAccent.current.primaryArgb)

class OrbitStyleStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("orbit_settings", Context.MODE_PRIVATE)

    var style: OrbitUiStyle
        get() = if (prefs.getString(KEY_STYLE, "SPATIAL") == "CLASSIC") {
            OrbitUiStyle.CLASSIC
        } else {
            OrbitUiStyle.SPATIAL
        }
        set(value) {
            prefs.edit().putString(KEY_STYLE, value.name).apply()
        }

    private companion object {
        const val KEY_STYLE = "watch_ui_style"
    }
}

@Composable
fun OrbitTheme(
    style: OrbitUiStyle = OrbitUiStyle.SPATIAL,
    accent: OrbitAccent = OrbitAccent.BLUE,
    content: @Composable () -> Unit,
) {
    OrbitColor.applyAccent(accent)
    CompositionLocalProvider(
        LocalOrbitStyle provides style,
        LocalOrbitAccent provides accent,
    ) {
        MaterialTheme(colors = OrbitColor.paletteFor(accent), content = content)
    }
}

@Composable
fun OrbitCard(
    modifier: Modifier = Modifier,
    accent: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spatial = LocalOrbitStyle.current == OrbitUiStyle.SPATIAL
    val shape = if (spatial) OrbitColor.SpatialCardShape else OrbitColor.CardShape
    val bgModifier = if (spatial) {
        Modifier.background(
            Brush.verticalGradient(
                listOf(
                    OrbitColor.SurfaceVariant.copy(alpha = 0.96f),
                    OrbitColor.Surface.copy(alpha = 0.98f),
                ),
            ),
        )
    } else {
        Modifier.background(OrbitColor.Surface)
    }
    val borderBrush = if (spatial) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.16f),
                accent?.copy(alpha = 0.42f) ?: OrbitColor.Border,
            ),
        )
    } else {
        Brush.verticalGradient(
            listOf(
                accent?.copy(alpha = 0.45f) ?: OrbitColor.Border,
                accent?.copy(alpha = 0.45f) ?: OrbitColor.Border,
            ),
        )
    }
    Column(
        modifier = modifier
            .clip(shape)
            .then(bgModifier)
            .border(
                width = 1.dp,
                brush = borderBrush,
                shape = shape,
            )
            .padding(horizontal = 11.dp, vertical = 9.dp),
        content = content,
    )
}

@Composable
fun OrbitActionChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    accent: Color = OrbitColor.Windows,
    danger: Boolean = false,
    glyph: OrbitGlyph? = null,
    @Suppress("UNUSED_PARAMETER") colors: ChipColors? = null,
) {
    val context = LocalContext.current
    val reduceMotion = remember(context) { OrbitMotion.isReduced(context) }
    val haptics = LocalHapticFeedback.current
    val spatial = LocalOrbitStyle.current == OrbitUiStyle.SPATIAL
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 0.95f else 1f,
        animationSpec = if (reduceMotion) {
            tween(0)
        } else if (spatial) {
            spring(dampingRatio = 0.72f, stiffness = 460f)
        } else {
            tween(90)
        },
        label = "btn-scale",
    )
    val shape = if (spatial) OrbitColor.SpatialButtonShape else OrbitColor.ButtonShape
    val bgModifier = when {
        danger -> Modifier.background(OrbitColor.Error.copy(alpha = 0.16f))
        selected && spatial -> Modifier.background(
            Brush.linearGradient(listOf(accent, accent.copy(alpha = 0.84f))),
        )
        selected -> Modifier.background(accent)
        spatial -> Modifier.background(
            Brush.verticalGradient(
                listOf(
                    OrbitColor.CardMuted.copy(alpha = 0.92f),
                    OrbitColor.SurfaceVariant.copy(alpha = 0.96f),
                ),
            ),
        )
        else -> Modifier.background(OrbitColor.SurfaceVariant)
    }
    val borderColor = when {
        danger -> OrbitColor.Error.copy(alpha = 0.45f)
        selected -> accent
        spatial -> OrbitColor.Border
        else -> OrbitColor.Border
    }
    val selectedInk = onSelectedInk(accent)
    val fg = when {
        danger -> OrbitColor.Error
        selected -> selectedInk
        enabled -> OrbitColor.Text
        else -> OrbitColor.Muted
    }
    val iconColor = when {
        danger -> OrbitColor.Error
        selected -> selectedInk
        else -> accent
    }

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .heightIn(min = 38.dp)
            .clip(shape)
            .then(bgModifier)
            .border(1.dp, borderColor, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                OrbitSoundEngine.play(context, OrbitCue.TAP, 0.30f)
                onClick()
            }
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (glyph != null) {
            OrbitIcon(glyph = glyph, tint = iconColor, size = 12.dp)
            if (label.isNotEmpty()) Spacer(Modifier.width(5.dp))
        }
        if (label.isNotEmpty()) {
            Text(
                text = label,
                color = fg,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun OrbitHeaderBar(
    title: String,
    link: LinkState? = null,
    accent: Color = OrbitColor.Windows,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        OrbitActionChip(
            label = "",
            glyph = OrbitGlyph.Back,
            accent = accent,
            onClick = onBack,
        )
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            color = OrbitColor.Text,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (link != null) {
            StatusBadge(link = link)
        }
    }
}

fun LinkState.statusColor(): Color = when (this) {
    LinkState.Connected -> OrbitColor.Good
    LinkState.Connecting -> OrbitColor.Warn
    LinkState.Disconnected -> OrbitColor.Error
    LinkState.NotPaired -> OrbitColor.Muted
}

fun LinkState.statusLabel(): String = when (this) {
    LinkState.Connected -> "Connected"
    LinkState.Connecting -> "Connecting"
    LinkState.Disconnected -> "Disconnected"
    LinkState.NotPaired -> "Not paired"
}

@Composable
fun StatusBadge(link: LinkState, modifier: Modifier = Modifier) {
    val color = link.statusColor()
    val label = when (link) {
        LinkState.Connected -> "OK"
        LinkState.Connecting -> ".."
        LinkState.Disconnected -> "OFF"
        LinkState.NotPaired -> "NEW"
    }
    Row(
        modifier = modifier
            .clip(OrbitColor.BadgeShape)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.45f), OrbitColor.BadgeShape)
            .padding(horizontal = 5.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StatusDot(link = link, diameter = 6.dp)
        Text(
            text = label,
            color = color,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
fun StatusDot(
    link: LinkState,
    modifier: Modifier = Modifier,
    diameter: Dp = 8.dp,
) {
    val color = link.statusColor()
    val context = LocalContext.current
    val reduceMotion = remember(context) { OrbitMotion.isReduced(context) }
    val alpha = if (link == LinkState.Connecting && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "status")
        val pulse by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
            label = "pulse",
        )
        pulse
    } else {
        1f
    }
    Box(
        modifier
            .size(diameter)
            .clip(RoundedCornerShape(2.dp))
            .background(color.copy(alpha = alpha)),
    )
}

@Composable
fun OrbitRing(modifier: Modifier = Modifier) {
    Canvas(modifier.size(22.dp)) {
        val stroke = 1.5.dp.toPx()
        val radius = size.minDimension / 2f - stroke / 2f
        drawCircle(
            color = OrbitColor.Text.copy(alpha = 0.85f),
            radius = radius,
            style = Stroke(width = stroke),
        )
        val slash = Offset(
            x = cos(35.0 * PI / 180.0).toFloat(),
            y = -sin(35.0 * PI / 180.0).toFloat(),
        ) * radius
        drawLine(
            color = OrbitColor.Background,
            start = center - slash,
            end = center + slash,
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp),
        color = OrbitColor.Muted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
fun OrbitIcon(
    glyph: OrbitGlyph,
    tint: Color,
    size: Dp = 13.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = 1.4.dp.toPx()
        when (glyph) {
            OrbitGlyph.Back -> {
                drawLine(tint, Offset(w * 0.72f, h * 0.18f), Offset(w * 0.28f, h * 0.5f), s, StrokeCap.Square)
                drawLine(tint, Offset(w * 0.28f, h * 0.5f), Offset(w * 0.72f, h * 0.82f), s, StrokeCap.Square)
            }
            OrbitGlyph.Prev -> {
                drawLine(tint, Offset(w * 0.22f, h * 0.2f), Offset(w * 0.22f, h * 0.8f), s, StrokeCap.Square)
                val p = Path().apply {
                    moveTo(w * 0.82f, h * 0.2f)
                    lineTo(w * 0.36f, h * 0.5f)
                    lineTo(w * 0.82f, h * 0.8f)
                    close()
                }
                drawPath(p, tint)
            }
            OrbitGlyph.PlayPause -> {
                val p = Path().apply {
                    moveTo(w * 0.14f, h * 0.2f)
                    lineTo(w * 0.52f, h * 0.5f)
                    lineTo(w * 0.14f, h * 0.8f)
                    close()
                }
                drawPath(p, tint)
                drawLine(tint, Offset(w * 0.68f, h * 0.22f), Offset(w * 0.68f, h * 0.78f), s, StrokeCap.Square)
                drawLine(tint, Offset(w * 0.86f, h * 0.22f), Offset(w * 0.86f, h * 0.78f), s, StrokeCap.Square)
            }
            OrbitGlyph.Next -> {
                val p = Path().apply {
                    moveTo(w * 0.18f, h * 0.2f)
                    lineTo(w * 0.64f, h * 0.5f)
                    lineTo(w * 0.18f, h * 0.8f)
                    close()
                }
                drawPath(p, tint)
                drawLine(tint, Offset(w * 0.78f, h * 0.2f), Offset(w * 0.78f, h * 0.8f), s, StrokeCap.Square)
            }
            OrbitGlyph.CloseAll -> {
                drawLine(tint, Offset(w * 0.2f, h * 0.2f), Offset(w * 0.8f, h * 0.8f), s, StrokeCap.Square)
                drawLine(tint, Offset(w * 0.8f, h * 0.2f), Offset(w * 0.2f, h * 0.8f), s, StrokeCap.Square)
            }
            OrbitGlyph.Minimize -> {
                drawLine(tint, Offset(w * 0.18f, h * 0.72f), Offset(w * 0.82f, h * 0.72f), s, StrokeCap.Square)
            }
            OrbitGlyph.Lock -> {
                drawRect(tint, Offset(w * 0.22f, h * 0.45f), Size(w * 0.56f, h * 0.42f), style = Stroke(s))
                drawArc(tint, 180f, 180f, false, Offset(w * 0.32f, h * 0.14f), Size(w * 0.36f, h * 0.45f), style = Stroke(s))
            }
            OrbitGlyph.Unlock -> {
                drawRect(tint, Offset(w * 0.22f, h * 0.45f), Size(w * 0.56f, h * 0.42f), style = Stroke(s))
                drawArc(tint, 180f, 130f, false, Offset(w * 0.32f, h * 0.14f), Size(w * 0.36f, h * 0.45f), style = Stroke(s))
            }
            OrbitGlyph.Crosshair -> {
                drawCircle(tint, w * 0.32f, center, style = Stroke(s))
                drawLine(tint, Offset(w * 0.5f, 0f), Offset(w * 0.5f, h * 0.26f), s)
                drawLine(tint, Offset(w * 0.5f, h * 0.74f), Offset(w * 0.5f, h), s)
                drawLine(tint, Offset(0f, h * 0.5f), Offset(w * 0.26f, h * 0.5f), s)
                drawLine(tint, Offset(w * 0.74f, h * 0.5f), Offset(w, h * 0.5f), s)
            }
            OrbitGlyph.Keyboard -> {
                drawRoundRect(tint, Offset(w * 0.08f, h * 0.22f), Size(w * 0.84f, h * 0.56f), CornerRadius(2.dp.toPx()), style = Stroke(s))
                drawLine(tint, Offset(w * 0.28f, h * 0.62f), Offset(w * 0.72f, h * 0.62f), s)
                drawCircle(tint, 1.dp.toPx(), Offset(w * 0.3f, h * 0.42f))
                drawCircle(tint, 1.dp.toPx(), Offset(w * 0.5f, h * 0.42f))
                drawCircle(tint, 1.dp.toPx(), Offset(w * 0.7f, h * 0.42f))
            }
            OrbitGlyph.VolumeDown -> {
                drawLine(tint, Offset(w * 0.2f, h * 0.5f), Offset(w * 0.8f, h * 0.5f), s, StrokeCap.Square)
            }
            OrbitGlyph.VolumeUp -> {
                drawLine(tint, Offset(w * 0.2f, h * 0.5f), Offset(w * 0.8f, h * 0.5f), s, StrokeCap.Square)
                drawLine(tint, Offset(w * 0.5f, h * 0.2f), Offset(w * 0.5f, h * 0.8f), s, StrokeCap.Square)
            }
            OrbitGlyph.Mute -> {
                val p = Path().apply {
                    moveTo(w * 0.18f, h * 0.38f)
                    lineTo(w * 0.36f, h * 0.38f)
                    lineTo(w * 0.56f, h * 0.20f)
                    lineTo(w * 0.56f, h * 0.80f)
                    lineTo(w * 0.36f, h * 0.62f)
                    lineTo(w * 0.18f, h * 0.62f)
                    close()
                }
                drawPath(p, tint)
                drawLine(tint, Offset(w * 0.68f, h * 0.34f), Offset(w * 0.88f, h * 0.66f), s, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.88f, h * 0.34f), Offset(w * 0.68f, h * 0.66f), s, StrokeCap.Round)
            }
            OrbitGlyph.Download -> {
                drawLine(tint, Offset(w * 0.5f, h * 0.14f), Offset(w * 0.5f, h * 0.66f), s, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.3f, h * 0.48f), Offset(w * 0.5f, h * 0.68f), s, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.7f, h * 0.48f), Offset(w * 0.5f, h * 0.68f), s, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.2f, h * 0.84f), Offset(w * 0.8f, h * 0.84f), s, StrokeCap.Round)
            }
            OrbitGlyph.Up -> {
                drawLine(tint, Offset(w * 0.22f, h * 0.66f), Offset(w * 0.5f, h * 0.32f), s, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.5f, h * 0.32f), Offset(w * 0.78f, h * 0.66f), s, StrokeCap.Round)
            }
            OrbitGlyph.Down -> {
                drawLine(tint, Offset(w * 0.22f, h * 0.34f), Offset(w * 0.5f, h * 0.68f), s, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.5f, h * 0.68f), Offset(w * 0.78f, h * 0.34f), s, StrokeCap.Round)
            }
            OrbitGlyph.Left -> {
                drawLine(tint, Offset(w * 0.66f, h * 0.22f), Offset(w * 0.32f, h * 0.5f), s, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.32f, h * 0.5f), Offset(w * 0.66f, h * 0.78f), s, StrokeCap.Round)
            }
            OrbitGlyph.Right -> {
                drawLine(tint, Offset(w * 0.34f, h * 0.22f), Offset(w * 0.68f, h * 0.5f), s, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.68f, h * 0.5f), Offset(w * 0.34f, h * 0.78f), s, StrokeCap.Round)
            }
            OrbitGlyph.Flashlight -> {
                drawLine(tint, Offset(w * 0.5f, h * 0.14f), Offset(w * 0.5f, h * 0.3f), s)
                drawLine(tint, Offset(w * 0.22f, h * 0.26f), Offset(w * 0.34f, h * 0.38f), s)
                drawLine(tint, Offset(w * 0.78f, h * 0.26f), Offset(w * 0.66f, h * 0.38f), s)
                drawRect(tint, Offset(w * 0.36f, h * 0.44f), Size(w * 0.28f, h * 0.44f), style = Stroke(s))
            }
            OrbitGlyph.Ring -> {
                drawArc(tint, 210f, 120f, false, Offset(w * 0.14f, h * 0.14f), Size(w * 0.72f, h * 0.72f), style = Stroke(s))
                drawCircle(tint, w * 0.18f, center, style = Stroke(s))
            }
            OrbitGlyph.Stop -> {
                drawRect(tint, Offset(w * 0.24f, h * 0.24f), Size(w * 0.52f, h * 0.52f))
            }
            OrbitGlyph.Record -> {
                drawCircle(tint, w * 0.28f, center)
            }
            OrbitGlyph.Apps -> {
                val box = w * 0.28f
                drawRect(tint, Offset(w * 0.16f, h * 0.16f), Size(box, box), style = Stroke(s))
                drawRect(tint, Offset(w * 0.56f, h * 0.16f), Size(box, box), style = Stroke(s))
                drawRect(tint, Offset(w * 0.16f, h * 0.56f), Size(box, box), style = Stroke(s))
                drawRect(tint, Offset(w * 0.56f, h * 0.56f), Size(box, box), style = Stroke(s))
            }
            OrbitGlyph.Refresh -> {
                drawArc(tint, 30f, 290f, false, Offset(w * 0.18f, h * 0.18f), Size(w * 0.64f, h * 0.64f), style = Stroke(s))
            }
            OrbitGlyph.Settings -> {
                drawCircle(tint, w * 0.24f, center, style = Stroke(s))
                drawCircle(tint, w * 0.08f, center)
            }
            OrbitGlyph.Edit -> {
                drawLine(tint, Offset(w * 0.22f, h * 0.78f), Offset(w * 0.78f, h * 0.22f), s)
                drawLine(tint, Offset(w * 0.22f, h * 0.78f), Offset(w * 0.4f, h * 0.78f), s)
            }
            OrbitGlyph.Trash -> {
                drawLine(tint, Offset(w * 0.2f, h * 0.26f), Offset(w * 0.8f, h * 0.26f), s)
                drawRect(tint, Offset(w * 0.28f, h * 0.26f), Size(w * 0.44f, h * 0.58f), style = Stroke(s))
            }
        }
    }
}
