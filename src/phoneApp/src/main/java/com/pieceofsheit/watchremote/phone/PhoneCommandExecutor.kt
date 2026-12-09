package com.pieceofsheit.watchremote.phone

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.VibrationEffect
import android.provider.Settings
import com.pieceofsheit.watchremote.shared.Routine
import com.pieceofsheit.watchremote.shared.RoutineStep
import com.pieceofsheit.watchremote.shared.RoutineValidator
import com.pieceofsheit.watchremote.shared.StepType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

data class StepResult(
    val ok: Boolean,
    val message: String,
)

class PhoneCommandExecutor(context: Context) {
    private val app = context.applicationContext

    suspend fun executeStep(
        type: String,
        value: Int? = null,
        text: String? = null,
    ): StepResult = withContext(Dispatchers.Main.immediate) {
        when (type) {
            StepType.VOLUME_UP -> {
                val audio = audio() ?: return@withContext noAudio()
                audio.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_RAISE,
                    AudioManager.FLAG_SHOW_UI,
                )
                StepResult(true, "Volume ${volumePercent(audio)}%")
            }

            StepType.VOLUME_DOWN -> {
                val audio = audio() ?: return@withContext noAudio()
                audio.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_LOWER,
                    AudioManager.FLAG_SHOW_UI,
                )
                StepResult(true, "Volume ${volumePercent(audio)}%")
            }

