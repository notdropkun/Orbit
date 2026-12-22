package com.pieceofsheit.watchremote.wear

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import com.pieceofsheit.watchremote.shared.BeamAck
import com.pieceofsheit.watchremote.shared.BeamPaths
import com.pieceofsheit.watchremote.shared.Capabilities
import com.pieceofsheit.watchremote.shared.CommandIds
import com.pieceofsheit.watchremote.shared.EcosystemSnapshot
import com.pieceofsheit.watchremote.shared.Paths
import com.pieceofsheit.watchremote.shared.RemoteCommand
import com.pieceofsheit.watchremote.shared.WatchActionResponse
import com.pieceofsheit.watchremote.shared.WatchBattery
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { continuation.resume(it) }
    addOnFailureListener { continuation.resumeWithException(it) }
}

internal enum class TransmitResult { DELIVERED, FAILED, WAITING_LOCAL }

/**
 * Sends commands to the phone app over the Wear OS data layer.
 *
 * Reachable nodes include direct Bluetooth/Wi-Fi nodes (`isNearby = true`) and
 * Wear OS cloud-relay nodes (`isNearby = false`). Commands are tracked in
 * [OutgoingCommandQueue] until the phone acknowledges them.
 */
object WatchRemoteClient {
    @Volatile
    private var cachedNode: Node? = null

    private suspend fun phoneNode(context: Context): Node? {
        if (WatchRepository.phone.value.link == LinkState.Connected) {
            cachedNode?.let { return it }
        } else {
            cachedNode = null
        }

        // FILTER_REACHABLE includes both direct Bluetooth/Wi-Fi nodes and Wear OS
        // Cloud Sync nodes, so phone control works even when Bluetooth is off.
        val capability = runCatching {
            Wearable.getCapabilityClient(context)
                .getCapability(Capabilities.PHONE, CapabilityClient.FILTER_REACHABLE)
                .awaitTask()
        }.getOrNull()
        val capNodes = capability?.nodes.orEmpty()
        val fromCapability = capNodes.firstOrNull { it.isNearby } ?: capNodes.firstOrNull()
        if (fromCapability != null) {
            cachedNode = fromCapability
            return fromCapability
        }

        val connected = runCatching {
            Wearable.getNodeClient(context).connectedNodes.awaitTask()
        }.getOrNull().orEmpty()
        val fallback = connected.firstOrNull { it.isNearby } ?: connected.firstOrNull()
        cachedNode = fallback
        return fallback
    }

    internal suspend fun phoneTarget(context: Context): PhoneTarget? {
        val node = phoneNode(context) ?: run {
            OutgoingCommandQueue.setTransport(null)
            return null
        }
        val transport = if (node.isNearby) PhoneTransport.Nearby else PhoneTransport.Internet
        OutgoingCommandQueue.setTransport(transport)
        return PhoneTarget(node.id, node.displayName, transport)
    }

    suspend fun phoneName(context: Context): String? = phoneNode(context)?.displayName

    private suspend fun transmitNode(context: Context, nodeId: String, command: RemoteCommand): Boolean {
        val battery = WatchBatteryReader.read(context)
        val outgoing = if (battery != null) {
            command.copy(
                watchBatteryPercent = battery.percent,
                watchCharging = battery.charging,
            )
        } else {
            command
        }
        return runCatching {
            Wearable.getMessageClient(context)
                .sendMessage(nodeId, Paths.COMMAND, outgoing.toJson().toByteArray(Charsets.UTF_8))
                .awaitTask()
            true
        }.getOrElse {
            cachedNode = null
            false
        }
    }

    suspend fun send(context: Context, command: RemoteCommand): Boolean {
        val target = phoneTarget(context) ?: return false
        if (target.transport == PhoneTransport.Internet && !CommandSettings.allowInternet(context)) {
            WatchRepository.setNotice("Phone is away · Local only is on")
            return false
        }
        return transmitNode(context, target.nodeId, command)
    }

