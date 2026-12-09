package com.pieceofsheit.watchremote.phone

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager
import androidx.core.app.NotificationCompat
import com.pieceofsheit.watchremote.shared.Routine
import com.pieceofsheit.watchremote.shared.RoutineStep
import com.pieceofsheit.watchremote.shared.StepType
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

private const val RECORDING_CHANNEL_ID = "recording"
private const val RECORDING_NOTIFICATION_ID = 42
private const val STOP_RECORDING_ACTION = "com.pieceofsheit.watchremote.STOP_RECORDING"
private const val SYSTEM_UI_PACKAGE = "com.android.systemui"
private const val SCREEN_SCALE = 10_000f

object Recorder {
    private val state = RecorderState()
    private val steps = mutableListOf<RoutineStep>()
    private var lastStepAtMs = 0L
    private var currentPackage: String? = null
    private var imePackages: Set<String> = emptySet()
    private var homePackage: String? = null

    @get:Synchronized
    val isRecording: Boolean
        get() = state.isRecording

    @get:Synchronized
    val stepCount: Int
        get() = steps.size

    @Synchronized
    fun start(context: Context): Boolean {
        if (state.isRecording) return false
        if (!AccessibilityController.isReady()) return false
        steps.clear()
        imePackages = imePackages(context)
        homePackage = homePackage(context)
        val foreground = RemoteAccessibilityService.instance
            ?.rootInActiveWindow
            ?.packageName
            ?.toString()
        currentPackage = foreground
        if (isTrackable(context, foreground) && foreground != null &&
            hasLauncherIntent(context, foreground)
        ) {
            val label = (InstalledApps.resolve(context, foreground) as? AppLookup.Available)?.label
            steps.add(RoutineStep(StepType.OPEN_APP, text = foreground, label = label))
        }
        lastStepAtMs = SystemClock.uptimeMillis()
        if (!state.start()) return false
        RecorderNotification.show(context, steps.size)
        return true
    }

    @Synchronized
    fun stopAndSave(context: Context): Routine? {
        RecorderNotification.cancel(context)
        if (!state.stop()) {
            steps.clear()
            return null
        }
        val recorded = steps.toList()
        steps.clear()
        if (recorded.isEmpty()) return null
        val routine = Routine(
            id = UUID.randomUUID().toString(),
            name = "Recorded ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())}",
            steps = recorded,
            repeat = 1,
        )
        RoutineStore(context).upsert(routine)
        AppScope.scope.launch { WearSync.pushRoutines(context) }
        return routine
    }

