package com.pieceofsheit.watchremote.wear

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Visible tile action for Windows commands. Starts BLE only while the action runs.
 */
class QuickActionActivity : ComponentActivity() {
    private var route: QuickRoute.PcCommand? = null
    private var bleStarted = false
    private var sent = false
    private var actionJob: Job? = null
    private var message by mutableStateOf("Connecting to PC…")
    private var showOpenOrbit by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The 8 s connect wait is longer than the default screen timeout.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        when (val parsed = QuickRouteParser.parse(intent?.dataString)) {
            null -> {
                finish()
                return
            }
            QuickRoute.AirMouse, QuickRoute.Tv, QuickRoute.TvAirMouse -> {
                openOrbit(parsed)
                return
            }
            is QuickRoute.PcCommand -> route = parsed
            else -> {
                finish()
                return
            }
        }

        if (!BlePermissions.granted(this)) {
            message = "Bluetooth permission is off"
            showOpenOrbit = true
        }

        setContent {
            OrbitTheme {
                QuickActionScreen(
                    message = message,
                    showOpenOrbit = showOpenOrbit,
                    onOpenOrbit = { openOrbit(QuickRoute.Hub) },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val command = route ?: return
        if (sent) {
            finish()
            return
        }
        if (!BlePermissions.granted(this)) return
        if (bleStarted) return

        message = "Connecting to PC…"
        showOpenOrbit = false
        bleStarted = true
        BleServer.start(this)
        actionJob = lifecycleScope.launch {
            val deadline = System.currentTimeMillis() + 8_000
            while (BleServer.state.value.link != LinkState.Connected) {
                val state = BleServer.state.value
                if (state.link == LinkState.NotPaired || System.currentTimeMillis() >= deadline) {
                    fail(state.error ?: "PC not connected")
                    return@launch
                }
                delay(100)
            }

            if (!BleServer.send(PcPacket.command(command.command))) {
                fail(BleServer.state.value.error ?: "PC not connected")
                return@launch
            }

            sent = true
            message = "Sent"
            delay(1_000)
            finish()
        }
    }

    override fun onStop() {
        actionJob?.cancel()
        actionJob = null
        if (bleStarted) {
            bleStarted = false
            BleServer.stop()
        }
        super.onStop()
    }

    private fun fail(text: String) {
        message = text
        showOpenOrbit = true
    }

    private fun openOrbit(route: QuickRoute) {
        startActivity(
            Intent(this, MainActivity::class.java).setData(Uri.parse(route.toUri())),
        )
        finish()
    }
}
