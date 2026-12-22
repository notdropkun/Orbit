package com.pieceofsheit.watchremote.shared

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

enum class OrbitCue {
    CONNECTING,
    CONNECTED,
    DISCONNECTED,
    DISCOVERED,
    TAP,
    FOCUS,
    TOGGLE,
    INSPECT;

    /**
     * Cues that describe the state of a link. Two of these can arrive within a few
     * milliseconds of each other during a reconnect, so only one may sound at a time.
     */
    val isStatus: Boolean
        get() = this == CONNECTING || this == CONNECTED || this == DISCONNECTED || this == DISCOVERED
}

/**
 * Suppresses the same cue fired twice inside [minIntervalMs].
 *
 * Several code paths legitimately report one event — the BLE server's own connect
 * callback and the authenticated-session callback both played [OrbitCue.CONNECTED],
 * which doubled the chime. A gate is cheaper and more honest than auditing every
 * call site forever.
 */
class OrbitCueGate(
    private val minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
    private val clock: () -> Long = { android.os.SystemClock.uptimeMillis() },
) {
    private val lastPlayedAt = mutableMapOf<OrbitCue, Long>()

    fun allow(cue: OrbitCue, nowMs: Long = clock()): Boolean {
        val previous = lastPlayedAt[cue]
        if (previous != null && nowMs - previous < minIntervalMs) return false
        lastPlayedAt[cue] = nowMs
        return true
    }

    fun reset() = lastPlayedAt.clear()

    companion object {
        const val DEFAULT_MIN_INTERVAL_MS = 40L
    }
}

/**
 * Orbit's cue player.
 *
 * The four cues the listener meets at a link boundary — connecting, connected,
 * disconnected and inspect — are recorded instruments shipped in `res/raw`.
 * Everything else is still synthesized in memory, so there is no asset weight for
 * the micro-ticks nobody consciously hears.
 */
object OrbitSoundEngine {
    private const val PREFS_NAME = "orbit_sound_prefs"
    private const val KEY_ENABLED = "sound_enabled"

    @Volatile
    private var pool: SoundPool? = null
    private val cueIds = mutableMapOf<OrbitCue, Int>()
    private val lock = Any()
    private val gate = OrbitCueGate()

    /** Stream id of the status cue currently sounding, so a new one can cut it off. */
    private var activeStatusStream = 0

    fun isEnabled(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }

    fun warmUp(context: Context) {
        val app = context.applicationContext
        if (isEnabled(app)) ensureLoaded(app)
    }

    fun play(context: Context, cue: OrbitCue, volume: Float = 0.6f) {
        val app = context.applicationContext
        if (!isEnabled(app)) return
        if (isDeviceSilenced(app)) return
        if (!gate.allow(cue)) return
        ensureLoaded(app)
        val activePool = pool ?: return
        val soundId = synchronized(lock) { cueIds[cue] } ?: return
        val v = volume.coerceIn(0f, 1f)
        val stream = runCatching { activePool.play(soundId, v, v, 1, 0, 1f) }.getOrDefault(0)
        if (cue.isStatus && stream != 0) {
            synchronized(lock) {
                val previous = activeStatusStream
                activeStatusStream = stream
                if (previous != 0 && previous != stream) runCatching { activePool.stop(previous) }
            }
        }
    }

    /**
     * A watch in silent mode should be silent. Sonification is muted by the system
     * on most devices already; this makes it true everywhere.
     */
    private fun isDeviceSilenced(context: Context): Boolean {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return runCatching { audio.ringerMode == AudioManager.RINGER_MODE_SILENT }.getOrDefault(false)
    }

    /** Recorded cue assets, or 0 for cues that are still synthesized. */
    internal fun recordedResource(cue: OrbitCue): Int = when (cue) {
        OrbitCue.CONNECTING -> R.raw.orbit_connecting
        OrbitCue.CONNECTED -> R.raw.orbit_connected
        OrbitCue.DISCONNECTED -> R.raw.orbit_disconnected
        OrbitCue.INSPECT -> R.raw.orbit_inspect
        else -> 0
    }

    private fun ensureLoaded(context: Context) {
        if (pool != null) return
        synchronized(lock) {
            if (pool != null) return
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val sp = SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(attrs)
                .build()
            val cacheDir = File(context.cacheDir, "orbit_cues").apply { mkdirs() }
            for (cue in OrbitCue.entries) {
                val recorded = recordedResource(cue)
                cueIds[cue] = if (recorded != 0) {
                    sp.load(context, recorded, 1)
                } else {
                    val pcm = synthesizeCuePcm(cue)
                    val wav = wrapWav(pcm, SAMPLE_RATE)
                    val file = File(cacheDir, "${cue.name.lowercase()}.wav")
                    file.writeBytes(wav)
                    sp.load(file.absolutePath, 1)
                }
            }
            pool = sp
        }
    }

