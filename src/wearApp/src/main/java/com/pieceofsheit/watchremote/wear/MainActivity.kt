package com.pieceofsheit.watchremote.wear

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.pieceofsheit.watchremote.shared.OrbitThemeStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val requestedScreen = MutableStateFlow<OrbitScreen?>(null)
    private var bleStarted = false

    // Lint's Fragment check does not apply: this is a ComponentActivity with no fragments.
    @SuppressLint("InvalidFragmentVersionForActivityResult")
    private val blePermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        if (BlePermissions.granted(this) && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            startBle()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WifiTvClient.init(applicationContext)
        val styleStore = OrbitStyleStore(applicationContext)
        setContent {
            var uiStyle by remember { mutableStateOf(styleStore.style) }
            var accent by remember { mutableStateOf(OrbitThemeStore.load(applicationContext)) }
            OrbitTheme(style = uiStyle, accent = accent) {
                OrbitApp(
                    requestedScreen = requestedScreen,
                    onRequestConsumed = { requestedScreen.value = null },
                    style = uiStyle,
                    onStyleChange = { next ->
                        uiStyle = next
                        styleStore.style = next
                    },
                    accent = accent,
                    onAccentChange = { next ->
                        accent = next
                        OrbitThemeStore.save(applicationContext, next)
                        WifiTvClient.sendAccent(next)
                        OrbitTiles.requestUpdate(applicationContext)
                    },
                )
            }
        }
        handleRoute(intent)
        lifecycleScope.launch(Dispatchers.IO) {
            val store = PhoneStore(this@MainActivity)
            val name = WatchRemoteClient.phoneName(this@MainActivity)
            if (name != null && !store.paired) store.save(name)
            WatchRepository.setPhone(store.paired, store.name)
            OrbitTiles.requestUpdate(this@MainActivity)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleRoute(intent)
    }

    override fun onStart() {
        super.onStart()
        if (BlePermissions.granted(this)) {
            startBle()
        } else {
            blePermissions.launch(BlePermissions.required)
        }
    }

    override fun onStop() {
        if (bleStarted) {
            bleStarted = false
            BleServer.stop()
        }
        WifiTvClient.stopDiscovery()
        OrbitTiles.requestUpdate(applicationContext)
        super.onStop()
    }

    private fun startBle() {
        if (bleStarted) return
        bleStarted = true
        BleServer.start(this)
    }

    private fun handleRoute(intent: Intent?) {
        val route = QuickRouteParser.parse(intent?.dataString)
            ?: QuickRouteParser.parse(intent?.getStringExtra("orbit_route"))
        requestedScreen.value = when (route) {
            QuickRoute.Hub -> OrbitScreen.Hub
            QuickRoute.Windows -> OrbitScreen.Windows
            QuickRoute.Android -> OrbitScreen.Android
            QuickRoute.AirMouse -> OrbitScreen.AirMouse
            QuickRoute.Tv -> OrbitScreen.Tv
            QuickRoute.TvAirMouse -> OrbitScreen.AirMouseTv
            else -> null
        }
    }
}
