package com.pieceofsheit.watchremote.phone

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler

/**
 * Owns the rear torch. Tracks the real state through a CameraManager callback so
 * the status sent back to the watch is accurate.
 */
object TorchController {
    @Volatile
    var isOn: Boolean = false
        private set

    private var callbackRegistered = false

    fun ensureCallback(context: Context) {
        if (callbackRegistered) return
        val manager = context.applicationContext
            .getSystemService(CameraManager::class.java) ?: return
        try {
            manager.registerTorchCallback(
                object : CameraManager.TorchCallback() {
                    override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                        isOn = enabled
                    }

                    override fun onTorchModeUnavailable(cameraId: String) {
                        isOn = false
                    }
                },
                Handler(context.mainLooper),
            )
            callbackRegistered = true
        } catch (_: Exception) {
            // Camera may be unavailable; the next set() attempt will report the problem.
        }
    }

    fun set(context: Context, enable: Boolean): Boolean {
        val app = context.applicationContext
        if (app.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        ensureCallback(app)
        val manager = app.getSystemService(CameraManager::class.java) ?: return false
        return try {
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return false
            manager.setTorchMode(cameraId, enable)
            isOn = enable
            true
        } catch (_: SecurityException) {
            false
        } catch (_: CameraAccessException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun toggle(context: Context): Boolean = set(context, !isOn)
}
