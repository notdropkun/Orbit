package com.pieceofsheit.watchremote.wear

import com.pieceofsheit.watchremote.shared.DeviceNames
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

object PcUuid {
    val SERVICE: UUID = UUID.fromString("5f3a0001-7c2e-4b9a-9d6f-1a2b3c4d5e6f")
    val CONTROL: UUID = UUID.fromString("5f3a0002-7c2e-4b9a-9d6f-1a2b3c4d5e6f")
}

object PcOpcode {
    const val MOUSE = 0x10
    const val CLICK = 0x11
    const val MOUSE_ABS = 0x12
    const val MOUSE_BUTTON = 0x13
    const val MOUSE_WHEEL = 0x14
    const val COMMAND = 0x20
    const val PAIR_CODE = 0x30
    const val PAIR_REQUEST = 0x31
    const val PC_CANCEL = 0x32
    const val TOKEN_REJECTED = 0x33
    const val UNPAIR = 0x34
    const val APPROVED = 0x35
    const val WATCH_CANCEL = 0x36
    const val HEARTBEAT = 0x40
    const val HEARTBEAT_ACK = 0x41
    const val TEXT_STATUS = 0x42
    const val PC_APPS_CHUNK = 0x44
    const val NOW_PLAYING = 0x45
    const val TEXT_CHUNK = 0x53
}

object PcTextStatus {
    const val READY = 0
    const val INSERTED = 3
    const val COPIED = 4
    const val PASSWORD_FIELD = 6
    const val ERROR = 7
    const val TOO_LONG = 8
}

object PcCommand {
    const val MEDIA_PLAY_PAUSE = "MEDIA_PLAY_PAUSE"
    const val MEDIA_NEXT = "MEDIA_NEXT"
    const val MEDIA_PREV = "MEDIA_PREV"
    const val CLOSE_ALL_PC = "CLOSE_ALL_PC"
    const val MINIMIZE_ALL_PC = "MINIMIZE_ALL_PC"
    const val LOCK_PC = "LOCK_PC"
    const val FIND_PC = "FIND_PC"
    const val GET_PC_APPS = "GET_PC_APPS"
    const val OPEN_PC_APP_PREFIX = "OPEN_PC_APP:"

    fun openApp(id: String): String = "$OPEN_PC_APP_PREFIX$id"

    val ALL: Set<String> = setOf(
        MEDIA_PLAY_PAUSE,
        MEDIA_NEXT,
        MEDIA_PREV,
        CLOSE_ALL_PC,
        MINIMIZE_ALL_PC,
        LOCK_PC,
        FIND_PC,
    )
}

data class PcApp(
    val id: String,
    val name: String,
) {
    companion object {
        fun listFromJson(raw: String): List<PcApp> {
            val s = raw.trim()
            if (!s.startsWith('[') || !s.endsWith(']')) return emptyList()
            val out = ArrayList<PcApp>()
            var pos = 0
            fun skipWs() {
                while (pos < s.length && s[pos].isWhitespace()) pos++
            }
            fun readString(): String? {
                skipWs()
                if (pos >= s.length || s[pos] != '"') return null
                pos++
                val sb = StringBuilder()
                while (pos < s.length) {
                    val c = s[pos++]
                    when (c) {
                        '"' -> return sb.toString()
                        '\\' -> {
                            if (pos >= s.length) return null
                            when (val esc = s[pos++]) {
                                '"', '\\', '/' -> sb.append(esc)
                                'b' -> sb.append('\b')
                                'f' -> sb.append('\u000C')
                                'n' -> sb.append('\n')
                                'r' -> sb.append('\r')
                                't' -> sb.append('\t')
                                'u' -> {
                                    if (pos + 4 > s.length) return null
                                    val code = s.substring(pos, pos + 4).toIntOrNull(16) ?: return null
                                    sb.append(code.toChar())
                                    pos += 4
                                }
                                else -> sb.append(esc)
                            }
                        }
                        else -> sb.append(c)
                    }
                }
                return null
            }
            while (pos < s.length) {
                if (s[pos] != '{') {
                    pos++
                    continue
                }
                pos++
                var id = ""
                var name = ""
                while (pos < s.length) {
                    skipWs()
                    if (pos < s.length && s[pos] == '}') {
                        pos++
                        break
                    }
                    if (pos < s.length && s[pos] == ',') {
                        pos++
                        continue
                    }
                    val key = readString() ?: return out
                    skipWs()
                    if (pos >= s.length || s[pos] != ':') return out
                    pos++
                    val value = readString() ?: return out
                    if (key == "i") id = value.trim()
                    else if (key == "n") name = value.trim()
                }
                if (id.isNotEmpty() && name.isNotEmpty()) {
                    out.add(PcApp(id = id, name = name))
                }
            }
            return out
        }
    }
}

