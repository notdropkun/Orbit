package com.pieceofsheit.watchremote.phone

import android.util.Log
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.pieceofsheit.watchremote.shared.BeamPaths
import com.pieceofsheit.watchremote.shared.CommandAck
import com.pieceofsheit.watchremote.shared.InstalledApp
import com.pieceofsheit.watchremote.shared.OrbitCue
import com.pieceofsheit.watchremote.shared.OrbitSoundEngine
import com.pieceofsheit.watchremote.shared.Paths
import com.pieceofsheit.watchremote.shared.PhoneStatus
import com.pieceofsheit.watchremote.shared.RelayRequest
import com.pieceofsheit.watchremote.shared.RemoteCommand
import com.pieceofsheit.watchremote.shared.Routine
import com.pieceofsheit.watchremote.shared.RoutineValidator
import com.pieceofsheit.watchremote.shared.StepType
import com.pieceofsheit.watchremote.shared.WatchBattery
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

private val commandMutex = Mutex()

class PhoneWearListenerService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        val context = applicationContext
        val raw = event.data.toString(Charsets.UTF_8)
        when (event.path) {
            BeamPaths.ACK -> {
                BeamSender.onAck(context, raw)
                return
            }
            BeamPaths.META -> {
                BeamReceiver.rememberMeta(context, raw)
                return
            }
            Paths.BATTERY -> {
                WatchBattery.fromJson(raw)?.let { WatchBatteryStore.update(context, it) }
                return
            }
            Paths.ECOSYSTEM -> {
                EcosystemStore.update(context, raw)
                return
            }
            Paths.RELAY_PHONE -> {
                handleRelayFromPc(raw)
                return
            }
            Paths.WATCH_ACTION_ACK -> {
                WatchActionSender.onAck(raw)
                return
            }
        }
        val command = RemoteCommand.fromJson(raw) ?: return
        val nodeId = event.sourceNodeId
        command.watchBatteryPercent?.let { percent ->
            WatchBatteryStore.update(
                context,
                WatchBattery(percent = percent, charging = command.watchCharging == true),
            )
        }

        AppScope.scope.launch {
            commandMutex.withLock {
                handleCommand(context, nodeId, command)
            }
        }
    }

    private suspend fun handleCommand(
        context: android.content.Context,
        nodeId: String,
        command: RemoteCommand,
    ) {
        val cid = command.commandId
        if (cid != null) {
            CommandDeduplicator.cached(context, cid)?.let { cached ->
                val duplicate = cached.copy(duplicate = true)
                WearSync.sendToNode(
                    context,
                    nodeId,
                    Paths.COMMAND_ACK,
                    duplicate.toJson().toByteArray(Charsets.UTF_8),
                )
                sendStatus(context, nodeId, cached.message)
                return
            }
        }

        var message: String? = null
        var ok = true
        try {
            when (command.cmd) {
                StepType.GET_ROUTINES -> {
                    val routines = RoutineStore(context).load()
                    WearSync.sendToNode(
                        context,
                        nodeId,
                        Paths.ROUTINES,
                        Routine.listToJson(routines).toByteArray(Charsets.UTF_8),
                    )
                }

                StepType.GET_APPS -> {
                    if (!WearSync.isAuthorizedWatchNode(context, nodeId)) {
                        ok = false
                        message = "Watch not authorized"
                    } else {
                        val apps = InstalledApps.toSharedList(context)
                        WearSync.sendToNode(
                            context,
                            nodeId,
                            Paths.APPS,
                            InstalledApp.listToJson(apps).toByteArray(Charsets.UTF_8),
                        )
                    }
                }

                StepType.SAVE_ROUTINE -> {
                    val parsed = command.payload
                        ?.let { runCatching { Routine.fromJson(JSONObject(it)) }.getOrNull() }
                    val err = if (parsed == null) "Invalid routine" else RoutineValidator.validate(parsed)
                    if (parsed != null && err == null) {
                        RoutineStore(context).upsert(parsed)
                        WearSync.pushRoutines(context)
                        message = "Saved ${parsed.name}"
                    } else {
                        ok = false
                        message = err
                    }
                }

                StepType.DELETE_ROUTINE -> {
                    val id = command.id
                    if (!id.isNullOrBlank()) {
                        RoutineStore(context).delete(id)
                        WearSync.pushRoutines(context)
                        message = "Routine deleted"
                    } else {
                        ok = false
                        message = "Routine not found"
                    }
                }

                StepType.GET_STATUS -> Unit

                StepType.RUN_ROUTINE -> {
                    val routine = command.id?.let { RoutineStore(context).find(it) }
                    if (routine == null) {
                        ok = false
                        message = "Routine not found"
                    } else {
                        OrbitSoundEngine.play(context, OrbitCue.CONNECTED, 0.4f)
                        val result = PhoneCommandExecutor(context).runRoutine(routine)
                        ok = result.ok
                        message = result.message
                    }
                }

                StepType.START_RECORD -> {
                    val started = Recorder.start(context)
                    ok = started || Recorder.isRecording
                    message = when {
                        started -> "Recording"
                        Recorder.isRecording -> "Already recording"
                        else -> "Enable Accessibility on the phone"
                    }
                }

                StepType.STOP_RECORD -> {
                    val routine = Recorder.stopAndSave(context)
                    message = routine?.let { "Saved ${it.name}" } ?: "Nothing recorded"
                    ok = routine != null
                }

                else -> {
                    val result = PhoneCommandExecutor(context)
                        .executeStep(command.cmd, command.value, command.payload ?: command.id)
                    ok = result.ok
                    message = result.message
                }
            }
        } catch (error: Exception) {
            Log.w(TAG, "Command failed: ${command.cmd}", error)
            ok = false
            message = "Command failed on phone"
        }

        sendStatus(context, nodeId, message)
        if (cid != null) {
            val ack = CommandAck(
                commandId = cid,
                cmd = command.cmd,
                ok = ok,
                message = message,
            )
            CommandDeduplicator.remember(context, ack)
            WearSync.sendToNode(
                context,
                nodeId,
                Paths.COMMAND_ACK,
                ack.toJson().toByteArray(Charsets.UTF_8),
            )
        }
    }

    private fun handleRelayFromPc(raw: String) {
        val relay = RelayRequest.fromJson(raw) ?: return
        if (relay.source != "pc") return
        // PC -> watch -> phone media/command relay. Only a small safe command set.
        val mapped = when (relay.command.uppercase()) {
            "LOCK_PHONE" -> StepType.LOCK_PHONE
            "WAKE_PHONE" -> StepType.WAKE_PHONE
            "FIND_PHONE_START" -> StepType.FIND_PHONE_START
            "FIND_PHONE_STOP" -> StepType.FIND_PHONE_STOP
            "MEDIA_PLAY_PAUSE" -> StepType.MEDIA_PLAY_PAUSE
            "MEDIA_NEXT" -> StepType.MEDIA_NEXT
            "MEDIA_PREV" -> StepType.MEDIA_PREV
            "VOLUME_UP" -> StepType.VOLUME_UP
            "VOLUME_DOWN" -> StepType.VOLUME_DOWN
            "RINGER_SILENT" -> StepType.RINGER_SILENT
            "RINGER_NORMAL" -> StepType.RINGER_NORMAL
            "DND_ON", "DND_OFF" -> relay.command.uppercase()
            else -> null
        } ?: return
        AppScope.scope.launch {
            PhoneCommandExecutor(applicationContext).executeStep(mapped)
        }
    }

    override fun onChannelOpened(channel: com.google.android.gms.wearable.ChannelClient.Channel) {
        AppScope.scope.launch {
            BeamReceiver.handleChannel(applicationContext, channel)
        }
    }

    private suspend fun sendStatus(context: android.content.Context, nodeId: String, message: String?) {
        val status: PhoneStatus = PhoneStatusProvider.build(context, message)
        WearSync.sendToNode(
            context,
            nodeId,
            Paths.STATUS,
            status.toJson().toByteArray(Charsets.UTF_8),
        )
    }

    private companion object {
        const val TAG = "PhoneWearListener"
    }
}
