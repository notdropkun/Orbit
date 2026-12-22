package com.pieceofsheit.watchremote.wear

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import com.pieceofsheit.watchremote.shared.OrbitSoundEngine
import com.pieceofsheit.watchremote.shared.StepType
import com.pieceofsheit.watchremote.shared.WatchActionRequest
import kotlinx.coroutines.launch

/** Rotary-friendly list of controller approvals, watch actions and now-playing. */
@Composable
fun ActionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pending by WatchRepository.pendingActions.collectAsState()
    val grants by WatchRepository.grants.collectAsState()
    val status by WatchRepository.status.collectAsState()
    val ringing by WatchRepository.ringing.collectAsState()
    val timerLabel by WatchRepository.timerLabel.collectAsState()
    val transport by OutgoingCommandQueue.transport.collectAsState()
    val queued by OutgoingCommandQueue.pending.collectAsState()
    var soundEnabled by remember { mutableStateOf(OrbitSoundEngine.isEnabled(context)) }
    var watchMuted by remember { mutableStateOf(WatchMuteController.isMuted(context)) }
    var dndAllowed by remember { mutableStateOf(WatchMuteController.canChangeDnd(context)) }
    val notes = remember(context) { WatchActionController.notes(context) }

    fun send(cmd: String, value: Int? = null, payload: String? = null) {
        scope.launch { WatchRemoteClient.sendCommand(context, cmd, value = value, payload = payload) }
    }

    Scaffold(timeText = { TimeText() }) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = rememberScalingLazyListState(),
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 34.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                OrbitHeaderBar(
                    title = "Actions",
                    accent = orbitAccentColor(),
                    onBack = onBack,
                )
            }

            item {
                val summary = buildString {
                    transport?.let { append("Phone · ${it.label}") }
                    if (queued.isNotEmpty()) {
                        if (isNotEmpty()) append(" · ")
                        append("${queued.size} queued")
                    }
                    if (isNotEmpty()) append(" · ")
                    append("${grants.size} approved")
                }
                Text(
                    text = summary,
                    color = OrbitColor.Muted,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }

            if (pending.isNotEmpty()) {
                item { SectionLabel("Approval requests") }
                items(pending, key = { it.id }) { request ->
                    OrbitCard(modifier = Modifier.fillMaxWidth(), accent = OrbitColor.Warn) {
                        Text(
                            text = request.controllerName ?: request.controllerId,
                            color = OrbitColor.Text,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = describeAction(request),
                            color = OrbitColor.Muted,
                            fontSize = 10.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            OrbitActionChip(
                                label = "Deny",
                                danger = true,
                                onClick = { WatchActionController.deny(context, request.controllerId) },
                                modifier = Modifier.weight(1f),
                            )
                            OrbitActionChip(
                                label = "Approve",
                                selected = true,
                                accent = orbitAccentColor(),
                                onClick = {
                                    WatchActionController.approve(
                                        context,
                                        request.controllerId,
                                        request.controllerName,
                                    )
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            if (grants.isNotEmpty()) {
                item { SectionLabel("Approved controllers") }
                items(grants, key = { it.controllerId }) { grant ->
                    OrbitCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = grant.name ?: grant.controllerId,
                            color = OrbitColor.Text,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Safe watch actions only",
                            color = OrbitColor.Muted,
                            fontSize = 9.sp,
                        )
                        OrbitActionChip(
                            label = "Revoke access",
                            danger = true,
                            onClick = { WatchActionController.revoke(context, grant.controllerId) },
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        )
                    }
                }
            }

            item { SectionLabel("Watch") }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OrbitActionChip(
                        label = if (ringing) "Ringing" else "Ring watch",
                        glyph = OrbitGlyph.Ring,
                        accent = OrbitColor.Warn,
                        onClick = {
                            if (ringing) {
                                WatchActionController.stopRinging()
                            } else {
                                scope.launch { WatchActionController.runLocal(context, "RING") }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    OrbitActionChip(
                        label = "Stop",
                        glyph = OrbitGlyph.Stop,
                        onClick = { WatchActionController.stopRinging() },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OrbitActionChip(
                        label = "Timer 1m",
                        onClick = { scope.launch { WatchActionController.runLocal(context, "SET_TIMER", value = 60) } },
                        modifier = Modifier.weight(1f),
                    )
                    OrbitActionChip(
                        label = "Timer 5m",
                        onClick = { scope.launch { WatchActionController.runLocal(context, "SET_TIMER", value = 300) } },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item {
                OrbitActionChip(
                    label = "Clean watch RAM",
                    glyph = OrbitGlyph.Refresh,
                    accent = orbitAccentColor(),
                    onClick = { scope.launch { WatchActionController.runLocal(context, "CLEAN_RAM") } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (timerLabel != null) {
                item {
                    OrbitCard(modifier = Modifier.fillMaxWidth(), accent = orbitAccentColor()) {
                        Text(
                            text = "Timer · $timerLabel",
                            color = OrbitColor.Text,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                        OrbitActionChip(
                            label = "Clear timer",
                            onClick = { WatchActionController.cancelTimer() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            item { SectionLabel("Phone & cues") }
            status?.mediaTitle?.takeIf { it.isNotBlank() }?.let { title ->
                item {
                    OrbitCard(modifier = Modifier.fillMaxWidth(), accent = OrbitColor.Android) {
                        Text(
                            text = title,
                            color = OrbitColor.Text,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val artist = status?.mediaArtist?.takeIf { it.isNotBlank() }
                        if (artist != null) {
                            Text(
                                text = artist,
                                color = OrbitColor.Muted,
                                fontSize = 9.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            OrbitActionChip(
                                label = "",
                                glyph = OrbitGlyph.Prev,
                                onClick = { send(StepType.MEDIA_PREV) },
                                modifier = Modifier.weight(1f),
                            )
                            OrbitActionChip(
                                label = "",
                                glyph = OrbitGlyph.PlayPause,
                                onClick = { send(StepType.MEDIA_PLAY_PAUSE) },
                                modifier = Modifier.weight(1.3f),
                            )
                            OrbitActionChip(
                                label = "",
                                glyph = OrbitGlyph.Next,
                                onClick = { send(StepType.MEDIA_NEXT) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
            item {
                OrbitActionChip(
                    label = if (watchMuted) "Unmute watch" else "Mute watch",
                    glyph = OrbitGlyph.VolumeDown,
                    selected = watchMuted,
                    accent = if (watchMuted) OrbitColor.Warn else OrbitColor.Text,
                    onClick = {
                        scope.launch {
                            val response = WatchActionController.runLocal(
                                context,
                                "WATCH_MUTE",
                                payload = "toggle",
                            )
                            dndAllowed = WatchMuteController.canChangeDnd(context)
                            watchMuted = WatchMuteController.isMuted(context)
                            if (!response.ok) WatchRepository.setNotice(response.message)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (!dndAllowed) {
                item {
                    OrbitActionChip(
                        label = "Allow DND access for full mute",
                        onClick = {
                            WatchMuteController.openDndAccessSettings(context)
                            dndAllowed = WatchMuteController.canChangeDnd(context)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item {
                OrbitActionChip(
                    label = if (soundEnabled) "Orbit cues: on" else "Orbit cues: muted",
                    selected = !soundEnabled,
                    accent = if (soundEnabled) OrbitColor.Good else OrbitColor.Muted,
                    onClick = {
                        soundEnabled = !soundEnabled
                        OrbitSoundEngine.setEnabled(context, soundEnabled)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (notes.isNotEmpty()) {
                item { SectionLabel("Notes on watch") }
                items(notes.take(3)) { note ->
                    OrbitCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = note,
                            color = OrbitColor.Text,
                            fontSize = 10.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private fun describeAction(request: WatchActionRequest): String {
    val detail = request.payload?.takeIf { it.isNotBlank() }
        ?: request.value?.let { "$it s" }
        ?: ""
    val label = when (request.action) {
        "CLEAN_RAM" -> "clean watch RAM"
        else -> request.action.lowercase().replace('_', ' ')
    }
    return if (detail.isBlank()) label else "$label · $detail"
}
