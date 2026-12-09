package com.pieceofsheit.watchremote.phone

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator

/**
 * Rings the phone at full alarm volume and vibrates for 30 seconds.
 * Uses a looping MediaPlayer so short alarm sounds keep repeating.
 */
object FindPhoneController {
    private const val RING_MILLIS = 30_000L

    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val stopRunnable = Runnable { stop() }

    @Synchronized
    fun start(context: Context): Boolean {
        stop()
        val app = context.applicationContext

        try {
            val audio = app.getSystemService(AudioManager::class.java)
            if (audio != null) {
                val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                audio.setStreamVolume(AudioManager.STREAM_ALARM, max, 0)
            }
        } catch (_: Exception) {
        }

        var played = false
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        if (uri != null) {
            try {
                player = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    setDataSource(app, uri)
                    isLooping = true
                    setWakeMode(app, PowerManager.PARTIAL_WAKE_LOCK)
                    prepare()
                    start()
                }
                played = true
            } catch (_: Exception) {
                player?.release()
                player = null
            }
        }

        val vib = VibratorHelper.get(app)
        val canVibrate = vib?.hasVibrator() == true
        if (vib != null && canVibrate) {
            try {
                vib.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 500), 0))
                vibrator = vib
            } catch (_: Exception) {
            }
        }

        try {
            val power = app.getSystemService(PowerManager::class.java)
            wakeLock = power?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "WatchRemote:FindPhone",
            )?.apply { acquire(RING_MILLIS + 2_000L) }
        } catch (_: Exception) {
        }

        handler.postDelayed(stopRunnable, RING_MILLIS)
        return played || canVibrate
    }

    @Synchronized
    fun stop() {
        handler.removeCallbacks(stopRunnable)

        try {
            player?.stop()
        } catch (_: Exception) {
        }
        player?.release()
        player = null

        try {
            vibrator?.cancel()
        } catch (_: Exception) {
        }
        vibrator = null

        wakeLock?.let { lock ->
            if (lock.isHeld) {
                try {
                    lock.release()
                } catch (_: Exception) {
                }
            }
        }
        wakeLock = null
    }
}
