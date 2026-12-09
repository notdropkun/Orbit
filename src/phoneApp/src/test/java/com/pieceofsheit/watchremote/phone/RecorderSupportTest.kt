package com.pieceofsheit.watchremote.phone

import com.pieceofsheit.watchremote.shared.RoutineStep
import com.pieceofsheit.watchremote.shared.StepType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecorderSupportTest {
    @Test fun shortPausesAreDroppedAndLongPausesClamp() {
        assertNull(RecorderTiming.delayFor(149))
        assertEquals(150, RecorderTiming.delayFor(150))
        assertEquals(10_000, RecorderTiming.delayFor(60_000))
    }

    @Test fun repeatedScrollsMergeInsideTheWindow() {
        val previous = RoutineStep(StepType.ACCESSIBILITY_SCROLL_FORWARD, selector = "a")
        assertTrue(RecorderMerge.shouldMergeScroll(previous, 1_000, 1_399, "a"))
        assertFalse(RecorderMerge.shouldMergeScroll(previous, 1_000, 1_401, "a"))
        assertFalse(RecorderMerge.shouldMergeScroll(previous, 1_000, 1_200, "b"))
    }

    @Test fun textChangesMergeInsideTheWindow() {
        val previous = RoutineStep(StepType.ACCESSIBILITY_SET_TEXT, selector = "a")
        assertTrue(RecorderMerge.shouldMergeText(previous, 1_000, 1_699, "a"))
        assertFalse(RecorderMerge.shouldMergeText(previous, 1_000, 1_701, "a"))
    }

    @Test fun ownAppImeAndLauncherAreIgnored() {
        assertTrue(RecorderFilter.isIgnoredPackage("com.pieceofsheit.watchremote", "com.pieceofsheit.watchremote", emptySet(), "com.launcher"))
        assertTrue(RecorderFilter.isIgnoredPackage("com.ime", "com.pieceofsheit.watchremote", setOf("com.ime"), "com.launcher"))
        assertTrue(RecorderFilter.isIgnoredPackage("com.launcher", "com.pieceofsheit.watchremote", emptySet(), "com.launcher"))
        assertFalse(RecorderFilter.isIgnoredPackage("com.app", "com.pieceofsheit.watchremote", emptySet(), "com.launcher"))
    }

    @Test fun passwordFieldsAreRejected() {
        assertTrue(RecorderFilter.isPasswordInput("android.widget.EditText", true))
        assertFalse(RecorderFilter.isPasswordInput("android.widget.EditText", false))
        assertTrue(RecorderFilter.isPasswordInput("com.app.PasswordEditText", false))
        assertFalse(RecorderFilter.isPasswordInput("android.widget.Button", false))
    }

    @Test fun startingTwiceKeepsTheRecording() {
        val state = RecorderState()
        assertTrue(state.start())
        assertFalse(state.start())
        assertTrue(state.isRecording)
        assertTrue(state.stop())
        assertFalse(state.stop())
    }
}
