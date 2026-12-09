package com.pieceofsheit.watchremote.phone

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial
import com.pieceofsheit.watchremote.shared.OrbitAccent
import com.pieceofsheit.watchremote.shared.OrbitCue
import com.pieceofsheit.watchremote.shared.OrbitSoundEngine
import com.pieceofsheit.watchremote.shared.OrbitThemeStore
import com.pieceofsheit.watchremote.shared.Routine
import com.pieceofsheit.watchremote.shared.StepType
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.util.UUID

class MainActivity : ComponentActivity() {
    private lateinit var watchDot: View
    private lateinit var watchTitle: TextView
    private lateinit var watchDetail: TextView
    private lateinit var watchBatteryText: TextView
    private lateinit var phoneBatteryText: TextView
    private var permissionsView: View? = null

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
    private lateinit var recordDot: View
    private lateinit var recordStatus: TextView
    private lateinit var recordDetail: TextView
    private lateinit var recordButton: MaterialButton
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
        if (AutoStart.isEnabled(this)) {
            RemoteForegroundService.start(this)
        }
        maybeAskAutoStart()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionUi()
        refreshRoutines()
        refreshRecordUi()
        refreshWatchStatus()
        refreshPhoneBattery()
        AppScope.scope.launch {
            WearSync.pushRoutines(applicationContext)
            WearSync.requestWatchBattery(applicationContext)
        }
    }

    private fun buildUi(): ScrollView {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    androidx.core.graphics.ColorUtils.setAlphaComponent(UiColors.ACCENT, 26),
                    UiColors.BACKGROUND,
                    UiColors.BACKGROUND,
                ),
            )
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(36))
        }
        scroll.addView(
            content,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        content.addView(header {
            permissionsView?.let { scroll.smoothScrollTo(0, it.top - dp(16)) }
        })

        content.addView(sectionTitle("Watch"))
        content.addView(connectionCard())
        content.addView(backgroundCard())

        content.addView(sectionTitle("Actions"))
        content.addView(quickControlsCard())

        content.addView(routinesHeader())
        content.addView(templatesCard())
        routinesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        content.addView(routinesContainer)

        content.addView(sectionTitle("Record"))
        content.addView(recordCard())

        val permissionsTitle = sectionTitle("Permissions")
        content.addView(permissionsTitle)
        content.addView(permissionsCard())
        content.addView(mutedText(
            "Media controls need notification access. Silent and DND steps need " +
                "Do Not Disturb access. Brightness steps need modify-system-settings access.",
        ).apply { setPadding(dp(4), dp(8), dp(4), 0) })
        permissionsView = permissionsTitle

        content.addView(mutedText(
            "Commands travel over the Wear OS data layer. Keep both apps installed " +
                "and the watch paired with this phone.",
        ).apply { setPadding(dp(4), dp(20), dp(4), 0) })

        return scroll
    }

    private fun header(onSettings: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(20))
        }
        row.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_orbit)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply {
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
            bold(28f)
        })
        row.addView(column)
        row.addView(iconButton(R.drawable.ic_settings, "Permissions", onSettings))
        return row
    }

    private fun connectionCard(): View {
        val card = heroCard()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        watchDot = statusDot(UiColors.MUTED).apply {
            layoutParams = LinearLayout.LayoutParams(dp(11), dp(11)).apply {
                marginEnd = dp(12)
            }
        }
        row.addView(watchDot)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f,
            )
        }
        watchTitle = TextView(this).apply {
            text = "Checking…"
            bold(17f)
        }
        watchDetail = mutedText("Looking for your watch")
        watchBatteryText = mutedText("Watch battery unknown").apply {
            setPadding(0, dp(2), 0, 0)
        }
        phoneBatteryText = mutedText("Phone battery unknown").apply {
            setPadding(0, dp(2), 0, 0)
        }
        column.addView(watchTitle)
        column.addView(watchDetail)
        column.addView(watchBatteryText)
        column.addView(phoneBatteryText)
        row.addView(column)
        row.addView(iconButton(R.drawable.ic_refresh, "Refresh") { refreshWatchStatus() })
        card.addView(row)

        card.addView(divider().apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(1),
            ).apply { topMargin = dp(14) }
        })
        card.addView(mutedText("Bluetooth or Wi-Fi — whatever the watch has.").apply {
            setPadding(0, dp(10), 0, 0)
        })
        refreshPhoneBattery()
        return card
    }

    private fun quickControlsCard(): View {
        val card = card()
        card.addView(mutedText("Runs on this phone. Handy for testing.")
            .apply { setPadding(0, 0, 0, dp(12)) })

        card.addView(actionRow(
            tileButton(R.drawable.ic_previous, "Previous") { runStep(StepType.MEDIA_PREV) },
            tileButton(R.drawable.ic_play_pause, "Play / pause") {
                runStep(StepType.MEDIA_PLAY_PAUSE)
            },
            tileButton(R.drawable.ic_next, "Next") { runStep(StepType.MEDIA_NEXT) },
        ))
        card.addView(actionRow(
            secondaryButton("Close all") { runStep(StepType.CLOSE_ALL_APPS) },
            secondaryButton("Minimize all") { runStep(StepType.MINIMIZE_ALL_APPS) },
        ))
        card.addView(actionRow(
            tileButton(R.drawable.ic_volume_up, "Volume up") { runStep(StepType.VOLUME_UP) },
            tileButton(R.drawable.ic_volume_down, "Volume down") {
                runStep(StepType.VOLUME_DOWN)
            },
        ))
        card.addView(actionRow(
            secondaryButton("Normal") { runStep(StepType.RINGER_NORMAL) },
            secondaryButton("Vibrate") { runStep(StepType.RINGER_VIBRATE) },
            secondaryButton("Silent") { runStep(StepType.RINGER_SILENT) },
        ))
        card.addView(actionRow(
            tileButton(R.drawable.ic_flashlight, "Flashlight") {
                runStep(StepType.FLASHLIGHT_TOGGLE)
            },
        ))
        card.addView(actionRow(
            tileButton(R.drawable.ic_ring, "Ring phone") { runStep(StepType.FIND_PHONE_START) },
            tileButton(R.drawable.ic_stop, "Stop ringing") { runStep(StepType.FIND_PHONE_STOP) },
        ))
        card.addView(actionRow(
            tileButton(R.drawable.ic_lock, "Lock") { runStep(StepType.LOCK_PHONE) },
            tileButton(R.drawable.ic_unlock, "Unlock") { runStep(StepType.UNLOCK_PHONE) },
        ))
        return card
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

    private fun routinesHeader(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(
            sectionTitle("Routines"),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        row.addView(
            primaryButton("+ New") { openEditor(null) }.apply {
                minHeight = dp(40)
                textSize = 13.5f
                setPadding(dp(14), 0, dp(14), 0)
            },
        )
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

    private fun refreshWatchStatus() {
        watchTitle.text = "Checking…"
        watchTitle.setTextColor(UiColors.TEXT)
        watchDetail.text = "Looking for your watch"
        watchDot.setDotColor(UiColors.MUTED)
        refreshWatchBatteryUi()

        lifecycleScope.launch {
            val nodes = WearSync.watchNodes(this@MainActivity)
            if (nodes.isEmpty()) {
                watchTitle.text = "Watch not connected"
                watchDot.setDotColor(UiColors.WARN)
                watchDetail.text = "Open the watch app and check pairing"
            } else {
                watchTitle.text = "Watch connected"
                watchDot.setDotColor(UiColors.GOOD)
                watchDetail.text = nodes.joinToString { it.displayName }
            }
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

    private fun templatesCard(): View {
        val card = card()
        RoutineTemplates.all.forEachIndexed { index, template ->
            if (index > 0) card.addView(divider())
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
            }
            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f,
                )
            }
            column.addView(TextView(this).apply {
                text = template.name
                bold(15f)
            })
            column.addView(mutedText(template.description))
            row.addView(column)
            row.addView(
                secondaryButton("Add") { addTemplate(template) },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = dp(10) },
            )
            card.addView(row)
        }
        return card
    }

    private fun addTemplate(template: RoutineTemplate) {
        routineStore.upsert(
            Routine(
                id = UUID.randomUUID().toString(),
                name = template.name,
                steps = template.steps,
                repeat = 1,
            ),
        )
        AppScope.scope.launch { WearSync.pushRoutines(applicationContext) }
        refreshRoutines()
        toast("Added ${template.name}")
    }

    private fun recordCard(): View {
        val card = card()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        recordDot = statusDot(UiColors.MUTED).apply {
            layoutParams = LinearLayout.LayoutParams(dp(11), dp(11)).apply {
                marginEnd = dp(12)
            }
        }
        row.addView(recordDot)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f,
            )
        }
        recordStatus = TextView(this).apply { bold(15f) }
        recordDetail = mutedText("Tap Record, use your apps, then stop.")
        column.addView(recordStatus)
        column.addView(recordDetail)
        row.addView(column)
        card.addView(row)

        recordButton = primaryButton("Start recording") { toggleRecording() }
        card.addView(
            recordButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(12) },
        )
        return card
    }

    private fun refreshRecordUi() {
        val recording = Recorder.isRecording
        recordDot.setDotColor(if (recording) UiColors.ERROR else UiColors.MUTED)
        recordStatus.text = if (recording) "Recording…" else "Record a routine"
        recordDetail.text = if (recording) {
            "${Recorder.stepCount} steps captured. Use your apps, then stop."
        } else {
            "Tap Record, use your apps, then stop."
        }
        recordButton.text = if (recording) {
            "Stop & save (${Recorder.stepCount} steps)"
        } else {
            "Start recording"
        }
        recordButton.setIconResource(
            if (recording) R.drawable.ic_stop_record else R.drawable.ic_record,
        )
    }

    private fun toggleRecording() {
        if (Recorder.isRecording) {
            val routine = Recorder.stopAndSave(this)
            refreshRoutines()
            refreshRecordUi()
            toast(routine?.let { "Saved ${it.name}" } ?: "Nothing recorded")
        } else {
            if (Recorder.start(this)) {
                toast("Recording — use your apps, then stop")
            } else {
                toast("Enable Accessibility on the phone")
            }
            refreshRecordUi()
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
            return
        }
        routines.forEach { routinesContainer.addView(routineCard(it)) }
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

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(
            primaryButton("Run") { runRoutine(routine) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        row.addView(
            secondaryButton("Edit") { openEditor(routine.id) },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(8) },
        )
        row.addView(
            iconButton(R.drawable.ic_delete, "Delete routine") {
                confirmDelete(routine)
            }.apply { setColorFilter(UiColors.ERROR) },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(4) },
        )
        card.addView(row)
        return card
    }

    private fun emptyRoutinesCard(): View {
        val card = card()
        card.addView(bodyText("No routines yet"))
        card.addView(mutedText(
            "Chain volume, ringer, media, flashlight, apps and waits into one tap.",
        ).apply { setPadding(0, dp(2), 0, dp(12)) })
        card.addView(
            primaryButton("Create your first routine") { openEditor(null) },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        return card
    }

    private fun runRoutine(routine: Routine) {
        lifecycleScope.launch {
            val result = PhoneCommandExecutor(this@MainActivity).runRoutine(routine)
            toast(result.message)
        }
    }

    private fun openEditor(routineId: String?) {
        startActivity(
            Intent(this, RoutineEditorActivity::class.java).apply {
                routineId?.let { putExtra(RoutineEditorActivity.EXTRA_ROUTINE_ID, it) }
            },
        )
    }

    private fun confirmDelete(routine: Routine) {
        AlertDialog.Builder(this)
            .setTitle("Delete routine?")
            .setMessage(routine.name)
            .setPositiveButton("Delete") { _, _ ->
                routineStore.delete(routine.id)
                refreshRoutines()
                AppScope.scope.launch { WearSync.pushRoutines(applicationContext) }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
