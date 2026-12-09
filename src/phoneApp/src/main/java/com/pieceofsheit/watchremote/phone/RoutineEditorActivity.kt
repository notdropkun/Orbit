package com.pieceofsheit.watchremote.phone

import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import com.pieceofsheit.watchremote.shared.Routine
import com.pieceofsheit.watchremote.shared.RoutineStep
import com.pieceofsheit.watchremote.shared.RoutineValidator
import com.pieceofsheit.watchremote.shared.StepType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class RoutineEditorActivity : ComponentActivity() {
    private lateinit var nameInput: TextView
    private lateinit var repeatLabel: TextView
    private lateinit var stepsContainer: LinearLayout
    private lateinit var stepCountPill: TextView
    private lateinit var stripWaitsButton: View

    private val steps = mutableListOf<RoutineStep>()
    private val routineStore by lazy { RoutineStore(this) }
    private var routineId: String? = null
    private var repeatCount = 1

    private var cachedApps: List<LaunchableApp>? = null
    private var packageReceiver: BroadcastReceiver? = null
    private var activeAppRefresh: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        routineId = intent.getStringExtra(EXTRA_ROUTINE_ID)
        val existing = routineId?.let { routineStore.find(it) }
        existing?.let {
            steps.addAll(it.steps)
            repeatCount = it.repeat
        }

        val root = buildUi(existing?.name.orEmpty())
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        packageReceiver = InstalledApps.registerPackageReceiver(this) {
            cachedApps = null
            renderSteps()
            activeAppRefresh?.invoke()
            AppScope.scope.launch { WearSync.pushApps(applicationContext) }
        }
        renderSteps()
    }

    override fun onResume() {
        super.onResume()
        cachedApps = null
        renderSteps()
    }

    override fun onDestroy() {
        packageReceiver?.let { runCatching { unregisterReceiver(it) } }
        packageReceiver = null
        activeAppRefresh = null
        super.onDestroy()
    }

    private fun buildUi(initialName: String): ScrollView {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setBackgroundColor(UiColors.BACKGROUND)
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

        content.addView(TextView(this).apply {
            text = if (routineId == null) "New routine" else "Edit routine"
            bold(26f)
        })
        content.addView(mutedText(
            "Routines run on your phone. Tap any step to adjust waits, apps, or parameters.",
        ).apply { setPadding(0, dp(4), 0, dp(4)) })

        content.addView(sectionTitle("Name"))
        val nameCard = card()
        nameInput = textField("e.g. Movie night").apply { setText(initialName) }
        nameCard.addView(
            nameInput,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        content.addView(nameCard)

        content.addView(sectionTitle("Repeat"))
        content.addView(repeatCard())

        content.addView(stepsHeader())
        val stepsCard = card()
        stepsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        stepsCard.addView(
            stepsContainer,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        content.addView(stepsCard)

        val stepActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        stepActions.addView(
            primaryButton("+ Add step") { showCategoryDialog(insertIndex = null) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        stepActions.addView(
            secondaryButton("Import") { showImportDialog() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = dp(8) },
        )
        content.addView(stepActions)

        content.addView(
            primaryButton("Save routine") { saveRoutine() },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(22) },
        )
        content.addView(
            textButton("Cancel", UiColors.MUTED) { finish() },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(4) },
        )

        content.addView(mutedText(
            "Tip: Import is the quick way to paste a sequence. One command per " +
                "line, for example: volume 40 / dnd on / media play / delay 2000.",
        ).apply { setPadding(0, dp(12), 0, 0) })

        return scroll
    }

    private fun stepsHeader(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(
            sectionTitle("Steps"),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        stripWaitsButton = textButton("Strip waits", UiColors.WARN) {
            val removed = steps.count { it.type == StepType.DELAY }
            if (removed > 0) {
                steps.removeAll { it.type == StepType.DELAY }
                renderSteps()
                toast("Removed $removed wait${if (removed == 1) "" else "s"}")
            }
        }
        row.addView(stripWaitsButton)
        stepCountPill = statusPill("0 steps", UiColors.ACCENT)
        row.addView(stepCountPill)
        return row
    }

    private fun repeatCard(): View {
        val card = card()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val textColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f,
            )
        }
        textColumn.addView(TextView(this).apply {
            text = "Run the sequence"
            bold(15f)
        })
        textColumn.addView(mutedText("1–20 times in a row."))
        row.addView(textColumn)

        row.addView(stepCountButton("−") { changeRepeat(-1) })
        repeatLabel = TextView(this).apply {
            text = "×$repeatCount"
            bold(18f)
            gravity = Gravity.CENTER
            setPadding(dp(12), 0, dp(12), 0)
        }
        row.addView(repeatLabel)
        row.addView(stepCountButton("+") { changeRepeat(1) })

        card.addView(row)
        return card
    }

    private fun stepCountButton(label: String, onClick: () -> Unit) =
        secondaryButton(label, onClick).apply {
            minimumWidth = dp(44)
            setPadding(dp(6), 0, dp(6), 0)
        }

    private fun changeRepeat(delta: Int) {
        repeatCount = (repeatCount + delta).coerceIn(1, 20)
        repeatLabel.text = "×$repeatCount"
    }

    private fun renderSteps() {
        stepsContainer.removeAllViews()
        stepCountPill.text = "${steps.size} step${if (steps.size == 1) "" else "s"}"
        stripWaitsButton.isVisible = steps.any { it.type == StepType.DELAY }
        if (steps.isEmpty()) {
            stepsContainer.addView(bodyText("No steps yet").apply {
                setPadding(0, dp(2), 0, dp(2))
            })
            stepsContainer.addView(mutedText("Tap Add step to build your routine."))
            return
        }

        steps.forEachIndexed { index, step ->
            if (index > 0) stepsContainer.addView(divider())
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            row.addView(
                TextView(this).apply {
                    text = "${index + 1}"
                    textSize = 12f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(UiColors.ACCENT)
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(UiColors.ACCENT_DARK)
                    }
                },
                LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(10) },
            )

            val textColumn = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                isClickable = true
                isFocusable = true
                setOnClickListener { showEditStepDialog(index) }
            }
            textColumn.addView(TextView(this).apply {
                text = RoutineText.describe(this@RoutineEditorActivity, step)
                textSize = 14.5f
                setTextColor(UiColors.TEXT)
            })
            stepSubtitle(step)?.let { sub ->
                textColumn.addView(TextView(this).apply {
                    text = sub
                    textSize = 11.5f
                    setTextColor(
                        if (sub.contains("unavailable", ignoreCase = true)) UiColors.WARN
                        else UiColors.MUTED,
                    )
                })
            }
            row.addView(
                textColumn,
                LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f,
                ).apply { marginEnd = dp(6) },
            )

            val up = iconButton(R.drawable.ic_arrow_up, "Move up") { moveStep(index, -1) }
            val down = iconButton(R.drawable.ic_arrow_down, "Move down") { moveStep(index, 1) }
            up.isEnabled = index > 0
            up.alpha = if (index > 0) 1f else 0.3f
            down.isEnabled = index < steps.lastIndex
            down.alpha = if (index < steps.lastIndex) 1f else 0.3f

            row.addView(up)
            row.addView(down)
            row.addView(
                iconButton(R.drawable.ic_delete, "Remove step") {
                    steps.removeAt(index)
                    renderSteps()
                }.apply { setColorFilter(UiColors.ERROR) },
            )
            stepsContainer.addView(row)
        }
    }

    private fun stepSubtitle(step: RoutineStep): String? = when (step.type) {
        StepType.OPEN_APP -> when (InstalledApps.resolve(this, step.text, step.label)) {
            is AppLookup.Available -> "Tap to change app"
            is AppLookup.Unavailable -> "App not installed on this phone — tap to replace"
        }
        StepType.DELAY -> "Tap to adjust wait or remove"
        StepType.VOLUME_SET, StepType.BRIGHTNESS_SET, StepType.VIBRATE,
        StepType.OPEN_URL, StepType.ACCESSIBILITY_SET_TEXT -> "Tap to edit parameter"
        else -> "Tap to replace or insert wait"
    }

    private fun showEditStepDialog(index: Int) {
        val step = steps.getOrNull(index) ?: return
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        when (step.type) {
            StepType.DELAY -> {
                actions += "Change duration (${step.value ?: 1000} ms)…" to {
                    showDelayEditor(step.value ?: 1_000, index)
                }
                actions += "Remove this wait" to {
                    steps.removeAt(index)
                    renderSteps()
                }
            }
            StepType.OPEN_APP -> {
                actions += "Choose different app…" to {
                    showAppPickerDialog(currentPackage = step.text) { app ->
                        steps[index] = step.copy(text = app.packageName, label = app.label)
                        renderSteps()
                    }
                }
            }
            StepType.OPEN_URL -> {
                actions += "Edit link…" to {
                    promptText("Open link", "https://example.com", initial = step.text) { url ->
                        if (url.startsWith("http://") || url.startsWith("https://")) {
                            steps[index] = step.copy(text = url)
                            renderSteps()
                        } else {
                            toast("Links must start with http:// or https://")
                        }
                    }
                }
            }
            StepType.VOLUME_SET -> {
                actions += "Edit volume (${step.value ?: 50}%)…" to {
                    promptNumber("Set volume", "Percent (0–100)", step.value ?: 50, 0..100) {
                        steps[index] = step.copy(value = it)
                        renderSteps()
                    }
                }
            }
            StepType.BRIGHTNESS_SET -> {
                actions += "Edit brightness (${step.value ?: 50}%)…" to {
                    promptNumber("Brightness", "Percent (0–100)", step.value ?: 50, 0..100) {
                        steps[index] = step.copy(value = it)
                        renderSteps()
                    }
                }
            }
            StepType.VIBRATE -> {
                actions += "Edit duration (${step.value ?: 500} ms)…" to {
                    promptNumber(
                        "Vibrate",
                        "Duration in ms (50–5000)",
                        step.value ?: 500,
                        RoutineValidator.MIN_VIBRATE_MS..RoutineValidator.MAX_VIBRATE_MS,
                    ) {
                        steps[index] = step.copy(value = it)
                        renderSteps()
                    }
                }
            }
            StepType.ACCESSIBILITY_SET_TEXT -> {
                actions += "Edit typed text…" to {
                    promptText("Typed text", "Text to enter", initial = step.text) { value ->
                        steps[index] = step.copy(text = value)
                        renderSteps()
                    }
                }
            }
        }
        actions += "Replace with another action…" to { showCategoryDialog(insertIndex = index, replace = true) }
        actions += "Insert wait after this step…" to {
            showDelayEditor(1_000, insertAfterIndex = index)
        }
        actions += "Insert step after this…" to { showCategoryDialog(insertIndex = index + 1) }
        actions += "Remove step" to {
            steps.removeAt(index)
            renderSteps()
        }

        // For DELAY / OPEN_APP / simple numeric edits, go straight to the main editor if user tapped, or show choices cleanly:
        AlertDialog.Builder(this)
            .setTitle("Step ${index + 1}: ${RoutineText.describe(this, step)}")
            .setItems(actions.map { it.first }.toTypedArray()) { _, which ->
                actions[which].second()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showDelayEditor(
        currentMs: Int,
        replaceIndex: Int? = null,
        insertAfterIndex: Int? = null,
    ) {
        val presets = listOf(250, 500, 1_000, 2_000, 5_000)
        val input = numberInput(currentMs.coerceIn(RoutineValidator.MIN_DELAY_MS, RoutineValidator.MAX_DELAY_MS)).apply {
            hint = "Delay in ms (${RoutineValidator.MIN_DELAY_MS}–${RoutineValidator.MAX_DELAY_MS})"
        }
        val presetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(4))
        }
        presets.forEach { ms ->
            val label = if (ms >= 1_000) "${ms / 1_000}s" else "${ms}ms"
            presetRow.addView(
                secondaryButton(label) { input.setText(ms.toString()) }.apply {
                    textSize = 11.5f
                    minHeight = dp(34)
                    setPadding(dp(6), 0, dp(6), 0)
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginEnd = dp(4) },
            )
        }
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(input)
            addView(presetRow)
        }

        val builder = AlertDialog.Builder(this)
            .setTitle("Wait duration")
            .setView(wrapper)
            .setPositiveButton("Save") { _, _ ->
                val ms = input.text.toString().toIntOrNull()
                if (ms == null || ms !in RoutineValidator.MIN_DELAY_MS..RoutineValidator.MAX_DELAY_MS) {
                    toast("Enter a wait between ${RoutineValidator.MIN_DELAY_MS} and ${RoutineValidator.MAX_DELAY_MS} ms")
                } else {
                    val step = RoutineStep(StepType.DELAY, ms)
                    when {
                        replaceIndex != null -> {
                            steps[replaceIndex] = step
                            renderSteps()
                        }
                        insertAfterIndex != null -> {
                            steps.add((insertAfterIndex + 1).coerceAtMost(steps.size), step)
                            renderSteps()
                        }
                        else -> addStep(step)
                    }
                }
            }
            .setNegativeButton("Cancel", null)
        if (replaceIndex != null) {
            builder.setNeutralButton("Remove wait") { _, _ ->
                steps.removeAt(replaceIndex)
                renderSteps()
            }
        }
        builder.show()
    }

    private fun moveStep(index: Int, delta: Int) {
        val target = index + delta
        if (target !in steps.indices) return
        val step = steps.removeAt(index)
        steps.add(target, step)
        renderSteps()
    }

    private fun showCategoryDialog(insertIndex: Int?, replace: Boolean = false) {
        val categories = arrayOf(
            "Sound & volume",
            "Media",
            "Phone & light",
            "Phone control",
            "Apps & links",
            "Timing",
        )
        AlertDialog.Builder(this)
            .setTitle(if (replace) "Replace step with" else "Add a step")
            .setItems(categories) { _, which ->
                showActionDialog(categories[which], insertIndex, replace)
            }
            .show()
    }

    private fun showActionDialog(
        category: String,
        insertIndex: Int?,
        replace: Boolean,
    ) {
        val put: (RoutineStep) -> Unit = { step ->
            when {
                replace && insertIndex != null && insertIndex in steps.indices -> {
                    steps[insertIndex] = step
                    renderSteps()
                }
                insertIndex != null && insertIndex in 0..steps.size -> {
                    steps.add(insertIndex, step)
                    renderSteps()
                }
                else -> addStep(step)
            }
        }
        val actions = actionsFor(category, put)
        AlertDialog.Builder(this)
            .setTitle(category)
            .setItems(actions.map { it.first }.toTypedArray()) { _, which ->
                actions[which].second()
            }
            .show()
    }

    private fun actionsFor(
        category: String,
        onStep: (RoutineStep) -> Unit,
    ): List<Pair<String, () -> Unit>> = when (category) {
        "Sound & volume" -> listOf(
            "Volume up" to { onStep(RoutineStep(StepType.VOLUME_UP)) },
            "Volume down" to { onStep(RoutineStep(StepType.VOLUME_DOWN)) },
            "Set volume…" to {
                promptNumber("Set volume", "Percent (0–100)", 50, 0..100) {
                    onStep(RoutineStep(StepType.VOLUME_SET, it))
                }
            },
            "Mute" to { onStep(RoutineStep(StepType.VOLUME_MUTE)) },
            "Unmute" to { onStep(RoutineStep(StepType.VOLUME_UNMUTE)) },
            "Toggle mute" to { onStep(RoutineStep(StepType.VOLUME_MUTE_TOGGLE)) },
            "Ringer: normal" to { onStep(RoutineStep(StepType.RINGER_NORMAL)) },
            "Ringer: vibrate" to { onStep(RoutineStep(StepType.RINGER_VIBRATE)) },
            "Ringer: silent" to { onStep(RoutineStep(StepType.RINGER_SILENT)) },
            "Do Not Disturb on" to { onStep(RoutineStep(StepType.DND_ON)) },
            "Do Not Disturb off" to { onStep(RoutineStep(StepType.DND_OFF)) },
        )

        "Media" -> listOf(
            "Play" to { onStep(RoutineStep(StepType.MEDIA_PLAY)) },
            "Pause" to { onStep(RoutineStep(StepType.MEDIA_PAUSE)) },
            "Play / pause" to { onStep(RoutineStep(StepType.MEDIA_PLAY_PAUSE)) },
            "Next track" to { onStep(RoutineStep(StepType.MEDIA_NEXT)) },
            "Previous track" to { onStep(RoutineStep(StepType.MEDIA_PREV)) },
            "Stop" to { onStep(RoutineStep(StepType.MEDIA_STOP)) },
            "Fast forward" to { onStep(RoutineStep(StepType.MEDIA_FAST_FORWARD)) },
            "Rewind" to { onStep(RoutineStep(StepType.MEDIA_REWIND)) },
        )

        "Phone & light" -> listOf(
            "Flashlight on" to { onStep(RoutineStep(StepType.FLASHLIGHT_ON)) },
            "Flashlight off" to { onStep(RoutineStep(StepType.FLASHLIGHT_OFF)) },
            "Toggle flashlight" to { onStep(RoutineStep(StepType.FLASHLIGHT_TOGGLE)) },
            "Ring phone" to { onStep(RoutineStep(StepType.FIND_PHONE_START)) },
            "Stop ringing" to { onStep(RoutineStep(StepType.FIND_PHONE_STOP)) },
            "Vibrate…" to {
                promptNumber(
                    "Vibrate",
                    "Duration in ms (50–5000)",
                    500,
                    RoutineValidator.MIN_VIBRATE_MS..RoutineValidator.MAX_VIBRATE_MS,
                ) {
                    onStep(RoutineStep(StepType.VIBRATE, it))
                }
            },
            "Set brightness…" to {
                promptNumber("Brightness", "Percent (0–100)", 50, 0..100) {
                    onStep(RoutineStep(StepType.BRIGHTNESS_SET, it))
                }
            },
        )

        "Phone control" -> listOf(
            "Lock phone" to { onStep(RoutineStep(StepType.LOCK_PHONE)) },
            "Wake phone" to { onStep(RoutineStep(StepType.WAKE_PHONE)) },
            "Unlock phone" to { onStep(RoutineStep(StepType.UNLOCK_PHONE)) },
        )

        "Apps & links" -> listOf(
            "Open app…" to {
                showAppPickerDialog { app ->
                    onStep(RoutineStep(StepType.OPEN_APP, text = app.packageName, label = app.label))
                }
            },
            "Open link…" to {
                promptText("Open link", "https://example.com") { url ->
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        onStep(RoutineStep(StepType.OPEN_URL, text = url))
                    } else {
                        toast("Links must start with http:// or https://")
                    }
                }
            },
        )

        "Timing" -> listOf(
            "Wait…" to {
                promptNumber(
                    "Wait",
                    "Delay in ms (${RoutineValidator.MIN_DELAY_MS}–${RoutineValidator.MAX_DELAY_MS})",
                    1_000,
                    RoutineValidator.MIN_DELAY_MS..RoutineValidator.MAX_DELAY_MS,
                ) {
                    onStep(RoutineStep(StepType.DELAY, it))
                }
            },
        )

        else -> emptyList()
    }

    private fun showAppPickerDialog(
        currentPackage: String? = null,
        onSelected: (LaunchableApp) -> Unit,
    ) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(4))
        }
        val searchBox = textField("Search installed apps…")
        val statusText = mutedText("Loading launchable apps…").apply {
            setPadding(dp(4), dp(8), dp(4), dp(4))
        }
        val listView = ListView(this).apply {
            dividerHeight = dp(1)
        }
        container.addView(searchBox)
        container.addView(statusText)
        container.addView(
            listView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(340)),
        )

        var allApps = emptyList<LaunchableApp>()
        var visibleApps = emptyList<LaunchableApp>()

        val adapter = object : BaseAdapter() {
            override fun getCount(): Int = visibleApps.size
            override fun getItem(position: Int): LaunchableApp = visibleApps[position]
            override fun getItemId(position: Int): Long = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val row = (convertView as? LinearLayout) ?: LinearLayout(this@RoutineEditorActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(8), dp(10), dp(8), dp(10))
                    addView(
                        ImageView(this@RoutineEditorActivity).apply {
                            tag = "icon"
                        },
                        LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(12) },
                    )
                    val col = LinearLayout(this@RoutineEditorActivity).apply {
                        orientation = LinearLayout.VERTICAL
                    }
                    col.addView(TextView(this@RoutineEditorActivity).apply {
                        tag = "label"
                        textSize = 15f
                        setTypeface(typeface, Typeface.BOLD)
                        setTextColor(UiColors.TEXT)
                    })
                    col.addView(TextView(this@RoutineEditorActivity).apply {
                        tag = "pkg"
                        textSize = 11.5f
                        setTextColor(UiColors.MUTED)
                    })
                    addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                }
                val app = visibleApps[position]
                val iconView = row.findViewWithTag<ImageView>("icon")
                val labelView = row.findViewWithTag<TextView>("label")
                val pkgView = row.findViewWithTag<TextView>("pkg")
                if (app.icon != null) {
                    iconView.setImageDrawable(app.icon)
                } else {
                    iconView.setImageResource(R.drawable.ic_orbit)
                }
                val selected = app.packageName == currentPackage
                labelView.text = if (selected) "${app.label} ✓" else app.label
                labelView.setTextColor(if (selected) UiColors.ACCENT else UiColors.TEXT)
                pkgView.text = app.packageName
                return row
            }
        }
        listView.adapter = adapter

        fun applyFilter() {
            visibleApps = InstalledApps.filter(allApps, searchBox.text?.toString().orEmpty())
            adapter.notifyDataSetChanged()
            statusText.text = when {
                allApps.isEmpty() -> "No launchable apps found"
                visibleApps.isEmpty() -> "No matching apps"
                else -> "${visibleApps.size} app${if (visibleApps.size == 1) "" else "s"}"
            }
        }

        fun loadApps() {
            AppScope.scope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    cachedApps ?: InstalledApps.load(applicationContext).also { cachedApps = it }
                }
                withContext(Dispatchers.Main) {
                    allApps = loaded
                    applyFilter()
                }
            }
        }

        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) { applyFilter() }
        })

        val dialog = AlertDialog.Builder(this)
            .setTitle("Choose an app")
            .setView(container)
            .setNegativeButton("Cancel", null)
            .create()

        listView.setOnItemClickListener { _, _, position, _ ->
            val picked = visibleApps.getOrNull(position) ?: return@setOnItemClickListener
            dialog.dismiss()
            onSelected(picked)
        }
        dialog.setOnDismissListener { activeAppRefresh = null }
        activeAppRefresh = {
            cachedApps = null
            loadApps()
        }
        dialog.show()
        loadApps()
    }

    private fun promptNumber(
        title: String,
        hintText: String,
        default: Int,
        range: IntRange,
        onValue: (Int) -> Unit,
    ) {
        val input = numberInput(default).apply { hint = hintText }
        val wrapper = FrameLayout(this).apply {
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(wrapper)
            .setPositiveButton("Save") { _, _ ->
                val value = input.text.toString().toIntOrNull()
                if (value == null || value !in range) {
                    toast("Enter a number between ${range.first} and ${range.last}")
                } else {
                    onValue(value)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun promptText(
        title: String,
        hintText: String,
        initial: String? = null,
        onValue: (String) -> Unit,
    ) {
        val input = textField(hintText).apply {
            if (!initial.isNullOrBlank()) setText(initial)
        }
        val wrapper = FrameLayout(this).apply {
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(wrapper)
            .setPositiveButton("Save") { _, _ ->
                val value = input.text.toString().trim()
                if (value.isEmpty()) {
                    toast("Enter a value")
                } else {
                    onValue(value)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showImportDialog() {
        val help = mutedText(
            "One command per line:\n" +
                "volume 0-100 | up | down | mute | unmute | toggle\n" +
                "ringer normal | vibrate | silent\n" +
                "dnd on | off\n" +
                "flashlight on | off | toggle\n" +
                "media play | pause | playpause | next | prev | stop | ff | rw\n" +
                "findphone start | stop\n" +
                "vibrate <ms> | delay <ms> | brightness 0-100\n" +
                "openapp <package> | openurl <https://...>\n" +
                "Lines starting with # are ignored.",
        )
        val input = textField("volume 40\nringer vibrate\nflashlight off\nmedia play", true)
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), dp(4))
            addView(help)
            addView(input)
        }

        AlertDialog.Builder(this)
            .setTitle("Import script")
            .setView(ScrollView(this).apply { addView(wrapper) })
            .setPositiveButton("Import") { _, _ ->
                try {
                    val parsed = ScriptParser.parse(input.text.toString())
                    steps.addAll(parsed)
                    renderSteps()
                    toast("Imported ${parsed.size} step(s)")
                } catch (error: ScriptParser.ScriptException) {
                    toast(error.message ?: "Could not read the script")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun addStep(step: RoutineStep) {
        steps.add(step)
        renderSteps()
    }

    private fun saveRoutine() {
        val name = nameInput.text.toString().trim()
        val routine = Routine(
            id = routineId ?: UUID.randomUUID().toString(),
            name = name,
            steps = steps.toList(),
            repeat = repeatCount,
        )
        RoutineValidator.validate(routine)?.let { error ->
            toast(error)
            return
        }

        routineStore.upsert(routine)
        AppScope.scope.launch { WearSync.pushRoutines(applicationContext) }
        setResult(RESULT_OK)
        finish()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val EXTRA_ROUTINE_ID = "routine_id"
    }
}
