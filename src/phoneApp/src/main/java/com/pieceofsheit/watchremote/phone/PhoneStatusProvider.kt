package com.pieceofsheit.watchremote.phone

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.BatteryManager
import com.pieceofsheit.watchremote.shared.PhoneStatus

object PhoneStatusProvider {
    fun build(context: Context, message: String? = null): PhoneStatus {
        val audio = context.getSystemService(AudioManager::class.java)
            ?: return PhoneStatus(message = message)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val percent = if (max <= 0) {
            0
        } else {
            Math.round(audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / max)
        }
        val ringer = when (audio.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "silent"
            AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
            else -> "normal"
        }
        val notifications = context.getSystemService(NotificationManager::class.java)
        val battery = context.getSystemService(BatteryManager::class.java)
        val batteryPercent = battery
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 0..100 }
            ?: -1
        val dndOn = notifications != null &&
            notifications.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        val nowPlaying = MediaControllerHelper.nowPlaying(context)
        return PhoneStatus(
            connected = true,
            volumePercent = percent,
            ringerMode = ringer,
            torchOn = TorchController.isOn,
            mediaPlaying = MediaControllerHelper.isPlaying(context),
            notificationAccess = NotificationAccess.isGranted(context),
            dndAccess = notifications?.isNotificationPolicyAccessGranted == true,
            cameraPermission = context.checkSelfPermission(Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
            batteryPercent = batteryPercent,
            batteryCharging = battery?.isCharging == true,
            secureLock = PhoneWakeController.hasSecureLock(context),
            recording = Recorder.isRecording,
            recordedSteps = Recorder.stepCount,
            message = message,
            dndOn = dndOn,
            mediaTitle = nowPlaying?.title,
            mediaArtist = nowPlaying?.artist,
            mediaSource = nowPlaying?.packageName ?: "phone",
            freeBytes = runCatching { context.filesDir.usableSpace }.getOrNull(),
            name = PhoneIdentity.name(context),
        )
    }
}
