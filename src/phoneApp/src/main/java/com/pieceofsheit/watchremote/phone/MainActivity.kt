package com.pieceofsheit.watchremote.phone

import android.Manifest
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial
import com.pieceofsheit.watchremote.shared.BeamKind
import com.pieceofsheit.watchremote.shared.DeviceInfo
import com.pieceofsheit.watchremote.shared.EcosystemSnapshot
import com.pieceofsheit.watchremote.shared.OrbitAccent
import com.pieceofsheit.watchremote.shared.OrbitCue
import com.pieceofsheit.watchremote.shared.OrbitSoundEngine
import com.pieceofsheit.watchremote.shared.OrbitThemeStore
import com.pieceofsheit.watchremote.shared.LinkSurface
import com.pieceofsheit.watchremote.shared.PowerPolicy
import com.pieceofsheit.watchremote.shared.Routine
import com.pieceofsheit.watchremote.shared.StepType
import com.pieceofsheit.watchremote.shared.WatchActionResponse
import com.pieceofsheit.watchremote.shared.WatchActionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    private lateinit var watchDot: View
    private lateinit var watchTitle: TextView
    private lateinit var watchDetail: TextView
    private lateinit var watchStatePill: TextView
    private lateinit var watchBatteryText: TextView
    private lateinit var phoneBatteryText: TextView
    private var permissionsView: View? = null

    private lateinit var homeScroll: ScrollView
    private lateinit var routinesScroll: ScrollView
    private lateinit var sendScroll: ScrollView
    private lateinit var settingsScroll: ScrollView
    private val navItems = mutableListOf<NavItem>()

    private lateinit var sendHistory: LinearLayout
    private lateinit var receivedHistory: LinearLayout
    private lateinit var sendWatchPill: TextView
    private var watchConnected: Boolean? = null
    private var watchActionStateText: TextView? = null
    private var watchActionsBusy = false
    private var watchAudioList: LinearLayout? = null

    private lateinit var routinePreview: LinearLayout
    private lateinit var routineCountText: TextView
    private lateinit var dashboardContainer: LinearLayout
    private lateinit var setupHealthTitle: TextView
    private lateinit var setupHealthDetail: TextView

    private lateinit var autoSwitch: SwitchMaterial
    private lateinit var batteryStatus: TextView
    private lateinit var batteryButton: MaterialButton
    private lateinit var appNotifStatus: TextView
    private lateinit var appNotifButton: MaterialButton

    private lateinit var accessibilityStatus: TextView
    private lateinit var accessibilityButton: MaterialButton
    private lateinit var notificationStatus: TextView
    private lateinit var notificationButton: MaterialButton
    private lateinit var dndStatus: TextView
    private lateinit var dndButton: MaterialButton
    private lateinit var cameraStatus: TextView
    private lateinit var cameraButton: MaterialButton
    private lateinit var settingsStatus: TextView
    private lateinit var settingsButton: MaterialButton

    private lateinit var routinesContainer: LinearLayout
    private var updatingSwitch = false

    private val routineStore by lazy { RoutineStore(this) }

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                toast("Camera permission is needed for the flashlight")
            }
            refreshPermissionUi()
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted && AutoStart.isEnabled(this)) {
                RemoteForegroundService.start(this)
            }
            if (!granted) {
                toast("Without notifications Android hides the background status")
            }
            refreshPermissionUi()
        }

    private val filePicker =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) sendUris(uris)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        UiColors.applyAccent(OrbitThemeStore.load(applicationContext))
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        val root = buildUi()
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        TorchController.ensureCallback(this)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                WatchBatteryStore.state.collect { refreshWatchBatteryUi() }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                BeamSender.transfers.collect { refreshSendHistory() }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                BeamReceiver.items.collect { refreshReceivedHistory() }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                EcosystemStore.snapshot.collect {
                    refreshDashboard()
                    refreshWatchAudioList()
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                WatchActionSender.lastResponse.collect { applyWatchActionResponse(it) }
            }
        }
        EcosystemStore.ensureLoaded(applicationContext)
        BeamSender.loadHistory(applicationContext)
        BeamReceiver.ensureLoaded(applicationContext)
        handleSendIntent(intent)
        if (AutoStart.isEnabled(this)) {
            RemoteForegroundService.start(this)
        }
        maybeAskAutoStart()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSendIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionUi()
        refreshRoutines()
        refreshWatchStatus()
        refreshPhoneBattery()
        refreshSetupHealth()
        refreshDashboard()
        AppScope.scope.launch {
            WearSync.pushRoutines(applicationContext)
            WearSync.requestWatchBattery(applicationContext)
        }
        startStatusPolling()
    }

    override fun onPause() {
        statusPollJob?.cancel()
        statusPollJob = null
        super.onPause()
    }

    private var statusPollJob: Job? = null

    /** Polls watch presence only while this screen is visible: 25 s connected, 60 s otherwise. */
    private fun startStatusPolling() {
        statusPollJob?.cancel()
        statusPollJob = lifecycleScope.launch {
            while (isActive) {
                val interval = PowerPolicy.pollIntervalMs(
                    LinkSurface.Android,
                    connected = watchConnected == true,
                ) ?: break
                delay(interval)
                if (isActive) refreshWatchStatus(silent = true)
            }
        }
    }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiColors.BACKGROUND)
        }
        val stack = FrameLayout(this)

        homeScroll = tabScroll { buildHome(it) }
        routinesScroll = tabScroll { buildRoutinesTab(it) }
        sendScroll = tabScroll { buildSendTab(it) }
        settingsScroll = tabScroll { buildSettingsTab(it) }

        stack.addView(
            homeScroll,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        stack.addView(
            routinesScroll,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        stack.addView(
            sendScroll,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        stack.addView(
            settingsScroll,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )

        root.addView(
            stack,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )
        root.addView(
            buildNav(),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        selectTab(0)
        return root
    }

    private fun tabScroll(build: (LinearLayout) -> Unit): ScrollView {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    ColorUtils.setAlphaComponent(UiColors.ACCENT, 22),
                    UiColors.BACKGROUND,
                    UiColors.BACKGROUND,
                ),
            )
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), dp(30))
        }
        scroll.addView(
            content,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        build(content)
        return scroll
    }

    private fun buildHome(content: LinearLayout) {
        content.addView(header())
        content.addView(searchEntry())
        content.addView(connectionCard())
        content.addView(setupHealthCard())

        content.addView(sectionTitle("Orbit"))
        dashboardContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(dashboardContainer)
        refreshDashboard()

        content.addView(sectionTitle("Quick actions"))
        content.addView(quickActionsGrid())

        content.addView(sectionTitle("Watch actions"))
        content.addView(watchActionsCard())

        val routinesHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
        }
        routinesHead.addView(
            sectionTitle("Routines"),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        routineCountText = mutedText("").apply {
            setPadding(0, 0, dp(6), dp(11))
        }
        routinesHead.addView(routineCountText)
        routinesHead.addView(textButton("See all") { openRoutines() })
        content.addView(routinesHead)

        routinePreview = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(routinePreview)
        refreshRoutinePreview()

        content.addView(mutedText(
            "Commands travel over the Wear OS data layer. Keep both apps installed " +
                "and the watch paired with this phone. Edit or record routines on the watch.",
        ).apply { setPadding(dp(4), dp(18), dp(4), 0) })
    }

    private fun buildRoutinesTab(content: LinearLayout) {
        content.addView(tabHeader(
            "Routines",
            "View and run routines. Edit or record them on your watch.",
        ))

        routinesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        content.addView(routinesContainer)
        refreshRoutines()

        content.addView(mutedText(
            "Routines live on the watch. Changes made on the watch sync here automatically, " +
                "and the watch keeps recording support for new routines.",
        ).apply { setPadding(dp(4), dp(12), dp(4), 0) })
    }

    private fun searchEntry(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = roundedPanel(UiColors.SURFACE, 14)
            setOnClickListener {
                OrbitSoundEngine.play(this@MainActivity, OrbitCue.INSPECT, 0.25f)
                showSearchPalette()
            }
        }
        row.addView(TextView(this).apply {
            text = "Search actions, routines and apps"
            textSize = 13.5f
            setTextColor(UiColors.MUTED)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = "⌕"
            textSize = 20f
            setTextColor(UiColors.ACCENT)
        })
        return row
    }

    private fun setupHealthCard(): View {
        val card = card()
        setupHealthTitle = TextView(this).apply {
            text = "Checking setup…"
            bold(16f)
        }
        card.addView(setupHealthTitle)
        setupHealthDetail = mutedText("").apply {
            setPadding(0, dp(4), 0, 0)
        }
        card.addView(setupHealthDetail)
        return card
    }

    private fun refreshSetupHealth() {
        if (!::setupHealthTitle.isInitialized) return
        val checks = listOf(
            "Accessibility" to AccessibilityAccess.isEnabled(this),
            "Notification access" to NotificationAccess.isGranted(this),
            "DND access" to DndAccess.isGranted(this),
            "Write settings" to Settings.System.canWrite(this),
            "Battery & watch" to (AutoStart.isIgnoringBatteryOptimizations(this) && watchConnected == true),
        )
        val ready = checks.count { it.second }
        val missing = checks.filterNot { it.second }.map { it.first }
        setupHealthTitle.text = "$ready of ${checks.size} ready"
        setupHealthTitle.setTextColor(if (ready == checks.size) UiColors.GOOD else UiColors.TEXT)
        setupHealthDetail.text = if (missing.isEmpty()) {
            "Orbit is fully set up on this phone."
        } else {
            "Still needed: ${missing.joinToString(", ")}."
        }
    }

    private fun refreshDashboard() {
        if (!::dashboardContainer.isInitialized) return
        dashboardContainer.removeAllViews()
        val snapshot = EcosystemStore.snapshot.value
        val batteryManager = getSystemService(BATTERY_SERVICE) as? BatteryManager
        val phoneBattery = batteryManager
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 0..100 }
        val phoneCharging = batteryManager?.isCharging == true
        val watchBattery = WatchBatteryStore.current(this)
        val watchInfo = snapshot?.watch ?: DeviceInfo(
            role = "watch",
            name = "Watch",
            paired = watchConnected == true,
            connected = watchConnected == true,
            batteryPercent = watchBattery?.percent,
            charging = watchBattery?.charging,
        )
        val phoneInfo = snapshot?.phone ?: DeviceInfo(
            role = "phone",
            name = Build.MODEL ?: "Phone",
            paired = true,
            connected = true,
            batteryPercent = phoneBattery,
            charging = phoneCharging,
        )
        dashboardContainer.addView(deviceRow(
            deviceCard("WATCH", watchInfo),
            deviceCard("PHONE", phoneInfo),
        ))
        dashboardContainer.addView(deviceRow(
            deviceCard("PC", snapshot?.pc),
            deviceCard("TV", snapshot?.tv),
        ))
        val current = snapshot?.watchNowPlaying ?: snapshot?.pcNowPlaying
        if (current != null) {
            val card = card()
            val header = rowHeader("NOW PLAYING", if (current?.playing == true) "Playing" else "Paused")
            card.addView(header)
            card.addView(TextView(this).apply {
                text = current?.title ?: ""
                bold(15f)
                setPadding(0, dp(4), 0, 0)
                setSingleLine(true)
                ellipsize = TextUtils.TruncateAt.END
            })
            val sub = listOfNotNull(
                current?.artist,
                current?.source?.replaceFirstChar { it.uppercase() },
            ).joinToString(" · ")
            if (sub.isNotBlank()) {
                card.addView(mutedText(sub).apply {
                    textSize = 11.5f
                    setPadding(0, dp(2), 0, 0)
                })
            }
            dashboardContainer.addView(card)
        }
    }

    private fun deviceRow(left: View, right: View): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(8))
        }
        row.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
            marginEnd = dp(4)
        })
        row.addView(right, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
            marginStart = dp(4)
        })
        return row
    }

    private fun deviceCard(role: String, info: DeviceInfo?): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(11), dp(12), dp(11))
            background = roundedPanel(UiColors.SURFACE, 14)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        val status = when {
            info == null -> "No snapshot" to UiColors.MUTED
            info.connected -> "Online" to UiColors.GOOD
            info.paired -> "Offline" to UiColors.WARN
            else -> "Not paired" to UiColors.MUTED
        }
        card.addView(rowHeader(role, status.first, status.second))
        card.addView(TextView(this).apply {
            text = info?.name?.takeIf { it.isNotBlank() } ?: role.lowercase().replaceFirstChar { it.uppercase() }
            bold(14f)
            setPadding(0, dp(5), 0, 0)
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.END
        })
        val details = buildList {
            info?.batteryPercent?.let { add("$it%${if (info.charging == true) " charging" else ""}") }
            info?.detail?.takeIf { it.isNotBlank() }?.let { add(it) }
            info?.freeBytes?.takeIf { it > 0 }?.let { add("${formatBytes(it)} free") }
            if (info?.lastSeen != null && info.connected) {
                add(WatchBatteryAge.label(System.currentTimeMillis() - info.lastSeen).let { "seen $it" })
            }
        }.joinToString(" · ")
        card.addView(mutedText(details.ifBlank { "Waiting for status" }).apply {
            textSize = 10.5f
            setPadding(0, dp(3), 0, 0)
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
        })
        return card
    }

    private fun rowHeader(label: String, value: String, valueColor: Int = UiColors.ACCENT): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(TextView(this).apply {
            text = label
            textSize = 9.5f
            letterSpacing = 0.08f
            setTextColor(UiColors.MUTED)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(statusPill(value, valueColor).apply { textSize = 9.5f })
        return row
    }

    private fun buildSendTab(content: LinearLayout) {
        content.addView(tabHeader("Send to Watch", "Photos, music, notes and more."))

        val destCard = card()
        val destRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val destText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        destText.addView(TextView(this).apply {
            text = "Watch delivery"
            bold(15f)
        })
        destText.addView(mutedText("Files land in Orbit on your watch.").apply {
            textSize = 11.5f
            setPadding(0, dp(2), 0, 0)
        })
        destRow.addView(destText)
        sendWatchPill = statusPill("Checking", UiColors.MUTED).apply {
            setOnClickListener {
                refreshWatchStatus()
                toast("Checking watch connection…")
            }
        }
        destRow.addView(sendWatchPill)
        destCard.addView(destRow)
        content.addView(destCard)
        refreshSendWatchUi()

        content.addView(sectionTitle("Choose what to send"))
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        grid.addView(actionRow(
            tileButton(R.drawable.ic_photo, "Photos") { pickFiles(arrayOf("image/*")) },
            tileButton(R.drawable.ic_music, "Music") { pickFiles(arrayOf("audio/*")) },
        ))
        grid.addView(actionRow(
            tileButton(R.drawable.ic_note, "Note") { showTextNoteDialog() },
            tileButton(R.drawable.ic_apps, "APK") {
                pickFiles(
                    arrayOf(
                        "application/vnd.android.package-archive",
                        "application/octet-stream",
                    ),
                )
            },
        ))
        grid.addView(actionRow(
            tileButton(R.drawable.ic_apps, "App") { showInstalledApkDialog() },
            tileButton(R.drawable.ic_apps, "Any file") { pickFiles(arrayOf("*/*")) },
        ))
        content.addView(grid)

        content.addView(sectionTitle("Music on watch"))
        watchAudioList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(watchAudioList)
        refreshWatchAudioList()

        val historyHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        historyHead.addView(
            sectionTitle("Transfers"),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        historyHead.addView(textButton("Clear finished") { clearFinishedTransfers() })
        content.addView(historyHead)
        sendHistory = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(sendHistory)
        refreshSendHistory()

        content.addView(sectionTitle("From watch"))
        receivedHistory = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(receivedHistory)
        refreshReceivedHistory()

        content.addView(mutedText(
            "Up to 100 MB per file. The phone streams the file over the Wear OS data " +
                "layer and the watch saves it in Orbit's private storage. Keep both apps " +
                "installed and the watch paired and nearby. You can also share a file to " +
                "Orbit from any app.",
        ).apply { setPadding(dp(4), dp(14), dp(4), 0) })
    }

    private fun showSearchPalette() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(6))
        }
        val search = textField("Search actions, routines, apps…")
        root.addView(search)
        val listWrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(listWrap) }
        root.addView(
            scroll,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(360)),
        )
        val dialog = AlertDialog.Builder(this)
            .setTitle("Orbit search")
            .setView(root)
            .setNegativeButton("Close", null)
            .create()

        var apps = emptyList<LaunchableApp>()
        fun paletteEntries(): List<Triple<String, String, () -> Unit>> {
            val entries = mutableListOf<Triple<String, String, () -> Unit>>()
            fun action(title: String, type: String, value: Int? = null, text: String? = null) {
                entries += Triple(title, "Action", {
                    lifecycleScope.launch {
                        val result = PhoneCommandExecutor(this@MainActivity)
                            .executeStep(type, value, text)
                        toast(result.message)
                    }
                })
            }
            action("Volume up", StepType.VOLUME_UP)
            action("Volume down", StepType.VOLUME_DOWN)
            action("Silent", StepType.RINGER_SILENT)
            action("Vibrate", StepType.RINGER_VIBRATE)
            action("Normal ringer", StepType.RINGER_NORMAL)
            action("Flashlight", StepType.FLASHLIGHT_TOGGLE)
            action("Ring phone", StepType.FIND_PHONE_START)
            action("Stop ringing", StepType.FIND_PHONE_STOP)
            action("Lock phone", StepType.LOCK_PHONE)
            action("Minimize all", StepType.MINIMIZE_ALL_APPS)
            action("Close all apps", StepType.CLOSE_ALL_APPS)
            action("Media play/pause", StepType.MEDIA_PLAY_PAUSE)
            action("Media next", StepType.MEDIA_NEXT)
            action("Media previous", StepType.MEDIA_PREV)
            routineStore.load().forEach { routine ->
                entries += Triple(routine.name, "Routine · ${RoutineText.summary(this@MainActivity, routine)}", {
                    runRoutine(routine)
                })
            }
            apps.forEach { app ->
                action(app.label, StepType.OPEN_APP, text = app.packageName)
            }
            return entries
        }

        fun render(query: String) {
            listWrap.removeAllViews()
            val needle = query.trim().lowercase()
            val filtered = paletteEntries().filter { (title, subtitle, _) ->
                needle.isEmpty() ||
                    title.lowercase().contains(needle) ||
                    subtitle.lowercase().contains(needle)
            }.take(40)
            if (filtered.isEmpty()) {
                listWrap.addView(mutedText("No matches").apply {
                    setPadding(dp(2), dp(14), dp(2), dp(14))
                })
                return
            }
            filtered.forEach { (title, subtitle, run) ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    background = roundedPanel(UiColors.SURFACE_VARIANT, 12)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply { bottomMargin = dp(6) }
                    setOnClickListener {
                        dialog.dismiss()
                        run()
                    }
                }
                row.addView(TextView(this).apply {
                    text = title
                    bold(14f)
                    setSingleLine(true)
                    ellipsize = TextUtils.TruncateAt.END
                })
                row.addView(mutedText(subtitle).apply {
                    textSize = 11f
                    setSingleLine(true)
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dp(2), 0, 0)
                })
                listWrap.addView(row)
            }
        }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                render(s?.toString().orEmpty())
            }
        })
        render("")
        dialog.show()
        lifecycleScope.launch {
            apps = withContext(Dispatchers.IO) {
                InstalledApps.load(this@MainActivity)
            }
            if (dialog.isShowing) render(search.text?.toString().orEmpty())
        }
    }

    private fun pickFiles(mimes: Array<String>) {
        try {
            filePicker.launch(mimes)
        } catch (_: Exception) {
            toast("No file picker available")
        }
    }

    private fun sendUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        lifecycleScope.launch {
            val total = withContext(Dispatchers.IO) {
                uris.sumOf { uri ->
                    runCatching {
                        contentResolver.query(
                            uri,
                            arrayOf(OpenableColumns.SIZE),
                            null,
                            null,
                            null,
                        )?.use { cursor ->
                            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else 0L
                        } ?: 0L
                    }.getOrDefault(0L)
                }
            }
            val free = EcosystemStore.snapshot.value?.watch?.freeBytes ?: 0L
            if (free > 0 && total > 0 && total > free) {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Not enough room on the watch")
                    .setMessage(
                        "The selected files need ${formatBytes(total)}, but the watch reports " +
                            "${formatBytes(free)} free.",
                    )
                    .setPositiveButton("OK", null)
                    .show()
                return@launch
            }
            BeamSender.enqueue(this@MainActivity, uris)
            selectTab(1)
            toast(if (uris.size == 1) "Sending to watch…" else "Sending ${uris.size} files to watch…")
        }
    }

    private fun showInstalledApkDialog() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(8))
        }
        val search = textField("Search installed apps…")
        root.addView(search)
        val infoText = mutedText("Loading installed apps…").apply {
            textSize = 12f
            setPadding(dp(2), dp(10), dp(2), dp(8))
        }
        root.addView(infoText)
        val listWrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            addView(listWrap)
        }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(320)))

        val dialog = AlertDialog.Builder(this)
            .setTitle("Send installed app's APK")
            .setView(root)
            .setNegativeButton("Close", null)
            .create()

        var allEntries = emptyList<InstalledApkEntry>()
        fun render(query: String) {
            listWrap.removeAllViews()
            val filtered = InstalledApps.filterApks(allEntries, query)
            if (filtered.isEmpty()) {
                infoText.text = if (allEntries.isEmpty()) "No apps found" else "No matching apps"
                return
            }
            val singleCount = filtered.count { !it.isSplit }
            infoText.text = "$singleCount single-APK app${if (singleCount == 1) "" else "s"} ready to send"
            filtered.forEach { entry ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    background = roundedPanel(UiColors.SURFACE_VARIANT, 12)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply { bottomMargin = dp(6) }
                    alpha = if (entry.isSplit) 0.58f else 1f
                    setOnClickListener {
                        if (entry.isSplit) {
                            toast("${entry.label} is a split app bundle; pick a standalone .apk file instead")
                            return@setOnClickListener
                        }
                        dialog.dismiss()
                        BeamSender.enqueueInstalledApp(this@MainActivity, entry)
                        selectTab(1)
                        toast("Sending ${entry.label} APK to watch…")
                    }
                }
                val top = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                top.addView(
                    TextView(this).apply {
                        text = entry.label
                        bold(14f)
                        setSingleLine(true)
                        ellipsize = TextUtils.TruncateAt.END
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
                )
                top.addView(statusPill(
                    if (entry.isSplit) "Split APK" else formatBytes(entry.sizeBytes),
                    if (entry.isSplit) UiColors.WARN else UiColors.ACCENT,
                ).apply { textSize = 10f })
                row.addView(top)
                val ver = entry.versionName?.let { "v$it · " }.orEmpty()
                row.addView(mutedText("$ver${entry.packageName}").apply {
                    textSize = 11f
                    setSingleLine(true)
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dp(2), 0, 0)
                })
                listWrap.addView(row)
            }
        }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (allEntries.isNotEmpty()) render(s?.toString().orEmpty())
            }
        })

        dialog.show()
        lifecycleScope.launch {
            allEntries = withContext(Dispatchers.IO) {
                InstalledApps.loadApkEntries(this@MainActivity)
            }
            if (dialog.isShowing) {
                render(search.text?.toString().orEmpty())
            }
        }
    }

    private fun showTextNoteDialog(initialTitle: String? = null, initialBody: String? = null) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(6))
        }
        val titleField = textField("Title (optional)").apply {
            initialTitle?.trim()?.takeIf { it.isNotEmpty() }?.let { setText(it) }
        }
        val bodyField = textField("Type or paste text to read on your watch…", multiline = true).apply {
            initialBody?.let { setText(it) }
        }
        val pasteBtn = secondaryButton("Paste from clipboard") {
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
            if (clipText.isNullOrBlank()) {
                toast("Clipboard is empty")
            } else {
                bodyField.setText(clipText)
                bodyField.setSelection(clipText.length)
            }
        }
        root.addView(titleField)
        root.addView(
            bodyField,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(10) },
        )
        root.addView(
            pasteBtn,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(10) },
        )

        AlertDialog.Builder(this)
            .setTitle("Send note to watch")
            .setView(root)
            .setPositiveButton("Send") { _, _ ->
                val body = bodyField.text?.toString().orEmpty()
                if (body.isBlank()) {
                    toast("Enter some text first")
                    return@setPositiveButton
                }
                val title = titleField.text?.toString().orEmpty()
                BeamSender.enqueueTextNote(this, title, body)
                selectTab(1)
                toast("Sending note to watch…")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    @Suppress("DEPRECATION")
    private fun handleSendIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return
        val uris = mutableListOf<Uri>()
        if (action == Intent.ACTION_SEND) {
            intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { uris += it }
        } else {
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.let { uris += it }
        }
        if (uris.isEmpty()) {
            val clip = intent.clipData
            if (clip != null) {
                for (i in 0 until clip.itemCount) {
                    clip.getItemAt(i).uri?.let { uris += it }
                }
            }
        }
        val accepted = uris.filter { it.scheme == "content" || it.scheme == "file" }.distinct()
        if (accepted.isNotEmpty()) {
            intent.action = null
            sendUris(accepted)
            return
        }
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
        if (action == Intent.ACTION_SEND && sharedText != null) {
            val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
            intent.action = null
            selectTab(1)
            showTextNoteDialog(initialTitle = subject, initialBody = sharedText)
        }
    }

    private fun clearFinishedTransfers() {
        BeamSender.clearFinished(this)
        toast("Cleared finished transfers")
    }

    private fun refreshSendHistory() {
        if (!::sendHistory.isInitialized) return
        sendHistory.removeAllViews()
        val transfers = BeamSender.transfers.value
        if (transfers.isEmpty()) {
            val empty = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(14), dp(14), dp(14))
                background = roundedPanel(UiColors.SURFACE, 14)
            }
            empty.addView(TextView(this).apply {
                text = "Nothing sent yet"
                bold(14f)
            })
            empty.addView(mutedText(
                "Use the buttons above, or share a photo, song or APK to Orbit from another app.",
            ).apply {
                textSize = 11.5f
                setPadding(0, dp(3), 0, 0)
            })
            sendHistory.addView(empty)
            return
        }
        transfers.forEach { sendHistory.addView(sendRow(it)) }
    }

    private fun sendRow(transfer: BeamTransfer): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            setPadding(dp(12), dp(11), dp(12), dp(11))
            background = roundedPanel(UiColors.SURFACE, 14)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(8) }
        }
        row.addView(iconBadge(iconForKind(transfer.kind), tint = colorForKind(transfer.kind), sizeDp = 34))
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(
            TextView(this).apply {
                text = transfer.name
                textSize = 13.5f
                setTextColor(UiColors.TEXT)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setSingleLine(true)
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        val pillColor = when (transfer.status) {
            BeamStatus.SAVED -> UiColors.GOOD
            BeamStatus.FAILED -> UiColors.ERROR
            BeamStatus.SENT, BeamStatus.SENDING -> UiColors.ACCENT
            BeamStatus.QUEUED -> UiColors.MUTED
        }
        top.addView(statusPill(transfer.pillLabel(), pillColor).apply {
            textSize = 10.5f
            setPadding(dp(7), dp(3), dp(7), dp(3))
        })
        column.addView(top)
        val detail = if (transfer.sizeBytes > 0 && transfer.status != BeamStatus.SENDING) {
            "${transfer.detailLabel()} · ${formatBytes(transfer.sizeBytes)}"
        } else {
            transfer.detailLabel()
        }
        column.addView(mutedText(detail).apply {
            textSize = 11f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(3), 0, 0)
        })
        if (transfer.status == BeamStatus.SENDING ||
            (transfer.status == BeamStatus.QUEUED && transfer.sizeBytes > 0)
        ) {
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 1000
                progress = transfer.progressPermille()
                progressTintList = ColorStateList.valueOf(UiColors.ACCENT)
                progressBackgroundTintList = ColorStateList.valueOf(UiColors.SURFACE_VARIANT)
            }
            column.addView(
                bar,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(4),
                ).apply { topMargin = dp(7) },
            )
        }
        row.addView(
            column,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(11)
            },
        )
        if (transfer.status == BeamStatus.SAVED || transfer.status == BeamStatus.FAILED) {
            row.addView(
                iconButton(R.drawable.ic_delete, "Dismiss transfer") {
                    BeamSender.dismissTransfer(this@MainActivity, transfer.id)
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = dp(4) },
            )
        }
        return row
    }

    private fun refreshReceivedHistory() {
        if (!::receivedHistory.isInitialized) return
        receivedHistory.removeAllViews()
        val items = BeamReceiver.items.value
        if (items.isEmpty()) {
            val empty = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = roundedPanel(UiColors.SURFACE, 14)
            }
            empty.addView(mutedText(
                "Files you send from Orbit on the watch appear here.",
            ).apply { textSize = 11.5f })
            receivedHistory.addView(empty)
            return
        }
        items.forEach { item ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(11), dp(12), dp(11))
                background = roundedPanel(UiColors.SURFACE, 14)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(8) }
            }
            row.addView(iconBadge(iconForKind(item.kind), tint = colorForKind(item.kind), sizeDp = 34))
            val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            column.addView(TextView(this).apply {
                text = item.name
                textSize = 13.5f
                setTextColor(UiColors.TEXT)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setSingleLine(true)
                ellipsize = TextUtils.TruncateAt.END
            })
            column.addView(mutedText(
                "Saved from watch · ${formatBytes(item.sizeBytes)}",
            ).apply {
                textSize = 11f
                setPadding(0, dp(3), 0, 0)
            })
            row.addView(
                column,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(11)
                },
            )
            row.addView(
                iconButton(R.drawable.ic_delete, "Delete file from phone") {
                    BeamReceiver.dismiss(this@MainActivity, item.id)
                    refreshReceivedHistory()
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = dp(4) },
            )
            receivedHistory.addView(row)
        }
    }

    private fun iconForKind(kind: BeamKind): Int = when (kind) {
        BeamKind.IMAGE -> R.drawable.ic_photo
        BeamKind.AUDIO -> R.drawable.ic_music
        BeamKind.APK -> R.drawable.ic_apk
        BeamKind.FILE -> R.drawable.ic_file
    }

    private fun colorForKind(kind: BeamKind): Int = when (kind) {
        BeamKind.IMAGE -> UiColors.GOOD
        BeamKind.AUDIO -> UiColors.ACCENT
        BeamKind.APK -> UiColors.WARN
        BeamKind.FILE -> UiColors.MUTED
    }

    private fun refreshSendWatchUi() {
        if (!::sendWatchPill.isInitialized) return
        when (watchConnected) {
            true -> sendWatchPill.setPill("Connected", UiColors.GOOD)
            false -> sendWatchPill.setPill("Offline", UiColors.WARN)
            null -> sendWatchPill.setPill("Checking", UiColors.MUTED)
        }
    }

    private fun buildSettingsTab(content: LinearLayout) {
        content.addView(tabHeader("Settings", "Connection, sound, and system access."))

        val nameCard = card()
        val nameRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val nameCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        nameCol.addView(TextView(this).apply {
            text = "Phone name"
            bold(15f)
        })
        val nameValue = mutedText(PhoneIdentity.name(this)).apply {
            setPadding(0, dp(2), 0, 0)
        }
        phoneNameValue = nameValue
        nameCol.addView(nameValue)
        nameRow.addView(nameCol)
        nameRow.addView(textButton("Rename") { showRenamePhoneDialog() })
        nameCard.addView(nameRow)
        content.addView(nameCard)

        content.addView(backgroundCard())

        val permissionsTitle = sectionTitle("Permissions")
        content.addView(permissionsTitle)
        permissionsView = permissionsTitle
        content.addView(permissionsCard())
        content.addView(mutedText(
            "Media controls need notification access. Silent and DND steps need " +
                "Do Not Disturb access. Brightness steps need modify-system-settings access.",
        ).apply { setPadding(dp(4), dp(8), dp(4), 0) })
    }

    private var phoneNameValue: TextView? = null

    private fun showRenamePhoneDialog() {
        val field = EditText(this).apply {
            setText(PhoneIdentity.name(this@MainActivity))
            setSelection(text.length)
            setSingleLine(true)
            hint = "Phone name"
            setTextColor(UiColors.TEXT)
            setHintTextColor(UiColors.MUTED)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = roundedPanel(UiColors.SURFACE_VARIANT, 12)
        }
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(4))
            addView(field)
        }
        AlertDialog.Builder(this)
            .setTitle("Rename phone")
            .setView(wrap)
            .setPositiveButton("Save") { _, _ ->
                if (PhoneIdentity.rename(this@MainActivity, field.text?.toString())) {
                    phoneNameValue?.text = PhoneIdentity.name(this@MainActivity)
                    AppScope.scope.launch { WearSync.pushStatus(applicationContext) }
                    refreshWatchStatus()
                    toast("Phone renamed")
                } else {
                    toast("Enter a name up to 32 characters")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun tabHeader(
        title: String,
        subtitle: String,
        actionLabel: String? = null,
        action: (() -> Unit)? = null,
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(14), 0, dp(14))
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        column.addView(TextView(this).apply {
            text = title
            bold(28f)
            letterSpacing = -0.02f
        })
        column.addView(mutedText(subtitle).apply { setPadding(0, dp(3), 0, 0) })
        row.addView(column)
        if (actionLabel != null && action != null) {
            row.addView(
                primaryButton(actionLabel, action).apply {
                    minHeight = dp(42)
                    textSize = 13f
                    setPadding(dp(14), 0, dp(14), 0)
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = dp(10) },
            )
        }
        return row
    }

    private data class NavItem(
        val container: LinearLayout,
        val icon: ImageView,
        val label: TextView,
    )

    private fun buildNav(): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xF20A0B0EL.toInt())
        }
        wrap.addView(
            View(this).apply { setBackgroundColor(UiColors.OUTLINE) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)),
        )
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(6), dp(8), dp(8))
        }
        addNavItem(row, R.drawable.ic_orbit, "Home", 0)
        addNavItem(row, R.drawable.ic_send, "Send", 1)
        addNavItem(row, R.drawable.ic_settings, "Settings", 2)
        wrap.addView(row)
        return wrap
    }

    private fun addNavItem(parent: LinearLayout, iconRes: Int, label: String, index: Int) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(6), dp(6), dp(6))
            setOnClickListener {
                OrbitSoundEngine.play(this@MainActivity, OrbitCue.TAP, 0.2f)
                selectTab(index)
            }
        }
        val icon = ImageView(this).apply {
            setImageResource(iconRes)
            setColorFilter(UiColors.MUTED)
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
        }
        val text = TextView(this).apply {
            this.text = label
            textSize = 9.5f
            letterSpacing = 0.03f
            setTextColor(UiColors.MUTED)
            gravity = Gravity.CENTER
            setPadding(0, dp(3), 0, 0)
        }
        container.addView(icon)
        container.addView(text)
        parent.addView(
            container,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            },
        )
        navItems.add(NavItem(container, icon, text))
    }

    /** Routines live in a sub-screen opened from Home, not in the bottom bar. */
    private fun openRoutines() {
        homeScroll.isVisible = false
        sendScroll.isVisible = false
        settingsScroll.isVisible = false
        routinesScroll.isVisible = true
        navItems.forEachIndexed { i, item ->
            val selected = i == 0
            item.container.background = if (selected) {
                roundedPanel(ColorUtils.setAlphaComponent(UiColors.ACCENT, 24), 12, null)
            } else {
                null
            }
            item.icon.setColorFilter(if (selected) UiColors.ACCENT else UiColors.MUTED)
            item.label.setTextColor(if (selected) UiColors.ACCENT else UiColors.MUTED)
            item.label.setTypeface(
                item.label.typeface,
                if (selected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL,
            )
        }
        routinesScroll.scrollTo(0, 0)
    }

    private fun selectTab(index: Int) {
        if (navItems.size != 3) return
        routinesScroll.isVisible = false
        val scrolls = listOf(homeScroll, sendScroll, settingsScroll)
        scrolls.forEachIndexed { i, scroll ->
            scroll.isVisible = i == index
        }
        navItems.forEachIndexed { i, item ->
            val selected = i == index
            item.container.background = if (selected) {
                roundedPanel(ColorUtils.setAlphaComponent(UiColors.ACCENT, 24), 12, null)
            } else {
                null
            }
            item.icon.setColorFilter(if (selected) UiColors.ACCENT else UiColors.MUTED)
            item.label.setTextColor(if (selected) UiColors.ACCENT else UiColors.MUTED)
            item.label.setTypeface(
                item.label.typeface,
                if (selected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL,
            )
        }
    }

    private fun header(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(18))
        }
        row.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_orbit)
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                marginEnd = dp(12)
            }
        })
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f,
            )
        }
        column.addView(TextView(this).apply {
            text = "Orbit"
            bold(30f)
            letterSpacing = -0.02f
        })
        column.addView(mutedText("Your watch, in command.").apply {
            textSize = 12.5f
            setPadding(0, dp(2), 0, 0)
        })
        row.addView(column)
        row.addView(iconButton(R.drawable.ic_settings, "Settings") { selectTab(2) })
        return row
    }

    private fun connectionCard(): View {
        val card = heroCard()

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        watchDot = statusDot(UiColors.MUTED).apply {
            layoutParams = LinearLayout.LayoutParams(dp(9), dp(9)).apply {
                marginEnd = dp(8)
            }
        }
        top.addView(watchDot)
        top.addView(
            TextView(this).apply {
                text = "NOW CONTROLLING"
                textSize = 9.5f
                letterSpacing = 0.14f
                setTextColor(ColorUtils.setAlphaComponent(UiColors.TEXT, 200))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        watchStatePill = statusPill("Checking", UiColors.MUTED)
        top.addView(watchStatePill)
        card.addView(top)

        watchTitle = TextView(this).apply {
            text = "Checking…"
            bold(21f)
            letterSpacing = -0.01f
            setPadding(0, dp(9), 0, 0)
        }
        card.addView(watchTitle)
        watchDetail = mutedText("Looking for your watch").apply {
            textSize = 12.5f
            setPadding(0, dp(3), 0, 0)
        }
        card.addView(watchDetail)
        watchBatteryText = mutedText("Watch battery unknown").apply {
            textSize = 11.5f
            setPadding(0, dp(9), 0, 0)
        }
        phoneBatteryText = mutedText("Phone battery unknown").apply {
            textSize = 11.5f
            setPadding(0, dp(2), 0, 0)
        }
        card.addView(watchBatteryText)
        card.addView(phoneBatteryText)

        val transport = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(14), 0, 0)
        }
        val prev = transportButton(R.drawable.ic_previous, "Prev", false) {
            runStep(StepType.MEDIA_PREV)
        }
        val play = transportButton(R.drawable.ic_play_pause, "Play", true) {
            runStep(StepType.MEDIA_PLAY_PAUSE)
        }
        val next = transportButton(R.drawable.ic_next, "Next", false) {
            runStep(StepType.MEDIA_NEXT)
        }
        transport.addView(prev, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        transport.addView(
            play,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(8)
            },
        )
        transport.addView(
            next,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(8)
            },
        )
        card.addView(transport)

        refreshPhoneBattery()
        return card
    }

    private fun transportButton(
        iconRes: Int,
        label: String,
        primary: Boolean,
        onClick: () -> Unit,
    ): MaterialButton = MaterialButton(this).apply {
        text = label
        isAllCaps = false
        textSize = 11.5f
        setTextColor(if (primary) UiColors.ACCENT_INK else UiColors.TEXT)
        setIconResource(iconRes)
        iconSize = dp(15)
        iconTint = android.content.res.ColorStateList.valueOf(
            if (primary) UiColors.ACCENT_INK else UiColors.ACCENT,
        )
        iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
        iconPadding = dp(5)
        backgroundTintList = android.content.res.ColorStateList.valueOf(
            if (primary) UiColors.ACCENT else UiColors.SURFACE_VARIANT,
        )
        strokeWidth = dp(1)
        strokeColor = android.content.res.ColorStateList.valueOf(
            if (primary) android.graphics.Color.TRANSPARENT else UiColors.OUTLINE,
        )
        cornerRadius = dp(13)
        insetTop = 0
        insetBottom = 0
        minHeight = dp(44)
        setPadding(dp(6), 0, dp(6), 0)
        setOnClickListener {
            OrbitSoundEngine.play(this@MainActivity, OrbitCue.TAP, 0.24f)
            onClick()
        }
    }

    private fun watchActionsCard(): View {
        val card = card()
        card.addView(actionRow(
            tileButton(R.drawable.ic_ring, "Ring watch") {
                sendWatchAction(WatchActionType.RING)
            },
            tileButton(R.drawable.ic_refresh, "Watch status") {
                sendWatchAction(WatchActionType.GET_STATUS)
            },
        ))
        card.addView(actionRow(
            tileButton(R.drawable.ic_volume_down, "Mute watch") {
                sendWatchAction(WatchActionType.WATCH_MUTE, payload = "toggle")
            },
            tileButton(R.drawable.ic_music, "Open music") {
                sendWatchAction(WatchActionType.OPEN_SCREEN, payload = "music")
            },
        ))
        card.addView(actionRow(
            tileButton(R.drawable.ic_refresh, "Clean watch RAM") {
                sendWatchAction(WatchActionType.CLEAN_RAM)
            },
            tileButton(R.drawable.ic_stop, "Stop ring") {
                sendWatchAction(WatchActionType.RING, payload = "stop")
            },
        ))
        watchActionStateText = mutedText(
            "Approve this phone on the watch once under Settings, Controller access.",
        ).apply {
            textSize = 11f
            setPadding(dp(2), 0, dp(2), dp(2))
        }
        card.addView(watchActionStateText)
        return card
    }

    private fun sendWatchAction(action: String, value: Int? = null, payload: String? = null) {
        if (watchActionsBusy) return
        watchActionsBusy = true
        watchActionStateText?.text = "Sending to the watch…"
        watchActionStateText?.setTextColor(UiColors.MUTED)
        lifecycleScope.launch {
            val sent = WatchActionSender.send(this@MainActivity, action, value, payload)
            watchActionsBusy = false
            if (!sent) applyWatchActionResponse(WatchActionSender.lastResponse.value)
        }
    }

    private fun applyWatchActionResponse(response: WatchActionResponse?) {
        val view = watchActionStateText ?: return
        response ?: return
        val data = response.data
        val (text, color) = when {
            response.pendingApproval ->
                "Approve this phone on the watch: Settings, Controller access." to UiColors.WARN
            response.ok && response.action == WatchActionType.GET_STATUS && data != null ->
                formatWatchStatus(data) to UiColors.ACCENT
            response.ok -> (response.message ?: "Done") to UiColors.GOOD
            else -> (response.message ?: "The watch refused") to UiColors.ERROR
        }
        view.text = text
        view.setTextColor(color)
    }

    private fun formatWatchStatus(raw: String): String = runCatching {
        val obj = JSONObject(raw)
        val parts = mutableListOf<String>()
        if (obj.has("battery")) {
            parts += "${obj.optInt("battery")}%${if (obj.optBoolean("charging")) " charging" else ""}"
        }
        parts += if (obj.optBoolean("phoneConnected")) "phone connected" else "phone offline"
        parts += if (obj.optBoolean("soundEnabled", true)) "cues on" else "cues muted"
        if (obj.optBoolean("watchMuted")) parts += "watch muted"
        if (obj.optBoolean("ringing")) parts += "ringing"
        if (obj.has("ramFreeMb")) parts += "${obj.optLong("ramFreeMb")} MB free RAM"
        if (obj.optBoolean("phonePaired")) parts += "paired"
        "Watch " + parts.joinToString(" · ")
    }.getOrDefault("Watch status received")

    private fun refreshWatchAudioList() {
        val container = watchAudioList ?: return
        container.removeAllViews()
        val audio = EcosystemStore.snapshot.value?.watchAudio.orEmpty()
        if (audio.isEmpty()) {
            container.addView(
                mutedText(
                    "No music saved on the watch yet. Send songs here, then play them from " +
                        "Music on the watch.",
                ).apply {
                    textSize = 11.5f
                    setPadding(dp(4), 0, dp(4), dp(8))
                },
            )
            return
        }
        val card = card()
        card.addView(rowHeader("AUDIO", "${audio.size} track${if (audio.size == 1) "" else "s"}"))
        audio.take(20).forEach { name ->
            card.addView(TextView(this).apply {
                text = name
                textSize = 12.5f
                setSingleLine(true)
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(4), 0, 0)
            })
        }
        if (audio.size > 20) {
            card.addView(mutedText("+ ${audio.size - 20} more").apply {
                textSize = 11f
                setPadding(0, dp(4), 0, 0)
            })
        }
        container.addView(card)
    }

    private fun quickActionsGrid(): View {
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        grid.addView(actionRow(
            tileButton(R.drawable.ic_volume_up, "Volume up") { runStep(StepType.VOLUME_UP) },
            tileButton(R.drawable.ic_volume_down, "Volume down") {
                runStep(StepType.VOLUME_DOWN)
            },
        ))
        grid.addView(actionRow(
            tileButton(R.drawable.ic_volume_down, "Silent") { runStep(StepType.RINGER_SILENT) },
            tileButton(R.drawable.ic_ring, "Vibrate") { runStep(StepType.RINGER_VIBRATE) },
        ))
        grid.addView(actionRow(
            tileButton(R.drawable.ic_flashlight, "Flashlight") {
                runStep(StepType.FLASHLIGHT_TOGGLE)
            },
            tileButton(R.drawable.ic_ring, "Ring phone") {
                runStep(StepType.FIND_PHONE_START)
            },
        ))
        grid.addView(actionRow(
            tileButton(R.drawable.ic_lock, "Lock") { runStep(StepType.LOCK_PHONE) },
            tileButton(R.drawable.ic_stop, "Stop ringing") {
                runStep(StepType.FIND_PHONE_STOP)
            },
        ))
        grid.addView(actionRow(
            tileButton(R.drawable.ic_volume_up, "Normal") { runStep(StepType.RINGER_NORMAL) },
            tileButton(R.drawable.ic_arrow_down, "Minimize all") {
                runStep(StepType.MINIMIZE_ALL_APPS)
            },
        ))
        grid.addView(actionRow(
            tileButton(R.drawable.ic_delete, "Close all") { runStep(StepType.CLOSE_ALL_APPS) },
        ))
        return grid
    }

    private fun actionRow(vararg views: View): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(12))
        }
        views.forEachIndexed { index, view ->
            row.addView(view, LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f,
            ).apply {
                if (index > 0) marginStart = dp(6)
                if (index < views.lastIndex) marginEnd = dp(6)
            })
        }
        return row
    }

    private fun runStep(type: String) {
        lifecycleScope.launch {
            val result = PhoneCommandExecutor(this@MainActivity).executeStep(type)
            toast(result.message)
        }
    }

    private fun backgroundCard(): View {
        val card = card()

        val switchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(2))
        }
        val switchText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f,
            )
        }
        switchText.addView(TextView(this).apply {
            text = "Start with phone"
            bold(15f)
        })
        switchText.addView(mutedText("Starts after a reboot and stays ready."))
        switchRow.addView(switchText)

        autoSwitch = SwitchMaterial(this).apply {
            isChecked = AutoStart.isEnabled(this@MainActivity)
            applyOrbitSwitchTint()
            setOnCheckedChangeListener { _, checked ->
                if (updatingSwitch) return@setOnCheckedChangeListener
                AutoStart.setEnabled(this@MainActivity, checked)
                if (checked) {
                    requestNotificationPermissionIfNeeded()
                    toast("Watch Remote will start with your phone")
                }
                refreshPermissionUi()
            }
        }
        switchRow.addView(autoSwitch)
        card.addView(switchRow)

        card.addView(divider())
        val soundRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val soundText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f,
            )
        }
        soundText.addView(TextView(this).apply {
            text = "Technical sound effects"
            bold(15f)
        })
        soundText.addView(mutedText("Subtle audio feedback on actions and watch events."))
        soundRow.addView(soundText)
        soundRow.addView(SwitchMaterial(this).apply {
            isChecked = OrbitSoundEngine.isEnabled(this@MainActivity)
            applyOrbitSwitchTint()
            setOnCheckedChangeListener { _, checked ->
                OrbitSoundEngine.setEnabled(this@MainActivity, checked)
                if (checked) OrbitSoundEngine.play(this@MainActivity, OrbitCue.CONNECTED, 0.5f)
            }
        })
        card.addView(soundRow)

        card.addView(divider())
        val activeAccent = OrbitThemeStore.load(this)
        val accentBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        accentBlock.addView(TextView(this).apply {
            text = "Theme accent"
            bold(15f)
        })
        accentBlock.addView(mutedText("Obsidian base shared across Watch, Phone, and TV."))
        val pillsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(2))
        }
        OrbitAccent.entries.forEachIndexed { idx, choice ->
            val selected = choice == activeAccent
            val dot = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(choice.primaryArgb.toInt())
                setSize(dp(8), dp(8))
            }
            val pill = MaterialButton(this).apply {
                text = choice.label
                isAllCaps = false
                textSize = 12f
                setIcon(dot)
                iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
                iconPadding = dp(5)
                iconTint = android.content.res.ColorStateList.valueOf(
                    if (selected) choice.inkOnPrimaryArgb.toInt() else choice.primaryArgb.toInt(),
                )
                setTextColor(if (selected) choice.inkOnPrimaryArgb.toInt() else UiColors.TEXT)
                backgroundTintList = android.content.res.ColorStateList.valueOf(
                    if (selected) choice.primaryArgb.toInt() else UiColors.SURFACE_VARIANT,
                )
                strokeWidth = dp(1)
                strokeColor = android.content.res.ColorStateList.valueOf(
                    if (selected) choice.primaryArgb.toInt() else UiColors.OUTLINE,
                )
                cornerRadius = dp(12)
                insetTop = 0
                insetBottom = 0
                minHeight = dp(38)
                setPadding(dp(8), 0, dp(8), 0)
                setOnClickListener {
                    if (choice == activeAccent) return@setOnClickListener
                    OrbitThemeStore.save(this@MainActivity, choice)
                    UiColors.applyAccent(choice)
                    OrbitSoundEngine.play(this@MainActivity, OrbitCue.TOGGLE, 0.4f)
                    recreate()
                }
            }
            pillsRow.addView(
                pill,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) marginStart = dp(6)
                },
            )
        }
        accentBlock.addView(pillsRow)
        card.addView(accentBlock)

        card.addView(divider())
        val battery = addPermissionRow(
            card,
            "Battery optimization",
            "Unrestricted keeps background commands reliable.",
            "Allow",
        ) { AutoStart.requestIgnoreBatteryOptimizations(this) }
        batteryStatus = battery.first
        batteryButton = battery.second

        card.addView(divider())
        val notifications = addPermissionRow(
            card,
            "App notifications",
            "Shows the background service status.",
            "Allow",
        ) { requestNotificationPermissionIfNeeded() }
        appNotifStatus = notifications.first
        appNotifButton = notifications.second

        return card
    }

    private fun permissionsCard(): View {
        val card = card()

        val accessibility = addPermissionRow(
            card,
            "Accessibility",
            "Required for recording, replay and locking.",
            "Open",
        ) { AccessibilityAccess.openSettings(this) }
        accessibilityStatus = accessibility.first
        accessibilityButton = accessibility.second

        card.addView(divider())
        val notification = addPermissionRow(
            card,
            "Notification access",
            "Required for media play, pause and skip.",
            "Open",
        ) { NotificationAccess.openSettings(this) }
        notificationStatus = notification.first
        notificationButton = notification.second

        card.addView(divider())
        val dnd = addPermissionRow(
            card,
            "Do Not Disturb access",
            "Required for silent ringer and DND steps.",
            "Open",
        ) { DndAccess.openSettings(this) }
        dndStatus = dnd.first
        dndButton = dnd.second

        card.addView(divider())
        val camera = addPermissionRow(
            card,
            "Camera",
            "Required to toggle the flashlight.",
            "Grant",
        ) { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) }
        cameraStatus = camera.first
        cameraButton = camera.second

        card.addView(divider())
        val settings = addPermissionRow(
            card,
            "Modify system settings",
            "Required for brightness steps in routines.",
            "Open",
        ) { openWriteSettings() }
        settingsStatus = settings.first
        settingsButton = settings.second

        return card
    }

    private fun refreshRoutinePreview() {
        if (!::routinePreview.isInitialized) return
        routinePreview.removeAllViews()
        val routines = routineStore.load()
        routineCountText.text = if (routines.isEmpty()) {
            "None yet"
        } else {
            "${routines.size} saved"
        }
        if (routines.isEmpty()) {
            val empty = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(14), dp(14), dp(14))
                background = roundedPanel(UiColors.SURFACE, 14)
                setOnClickListener { openRoutines() }
            }
            empty.addView(TextView(this).apply {
                text = "No routines yet"
                bold(14f)
            })
            empty.addView(mutedText("Create or record routines on your watch; they sync here automatically.").apply {
                textSize = 11.5f
                setPadding(0, dp(3), 0, 0)
            })
            routinePreview.addView(empty)
            return
        }
        routines.take(3).forEach { routinePreview.addView(routinePreviewRow(it)) }
    }

    private fun routinePreviewRow(routine: Routine): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(11), dp(12), dp(11))
            background = roundedPanel(UiColors.SURFACE, 14)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(8) }
            setOnClickListener {
                OrbitSoundEngine.play(this@MainActivity, OrbitCue.TAP, 0.2f)
                openRoutines()
            }
        }
        row.addView(iconBadge(R.drawable.ic_play_pause, sizeDp = 34))
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(TextView(this).apply {
            text = routine.name
            textSize = 14f
            setTextColor(UiColors.TEXT)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.END
        })
        column.addView(mutedText(RoutineText.summary(this, routine)).apply {
            textSize = 11f
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(2), 0, 0)
        })
        row.addView(
            column,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(11)
            },
        )
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 19f
            setTextColor(UiColors.MUTED)
            setPadding(dp(8), 0, 0, 0)
        })
        return row
    }

    private fun addPermissionRow(
        parent: ViewGroup,
        title: String,
        description: String,
        actionLabel: String,
        action: () -> Unit,
    ): Pair<TextView, MaterialButton> {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        val textColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f,
            )
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(
            TextView(this).apply {
                text = title
                bold(15f)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        val status = TextView(this).apply { setPill("…", UiColors.MUTED) }
        titleRow.addView(status)
        textColumn.addView(titleRow)
        textColumn.addView(mutedText(description))
        row.addView(textColumn)

        val button = secondaryButton(actionLabel, action)
        row.addView(
            button,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(10) },
        )
        parent.addView(row)
        return status to button
    }

    private fun maybeAskAutoStart() {
        if (AutoStart.wasPrompted(this)) return
        AutoStart.markPrompted(this)
        if (AutoStart.isEnabled(this)) return

        AlertDialog.Builder(this)
            .setTitle("Start with your phone?")
            .setMessage(
                "Watch Remote can start automatically after a reboot and keep a small " +
                    "background service ready, so your watch can reach it without opening " +
                    "the app first. You can turn this off any time.",
            )
            .setPositiveButton("Enable") { _, _ -> enableAutoStart() }
            .setNegativeButton("Not now", null)
            .show()
    }

    private fun enableAutoStart() {
        AutoStart.setEnabled(this, true)
        updatingSwitch = true
        autoSwitch.isChecked = true
        updatingSwitch = false
        requestNotificationPermissionIfNeeded()
        refreshPermissionUi()
        toast("Watch Remote will start with your phone")
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun openWriteSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:$packageName"),
        )
        try {
            startActivity(intent)
        } catch (_: Exception) {
            toast("Open Settings > Apps > Watch Remote > Modify system settings")
        }
    }

    private fun refreshWatchStatus(silent: Boolean = false) {
        if (!silent) {
            watchConnected = null
            refreshSendWatchUi()
            watchTitle.text = "Checking…"
            watchTitle.setTextColor(UiColors.TEXT)
            watchDetail.text = "Looking for your watch"
            watchDot.setDotColor(UiColors.MUTED)
            watchStatePill.setPill("Checking", UiColors.MUTED)
            refreshWatchBatteryUi()
        }

        lifecycleScope.launch {
            val nodes = WearSync.watchNodes(this@MainActivity)
            watchConnected = nodes.isNotEmpty()
            refreshSendWatchUi()
            if (nodes.isEmpty()) {
                watchTitle.text = "Watch not connected"
                watchDot.setDotColor(UiColors.WARN)
                watchStatePill.setPill("Offline", UiColors.WARN)
                watchDetail.text = "Open the watch app and check pairing"
            } else {
                watchTitle.text = "Watch connected"
                watchDot.setDotColor(UiColors.GOOD)
                watchStatePill.setPill("Connected", UiColors.GOOD)
                watchDetail.text = nodes.joinToString { it.displayName }
            }
            refreshSetupHealth()
            refreshDashboard()
        }
    }

    private fun refreshWatchBatteryUi() {
        val entry = WatchBatteryStore.current(this)
        watchBatteryText.text = if (entry == null) {
            "Watch battery unknown"
        } else {
            val charging = if (entry.charging) " (charging)" else ""
            val age = WatchBatteryAge.label(System.currentTimeMillis() - entry.atMs)
            "Watch battery ${entry.percent}%$charging · $age"
        }
    }

    private fun refreshPhoneBattery() {
        if (!::phoneBatteryText.isInitialized) return
        val manager = getSystemService(BATTERY_SERVICE) as BatteryManager
        val percent = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        phoneBatteryText.text = if (percent <= 0) {
            "Phone battery unknown"
        } else {
            "Phone battery $percent%"
        }
    }

    private fun refreshPermissionUi() {
        updatingSwitch = true
        autoSwitch.isChecked = AutoStart.isEnabled(this)
        updatingSwitch = false

        val batteryOk = AutoStart.isIgnoringBatteryOptimizations(this)
        batteryStatus.setPill(
            if (batteryOk) "Unrestricted" else "Optimized",
            if (batteryOk) UiColors.GOOD else UiColors.WARN,
        )
        batteryButton.isVisible = !batteryOk
        batteryButton.isEnabled = !batteryOk

        val notificationsOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        appNotifStatus.setPill(
            if (notificationsOk) "Allowed" else "Blocked",
            if (notificationsOk) UiColors.GOOD else UiColors.WARN,
        )
        appNotifButton.isVisible = !notificationsOk
        appNotifButton.isEnabled =
            !notificationsOk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

        val notification = NotificationAccess.isGranted(this)
        updateRow(notificationStatus, notificationButton, notification, "Open")

        val accessibility = AccessibilityAccess.isEnabled(this)
        updateRow(accessibilityStatus, accessibilityButton, accessibility, "Open")

        val dnd = DndAccess.isGranted(this)
        updateRow(dndStatus, dndButton, dnd, "Open")

        val camera = checkSelfPermission(Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        updateRow(cameraStatus, cameraButton, camera, "Grant")

        val writeSettings = Settings.System.canWrite(this)
        updateRow(settingsStatus, settingsButton, writeSettings, "Open")
    }

    private fun updateRow(
        status: TextView,
        button: MaterialButton,
        granted: Boolean,
        actionLabel: String,
    ) {
        status.setPill(
            if (granted) "Granted" else "Off",
            if (granted) UiColors.GOOD else UiColors.WARN,
        )
        button.text = actionLabel
        button.isVisible = !granted
        button.isEnabled = !granted
    }

    private fun refreshRoutines() {
        routinesContainer.removeAllViews()
        val routines = routineStore.load()
        if (routines.isEmpty()) {
            routinesContainer.addView(emptyRoutinesCard())
        } else {
            routines.forEach { routinesContainer.addView(routineCard(it)) }
        }
        refreshRoutinePreview()
    }

    private fun routineCard(routine: Routine): View {
        val card = card()
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(
            TextView(this).apply {
                text = routine.name
                bold(17f)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        titleRow.addView(statusPill(
            "${routine.steps.size} step${if (routine.steps.size == 1) "" else "s"}",
            UiColors.ACCENT,
        ))
        card.addView(titleRow)
        card.addView(mutedText(RoutineText.summary(this, routine)).apply {
            setPadding(0, dp(4), 0, dp(12))
        })

        card.addView(
            primaryButton("Run") { runRoutine(routine) },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        return card
    }

    private fun emptyRoutinesCard(): View {
        val card = card()
        card.addView(bodyText("No routines yet"))
        card.addView(mutedText(
            "Create or record routines on your watch. They sync here automatically.",
        ).apply { setPadding(0, dp(2), 0, 0) })
        return card
    }

    private fun runRoutine(routine: Routine) {
        lifecycleScope.launch {
            val result = PhoneCommandExecutor(this@MainActivity).runRoutine(routine)
            toast(result.message)
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
