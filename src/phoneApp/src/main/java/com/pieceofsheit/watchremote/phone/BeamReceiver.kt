package com.pieceofsheit.watchremote.phone

import android.content.Context
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import com.pieceofsheit.watchremote.shared.BeamAck
import com.pieceofsheit.watchremote.shared.BeamKind
import com.pieceofsheit.watchremote.shared.BeamMeta
import com.pieceofsheit.watchremote.shared.BeamPaths
import com.pieceofsheit.watchremote.shared.BeamPendingCodec
import com.pieceofsheit.watchremote.shared.BeamRules
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class ReceivedBeam(
    val id: String,
    val name: String,
    val savedName: String,
    val mime: String,
    val kind: BeamKind,
    val sizeBytes: Long,
    val savedAt: Long,
)

/**
 * Watch -> phone file delivery over the Wear OS Data Layer.
 *
 * The watch sends metadata at /remote/beam/meta, opens /remote/beam/<id> and
 * streams the bytes. This receiver stores the file in app-private storage
 * (`filesDir/beam-in`), bounded by the declared size, and replies with
 * BeamAck on the same channel contract the phone uses when sending.
 */
object BeamReceiver {
    private const val PREFS = "orbit_beam_received"
    private const val KEY_ITEMS = "items"
    private const val KEY_PENDING = "pending"
    private const val MAX_PENDING = 8
    private const val MAX_HISTORY = 40
    private const val CHUNK = 64 * 1024

    private val lock = Any()
    private val receiveMutex = Mutex()
    private val seq = AtomicLong(0L)

    @Volatile
    private var loaded = false

    private val _items = MutableStateFlow<List<ReceivedBeam>>(emptyList())
    val items: StateFlow<List<ReceivedBeam>> = _items.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private val _progress = MutableStateFlow<Pair<String, Long>?>(null)
    val progress: StateFlow<Pair<String, Long>?> = _progress.asStateFlow()

    fun ensureLoaded(context: Context) {
        if (loaded) return
        val app = context.applicationContext
        synchronized(lock) {
            if (loaded) return
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val stored = decodeItems(prefs.getString(KEY_ITEMS, null))
            val present = stored.filter { fileFor(app, it).isFile }
            _items.value = present
            if (present.size != stored.size) {
                prefs.edit().putString(KEY_ITEMS, encodeItems(present)).apply()
            }
            loaded = true
        }
    }

    /** Metadata arrives as its own message just before the channel opens. */
    fun rememberMeta(context: Context, raw: String) {
        val meta = BeamMeta.fromJson(raw) ?: return
        val app = context.applicationContext
        synchronized(lock) {
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val current = BeamPendingCodec.decode(prefs.getString(KEY_PENDING, null))
                .filterNot { it.id == meta.id }
            val next = (current + meta).takeLast(MAX_PENDING)
            prefs.edit().putString(KEY_PENDING, BeamPendingCodec.encode(next)).apply()
        }
    }

    fun takePendingMeta(context: Context, id: String): BeamMeta? {
        val app = context.applicationContext
        synchronized(lock) {
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val current = BeamPendingCodec.decode(prefs.getString(KEY_PENDING, null))
            val found = current.firstOrNull { it.id == id } ?: return null
            val remaining = current.filterNot { it.id == id }
            prefs.edit().putString(KEY_PENDING, BeamPendingCodec.encode(remaining)).apply()
            return found
        }
    }

    private fun receiveDir(context: Context): File = File(context.filesDir, "beam-in").apply { mkdirs() }

    fun fileFor(context: Context, item: ReceivedBeam): File = File(receiveDir(context), item.savedName)

    fun clearNotice() {
        _notice.value = null
    }

    fun dismiss(context: Context, id: String) {
        val app = context.applicationContext
        ensureLoaded(app)
        synchronized(lock) {
            val item = _items.value.firstOrNull { it.id == id } ?: return
            runCatching { fileFor(app, item).delete() }
            _items.value = _items.value.filterNot { it.id == id }
            persistItems(app)
        }
    }

    /**
     * Receives an incoming watch channel. Safe to launch from the Wear
     * listener service: every failure still replies with a negative ack.
     */
    suspend fun handleChannel(context: Context, channel: ChannelClient.Channel) {
        val app = context.applicationContext
        val id = BeamPaths.idFromChannelPath(channel.path)
        val nodeId = channel.nodeId
        val channelClient = Wearable.getChannelClient(app)
        if (id == null || nodeId.isNullOrBlank()) {
            runCatching { channelClient.close(channel) }
            return
        }
        try {
            val meta = awaitMeta(app, id)
            if (meta == null) {
                ack(app, nodeId, BeamAck(id, ok = false, message = "No file information"))
                return
            }
            ensureLoaded(app)
            val dir = receiveDir(app)
            val free = runCatching { dir.usableSpace }.getOrDefault(0L)
            if (free in 1 until meta.size + 512 * 1024) {
                ack(app, nodeId, BeamAck(id, ok = false, message = "Not enough space on phone"))
                return
            }
            val input = channelClient.getInputStream(channel).awaitResult()
                ?: throw IOException("Could not open the file stream")
            input.use { stream ->
                val item = receive(app, meta, stream)
                ack(app, nodeId, BeamAck(item.id, ok = true, bytes = item.sizeBytes))
                _notice.value = "Saved ${item.name} from watch"
            }
        } catch (e: Exception) {
            ack(
                app,
                nodeId,
                BeamAck(
                    id,
                    ok = false,
                    message = e.message?.takeIf { it.isNotBlank() } ?: "Phone could not save the file",
                ),
            )
        } finally {
            _progress.value = null
            runCatching { channelClient.close(channel) }
        }
    }

