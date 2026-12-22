package com.pieceofsheit.watchremote.tv

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.pieceofsheit.watchremote.shared.OrbitThemeStore
import com.pieceofsheit.watchremote.shared.TvNavKey
import com.pieceofsheit.watchremote.shared.TvTextStatus
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Accessibility-backed global cursor overlay, touch-gesture dispatcher,
 * rotating-bezel scroll injector, and plain-text field inserter for Android TV.
 */
class TvAccessibilityService : AccessibilityService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var cursorView: CursorOverlayView? = null
    private var cursorParams: WindowManager.LayoutParams? = null

    private var screenWidth = 1920
    private var screenHeight = 1080
    private var cursorX = 960f
    private var cursorY = 540f
    private var cursorVisible = false
    private var dragging = false
    private var dragStartX = 0f
    private var dragStartY = 0f

    private val hideRunnable = Runnable {
        cursorVisible = false
        cursorView?.visibility = View.INVISIBLE
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _serviceEnabled.value = true
        refreshDisplayBounds()
        createCursorOverlay()
        applyCursorAccent(OrbitThemeStore.load(applicationContext).primaryArgb.toInt())
        TvServer.start(applicationContext)
        TvKeepAliveService.start(applicationContext)
    }

    fun applyCursorAccent(argb: Int) {
        mainHandler.post {
            cursorView?.setAccent(argb)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        removeCursorOverlay()
        if (instance === this) instance = null
        _serviceEnabled.value = false
        super.onDestroy()
    }

    fun moveRelative(dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) return
        mainHandler.post {
            refreshDisplayBoundsIfZero()
            val scale = (screenHeight / 1080f).coerceIn(0.8f, 2.2f)
            cursorX = (cursorX + dx * scale).coerceIn(4f, (screenWidth - 4).toFloat())
            cursorY = (cursorY + dy * scale).coerceIn(4f, (screenHeight - 4).toFloat())
            showAndPlaceCursor()
        }
    }

    fun moveAbsolute(u: Int, v: Int) {
        mainHandler.post {
            refreshDisplayBounds()
            cursorX = ((u.coerceIn(0, 65535) / 65535f) * screenWidth)
                .coerceIn(4f, (screenWidth - 4).toFloat())
            cursorY = ((v.coerceIn(0, 65535) / 65535f) * screenHeight)
                .coerceIn(4f, (screenHeight - 4).toFloat())
            showAndPlaceCursor()
        }
    }

    fun click(right: Boolean) {
        mainHandler.post {
            showAndPlaceCursor()
            val x = cursorX.roundToInt()
            val y = cursorY.roundToInt()
            cursorView?.pulseClick(right)

            // Non-touchscreen TV apps (Leanback, Compose TV, Settings) handle Accessibility
            // node clicks natively even when injected touchscreen taps are ignored.
            if (performNodeClickAt(x, y, right)) {
                return@post
            }

            val path = Path().apply {
                moveTo(cursorX, cursorY)
                lineTo((cursorX + 1f).coerceAtMost((screenWidth - 1).toFloat()), cursorY)
            }
            val durationMs = if (right) 520L else 70L
            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
            val dispatched = dispatchGesture(
                GestureDescription.Builder().addStroke(stroke).build(),
                object : GestureResultCallback() {
                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (!right) performFocusedNodeClick()
                    }
                },
                mainHandler,
            )
            if (!dispatched && !right) {
                performFocusedNodeClick()
            }
        }
    }

    fun setButton(right: Boolean, down: Boolean) {
        if (right) {
            if (!down) click(right = true)
            return
        }
        mainHandler.post {
            showAndPlaceCursor()
            if (down) {
                dragging = true
                dragStartX = cursorX
                dragStartY = cursorY
            } else if (dragging) {
                dragging = false
                val endX = cursorX
                val endY = cursorY
                val path = Path().apply {
                    moveTo(dragStartX, dragStartY)
                    if (abs(endX - dragStartX) > 2f || abs(endY - dragStartY) > 2f) {
                        lineTo(endX, endY)
                    }
                }
                val stroke = GestureDescription.StrokeDescription(path, 0L, 180L)
                dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
            }
        }
    }

    /**
     * Converts watch bezel rotation into natural scrolling across Android TV lists,
     * Settings menus, and browser pages — both in Air Mouse and Remote modes.
     */
    fun scroll(dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) return
        mainHandler.post {
            refreshDisplayBoundsIfZero()
            val w = screenWidth.toFloat().coerceAtLeast(320f)
            val h = screenHeight.toFloat().coerceAtLeast(240f)
            val cx = if (cursorVisible) cursorX.coerceIn(32f, w - 32f) else w * 0.5f
            val cy = if (cursorVisible) cursorY.coerceIn(32f, h - 32f) else h * 0.5f
            if (cursorVisible) showAndPlaceCursor()

            val px = cx.roundToInt()
            val py = cy.roundToInt()

            val preferTouchScroll = isWebViewAt(px, py)
            if (preferTouchScroll) {
                dispatchScrollGesture(cx, cy, w, h, dx, dy) {
                    if (!performNodeScrollAt(px, py, dx, dy)) {
                        fallbackDpadScroll(dx, dy)
                    }
                }
                return@post
            }

            if (performNodeScrollAt(px, py, dx, dy)) {
                return@post
            }

            dispatchScrollGesture(cx, cy, w, h, dx, dy) {
                fallbackDpadScroll(dx, dy)
            }
        }
    }

    private fun dispatchScrollGesture(
        cx: Float,
        cy: Float,
        w: Float,
        h: Float,
        dx: Int,
        dy: Int,
        onFail: () -> Unit,
    ) {
        // Positive dy = bezel scrolled clockwise / page moves down -> swipe finger UP.
        val distY = dy.coerceIn(-420, 420).toFloat()
        val distX = dx.coerceIn(-420, 420).toFloat()
        val halfY = (distY * 0.5f).coerceIn(-(cy - 20f), (h - 20f) - cy)
        val halfX = (distX * 0.5f).coerceIn(-(cx - 20f), (w - 20f) - cx)

        val startX = (cx + halfX).coerceIn(20f, w - 20f)
        val endX = (cx - halfX).coerceIn(20f, w - 20f)
        val startY = (cy + halfY).coerceIn(20f, h - 20f)
        val endY = (cy - halfY).coerceIn(20f, h - 20f)
        if (abs(endX - startX) < 4f && abs(endY - startY) < 4f) {
            onFail()
            return
        }

        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 165L)
        val ok = dispatchGesture(
            GestureDescription.Builder().addStroke(stroke).build(),
            object : GestureResultCallback() {
                override fun onCancelled(gestureDescription: GestureDescription?) {
                    onFail()
                }
            },
            mainHandler,
        )
        if (!ok) onFail()
    }

    private fun fallbackDpadScroll(dx: Int, dy: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val action = when {
                abs(dy) >= abs(dx) && dy > 0 -> GLOBAL_ACTION_DPAD_DOWN
                abs(dy) >= abs(dx) && dy < 0 -> GLOBAL_ACTION_DPAD_UP
                dx > 0 -> GLOBAL_ACTION_DPAD_RIGHT
                else -> GLOBAL_ACTION_DPAD_LEFT
            }
            if (performGlobalAction(action)) return
        }
        val focusDir = when {
            abs(dy) >= abs(dx) && dy > 0 -> View.FOCUS_DOWN
            abs(dy) >= abs(dx) && dy < 0 -> View.FOCUS_UP
            dx > 0 -> View.FOCUS_RIGHT
            else -> View.FOCUS_LEFT
        }
        moveFocusInTree(focusDir)
    }

    fun handleNav(key: String) {
        when (key) {
            TvNavKey.BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
            TvNavKey.HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
            TvNavKey.DPAD_CENTER -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    performGlobalAction(GLOBAL_ACTION_DPAD_CENTER)
                ) {
                    return
                }
                if (performFocusedNodeClick()) return
                click(right = false)
            }
            TvNavKey.VOL_UP -> adjustVolume(AudioManager.ADJUST_RAISE)
            TvNavKey.VOL_DOWN -> adjustVolume(AudioManager.ADJUST_LOWER)
            TvNavKey.MUTE -> adjustVolume(AudioManager.ADJUST_TOGGLE_MUTE)
            TvNavKey.PLAY_PAUSE -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            TvNavKey.DPAD_UP -> navigateDpad(GLOBAL_ACTION_DPAD_UP, View.FOCUS_UP, 0, -260)
            TvNavKey.DPAD_DOWN -> navigateDpad(GLOBAL_ACTION_DPAD_DOWN, View.FOCUS_DOWN, 0, 260)
            TvNavKey.DPAD_LEFT -> navigateDpad(GLOBAL_ACTION_DPAD_LEFT, View.FOCUS_LEFT, -260, 0)
            TvNavKey.DPAD_RIGHT -> navigateDpad(GLOBAL_ACTION_DPAD_RIGHT, View.FOCUS_RIGHT, 260, 0)
        }
    }

    private fun navigateDpad(globalAction: Int, focusDir: Int, fallbackDx: Int, fallbackDy: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && performGlobalAction(globalAction)) {
            return
        }
        if (moveFocusInTree(focusDir)) return
        scroll(fallbackDx, fallbackDy)
    }

    private fun orderedWindowRoots(): List<AccessibilityNodeInfo> {
        val list = ArrayList<AccessibilityNodeInfo>()
        runCatching {
            windows
                .filter { it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
                .sortedByDescending { it.layer }
                .forEach { w -> w.root?.let { list.add(it) } }
        }
        if (list.isEmpty()) {
            rootInActiveWindow?.let { list.add(it) }
        }
        return list
    }

    private fun deepestNodeAt(root: AccessibilityNodeInfo, x: Int, y: Int): AccessibilityNodeInfo? {
        val rect = Rect()
        root.getBoundsInScreen(rect)
        if (!rect.contains(x, y) || !root.isVisibleToUser) return null
        for (i in (root.childCount - 1) downTo 0) {
            val child = root.getChild(i) ?: continue
            val match = deepestNodeAt(child, x, y)
            if (match != null) return match
        }
        return root
    }

    private fun hasAction(node: AccessibilityNodeInfo, actionId: Int): Boolean =
        node.actionList.any { it.id == actionId }

    private fun performNodeClickAt(x: Int, y: Int, right: Boolean): Boolean {
        val actionId = if (right) {
            AccessibilityNodeInfo.ACTION_LONG_CLICK
        } else {
            AccessibilityNodeInfo.ACTION_CLICK
        }
        for (root in orderedWindowRoots()) {
            val deepest = deepestNodeAt(root, x, y) ?: continue
            var cur: AccessibilityNodeInfo? = deepest
            while (cur != null) {
                val eligible = if (right) {
                    cur.isLongClickable || hasAction(cur, AccessibilityNodeInfo.ACTION_LONG_CLICK)
                } else {
                    cur.isClickable || hasAction(cur, AccessibilityNodeInfo.ACTION_CLICK)
                }
                if (eligible) {
                    if (cur.isFocusable && !cur.isFocused) {
                        cur.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                    }
                    if (cur.performAction(actionId)) return true
                }
                cur = cur.parent
            }
        }
        return false
    }

    private fun performFocusedNodeClick(): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: root.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
            ?: findFocusedInTree(root)
            ?: return false
        var cur: AccessibilityNodeInfo? = focused
        while (cur != null) {
            if (cur.isClickable || hasAction(cur, AccessibilityNodeInfo.ACTION_CLICK)) {
                if (cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            }
            cur = cur.parent
        }
        return false
    }

    private fun findFocusedInTree(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (node.isFocused && node.isVisibleToUser) return node
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(it) }
            }
        }
        return null
    }

    private fun isWebViewAt(x: Int, y: Int): Boolean {
        for (root in orderedWindowRoots()) {
            val pkg = root.packageName?.toString().orEmpty()
            if (pkg.contains("chrome", ignoreCase = true) ||
                pkg.contains("browser", ignoreCase = true) ||
                pkg.contains("firefox", ignoreCase = true) ||
                pkg.contains("silk", ignoreCase = true)
            ) {
                return true
            }
            var cur: AccessibilityNodeInfo? = deepestNodeAt(root, x, y)
            while (cur != null) {
                val cls = cur.className?.toString().orEmpty()
                if (cls.contains("WebView", ignoreCase = true)) return true
                cur = cur.parent
            }
        }
        return false
    }

    private fun performNodeScrollAt(x: Int, y: Int, dx: Int, dy: Int): Boolean {
        val forward = if (abs(dy) >= abs(dx)) dy > 0 else dx > 0
        val primaryAction = if (forward) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        val directionalAction = when {
            abs(dy) >= abs(dx) && dy > 0 -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
            abs(dy) >= abs(dx) && dy < 0 -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
            dx > 0 -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT.id
            else -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT.id
        }

        fun tryScrollNode(node: AccessibilityNodeInfo): Boolean {
            if (hasAction(node, directionalAction) && node.performAction(directionalAction)) {
                return true
            }
            if ((node.isScrollable || hasAction(node, primaryAction)) && node.performAction(primaryAction)) {
                return true
            }
            return false
        }

        for (root in orderedWindowRoots()) {
            var cur: AccessibilityNodeInfo? = deepestNodeAt(root, x, y)
            while (cur != null) {
                if (tryScrollNode(cur)) return true
                cur = cur.parent
            }
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            while (queue.isNotEmpty()) {
                val node = queue.removeFirst()
                if (node.isVisibleToUser && node.isScrollable && tryScrollNode(node)) {
                    return true
                }
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { queue.addLast(it) }
                }
            }
        }
        return false
    }

    private fun moveFocusInTree(direction: Int): Boolean {
        val root = rootInActiveWindow ?: return false
        val current = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findFocusedInTree(root)
        val curRect = Rect()
        current?.getBoundsInScreen(curRect)

        val candidates = ArrayList<Pair<AccessibilityNodeInfo, Rect>>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (node.isVisibleToUser && node.isFocusable && node !== current) {
                val r = Rect()
                node.getBoundsInScreen(r)
                if (!r.isEmpty) candidates.add(node to r)
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(it) }
            }
        }
        if (candidates.isEmpty()) return false
        if (current == null) {
            return candidates.first().first.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        }
        val cx = curRect.centerX()
        val cy = curRect.centerY()
        val best = candidates.filter { (_, r) ->
            when (direction) {
                View.FOCUS_UP -> r.centerY() < cy - 8
                View.FOCUS_DOWN -> r.centerY() > cy + 8
                View.FOCUS_LEFT -> r.centerX() < cx - 8
                View.FOCUS_RIGHT -> r.centerX() > cx + 8
                else -> true
            }
        }.minByOrNull { (_, r) ->
            val dx = (r.centerX() - cx).toLong()
            val dy = (r.centerY() - cy).toLong()
            dx * dx + dy * dy
        } ?: return false
        return best.first.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
    }

    private fun dispatchMediaKey(keyCode: Int) {
        val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    fun insertText(text: String, onResult: (Int) -> Unit) {
        mainHandler.post {
            val status = insertTextOnMain(text)
            onResult(status)
        }
    }

    private fun insertTextOnMain(text: String): Int {
        val root = rootInActiveWindow ?: return copyFallback(text, TvTextStatus.COPIED)
        val target = findEditableNode(root)
        if (target == null) {
            return copyFallback(text, TvTextStatus.COPIED)
        }
        if (target.isPassword) {
            return TvTextStatus.PASSWORD_FIELD
        }
        val existing = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && target.isShowingHintText) {
            ""
        } else {
            target.text?.toString().orEmpty()
        }
        val combined = existing + text
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, combined)
        }
        if (target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            return TvTextStatus.INSERTED
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Orbit", text))
        return if (target.performAction(AccessibilityNodeInfo.ACTION_PASTE)) {
            TvTextStatus.INSERTED
        } else {
            TvTextStatus.COPIED
        }
    }

    private fun copyFallback(text: String, status: Int): Int {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Orbit", text))
        return status
    }

    private fun findEditableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let { focused ->
            if (focused.isEditable) return focused
        }
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var firstEditable: AccessibilityNodeInfo? = null
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (node.isEditable && node.isVisibleToUser) {
                if (node.isFocused) return node
                if (firstEditable == null) firstEditable = node
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let(queue::addLast)
            }
        }
        return firstEditable
    }

    private fun adjustVolume(direction: Int) {
        val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audio.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            direction,
            AudioManager.FLAG_SHOW_UI,
        )
    }

    private fun refreshDisplayBoundsIfZero() {
        if (screenWidth <= 0 || screenHeight <= 0) refreshDisplayBounds()
    }

    private fun refreshDisplayBounds() {
        val wm = (windowManager ?: getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
            ?.also { windowManager = it } ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            screenWidth = bounds.width().coerceAtLeast(320)
            screenHeight = bounds.height().coerceAtLeast(240)
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            screenWidth = metrics.widthPixels.coerceAtLeast(320)
            screenHeight = metrics.heightPixels.coerceAtLeast(240)
        }
    }

    private fun createCursorOverlay() {
        val wm = windowManager ?: return
        if (cursorView != null) return
        val sizePx = (28 * resources.displayMetrics.density).roundToInt().coerceAtLeast(24)
        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = cursorX.roundToInt() - sizePx / 2
            y = cursorY.roundToInt() - sizePx / 2
        }
        val view = CursorOverlayView(this).apply { visibility = View.INVISIBLE }
        runCatching {
            wm.addView(view, params)
            cursorView = view
            cursorParams = params
        }
    }

    private fun removeCursorOverlay() {
        val wm = windowManager
        val view = cursorView
        cursorView = null
        cursorParams = null
        if (wm != null && view != null) {
            runCatching { wm.removeView(view) }
        }
    }

    private fun showAndPlaceCursor() {
        val wm = windowManager ?: return
        val view = cursorView ?: return
        val params = cursorParams ?: return
        val half = params.width / 2
        params.x = cursorX.roundToInt() - half
        params.y = cursorY.roundToInt() - half
        if (!cursorVisible) {
            cursorVisible = true
            view.visibility = View.VISIBLE
        }
        runCatching { wm.updateViewLayout(view, params) }
        mainHandler.removeCallbacks(hideRunnable)
        mainHandler.postDelayed(hideRunnable, CURSOR_IDLE_HIDE_MS)
    }

    private class CursorOverlayView(context: Context) : View(context) {
        private var baseR = 79
        private var baseG = 139
        private var baseB = 255

        private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(95, baseR, baseG, baseB)
            style = Paint.Style.FILL
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(240, baseR, baseG, baseB)
            style = Paint.Style.STROKE
            strokeWidth = 2.5f * resources.displayMetrics.density
        }
        private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        private var clickFlash = false

        fun setAccent(argb: Int) {
            baseR = Color.red(argb)
            baseG = Color.green(argb)
            baseB = Color.blue(argb)
            if (!clickFlash) {
                haloPaint.color = Color.argb(95, baseR, baseG, baseB)
            }
            ringPaint.color = Color.argb(240, baseR, baseG, baseB)
            invalidate()
        }

        fun pulseClick(right: Boolean) {
            haloPaint.color = if (right) {
                Color.argb(170, 255, 180, 90)
            } else {
                Color.argb(180, baseR, baseG, baseB)
            }
            clickFlash = true
            invalidate()
            postDelayed({
                clickFlash = false
                haloPaint.color = Color.argb(95, baseR, baseG, baseB)
                invalidate()
            }, 130L)
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = (minOf(width, height) / 2f) * if (clickFlash) 0.94f else 0.78f
            canvas.drawCircle(cx, cy, r, haloPaint)
            canvas.drawCircle(cx, cy, r * 0.72f, ringPaint)
            canvas.drawCircle(cx, cy, r * 0.28f, corePaint)
        }
    }

    companion object {
        private const val CURSOR_IDLE_HIDE_MS = 6_000L

        @Volatile
        var instance: TvAccessibilityService? = null
            private set

        private val _serviceEnabled = MutableStateFlow(false)
        val serviceEnabled: StateFlow<Boolean> = _serviceEnabled.asStateFlow()
    }
}
