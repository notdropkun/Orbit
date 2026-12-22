package com.pieceofsheit.watchremote.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PcProtocolTest {
    @Test fun mousePacketIsSixBytesAndRoundTrips() {
        val packet = PcPacket.mouse(dx = -12, dy = 300)
        assertEquals(6, packet.size)
        val incoming = PcPacket.parse(packet) as PcIncoming.Unknown
        assertEquals(PcOpcode.MOUSE, incoming.opcode)
        assertEquals(-12, PcPacket.parseMouse(packet).first)
        assertEquals(300, PcPacket.parseMouse(packet).second)
    }

    @Test fun commandPacketCarriesUtf8() {
        val packet = PcPacket.command(PcCommand.CLOSE_ALL_PC)
        assertEquals(PcCommand.CLOSE_ALL_PC, PcPacket.parseCommand(packet))
    }

    @Test fun pairCodeCarriesCodeAndToken() {
        val packet = PcPacket.pairCode(123456, "00112233445566778899aabbccddeeff")
        assertEquals(22, packet.size)
        assertEquals(123456, PcPacket.parsePairCode(packet))
    }

    @Test fun pairRequestParsesTokenAndName() {
        val packet = PcPacket.pairRequestForTest("00112233445566778899aabbccddeeff", "DESKTOP-01")
        val incoming = PcPacket.parse(packet) as PcIncoming.PairRequest
        assertEquals("00112233445566778899aabbccddeeff", incoming.tokenHex)
        assertEquals("DESKTOP-01", incoming.name)
    }

    @Test fun heartbeatCarriesSensitivityBatteryAndCharging() {
        val packet = PcPacket.heartbeat(2, 64, true)
        assertEquals(2, PcPacket.parseHeartbeat(packet).sensitivity)
        assertEquals(64, PcPacket.parseHeartbeat(packet).batteryPercent)
        assertTrue(PcPacket.parseHeartbeat(packet).charging)
        assertNull(PcPacket.parseHeartbeatName(packet))
    }

    @Test fun heartbeatCarriesBleSafeWatchName() {
        val packet = PcPacket.heartbeat(1, 50, false, "Galaxy Watch 6 Classic")
        assertEquals("Galaxy Watch 6 C", PcPacket.parseHeartbeatName(packet))
        assertTrue(packet.size <= 2 + 3 + 16)

        val emoji = PcPacket.heartbeat(1, 50, false, "\uD83D\uDE80".repeat(6))
        assertEquals("\uD83D\uDE80".repeat(4), PcPacket.parseHeartbeatName(emoji))
        assertNull(PcPacket.parseHeartbeatName(byteArrayOf(1, 0x40, 1, 50, 0)))
    }

    @Test fun heartbeatAckCarriesOptionalPcName() {
        assertNull((PcPacket.parse(byteArrayOf(1, 0x41)) as PcIncoming.HeartbeatAck).pcName)
        val named = byteArrayOf(1, 0x41) + " Desk PC ".toByteArray()
        assertEquals("Desk PC", (PcPacket.parse(named) as PcIncoming.HeartbeatAck).pcName)
        assertEquals("Desk PC", PcPacket.parseHeartbeatAckName(named))
        val malformed = byteArrayOf(1, 0x41, 0xFF.toByte(), 0xFE.toByte())
        assertNull(PcPacket.parseHeartbeatAckName(malformed))
    }

    @Test fun pairRequestHandlesTruncatedUtf8NameWithoutCrashing() {
        val token = "00112233445566778899aabbccddeeff".hexToBytesOrNull()!!
        val truncated = byteArrayOf(1, PcOpcode.PAIR_REQUEST.toByte()) + token +
            "一二三四五".toByteArray(Charsets.UTF_8).copyOf(16)
        val incoming = PcPacket.parse(truncated) as PcIncoming.PairRequest
        assertEquals("00112233445566778899aabbccddeeff", incoming.tokenHex)
    }

    @Test fun rejectsShortAndWrongVersion() {
        assertNull(PcPacket.parse(byteArrayOf(1)))
        assertNull(PcPacket.parse(byteArrayOf(9, 0x10, 0, 0, 0, 0)))
    }

    @Test fun absoluteAndButtonPacketsUseBigEndianCoordinates() {
        val absolute = PcPacket.mouseAbsolute(40_000, 12_345)
        assertEquals(6, absolute.size)
        assertEquals(PcOpcode.MOUSE_ABS, absolute[1].toInt() and 0xFF)
        val buffer = java.nio.ByteBuffer.wrap(absolute).order(java.nio.ByteOrder.BIG_ENDIAN)
        assertEquals(40_000, buffer.getShort(2).toInt() and 0xFFFF)
        assertEquals(12_345, buffer.getShort(4).toInt() and 0xFFFF)

        val button = PcPacket.mouseButton(right = true, down = true)
        assertEquals(4, button.size)
        assertEquals(PcOpcode.MOUSE_BUTTON, button[1].toInt() and 0xFF)
        assertEquals(2, button[2].toInt())
        assertEquals(1, button[3].toInt())
    }

    @Test fun textChunksFrameUnicodeAndMultilineAcrossSmallMtu() {
        val sample = "Hello, नमस्ते! 123\r\nLine 2 · 🚀"
        val packets = PcPacket.textChunks(session = 7, text = sample, maxChunkBytes = 12)
        assertTrue(packets.size > 1)

        val assembled = java.io.ByteArrayOutputStream()
        packets.forEachIndexed { index, pkt ->
            assertEquals(PcOpcode.TEXT_CHUNK, pkt[1].toInt() and 0xFF)
            val buf = java.nio.ByteBuffer.wrap(pkt).order(java.nio.ByteOrder.BIG_ENDIAN)
            assertEquals(7, buf.getShort(2).toInt() and 0xFFFF)
            assertEquals(index, buf.getShort(4).toInt() and 0xFFFF)
            assertEquals(packets.size, buf.getShort(6).toInt() and 0xFFFF)
            assembled.write(pkt, 8, pkt.size - 8)
        }
        assertEquals("Hello, नमस्ते! 123\nLine 2 · 🚀", assembled.toByteArray().toString(Charsets.UTF_8))
    }

    @Test fun textChunksRejectEmptyAndOverlong() {
        assertTrue(PcPacket.textChunks(1, "").isEmpty())
        val tooLong = "अ".repeat(PcPacket.MAX_TEXT_BYTES) // 3 bytes each > MAX_TEXT_BYTES
        assertTrue(PcPacket.textChunks(1, tooLong).isEmpty())
    }

    @Test fun textStatusIsParsedFromThePc() {
        val incoming = PcPacket.parse(byteArrayOf(1, PcOpcode.TEXT_STATUS.toByte(), 3))
        assertEquals(PcIncoming.TextStatus(3), incoming)
    }

    @Test fun pcAppsChunksParseAndReassembleAcrossSessions() {
        val json = """[{"i":"a1b2c3d4","n":"Notepad"},{"i":"11223344","n":"Spotify · 🎵"}]"""
        val bytes = json.toByteArray(Charsets.UTF_8)
        val split = bytes.size / 2

        fun makeChunk(session: Int, seq: Int, total: Int, slice: ByteArray): ByteArray =
            java.nio.ByteBuffer.allocate(8 + slice.size)
                .order(java.nio.ByteOrder.BIG_ENDIAN)
                .put(1.toByte())
                .put(PcOpcode.PC_APPS_CHUNK.toByte())
                .putShort(session.toShort())
                .putShort(seq.toShort())
                .putShort(total.toShort())
                .put(slice)
                .array()

        val first = PcPacket.parse(makeChunk(5, 0, 2, bytes.copyOfRange(0, split))) as PcIncoming.PcAppsChunk
        val second = PcPacket.parse(makeChunk(5, 1, 2, bytes.copyOfRange(split, bytes.size))) as PcIncoming.PcAppsChunk

        val assembler = PcAppsAssembler()
        assertEquals(null, assembler.add(first))
        val apps = assembler.add(second)!!
        assertEquals(2, apps.size)
        assertEquals(PcApp("a1b2c3d4", "Notepad"), apps[0])
        assertEquals(PcApp("11223344", "Spotify · 🎵"), apps[1])
        assertEquals("OPEN_PC_APP:a1b2c3d4", PcCommand.openApp(apps[0].id))
    }
}

private fun PcPacket.pairRequestForTest(tokenHex: String, name: String): ByteArray {
    val token = tokenHex.hexToBytesOrNull()!!
    val nameBytes = name.toByteArray(Charsets.UTF_8).let { if (it.size > 16) it.copyOf(16) else it }
    return byteArrayOf(1, PcOpcode.PAIR_REQUEST.toByte()) + token + nameBytes
}