            StepType.VOLUME_SET -> {
                val audio = audio() ?: return@withContext noAudio()
                val percent = (value ?: 50).coerceIn(0, 100)
                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val target = Math.round(max * percent / 100f)
                audio.setStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    target,
                    AudioManager.FLAG_SHOW_UI,
                )
                StepResult(true, "Volume $percent%")
            }

            StepType.VOLUME_MUTE -> changeMute(AudioManager.ADJUST_MUTE)
            StepType.VOLUME_UNMUTE -> changeMute(AudioManager.ADJUST_UNMUTE)
            StepType.VOLUME_MUTE_TOGGLE -> changeMute(AudioManager.ADJUST_TOGGLE_MUTE)

            StepType.RINGER_NORMAL -> setRinger(
                AudioManager.RINGER_MODE_NORMAL,
                "Ringer: normal",
            )

            StepType.RINGER_VIBRATE -> setRinger(
                AudioManager.RINGER_MODE_VIBRATE,
                "Ringer: vibrate",
            )

            StepType.RINGER_SILENT -> {
                if (!DndAccess.isGranted(app)) {
                    StepResult(false, "Grant Do Not Disturb access on the phone")
                } else {
                    setRinger(AudioManager.RINGER_MODE_SILENT, "Ringer: silent")
                }
            }

            StepType.DND_ON -> setDnd(true)
            StepType.DND_OFF -> setDnd(false)

            StepType.FLASHLIGHT_ON -> setTorch(true, "Flashlight on")
            StepType.FLASHLIGHT_OFF -> setTorch(false, "Flashlight off")
            StepType.FLASHLIGHT_TOGGLE -> {
                val turnOn = !TorchController.isOn
                setTorch(turnOn, if (turnOn) "Flashlight on" else "Flashlight off")
            }

            StepType.MEDIA_PLAY -> media(StepType.MEDIA_PLAY, "Playing")
            StepType.MEDIA_PAUSE -> media(StepType.MEDIA_PAUSE, "Paused")
            StepType.MEDIA_PLAY_PAUSE -> media(StepType.MEDIA_PLAY_PAUSE, "Play/pause sent")
            StepType.MEDIA_NEXT -> media(StepType.MEDIA_NEXT, "Next track")
            StepType.MEDIA_PREV -> media(StepType.MEDIA_PREV, "Previous track")
            StepType.MEDIA_STOP -> media(StepType.MEDIA_STOP, "Stopped")
            StepType.MEDIA_FAST_FORWARD -> media(StepType.MEDIA_FAST_FORWARD, "Fast forward")
            StepType.MEDIA_REWIND -> media(StepType.MEDIA_REWIND, "Rewind")

            StepType.OPEN_APP -> openApp(text)
            StepType.OPEN_URL -> openUrl(text)
            StepType.BRIGHTNESS_SET -> setBrightness(value ?: 50)

            StepType.FIND_PHONE_START -> {
                if (FindPhoneController.start(app)) {
                    StepResult(true, "Ringing phone for 30s")
                } else {
                    StepResult(false, "Could not start ringing")
                }
            }

            StepType.FIND_PHONE_STOP -> {
                FindPhoneController.stop()
                StepResult(true, "Stopped ringing")
            }

            StepType.VIBRATE -> {
                val millis = (value ?: 500).coerceIn(50, 5_000)
                val vibrator = VibratorHelper.get(app)
                if (vibrator?.hasVibrator() == true) {
                    vibrator.vibrate(
                        VibrationEffect.createOneShot(
                            millis.toLong(),
                            VibrationEffect.DEFAULT_AMPLITUDE,
                        ),
                    )
                    StepResult(true, "Vibrated ${millis}ms")
                } else {
                    StepResult(false, "No vibrator available")
                }
            }

            StepType.DELAY -> {
                val millis = (value ?: 1_000).coerceIn(
                    RoutineValidator.MIN_DELAY_MS,
                    RoutineValidator.MAX_DELAY_MS,
                )
                delay(millis.toLong())
                StepResult(true, "Waited ${millis}ms")
            }

            StepType.LOCK_PHONE -> {
                if (!AccessibilityController.isReady()) {
                    StepResult(false, "Enable Accessibility on the phone")
                } else if (AccessibilityController.lockScreen()) {
                    StepResult(true, "Phone locked")
                } else {
                    StepResult(false, "Android could not lock the phone")
                }
            }

            StepType.CLOSE_ALL_APPS -> AccessibilityController.clearAllRecents()
            StepType.MINIMIZE_ALL_APPS -> AccessibilityController.goHome()

            StepType.WAKE_PHONE -> {
                PhoneWakeController.wake(app)
                StepResult(true, "Phone screen woken")
            }

            StepType.UNLOCK_PHONE -> {
                val secure = PlaybackPolicy.secureLockMessage(
                    PhoneWakeController.isLockedNow(app),
                )
                when {
                    secure != null -> StepResult(false, secure)
                    !AccessibilityController.isReady() ->
                        StepResult(false, "Enable Accessibility on the phone")
                    else -> {
                        PhoneWakeController.wake(app)
                        if (PhoneWakeController.dismissKeyguard(app)) {
                            PhoneWakeController.waitForKeyguard(app)
                            StepResult(true, "Unlock requested")
                        } else {
                            StepResult(false, "Could not request unlock")
                        }
                    }
                }
            }

            else -> StepResult(false, "Unknown action: $type")
        }
    }

    suspend fun executeStep(step: RoutineStep): StepResult = when (step.type) {
        StepType.ACCESSIBILITY_CLICK -> accessibility { AccessibilityController.click(step) }
        StepType.ACCESSIBILITY_LONG_CLICK -> accessibility {
            AccessibilityController.longClick(step)
        }
        StepType.ACCESSIBILITY_SET_TEXT -> accessibility { AccessibilityController.setText(step) }
        StepType.ACCESSIBILITY_SCROLL_FORWARD -> accessibility {
            AccessibilityController.scroll(step, forward = true)
        }
        StepType.ACCESSIBILITY_SCROLL_BACKWARD -> accessibility {
            AccessibilityController.scroll(step, forward = false)
        }
        else -> executeStep(step.type, step.value, step.text)
    }

    suspend fun runRoutine(routine: Routine): StepResult =
        withContext(Dispatchers.Main.immediate) {
            RoutineValidator.validate(routine)?.let { error ->
                return@withContext StepResult(false, error)
            }
            val rounds = routine.repeat.coerceIn(1, 20)
            repeat(rounds) { round ->
                var prepared = false
                for ((index, step) in routine.steps.withIndex()) {
                    if (!prepared && step.type.startsWith("ACCESSIBILITY_")) {
                        val failure = prepareForAccessibility()
                        if (failure != null) {
                            return@withContext stopped(routine, round, rounds, index, failure)
                        }
                        prepared = true
                    }
                    val result = executeStep(step)
                    if (!result.ok) {
                        return@withContext stopped(routine, round, rounds, index, result.message)
                    }
                }
            }
            val repeatText = if (rounds > 1) " (×$rounds)" else ""
            StepResult(true, "Routine: ${routine.name}$repeatText")
        }

    private fun accessibility(action: () -> StepResult): StepResult =
        if (AccessibilityController.isReady()) {
            action()
        } else {
            StepResult(false, "Enable Accessibility on the phone")
        }

    private suspend fun prepareForAccessibility(): String? {
        PhoneWakeController.wake(app)
        PlaybackPolicy.secureLockMessage(PhoneWakeController.isLockedNow(app))?.let { return it }
        if (!AccessibilityController.isReady()) return "Enable Accessibility on the phone"
        PhoneWakeController.dismissKeyguard(app)
        PhoneWakeController.waitForKeyguard(app)
        return null
    }

    private fun stopped(
        routine: Routine,
        round: Int,
        rounds: Int,
        index: Int,
        message: String,
    ): StepResult {
        val roundText = if (rounds > 1) " (round ${round + 1}/$rounds)" else ""
        return StepResult(
            false,
            "Routine '${routine.name}'$roundText stopped at step ${index + 1}: $message",
        )
    }

    private fun audio(): AudioManager? = app.getSystemService(AudioManager::class.java)

    private fun noAudio(): StepResult = StepResult(false, "Audio service unavailable")

    private fun setRinger(mode: Int, message: String): StepResult {
        val audio = audio() ?: return noAudio()
        return try {
            audio.ringerMode = mode
            StepResult(true, message)
        } catch (_: SecurityException) {
            StepResult(false, "Android blocked changing the ringer mode")
        } catch (_: Exception) {
            StepResult(false, "Could not change the ringer mode")
        }
    }

    private fun changeMute(adjustment: Int): StepResult {
        val audio = audio() ?: return noAudio()
        return try {
            audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                adjustment,
                AudioManager.FLAG_SHOW_UI,
            )
            val muted = audio.isStreamMute(AudioManager.STREAM_MUSIC)
            StepResult(true, if (muted) "Muted" else "Volume ${volumePercent(audio)}%")
        } catch (_: Exception) {
            StepResult(false, "Could not change mute state")
        }
    }

    private fun setDnd(enabled: Boolean): StepResult {
        if (!DndAccess.isGranted(app)) {
            return StepResult(false, "Grant Do Not Disturb access on the phone")
        }
        val manager = app.getSystemService(NotificationManager::class.java)
            ?: return StepResult(false, "Notification service unavailable")
        return try {
            manager.setInterruptionFilter(
                if (enabled) {
                    NotificationManager.INTERRUPTION_FILTER_NONE
                } else {
                    NotificationManager.INTERRUPTION_FILTER_ALL
                },
            )
            StepResult(true, if (enabled) "Do Not Disturb on" else "Do Not Disturb off")
        } catch (_: SecurityException) {
            StepResult(false, "Android blocked changing Do Not Disturb")
        }
    }

    private fun openApp(packageName: String?): StepResult {
        if (packageName.isNullOrBlank()) {
            return StepResult(false, "No app selected")
        }
        val launch = app.packageManager.getLaunchIntentForPackage(packageName)
            ?: return StepResult(false, "App not found or not launchable")
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            app.startActivity(launch)
            StepResult(true, "Opened ${appLabel(packageName)}")
        } catch (_: ActivityNotFoundException) {
            StepResult(false, "App not found")
        } catch (_: Exception) {
            StepResult(false, "Android blocked opening the app")
        }
    }

    private fun openUrl(url: String?): StepResult {
        if (url.isNullOrBlank()) {
            return StepResult(false, "No URL set")
        }
        val uri = runCatching { Uri.parse(url.trim()) }.getOrNull()
            ?: return StepResult(false, "Invalid URL")
        if (uri.scheme?.lowercase() !in listOf("http", "https")) {
            return StepResult(false, "Only http and https links are supported")
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            app.startActivity(intent)
            StepResult(true, "Opened link")
        } catch (_: ActivityNotFoundException) {
            StepResult(false, "No browser found")
        } catch (_: Exception) {
            StepResult(false, "Android blocked opening the link")
        }
    }

    private fun setBrightness(percent: Int): StepResult {
        if (!Settings.System.canWrite(app)) {
            return StepResult(false, "Grant Modify system settings on the phone")
        }
        val safePercent = percent.coerceIn(0, 100)
        val value = (255 * safePercent / 100).coerceAtLeast(1)
        return try {
            Settings.System.putInt(
                app.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            )
            Settings.System.putInt(
                app.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                value,
            )
            StepResult(true, "Brightness $safePercent%")
        } catch (_: Exception) {
            StepResult(false, "Could not change brightness")
        }
    }

    private fun appLabel(packageName: String): String = runCatching {
        val info = app.packageManager.getApplicationInfo(packageName, 0)
        app.packageManager.getApplicationLabel(info).toString()
    }.getOrDefault(packageName)

    private fun setTorch(on: Boolean, message: String): StepResult {
        if (app.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return StepResult(false, "Grant camera permission on the phone")
        }
        return if (TorchController.set(app, on)) {
            StepResult(true, message)
        } else {
            StepResult(false, "Flashlight unavailable (camera may be in use)")
        }
    }

    private fun media(action: String, label: String): StepResult {
        val viaSession = MediaControllerHelper.control(app, action)
        return StepResult(
            true,
            if (viaSession) label else "$label (media key sent)",
        )
    }

    private fun volumePercent(audio: AudioManager): Int {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max <= 0) return 0
        return Math.round(
            audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / max,
        )
    }
}
