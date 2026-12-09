package com.pieceofsheit.watchremote.wear

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import com.pieceofsheit.watchremote.shared.OrbitAccent
import com.pieceofsheit.watchremote.shared.OrbitSoundEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun OrbitSettingsScreen(
    onBack: () -> Unit,
    tvPaired: Boolean = false,
    tvName: String? = null,
    onPairTv: () -> Unit = {},
    onForgetTv: () -> Unit = {},
    style: OrbitUiStyle = OrbitUiStyle.SPATIAL,
    onStyleChange: (OrbitUiStyle) -> Unit = {},
    accent: OrbitAccent = OrbitAccent.BLUE,
    onAccentChange: (OrbitAccent) -> Unit = {},
) {
    val context = LocalContext.current
    val store = remember(context) { SensitivityStore(context) }
    val scope = rememberCoroutineScope()
    var level by remember { mutableStateOf(store.level) }
    var soundEnabled by remember { mutableStateOf(OrbitSoundEngine.isEnabled(context)) }
    var confirmForget by remember { mutableStateOf(false) }
    val battery = remember(context) { WatchBatteryReader.read(context) }
    val version = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "1.0"
    }

    fun choose(value: Int) {
        level = value
        store.level = value
        BleServer.sendHeartbeatNow()
    }

    fun forgetAll() {
        if (!confirmForget) {
            confirmForget = true
            scope.launch {
                delay(3_000)
                confirmForget = false
            }
            return
        }
        BleServer.forgetPc()
        PhoneStore(context).clear()
        WatchRepository.setPhone(false, null)
        WifiTvClient.forgetTv()
        OrbitTiles.requestUpdate(context)
        onBack()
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
                    title = "Settings",
                    accent = orbitAccentColor(),
                    onBack = onBack,
                )
            }

            item { SectionLabel("Sensitivity") }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OrbitActionChip(
                        label = "Slow",
                        selected = level == Sensitivity.SLOW,
                        accent = OrbitColor.Windows,
                        onClick = { choose(Sensitivity.SLOW) },
                        modifier = Modifier.weight(1f),
                    )
                    OrbitActionChip(
                        label = "Norm",
                        selected = level == Sensitivity.NORMAL,
                        accent = OrbitColor.Windows,
                        onClick = { choose(Sensitivity.NORMAL) },
                        modifier = Modifier.weight(1f),
                    )
                    OrbitActionChip(
                        label = "Fast",
                        selected = level == Sensitivity.FAST,
                        accent = OrbitColor.Windows,
                        onClick = { choose(Sensitivity.FAST) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item { SectionLabel("Android TV (Wi-Fi)") }
            item {
                OrbitCard(modifier = Modifier.fillMaxWidth(), accent = OrbitColor.Tv) {
                    Text(
                        text = if (tvPaired) "Paired · ${tvName ?: "Android TV"}" else "Not paired",
                        fontSize = 12.sp,
                        color = OrbitColor.Text,
                    )
                    Text(
                        text = if (tvPaired) {
                            "TV slice active on Home screen"
                        } else {
                            "Pair to unlock the TV slice on Home"
                        },
                        fontSize = 11.sp,
                        color = OrbitColor.Muted,
                    )
                }
            }
            item {
                if (tvPaired) {
                    OrbitActionChip(
                        label = "Open TV / Forget",
                        accent = OrbitColor.Tv,
                        onClick = onPairTv,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    OrbitActionChip(
                        label = "Pair Android TV",
                        selected = true,
                        accent = OrbitColor.Tv,
                        onClick = onPairTv,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            item { SectionLabel("Display & audio") }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OrbitActionChip(
                        label = if (style == OrbitUiStyle.SPATIAL) "Spatial Glass" else "Classic",
                        selected = false,
                        glyph = OrbitGlyph.Record,
                        accent = if (style == OrbitUiStyle.SPATIAL) orbitAccentColor() else OrbitColor.Muted,
                        onClick = {
                            onStyleChange(
                                if (style == OrbitUiStyle.SPATIAL) OrbitUiStyle.CLASSIC else OrbitUiStyle.SPATIAL,
                            )
                        },
                        modifier = Modifier.weight(1f),
                    )
                    OrbitActionChip(
                        label = if (soundEnabled) "Sound On" else "Muted",
                        selected = false,
                        glyph = OrbitGlyph.Record,
                        accent = if (soundEnabled) OrbitColor.Good else OrbitColor.Muted,
                        onClick = {
                            val next = !soundEnabled
                            soundEnabled = next
                            OrbitSoundEngine.setEnabled(context, next)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item { SectionLabel("Theme accent") }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OrbitAccent.entries.take(2).forEach { choice ->
                        OrbitActionChip(
                            label = choice.label,
                            selected = accent == choice,
                            glyph = OrbitGlyph.Record,
                            accent = Color(choice.primaryArgb),
                            onClick = { onAccentChange(choice) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OrbitAccent.entries.drop(2).forEach { choice ->
                        OrbitActionChip(
                            label = choice.label,
                            selected = accent == choice,
                            glyph = OrbitGlyph.Record,
                            accent = Color(choice.primaryArgb),
                            onClick = { onAccentChange(choice) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            item { SectionLabel("Device") }
            item {
                OrbitCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Watch battery",
                        fontSize = 11.sp,
                        color = OrbitColor.Muted,
                    )
                    Text(
                        text = when {
                            battery == null -> "Unknown"
                            battery.charging -> "${battery.percent}% · charging"
                            else -> "${battery.percent}%"
                        },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        color = OrbitColor.Text,
                    )
                }
            }

            item {
                OrbitCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Orbit Watch",
                        fontSize = 11.sp,
                        color = OrbitColor.Muted,
                    )
                    Text(
                        text = "v$version",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        color = OrbitColor.Text,
                    )
                }
            }

            item {
                OrbitActionChip(
                    label = if (confirmForget) "Tap again to forget" else "Forget all",
                    glyph = OrbitGlyph.Trash,
                    danger = true,
                    onClick = { forgetAll() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