internal class PcAppsAssembler {
    private var session = -1
    private var total = 0
    private var totalBytes = 0
    private var chunks: Array<ByteArray?>? = null
    private var received = 0

    fun add(chunk: PcIncoming.PcAppsChunk): List<PcApp>? {
        if (chunk.totalChunks <= 0 || chunk.totalChunks > 256 ||
            chunk.sequence < 0 || chunk.sequence >= chunk.totalChunks
        ) {
            reset()
            return null
        }
        if (chunk.session != session || chunks == null || total != chunk.totalChunks) {
            reset()
            session = chunk.session
            total = chunk.totalChunks
            chunks = arrayOfNulls(chunk.totalChunks)
        }
        val active = chunks ?: return null
        if (active[chunk.sequence] == null) {
            if (totalBytes + chunk.data.size > MAX_APPS_BYTES) {
                reset()
                return null
            }
            active[chunk.sequence] = chunk.data
            totalBytes += chunk.data.size
            received++
        }
        if (received < total) return null
        val out = java.io.ByteArrayOutputStream(totalBytes)
        for (part in active) {
            if (part == null) {
                reset()
                return null
            }
            out.write(part)
        }
        reset()
        return PcApp.listFromJson(out.toByteArray().toString(Charsets.UTF_8))
    }

    fun reset() {
        session = -1
        total = 0
        totalBytes = 0
        chunks = null
        received = 0
    }

    private companion object {
        const val MAX_APPS_BYTES = 32_768
    }
}

sealed interface PcIncoming {
    data class PairRequest(val tokenHex: String, val name: String) : PcIncoming
    data object PairCancelled : PcIncoming
    data object Unpair : PcIncoming
    data class HeartbeatAck(val pcName: String? = null) : PcIncoming
    data class TextStatus(val code: Int) : PcIncoming
    data class PcAppsChunk(
        val session: Int,
        val sequence: Int,
        val totalChunks: Int,
        val data: ByteArray,
    ) : PcIncoming
    data class NowPlaying(val raw: String) : PcIncoming
    data class Unknown(val opcode: Int) : PcIncoming
}

data class PcHeartbeat(
    val sensitivity: Int,
    val batteryPercent: Int,
    val charging: Boolean,
)

fun ByteArray.toHex(): String =
    joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

fun String.hexToBytesOrNull(): ByteArray? {
    if (length % 2 != 0) return null
    val bytes = ByteArray(length / 2)
    for (i in bytes.indices) {
        val high = Character.digit(this[i * 2], 16)
        val low = Character.digit(this[i * 2 + 1], 16)
        if (high < 0 || low < 0) return null
        bytes[i] = ((high shl 4) or low).toByte()
    }
    return bytes
}

object PcPacket {
    const val PAIRING_MTU = 40
    const val MAX_TEXT_BYTES = 8192
    private const val VERSION = 1
    private const val MAX_NAME_BYTES = 16
    private const val TEXT_HEADER_BYTES = 8

