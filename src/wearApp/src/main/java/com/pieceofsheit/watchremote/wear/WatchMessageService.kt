package com.pieceofsheit.watchremote.wear

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.pieceofsheit.watchremote.shared.Paths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Receives status updates and routine lists pushed by the phone app.
 */
class WatchMessageService : WearableListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(event: MessageEvent) {
        val raw = event.data.toString(Charsets.UTF_8)
        when (event.path) {
            Paths.STATUS -> {
                WatchRepository.onStatus(raw)
                OrbitTiles.requestUpdate(this)
            }
            Paths.ROUTINES -> WatchRepository.onRoutines(raw)
            Paths.APPS -> WatchRepository.onApps(raw)
            Paths.BATTERY_REQUEST -> {
                val battery = WatchBatteryReader.read(this) ?: return
                val nodeId = event.sourceNodeId
                scope.launch {
                    WatchRemoteClient.sendBattery(applicationContext, nodeId, battery)
                    OrbitTiles.requestUpdate(applicationContext)
                }
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
