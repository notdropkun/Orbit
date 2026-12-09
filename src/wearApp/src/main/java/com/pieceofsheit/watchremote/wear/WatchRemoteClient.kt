package com.pieceofsheit.watchremote.wear

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import com.pieceofsheit.watchremote.shared.Capabilities
import com.pieceofsheit.watchremote.shared.Paths
import com.pieceofsheit.watchremote.shared.RemoteCommand
import com.pieceofsheit.watchremote.shared.WatchBattery
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { continuation.resume(it) }
    addOnFailureListener { continuation.resumeWithException(it) }
}

/**
 * Sends commands to the phone app over the Wear OS data layer.
 * The phone node is looked up by capability and cached until a send fails.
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

        // FILTER_REACHABLE includes both direct Bluetooth nodes and Wear OS
        // Cloud Sync nodes (Wi-Fi / LTE mobile data), so phone control works
        // even when Bluetooth is off on the watch.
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

    suspend fun phoneName(context: Context): String? = phoneNode(context)?.displayName

    suspend fun send(context: Context, command: RemoteCommand): Boolean {
        val node = phoneNode(context) ?: return false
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
                .sendMessage(node.id, Paths.COMMAND, outgoing.toJson().toByteArray(Charsets.UTF_8))
                .awaitTask()
            true
        }.getOrElse {
            cachedNode = null
            false
        }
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

    suspend fun sendCommand(
        context: Context,
        cmd: String,
        value: Int? = null,
        id: String? = null,
        payload: String? = null,
    ): Boolean = send(context, RemoteCommand(cmd = cmd, value = value, id = id, payload = payload))
}
