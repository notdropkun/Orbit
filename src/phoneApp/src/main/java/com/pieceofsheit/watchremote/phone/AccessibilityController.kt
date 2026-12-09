package com.pieceofsheit.watchremote.phone

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.pieceofsheit.watchremote.shared.RoutineStep
import kotlinx.coroutines.delay
import java.util.ArrayDeque

object AccessibilityController {
    private const val MAX_NODES = 2_000
    private const val SCREEN_SCALE = 10_000f

    fun isReady(): Boolean = RemoteAccessibilityService.instance != null

    fun lockScreen(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val service = RemoteAccessibilityService.instance ?: return false
        return service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
    }

    fun click(step: RoutineStep): StepResult {
        val service = service() ?: return notReady()
        val node = findNode(service, step) ?: return missing(step)
        if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return StepResult(true, "Tapped ${label(step)}")
        }
        return if (tapNode(service, node, 50)) {
            StepResult(true, "Tapped ${label(step)}")
        } else {
            StepResult(false, "Could not tap ${label(step)}")
        }
    }

    fun longClick(step: RoutineStep): StepResult {
        val service = service() ?: return notReady()
        val node = findNode(service, step) ?: return missing(step)
        if (node.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) {
            return StepResult(true, "Long-pressed ${label(step)}")
        }
        return if (tapNode(service, node, 600)) {
            StepResult(true, "Long-pressed ${label(step)}")
        } else {
            StepResult(false, "Could not long-press ${label(step)}")
        }
    }

    fun setText(step: RoutineStep): StepResult {
        val service = service() ?: return notReady()
        val node = findNode(service, step) ?: return StepResult(false, "Could not find the field")
        if (node.isPassword) return StepResult(false, "Skipped a password field")
        val text = step.text.orEmpty()
        val arguments = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                text,
            )
        }
        return if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)) {
            StepResult(true, "Typed $text")
        } else {
            StepResult(false, "Could not type into the field")
        }
    }

    fun scroll(step: RoutineStep, forward: Boolean): StepResult {
        val service = service() ?: return notReady()
        val node = findNode(service, step) ?: return missing(step)
        val action = if (forward) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        val label = if (forward) "Scrolled down" else "Scrolled up"
        if (node.performAction(action)) return StepResult(true, label)
        return if (scrollGesture(service, node, forward)) {
            StepResult(true, label)
        } else {
            StepResult(false, "Could not scroll")
        }
    }

    fun goHome(): StepResult {
        val service = service() ?: return notReady()
        return if (service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)) {
            StepResult(true, "Minimized all apps")
        } else {
            StepResult(false, "Could not minimize apps")
        }
    }

    suspend fun clearAllRecents(): StepResult {
        val service = service() ?: return notReady()
        if (!service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)) {
            return StepResult(false, "Could not open Recents")
        }
        delay(600)
        val node = findNodeByLabel(service.rootInActiveWindow, RecentsClearMatcher::matches)
            ?: return StepResult(false, "Open Recents and clear all on the phone")
        val tapped = node.performAction(AccessibilityNodeInfo.ACTION_CLICK) ||
            tapNode(service, node, 50)
        return if (tapped) {
            StepResult(true, "Closed all apps")
        } else {
            StepResult(false, "Could not tap Clear all")
        }
    }

    private fun service(): RemoteAccessibilityService? = RemoteAccessibilityService.instance

    private fun findNodeByLabel(
        root: AccessibilityNodeInfo?,
        predicate: (CharSequence?) -> Boolean,
    ): AccessibilityNodeInfo? {
        if (root == null) return null
        return collect(root).firstOrNull {
            predicate(it.text) || predicate(it.contentDescription)
        }
    }

    private fun notReady(): StepResult =
        StepResult(false, "Enable Accessibility on the phone")

    private fun missing(step: RoutineStep): StepResult =
        StepResult(false, "Could not find ${label(step)}")

    private fun findNode(
        service: AccessibilityService,
        step: RoutineStep,
    ): AccessibilityNodeInfo? {
        val selector = NodeSelector.fromJson(step.selector) ?: return null
        val root = service.rootInActiveWindow ?: return null

        selector.viewId?.let { id ->
            val matches = runCatching { root.findAccessibilityNodeInfosByViewId(id) }
                .getOrNull()
                .orEmpty()
            nearest(service, matches, step)?.let { return it }
        }
        selector.text?.let { text ->
            val matches = runCatching { root.findAccessibilityNodeInfosByText(text) }
                .getOrNull()
                .orEmpty()
                .filter { it.text?.toString() == text }
            nearest(service, matches, step)?.let { return it }
        }

        val nodes = collect(root)
        selector.desc?.let { desc ->
            val matches = nodes.filter { it.contentDescription?.toString() == desc }
            nearest(service, matches, step)?.let { return it }
        }
        if (selector.cls != null) {
            val matches = nodes.filter {
                it.className?.toString() == selector.cls &&
                    (selector.pkg == null || it.packageName?.toString() == selector.pkg)
            }
            nearest(service, matches, step)?.let { return it }
        }
        return null
    }

    /** When several nodes match, use the one closest to where the tap was recorded. */
    private fun nearest(
        service: AccessibilityService,
        nodes: List<AccessibilityNodeInfo>,
        step: RoutineStep,
    ): AccessibilityNodeInfo? {
        if (nodes.isEmpty()) return null
        val recordedX = step.x ?: return nodes.first()
        val recordedY = step.y ?: return nodes.first()
        val metrics = service.resources.displayMetrics
        if (metrics.widthPixels <= 0 || metrics.heightPixels <= 0) return nodes.first()
        return nodes.minByOrNull { node ->
            val bounds = Rect().also { node.getBoundsInScreen(it) }
            val x = bounds.exactCenterX() / metrics.widthPixels * SCREEN_SCALE
            val y = bounds.exactCenterY() / metrics.heightPixels * SCREEN_SCALE
            val dx = x - recordedX
            val dy = y - recordedY
            dx * dx + dy * dy
        }
    }

    private fun collect(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty() && result.size < MAX_NODES) {
            val node = queue.removeFirst()
            result.add(node)
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let { queue.add(it) }
            }
        }
        return result
    }

    private fun tapNode(
        service: AccessibilityService,
        node: AccessibilityNodeInfo,
        durationMs: Int,
    ): Boolean {
        val bounds = Rect().also { node.getBoundsInScreen(it) }
        if (bounds.width() <= 0 || bounds.height() <= 0) return false
        val path = Path().apply { moveTo(bounds.exactCenterX(), bounds.exactCenterY()) }
        return gesture(service, path, durationMs)
    }

    private fun scrollGesture(
        service: AccessibilityService,
        node: AccessibilityNodeInfo,
        forward: Boolean,
    ): Boolean {
        val metrics = service.resources.displayMetrics
        val bounds = Rect().also { node.getBoundsInScreen(it) }
        val x = if (bounds.width() > 0) {
            bounds.exactCenterX()
        } else {
            metrics.widthPixels / 2f
        }
        val height = metrics.heightPixels.toFloat()
        val startY = if (forward) height * 0.65f else height * 0.35f
        val endY = if (forward) height * 0.35f else height * 0.65f
        val path = Path().apply {
            moveTo(x, startY)
            lineTo(x, endY)
        }
        return gesture(service, path, 300)
    }

    private fun gesture(
        service: AccessibilityService,
        path: Path,
        durationMs: Int,
    ): Boolean = runCatching {
        val stroke = GestureDescription.StrokeDescription(
            path,
            0,
            durationMs.toLong().coerceAtLeast(1),
        )
        service.dispatchGesture(
            GestureDescription.Builder().addStroke(stroke).build(),
            null,
            null,
        )
    }.getOrDefault(false)

    private fun label(step: RoutineStep): String {
        val selector = NodeSelector.fromJson(step.selector)
        return selector?.text
            ?: selector?.desc
            ?: selector?.viewId?.substringAfterLast('/')
            ?: selector?.cls?.substringAfterLast('.')
            ?: "element"
    }
}