    suspend fun sendCommand(
        context: Context,
        cmd: String,
        value: Int? = null,
        id: String? = null,
        payload: String? = null,
    ): Boolean {
        OutgoingCommandQueue.ensureInitialized(context)
        val cid = CommandIds.new()
        val base = RemoteCommand(cmd = cmd, value = value, id = id, payload = payload, commandId = cid)
        val target = phoneTarget(context)
        val allowInternet = CommandSettings.allowInternet(context)
        val now = System.currentTimeMillis()

        if (target != null && target.transport == PhoneTransport.Internet && !allowInternet) {
            OutgoingCommandQueue.enqueue(
                context,
                base,
                cid,
                nextAttemptAt = now + 15_000L,
            )
            WatchRepository.setNotice("Phone is away · waiting for nearby (Local only)")
            return false
        }

        val queued = OutgoingCommandQueue.enqueue(
            context,
            base,
            cid,
            nextAttemptAt = now + CommandRetryPolicy.nextDelayMs(1),
        )
        if (target == null) {
            WatchRepository.setNoticeIfIdle("Phone not reachable")
            return false
        }
        val sent = transmitNode(context, target.nodeId, queued)
        if (sent) {
            OutgoingCommandQueue.setTransport(target.transport)
        } else {
            OutgoingCommandQueue.markAttempt(context, cid, "Phone not reachable")
            WatchRepository.setNoticeIfIdle("Phone not reachable")
        }
        return sent
    }

    /** Called by the retry loop for an already queued command. */
    internal suspend fun transmitPending(
        context: Context,
        command: RemoteCommand,
        onSent: (PhoneTransport) -> Unit,
    ): TransmitResult {
        val target = phoneTarget(context) ?: return TransmitResult.FAILED
        if (target.transport == PhoneTransport.Internet && !CommandSettings.allowInternet(context)) {
            return TransmitResult.WAITING_LOCAL
        }
        val sent = transmitNode(context, target.nodeId, command)
        if (!sent) return TransmitResult.FAILED
        OutgoingCommandQueue.setTransport(target.transport)
        onSent(target.transport)
        return TransmitResult.DELIVERED
    }

    suspend fun onCommandAck(context: Context, raw: String) {
        OutgoingCommandQueue.acknowledge(context, raw)
    }

    suspend fun sendBattery(context: Context, nodeId: String, battery: WatchBattery): Boolean =
        runCatching {
            Wearable.getMessageClient(context)
                .sendMessage(
                    nodeId,
                    Paths.BATTERY,
                    battery.toJson().toByteArray(Charsets.UTF_8),
                )
                .awaitTask()
            true
        }.getOrDefault(false)

    /** Tells the phone that a beamed file was saved (or why it was not). */
    suspend fun sendBeamAck(context: Context, nodeId: String, ack: BeamAck): Boolean =
        runCatching {
            Wearable.getMessageClient(context)
                .sendMessage(
                    nodeId,
                    BeamPaths.ACK,
                    ack.toJson().toByteArray(Charsets.UTF_8),
                )
                .awaitTask()
            true
        }.getOrDefault(false)

    suspend fun sendEcosystem(context: Context, snapshot: EcosystemSnapshot): Boolean {
        val target = phoneTarget(context) ?: return false
        return runCatching {
            Wearable.getMessageClient(context)
                .sendMessage(
                    target.nodeId,
                    Paths.ECOSYSTEM,
                    snapshot.toJson().toByteArray(Charsets.UTF_8),
                )
                .awaitTask()
            true
        }.getOrDefault(false)
    }

    suspend fun sendActionAck(context: Context, nodeId: String, response: WatchActionResponse): Boolean =
        runCatching {
            Wearable.getMessageClient(context)
                .sendMessage(
                    nodeId,
                    Paths.WATCH_ACTION_ACK,
                    response.toJson().toByteArray(Charsets.UTF_8),
                )
                .awaitTask()
            true
        }.getOrDefault(false)

    suspend fun sendRelayToPhone(context: Context, path: String, payload: String): Boolean {
        val target = phoneTarget(context) ?: return false
        return runCatching {
            Wearable.getMessageClient(context)
                .sendMessage(target.nodeId, path, payload.toByteArray(Charsets.UTF_8))
                .awaitTask()
            true
        }.getOrDefault(false)
    }

    suspend fun sendToNode(context: Context, nodeId: String, path: String, payload: String): Boolean =
        runCatching {
            Wearable.getMessageClient(context)
                .sendMessage(nodeId, path, payload.toByteArray(Charsets.UTF_8))
                .awaitTask()
            true
        }.getOrDefault(false)
}
