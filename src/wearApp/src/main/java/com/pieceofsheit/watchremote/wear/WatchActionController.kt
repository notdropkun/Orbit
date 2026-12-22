package com.pieceofsheit.watchremote.wear

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.pieceofsheit.watchremote.shared.ControllerGrant
import com.pieceofsheit.watchremote.shared.OrbitCue
import com.pieceofsheit.watchremote.shared.OrbitSoundEngine
import com.pieceofsheit.watchremote.shared.RemoteCommand
import com.pieceofsheit.watchremote.shared.StepType
import com.pieceofsheit.watchremote.shared.WatchActionRateLimiter
import com.pieceofsheit.watchremote.shared.WatchActionRequest
import com.pieceofsheit.watchremote.shared.WatchActionResponse
import com.pieceofsheit.watchremote.shared.WatchActionRules
import com.pieceofsheit.watchremote.shared.WatchActionType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Executes the fixed, approved set of controller -> watch actions (Part 4A).
 *
 * Every controller must be approved on the watch first; unknown controllers are
 * parked as pending requests. Approved controllers share a small per-minute rate
 * limit. Nothing outside [WatchActionType] can run.
 */
object WatchActionController {
    private const val PREFS = "orbit_watch_actions"
    private const val KEY_GRANTS = "grants"
    private const val KEY_PENDING = "pending"
    private const val KEY_PENDING_NODES = "pending_nodes"
    private const val KEY_NOTES = "notes"
    private const val MAX_PENDING = 20
    private const val MAX_NOTES = 30
    private const val RING_DURATION_MS = 15_000L
    const val PC_LAN_NODE = "lan-pc"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val limiter = WatchActionRateLimiter()
    private val lock = Any()

    @Volatile
    private var loaded = false

    private var ringJob: Job? = null
    private var timerJob: Job? = null
    private var vibrator: Vibrator? = null

    private val _requestedScreen = MutableStateFlow<OrbitScreen?>(null)
    val requestedScreen: StateFlow<OrbitScreen?> = _requestedScreen.asStateFlow()

    private val _lastResponse = MutableStateFlow<WatchActionResponse?>(null)
    val lastResponse: StateFlow<WatchActionResponse?> = _lastResponse.asStateFlow()

