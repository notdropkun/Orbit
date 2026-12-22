package com.pieceofsheit.watchremote.shared

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvProtocolTest {
    @Test fun lanSecurityAcceptsPrivateIpsAndRejectsPublicIps() {
        assertTrue(LanSecurity.isPrivateLanAddress(InetAddress.getByName("192.168.1.101")))
        assertTrue(LanSecurity.isPrivateLanAddress(InetAddress.getByName("10.0.0.15")))
        assertTrue(LanSecurity.isPrivateLanAddress(InetAddress.getByName("172.16.25.8")))
        assertTrue(LanSecurity.isPrivateLanAddress(InetAddress.getByName("127.0.0.1")))
        assertFalse(LanSecurity.isPrivateLanAddress(InetAddress.getByName("8.8.8.8")))
        assertFalse(LanSecurity.isPrivateLanAddress(InetAddress.getByName("1.1.1.1")))
        assertFalse(LanSecurity.isPrivateLanAddress(InetAddress.getByName("172.32.0.1")))
    }

    @Test fun ecdhAgreementAndSasCodeMatchOnBothSides() {
        val watchKp = TvCrypto.generateEcdhKeyPair()
        val tvKp = TvCrypto.generateEcdhKeyPair()
        val watchSecret = TvCrypto.deriveSharedKey(watchKp.private, tvKp.public.encoded)
        val tvSecret = TvCrypto.deriveSharedKey(tvKp.private, watchKp.public.encoded)
        assertTrue(watchSecret.contentEquals(tvSecret))

        val codeWatch = TvCrypto.sasCode(watchSecret, watchKp.public.encoded, tvKp.public.encoded)
        val codeTv = TvCrypto.sasCode(tvSecret, tvKp.public.encoded, watchKp.public.encoded)
        assertEquals(6, codeWatch.length)
        assertEquals(codeWatch, codeTv)
    }

    @Test fun udpMotionAndScrollAuthenticateAndRejectTampering() {
        val key = TvCrypto.randomNonce(32)
        val move = TvProtocol.encodeUdpMotion(TvOpcode.MOUSE_REL, sequence = 42, dx = -12, dy = 9, hmacKey = key)
        val scroll = TvProtocol.encodeUdpMotion(TvOpcode.SCROLL, sequence = 43, dx = 0, dy = 160, hmacKey = key)

        val decodedMove = TvProtocol.decodeUdpMotion(move, move.size, key)
        assertNotNull(decodedMove)
        assertEquals(TvOpcode.MOUSE_REL, decodedMove!!.opcode)
        assertEquals(42, decodedMove.sequence)
        assertEquals(-12, decodedMove.dx)
        assertEquals(9, decodedMove.dy)

        val decodedScroll = TvProtocol.decodeUdpMotion(scroll, scroll.size, key)
        assertNotNull(decodedScroll)
        assertEquals(TvOpcode.SCROLL, decodedScroll!!.opcode)
        assertEquals(160, decodedScroll.dy)

        // Flip a coordinate byte -> HMAC must reject.
        move[6] = (move[6].toInt() xor 0x01).toByte()
        assertNull(TvProtocol.decodeUdpMotion(move, move.size, key))
    }

    @Test fun udpAbsoluteRoundTripsUnsignedCoordinatesAndRejectsTampering() {
        val key = TvCrypto.randomNonce(32)
        val packet = TvProtocol.encodeUdpAbsolute(sequence = 77, u = 65535, v = 40000, hmacKey = key)
        assertEquals(17, packet.size)
        val decoded = TvProtocol.decodeUdpMotion(packet, packet.size, key)
        assertNotNull(decoded)
        assertEquals(TvOpcode.MOUSE_ABS, decoded!!.opcode)
        assertEquals(77, decoded.sequence)
        assertEquals(65535, decoded.u)
        assertEquals(40000, decoded.v)

        val zero = TvProtocol.encodeUdpAbsolute(sequence = 78, u = 0, v = 32768, hmacKey = key)
        val decodedZero = TvProtocol.decodeUdpMotion(zero, zero.size, key)!!
        assertEquals(0, decodedZero.u)
        assertEquals(32768, decodedZero.v)

        val clamped = TvProtocol.encodeUdpAbsolute(sequence = 79, u = 70000, v = -5, hmacKey = key)
        val decodedClamped = TvProtocol.decodeUdpMotion(clamped, clamped.size, key)!!
        assertEquals(65535, decodedClamped.u)
        assertEquals(0, decodedClamped.v)

        // Flip a coordinate byte inside the unsigned high range -> HMAC must reject.
        zero[5] = (zero[5].toInt() xor 0x40).toByte()
        assertNull(TvProtocol.decodeUdpMotion(zero, zero.size, key))
    }

    @Test fun pairingBeaconAndUnicodeTextChunksRoundTrip() {
        val beacon = TvProtocol.encodePairingBeacon("ab12cd34", "Living Room TV", 41738, 41739, pairingActive = true)
        val parsed = TvProtocol.parsePairingBeacon(beacon, beacon.size, "192.168.1.90")
        assertNotNull(parsed)
        assertEquals("ab12cd34", parsed!!.id)
        assertEquals("Living Room TV", parsed.name)
        assertEquals(41738, parsed.tcpPort)
        assertEquals(41739, parsed.udpPort)
        assertTrue(parsed.pairingActive)

        val sample = "नमस्ते TV · Hello\nLine 2!"
        val chunks = TvProtocol.buildTextChunks(session = 3, text = sample, chunkSize = 12)
        assertTrue(chunks.size > 1)
        val assembler = TvTextAssembler()
        var out: String? = null
        chunks.forEach { out = assembler.add(it) }
        assertEquals(sample, out)
    }

    @Test fun soundEngineSynthesizesValidWavHeadersAndAudio() {
        for (cue in OrbitCue.entries) {
            val pcm = OrbitSoundEngine.synthesizeCuePcm(cue)
            assertTrue(pcm.isNotEmpty())
            assertTrue(pcm.any { it.toInt() != 0 })
            val wav = OrbitSoundEngine.wrapWav(pcm, OrbitSoundEngine.SAMPLE_RATE)
            assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
            assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
            assertEquals(44 + pcm.size * 2, wav.size)
        }
    }

    @Test fun tvAppsJsonAndAssemblerRoundTripWithEscapes() {
        val sampleApps = listOf(
            TvAppInfo("com.google.android.youtube.tv", "YouTube TV"),
            TvAppInfo("org.videolan.vlc", "VLC \"HD\" Player"),
            TvAppInfo("com.netflix.ninja", "Netflix"),
        )
        val json = TvAppInfo.listToJson(sampleApps)
        val decoded = TvAppInfo.listFromJson(json)
        assertEquals(sampleApps, decoded)

        val chunks = TvAppsAssembler.encodeChunks(session = 7, apps = sampleApps)
        assertTrue(chunks.isNotEmpty())
        val assembler = TvAppsAssembler()
        var reassembled: List<TvAppInfo>? = null
        chunks.forEach { reassembled = assembler.add(it) }
        assertEquals(sampleApps, reassembled)
    }

    @Test fun themeAccentsCycleAndNavKeysIncludeMuteAndPlayPause() {
        assertEquals(OrbitAccent.PINK, OrbitAccent.BLUE.next())
        assertEquals(OrbitAccent.PURPLE, OrbitAccent.PINK.next())
        assertEquals(OrbitAccent.TEAL, OrbitAccent.PURPLE.next())
        assertEquals(OrbitAccent.BLUE, OrbitAccent.TEAL.next())
        assertTrue(TvNavKey.MUTE in TvNavKey.ALL)
        assertTrue(TvNavKey.PLAY_PAUSE in TvNavKey.ALL)
    }

    @Test fun tvHeartbeatNamesRoundTripAndLegacyPayloadStaysEmpty() {
        assertTrue(TvNames.encodeHeartbeat(null).isEmpty())
        assertTrue(TvNames.encodeHeartbeat("   ").isEmpty())
        assertNull(TvNames.decodeHeartbeat(ByteArray(0)))
        assertEquals("Living Room TV", TvNames.decodeHeartbeat(TvNames.encodeHeartbeat(" Living   Room TV ")))
        val long = TvNames.decodeHeartbeat(TvNames.encodeHeartbeat("a".repeat(40)))!!
        assertEquals(24, long.codePointCount(0, long.length))
        assertNull(TvNames.decodeHeartbeat(byteArrayOf(0xFF.toByte(), 0xFE.toByte())))
    }
}
