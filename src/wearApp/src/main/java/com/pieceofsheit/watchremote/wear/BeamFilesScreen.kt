package com.pieceofsheit.watchremote.wear

import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import com.pieceofsheit.watchremote.shared.BeamKind
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Files the phone sent over the data layer: photos, audio, APKs and anything
 * else. Everything is read from app-private storage.
 */
@Composable
fun BeamFilesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { BeamRepository.ensureLoaded(context) }
    val items by BeamRepository.items.collectAsStateWithLifecycle()
    val install by BeamRepository.install.collectAsStateWithLifecycle()
    val notice by BeamRepository.notice.collectAsStateWithLifecycle()
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var filterId by rememberSaveable { mutableStateOf<String?>(null) }
    val filterKind = BeamKind.fromId(filterId)
    val openItem = items.firstOrNull { it.id == openId }

    if (openItem == null) {
        BeamFileList(
            items = items,
            filterKind = filterKind,
            onFilterKind = { filterId = it?.id },
            install = install,
            notice = notice,
            onBack = onBack,
            onOpen = { openId = it.id },
            onDelete = { BeamRepository.delete(context, it.id) },
        )
    } else {
        BeamFileViewer(
            item = openItem,
            install = install,
            onBack = { openId = null },
            onDelete = {
                BeamRepository.delete(context, openItem.id)
                openId = null
            },
        )
    }
}

