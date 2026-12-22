package com.pieceofsheit.watchremote.wear

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Invisible tile action that executes Phone or Android TV shortcuts cleanly from
 * any Watch home-screen tile.
 */
class TileActionActivity : ComponentActivity() {
    companion object {
        const val EXTRA_DEVICE = "quick_device"
        const val EXTRA_COMMAND = "quick_command"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val quickDevice = intent?.getStringExtra(EXTRA_DEVICE)?.let(QuickTileDevice::fromId)
        val quickCommand = intent?.getStringExtra(EXTRA_COMMAND)
        if (quickDevice != null) {
            runQuickAction(quickDevice, QuickTileCommands.resolve(quickDevice, quickCommand))
            return
        }
        when (val route = QuickRouteParser.parse(intent?.dataString)) {
            is QuickRoute.AndroidCommand -> {
                lifecycleScope.launch {
                    val sent = runCatching {
                        withTimeout(5_000) {
                            WatchRemoteClient.sendCommand(this@TileActionActivity, route.command)
                        }
                    }.getOrDefault(false)
                    if (!sent) {
                        Toast.makeText(
                            this@TileActionActivity,
                            "Phone not reachable",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                    finish()
                }
            }
            is QuickRoute.TvNav, is QuickRoute.TvApp -> {
                lifecycleScope.launch {
                    WifiTvClient.init(applicationContext)
                    val store = TvWatchStore(applicationContext)
                    if (!store.paired) {
                        Toast.makeText(
                            this@TileActionActivity,
                            "Pair Android TV in Orbit first",
                            Toast.LENGTH_SHORT,
                        ).show()
                        finish()
                        return@launch
                    }
                    WifiTvClient.connectIfPaired(applicationContext)
                    val deadline = System.currentTimeMillis() + 4_500L
                    while (WifiTvClient.state.value.link != LinkState.Connected &&
                        System.currentTimeMillis() < deadline
                    ) {
                        delay(80)
                    }
                    val sent = if (WifiTvClient.state.value.link == LinkState.Connected) {
                        when (route) {
                            is QuickRoute.TvNav -> WifiTvClient.sendNav(route.key)
                            is QuickRoute.TvApp -> WifiTvClient.sendOpenApp(route.packageName)
                            else -> false
                        }
                    } else {
                        false
                    }
                    if (!sent) {
                        Toast.makeText(
                            this@TileActionActivity,
                            "TV not reachable on Wi-Fi",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                    finish()
                }
            }
            else -> finish()
        }
    }

    private fun runQuickAction(device: QuickTileDevice, command: QuickTileCommand) {
        lifecycleScope.launch {
            val app = applicationContext
            val sent = when (device) {
                QuickTileDevice.PC -> {
                    WifiPcClient.init(app)
                    WifiPcClient.connectIfPaired(app)
                    val deadline = System.currentTimeMillis() + 4_500L
                    while (WifiPcClient.state.value.link != LinkState.Connected &&
                        System.currentTimeMillis() < deadline
                    ) {
                        delay(80)
                    }
                    if (WifiPcClient.state.value.link == LinkState.Connected) {
                        WifiPcClient.sendCommand(command.id)
                    } else {
                        false
                    }
                }
                QuickTileDevice.PHONE -> runCatching {
                    withTimeout(5_000) {
                        WatchRemoteClient.sendCommand(this@TileActionActivity, command.id)
                    }
                }.getOrDefault(false)
                QuickTileDevice.TV -> {
                    WifiTvClient.init(app)
                    val store = TvWatchStore(app)
                    if (!store.paired) {
                        false
                    } else {
                        WifiTvClient.connectIfPaired(app)
                        val deadline = System.currentTimeMillis() + 4_500L
                        while (WifiTvClient.state.value.link != LinkState.Connected &&
                            System.currentTimeMillis() < deadline
                        ) {
                            delay(80)
                        }
                        if (WifiTvClient.state.value.link == LinkState.Connected) {
                            WifiTvClient.sendNav(command.id)
                        } else {
                            false
                        }
                    }
                }
            }
            if (!sent) {
                Toast.makeText(
                    this@TileActionActivity,
                    "${device.label} not reachable",
                    Toast.LENGTH_SHORT,
                ).show()
            }
            finish()
        }
    }
}
