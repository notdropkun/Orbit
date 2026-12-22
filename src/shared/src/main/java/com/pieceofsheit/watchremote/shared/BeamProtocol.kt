package com.pieceofsheit.watchremote.shared

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Data Layer paths used for phone -> watch file delivery ("beam"). */
object BeamPaths {
    const val PREFIX = "/remote/beam"
    const val META = "/remote/beam/meta"
    const val ACK = "/remote/beam/ack"

    private val ID_PATTERN = Regex("^[A-Za-z0-9_-]{8,64}$")

    fun newId(): String = UUID.randomUUID().toString().replace("-", "")

    fun isSafeId(id: String): Boolean = ID_PATTERN.matches(id)

    fun channelPath(id: String): String = "$PREFIX/$id"

    fun idFromChannelPath(path: String?): String? {
        if (path.isNullOrBlank() || !path.startsWith("$PREFIX/")) return null
        val id = path.removePrefix("$PREFIX/")
        return id.takeIf { isSafeId(it) }
    }
}

enum class BeamKind(val id: String, val dir: String, val label: String) {
    IMAGE("image", "images", "Photo"),
    AUDIO("audio", "audio", "Audio"),
    APK("apk", "apks", "APK"),
    FILE("file", "files", "File");

    companion object {
        fun fromId(raw: String?): BeamKind? = entries.firstOrNull { it.id == raw?.trim()?.lowercase() }
    }
}

/** Pure validation/normalization rules shared by phone sender and watch receiver. */
object BeamRules {
    const val MAX_BYTES = 100L * 1024 * 1024
    const val MAX_NAME_CHARS = 80
    const val DEFAULT_MIME = "application/octet-stream"

    private val MIME_PATTERN = Regex("^[a-z0-9.+-]+/[a-z0-9.+*-]+$")
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif")
    private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "aac", "ogg", "oga", "wav", "flac", "opus", "mid", "midi")
    private val TEXT_EXTENSIONS = setOf("txt", "md", "json", "log", "csv", "xml", "ini", "yaml", "yml")
    private val EXTENSION_BY_MIME = mapOf(
        "image/jpeg" to ".jpg",
        "image/png" to ".png",
        "image/gif" to ".gif",
        "image/webp" to ".webp",
        "image/bmp" to ".bmp",
        "image/heic" to ".heic",
        "image/heif" to ".heif",
        "audio/mpeg" to ".mp3",
        "audio/mp4" to ".m4a",
        "audio/aac" to ".aac",
        "audio/ogg" to ".ogg",
        "audio/wav" to ".wav",
        "audio/x-wav" to ".wav",
        "audio/flac" to ".flac",
        "text/plain" to ".txt",
        "text/markdown" to ".md",
        "text/csv" to ".csv",
        "application/json" to ".json",
        "application/vnd.android.package-archive" to ".apk",
    )

    fun cleanMime(raw: String?): String {
        val mime = raw?.trim()?.lowercase().orEmpty()
        return if (mime.length in 1..100 && MIME_PATTERN.matches(mime)) mime else DEFAULT_MIME
    }

    fun extensionFor(mime: String): String = EXTENSION_BY_MIME[mime.trim().lowercase()].orEmpty()

    fun kindFor(mime: String?, name: String): BeamKind {
        val lowerMime = mime?.trim()?.lowercase().orEmpty()
        val lowerName = name.trim().lowercase()
        if (lowerName.endsWith(".apk") || lowerMime == "application/vnd.android.package-archive") {
            return BeamKind.APK
        }
        val ext = lowerName.substringAfterLast('.', "")
        if (lowerMime.startsWith("image/") || ext in IMAGE_EXTENSIONS) return BeamKind.IMAGE
        if (lowerMime.startsWith("audio/") || ext in AUDIO_EXTENSIONS) return BeamKind.AUDIO
        return BeamKind.FILE
    }

    /** True when the file can be displayed directly as UTF-8 text on the watch. */
    fun isReadableText(mime: String?, name: String): Boolean {
        if (kindFor(mime, name) != BeamKind.FILE) return false
        val lowerMime = mime?.trim()?.lowercase().orEmpty()
        if (lowerMime.startsWith("text/") || lowerMime == "application/json" || lowerMime == "application/xml") {
            return true
        }
        val ext = name.trim().lowercase().substringAfterLast('.', "")
        return ext in TEXT_EXTENSIONS
    }

    /** Rejects paths inside Orbit's private directories so untrusted shares cannot exfiltrate app state. */
    fun isSafeExternalPath(canonicalPath: String?, restrictedDirs: Collection<String>): Boolean {
        val raw = canonicalPath?.replace('\\', '/')?.trim().orEmpty()
        if (raw.isEmpty()) return false
        val normalized = raw.trimEnd('/').ifEmpty { "/" }
        for (dir in restrictedDirs) {
            val cleanDir = dir.replace('\\', '/').trim().trimEnd('/')
            if (cleanDir.isEmpty()) continue
            if (normalized == cleanDir || normalized.startsWith("$cleanDir/")) {
                return false
            }
        }
        return true
    }

    /**
     * Turns any provider-supplied display name into a single safe file name for
     * app-private storage: no directory parts, no control characters, bounded length.
     */
    fun sanitizeName(raw: String?, fallbackExt: String = ""): String {
        val leaf = raw.orEmpty()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .trim()
        val body = buildString(leaf.length) {
            for (ch in leaf) {
                when {
                    ch.isLetterOrDigit() -> append(ch)
                    ch in "._- ()[]" -> append(ch)
                    else -> append('_')
                }
            }
        }
        .replace(Regex("_+"), "_")
        .trim()
        .trim('.', ' ')

        val safeExt = fallbackExt.trim().lowercase().takeIf { Regex("^\\.[a-z0-9]{1,8}$").matches(it) }.orEmpty()
        val cleaned = if (body.isEmpty()) "file$safeExt" else body
        val limit = MAX_NAME_CHARS.coerceIn(12, 120)
        if (cleaned.length <= limit) return cleaned

        val dot = cleaned.lastIndexOf('.')
        val existingExt = if (dot in 1 until cleaned.length - 1) cleaned.substring(dot) else ""
        val ext = when {
            existingExt.length in 1..12 && existingExt.drop(1).all { it.isLetterOrDigit() } -> existingExt
            else -> ""
        }
        val suffix = ext.ifEmpty { safeExt }
        val baseLength = (limit - suffix.length).coerceAtLeast(8)
        return cleaned.substring(0, baseLength).trimEnd('.', ' ') + suffix
    }

    /**
     * Picks a collision-free name inside one app-private folder. Comparison is
     * case-insensitive so the same set works on case-sensitive filesystems too.
     */
    fun uniqueFileName(desired: String, existing: Set<String>): String {
        val safe = sanitizeName(desired)
        val taken = existing.mapTo(HashSet()) { it.lowercase() }
        if (safe.lowercase() !in taken) return safe
        val dot = safe.lastIndexOf('.')
        val base = if (dot > 0) safe.substring(0, dot) else safe
        val ext = if (dot > 0) safe.substring(dot) else ""
        for (n in 2..9999) {
            val suffix = " ($n)"
            val room = (MAX_NAME_CHARS - suffix.length - ext.length).coerceAtLeast(1)
            val candidate = base.take(room).trimEnd('.', ' ') + suffix + ext
            if (candidate.lowercase() !in taken) return candidate
        }
        return "$base-${System.nanoTime()}$ext"
    }
}

