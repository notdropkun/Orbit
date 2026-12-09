package com.pieceofsheit.watchremote.phone

import android.util.Log
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.pieceofsheit.watchremote.shared.InstalledApp
import com.pieceofsheit.watchremote.shared.OrbitCue
import com.pieceofsheit.watchremote.shared.OrbitSoundEngine
import com.pieceofsheit.watchremote.shared.Paths
import com.pieceofsheit.watchremote.shared.PhoneStatus
import com.pieceofsheit.watchremote.shared.RemoteCommand
import com.pieceofsheit.watchremote.shared.Routine
import com.pieceofsheit.watchremote.shared.RoutineValidator
import com.pieceofsheit.watchremote.shared.StepType
import com.pieceofsheit.watchremote.shared.WatchBattery
import kotlinx.coroutines.launch
import org.json.JSONObject

class PhoneWearListenerService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        val context = applicationContext
        val raw = event.data.toString(Charsets.UTF_8)
        if (event.path == Paths.BATTERY) {
            WatchBattery.fromJson(raw)?.let { WatchBatteryStore.update(context, it) }
            return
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
                        sendStatus(context, nodeId, null)
                    }

                    StepType.GET_APPS -> {
                        if (!WearSync.isAuthorizedWatchNode(context, nodeId)) {
                            sendStatus(context, nodeId, "Watch not authorized")
                            return@launch
                        }
                        val apps = InstalledApps.toSharedList(context)
                        WearSync.sendToNode(
                            context,
                            nodeId,
                            Paths.APPS,
                            InstalledApp.listToJson(apps).toByteArray(Charsets.UTF_8),
                        )
                    }

                    StepType.SAVE_ROUTINE -> {
                        val parsed = command.payload
                            ?.let { runCatching { Routine.fromJson(JSONObject(it)) }.getOrNull() }
                        val err = if (parsed == null) "Invalid routine" else RoutineValidator.validate(parsed)
                        if (parsed != null && err == null) {
                            RoutineStore(context).upsert(parsed)
                            WearSync.pushRoutines(context)
                            sendStatus(context, nodeId, "Saved ${parsed.name}")
                        } else {
                            sendStatus(context, nodeId, err)
                        }
                    }

                    StepType.DELETE_ROUTINE -> {
                        val id = command.id
                        if (!id.isNullOrBlank()) {
                            RoutineStore(context).delete(id)
                            WearSync.pushRoutines(context)
                            sendStatus(context, nodeId, "Routine deleted")
                        } else {
                            sendStatus(context, nodeId, "Routine not found")
                        }
                    }

                    StepType.GET_STATUS -> sendStatus(context, nodeId, null)

                    StepType.RUN_ROUTINE -> {
                        val routine = command.id?.let { RoutineStore(context).find(it) }
                        if (routine == null) {
                            sendStatus(context, nodeId, "Routine not found")
                        } else {
                            OrbitSoundEngine.play(context, OrbitCue.CONNECTED, 0.4f)
                            val result = PhoneCommandExecutor(context).runRoutine(routine)
                            sendStatus(context, nodeId, result.message)
                        }
                    }

                    StepType.START_RECORD -> {
                        val started = Recorder.start(context)
                        val message = when {
                            started -> "Recording"
                            Recorder.isRecording -> "Already recording"
                            else -> "Enable Accessibility on the phone"
                        }
                        sendStatus(context, nodeId, message)
                    }

                    StepType.STOP_RECORD -> {
                        val routine = Recorder.stopAndSave(context)
                        val message = routine?.let { "Saved ${it.name}" } ?: "Nothing recorded"
                        sendStatus(context, nodeId, message)
                    }

                    else -> {
                        val result = PhoneCommandExecutor(context)
                            .executeStep(command.cmd, command.value, command.payload ?: command.id)
                        sendStatus(context, nodeId, result.message)
                    }
                }
            } catch (error: Exception) {
                Log.w(TAG, "Command failed: ${command.cmd}", error)
                sendStatus(context, nodeId, "Command failed on phone")
            }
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
