package com.pieceofsheit.watchremote.shared

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object TvNetworkConfig {
    const val NSD_SERVICE_TYPE = "_orbit-tv._tcp."
    const val DEFAULT_TCP_PORT = 41738
    const val DEFAULT_UDP_PORT = 41739
    const val BEACON_PORT = 41740
    const val MAX_TEXT_BYTES = 8192
    const val MAX_APPS_BYTES = 32768
}

object LanSecurity {
    /**
     * Allows only local/private LAN addresses (RFC1918 IPv4, link-local,
     * loopback for tests, or IPv6 ULA/link-local) and rejects public IPs.
     */
    fun isPrivateLanAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isMulticastAddress) return false
        if (address.isLoopbackAddress || address.isSiteLocalAddress || address.isLinkLocalAddress) {
            return true
        }
        val raw = address.address
        if (address is Inet4Address && raw.size == 4) {
            val b0 = raw[0].toInt() and 0xFF
            val b1 = raw[1].toInt() and 0xFF
            return when {
                b0 == 10 -> true
                b0 == 172 && b1 in 16..31 -> true
                b0 == 192 && b1 == 168 -> true
                b0 == 169 && b1 == 254 -> true
                b0 == 127 -> true
                else -> false
            }
        }
        if (address is Inet6Address && raw.size == 16) {
            val b0 = raw[0].toInt() and 0xFF
            val b1 = raw[1].toInt() and 0xFF
            return (b0 and 0xFE) == 0xFC || (b0 == 0xFE && (b1 and 0xC0) == 0x80)
        }
        return false
    }
}

object TvOpcode {
    const val PAIR_HELLO: Int = 0x01
    const val PAIR_CHALLENGE: Int = 0x02
    const val PAIR_APPROVE: Int = 0x03
    const val PAIR_RESULT: Int = 0x04
    const val AUTH_HELLO: Int = 0x05
    const val AUTH_CHALLENGE: Int = 0x06
    const val AUTH_PROOF: Int = 0x07
    const val AUTH_OK: Int = 0x08
    const val AUTH_FAIL: Int = 0x09
    const val UNPAIR: Int = 0x0A

    const val MOUSE_REL: Int = 0x10
    const val CLICK: Int = 0x11
    const val MOUSE_ABS: Int = 0x12
    const val MOUSE_BUTTON: Int = 0x13
    const val SCROLL: Int = 0x14
    const val NAV: Int = 0x20

    const val HEARTBEAT: Int = 0x40
    const val HEARTBEAT_ACK: Int = 0x41
    const val TEXT_STATUS: Int = 0x42
    const val GET_TV_APPS: Int = 0x43
    const val TV_APPS_CHUNK: Int = 0x44
    const val OPEN_TV_APP: Int = 0x45
    const val SET_ACCENT: Int = 0x48
    const val TEXT_CHUNK: Int = 0x53
}

object TvNavKey {
    const val BACK = "BACK"
    const val HOME = "HOME"
    const val DPAD_UP = "DPAD_UP"
    const val DPAD_DOWN = "DPAD_DOWN"
    const val DPAD_LEFT = "DPAD_LEFT"
    const val DPAD_RIGHT = "DPAD_RIGHT"
    const val DPAD_CENTER = "DPAD_CENTER"
    const val VOL_UP = "VOL_UP"
    const val VOL_DOWN = "VOL_DOWN"
    const val MUTE = "MUTE"
    const val PLAY_PAUSE = "PLAY_PAUSE"

    val ALL = setOf(
        BACK, HOME, DPAD_UP, DPAD_DOWN, DPAD_LEFT, DPAD_RIGHT, DPAD_CENTER,
        VOL_UP, VOL_DOWN, MUTE, PLAY_PAUSE,
    )
}

object TvTextStatus {
    const val INSERTED = 3
    const val COPIED = 4
    const val NO_FOCUS = 5
    const val PASSWORD_FIELD = 6
    const val ERROR = 7
    const val TOO_LONG = 8
}

data class DiscoveredTv(
    val id: String,
    val name: String,
    val host: String,
    val tcpPort: Int,
    val udpPort: Int,
    val pairingActive: Boolean,
)

data class TvTcpFrame(
    val opcode: Int,
    val payload: ByteArray,
    val mac: ByteArray,
)

data class TvUdpInput(
    val opcode: Int,
    val sequence: Int,
    val dx: Int,
    val dy: Int,
) {
    /** Unsigned 16-bit absolute X used by [TvOpcode.MOUSE_ABS]. */
    val u: Int get() = dx and 0xFFFF

    /** Unsigned 16-bit absolute Y used by [TvOpcode.MOUSE_ABS]. */
    val v: Int get() = dy and 0xFFFF
}