    @Synchronized
    fun onAccessibilityEvent(context: Context, event: AccessibilityEvent) {
        if (!state.isRecording) return
        val pkg = event.packageName?.toString()
        if (!isTrackable(context, pkg)) return
        val now = SystemClock.uptimeMillis()
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                onWindowChanged(context, pkg ?: return, now)
            }
            AccessibilityEvent.TYPE_VIEW_CLICKED -> onTap(context, event, now, longPress = false)
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> onTap(context, event, now, longPress = true)
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> onText(context, event, now)
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> onScroll(context, event, now)
        }
    }

    private fun onWindowChanged(context: Context, pkg: String, now: Long) {
        if (pkg == currentPackage) return
        if (!hasLauncherIntent(context, pkg)) return
        currentPackage = pkg
        val label = (InstalledApps.resolve(context, pkg) as? AppLookup.Available)?.label
        addStep(context, RoutineStep(StepType.OPEN_APP, text = pkg, label = label), now)
    }

    private fun onTap(
        context: Context,
        event: AccessibilityEvent,
        now: Long,
        longPress: Boolean,
    ) {
        val node = event.source ?: return
        val className = node.className?.toString() ?: event.className?.toString()
        if (RecorderFilter.isPasswordInput(className, event.isPassword || node.isPassword)) return
        val selector = selectorFor(node) ?: return
        val (x, y) = relativePoint(context, node)
        val type = if (longPress) {
            StepType.ACCESSIBILITY_LONG_CLICK
        } else {
            StepType.ACCESSIBILITY_CLICK
        }
        addStep(context, RoutineStep(type, x = x, y = y, selector = selector), now)
    }

    private fun onText(context: Context, event: AccessibilityEvent, now: Long) {
        val node = event.source
        val className = node?.className?.toString() ?: event.className?.toString()
        if (RecorderFilter.isPasswordInput(className, event.isPassword || node?.isPassword == true)) {
            return
        }
        val typed = event.text.joinToString("").trim()
        if (typed.isEmpty()) return
        val selector = node?.let { selectorFor(it) } ?: ""
        val previous = steps.lastOrNull()
        if (RecorderMerge.shouldMergeText(previous, lastStepAtMs, now, selector)) {
            steps[steps.lastIndex] = previous!!.copy(
                type = StepType.ACCESSIBILITY_SET_TEXT,
                text = typed,
            )
            lastStepAtMs = now
            return
        }
        addStep(
            context,
            RoutineStep(
                StepType.ACCESSIBILITY_SET_TEXT,
                text = typed,
                selector = selector.takeIf { it.isNotEmpty() },
            ),
            now,
        )
    }

    private fun onScroll(context: Context, event: AccessibilityEvent, now: Long) {
        val node = event.source ?: return
        val className = node.className?.toString() ?: event.className?.toString()
        if (RecorderFilter.isPasswordInput(className, event.isPassword || node.isPassword)) return
        val selector = selectorFor(node) ?: return
        val delta = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            event.scrollDeltaY
        } else {
            0
        }
        val forward = delta >= 0
        val type = if (forward) {
            StepType.ACCESSIBILITY_SCROLL_FORWARD
        } else {
            StepType.ACCESSIBILITY_SCROLL_BACKWARD
        }
        val previous = steps.lastOrNull()
        if (RecorderMerge.shouldMergeScroll(previous, lastStepAtMs, now, selector)) {
            steps[steps.lastIndex] = previous!!.copy(type = type)
            lastStepAtMs = now
            return
        }
        val (x, y) = relativePoint(context, node)
        addStep(context, RoutineStep(type, x = x, y = y, selector = selector), now)
    }

    private fun addStep(context: Context, step: RoutineStep, now: Long) {
        if (steps.isNotEmpty()) {
            RecorderTiming.delayFor(now - lastStepAtMs)?.let {
                steps.add(RoutineStep(StepType.DELAY, it))
            }
        }
        steps.add(step)
        lastStepAtMs = now
        RecorderNotification.show(context, steps.size)
    }

    private fun selectorFor(node: AccessibilityNodeInfo): String? {
        val selector = NodeSelector(
            viewId = node.viewIdResourceName,
            text = node.text?.toString()?.trim()
                ?.takeIf { it.isNotEmpty() && it.length <= 80 },
            desc = node.contentDescription?.toString()?.trim()
                ?.takeIf { it.isNotEmpty() && it.length <= 80 },
            cls = node.className?.toString(),
            pkg = node.packageName?.toString(),
        )
        return if (selector == NodeSelector()) null else selector.toJson()
    }

    private fun relativePoint(context: Context, node: AccessibilityNodeInfo): Pair<Int?, Int?> {
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        val metrics = context.resources.displayMetrics
        if (bounds.width() <= 0 || bounds.height() <= 0) return null to null
        if (metrics.widthPixels <= 0 || metrics.heightPixels <= 0) return null to null
        val x = (bounds.exactCenterX() / metrics.widthPixels * SCREEN_SCALE)
            .roundToInt().coerceIn(0, 10_000)
        val y = (bounds.exactCenterY() / metrics.heightPixels * SCREEN_SCALE)
            .roundToInt().coerceIn(0, 10_000)
        return x to y
    }

    private fun isTrackable(context: Context, pkg: String?): Boolean {
        if (pkg == SYSTEM_UI_PACKAGE) return false
        return !RecorderFilter.isIgnoredPackage(
            pkg,
            context.packageName,
            imePackages,
            homePackage,
        )
    }

    private fun hasLauncherIntent(context: Context, pkg: String): Boolean =
        context.packageManager.getLaunchIntentForPackage(pkg) != null

    private fun imePackages(context: Context): Set<String> {
        val manager = context.getSystemService(InputMethodManager::class.java)
            ?: return emptySet()
        return manager.enabledInputMethodList.map { it.packageName }.toSet()
    }

    private fun homePackage(context: Context): String? {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return context.packageManager
            .resolveActivity(intent, 0)
            ?.activityInfo
            ?.packageName
    }
}

private object RecorderNotification {
    fun show(context: Context, stepCount: Int) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(RECORDING_CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    RECORDING_CHANNEL_ID,
                    "Routine recording",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Shows while a routine is being recorded."
                    setShowBadge(false)
                },
            )
        }
        val stop = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, RecorderStopReceiver::class.java)
                .setAction(STOP_RECORDING_ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stepText = "$stepCount step${if (stepCount == 1) "" else "s"}"
        val notification = NotificationCompat.Builder(context, RECORDING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Recording routine")
            .setContentText("$stepText recorded. Force-stopping the app loses it.")
            .addAction(R.drawable.ic_stop, "Stop", stop)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .build()
        manager.notify(RECORDING_NOTIFICATION_ID, notification)
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java)
            ?.cancel(RECORDING_NOTIFICATION_ID)
    }
}
