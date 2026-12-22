package com.pieceofsheit.watchremote.shared

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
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
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Windows LAN control. All post-pairing payloads are AES-GCM sealed; only the
 * ECDH handshake travels in clear, and the pairing approval is HMAC-signed.
 */
object PcLanNetworkConfig {
    const val NSD_SERVICE_TYPE = "_orbit-pc._tcp."
    const val DEFAULT_TCP_PORT = 41751
    const val BEACON_PORT = 41752
    const val MAX_TEXT_BYTES = 8192
    const val MAX_FRAME_BYTES = 16_384
}

object PcLanOpcode {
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

    const val COMMAND: Int = 0x20
    const val HEARTBEAT: Int = 0x40
    const val HEARTBEAT_ACK: Int = 0x41
    const val TEXT_STATUS: Int = 0x42
    const val PC_APPS_CHUNK: Int = 0x44
    const val WATCH_ACTION: Int = 0x46
    const val WATCH_ACTION_ACK: Int = 0x47
    const val PC_NOW_PLAYING: Int = 0x48
    const val FILE_META: Int = 0x49
    const val FILE_CHUNK: Int = 0x4A
    const val FILE_END: Int = 0x4B
    const val FILE_ACK: Int = 0x4C
    const val RELAY_TO_PHONE: Int = 0x4D
    const val TEXT_CHUNK: Int = 0x53
}

/** Safe bounds for encrypted LAN file transfer in both directions. */
object PcLanFileRules {
    const val MAX_FILE_BYTES = 100L * 1024 * 1024
    const val CHUNK_BYTES = 8192
    const val MAX_NAME_CHARS = 120
}

data class PcLanFileMeta(
    val id: String,
    val name: String,
    val mime: String,
    val size: Long,
) {
    fun toJson(): String = org.json.JSONObject().apply {
        put("id", id)
        put("name", name)
        put("mime", mime)
        put("size", size)
    }.toString()

    companion object {
        fun newFor(name: String, mime: String, size: Long): PcLanFileMeta? {
            val id = BeamPaths.newId()
            val cleanName = BeamRules.sanitizeName(name, "")
            val cleanMime = BeamRules.cleanMime(mime)
            if (!BeamPaths.isSafeId(id) || cleanName.isBlank()) return null
            if (size !in 1..PcLanFileRules.MAX_FILE_BYTES) return null
            return PcLanFileMeta(id, cleanName.take(PcLanFileRules.MAX_NAME_CHARS), cleanMime, size)
        }

        fun fromJson(raw: String?): PcLanFileMeta? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val obj = org.json.JSONObject(raw)
                val id = obj.optString("id").trim()
                val name = BeamRules.sanitizeName(obj.optString("name"), "")
                val mime = BeamRules.cleanMime(obj.optString("mime"))
                val size = obj.optLong("size", -1L)
                if (!BeamPaths.isSafeId(id)) return@runCatching null
                if (name.isBlank() || size !in 1..PcLanFileRules.MAX_FILE_BYTES) return@runCatching null
                PcLanFileMeta(id, name.take(PcLanFileRules.MAX_NAME_CHARS), mime, size)
            }.getOrNull()
        }
    }
}

data class PcLanFileAck(
    val id: String,
    val ok: Boolean,
    val message: String? = null,
) {
    fun toJson(): String = org.json.JSONObject().apply {
        put("id", id)
        put("ok", ok)
        message?.takeIf { it.isNotBlank() }?.let { put("message", it.take(240)) }
    }.toString()

    companion object {
        fun fromJson(raw: String?): PcLanFileAck? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val obj = org.json.JSONObject(raw)
                val id = obj.optString("id").trim()
                if (!BeamPaths.isSafeId(id)) return@runCatching null
                PcLanFileAck(
                    id = id,
                    ok = obj.optBoolean("ok", false),
                    message = obj.optString("message").trim().takeIf { it.isNotEmpty() }?.take(240),
                )
            }.getOrNull()
        }
    }
}

data class DiscoveredPc(
    val id: String,
    val name: String,
    val host: String,
    val tcpPort: Int,
    val pairingActive: Boolean,
)

data class PcLanFrame(
    val opcode: Int,
    val payload: ByteArray,
    val mac: ByteArray,
    val nonce: ByteArray,
)

object PcLanCrypto {
    private val random = SecureRandom()
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128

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

    fun verify(expected: ByteArray, actual: ByteArray): Boolean =
        expected.size == actual.size && MessageDigest.isEqual(expected, actual)

    fun seal(key: ByteArray, opcode: Int, payload: ByteArray, nonce: ByteArray = randomNonce(NONCE_BYTES)): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(TAG_BITS, nonce),
        )
        cipher.updateAAD(byteArrayOf(opcode.toByte()))
        return nonce + cipher.doFinal(payload)
    }

    fun open(key: ByteArray, opcode: Int, body: ByteArray): ByteArray? {
        if (body.size < NONCE_BYTES + 16) return null
        return runCatching {
            val nonce = body.copyOfRange(0, NONCE_BYTES)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(key, "AES"),
                GCMParameterSpec(TAG_BITS, nonce),
            )
            cipher.updateAAD(byteArrayOf(opcode.toByte()))
            cipher.doFinal(body, NONCE_BYTES, body.size - NONCE_BYTES)
        }.getOrNull()
    }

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

    private fun compareBytes(a: ByteArray, b: ByteArray): Int {
        val min = minOf(a.size, b.size)
        for (i in 0 until min) {
            val cmp = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
            if (cmp != 0) return cmp
        }
        return a.size - b.size
    }
}

