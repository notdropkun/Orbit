package com.pieceofsheit.watchremote.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrbitSoundEngineTest {

    private val recordedCues = listOf(
        OrbitCue.CONNECTING,
        OrbitCue.CONNECTED,
        OrbitCue.DISCONNECTED,
        OrbitCue.INSPECT,
    )

    private val synthesizedCues = listOf(
        OrbitCue.DISCOVERED,
        OrbitCue.TAP,
        OrbitCue.FOCUS,
        OrbitCue.TOGGLE,
    )

    @Test
    fun recordedCuesResolveToDistinctRawAssets() {
        val ids = recordedCues.map { OrbitSoundEngine.recordedResource(it) }
        ids.forEach { id ->
            assertNotEquals("recorded cue must map to a res/raw asset", 0, id)
        }
        assertEquals("each recorded cue needs its own asset", ids.size, ids.toSet().size)
    }

    @Test
    fun synthesizedCuesHaveNoRecordedAsset() {
        synthesizedCues.forEach { cue ->
            assertEquals(cue.name, 0, OrbitSoundEngine.recordedResource(cue))
        }
    }

    @Test
    fun onlyLinkStatesAreStatusCues() {
        assertEquals(
            setOf(
                OrbitCue.CONNECTING,
                OrbitCue.CONNECTED,
                OrbitCue.DISCONNECTED,
                OrbitCue.DISCOVERED,
            ),
            OrbitCue.entries.filter { it.isStatus }.toSet(),
        )
        assertFalse(OrbitCue.INSPECT.isStatus)
        assertFalse(OrbitCue.TAP.isStatus)
    }

    @Test
    fun everyCueHasPlayableFallbackAudio() {
        for (cue in OrbitCue.entries) {
            val pcm = OrbitSoundEngine.synthesizeCuePcm(cue)
            assertTrue("${cue.name} produced no samples", pcm.isNotEmpty())
            assertTrue("${cue.name} is silent", pcm.any { it.toInt() != 0 })
        }
    }

    @Test
    fun gateSuppressesRepeatsInsideTheWindow() {
        val gate = OrbitCueGate(minIntervalMs = 40)
        assertTrue(gate.allow(OrbitCue.CONNECTED, nowMs = 1_000))
        assertFalse("duplicate inside 40 ms must be dropped", gate.allow(OrbitCue.CONNECTED, nowMs = 1_039))
        assertTrue("a new cue after the window must play", gate.allow(OrbitCue.CONNECTED, nowMs = 1_040))
    }

    @Test
    fun gateTreatsCuesIndependently() {
        val gate = OrbitCueGate(minIntervalMs = 40)
        assertTrue(gate.allow(OrbitCue.CONNECTING, nowMs = 500))
        assertTrue("a different cue is not a duplicate", gate.allow(OrbitCue.CONNECTED, nowMs = 501))
        assertFalse(gate.allow(OrbitCue.CONNECTING, nowMs = 502))
    }

    @Test
    fun gateResetAllowsTheSameCueAgain() {
        val gate = OrbitCueGate(minIntervalMs = 40)
        assertTrue(gate.allow(OrbitCue.DISCONNECTED, nowMs = 700))
        assertFalse(gate.allow(OrbitCue.DISCONNECTED, nowMs = 720))
        gate.reset()
        assertTrue(gate.allow(OrbitCue.DISCONNECTED, nowMs = 721))
    }
}