object TvCrypto {
    private val random = SecureRandom()

    fun generateEcdhKeyPair(): KeyPair {
        val gen = KeyPairGenerator.getInstance("EC")
        gen.initialize(ECGenParameterSpec("secp256r1"), random)
        return gen.generateKeyPair()
    }

    fun deriveSharedKey(privateKey: PrivateKey, peerPublicEncoded: ByteArray): ByteArray {
        val pubKey = KeyFactory.getInstance("EC")
            .generatePublic(X509EncodedKeySpec(peerPublicEncoded))
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(privateKey)
        ka.doPhase(pubKey, true)
        return MessageDigest.getInstance("SHA-256").digest(ka.generateSecret())
    }

    fun sasCode(sharedKey: ByteArray, aPub: ByteArray, bPub: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(sharedKey)
        // Sort public keys lexicographically so both ends compute the exact same SAS code.
        val first: ByteArray
        val second: ByteArray
        if (compareBytes(aPub, bPub) <= 0) {
            first = aPub
            second = bPub
        } else {
            first = bPub
            second = aPub
        }
        md.update(first)
        md.update(second)
        val digest = md.digest()
        val num = ByteBuffer.wrap(digest).order(ByteOrder.BIG_ENDIAN).getInt(0) and 0x7FFFFFFF
        return (num % 1_000_000).toString().padStart(6, '0')
    }

    fun randomNonce(size: Int = 16): ByteArray = ByteArray(size).also(random::nextBytes)

    fun hmac16(key: ByteArray, opcode: Int, payload: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        mac.update(opcode.toByte())
        mac.update(payload)
        return mac.doFinal().copyOf(16)
    }

    fun hmac8(key: ByteArray, data: ByteArray, length: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        mac.update(data, 0, length)
        return mac.doFinal().copyOf(8)
    }

    fun verifyHmac(expected: ByteArray, actual: ByteArray): Boolean =
        expected.size == actual.size && MessageDigest.isEqual(expected, actual)

    private fun compareBytes(a: ByteArray, b: ByteArray): Int {
        val min = minOf(a.size, b.size)
        for (i in 0 until min) {
            val cmp = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
            if (cmp != 0) return cmp
        }
        return a.size - b.size
    }
}

object TvProtocol {
    private const val HEADER_MAGIC = "ORBITTV1"

    fun writeTcpFrame(
        out: DataOutputStream,
        opcode: Int,
        payload: ByteArray,
        hmacKey: ByteArray? = null,
    ) {
        val mac = if (hmacKey != null) TvCrypto.hmac16(hmacKey, opcode, payload) else ByteArray(0)
        out.writeInt(1 + 1 + payload.size + mac.size)
        out.writeByte(opcode)
        out.writeByte(mac.size)
        out.write(payload)
        if (mac.isNotEmpty()) out.write(mac)
        out.flush()
    }

    fun readTcpFrame(input: DataInputStream, maxFrameBytes: Int = 16_384): TvTcpFrame? {
        val total = input.readInt()
        if (total < 2 || total > maxFrameBytes) return null
        val opcode = input.readUnsignedByte()
        val macLen = input.readUnsignedByte()
        if (macLen !in listOf(0, 16) || total < 2 + macLen) return null
        val payloadLen = total - 2 - macLen
        val payload = ByteArray(payloadLen)
        input.readFully(payload)
        val mac = ByteArray(macLen)
        if (macLen > 0) input.readFully(mac)
        return TvTcpFrame(opcode = opcode, payload = payload, mac = mac)
    }

    fun verifyTcpMac(frame: TvTcpFrame, hmacKey: ByteArray): Boolean {
        if (frame.mac.size != 16) return false
        val expected = TvCrypto.hmac16(hmacKey, frame.opcode, frame.payload)
        return TvCrypto.verifyHmac(expected, frame.mac)
    }