object PcLanProtocol {
    private const val HEADER_MAGIC = "ORBITPC1"
    private const val KIND_PLAIN = 0
    private const val KIND_MAC = 16
    private const val KIND_AES_GCM = 12

    fun writePlain(out: DataOutputStream, opcode: Int, payload: ByteArray) {
        write(out, opcode, payload, kind = KIND_PLAIN, body = payload)
    }

    fun writeMac(out: DataOutputStream, opcode: Int, payload: ByteArray, key: ByteArray) {
        val mac = PcLanCrypto.hmac16(key, opcode, payload)
        write(out, opcode, payload, kind = KIND_MAC, body = payload + mac)
    }

    fun writeEncrypted(out: DataOutputStream, opcode: Int, payload: ByteArray, key: ByteArray) {
        write(out, opcode, payload, kind = KIND_AES_GCM, body = PcLanCrypto.seal(key, opcode, payload))
    }

    private fun write(
        out: DataOutputStream,
        opcode: Int,
        payload: ByteArray,
        kind: Int,
        body: ByteArray,
    ) {
        out.writeInt(2 + body.size)
        out.writeByte(opcode)
        out.writeByte(kind)
        out.write(body)
        out.flush()
    }

    fun readFrame(
        input: DataInputStream,
        key: ByteArray? = null,
        maxFrameBytes: Int = PcLanNetworkConfig.MAX_FRAME_BYTES,
    ): PcLanFrame? {
        val total = input.readInt()
        if (total < 2 || total > maxFrameBytes) return null
        val opcode = input.readUnsignedByte()
        val kind = input.readUnsignedByte()
        val body = ByteArray(total - 2)
        input.readFully(body)
        return when (kind) {
            KIND_PLAIN -> PcLanFrame(opcode, body, ByteArray(0), ByteArray(0))
            KIND_MAC -> {
                if (body.size < KIND_MAC) return null
                PcLanFrame(
                    opcode = opcode,
                    payload = body.copyOfRange(0, body.size - KIND_MAC),
                    mac = body.copyOfRange(body.size - KIND_MAC, body.size),
                    nonce = ByteArray(0),
                )
            }
            KIND_AES_GCM -> {
                if (key == null) return null
                val payload = PcLanCrypto.open(key, opcode, body) ?: return null
                PcLanFrame(
                    opcode = opcode,
                    payload = payload,
                    mac = ByteArray(0),
                    nonce = body.copyOfRange(0, KIND_AES_GCM),
                )
            }
            else -> null
        }
    }

    fun verifyMac(frame: PcLanFrame, key: ByteArray): Boolean {
        if (frame.mac.size != 16) return false
        return PcLanCrypto.verify(
            PcLanCrypto.hmac16(key, frame.opcode, frame.payload),
            frame.mac,
        )
    }

    fun encodeBeacon(id: String, name: String, tcpPort: Int, pairingActive: Boolean): ByteArray {
        val cleanName = name.replace('|', ' ').replace('\n', ' ').trim().take(32)
        val cleanId = id.replace('|', '_').trim().take(16)
        val flag = if (pairingActive) "1" else "0"
        return "$HEADER_MAGIC|$cleanId|$cleanName|$tcpPort|$flag".toByteArray(Charsets.UTF_8)
    }

    fun parseBeacon(data: ByteArray, length: Int, senderHost: String): DiscoveredPc? {
        if (length <= 0 || length > 256 || data.size < length) return null
        val parts = String(data, 0, length, Charsets.UTF_8).split('|')
        if (parts.size != 5 || parts[0] != HEADER_MAGIC) return null
        val id = parts[1].trim()
        val name = parts[2].trim()
        val tcpPort = parts[3].toIntOrNull() ?: return null
        if (id.isEmpty() || name.isEmpty() || tcpPort !in 1024..65535) return null
        return DiscoveredPc(
            id = id,
            name = name,
            host = senderHost,
            tcpPort = tcpPort,
            pairingActive = parts[4] == "1",
        )
    }

    fun buildTextChunks(
        session: Int,
        text: String,
        chunkSize: Int = 480,
        maxBytes: Int = PcLanNetworkConfig.MAX_TEXT_BYTES,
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
            list.add(
                ByteBuffer.allocate(6 + len).order(ByteOrder.BIG_ENDIAN)
                    .putShort((session and 0xFFFF).toShort())
                    .putShort(seq.toShort())
                    .putShort(total.toShort())
                    .put(utf8, start, len)
                    .array(),
            )
        }
        return list
    }
}

class PcLanTextAssembler(private val maxBytes: Int = PcLanNetworkConfig.MAX_TEXT_BYTES) {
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

/** Optional UTF-8 names carried in LAN heartbeat payloads; empty payload is legacy. */
object PcLanNames {
    fun encodeHeartbeat(name: String?): ByteArray =
        DeviceNames.normalize(name)?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)

    fun decodeHeartbeat(payload: ByteArray): String? =
        DeviceNames.parseOptionalUtf8(payload, 0, 256)
}
