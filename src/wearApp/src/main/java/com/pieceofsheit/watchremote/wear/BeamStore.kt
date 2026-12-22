package com.pieceofsheit.watchremote.wear

import android.content.Context
import com.pieceofsheit.watchremote.shared.BeamKind
import com.pieceofsheit.watchremote.shared.BeamMeta
import com.pieceofsheit.watchremote.shared.BeamPaths
import com.pieceofsheit.watchremote.shared.BeamPendingCodec
import com.pieceofsheit.watchremote.shared.BeamRules
import com.pieceofsheit.watchremote.shared.BeamSourceChoice
import com.pieceofsheit.watchremote.shared.BeamStorageRules
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

data class StoredBeam(
    val id: String,
    val name: String,
    val storedName: String,
    val mime: String,
    val kind: BeamKind,
    val sizeBytes: Long,
    val savedAt: Long,
    val mediaUri: String? = null,
)

sealed interface BeamOpenSource {
    data class Media(val uri: Uri) : BeamOpenSource
    data class PrivateFile(val file: File) : BeamOpenSource
    data object Missing : BeamOpenSource
}

enum class InstallPhase { INSTALLING, NEEDS_PERMISSION, INSTALLED, FAILED }

data class BeamInstallState(
    val id: String,
    val phase: InstallPhase,
    val message: String? = null,
)

class BeamReceiveException(message: String) : IOException(message)

/**
 * Watch-side storage for files sent by the phone.
 *
 * Everything lives in app-private storage (`filesDir/beam`). Names are
 * sanitized and de-duplicated, transfers are bounded by the declared size,
 * and the index is persisted so files survive service restarts.
 */
object BeamRepository {
    private const val PREFS = "orbit_beam"
    private const val KEY_ITEMS = "items"
    private const val KEY_PENDING = "pending"
    private const val MAX_PENDING = 8
    private const val CHUNK = 64 * 1024

    private val lock = Any()
    private val receiveMutex = Mutex()

    @Volatile
    private var loaded = false

    private val _items = MutableStateFlow<List<StoredBeam>>(emptyList())
    val items: StateFlow<List<StoredBeam>> = _items.asStateFlow()

