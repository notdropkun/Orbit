package com.pieceofsheit.watchremote.shared

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PcLanProtocolTest {
    @Test fun encryptedFrameRoundTripsAndAuthenticates() {
        val key = ByteArray(32) { it.toByte() }
        val out = ByteArrayOutputStream()
        val stream = DataOutputStream(out)
        PcLanProtocol.writeEncrypted(stream, PcLanOpcode.COMMAND, "MEDIA_NEXT".toByteArray(), key)

        val frame = PcLanProtocol.readFrame(DataInputStream(ByteArrayInputStream(out.toByteArray())), key)
        assertNotNull(frame)
        assertEquals(PcLanOpcode.COMMAND, frame!!.opcode)
        assertEquals("MEDIA_NEXT", String(frame.payload))
    }

    @Test fun encryptedFrameIsUnreadableWithoutTheKey() {
        val key = ByteArray(32) { it.toByte() }
        val out = ByteArrayOutputStream()
        PcLanProtocol.writeEncrypted(
            DataOutputStream(out),
            PcLanOpcode.COMMAND,
            "LOCK_PC".toByteArray(),
            key,
        )
        assertNull(PcLanProtocol.readFrame(DataInputStream(ByteArrayInputStream(out.toByteArray())), null))
        val wrong = ByteArray(32) { (it + 1).toByte() }
        assertNull(PcLanProtocol.readFrame(DataInputStream(ByteArrayInputStream(out.toByteArray())), wrong))
    }

    @Test fun macFrameVerifiesOnlyWithTheSharedKey() {
        val key = ByteArray(32) { (it * 3).toByte() }
        val out = ByteArrayOutputStream()
        PcLanProtocol.writeMac(DataOutputStream(out), PcLanOpcode.PAIR_APPROVE, ByteArray(0), key)
        val frame = PcLanProtocol.readFrame(DataInputStream(ByteArrayInputStream(out.toByteArray())))
        assertNotNull(frame)
        assertTrue(PcLanProtocol.verifyMac(frame!!, key))
        assertFalse(PcLanProtocol.verifyMac(frame, ByteArray(32)))
    }

    @Test fun pairingBeaconRoundTripsAndRejectsOtherMagic() {
        val beacon = PcLanProtocol.encodeBeacon("a1b2", "DESKTOP-TEST", 41751, true)
        val parsed = PcLanProtocol.parseBeacon(beacon, beacon.size, "192.168.1.40")
        assertEquals(
            DiscoveredPc("a1b2", "DESKTOP-TEST", "192.168.1.40", 41751, true),
            parsed,
        )
        val wrong = "ORBITTV1|a1b2|DESKTOP|41751|1".toByteArray()
        assertNull(PcLanProtocol.parseBeacon(wrong, wrong.size, "192.168.1.40"))
    }

    @Test fun sasCodeIsStableRegardlessOfKeyOrder() {
        val shared = ByteArray(32) { (it + 7).toByte() }
        val a = ByteArray(91) { (it + 1).toByte() }
        val b = ByteArray(91) { (it + 2).toByte() }
        assertEquals(PcLanCrypto.sasCode(shared, a, b), PcLanCrypto.sasCode(shared, b, a))
        assertEquals(6, PcLanCrypto.sasCode(shared, a, b).length)
    }

    @Test fun textChunksReassembleUnicode() {
        val sample = "Hello, नमस्ते! 🚀\nSecond line"
        val chunks = PcLanProtocol.buildTextChunks(session = 3, text = sample, chunkSize = 12)
        assertTrue(chunks.size > 1)
        val assembler = PcLanTextAssembler()
        var result: String? = null
        chunks.forEach { result = assembler.add(it) ?: result }
        assertEquals(sample, result)
    }

    @Test fun tamperedCiphertextIsRejected() {
        val key = ByteArray(32) { it.toByte() }
        val out = ByteArrayOutputStream()
        PcLanProtocol.writeEncrypted(DataOutputStream(out), PcLanOpcode.COMMAND, "ABC".toByteArray(), key)
        val bytes = out.toByteArray()
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        assertNull(PcLanProtocol.readFrame(DataInputStream(ByteArrayInputStream(bytes)), key))
    }

    @Test fun relabelingTheOpcodeBreaksTheSeal() {
        val key = ByteArray(32) { it.toByte() }
        val out = ByteArrayOutputStream()
        PcLanProtocol.writeEncrypted(DataOutputStream(out), PcLanOpcode.COMMAND, "ABC".toByteArray(), key)
        val bytes = out.toByteArray()
        bytes[4] = PcLanOpcode.HEARTBEAT.toByte()
        assertNull(PcLanProtocol.readFrame(DataInputStream(ByteArrayInputStream(bytes)), key))
    }

    @Test fun ecdhKeyPairSharesTheSameSecret() {
        val watch = PcLanCrypto.generateEcdhKeyPair()
        val pc = PcLanCrypto.generateEcdhKeyPair()
        val watchKey = PcLanCrypto.deriveSharedKey(watch.private, pc.public.encoded)
        val pcKey = PcLanCrypto.deriveSharedKey(pc.private, watch.public.encoded)
        assertArrayEquals(watchKey, pcKey)
        assertEquals(32, watchKey.size)
    }

    @Test fun heartbeatNamesRoundTripAndLegacyPayloadStaysEmpty() {
        assertTrue(PcLanNames.encodeHeartbeat(null).isEmpty())
        assertTrue(PcLanNames.encodeHeartbeat("   ").isEmpty())
        assertNull(PcLanNames.decodeHeartbeat(ByteArray(0)))
        assertEquals("Desk PC", PcLanNames.decodeHeartbeat(PcLanNames.encodeHeartbeat("  Desk   PC ")))
        val long = PcLanNames.decodeHeartbeat(PcLanNames.encodeHeartbeat("a".repeat(40)))!!
        assertEquals(24, long.codePointCount(0, long.length))
        assertNull(PcLanNames.decodeHeartbeat(byteArrayOf(0xFF.toByte(), 0xFE.toByte())))
    }
}
