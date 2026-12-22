package com.pieceofsheit.watchremote.wear

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import com.pieceofsheit.watchremote.shared.InstalledApp
import com.pieceofsheit.watchremote.shared.PhoneStatus
import com.pieceofsheit.watchremote.shared.Routine
import com.pieceofsheit.watchremote.shared.RoutineStep
import com.pieceofsheit.watchremote.shared.RoutineValidator
import com.pieceofsheit.watchremote.shared.StepType

@Composable
fun AndroidScreen(
    status: PhoneStatus?,
    routines: List<Routine>,
    phoneApps: List<InstalledApp>,
    notice: String?,
    phone: DeviceState,
    fileCount: Int = 0,
    transport: PhoneTransport? = null,
    pendingCount: Int = 0,
    onOpenFiles: () -> Unit = {},
    onOpenActions: () -> Unit = {},
    onBack: () -> Unit,
    onSend: (String, Int?, String?, String?) -> Unit,
    onSaveRoutine: (Routine) -> Unit,
    onRefresh: () -> Unit,
    onPair: () -> Unit,
    onForget: () -> Unit,
) {
    val connected = phone.link == LinkState.Connected
    val dim = if (connected) 1f else 0.4f
    var appPickerMode by remember { mutableStateOf<AppPickerPurpose?>(null) }
    var editingRoutine by remember { mutableStateOf<Routine?>(null) }

    val activePicker = appPickerMode
    if (activePicker != null) {
        BackHandler { appPickerMode = null }
        PhoneAppPickerScreen(
            apps = phoneApps,
            connected = connected,
            onRefresh = onRefresh,
            onSelect = { app ->
                appPickerMode = null
                when (activePicker) {
                    AppPickerPurpose.Launch -> onSend(StepType.OPEN_APP, null, null, app.packageName)
                    is AppPickerPurpose.AddToRoutine -> activePicker.onPicked(app)
                }
            },
            onBack = { appPickerMode = null },
        )
        return
    }

    val activeRoutine = editingRoutine
    if (activeRoutine != null) {
        BackHandler { editingRoutine = null }
        WatchRoutineEditorScreen(
            routine = activeRoutine,
            phoneApps = phoneApps,
            onPickApp = { onPicked ->
                appPickerMode = AppPickerPurpose.AddToRoutine(onPicked)
            },
            onSave = { updated ->
                onSaveRoutine(updated)
                editingRoutine = null
            },
            onDelete = { id ->
                onSend(StepType.DELETE_ROUTINE, null, id, null)
                editingRoutine = null
            },
            onCancel = { editingRoutine = null },
        )
        return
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
                    title = "droid://phone",
                    link = phone.link,
                    accent = OrbitColor.Android,
                    onBack = onBack,
                )
            }

            item {
                val battery = status?.batteryPercent ?: -1
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (battery < 0) {
                            "BAT: --"
                        } else if (status?.batteryCharging == true) {
                            "BAT: $battery% [CHG]"
                        } else {
                            "BAT: $battery%"
                        },
                        fontFamily = FontFamily.Monospace,
                        color = OrbitColor.Muted,
                        fontSize = 10.sp,
                    )
                    if (phone.paired) {
                        val badge = buildString {
                            transport?.let { append("PHONE · ${it.label.uppercase()}") }
                            if (pendingCount > 0) {
                                if (isNotEmpty()) append(" · ")
                                append("$pendingCount queued")
                            }
                        }
                        if (badge.isNotEmpty()) {
                            Text(
                                text = badge,
                                fontFamily = FontFamily.Monospace,
                                color = if (pendingCount > 0) OrbitColor.Warn else OrbitColor.Muted,
                                fontSize = 9.sp,
                            )
                        }
                    }
                }
            }

            if (notice != null) {
                item {
                    OrbitCard(modifier = Modifier.fillMaxWidth(), accent = OrbitColor.Error) {
                        Text(text = notice, color = OrbitColor.Error, fontSize = 11.sp)
                    }
                }
            }

            if (!phone.paired) {
                item {
                    OrbitCard(modifier = Modifier.fillMaxWidth(), accent = OrbitColor.Android) {
                        Text(
                            text = "Pair phone",
                            style = MaterialTheme.typography.title3,
                            color = OrbitColor.Text,
                        )
                        Text(
                            text = "Keep the phone nearby and the Orbit phone app installed.",
                            color = OrbitColor.Muted,
                            fontSize = 11.sp,
                        )
                        OrbitActionChip(
                            label = "Pair phone",
                            selected = true,
                            accent = OrbitColor.Android,
                            onClick = onPair,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                return@ScalingLazyColumn
            }

            if (!connected) {
                item {
                    OrbitCard(modifier = Modifier.fillMaxWidth(), accent = OrbitColor.Error) {
                        Text("Phone offline", color = OrbitColor.Error, fontSize = 11.sp)
                        OrbitActionChip(
                            label = "Reconnect",
                            glyph = OrbitGlyph.Refresh,
                            accent = OrbitColor.Android,
                            onClick = onRefresh,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            item { SectionLabel("media") }
            status?.mediaTitle?.takeIf { it.isNotBlank() }?.let { title ->
                item {
                    OrbitCard(modifier = Modifier.fillMaxWidth().alpha(dim), accent = OrbitColor.Android) {
                        Text(
                            text = title,
                            color = OrbitColor.Text,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val artist = status.mediaArtist?.takeIf { it.isNotBlank() }
                        if (artist != null) {
                            Text(
                                text = artist,
                                color = OrbitColor.Muted,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val source = listOfNotNull(
                            status.mediaSource?.takeIf { it.isNotBlank() },
                            if (status.mediaPlaying) "Playing" else "Paused",
                        ).joinToString(" · ")
                        Text(
                            text = source,
                            color = OrbitColor.Muted,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().alpha(dim),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OrbitActionChip(
                        label = "",
                        glyph = OrbitGlyph.Prev,
                        accent = OrbitColor.Android,
                        onClick = { onSend(StepType.MEDIA_PREV, null, null, null) },
                        modifier = Modifier.weight(1f),
                    )
                    OrbitActionChip(
                        label = "",
                        glyph = OrbitGlyph.PlayPause,
                        accent = OrbitColor.Android,
                        onClick = { onSend(StepType.MEDIA_PLAY_PAUSE, null, null, null) },
                        modifier = Modifier.weight(1.3f),
                    )
                    OrbitActionChip(
                        label = "",
                        glyph = OrbitGlyph.Next,
                        accent = OrbitColor.Android,
                        onClick = { onSend(StepType.MEDIA_NEXT, null, null, null) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item { SectionLabel("device") }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().alpha(dim),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OrbitActionChip(
                        label = "Close",
                        glyph = OrbitGlyph.CloseAll,
                        accent = OrbitColor.Android,
                        onClick = { onSend(StepType.CLOSE_ALL_APPS, null, null, null) },
                        modifier = Modifier.weight(1f),
                    )
                    OrbitActionChip(
                        label = "Min",
                        glyph = OrbitGlyph.Minimize,
                        accent = OrbitColor.Android,
                        onClick = { onSend(StepType.MINIMIZE_ALL_APPS, null, null, null) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth().alpha(dim),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OrbitActionChip(
                        label = "Lock",
                        glyph = OrbitGlyph.Lock,
                        accent = OrbitColor.Android,
                        onClick = { onSend(StepType.LOCK_PHONE, null, null, null) },
                        modifier = Modifier.weight(1f),
                    )
                    OrbitActionChip(
                        label = "Wake",
                        accent = OrbitColor.Android,
                        onClick = { onSend(StepType.WAKE_PHONE, null, null, null) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item {
                OrbitActionChip(
                    label = "Open phone app",
                    glyph = OrbitGlyph.Apps,
                    accent = OrbitColor.Android,
                    onClick = {
                        if (connected && phoneApps.isEmpty()) onRefresh()
                        appPickerMode = AppPickerPurpose.Launch
                    },
                    modifier = Modifier.fillMaxWidth().alpha(dim),
                )
            }

            item {
                OrbitActionChip(
                    label = if (fileCount > 0) "Watch files ($fileCount)" else "Watch files",
                    glyph = OrbitGlyph.Download,
                    accent = OrbitColor.Android,
                    onClick = onOpenFiles,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item {
                OrbitActionChip(
                    label = if (pendingCount > 0) "Actions · $pendingCount pending" else "Actions & approvals",
                    glyph = OrbitGlyph.Record,
                    accent = OrbitColor.Android,
                    onClick = onOpenActions,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item { SectionLabel("volume & display") }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().alpha(dim),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OrbitActionChip(
                        label = "Vol -",
                        glyph = OrbitGlyph.VolumeDown,
                        accent = OrbitColor.Android,
                        onClick = { onSend(StepType.VOLUME_DOWN, null, null, null) },
                        modifier = Modifier.weight(1f),
                    )
                    OrbitActionChip(
                        label = "Mute",
                        glyph = OrbitGlyph.Mute,
                        accent = OrbitColor.Android,
                        onClick = { onSend(StepType.VOLUME_MUTE_TOGGLE, null, null, null) },
                        modifier = Modifier.weight(1f),
                    )
                    OrbitActionChip(
                        label = "Vol +",
                        glyph = OrbitGlyph.VolumeUp,
                        accent = OrbitColor.Android,
                        onClick = { onSend(StepType.VOLUME_UP, null, null, null) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().alpha(dim),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OrbitActionChip(
                        label = "Dim",
                        accent = OrbitColor.Android,
                        onClick = { onSend(StepType.BRIGHTNESS_SET, 20, null, null) },
                        modifier = Modifier.weight(1f),
                    )
                    OrbitActionChip(
                        label = "Mid",
                        accent = OrbitColor.Android,
                        onClick = { onSend(StepType.BRIGHTNESS_SET, 55, null, null) },
                        modifier = Modifier.weight(1f),
                    )
                    OrbitActionChip(
                        label = "Max",
                        accent = OrbitColor.Android,
                        onClick = { onSend(StepType.BRIGHTNESS_SET, 100, null, null) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item { SectionLabel("ringer & DND") }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().alpha(dim),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    RingerChip(
                        label = "Norm",
                        selected = status?.ringerMode == "normal",
                        modifier = Modifier.weight(1f),
                    ) { onSend(StepType.RINGER_NORMAL, null, null, null) }
                    RingerChip(
                        label = "Vib",
                        selected = status?.ringerMode == "vibrate",
                        modifier = Modifier.weight(1f),
                    ) { onSend(StepType.RINGER_VIBRATE, null, null, null) }
                    RingerChip(
                        label = "Mute",
                        selected = status?.ringerMode == "silent",
                        modifier = Modifier.weight(1f),
                    ) { onSend(StepType.RINGER_SILENT, null, null, null) }
                }
            }
            item {
                val dndOn = status?.dndOn == true
                OrbitActionChip(
                    label = if (dndOn) "Do Not Disturb: ON" else "Do Not Disturb: OFF",
                    selected = dndOn,
                    accent = OrbitColor.Android,
                    onClick = {
                        onSend(if (dndOn) StepType.DND_OFF else StepType.DND_ON, null, null, null)
                    },
                    modifier = Modifier.fillMaxWidth().alpha(dim),
                )
            }

            item {
                OrbitActionChip(
                    label = if (status?.torchOn == true) "Flashlight: ON" else "Flashlight: OFF",
                    glyph = OrbitGlyph.Flashlight,
                    selected = status?.torchOn == true,
                    accent = OrbitColor.Android,
                    onClick = { onSend(StepType.FLASHLIGHT_TOGGLE, null, null, null) },
                    modifier = Modifier.fillMaxWidth().alpha(dim),
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth().alpha(dim),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OrbitActionChip(
                        label = "Ring",
                        glyph = OrbitGlyph.Ring,
                        accent = OrbitColor.Android,
                        onClick = { onSend(StepType.FIND_PHONE_START, null, null, null) },
                        modifier = Modifier.weight(1f),
                    )
                    OrbitActionChip(
                        label = "Stop",
                        glyph = OrbitGlyph.Stop,
                        accent = OrbitColor.Android,
                        onClick = { onSend(StepType.FIND_PHONE_STOP, null, null, null) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item {
                OrbitCard(modifier = Modifier.fillMaxWidth().alpha(dim)) {
                    OrbitActionChip(
                        label = if (status?.recording == true) "Stop recording" else "Record macro",
                        glyph = if (status?.recording == true) OrbitGlyph.Stop else OrbitGlyph.Record,
                        danger = status?.recording == true,
                        accent = OrbitColor.Android,
                        onClick = {
                            onSend(
                                if (status?.recording == true) StepType.STOP_RECORD else StepType.START_RECORD,
                                null,
                                null,
                                null,
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (status?.recording == true) {
                        Text(
                            text = "REC · ${status.recordedSteps} steps",
                            fontFamily = FontFamily.Monospace,
                            color = OrbitColor.Android,
                            fontSize = 11.sp,
                        )
                    }
                }
            }

            item { SectionLabel("routines") }
            if (routines.isEmpty()) {
                item {
                    Text("No routines yet", color = OrbitColor.Muted, fontSize = 11.sp)
                }
            } else {
                routines.forEach { routine ->
                    item(key = routine.id) {
                        Row(
                            modifier = Modifier.fillMaxWidth().alpha(dim),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RoutineChip(
                                routine = routine,
                                modifier = Modifier.weight(1f),
                            ) { onSend(StepType.RUN_ROUTINE, null, routine.id, null) }
                            OrbitActionChip(
                                label = "",
                                glyph = OrbitGlyph.Edit,
                                accent = OrbitColor.Android,
                                onClick = { editingRoutine = routine },
                            )
                        }
                    }
                }
            }

            item {
                OrbitActionChip(
                    label = "Refresh",
                    glyph = OrbitGlyph.Refresh,
                    accent = OrbitColor.Android,
                    onClick = onRefresh,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (status != null && !status.notificationAccess) {
                item { PermissionWarning("Notification access is off on the phone") }
            }
            if (status != null && !status.dndAccess) {
                item { PermissionWarning("Do Not Disturb access is off on the phone") }
            }
            if (status != null && !status.cameraPermission) {
                item { PermissionWarning("Camera permission is off on the phone") }
            }

            item { SectionLabel("settings") }
            item {
                OrbitActionChip(
                    label = "Forget phone",
                    glyph = OrbitGlyph.Trash,
                    danger = true,
                    onClick = onForget,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private sealed interface AppPickerPurpose {
    data object Launch : AppPickerPurpose
    data class AddToRoutine(val onPicked: (InstalledApp) -> Unit) : AppPickerPurpose
}

@Composable
private fun PhoneAppPickerScreen(
    apps: List<InstalledApp>,
    connected: Boolean,
    onRefresh: () -> Unit,
    onSelect: (InstalledApp) -> Unit,
    onBack: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(apps, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) apps
        else apps.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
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
                    title = "phone://apps",
                    accent = OrbitColor.Android,
                    onBack = onBack,
                )
            }
            if (!connected) {
                item {
                    OrbitCard(modifier = Modifier.fillMaxWidth(), accent = OrbitColor.Error) {
                        Text(
                            text = "Phone disconnected",
                            color = OrbitColor.Error,
                            fontSize = 12.sp,
                        )
                        Text(
                            text = "Connect the phone to load launchable phone apps.",
                            color = OrbitColor.Muted,
                            fontSize = 11.sp,
                        )
                        OrbitActionChip(
                            label = "Retry",
                            glyph = OrbitGlyph.Refresh,
                            accent = OrbitColor.Android,
                            onClick = onRefresh,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            } else {
                item {
                    val shape = RoundedCornerShape(8.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(OrbitColor.Surface)
                            .border(1.dp, OrbitColor.SurfaceVariant, shape)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        if (query.isEmpty()) {
                            Text("Search phone apps…", color = OrbitColor.Muted, fontSize = 11.sp)
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = OrbitColor.Text, fontSize = 11.sp),
                            cursorBrush = SolidColor(OrbitColor.Android),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (filtered.isEmpty()) {
                    item {
                        Text(
                            text = if (apps.isEmpty()) "No apps loaded yet" else "No matching apps",
                            color = OrbitColor.Muted,
                            fontSize = 11.sp,
                        )
                    }
                } else {
                    items(filtered, key = { it.packageName }) { app ->
                        OrbitActionChip(
                            label = app.label,
                            onClick = { onSelect(app) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchRoutineEditorScreen(
    routine: Routine,
    phoneApps: List<InstalledApp>,
    onPickApp: ((InstalledApp) -> Unit) -> Unit,
    onSave: (Routine) -> Unit,
    onDelete: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var name by remember(routine.id) { mutableStateOf(routine.name) }
    val steps = remember(routine.id) { mutableStateListOf<RoutineStep>().apply { addAll(routine.steps) } }
    var error by remember { mutableStateOf<String?>(null) }

    fun describeStep(step: RoutineStep): String = when (step.type) {
        StepType.DELAY -> "Wait ${step.value ?: 1000} ms"
        StepType.OPEN_APP -> {
            val resolved = phoneApps.firstOrNull { it.packageName == step.text }?.label
                ?: step.label
                ?: step.text
                ?: "app"
            "Open $resolved"
        }
        StepType.OPEN_URL -> "Open ${step.text ?: "link"}"
        StepType.VOLUME_SET -> "Volume ${step.value ?: 50}%"
        StepType.BRIGHTNESS_SET -> "Brightness ${step.value ?: 50}%"
        StepType.VIBRATE -> "Vibrate ${step.value ?: 500} ms"
        StepType.ACCESSIBILITY_SET_TEXT -> "Type ${step.text ?: ""}"
        else -> step.type.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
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
                    title = "edit://routine",
                    accent = OrbitColor.Android,
                    onBack = onCancel,
                )
            }
            item {
                val shape = RoundedCornerShape(8.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(OrbitColor.Surface)
                        .border(1.dp, OrbitColor.SurfaceVariant, shape)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    BasicTextField(
                        value = name,
                        onValueChange = { name = it; error = null },
                        singleLine = true,
                        textStyle = TextStyle(color = OrbitColor.Text, fontSize = 12.sp),
                        cursorBrush = SolidColor(OrbitColor.Android),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (error != null) {
                item { Text(error!!, color = OrbitColor.Error, fontSize = 11.sp) }
            }
            if (steps.any { it.type == StepType.DELAY }) {
                item {
                    OrbitActionChip(
                        label = "Strip all waits",
                        onClick = { steps.removeAll { it.type == StepType.DELAY } },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            items(steps.size) { index ->
                val step = steps[index]
                OrbitCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "${index + 1}. ${describeStep(step)}",
                        color = OrbitColor.Text,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (step.type == StepType.DELAY) {
                            OrbitActionChip(
                                label = "500ms",
                                onClick = {
                                    steps[index] = step.copy(value = 500)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (index > 0) {
                            OrbitActionChip(
                                label = "Up",
                                onClick = {
                                    val moved = steps.removeAt(index)
                                    steps.add(index - 1, moved)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        OrbitActionChip(
                            label = "Del",
                            onClick = {
                                steps.removeAt(index)
                                error = null
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            item {
                OrbitActionChip(
                    label = "+ Open app",
                    onClick = {
                        onPickApp { app ->
                            steps.add(RoutineStep(StepType.OPEN_APP, text = app.packageName, label = app.label))
                            error = null
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                OrbitActionChip(
                    label = "Save",
                    selected = true,
                    accent = OrbitColor.Android,
                    onClick = {
                        val updated = routine.copy(name = name.trim(), steps = steps.toList())
                        val validation = RoutineValidator.validate(updated)
                        if (validation != null) {
                            error = validation
                        } else {
                            onSave(updated)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                OrbitActionChip(
                    label = "Delete routine",
                    glyph = OrbitGlyph.Trash,
                    danger = true,
                    onClick = { onDelete(routine.id) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun RingerChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    OrbitActionChip(
        label = label,
        selected = selected,
        accent = OrbitColor.Android,
        onClick = onClick,
        modifier = modifier,
    )
}

@Composable
private fun RoutineChip(
    routine: Routine,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    OrbitActionChip(
        label = routine.name,
        accent = OrbitColor.Android,
        onClick = onClick,
        modifier = modifier,
    )
}

@Composable
private fun PermissionWarning(text: String) {
    Text(text = text, color = OrbitColor.Warn, fontSize = 11.sp)
}
