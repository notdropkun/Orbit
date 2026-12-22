package com.pieceofsheit.watchremote.phone

import com.pieceofsheit.watchremote.shared.BeamKind
import com.pieceofsheit.watchremote.shared.BeamPaths
import com.pieceofsheit.watchremote.shared.BeamRules
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** Pure JSON persistence + display helpers for the phone transfer history. */
object BeamHistoryCodec {
    fun encode(items: List<BeamTransfer>): String = JSONArray().apply {
        items.forEach { transfer ->
            put(JSONObject().apply {
                put("id", transfer.id)
                put("name", transfer.name)
                put("mime", transfer.mime)
                put("kind", transfer.kind.id)
                put("size", transfer.sizeBytes)
                put("status", transfer.status.name)
                put("bytes", transfer.bytesSent)
                transfer.error?.let { put("error", it) }
                put("createdAt", transfer.createdAt)
            })
        }
    }.toString()

    /** Restores a saved history; in-flight entries cannot resume after a restart. */
    fun decode(raw: String?): List<BeamTransfer> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let(::fromJson)
        }.map { transfer ->
            if (transfer.status == BeamStatus.QUEUED || transfer.status == BeamStatus.SENDING) {
                transfer.copy(status = BeamStatus.FAILED, error = "Interrupted")
            } else {
                transfer
            }
        }
    }

    private fun fromJson(obj: JSONObject): BeamTransfer? {
        val id = obj.optString("id")
        if (!BeamPaths.isSafeId(id)) return null
        val name = obj.optString("name").trim()
            .takeIf { it.isNotEmpty() }
            ?.take(BeamRules.MAX_NAME_CHARS)
            ?: return null
        val size = obj.optLong("size", 0L).coerceIn(0L, BeamRules.MAX_BYTES)
        val bytes = obj.optLong("bytes", 0L).coerceIn(0L, size)
        val status = runCatching { BeamStatus.valueOf(obj.optString("status")) }
            .getOrDefault(BeamStatus.FAILED)
        val error = obj.optString("error").trim().takeIf { it.isNotEmpty() }?.take(160)
        return BeamTransfer(
            id = id,
            name = name,
            mime = BeamRules.cleanMime(obj.optString("mime")),
            kind = BeamKind.fromId(obj.optString("kind")) ?: BeamKind.FILE,
            sizeBytes = size,
            status = status,
            bytesSent = bytes,
            error = error,
            createdAt = obj.optLong("createdAt", 0L).coerceAtLeast(0L),
        )
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "—"
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}

fun BeamTransfer.progressPercent(): Int =
    if (sizeBytes <= 0L) 0 else ((bytesSent.coerceIn(0L, sizeBytes) * 100L) / sizeBytes).toInt()

fun BeamTransfer.progressPermille(): Int =
    if (sizeBytes <= 0L) 0 else ((bytesSent.coerceIn(0L, sizeBytes) * 1000L) / sizeBytes).toInt()

fun BeamTransfer.pillLabel(): String = when (status) {
    BeamStatus.QUEUED -> "Queued"
    BeamStatus.SENDING -> "Sending ${progressPercent()}%"
    BeamStatus.SENT -> "Sent"
    BeamStatus.SAVED -> "Saved"
    BeamStatus.FAILED -> "Failed"
}

fun BeamTransfer.detailLabel(): String = when (status) {
    BeamStatus.QUEUED -> "Preparing file…"
    BeamStatus.SENDING -> "${progressPercent()}% of ${formatBytes(sizeBytes)}"
    BeamStatus.SENT -> "Sent — waiting for watch to save"
    BeamStatus.SAVED -> "Saved on watch (${formatBytes(sizeBytes)})"
    BeamStatus.FAILED -> error?.takeIf { it.isNotBlank() } ?: "Transfer failed"
}