    private fun packet(opcode: Int, payloadSize: Int): ByteBuffer =
        ByteBuffer.allocate(2 + payloadSize)
            .order(ByteOrder.BIG_ENDIAN)
            .put(VERSION.toByte())
            .put(opcode.toByte())

    fun mouse(dx: Int, dy: Int): ByteArray =
        packet(PcOpcode.MOUSE, 4)
            .putShort(dx.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
            .putShort(dy.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
            .array()

    /** Signed Windows wheel delta; one detent is 120, positive scrolls up. */
    fun wheel(delta: Int): ByteArray =
        packet(PcOpcode.MOUSE_WHEEL, 2)
            .putShort(delta.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
            .array()

    fun click(right: Boolean = false): ByteArray =
        packet(PcOpcode.CLICK, 1)
            .put((if (right) 2 else 1).toByte())
            .array()

    fun mouseAbsolute(u: Int, v: Int): ByteArray =
        packet(PcOpcode.MOUSE_ABS, 4)
            .putShort(u.coerceIn(0, 65535).toShort())
            .putShort(v.coerceIn(0, 65535).toShort())
            .array()

    fun mouseButton(right: Boolean = false, down: Boolean): ByteArray =
        packet(PcOpcode.MOUSE_BUTTON, 2)
            .put((if (right) 2 else 1).toByte())
            .put((if (down) 1 else 0).toByte())
            .array()

    /** Maximum UTF-8 bytes per BLE text chunk given the active GATT MTU. */
    fun maxTextChunkBytes(mtu: Int): Int = (mtu - 3 - TEXT_HEADER_BYTES).coerceIn(12, 480)

    /**
     * Splits UTF-8 text into framed BLE packets so English, Hindi, emoji and
     * multiline text transfer reliably regardless of MTU. Returns an empty list
     * when the text is empty or exceeds [MAX_TEXT_BYTES].
     */
    fun textChunks(
        session: Int,
        text: String,
        maxChunkBytes: Int = 400,
    ): List<ByteArray> {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val utf8 = normalized.toByteArray(Charsets.UTF_8)
        if (utf8.isEmpty() || utf8.size > MAX_TEXT_BYTES) return emptyList()
        val chunkSize = maxChunkBytes.coerceIn(12, 480)
        val totalChunks = (utf8.size + chunkSize - 1) / chunkSize
        val safeSession = session and 0xFFFF
        val packets = ArrayList<ByteArray>(totalChunks)
        for (seq in 0 until totalChunks) {
            val start = seq * chunkSize
            val end = minOf(start + chunkSize, utf8.size)
            val len = end - start
            packets += packet(PcOpcode.TEXT_CHUNK, 6 + len)
                .putShort(safeSession.toShort())
                .putShort(seq.toShort())
                .putShort(totalChunks.toShort())
                .put(utf8, start, len)
                .array()
        }
        return packets
    }

    fun command(command: String): ByteArray {
        val bytes = command.toByteArray(Charsets.UTF_8)
        return packet(PcOpcode.COMMAND, bytes.size)
            .put(bytes)
            .array()
    }

    fun pairCode(code: Int, tokenHex: String): ByteArray {
        val buffer = packet(PcOpcode.PAIR_CODE, 20).putInt(code)
        val token = tokenHex.hexToBytesOrNull() ?: ByteArray(0)
        buffer.put(token, 0, minOf(token.size, 16))
        return buffer.array()
    }

    fun heartbeat(
        sensitivity: Int,
        batteryPercent: Int,
        charging: Boolean,
        name: String? = null,
    ): ByteArray {
        val nameBytes = DeviceNames.bleSafe(name, "").toByteArray(Charsets.UTF_8)
        return packet(PcOpcode.HEARTBEAT, 3 + nameBytes.size)
            .put(sensitivity.toByte())
            .put(batteryPercent.coerceIn(0, 100).toByte())
            .put((if (charging) 1 else 0).toByte())
            .put(nameBytes)
            .array()
    }

    fun approved(): ByteArray = packet(PcOpcode.APPROVED, 0).array()

    fun rejected(): ByteArray = packet(PcOpcode.TOKEN_REJECTED, 0).array()

    fun cancelled(): ByteArray = packet(PcOpcode.WATCH_CANCEL, 0).array()

    fun unpair(): ByteArray = packet(PcOpcode.UNPAIR, 0).array()

    fun parse(packet: ByteArray): PcIncoming? {
        if (packet.size < 2 || packet[0].toInt() != VERSION) return null
        val opcode = packet[1].toInt() and 0xFF
        return when (opcode) {
            PcOpcode.PAIR_REQUEST -> {
                if (packet.size < 18) {
                    PcIncoming.Unknown(opcode)
                } else {
                    val tokenHex = packet.copyOfRange(2, 18).toHex()
                    val nameBytes = packet.copyOfRange(18, packet.size)
                        .let { if (it.size > MAX_NAME_BYTES) it.copyOf(MAX_NAME_BYTES) else it }
                    val parsedName = DeviceNames.parseOptionalUtf8(nameBytes, 0, MAX_NAME_BYTES)
                        ?: String(nameBytes, Charsets.UTF_8)
                    PcIncoming.PairRequest(tokenHex, parsedName)
                }
            }
            PcOpcode.PC_CANCEL -> PcIncoming.PairCancelled
            PcOpcode.UNPAIR -> PcIncoming.Unpair
            PcOpcode.HEARTBEAT_ACK -> PcIncoming.HeartbeatAck(parseHeartbeatAckName(packet))
            PcOpcode.TEXT_STATUS ->
                if (packet.size < 3) PcIncoming.Unknown(opcode)
                else PcIncoming.TextStatus(packet[2].toInt() and 0xFF)
            PcOpcode.PC_APPS_CHUNK -> {
                if (packet.size < 9) {
                    PcIncoming.Unknown(opcode)
                } else {
                    val buf = ByteBuffer.wrap(packet).order(ByteOrder.BIG_ENDIAN).apply { position(2) }
                    val session = buf.short.toInt() and 0xFFFF
                    val seq = buf.short.toInt() and 0xFFFF
                    val total = buf.short.toInt() and 0xFFFF
                    val data = packet.copyOfRange(8, packet.size)
                    PcIncoming.PcAppsChunk(session, seq, total, data)
                }
            }
            PcOpcode.NOW_PLAYING -> {
                val raw = String(packet, 2, packet.size - 2, Charsets.UTF_8)
                PcIncoming.NowPlaying(raw)
            }
            else -> PcIncoming.Unknown(opcode)
        }
    }

    fun parseMouse(packet: ByteArray): Pair<Int, Int> {
        val buffer = ByteBuffer.wrap(packet).order(ByteOrder.BIG_ENDIAN).apply { position(2) }
        return buffer.short.toInt() to buffer.short.toInt()
    }

    fun parseCommand(packet: ByteArray): String =
        String(packet, 2, packet.size - 2, Charsets.UTF_8)

    fun parsePairCode(packet: ByteArray): Int =
        ByteBuffer.wrap(packet).order(ByteOrder.BIG_ENDIAN).getInt(2)

    fun parseHeartbeat(packet: ByteArray): PcHeartbeat =
        PcHeartbeat(
            sensitivity = packet[2].toInt() and 0xFF,
            batteryPercent = packet[3].toInt() and 0xFF,
            charging = (packet[4].toInt() and 0xFF) and 1 == 1,
        )

    fun parseHeartbeatName(packet: ByteArray): String? =
        DeviceNames.parseOptionalUtf8(packet, 5, MAX_NAME_BYTES)

    fun parseHeartbeatAckName(packet: ByteArray): String? =
        DeviceNames.parseOptionalUtf8(packet, 2, MAX_NAME_BYTES)
}
