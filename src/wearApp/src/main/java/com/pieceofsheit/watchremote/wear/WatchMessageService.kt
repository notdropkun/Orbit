package com.pieceofsheit.watchremote.wear

import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.pieceofsheit.watchremote.shared.BeamAck
import com.pieceofsheit.watchremote.shared.BeamMeta
import com.pieceofsheit.watchremote.shared.BeamPaths
import com.pieceofsheit.watchremote.shared.OrbitCue
import com.pieceofsheit.watchremote.shared.OrbitSoundEngine
import com.pieceofsheit.watchremote.shared.Paths
import com.pieceofsheit.watchremote.shared.RelayRequest
import com.pieceofsheit.watchremote.shared.RelayRules
import com.pieceofsheit.watchremote.shared.WatchActionRequest
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Receives status updates, routine lists and phone -> watch file beams.
 */
class WatchMessageService : WearableListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val relayTextSession = AtomicInteger(1)

    override fun onCreate() {
        super.onCreate()
        OutgoingCommandQueue.ensureInitialized(applicationContext)
        WatchActionController.ensureLoaded(applicationContext)
    }

    override fun onMessageReceived(event: MessageEvent) {
        val raw = event.data.toString(Charsets.UTF_8)
        when (event.path) {
            Paths.STATUS -> {
                WatchRepository.onStatus(raw)
                OrbitTiles.requestUpdate(this)
                scope.launch { WatchEcosystemPublisher.publish(applicationContext) }
            }
            Paths.COMMAND_ACK -> scope.launch {
                WatchRemoteClient.onCommandAck(applicationContext, raw)
            }
            Paths.ROUTINES -> WatchRepository.onRoutines(raw)
            Paths.APPS -> WatchRepository.onApps(raw)
            Paths.WATCH_ACTION -> {
                val request = WatchActionRequest.fromJson(raw) ?: return
                val nodeId = event.sourceNodeId
                scope.launch {
                    val response = WatchActionController.handle(applicationContext, request, nodeId)
                    WatchRemoteClient.sendActionAck(applicationContext, nodeId, response)
                }
            }
            Paths.RELAY_PC -> scope.launch { relayToPc(raw) }
            Paths.RELAY_PHONE -> scope.launch { relayToPhone(raw) }
            BeamPaths.META -> BeamRepository.rememberMeta(this, raw)
            BeamPaths.ACK -> WatchBeamSender.onAck(raw)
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

    /**
     * The phone streams a file over a channel it opened. The metadata message
     * normally arrives first; if the channel wins the race we wait briefly.
     */
    override fun onChannelOpened(channel: ChannelClient.Channel) {
        val id = BeamPaths.idFromChannelPath(channel.path)
        val sourceNode = channel.nodeId
        if (id == null || sourceNode.isNullOrBlank()) {
            runCatching { closeQuietly(channel) }
            return
        }
        scope.launch {
            val meta = awaitMeta(id)
            if (meta == null) {
                ack(sourceNode, BeamAck(id, ok = false, message = "No file information"))
                closeQuietly(channel)
                return@launch
            }
            val channelClient = Wearable.getChannelClient(applicationContext)
            try {
                val input = channelClient.getInputStream(channel).awaitTask()
                    ?: throw BeamReceiveException("Could not open the file stream")
                input.use { stream ->
                    val item = BeamRepository.receive(applicationContext, meta, stream)
                    OrbitSoundEngine.play(applicationContext, OrbitCue.DISCOVERED, 0.45f)
                    ack(sourceNode, BeamAck(item.id, ok = true, bytes = item.sizeBytes))
                    WatchEcosystemPublisher.publish(applicationContext)
                }
            } catch (e: Exception) {
                ack(
                    sourceNode,
                    BeamAck(
                        id,
                        ok = false,
                        message = e.message?.takeIf { it.isNotBlank() } ?: "Watch could not save the file",
                    ),
                )
            } finally {
                closeQuietly(channel)
            }
        }
    }

    private suspend fun awaitMeta(id: String): BeamMeta? {
        repeat(15) { attempt ->
            BeamRepository.takePendingMeta(applicationContext, id)?.let { return it }
            if (attempt < 14) delay(100)
        }
        return null
    }

    private suspend fun relayToPc(raw: String) {
        val relay = RelayRequest.fromJson(raw) ?: return
        if (relay.source != "phone") return
        val command = relay.command.uppercase()
        if (command !in RelayRules.TO_PC) return
        val lanConnected = WifiPcClient.state.value.link == LinkState.Connected
        when {
            lanConnected -> {
                if (!WifiPcClient.sendCommand(command)) {
                    WatchRepository.setNotice("PC not reachable")
                }
                relay.text?.takeIf { it.isNotBlank() }?.let { text ->
                    WifiPcClient.sendTextChunks(relayTextSession.getAndIncrement(), text)
                }
            }
            BleServer.state.value.link == LinkState.Connected -> {
                if (!BleServer.send(PcPacket.command(command))) {
                    WatchRepository.setNotice("PC not reachable")
                }
            }
            else -> WatchRepository.setNotice("PC not reachable")
        }
    }

    private suspend fun relayToPhone(raw: String) {
        val relay = RelayRequest.fromJson(raw) ?: return
        if (relay.source != "pc") return
        if (relay.command.uppercase() !in RelayRules.TO_PHONE) return
        WatchRemoteClient.sendRelayToPhone(applicationContext, Paths.RELAY_PHONE, raw)
    }

    private suspend fun ack(nodeId: String, ack: BeamAck) {
        WatchRemoteClient.sendBeamAck(applicationContext, nodeId, ack)
    }

    private fun closeQuietly(channel: ChannelClient.Channel) {
        runCatching {
            Wearable.getChannelClient(applicationContext).close(channel)
        }
    }
    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