    fun release() {
        synchronized(lock) {
            runCatching { pool?.release() }
            pool = null
            cueIds.clear()
            activeStatusStream = 0
            gate.reset()
        }
    }

    internal const val SAMPLE_RATE = 24_000

    /**
     * Synthesized fallback PCM for each cue.
     *
     * The four cues in [recordedResource] ship as recorded assets and never reach
     * this function on a real device; their cases here exist so the engine still
     * makes a sound if an asset is ever stripped, and so the cue set stays total.
     */
    internal fun synthesizeCuePcm(cue: OrbitCue): ShortArray = when (cue) {
        // Fallback for the recorded soft shimmer.
        OrbitCue.CONNECTING -> concatNotes(
            note(freq = 880f, durationMs = 55, gain = 0.25f, harmonic2 = 0.2f),
        )
        // Fallback for the recorded single bell.
        OrbitCue.CONNECTED -> concatNotes(
            note(freq = 1046.5f, durationMs = 95, gain = 0.34f, harmonic2 = 0.28f),
            silence(12),
            note(freq = 1567.98f, durationMs = 175, gain = 0.36f, harmonic2 = 0.22f),
        )
        // Fallback for the recorded bell pitched a fifth down.
        OrbitCue.DISCONNECTED -> concatNotes(
            note(freq = 783.99f, durationMs = 90, gain = 0.30f, harmonic2 = 0.14f),
            silence(15),
            note(freq = 523.25f, durationMs = 155, gain = 0.26f, harmonic2 = 0.10f),
        )
        // Crisp futuristic radar chime when a new unpaired TV appears.
        OrbitCue.DISCOVERED -> concatNotes(
            note(freq = 1318.51f, durationMs = 70, gain = 0.32f, harmonic2 = 0.25f),
            silence(18),
            note(freq = 1975.53f, durationMs = 165, gain = 0.34f, harmonic2 = 0.20f),
        )
        // Ultra-subtle tactile UI glass tap.
        OrbitCue.TAP -> concatNotes(
            note(freq = 1180f, durationMs = 24, gain = 0.18f, harmonic2 = 0.12f),
        )
        // Soft tvOS-style micro-tick for D-pad focus navigation.
        OrbitCue.FOCUS -> concatNotes(
            note(freq = 640f, durationMs = 16, gain = 0.14f, harmonic2 = 0.08f),
        )
        // Crisp two-tone flip for toggles and confirmed actions.
        OrbitCue.TOGGLE -> concatNotes(
            note(freq = 920f, durationMs = 32, gain = 0.22f, harmonic2 = 0.16f),
            silence(8),
            note(freq = 1380f, durationMs = 46, gain = 0.24f, harmonic2 = 0.18f),
        )
        // Fallback for the recorded page turn.
        OrbitCue.INSPECT -> concatNotes(
            note(freq = 520f, durationMs = 90, gain = 0.16f, harmonic2 = 0.05f),
        )
    }

    private fun note(
        freq: Float,
        durationMs: Int,
        gain: Float,
        harmonic2: Float,
    ): ShortArray {
        val count = (SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(count)
        val attackSamples = (count * 0.08f).coerceAtLeast(12f)
        for (i in 0 until count) {
            val t = i.toFloat() / SAMPLE_RATE
            val env = if (i < attackSamples) {
                i / attackSamples
            } else {
                val decayProgress = (i - attackSamples) / (count - attackSamples).coerceAtLeast(1f)
                exp(-4.2 * decayProgress).toFloat()
            }
            val wave = sin(2.0 * PI * freq * t).toFloat() +
                harmonic2 * sin(4.0 * PI * freq * t).toFloat()
            val sample = (wave * env * gain * 32767f).toInt().coerceIn(-32767, 32767)
            out[i] = sample.toShort()
        }
        return out
    }

    private fun silence(durationMs: Int): ShortArray =
        ShortArray((SAMPLE_RATE * durationMs) / 1000)

    private fun concatNotes(vararg parts: ShortArray): ShortArray {
        val total = parts.sumOf { it.size }
        val out = ShortArray(total)
        var offset = 0
        for (part in parts) {
            System.arraycopy(part, 0, out, offset, part.size)
            offset += part.size
        }
        return out
    }

    internal fun wrapWav(pcm: ShortArray, sampleRate: Int): ByteArray {
        val dataSize = pcm.size * 2
        val out = ByteArrayOutputStream(44 + dataSize)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + dataSize)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16) // PCM chunk size
        header.putShort(1) // PCM format
        header.putShort(1) // Mono
        header.putInt(sampleRate)
        header.putInt(sampleRate * 2) // Byte rate
        header.putShort(2) // Block align
        header.putShort(16) // Bits per sample
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataSize)
        out.write(header.array())
        val body = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcm) body.putShort(s)
        out.write(body.array())
        return out.toByteArray()
    }
}
