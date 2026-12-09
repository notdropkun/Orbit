package com.pieceofsheit.watchremote.phone

import com.pieceofsheit.watchremote.shared.RoutineStep
import com.pieceofsheit.watchremote.shared.StepType

object RecorderTiming {
    private const val MIN_DELAY_MS = 150L
    private const val MAX_DELAY_MS = 10_000

    fun delayFor(elapsedMs: Long): Int? {
        if (elapsedMs < MIN_DELAY_MS) return null
        return elapsedMs.coerceAtMost(MAX_DELAY_MS.toLong()).toInt()
    }
}

object RecorderMerge {
    private const val SCROLL_WINDOW_MS = 400L
    private const val TEXT_WINDOW_MS = 700L

    fun shouldMergeScroll(
        previous: RoutineStep?,
        previousAtMs: Long,
        nowMs: Long,
        selector: String,
    ): Boolean = previous != null &&
        previous.type in setOf(
            StepType.ACCESSIBILITY_SCROLL_FORWARD,
            StepType.ACCESSIBILITY_SCROLL_BACKWARD,
        ) &&
        previous.selector == selector &&
        nowMs - previousAtMs in 0..SCROLL_WINDOW_MS

    fun shouldMergeText(
        previous: RoutineStep?,
        previousAtMs: Long,
        nowMs: Long,
        selector: String,
    ): Boolean = previous != null &&
        previous.type == StepType.ACCESSIBILITY_SET_TEXT &&
        previous.selector == selector &&
        nowMs - previousAtMs in 0..TEXT_WINDOW_MS
}

object RecorderFilter {
    fun isIgnoredPackage(
        pkg: String?,
        ownPackage: String,
        imePackages: Set<String>,
        homePackage: String?,
    ): Boolean {
        if (pkg.isNullOrBlank()) return true
        return pkg == ownPackage || pkg in imePackages || pkg == homePackage
    }

    fun isPasswordInput(className: String?, isPassword: Boolean): Boolean =
        isPassword || className?.contains("Password", ignoreCase = true) == true
}

class RecorderState {
    var isRecording: Boolean = false
        private set

    fun start(): Boolean {
        if (isRecording) return false
        isRecording = true
        return true
    }

    fun stop(): Boolean {
        if (!isRecording) return false
        isRecording = false
        return true
    }
}
