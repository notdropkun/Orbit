package com.pieceofsheit.watchremote.wear

import android.content.Context
import com.google.android.gms.wearable.Wearable
import com.pieceofsheit.watchremote.shared.BeamAck
import com.pieceofsheit.watchremote.shared.BeamMeta
import com.pieceofsheit.watchremote.shared.BeamPaths
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class WatchBeamState { SENDING, SENT, FAILED }

data class WatchBeamSend(
    val id: String,
    val sourceId: String,
    val name: String,
    val state: WatchBeamState,
    val bytes: Long = 0L,
    val sizeBytes: Long = 0L,
    val error: String? = null,
)

/**
 * Watch -> phone file delivery, reusing the same beam contract in reverse:
 * metadata at /remote/beam/meta, a channel at /remote/beam/<id>, and the phone
 * replies with BeamAck. Files stay in app-private storage on both sides.
 */
object WatchBeamSender {
    private const val CHUNK = 64 * 1024
    private const val PROGRESS_STEP = 256 * 1024

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _sends = MutableStateFlow<List<WatchBeamSend>>(emptyList())
    val sends: StateFlow<List<WatchBeamSend>> = _sends.asStateFlow()

    fun send(context: Context, item: StoredBeam) {
        val app = context.applicationContext
        BeamRepository.ensureLoaded(app)
        val probe = BeamRepository.openInput(app, item)
        if (probe == null) {
            BeamRepository.setNotice("File is missing")
            return
        }
        probe.use { }
        val id = BeamPaths.newId()
        val meta = BeamMeta.create(id, item.name, item.mime, item.sizeBytes) ?: run {
            BeamRepository.setNotice("Can't send this file")
            return
        }
        _sends.update {
            listOf(WatchBeamSend(id, item.id, meta.name, WatchBeamState.SENDING, 0L, meta.size)) + it.take(7)
        }
        BeamRepository.setNotice("Sending ${meta.name} to phone…")
        scope.launch {
            transfer(app, item, meta)
        }
    }

    private suspend fun transfer(context: Context, item: StoredBeam, meta: BeamMeta) {
        val channelClient = Wearable.getChannelClient(context)
        var opened: com.google.android.gms.wearable.ChannelClient.Channel? = null
        try {
            val target = WatchRemoteClient.phoneTarget(context)
                ?: throw IOException("Phone not reachable")
            WatchRemoteClient.sendToNode(context, target.nodeId, BeamPaths.META, meta.toJson())
            opened = channelClient.openChannel(target.nodeId, BeamPaths.channelPath(meta.id)).awaitTask()
                ?: throw IOException("Phone did not accept the channel")
            val stream = channelClient.getOutputStream(opened).awaitTask()
                ?: throw IOException("Could not open the file stream")
            stream.use { out ->
                val opened = BeamRepository.openInput(context, item) ?: throw IOException("File is missing")
                opened.use { input ->
                    val buffer = ByteArray(CHUNK)
                    var sent = 0L
                    var lastReport = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        sent += read
                        if (sent > meta.size) throw IOException("File changed while sending")
                        out.write(buffer, 0, read)
                        if (sent - lastReport >= PROGRESS_STEP) {
                            lastReport = sent
                            update(meta.id) { it.copy(bytes = sent) }
                        }
                    }
                    out.flush()
                    if (sent != meta.size) throw IOException("File changed while sending")
                    update(meta.id) { it.copy(bytes = sent) }
                }
            }
            runCatching { channelClient.close(opened).awaitTask() }
            update(meta.id) { it.copy(state = WatchBeamState.SENT, bytes = meta.size, error = null) }
            BeamRepository.setNotice("Sent ${meta.name} to phone")
        } catch (e: Exception) {
            opened?.let { ch -> runCatching { channelClient.close(ch) } }
            val message = e.message?.trim()?.takeIf { it.isNotEmpty() }?.take(120) ?: "Could not send to phone"
            update(meta.id) { it.copy(state = WatchBeamState.FAILED, error = message) }
            BeamRepository.setNotice(message)
        }
    }

    /** BeamAck from the phone for a watch-sent file. */
    fun onAck(raw: String) {
        val ack = BeamAck.fromJson(raw) ?: return
        update(ack.id) { send ->
            if (ack.ok) {
                send.copy(state = WatchBeamState.SENT, bytes = send.sizeBytes, error = null)
            } else {
                send.copy(
                    state = WatchBeamState.FAILED,
                    error = ack.message?.takeIf { it.isNotBlank() } ?: "Phone could not save the file",
                )
            }
        }
    }

    fun dismiss(id: String) {
        _sends.update { list -> list.filterNot { it.id == id && it.state != WatchBeamState.SENDING } }
    }

    private fun update(id: String, transform: (WatchBeamSend) -> WatchBeamSend) {
        _sends.update { list -> list.map { if (it.id == id) transform(it) else it } }
    }
}