    private val _install = MutableStateFlow<BeamInstallState?>(null)
    val install: StateFlow<BeamInstallState?> = _install.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    fun ensureLoaded(context: Context) {
        if (loaded) return
        val appContext = context.applicationContext
        synchronized(lock) {
            if (loaded) return
            val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val stored = decodeItems(prefs.getString(KEY_ITEMS, null))
            val present = stored.filter { exists(appContext, it) }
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
        val appContext = context.applicationContext
        synchronized(lock) {
            val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val current = BeamPendingCodec.decode(prefs.getString(KEY_PENDING, null))
                .filterNot { it.id == meta.id }
            val next = (current + meta).takeLast(MAX_PENDING)
            prefs.edit().putString(KEY_PENDING, BeamPendingCodec.encode(next)).apply()
        }
    }

    fun takePendingMeta(context: Context, id: String): BeamMeta? {
        val appContext = context.applicationContext
        synchronized(lock) {
            val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val current = BeamPendingCodec.decode(prefs.getString(KEY_PENDING, null))
            val found = current.firstOrNull { it.id == id } ?: return null
            val remaining = current.filterNot { it.id == id }
            prefs.edit().putString(KEY_PENDING, BeamPendingCodec.encode(remaining)).apply()
            return found
        }
    }

    private fun beamDir(context: Context): File = File(context.filesDir, "beam").apply { mkdirs() }

    fun fileFor(context: Context, item: StoredBeam): File = File(beamDir(context), item.storedName)

    /** True when the item is still readable from its MediaStore row or its private file. */
    fun exists(context: Context, item: StoredBeam): Boolean {
        val app = context.applicationContext
        val uri = item.mediaUri?.takeIf { BeamStorageRules.isSafeMediaUri(it) }
        if (uri != null && BeamMediaStore.canRead(app, uri)) return true
        return fileFor(app, item).isFile
    }

    fun resolveAudioSource(context: Context, item: StoredBeam): BeamOpenSource {
        val app = context.applicationContext
        val uri = item.mediaUri?.takeIf { BeamStorageRules.isSafeMediaUri(it) }
        val readable = uri != null && BeamMediaStore.canRead(app, uri)
        val privateFile = fileFor(app, item)
        return when (BeamStorageRules.resolveSource(uri, readable, privateFile.isFile)) {
            BeamSourceChoice.MEDIASTORE -> BeamOpenSource.Media(Uri.parse(uri))
            BeamSourceChoice.PRIVATE -> BeamOpenSource.PrivateFile(privateFile)
            BeamSourceChoice.MISSING -> BeamOpenSource.Missing
        }
    }

    /** Streams any stored item (MediaStore row or private file) for playback or sending. */
    fun openInput(context: Context, item: StoredBeam): InputStream? {
        val app = context.applicationContext
        return when (val source = resolveAudioSource(app, item)) {
            is BeamOpenSource.Media -> BeamMediaStore.openInput(app, source.uri.toString())
            is BeamOpenSource.PrivateFile -> runCatching { FileInputStream(source.file) }.getOrNull()
            BeamOpenSource.Missing -> null
        }
    }

    /** Looks up a stored item by its safe beam id; never accepts a path from callers. */
    fun find(context: Context, id: String): StoredBeam? {
        if (!BeamPaths.isSafeId(id)) return null
        ensureLoaded(context.applicationContext)
        return _items.value.firstOrNull { it.id == id }
    }

    suspend fun receive(context: Context, meta: BeamMeta, input: InputStream): StoredBeam =
        receiveMutex.withLock {
            val appContext = context.applicationContext
            ensureLoaded(appContext)
            val dir = beamDir(appContext)
            val part = File(dir, "${meta.id}.part")
            try {
                var written = 0L
                part.outputStream().use { out ->
                    val buffer = ByteArray(CHUNK)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        written += read
                        if (written > meta.size || written > BeamRules.MAX_BYTES) {
                            throw BeamReceiveException("File is larger than expected")
                        }
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
                if (written != meta.size) throw BeamReceiveException("Transfer ended early")
                if (!part.isFile || part.length() != meta.size) {
                    throw BeamReceiveException("Storage write failed")
                }

                val (storedName, finalFile) = synchronized(lock) {
                    val existing = _items.value.mapTo(HashSet()) { it.storedName } +
                        dir.list()?.toSet().orEmpty()
                    val chosen = BeamRules.uniqueFileName(meta.name, existing)
                    chosen to File(dir, chosen)
                }
                if (finalFile.exists()) throw BeamReceiveException("Could not allocate a file name")
                if (!part.renameTo(finalFile)) {
                    part.copyTo(finalFile, overwrite = false)
                    part.delete()
                }
                var item = StoredBeam(
                    id = meta.id,
                    name = meta.name,
                    storedName = storedName,
                    mime = meta.mime,
                    kind = meta.kind,
                    sizeBytes = meta.size,
                    savedAt = System.currentTimeMillis(),
                )
                if (BeamStorageRules.shouldPublishToMediaStore(meta.kind, BeamMediaStore.isAvailable(appContext))) {
                    val published = BeamMediaStore.publishAudio(appContext, item, finalFile)
                    if (published != null) {
                        runCatching { finalFile.delete() }
                        item = item.copy(mediaUri = published)
                    }
                }
                synchronized(lock) {
                    _items.value = listOf(item) + _items.value.filterNot { it.id == item.id }
                    persistItems(appContext)
                }
                _notice.value = "Saved ${meta.name}"
                item
            } catch (e: BeamReceiveException) {
                part.delete()
                throw e
            } catch (e: IOException) {
                part.delete()
                throw BeamReceiveException(e.message?.takeIf { it.isNotBlank() } ?: "Could not save file")
            } catch (e: Exception) {
                part.delete()
                throw e
            }
        }

    fun delete(context: Context, id: String): Boolean {
        val appContext = context.applicationContext
        ensureLoaded(appContext)
        synchronized(lock) {
            val item = _items.value.firstOrNull { it.id == id } ?: return false
            runCatching { fileFor(appContext, item).delete() }
            item.mediaUri?.takeIf { BeamStorageRules.isSafeMediaUri(it) }?.let { uri ->
                BeamMediaStore.deleteAudio(appContext, uri)
            }
            _items.value = _items.value.filterNot { it.id == id }
            if (_install.value?.id == id) _install.value = null
            persistItems(appContext)
            return true
        }
    }

    fun recordInstall(context: Context, id: String, phase: InstallPhase, message: String? = null) {
        ensureLoaded(context.applicationContext)
        _install.value = BeamInstallState(id, phase, message)
        _notice.value = when (phase) {
            InstallPhase.INSTALLING -> "Installing…"
            InstallPhase.NEEDS_PERMISSION -> "Allow app installs for Orbit"
            InstallPhase.INSTALLED -> "Installed"
            InstallPhase.FAILED -> message?.takeIf { it.isNotBlank() } ?: "Install failed"
        }
    }

    fun setNotice(text: String) {
        _notice.value = text
    }

    fun clearNotice() {
        _notice.value = null
    }

    private fun persistItems(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ITEMS, encodeItems(_items.value))
            .apply()
    }

    private fun encodeItems(items: List<StoredBeam>): String = JSONArray().apply {
        items.forEach { item ->
            put(JSONObject().apply {
                put("id", item.id)
                put("name", item.name)
                put("storedName", item.storedName)
                put("mime", item.mime)
                put("kind", item.kind.id)
                put("size", item.sizeBytes)
                put("savedAt", item.savedAt)
                item.mediaUri?.takeIf { BeamStorageRules.isSafeMediaUri(it) }?.let { put("mediaUri", it) }
            })
        }
    }.toString()

    private fun decodeItems(raw: String?): List<StoredBeam> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            val id = obj.optString("id")
            if (!BeamPaths.isSafeId(id)) return@mapNotNull null
            val storedName = obj.optString("storedName").takeIf { name ->
                name.isNotBlank() &&
                    !name.contains('/') &&
                    !name.contains('\\') &&
                    name != "." &&
                    name != ".."
            } ?: return@mapNotNull null
            val name = obj.optString("name").trim()
                .takeIf { it.isNotEmpty() }
                ?.take(BeamRules.MAX_NAME_CHARS)
                ?: storedName
            val size = obj.optLong("size", -1L)
            if (size !in 1..BeamRules.MAX_BYTES) return@mapNotNull null
            val mime = BeamRules.cleanMime(obj.optString("mime"))
            StoredBeam(
                id = id,
                name = name,
                storedName = storedName,
                mime = mime,
                kind = BeamRules.kindFor(mime, name),
                sizeBytes = size,
                savedAt = obj.optLong("savedAt", 0L),
                mediaUri = obj.optString("mediaUri").takeIf { BeamStorageRules.isSafeMediaUri(it) },
            )
        }
    }
}