data class BeamMeta(
    val id: String,
    val name: String,
    val mime: String,
    val kind: BeamKind,
    val size: Long,
) {
    fun toJson(): String = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("mime", mime)
        put("kind", kind.id)
        put("size", size)
    }.toString()

    companion object {
        fun create(id: String, name: String?, mime: String?, size: Long): BeamMeta? {
            if (!BeamPaths.isSafeId(id)) return null
            if (size !in 1..BeamRules.MAX_BYTES) return null
            val cleanMime = BeamRules.cleanMime(mime)
            val cleanName = BeamRules.sanitizeName(name, BeamRules.extensionFor(cleanMime))
            return BeamMeta(
                id = id,
                name = cleanName,
                mime = cleanMime,
                kind = BeamRules.kindFor(cleanMime, cleanName),
                size = size,
            )
        }

        fun fromJson(raw: String?): BeamMeta? {
            if (raw.isNullOrBlank()) return null
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            val id = obj.optString("id")
            if (!BeamPaths.isSafeId(id)) return null
            val size = obj.optLong("size", -1L)
            if (size !in 1..BeamRules.MAX_BYTES) return null
            val cleanMime = BeamRules.cleanMime(obj.optString("mime"))
            val cleanName = BeamRules.sanitizeName(obj.optString("name"), BeamRules.extensionFor(cleanMime))
            // Kind is always re-derived so a mismatched sender cannot choose a directory.
            return BeamMeta(
                id = id,
                name = cleanName,
                mime = cleanMime,
                kind = BeamRules.kindFor(cleanMime, cleanName),
                size = size,
            )
        }
    }
}

data class BeamAck(
    val id: String,
    val ok: Boolean,
    val bytes: Long = 0L,
    val message: String? = null,
) {
    fun toJson(): String = JSONObject().apply {
        put("id", id)
        put("ok", ok)
        put("bytes", bytes.coerceAtLeast(0L))
        message?.trim()?.takeIf { it.isNotEmpty() }?.let { put("message", it.take(200)) }
    }.toString()

    companion object {
        fun fromJson(raw: String?): BeamAck? {
            if (raw.isNullOrBlank()) return null
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            val id = obj.optString("id")
            if (!BeamPaths.isSafeId(id)) return null
            return BeamAck(
                id = id,
                ok = obj.optBoolean("ok", false),
                bytes = obj.optLong("bytes", 0L).coerceAtLeast(0L),
                message = obj.optString("message").trim().takeIf { it.isNotEmpty() }?.take(200),
            )
        }
    }
}

/** Serializes pending metadata for channels whose message arrived out of order. */
object BeamPendingCodec {
    fun encode(values: Collection<BeamMeta>): String = JSONArray().apply {
        values.forEach { put(JSONObject(it.toJson())) }
    }.toString()

    fun decode(raw: String?): List<BeamMeta> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { BeamMeta.fromJson(it.toString()) }
            }
        }.getOrDefault(emptyList())
    }
}