    /** Encodes a 17-byte authenticated UDP packet: [opcode(1)][seq(4)][dx(2)][dy(2)][hmac8(8)]. */
    fun encodeUdpMotion(
        opcode: Int,
        sequence: Int,
        dx: Int,
        dy: Int,
        hmacKey: ByteArray,
    ): ByteArray {
        val buf = ByteBuffer.allocate(17).order(ByteOrder.BIG_ENDIAN)
        buf.put(opcode.toByte())
        buf.putInt(sequence)
        buf.putShort(dx.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
        buf.putShort(dy.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
        val raw = buf.array()
        val mac = TvCrypto.hmac8(hmacKey, raw, 9)
        System.arraycopy(mac, 0, raw, 9, 8)
        return raw
    }

    /**
     * Encodes a 17-byte authenticated UDP absolute pointer packet:
     * [opcode=MOUSE_ABS][seq][u(2 unsigned)][v(2 unsigned)][hmac8(8)].
     */
    fun encodeUdpAbsolute(
        sequence: Int,
        u: Int,
        v: Int,
        hmacKey: ByteArray,
    ): ByteArray {
        val buf = ByteBuffer.allocate(17).order(ByteOrder.BIG_ENDIAN)
        buf.put(TvOpcode.MOUSE_ABS.toByte())
        buf.putInt(sequence)
        buf.putShort(u.coerceIn(0, 65535).toShort())
        buf.putShort(v.coerceIn(0, 65535).toShort())
        val raw = buf.array()
        val mac = TvCrypto.hmac8(hmacKey, raw, 9)
        System.arraycopy(mac, 0, raw, 9, 8)
        return raw
    }

    fun decodeUdpMotion(
        packet: ByteArray,
        length: Int,
        hmacKey: ByteArray,
    ): TvUdpInput? {
        if (length != 17 || packet.size < 17) return null
        val expected = TvCrypto.hmac8(hmacKey, packet, 9)
        val actual = packet.copyOfRange(9, 17)
        if (!TvCrypto.verifyHmac(expected, actual)) return null
        val buf = ByteBuffer.wrap(packet, 0, 9).order(ByteOrder.BIG_ENDIAN)
        val opcode = buf.get().toInt() and 0xFF
        val seq = buf.getInt()
        val dx = buf.getShort().toInt()
        val dy = buf.getShort().toInt()
        return TvUdpInput(opcode = opcode, sequence = seq, dx = dx, dy = dy)
    }

    fun encodePairingBeacon(id: String, name: String, tcpPort: Int, udpPort: Int, pairingActive: Boolean): ByteArray {
        val cleanName = name.replace('|', ' ').replace('\n', ' ').trim().take(32)
        val cleanId = id.replace('|', '_').trim().take(16)
        val flag = if (pairingActive) "1" else "0"
        return "$HEADER_MAGIC|$cleanId|$cleanName|$tcpPort|$udpPort|$flag".toByteArray(Charsets.UTF_8)
    }

    fun parsePairingBeacon(data: ByteArray, length: Int, senderHost: String): DiscoveredTv? {
        if (length <= 0 || length > 256 || data.size < length) return null
        val parts = String(data, 0, length, Charsets.UTF_8).split('|')
        if (parts.size != 6 || parts[0] != HEADER_MAGIC) return null
        val id = parts[1].trim()
        val name = parts[2].trim()
        val tcpPort = parts[3].toIntOrNull() ?: return null
        val udpPort = parts[4].toIntOrNull() ?: return null
        if (id.isEmpty() || name.isEmpty() || tcpPort !in 1024..65535 || udpPort !in 1024..65535) {
            return null
        }
        return DiscoveredTv(
            id = id,
            name = name,
            host = senderHost,
            tcpPort = tcpPort,
            udpPort = udpPort,
            pairingActive = parts[5] == "1",
        )
    }

    fun buildTextChunks(
        session: Int,
        text: String,
        chunkSize: Int = 512,
        maxBytes: Int = TvNetworkConfig.MAX_TEXT_BYTES,
    ): List<ByteArray> {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val utf8 = normalized.toByteArray(Charsets.UTF_8)
        if (utf8.isEmpty() || utf8.size > maxBytes) return emptyList()
        val max = chunkSize.coerceIn(12, 1024)
        val total = (utf8.size + max - 1) / max
        val list = ArrayList<ByteArray>(total)
        for (seq in 0 until total) {
            val start = seq * max
            val len = minOf(max, utf8.size - start)
            val pkt = ByteBuffer.allocate(6 + len).order(ByteOrder.BIG_ENDIAN)
                .putShort((session and 0xFFFF).toShort())
                .putShort(seq.toShort())
                .putShort(total.toShort())
                .put(utf8, start, len)
                .array()
            list.add(pkt)
        }
        return list
    }

    fun encodeClick(right: Boolean): ByteArray = byteArrayOf(if (right) 2 else 1)

    fun encodeButton(right: Boolean, down: Boolean): ByteArray =
        byteArrayOf(if (right) 2 else 1, if (down) 1 else 0)

    fun encodeMouseAbsolute(u: Int, v: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN)
            .putShort(u.coerceIn(0, 65535).toShort())
            .putShort(v.coerceIn(0, 65535).toShort())
            .array()

    fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    fun hexToBytesOrNull(hex: String): ByteArray? {
        if (hex.length % 2 != 0) return null
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(hex[i * 2], 16)
            val lo = Character.digit(hex[i * 2 + 1], 16)
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }
}

class TvTextAssembler(private val maxBytes: Int = TvNetworkConfig.MAX_TEXT_BYTES) {
    private var session = -1
    private var total = 0
    private var totalBytes = 0
    private var chunks: Array<ByteArray?>? = null
    private var received = 0

    fun add(payload: ByteArray): String? {
        if (payload.size < 7) return null
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        val chunkSession = buf.getShort().toInt() and 0xFFFF
        val seq = buf.getShort().toInt() and 0xFFFF
        val chunkTotal = buf.getShort().toInt() and 0xFFFF
        val slice = payload.copyOfRange(6, payload.size)

        if (chunkTotal <= 0 || chunkTotal > 256 || seq >= chunkTotal) {
            reset()
            return null
        }
        if (chunkSession != session || chunks == null || total != chunkTotal) {
            reset()
            session = chunkSession
            total = chunkTotal
            chunks = arrayOfNulls(chunkTotal)
        }
        val active = chunks ?: return null
        if (active[seq] == null) {
            if (totalBytes + slice.size > maxBytes) {
                reset()
                return null
            }
            active[seq] = slice
            totalBytes += slice.size
            received++
        }
        if (received < total) return null
        val out = ByteArrayOutputStream(totalBytes)
        for (part in active) {
            if (part == null) {
                reset()
                return null
            }
            out.write(part)
        }
        reset()
        return out.toByteArray().toString(Charsets.UTF_8)
    }

    fun reset() {
        session = -1
        total = 0
        totalBytes = 0
        chunks = null
        received = 0
    }
}

data class TvAppInfo(
    val packageName: String,
    val label: String,
) {
    companion object {
        fun listToJson(apps: List<TvAppInfo>): String {
            val sb = StringBuilder("[")
            apps.forEachIndexed { idx, app ->
                if (idx > 0) sb.append(',')
                sb.append("{\"p\":\"").append(escape(app.packageName))
                sb.append("\",\"l\":\"").append(escape(app.label)).append("\"}")
            }
            sb.append(']')
            return sb.toString()
        }

        fun listFromJson(raw: String): List<TvAppInfo> {
            val s = raw.trim()
            if (!s.startsWith('[') || !s.endsWith(']')) return emptyList()
            val out = ArrayList<TvAppInfo>()
            var pos = 0
            fun skipWs() {
                while (pos < s.length && s[pos].isWhitespace()) pos++
            }
            fun readStr(): String? {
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
                var pkg = ""
                var label = ""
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
                    val key = readStr() ?: return out
                    skipWs()
                    if (pos >= s.length || s[pos] != ':') return out
                    pos++
                    val value = readStr() ?: return out
                    if (key == "p") pkg = value.trim()
                    else if (key == "l") label = value.trim()
                }
                if (pkg.isNotEmpty() && label.isNotEmpty()) {
                    out.add(TvAppInfo(packageName = pkg, label = label))
                }
            }
            return out
        }

        private fun escape(text: String): String = buildString(text.length) {
            for (c in text) {
                when (c) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(c)
                }
            }
        }
    }
}

class TvAppsAssembler {
    private val textAssembler = TvTextAssembler(TvNetworkConfig.MAX_APPS_BYTES)

    fun add(payload: ByteArray): List<TvAppInfo>? {
        val raw = textAssembler.add(payload) ?: return null
        return TvAppInfo.listFromJson(raw)
    }

    fun reset() = textAssembler.reset()

    companion object {
        fun encodeChunks(session: Int, apps: List<TvAppInfo>): List<ByteArray> =
            TvProtocol.buildTextChunks(
                session = session,
                text = TvAppInfo.listToJson(apps),
                chunkSize = 480,
                maxBytes = TvNetworkConfig.MAX_APPS_BYTES,
            )
    }
}

/** Optional UTF-8 names carried in TV heartbeat payloads; empty payload is legacy. */
object TvNames {
    fun encodeHeartbeat(name: String?): ByteArray =
        DeviceNames.normalize(name)?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)

    fun decodeHeartbeat(payload: ByteArray): String? =
        DeviceNames.parseOptionalUtf8(payload, 0, 256)
}