@Composable
private fun BeamFileList(
    items: List<StoredBeam>,
    filterKind: BeamKind?,
    onFilterKind: (BeamKind?) -> Unit,
    install: BeamInstallState?,
    notice: String?,
    onBack: () -> Unit,
    onOpen: (StoredBeam) -> Unit,
    onDelete: (StoredBeam) -> Unit,
) {
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(4_000)
            BeamRepository.clearNotice()
        }
    }
    val presentKinds = remember(items) {
        listOf(BeamKind.IMAGE, BeamKind.AUDIO, BeamKind.APK, BeamKind.FILE)
            .filter { kind -> items.any { it.kind == kind } }
    }
    val activeFilter = if (filterKind in presentKinds) filterKind else null
    val visibleItems = remember(items, activeFilter) {
        if (activeFilter == null) items else items.filter { it.kind == activeFilter }
    }
    val totalBytes = remember(items) { items.sumOf { it.sizeBytes.coerceAtLeast(0L) } }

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
                    title = "Files",
                    accent = orbitAccentColor(),
                    onBack = onBack,
                )
            }

            if (notice != null) {
                item {
                    OrbitCard(modifier = Modifier.fillMaxWidth(), accent = OrbitColor.Good) {
                        Text(
                            text = notice,
                            fontSize = 11.sp,
                            color = OrbitColor.Text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (items.isNotEmpty()) {
                item {
                    Text(
                        text = BeamText.totalSummary(items.size, totalBytes),
                        fontSize = 10.sp,
                        color = OrbitColor.Muted,
                    )
                }
            }

            if (presentKinds.size >= 2) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        OrbitActionChip(
                            label = "All",
                            selected = activeFilter == null,
                            accent = orbitAccentColor(),
                            onClick = { onFilterKind(null) },
                        )
                        presentKinds.forEach { kind ->
                            OrbitActionChip(
                                label = BeamText.groupLabel(kind),
                                selected = activeFilter == kind,
                                accent = accentFor(kind),
                                onClick = {
                                    onFilterKind(if (activeFilter == kind) null else kind)
                                },
                            )
                        }
                    }
                }
            }

            if (items.isEmpty()) {
                item {
                    OrbitCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "No files yet",
                            fontSize = 13.sp,
                            color = OrbitColor.Text,
                        )
                        Text(
                            text = "On your phone open Orbit → Send, or share a photo, song, " +
                                "note or APK to Orbit.",
                            fontSize = 11.sp,
                            color = OrbitColor.Muted,
                        )
                    }
                }
            }

            val kindsToRender = if (activeFilter != null) listOf(activeFilter) else presentKinds
            kindsToRender.forEach { kind ->
                val group = visibleItems.filter { it.kind == kind }
                if (group.isNotEmpty()) {
                    item { SectionLabel(BeamText.groupLabel(kind)) }
                    items(group, key = { it.id }) { item ->
                        BeamFileRow(
                            item = item,
                            install = install,
                            onOpen = { onOpen(item) },
                            onDelete = { onDelete(item) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BeamFileRow(
    item: StoredBeam,
    install: BeamInstallState?,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    var confirmDelete by remember(item.id) { mutableStateOf(false) }
    LaunchedEffect(confirmDelete) {
        if (confirmDelete) {
            delay(2_500)
            confirmDelete = false
        }
    }
    OrbitCard(modifier = Modifier.fillMaxWidth(), accent = accentFor(item.kind)) {
        Text(
            text = item.name,
            fontSize = 12.sp,
            color = OrbitColor.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = BeamText.metaLine(item.kind, item.sizeBytes),
            fontSize = 10.sp,
            color = OrbitColor.Muted,
        )
        if (install?.id == item.id) {
            Text(
                text = installLabel(install),
                fontSize = 10.sp,
                color = when (install.phase) {
                    InstallPhase.INSTALLED -> OrbitColor.Good
                    InstallPhase.FAILED -> OrbitColor.Error
                    InstallPhase.NEEDS_PERMISSION -> OrbitColor.Warn
                    InstallPhase.INSTALLING -> orbitAccentColor()
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(5.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            OrbitActionChip(
                label = "Open",
                glyph = OrbitGlyph.Download,
                accent = accentFor(item.kind),
                onClick = onOpen,
                modifier = Modifier.weight(1f),
            )
            OrbitActionChip(
                label = if (confirmDelete) "Sure?" else "",
                glyph = OrbitGlyph.Trash,
                danger = true,
                onClick = {
                    if (confirmDelete) onDelete() else confirmDelete = true
                },
            )
        }
    }
}

@Composable
private fun BeamFileViewer(
    item: StoredBeam,
    install: BeamInstallState?,
    onBack: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val watchSends by WatchBeamSender.sends.collectAsStateWithLifecycle()
    val activeSend = watchSends.firstOrNull { it.sourceId == item.id }
    val pcSends by WifiPcClient.fileSends.collectAsStateWithLifecycle()
    val activePcSend = pcSends.firstOrNull { it.sourceId == item.id }
    var confirmDelete by remember(item.id) { mutableStateOf(false) }
    var canInstall by remember(item.id) { mutableStateOf(BeamInstaller.canInstall(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        canInstall = BeamInstaller.canInstall(context)
    }
    LaunchedEffect(confirmDelete) {
        if (confirmDelete) {
            delay(2_500)
            confirmDelete = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, top = 42.dp, bottom = 42.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        OrbitHeaderBar(
            title = item.name,
            accent = accentFor(item.kind),
            onBack = onBack,
        )

        when {
            item.kind == BeamKind.IMAGE -> BeamImageViewer(item, Modifier.weight(1f))
            item.kind == BeamKind.AUDIO -> BeamAudioPlayer(item)
            BeamText.isTextPreviewable(item.mime, item.name) ->
                BeamTextViewer(item, Modifier.weight(1f))
            else -> BeamFileDetails(
                item = item,
                install = install,
                canInstall = canInstall,
                modifier = Modifier.weight(1f),
                onInstall = {
                    if (canInstall) {
                        scope.launch {
                            BeamInstaller.promptInstall(context, item).onFailure { error ->
                                BeamRepository.setNotice(error.message ?: "Install failed")
                            }
                        }
                    } else if (!BeamInstaller.openInstallSettings(context)) {
                        BeamRepository.setNotice("This watch has no install permission screen")
                    }
                },
            )
        }

        OrbitActionChip(
            label = when (activeSend?.state) {
                WatchBeamState.SENDING -> "Sending to phone…"
                WatchBeamState.SENT -> "Sent to phone"
                WatchBeamState.FAILED -> "Retry: send to phone"
                null -> "Send to phone"
            },
            glyph = OrbitGlyph.Up,
            accent = orbitAccentColor(),
            enabled = activeSend?.state != WatchBeamState.SENDING,
            onClick = { WatchBeamSender.send(context, item) },
            modifier = Modifier.fillMaxWidth(),
        )

        OrbitActionChip(
            label = when (activePcSend?.state) {
                PcFileSendState.SENDING -> "Sending to PC..."
                PcFileSendState.SENT -> "Sent to PC"
                PcFileSendState.FAILED -> "Retry: send to PC"
                null -> "Send to PC"
            },
            glyph = OrbitGlyph.Up,
            accent = OrbitColor.Windows,
            enabled = activePcSend?.state != PcFileSendState.SENDING,
            onClick = { WifiPcClient.sendFile(context, item) },
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (item.kind == BeamKind.IMAGE || item.kind == BeamKind.FILE) {
                OrbitActionChip(
                    label = "Open",
                    glyph = OrbitGlyph.Download,
                    accent = accentFor(item.kind),
                    onClick = {
                        if (!BeamInstaller.openFile(context, item)) {
                            BeamRepository.setNotice("No app can open this file")
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            OrbitActionChip(
                label = if (confirmDelete) "Sure?" else "Delete",
                glyph = OrbitGlyph.Trash,
                danger = true,
                onClick = {
                    if (confirmDelete) onDelete() else confirmDelete = true
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private data class ImageLoadState(
    val done: Boolean = false,
    val bitmap: Bitmap? = null,
)

@Composable
private fun BeamImageViewer(item: StoredBeam, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val file = remember(item.id) { BeamRepository.fileFor(context, item) }
    val state by produceState(initialValue = ImageLoadState(), item.id) {
        value = ImageLoadState(done = true, bitmap = BeamMedia.loadSampled(file))
    }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val picture = state.bitmap
        when {
            picture != null -> Image(
                bitmap = picture.asImageBitmap(),
                contentDescription = item.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
            state.done -> Text(
                text = "Can't preview this image",
                fontSize = 11.sp,
                color = OrbitColor.Muted,
            )
            else -> Text(
                text = "Loading…",
                fontSize = 12.sp,
                color = OrbitColor.Muted,
            )
        }
    }
}

@Composable
private fun BeamTextViewer(item: StoredBeam, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val file = remember(item.id) { BeamRepository.fileFor(context, item) }
    val preview by produceState<TextPreview?>(initialValue = null, item.id) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            BeamText.readTextPreview(file)
        }
    }
    OrbitCard(modifier = modifier.fillMaxWidth(), accent = orbitAccentColor()) {
        val loaded = preview
        if (loaded == null) {
            Text(
                text = "Loading text…",
                fontSize = 11.sp,
                color = OrbitColor.Muted,
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = loaded.text.ifEmpty { "(Empty file)" },
                    fontSize = 11.sp,
                    color = OrbitColor.Text,
                )
                if (loaded.truncated) {
                    Text(
                        text = "Preview trimmed to 24 KB",
                        fontSize = 10.sp,
                        color = OrbitColor.Muted,
                    )
                }
            }
        }
    }
}

@Composable
private fun BeamAudioPlayer(item: StoredBeam) {
    val context = LocalContext.current
    val source = remember(item.id, item.mediaUri) { BeamRepository.resolveAudioSource(context, item) }
    var playing by remember(item.id) { mutableStateOf(false) }
    var ready by remember(item.id) { mutableStateOf(false) }
    var position by remember(item.id) { mutableLongStateOf(0L) }
    var duration by remember(item.id) { mutableLongStateOf(0L) }
    var error by remember(item.id) { mutableStateOf<String?>(null) }

    val player = remember(item.id) { MediaPlayer() }
    DisposableEffect(item.id) {
        var active = true
        player.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build(),
        )
        player.setOnPreparedListener { mp ->
            if (!active) return@setOnPreparedListener
            duration = mp.duration.toLong().coerceAtLeast(0L)
            ready = true
        }
        player.setOnCompletionListener {
            if (!active) return@setOnCompletionListener
            playing = false
            position = 0L
        }
        player.setOnErrorListener { _, _, _ ->
            if (!active) return@setOnErrorListener true
            error = "Can't play this audio"
            playing = false
            ready = false
            true
        }
        runCatching {
            when (val current = source) {
                is BeamOpenSource.Media -> player.setDataSource(context, current.uri)
                is BeamOpenSource.PrivateFile -> player.setDataSource(current.file.absolutePath)
                BeamOpenSource.Missing -> error("This audio file is missing")
            }
            if (source !is BeamOpenSource.Missing) player.prepareAsync()
        }.onFailure {
            error = "Can't play this audio"
        }
        onDispose {
            active = false
            runCatching { player.release() }
        }
    }
    LaunchedEffect(playing) {
        while (playing) {
            position = runCatching { player.currentPosition.toLong() }.getOrDefault(0L)
            delay(400)
        }
    }

    OrbitCard(modifier = Modifier.fillMaxWidth(), accent = accentFor(item.kind)) {
        Text(
            text = "Audio",
            fontSize = 11.sp,
            color = OrbitColor.Muted,
        )
        Text(
            text = when {
                error != null -> error!!
                !ready -> "Loading audio…"
                else -> "${BeamText.durationLabel(position)} / ${BeamText.durationLabel(duration)}"
            },
            fontSize = 13.sp,
            color = if (error != null) OrbitColor.Error else OrbitColor.Text,
        )
        val total = duration.coerceAtLeast(1L)
        val fraction = (position.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        Spacer(Modifier.height(6.dp))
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
        Spacer(Modifier.height(7.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            OrbitActionChip(
                label = "-10s",
                accent = accentFor(item.kind),
                enabled = ready && error == null,
                onClick = {
                    val target = (position - 10_000L).coerceAtLeast(0L).toInt()
                    runCatching {
                        player.seekTo(target)
                        position = target.toLong()
                    }
                },
            )
            OrbitActionChip(
                label = if (playing) "Pause" else "Play",
                glyph = OrbitGlyph.PlayPause,
                selected = playing,
                accent = accentFor(item.kind),
                enabled = ready && error == null,
                onClick = {
                    runCatching {
                        if (player.isPlaying) {
                            player.pause()
                            playing = false
                        } else {
                            if (duration > 0 && player.currentPosition >= duration - 80) {
                                player.seekTo(0)
                                position = 0L
                            }
                            player.start()
                            playing = true
                        }
                    }.onFailure {
                        error = "Can't play this audio"
                        playing = false
                    }
                },
                modifier = Modifier.weight(1f),
            )
            OrbitActionChip(
                label = "+10s",
                accent = accentFor(item.kind),
                enabled = ready && error == null,
                onClick = {
                    val cap = if (duration > 0L) duration else position + 10_000L
                    val target = (position + 10_000L).coerceAtMost(cap).toInt()
                    runCatching {
                        player.seekTo(target)
                        position = target.toLong()
                    }
                },
            )
        }
    }
}

@Composable
private fun BeamFileDetails(
    item: StoredBeam,
    install: BeamInstallState?,
    canInstall: Boolean,
    modifier: Modifier = Modifier,
    onInstall: () -> Unit,
) {
    val context = LocalContext.current
    val apkInfo by produceState<ApkDetails?>(initialValue = null, item.id, install?.phase) {
        if (item.kind == BeamKind.APK) {
            value = BeamInstaller.inspectApk(context, item)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
    ) {
        OrbitCard(modifier = Modifier.fillMaxWidth(), accent = accentFor(item.kind)) {
            val details = apkInfo
            Text(
                text = when {
                    item.kind != BeamKind.APK -> "File"
                    details?.appName != null -> details.appName
                    else -> "Android app package"
                },
                fontSize = 12.sp,
                color = OrbitColor.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.kind == BeamKind.APK && details != null) {
                if (!details.valid) {
                    Text(
                        text = "Invalid or incompatible APK",
                        fontSize = 10.sp,
                        color = OrbitColor.Error,
                    )
                } else {
                    val ver = details.versionName?.let { "v$it · " }.orEmpty()
                    Text(
                        text = "$ver${details.packageName.orEmpty()}",
                        fontSize = 10.sp,
                        color = OrbitColor.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (details.installedVersion != null) {
                        Text(
                            text = "Installed on watch (${details.installedVersion})",
                            fontSize = 10.sp,
                            color = OrbitColor.Good,
                        )
                    }
                }
            } else {
                Text(
                    text = item.mime,
                    fontSize = 11.sp,
                    color = OrbitColor.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = BeamText.sizeLabel(item.sizeBytes),
                fontSize = 11.sp,
                color = OrbitColor.Muted,
            )
            if (install?.id == item.id) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = installLabel(install),
                    fontSize = 10.sp,
                    color = when (install.phase) {
                        InstallPhase.INSTALLED -> OrbitColor.Good
                        InstallPhase.FAILED -> OrbitColor.Error
                        InstallPhase.NEEDS_PERMISSION -> OrbitColor.Warn
                        InstallPhase.INSTALLING -> orbitAccentColor()
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.kind == BeamKind.APK) {
                Spacer(Modifier.height(7.dp))
                val alreadyInstalled = details?.installedVersion != null ||
                    install?.phase == InstallPhase.INSTALLED
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OrbitActionChip(
                        label = when {
                            !canInstall -> "Allow installs"
                            alreadyInstalled -> "Reinstall"
                            else -> "Install"
                        },
                        glyph = OrbitGlyph.Download,
                        selected = canInstall,
                        enabled = details?.valid != false,
                        accent = OrbitColor.Warn,
                        onClick = onInstall,
                        modifier = Modifier.weight(1f),
                    )
                    val pkg = details?.packageName
                    if (details?.launchable == true && pkg != null) {
                        OrbitActionChip(
                            label = "Open",
                            glyph = OrbitGlyph.Apps,
                            accent = OrbitColor.Good,
                            onClick = {
                                if (!BeamInstaller.launchApp(context, pkg)) {
                                    BeamRepository.setNotice("Could not launch app")
                                }
                            },
                        )
                    }
                }
                Text(
                    text = if (canInstall) {
                        "The watch asks before installing."
                    } else {
                        "Orbit needs permission to install apps on this watch."
                    },
                    fontSize = 10.sp,
                    color = OrbitColor.Muted,
                )
            }
        }
    }
}

private fun installLabel(state: BeamInstallState): String = when (state.phase) {
    InstallPhase.INSTALLING -> "Installing…"
    InstallPhase.NEEDS_PERMISSION -> "Allow app installs for Orbit, then tap Install"
    InstallPhase.INSTALLED -> "Installed"
    InstallPhase.FAILED -> state.message?.takeIf { it.isNotBlank() } ?: "Install failed"
}

@Composable
private fun accentFor(kind: BeamKind): Color = when (kind) {
    BeamKind.IMAGE -> OrbitColor.Good
    BeamKind.AUDIO -> orbitAccentColor()
    BeamKind.APK -> OrbitColor.Warn
    BeamKind.FILE -> OrbitColor.Muted
}