    private suspend fun receive(context: Context, meta: BeamMeta, input: InputStream): ReceivedBeam =
        receiveMutex.withLock {
            val dir = receiveDir(context)
            val part = File(dir, "${meta.id}-${seq.incrementAndGet()}.part")
            try {
                var written = 0L
                withContext(Dispatchers.IO) {
                    part.outputStream().use { out ->
                        val buffer = ByteArray(CHUNK)
                        var lastReport = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            written += read
                            if (written > meta.size || written > BeamRules.MAX_BYTES) {
                                throw IOException("File is larger than expected")
                            }
                            out.write(buffer, 0, read)
                            if (written - lastReport >= 262_144L) {
                                lastReport = written
                                _progress.value = meta.id to written
                            }
                        }
                        out.flush()
                    }
                }
                if (written != meta.size) throw IOException("Transfer ended early")
                if (!part.isFile || part.length() != meta.size) throw IOException("Storage write failed")
                val (savedName, finalFile) = synchronized(lock) {
                    val existing = _items.value.mapTo(HashSet()) { it.savedName } +
                        dir.list()?.toSet().orEmpty()
                    val chosen = BeamRules.uniqueFileName(meta.name, existing)
                    chosen to File(dir, chosen)
                }
                if (finalFile.exists()) throw IOException("Could not allocate a file name")
                if (!part.renameTo(finalFile)) {
                    part.copyTo(finalFile, overwrite = false)
                    part.delete()
                }
                val item = ReceivedBeam(
                    id = meta.id,
                    name = meta.name,
                    savedName = savedName,
                    mime = meta.mime,
                    kind = meta.kind,
                    sizeBytes = meta.size,
                    savedAt = System.currentTimeMillis(),
                )
                synchronized(lock) {
                    _items.value = (listOf(item) + _items.value.filterNot { it.id == item.id }).take(MAX_HISTORY)
                    persistItems(context)
                }
                item
            } catch (e: Exception) {
                part.delete()
                throw e
            }
        }

    private suspend fun awaitMeta(context: Context, id: String): BeamMeta? {
        repeat(15) { attempt ->
            takePendingMeta(context, id)?.let { return it }
            if (attempt < 14) delay(100)
        }
        return null
    }

    private suspend fun ack(context: Context, nodeId: String, ack: BeamAck) {
        runCatching {
            WearSync.sendToNode(context, nodeId, BeamPaths.ACK, ack.toJson().toByteArray(Charsets.UTF_8))
        }
    }

    private fun persistItems(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ITEMS, encodeItems(_items.value))
            .apply()
    }

    private fun encodeItems(items: List<ReceivedBeam>): String = JSONArray().apply {
        items.forEach { item ->
            put(JSONObject().apply {
                put("id", item.id)
                put("name", item.name)
                put("savedName", item.savedName)
                put("mime", item.mime)
                put("kind", item.kind.id)
                put("size", item.sizeBytes)
                put("savedAt", item.savedAt)
            })
        }
    }.toString()

    private fun decodeItems(raw: String?): List<ReceivedBeam> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            val id = obj.optString("id")
            if (!BeamPaths.isSafeId(id)) return@mapNotNull null
            val savedName = obj.optString("savedName").takeIf { name ->
                name.isNotBlank() &&
                    !name.contains('/') &&
                    !name.contains('\\') &&
                    name != "." &&
                    name != ".."
            } ?: return@mapNotNull null
            val name = obj.optString("name").trim()
                .takeIf { it.isNotEmpty() }
                ?.take(BeamRules.MAX_NAME_CHARS)
                ?: savedName
            val size = obj.optLong("size", -1L)
            if (size !in 1..BeamRules.MAX_BYTES) return@mapNotNull null
            val mime = BeamRules.cleanMime(obj.optString("mime"))
            ReceivedBeam(
                id = id,
                name = name,
                savedName = savedName,
                mime = mime,
                kind = BeamRules.kindFor(mime, name),
                sizeBytes = size,
                savedAt = obj.optLong("savedAt", 0L),
            )
        }
    }
}
