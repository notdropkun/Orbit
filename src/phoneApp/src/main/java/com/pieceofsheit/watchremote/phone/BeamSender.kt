package com.pieceofsheit.watchremote.phone

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import com.pieceofsheit.watchremote.shared.BeamAck
import com.pieceofsheit.watchremote.shared.BeamKind
import com.pieceofsheit.watchremote.shared.BeamMeta
import com.pieceofsheit.watchremote.shared.BeamPaths
import com.pieceofsheit.watchremote.shared.BeamRules
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class BeamStatus { QUEUED, SENDING, SENT, SAVED, FAILED }

data class BeamTransfer(
    val id: String,
    val name: String,
    val mime: String,
    val kind: BeamKind,
    val sizeBytes: Long,
    val status: BeamStatus = BeamStatus.QUEUED,
    val bytesSent: Long = 0L,
    val error: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

/**
 * Phone -> watch file delivery over the Wear OS Data Layer.
 *
 * The phone sends a metadata message /remote/beam/meta, opens a channel at
 * /remote/beam/<id>, and streams the bytes with ChannelClient's output stream.
 * The watch saves the file into app-private storage and replies with BeamAck.
 * Nothing on this path lets the phone drive watch UI or controls.
 */
object BeamSender {
    private const val PREFS = "orbit_beam_history"
    private const val KEY = "transfers"
    private const val MAX_HISTORY = 24
    private const val CHUNK = 64 * 1024
    private const val PROGRESS_STEP = 256 * 1024
    private const val APK_MIME = "application/vnd.android.package-archive"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<SendJob>(Channel.UNLIMITED)
    private val workerStarted = AtomicBoolean(false)

    @Volatile
    private var loaded = false

    private val _transfers = MutableStateFlow<List<BeamTransfer>>(emptyList())
    val transfers: StateFlow<List<BeamTransfer>> = _transfers.asStateFlow()

    private data class SendJob(
        val context: Context,
        val uri: Uri,
        val meta: BeamMeta,
        val sourceFile: File?,
    )

    private fun ensureWorker() {
        if (!workerStarted.compareAndSet(false, true)) return
        scope.launch {
            for (job in queue) {
                try {
                    send(job)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    fail(job.context, job.meta.id, friendly(e))
                } finally {
                    job.sourceFile?.delete()
                }
            }
        }
    }

    fun loadHistory(context: Context) {
        if (loaded) return
        val appContext = context.applicationContext
        synchronized(this) {
            if (loaded) return
            val raw = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            val restored = BeamHistoryCodec.decode(raw).take(MAX_HISTORY)
            if (restored.isNotEmpty()) {
                _transfers.value = restored
            }
            loaded = true
        }
    }

    fun enqueue(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val appContext = context.applicationContext
        loadHistory(appContext)
        ensureWorker()
        val now = System.currentTimeMillis()
        for ((index, uri) in uris.withIndex()) {
            val id = BeamPaths.newId()
            val placeholder = BeamTransfer(
                id = id,
                name = "Preparing…",
                mime = BeamRules.DEFAULT_MIME,
                kind = BeamKind.FILE,
                sizeBytes = 0L,
                status = BeamStatus.QUEUED,
                createdAt = now + index,
            )
            _transfers.update { listOf(placeholder) + it }
            scope.launch { prepareAndQueue(appContext, id, uri) }
        }
        persist(appContext)
    }

    /** Beams an already-installed non-split phone app's APK directly to the watch. */
    fun enqueueInstalledApp(context: Context, entry: InstalledApkEntry) {
        val appContext = context.applicationContext
        loadHistory(appContext)
        ensureWorker()
        val id = BeamPaths.newId()
        val ver = entry.versionName?.trim()?.takeIf { it.isNotEmpty() }?.let { "_v$it" }.orEmpty()
        val rawName = "${entry.label}$ver.apk"
        val cleanName = BeamRules.sanitizeName(rawName, ".apk").let {
            if (it.endsWith(".apk", ignoreCase = true)) it else "app.apk"
        }
        val placeholder = BeamTransfer(
            id = id,
            name = cleanName,
            mime = APK_MIME,
            kind = BeamKind.APK,
            sizeBytes = entry.sizeBytes.coerceAtLeast(0L),
            status = BeamStatus.QUEUED,
            createdAt = System.currentTimeMillis(),
        )
        _transfers.update { listOf(placeholder) + it }
        persist(appContext)
        scope.launch {
            prepareInstalledApp(appContext, id, cleanName, entry)
        }
    }

    /** Writes a UTF-8 text note into cache and streams it to Watch Files. */
    fun enqueueTextNote(context: Context, title: String, body: String) {
        val appContext = context.applicationContext
        loadHistory(appContext)
        ensureWorker()
        val id = BeamPaths.newId()
        val trimmedBody = body.trim()
        val baseTitle = title.trim().ifEmpty { "Note" }
        val fileName = if (baseTitle.endsWith(".txt", ignoreCase = true)) {
            BeamRules.sanitizeName(baseTitle, ".txt")
        } else {
            BeamRules.sanitizeName("$baseTitle.txt", ".txt")
        }
        val placeholder = BeamTransfer(
            id = id,
            name = fileName,
            mime = "text/plain",
            kind = BeamKind.FILE,
            sizeBytes = trimmedBody.toByteArray(Charsets.UTF_8).size.toLong(),
            status = BeamStatus.QUEUED,
            createdAt = System.currentTimeMillis(),
        )
        _transfers.update { listOf(placeholder) + it }
        persist(appContext)
        scope.launch {
            prepareTextNote(appContext, id, fileName, trimmedBody)
        }
    }

    fun dismissTransfer(context: Context, id: String) {
        val appContext = context.applicationContext
        loadHistory(appContext)
        _transfers.update { list ->
            list.filterNot { it.id == id && it.status != BeamStatus.SENDING }
        }
        persist(appContext)
    }

    fun clearFinished(context: Context) {
        val appContext = context.applicationContext
        loadHistory(appContext)
        _transfers.update { list ->
            list.filterNot { it.status == BeamStatus.SAVED || it.status == BeamStatus.FAILED }
        }
        persist(appContext)
    }

    fun onAck(context: Context, raw: String) {
        val ack = BeamAck.fromJson(raw) ?: return
        val appContext = context.applicationContext
        var changed = false
        _transfers.update { list ->
            list.map { transfer ->
                if (transfer.id != ack.id) return@map transfer
                changed = true
                if (ack.ok) {
                    transfer.copy(
                        status = BeamStatus.SAVED,
                        bytesSent = if (ack.bytes > 0L) ack.bytes else transfer.sizeBytes,
                        error = null,
                    )
                } else {
                    transfer.copy(
                        status = BeamStatus.FAILED,
                        error = ack.message?.takeIf { it.isNotBlank() } ?: "Watch could not save the file",
                    )
                }
            }
        }
        if (changed) persist(appContext)
    }

    private suspend fun prepareAndQueue(context: Context, id: String, uri: Uri) {
        try {
            if (uri.scheme != "content" && uri.scheme != "file") {
                fail(context, id, "Unsupported file source")
                return
            }
            if (uri.scheme == "content" && uri.authority?.startsWith(context.packageName) == true) {
                fail(context, id, "Blocked private app file")
                return
            }
            if (uri.scheme == "file") {
                val canonical = runCatching { File(uri.path.orEmpty()).canonicalPath }.getOrNull()
                val restricted = listOfNotNull(
                    runCatching { context.filesDir.parentFile?.canonicalPath }.getOrNull(),
                    runCatching { context.applicationInfo.dataDir }.getOrNull(),
                    runCatching { context.filesDir.canonicalPath }.getOrNull(),
                    runCatching { context.cacheDir.canonicalPath }.getOrNull(),
                )
                if (!BeamRules.isSafeExternalPath(canonical, restricted)) {
                    fail(context, id, "Blocked private app file")
                    return
                }
            }
            var displayName = uri.lastPathSegment
                ?.substringAfterLast('/')
                ?.substringAfterLast(':')
                ?.takeIf { it.isNotBlank() }
                ?: "file"
            var mime: String? = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            var size = -1L
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                            cursor.getString(nameIndex)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                        }
                        if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                            size = cursor.getLong(sizeIndex)
                        }
                    }
                }
            }
            if (mime.isNullOrBlank()) {
                val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
                mime = runCatching { MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) }.getOrNull()
            }
            mime = mime?.takeIf { it.isNotBlank() } ?: BeamRules.DEFAULT_MIME

            var spooled: File? = null
            if (size <= 0L) {
                val dir = File(context.cacheDir, "beam-out").apply { mkdirs() }
                val tmp = File(dir, "$id.part")
                val copied = try {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: throw IOException("Can't open file")
                    input.use { src ->
                        tmp.outputStream().use { out ->
                            copyBounded(src, out, BeamRules.MAX_BYTES)
                        }
                    }
                } catch (e: Exception) {
                    tmp.delete()
                    val message = if (e.message?.contains("Too large") == true) {
                        tooLargeMessage()
                    } else {
                        "Can't read file"
                    }
                    fail(context, id, message)
                    return
                }
                if (copied <= 0L) {
                    tmp.delete()
                    fail(context, id, "File is empty")
                    return
                }
                size = copied
                spooled = tmp
            }

            if (size > BeamRules.MAX_BYTES) {
                spooled?.delete()
                fail(context, id, tooLargeMessage())
                return
            }
            val meta = BeamMeta.create(id, displayName, mime, size)
            if (meta == null) {
                spooled?.delete()
                fail(context, id, "Can't send this file")
                return
            }
            updateTransfer(context, id, persistNow = true) {
                it.copy(
                    name = meta.name,
                    mime = meta.mime,
                    kind = meta.kind,
                    sizeBytes = meta.size,
                    status = BeamStatus.QUEUED,
                    error = null,
                )
            }
            queue.send(SendJob(context, uri, meta, spooled))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(context, id, friendly(e))
        }
    }

    private suspend fun prepareInstalledApp(
        context: Context,
        id: String,
        fileName: String,
        entry: InstalledApkEntry,
    ) {
        try {
            if (entry.isSplit) {
                fail(context, id, "Split APK bundles cannot be installed as a single file")
                return
            }
            val source = File(entry.sourcePath)
            if (!source.isFile) {
                fail(context, id, "App APK file not found")
                return
            }
            val dir = File(context.cacheDir, "beam-out").apply { mkdirs() }
            val tmp = File(dir, "$id.part")
            val copied = try {
                source.inputStream().use { src ->
                    tmp.outputStream().use { out ->
                        copyBounded(src, out, BeamRules.MAX_BYTES)
                    }
                }
            } catch (e: Exception) {
                tmp.delete()
                val msg = if (e.message?.contains("Too large") == true) {
                    tooLargeMessage()
                } else {
                    "Can't read app APK"
                }
                fail(context, id, msg)
                return
            }
            if (copied <= 0L) {
                tmp.delete()
                fail(context, id, "APK is empty")
                return
            }
            val meta = BeamMeta.create(id, fileName, APK_MIME, copied)
            if (meta == null) {
                tmp.delete()
                fail(context, id, "Can't prepare APK")
                return
            }
            updateTransfer(context, id, persistNow = true) {
                it.copy(
                    name = meta.name,
                    mime = meta.mime,
                    kind = meta.kind,
                    sizeBytes = meta.size,
                    status = BeamStatus.QUEUED,
                    error = null,
                )
            }
            queue.send(SendJob(context, Uri.fromFile(tmp), meta, tmp))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(context, id, friendly(e))
        }
    }

    private suspend fun prepareTextNote(
        context: Context,
        id: String,
        fileName: String,
        body: String,
    ) {
        try {
            if (body.isEmpty()) {
                fail(context, id, "Note is empty")
                return
            }
            val bytes = body.toByteArray(Charsets.UTF_8)
            if (bytes.size.toLong() > BeamRules.MAX_BYTES) {
                fail(context, id, tooLargeMessage())
                return
            }
            val dir = File(context.cacheDir, "beam-out").apply { mkdirs() }
            val tmp = File(dir, "$id.part")
            tmp.writeBytes(bytes)
            val meta = BeamMeta.create(id, fileName, "text/plain", bytes.size.toLong())
            if (meta == null) {
                tmp.delete()
                fail(context, id, "Can't prepare note")
                return
            }
            updateTransfer(context, id, persistNow = true) {
                it.copy(
                    name = meta.name,
                    mime = meta.mime,
                    kind = meta.kind,
                    sizeBytes = meta.size,
                    status = BeamStatus.QUEUED,
                    error = null,
                )
            }
            queue.send(SendJob(context, Uri.fromFile(tmp), meta, tmp))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(context, id, friendly(e))
        }
    }

    private suspend fun send(job: SendJob) {
        val context = job.context
        val meta = job.meta
        updateTransfer(context, meta.id, persistNow = true) {
            it.copy(status = BeamStatus.SENDING, bytesSent = 0L, error = null)
        }
        val nodes = WearSync.watchNodes(context)
        val node = nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull()
        if (node == null) {
            fail(context, meta.id, "Watch not connected")
            return
        }

        val channelClient = Wearable.getChannelClient(context)
        var channel: ChannelClient.Channel? = null
        var out: OutputStream? = null
        try {
            Wearable.getMessageClient(context)
                .sendMessage(node.id, BeamPaths.META, meta.toJson().toByteArray(Charsets.UTF_8))
                .awaitResult()
            val opened = channelClient.openChannel(node.id, BeamPaths.channelPath(meta.id)).awaitResult()
                ?: throw IOException("Watch did not open the channel")
            channel = opened
            val stream = channelClient.getOutputStream(opened).awaitResult()
            out = stream

            val input = if (job.sourceFile != null && job.sourceFile.isFile) {
                job.sourceFile.inputStream()
            } else {
                context.contentResolver.openInputStream(job.uri) ?: throw IOException("Can't open file")
            }
            input.use { src ->
                val buffer = ByteArray(CHUNK)
                var sent = 0L
                var lastReport = 0L
                while (true) {
                    val read = src.read(buffer)
                    if (read < 0) break
                    sent += read
                    if (sent > meta.size) throw IOException("File changed while sending")
                    stream.write(buffer, 0, read)
                    if (sent - lastReport >= PROGRESS_STEP) {
                        lastReport = sent
                        updateBytes(context, meta.id, sent)
                    }
                }
                stream.flush()
                if (sent != meta.size) throw IOException("File changed while sending")
                updateBytes(context, meta.id, sent)
            }
            stream.close()
            out = null
            runCatching { channelClient.close(opened).awaitCompletion() }
            updateTransfer(context, meta.id, persistNow = true) {
                it.copy(status = BeamStatus.SENT, bytesSent = it.sizeBytes, error = null)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            runCatching { out?.close() }
            runCatching { channel?.let { channelClient.close(it) } }
            fail(context, meta.id, friendly(e))
        }
    }

    private fun fail(context: Context, id: String, message: String) {
        updateTransfer(context, id, persistNow = true) {
            it.copy(status = BeamStatus.FAILED, error = message.take(160))
        }
    }

    private fun updateBytes(context: Context, id: String, bytes: Long) {
        updateTransfer(context, id, persistNow = false) { it.copy(bytesSent = bytes.coerceAtLeast(0L)) }
    }

    private fun updateTransfer(
        context: Context,
        id: String,
        persistNow: Boolean,
        transform: (BeamTransfer) -> BeamTransfer,
    ) {
        _transfers.update { list ->
            list.map { if (it.id == id) transform(it) else it }
        }
        if (persistNow) persist(context.applicationContext)
    }

    private fun persist(context: Context) {
        val encoded = BeamHistoryCodec.encode(_transfers.value.take(MAX_HISTORY))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, encoded)
            .apply()
    }

    private fun copyBounded(input: InputStream, output: OutputStream, maxBytes: Long): Long {
        val buffer = ByteArray(CHUNK)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) throw IOException("Too large")
            output.write(buffer, 0, read)
        }
        output.flush()
        return total
    }

    private fun tooLargeMessage(): String = "Too large (max ${formatBytes(BeamRules.MAX_BYTES)})"

    private fun friendly(error: Exception): String =
        error.message?.trim()?.takeIf { it.isNotEmpty() }?.take(140) ?: "Transfer failed"
}
