package com.pieceofsheit.watchremote.wear

import com.pieceofsheit.watchremote.shared.BeamKind
import com.pieceofsheit.watchremote.shared.BeamRules
import java.io.File
import java.util.Locale

data class TextPreview(
    val text: String,
    val truncated: Boolean,
)

/** Pure formatting helpers for the watch Files screens (unit-testable on the JVM). */
object BeamText {
    fun sizeLabel(bytes: Long): String {
        if (bytes < 0L) return "—"
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        return String.format(Locale.US, "%.1f MB", kb / 1024.0)
    }

    fun durationLabel(ms: Long): String {
        val totalSeconds = ms.coerceAtLeast(0L) / 1000L
        return String.format(Locale.US, "%d:%02d", totalSeconds / 60L, totalSeconds % 60L)
    }

    fun metaLine(kind: BeamKind, sizeBytes: Long): String = "${kind.label} · ${sizeLabel(sizeBytes)}"

    fun totalSummary(count: Int, totalBytes: Long): String {
        val word = if (count == 1) "file" else "files"
        return "$count $word · ${sizeLabel(totalBytes.coerceAtLeast(0L))}"
    }

    fun groupLabel(kind: BeamKind): String = when (kind) {
        BeamKind.IMAGE -> "Photos"
        BeamKind.AUDIO -> "Audio"
        BeamKind.APK -> "APKs"
        BeamKind.FILE -> "Files"
    }

    fun isTextPreviewable(mime: String?, name: String): Boolean = BeamRules.isReadableText(mime, name)

    fun readTextPreview(file: File, maxBytes: Int = 24 * 1024): TextPreview? {
        if (!file.isFile) return null
        val limit = maxBytes.coerceIn(256, 128 * 1024)
        val raw = runCatching {
            file.inputStream().use { input ->
                val buf = ByteArray(limit + 1)
                var total = 0
                while (total < buf.size) {
                    val read = input.read(buf, total, buf.size - total)
                    if (read <= 0) break
                    total += read
                }
                val truncated = total > limit
                val used = if (truncated) limit else total
                val decoded = String(buf, 0, used, Charsets.UTF_8)
                    .replace("\uFFFD", "")
                    .trimEnd()
                TextPreview(text = decoded, truncated = truncated)
            }
        }.getOrNull()
        return raw
    }
}
