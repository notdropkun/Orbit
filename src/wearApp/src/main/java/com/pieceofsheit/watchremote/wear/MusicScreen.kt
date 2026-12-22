package com.pieceofsheit.watchremote.wear

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import com.pieceofsheit.watchremote.shared.BeamKind
import kotlinx.coroutines.delay

/**
 * Watch music player: plays audio files stored on the watch with
 * play/pause, previous/next, +/-10 s seek, shuffle and repeat.
 */
@Composable
fun MusicScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        BeamRepository.ensureLoaded(context)
        WatchMusicController.init(context)
    }
    val items by BeamRepository.items.collectAsStateWithLifecycle()
    val notice by BeamRepository.notice.collectAsStateWithLifecycle()
    val queue by WatchMusicController.queue.collectAsStateWithLifecycle()
    val index by WatchMusicController.index.collectAsStateWithLifecycle()
    val playing by WatchMusicController.playing.collectAsStateWithLifecycle()
    val position by WatchMusicController.positionMs.collectAsStateWithLifecycle()
    val duration by WatchMusicController.durationMs.collectAsStateWithLifecycle()
    val shuffle by WatchMusicController.shuffle.collectAsStateWithLifecycle()
    val repeat by WatchMusicController.repeat.collectAsStateWithLifecycle()
    val error by WatchMusicController.error.collectAsStateWithLifecycle()

    val audio = remember(items) { items.filter { it.kind == BeamKind.AUDIO } }
    val tracks = remember(audio) { audio.map { WatchTrack(it.id, it.name) } }
    val current = queue.getOrNull(index)

    LaunchedEffect(notice) {
        if (notice != null) {
            delay(4_000)
            BeamRepository.clearNotice()
        }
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
                    title = "Music",
                    accent = orbitAccentColor(),
                    onBack = onBack,
                )
            }

            val currentNotice = notice
            if (currentNotice != null) {
                item {
                    OrbitCard(modifier = Modifier.fillMaxWidth(), accent = OrbitColor.Good) {
                        Text(
                            text = currentNotice,
                            fontSize = 11.sp,
                            color = OrbitColor.Text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (current != null) {
                item {
                    NowPlayingCard(
                        title = current.name,
                        index = index,
                        queueSize = maxOf(queue.size, 1),
                        playing = playing,
                        position = position,
                        duration = duration,
                        shuffle = shuffle,
                        repeat = repeat,
                        error = error,
                        onToggle = { WatchMusicController.toggle(context) },
                        onNext = { WatchMusicController.next(context) },
                        onPrev = { WatchMusicController.previous(context) },
                        onSeekBy = { delta -> WatchMusicController.seekBy(context, delta) },
                        onShuffle = { WatchMusicController.toggleShuffle(context) },
                        onRepeat = { WatchMusicController.cycleRepeat(context) },
                    )
                }
            }

            if (audio.isEmpty()) {
                item {
                    OrbitCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "No music on the watch",
                            fontSize = 13.sp,
                            color = OrbitColor.Text,
                        )
                        Text(
                            text = "On your phone open Orbit → Send → Music to send songs to the watch.",
                            fontSize = 11.sp,
                            color = OrbitColor.Muted,
                        )
                    }
                }
            } else {
                item { SectionLabel("On this watch") }
                itemsIndexed(audio, key = { _, item -> item.id }) { positionIndex, item ->
                    val selected = current?.id == item.id
                    OrbitCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = positionIndex in tracks.indices) {
                                WatchMusicController.play(context, tracks, positionIndex)
                            },
                        accent = if (selected) orbitAccentColor() else null,
                    ) {
                        Text(
                            text = item.name,
                            fontSize = 12.sp,
                            color = if (selected) orbitAccentColor() else OrbitColor.Text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (selected) {
                                when {
                                    error != null -> error!!
                                    playing -> "Playing · ${BeamText.sizeLabel(item.sizeBytes)}"
                                    else -> "Paused · ${BeamText.sizeLabel(item.sizeBytes)}"
                                }
                            } else {
                                BeamText.metaLine(item.kind, item.sizeBytes)
                            },
                            fontSize = 10.sp,
                            color = if (selected && error != null) OrbitColor.Error else OrbitColor.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NowPlayingCard(
    title: String,
    index: Int,
    queueSize: Int,
    playing: Boolean,
    position: Long,
    duration: Long,
    shuffle: Boolean,
    repeat: WatchRepeat,
    error: String?,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
) {
    OrbitCard(modifier = Modifier.fillMaxWidth(), accent = orbitAccentColor()) {
        Text(
            text = title,
            fontSize = 13.sp,
            color = OrbitColor.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = when {
                error != null -> error
                playing -> "Playing · ${index + 1} of $queueSize"
                else -> "Paused · ${index + 1} of $queueSize"
            },
            fontSize = 10.sp,
            color = if (error != null) OrbitColor.Error else OrbitColor.Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(5.dp))
        val total = duration.coerceAtLeast(1L)
        val fraction = (position.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(OrbitColor.SurfaceVariant),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .background(orbitAccentColor()),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = BeamText.durationLabel(position),
                fontSize = 9.sp,
                color = OrbitColor.Muted,
            )
            Text(
                text = BeamText.durationLabel(duration),
                fontSize = 9.sp,
                color = OrbitColor.Muted,
            )
        }
        Spacer(Modifier.height(5.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            OrbitActionChip(
                label = "",
                glyph = OrbitGlyph.Prev,
                enabled = !playing || position > 2_000L || queueSize > 1,
                accent = orbitAccentColor(),
                onClick = {
                    if (position > 3_000L) onSeekBy(-position) else onPrev()
                },
                modifier = Modifier.weight(1f),
            )
            OrbitActionChip(
                label = "",
                glyph = OrbitGlyph.PlayPause,
                selected = playing,
                enabled = error == null,
                accent = orbitAccentColor(),
                onClick = onToggle,
                modifier = Modifier.weight(1.4f),
            )
            OrbitActionChip(
                label = "",
                glyph = OrbitGlyph.Next,
                enabled = queueSize > 1 || repeat != WatchRepeat.OFF,
                accent = orbitAccentColor(),
                onClick = onNext,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            OrbitActionChip(
                label = "-10s",
                enabled = error == null,
                accent = orbitAccentColor(),
                onClick = { onSeekBy(-10_000L) },
                modifier = Modifier.weight(1f),
            )
            OrbitActionChip(
                label = "+10s",
                enabled = error == null,
                accent = orbitAccentColor(),
                onClick = { onSeekBy(10_000L) },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            OrbitActionChip(
                label = if (shuffle) "Shuffle on" else "Shuffle",
                selected = shuffle,
                accent = orbitAccentColor(),
                onClick = onShuffle,
                modifier = Modifier.weight(1f),
            )
            OrbitActionChip(
                label = when (repeat) {
                    WatchRepeat.OFF -> "Repeat off"
                    WatchRepeat.ALL -> "Repeat all"
                    WatchRepeat.ONE -> "Repeat one"
                },
                selected = repeat != WatchRepeat.OFF,
                accent = orbitAccentColor(),
                onClick = onRepeat,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
