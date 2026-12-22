package com.pieceofsheit.watchremote.shared

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/** Canonical display names and wire-safe (BLE 16-byte) name helpers. */
object DeviceNames {
    const val MAX_DISPLAY_CHARS = 24
    const val MAX_BLE_NAME_BYTES = 16

    /** Trim, collapse whitespace, strip control chars and cap at 24 code points. */
    fun normalize(raw: String?): String? {
        if (raw == null) return null
        val out = StringBuilder()
        var count = 0
        var pendingSpace = false
        var index = 0
        while (index < raw.length) {
            val cp = raw.codePointAt(index)
            index += Character.charCount(cp)
            if (Character.isISOControl(cp)) continue
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) {
                if (out.isNotEmpty()) pendingSpace = true
                continue
            }
            if (pendingSpace) {
                if (count >= MAX_DISPLAY_CHARS) break
                out.append(' ')
                count++
                pendingSpace = false
            }
            if (count >= MAX_DISPLAY_CHARS) break
            out.appendCodePoint(cp)
            count++
        }
        val text = out.toString().trim()
        return text.takeIf { it.isNotEmpty() }
    }

    fun display(raw: String?, fallback: String): String =
        normalize(raw) ?: normalize(fallback) ?: ""

    /** Applies fallback then returns a string whose UTF-8 encoding is at most 16 bytes. */
    fun bleSafe(raw: String?, fallback: String): String {
        val text = display(raw, fallback)
        val out = StringBuilder()
        var bytes = 0
        var index = 0
        while (index < text.length) {
            val cp = text.codePointAt(index)
            index += Character.charCount(cp)
            val piece = String(Character.toChars(cp))
            val pieceBytes = piece.toByteArray(StandardCharsets.UTF_8).size
            if (bytes + pieceBytes > MAX_BLE_NAME_BYTES) break
            out.append(piece)
            bytes += pieceBytes
        }
        return out.toString()
    }

    fun parseOptionalUtf8(
        payload: ByteArray,
        offset: Int = 0,
        maxBytes: Int = MAX_BLE_NAME_BYTES,
    ): String? {
        if (offset < 0 || offset >= payload.size || maxBytes <= 0) return null
        val length = minOf(maxBytes, payload.size - offset)
        if (length <= 0) return null
        val decoded = runCatching {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(payload, offset, length))
                .toString()
        }.getOrNull() ?: return null
        return normalize(decoded)
    }
}
