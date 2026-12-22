package com.pieceofsheit.watchremote.phone

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import com.pieceofsheit.watchremote.shared.Capabilities
import com.pieceofsheit.watchremote.shared.InstalledApp
import com.pieceofsheit.watchremote.shared.Paths
import com.pieceofsheit.watchremote.shared.Routine
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { continuation.resume(it) }
    addOnFailureListener { continuation.resumeWithException(it) }
}

/** For Task<Void> calls whose success payload is null. */
suspend fun Task<Void>.awaitCompletion() = suspendCancellableCoroutine<Unit> { continuation ->
    addOnSuccessListener { continuation.resume(Unit) }
    addOnFailureListener { continuation.resumeWithException(it) }
}

object WearSync {
    suspend fun watchNodes(context: Context): List<Node> {
        val capability = runCatching {
            Wearable.getCapabilityClient(context)
                .getCapability(Capabilities.WATCH, CapabilityClient.FILTER_REACHABLE)
                .awaitResult()
        }.getOrNull()

        val fromCapability = capability?.nodes?.sortedByDescending { it.isNearby }.orEmpty()
        if (fromCapability.isNotEmpty()) return fromCapability

        return runCatching {
            Wearable.getNodeClient(context).connectedNodes.awaitResult()
                .sortedByDescending { it.isNearby }
        }.getOrDefault(emptyList())
    }

    suspend fun sendToNode(context: Context, nodeId: String, path: String, data: ByteArray) {
        runCatching {
            Wearable.getMessageClient(context).sendMessage(nodeId, path, data).awaitResult()
        }
    }

    suspend fun sendToWatches(context: Context, path: String, data: ByteArray) {
        val nodes = watchNodes(context)
        val client = Wearable.getMessageClient(context)
        for (node in nodes) {
            runCatching {
                client.sendMessage(node.id, path, data).awaitResult()
            }
        }
    }

    suspend fun isAuthorizedWatchNode(context: Context, nodeId: String): Boolean {
        if (nodeId.isBlank()) return false
        return watchNodes(context).any { it.id == nodeId }
    }

    suspend fun pushRoutines(context: Context) {
        val routines = RoutineStore(context).load()
        sendToWatches(
            context,
            Paths.ROUTINES,
            Routine.listToJson(routines).toByteArray(Charsets.UTF_8),
        )
    }

    suspend fun pushApps(context: Context) {
        val apps = InstalledApps.toSharedList(context)
        sendToWatches(
            context,
            Paths.APPS,
            InstalledApp.listToJson(apps).toByteArray(Charsets.UTF_8),
        )
    }

    suspend fun requestWatchBattery(context: Context) {
        sendToWatches(context, Paths.BATTERY_REQUEST, ByteArray(0))
    }

    suspend fun pushStatus(context: Context) {
        val status = PhoneStatusProvider.build(context)
        sendToWatches(context, Paths.STATUS, status.toJson().toByteArray(Charsets.UTF_8))
    }
}