    fun consumeScreen() {
        _requestedScreen.value = null
    }

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            WatchRepository.setGrants(readGrants(prefs.getString(KEY_GRANTS, null)))
            WatchRepository.setPendingActions(readPending(prefs.getString(KEY_PENDING, null)))
            loaded = true
        }
    }

    suspend fun handle(
        context: Context,
        request: WatchActionRequest,
        sourceNodeId: String = "phone",
    ): WatchActionResponse {
        ensureLoaded(context)
        val validation = WatchActionRules.validationError(request)
        if (validation != null) {
            return WatchActionResponse(request.id, request.action, ok = false, message = validation)
        }
        if (!limiter.allow(request.controllerId)) {
            return WatchActionResponse(
                request.id,
                request.action,
                ok = false,
                message = "Too many actions; try again shortly",
            )
        }
        val granted = WatchRepository.grants.value.any { it.controllerId == request.controllerId }
        if (!granted) {
            addPending(context, request, sourceNodeId)
            return WatchActionResponse(
                request.id,
                request.action,
                ok = false,
                message = "Waiting for watch approval",
                pendingApproval = true,
            )
        }
        return execute(context.applicationContext, request)
    }

    /** Runs an action initiated on the watch itself (no controller grant needed). */
    suspend fun runLocal(
        context: Context,
        action: String,
        value: Int? = null,
        payload: String? = null,
    ): WatchActionResponse {
        ensureLoaded(context)
        val request = WatchActionRequest.create("watch-local", "Watch", action, value, payload)
        val validation = WatchActionRules.validationError(request)
        if (validation != null) {
            return WatchActionResponse(request.id, request.action, ok = false, message = validation)
        }
        return execute(context.applicationContext, request)
    }

    fun approve(context: Context, controllerId: String, name: String? = null) {
        ensureLoaded(context)
        val app = context.applicationContext
        val toRun: List<Pair<WatchActionRequest, String?>> = synchronized(lock) {
            val previous = WatchRepository.grants.value
            val pending = WatchRepository.pendingActions.value
            val displayName = name?.takeIf { it.isNotBlank() }
                ?: pending.firstOrNull { it.controllerId == controllerId }?.controllerName
            val grant = ControllerGrant(
                controllerId = controllerId,
                name = displayName,
                grantedAt = System.currentTimeMillis(),
            )
            val nextGrants = previous.filterNot { it.controllerId == controllerId } + grant
            persistGrants(app, nextGrants)
            WatchRepository.setGrants(nextGrants)

            val mine = pending.filter { it.controllerId == controllerId }.take(3)
            val rest = pending.filterNot { it.controllerId == controllerId }
            persistPending(app, rest)
            WatchRepository.setPendingActions(rest)

            val nodes = readObject(app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PENDING_NODES, null))
            val runs = mine.map { request -> request to nodes.optString(request.id).takeIf { it.isNotBlank() } }
            nodes.keys().asSequence().filter { key -> mine.any { it.id == key } }.toList().forEach { nodes.remove(it) }
            persistNodes(app, nodes)
            runs
        }
        if (toRun.isEmpty()) return
        scope.launch {
            for ((request, nodeId) in toRun) {
                if (WatchActionRules.validationError(request) != null) continue
                val response = execute(app, request)
                when {
                    nodeId == PC_LAN_NODE -> WifiPcClient.sendWatchActionAck(response)
                    !nodeId.isNullOrBlank() -> WatchRemoteClient.sendActionAck(app, nodeId, response)
                }
            }
        }
    }

    fun deny(context: Context, controllerId: String) {
        ensureLoaded(context)
        val app = context.applicationContext
        synchronized(lock) {
            val pending = WatchRepository.pendingActions.value
            val removedIds = pending.filter { it.controllerId == controllerId }.map { it.id }
            val rest = pending.filterNot { it.controllerId == controllerId }
            persistPending(app, rest)
            WatchRepository.setPendingActions(rest)
            val nodes = readObject(app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PENDING_NODES, null))
            removedIds.forEach { nodes.remove(it) }
            persistNodes(app, nodes)
        }
    }

    fun revoke(context: Context, controllerId: String) {
        ensureLoaded(context)
        val app = context.applicationContext
        synchronized(lock) {
            val nextGrants = WatchRepository.grants.value.filterNot { it.controllerId == controllerId }
            persistGrants(app, nextGrants)
            WatchRepository.setGrants(nextGrants)
            limiter.clear(controllerId)
            val pending = WatchRepository.pendingActions.value
            val removedIds = pending.filter { it.controllerId == controllerId }.map { it.id }
            val rest = pending.filterNot { it.controllerId == controllerId }
            persistPending(app, rest)
            WatchRepository.setPendingActions(rest)
            val nodes = readObject(app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PENDING_NODES, null))
            removedIds.forEach { nodes.remove(it) }
            persistNodes(app, nodes)
        }
    }

    fun clearAll(context: Context) {
        ensureLoaded(context)
        val app = context.applicationContext
        synchronized(lock) {
            WatchRepository.grants.value.forEach { limiter.clear(it.controllerId) }
            WatchRepository.pendingActions.value.map { it.controllerId }.distinct().forEach { limiter.clear(it) }
            persistGrants(app, emptyList())
            persistPending(app, emptyList())
            persistNodes(app, JSONObject())
            WatchRepository.setGrants(emptyList())
            WatchRepository.setPendingActions(emptyList())
        }
    }

    fun stopRinging() {
        ringJob?.cancel()
        ringJob = null
        runCatching { vibrator?.cancel() }
        vibrator = null
        WatchRepository.setRinging(false)
    }

    private suspend fun execute(app: Context, request: WatchActionRequest): WatchActionResponse {
        val response = try {
            when (request.action) {
                WatchActionType.RING -> {
                    if (request.payload?.trim().equals("stop", ignoreCase = true)) {
                        stopRinging()
                        WatchActionResponse(request.id, request.action, true, "Stopped ringing")
                    } else {
                        startRinging(app)
                        WatchActionResponse(request.id, request.action, true, "Ringing watch")
                    }
                }

                WatchActionType.SEND_TEXT -> {
                    val text = request.payload.orEmpty().trim()
                    saveNote(app, text)
                    runCatching {
                        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Orbit", text))
                    }
                    WatchActionResponse(request.id, request.action, true, "Saved on watch", data = text)
                }

                WatchActionType.SET_TIMER -> {
                    val seconds = request.value?.toLong() ?: 0L
                    val label = request.payload?.trim()?.takeIf { it.isNotEmpty() }?.take(40)
                        ?: formatDuration(seconds)
                    startTimer(app, seconds, label)
                    WatchActionResponse(request.id, request.action, true, "Timer set for $label")
                }

                WatchActionType.OPEN_SCREEN -> {
                    val name = request.payload.orEmpty().trim().lowercase()
                    val screen = screenFor(name)
                    if (screen == null) {
                        WatchActionResponse(request.id, request.action, false, "Screen not available")
                    } else {
                        _requestedScreen.value = screen
                        WatchRepository.setNotice("Opening $name")
                        WatchActionResponse(request.id, request.action, true, "Opening $name")
                    }
                }

                WatchActionType.MUTE_CUES -> {
                    val current = OrbitSoundEngine.isEnabled(app)
                    val next = when (request.payload?.trim()?.lowercase()) {
                        "on" -> true
                        "off" -> false
                        else -> !current
                    }
                    OrbitSoundEngine.setEnabled(app, next)
                    WatchActionResponse(request.id, request.action, true, if (next) "Cues on" else "Cues muted")
                }

                WatchActionType.WATCH_MUTE -> WatchMuteController.execute(app, request)

                WatchActionType.CLEAN_RAM -> WatchMemoryCleaner.execute(app, request)

                WatchActionType.INSTALL_APK -> {
                    val id = request.payload?.trim().orEmpty()
                    val item = BeamRepository.find(app, id)
                    when {
                        item == null -> WatchActionResponse(
                            request.id,
                            request.action,
                            ok = false,
                            message = "APK not found on watch",
                        )
                        item.kind != com.pieceofsheit.watchremote.shared.BeamKind.APK ||
                            !item.name.endsWith(".apk", ignoreCase = true) -> WatchActionResponse(
                            request.id,
                            request.action,
                            ok = false,
                            message = "Not an APK",
                        )
                        else -> BeamInstaller.promptInstall(app, item).fold(
                            onSuccess = {
                                WatchActionResponse(
                                    request.id,
                                    request.action,
                                    ok = true,
                                    message = "Install prompt opened",
                                )
                            },
                            onFailure = { error ->
                                WatchActionResponse(
                                    request.id,
                                    request.action,
                                    ok = false,
                                    message = error.message?.takeIf { it.isNotBlank() } ?: "Install failed",
                                )
                            },
                        )
                    }
                }

                WatchActionType.MEDIA_CONTROL -> mediaControl(app, request)

                WatchActionType.GET_STATUS -> WatchActionResponse(
                    request.id,
                    request.action,
                    true,
                    "Watch status",
                    data = statusJson(app).toString(),
                )

                else -> WatchActionResponse(request.id, request.action, false, "Action not allowed")
            }
        } catch (_: Exception) {
            WatchActionResponse(request.id, request.action, false, "Action failed on watch")
        }
        _lastResponse.value = response
        if (response.ok && response.message != null) WatchRepository.setNotice(response.message)
        return response
    }

    private suspend fun mediaControl(app: Context, request: WatchActionRequest): WatchActionResponse {
        val command = request.payload.orEmpty().trim().lowercase()
        if (WatchMusicController.handleMedia(command)) {
            return WatchActionResponse(request.id, request.action, true, "Watch media ${command.replace('_', ' ')}")
        }
        val mapped = when (command) {
            "play_pause" -> StepType.MEDIA_PLAY_PAUSE
            "play" -> StepType.MEDIA_PLAY
            "pause" -> StepType.MEDIA_PAUSE
            "next" -> StepType.MEDIA_NEXT
            "prev" -> StepType.MEDIA_PREV
            else -> null
        }
        if (mapped == null) {
            return WatchActionResponse(request.id, request.action, false, "Media command not allowed")
        }
        val sent = WatchRemoteClient.send(app, RemoteCommand(mapped))
        return if (sent) {
            WatchActionResponse(request.id, request.action, true, "Media sent to phone")
        } else {
            WatchActionResponse(request.id, request.action, false, "Phone not reachable")
        }
    }

    private fun statusJson(app: Context): JSONObject = JSONObject().apply {
        WatchBatteryReader.read(app)?.let {
            put("battery", it.percent)
            put("charging", it.charging)
        }
        val phone = WatchRepository.phone.value
        val status = WatchRepository.status.value
        put("phonePaired", phone.paired)
        put("phoneConnected", phone.link == LinkState.Connected)
        put("phoneBattery", status?.batteryPercent ?: -1)
        status?.mediaTitle?.takeIf { it.isNotBlank() }?.let { put("mediaTitle", it) }
        put("mediaPlaying", status?.mediaPlaying == true)
        put("ringing", WatchRepository.ringing.value)
        WatchRepository.timerEndsAt.value?.let { put("timerEndsAt", it) }
        WatchRepository.timerLabel.value?.let { put("timerLabel", it) }
        OutgoingCommandQueue.transport.value?.let { put("transport", it.label) }
        put("pendingCommands", OutgoingCommandQueue.pending.value.size)
        put("pendingActions", WatchRepository.pendingActions.value.size)
        put("grantedControllers", WatchRepository.grants.value.size)
        put("soundEnabled", OrbitSoundEngine.isEnabled(app))
        put("watchMuted", WatchMuteController.isMuted(app))
        put("ramFreeMb", WatchMemoryCleaner.availableMb(app))
    }

    private fun screenFor(name: String): OrbitScreen? = when (name) {
        "hub" -> OrbitScreen.Hub
        "android" -> OrbitScreen.Android
        "windows" -> OrbitScreen.Windows
        "files" -> OrbitScreen.Files
        "settings" -> OrbitScreen.Settings
        "music" -> OrbitScreen.Music
        "voice" -> OrbitScreen.Android
        else -> null
    }

    private fun addPending(context: Context, request: WatchActionRequest, sourceNodeId: String) {
        val app = context.applicationContext
        synchronized(lock) {
            val current = WatchRepository.pendingActions.value.filterNot { it.id == request.id }
            val next = (current + request).takeLast(MAX_PENDING)
            persistPending(app, next)
            WatchRepository.setPendingActions(next)
            val nodes = readObject(app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PENDING_NODES, null))
            if (sourceNodeId.isNotBlank()) nodes.put(request.id, sourceNodeId)
            val validIds = next.mapTo(HashSet()) { it.id }
            nodes.keys().asSequence().filter { it !in validIds }.toList().forEach { nodes.remove(it) }
            persistNodes(app, nodes)
        }
        WatchRepository.setNotice("${request.controllerName ?: "Controller"} wants ${request.action.lowercase()}")
    }

    private fun startRinging(context: Context) {
        stopRinging()
        val vib = vibratorFor(context)
        vibrator = vib
        val pattern = longArrayOf(0, 600, 300, 600, 300)
        runCatching { vib?.vibrate(VibrationEffect.createWaveform(pattern, 0)) }
        WatchRepository.setRinging(true)
        WatchRepository.setNotice("Ringing")
        ringJob = scope.launch {
            delay(RING_DURATION_MS)
            stopRinging()
        }
    }

    fun cancelTimer() {
        timerJob?.cancel()
        timerJob = null
        WatchRepository.setTimer(null, null)
        WatchRepository.setNotice("Timer cleared")
    }

    private fun startTimer(context: Context, seconds: Long, label: String) {
        timerJob?.cancel()
        val endsAt = System.currentTimeMillis() + seconds * 1000L
        WatchRepository.setTimer(endsAt, label)
        WatchRepository.setNotice("Timer · $label")
        timerJob = scope.launch {
            delay(seconds * 1000L)
            WatchRepository.setTimer(null, null)
            WatchRepository.setNotice("Timer done · $label")
            runCatching {
                vibratorFor(context)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 350, 150, 350), -1))
            }
            OrbitSoundEngine.play(context, OrbitCue.DISCOVERED, 0.6f)
        }
    }

    private fun saveNote(context: Context, text: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val array = runCatching { JSONArray(prefs.getString(KEY_NOTES, "[]")) }.getOrNull() ?: JSONArray()
        val kept = mutableListOf<String>()
        kept.add(text.take(WatchActionRules.MAX_TEXT_CHARS))
        for (i in 0 until array.length()) {
            val existing = array.optString(i).trim()
            if (existing.isNotEmpty() && existing != kept.first()) kept.add(existing.take(WatchActionRules.MAX_TEXT_CHARS))
            if (kept.size >= MAX_NOTES) break
        }
        prefs.edit().putString(KEY_NOTES, JSONArray(kept).toString()).apply()
    }

    fun notes(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_NOTES, "[]")
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            array.optString(index).trim().takeIf { it.isNotEmpty() }
        }
    }

    private fun formatDuration(seconds: Long): String {
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val secs = seconds % 60
        return when {
            hours > 0 -> "${hours}h ${minutes}m"
            minutes > 0 -> if (secs > 0) "${minutes}m ${secs}s" else "${minutes}m"
            else -> "${secs}s"
        }
    }

    private fun vibratorFor(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

    private fun readGrants(raw: String?): List<ControllerGrant> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            ControllerGrant.fromJsonObject(array.optJSONObject(index))
        }
    }

    private fun persistGrants(context: Context, grants: List<ControllerGrant>) {
        val array = JSONArray().apply { grants.forEach { put(it.toJsonObject()) } }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_GRANTS, array.toString()).apply()
    }

    private fun readPending(raw: String?): List<WatchActionRequest> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let { WatchActionRequest.fromJson(it.toString()) }
        }
    }

    private fun persistPending(context: Context, pending: List<WatchActionRequest>) {
        val array = JSONArray().apply { pending.forEach { put(JSONObject(it.toJson())) } }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_PENDING, array.toString()).apply()
    }

    private fun readObject(raw: String?): JSONObject =
        runCatching { JSONObject(raw ?: "{}") }.getOrNull() ?: JSONObject()

    private fun persistNodes(context: Context, nodes: JSONObject) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_PENDING_NODES, nodes.toString()).apply()
    }
}
