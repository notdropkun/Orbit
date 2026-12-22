package com.pieceofsheit.watchremote.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceNamesTest {
    @Test
    fun normalizesWhitespaceAndControlChars() {
        assertEquals("Desk PC", DeviceNames.normalize("  Desk\t\n  PC  "))
        assertEquals("Orbit Watch", DeviceNames.normalize("Orbit\u0000 Watch"))
        assertNull(DeviceNames.normalize("   \t\n "))
        assertNull(DeviceNames.normalize(null))
    }

    @Test
    fun capsAt24CodePointsWithoutSplittingEmoji() {
        val emoji = "\uD83D\uDE80"
        val raw = "a".repeat(23) + emoji + "tail"
        val normalized = DeviceNames.normalize(raw)!!
        assertEquals(24, normalized.codePointCount(0, normalized.length))
        assertTrue(normalized.endsWith(emoji))
    }

    @Test
    fun displayUsesFallbackWhenBlank() {
        assertEquals("Wear OS", DeviceNames.display("  ", "Wear OS"))
        assertEquals("Pixel 9", DeviceNames.display(" Pixel   9 ", "Wear OS"))
    }

    @Test
    fun bleSafeStaysWithin16BytesAndNeverSplitsCodePoint() {
        val cjk = DeviceNames.bleSafe("一二三四五六七八九十", "Watch")
        assertTrue(cjk.toByteArray(Charsets.UTF_8).size <= 16)
        assertEquals("一二三四五", cjk)

        val emoji = "\uD83D\uDE80".repeat(6)
        val safe = DeviceNames.bleSafe(emoji, "Watch")
        assertTrue(safe.toByteArray(Charsets.UTF_8).size <= 16)
        assertEquals("\uD83D\uDE80".repeat(4), safe)

        val longAscii = DeviceNames.bleSafe("Galaxy Watch 6 Classic", "Watch")
        assertTrue(longAscii.toByteArray(Charsets.UTF_8).size <= 16)
        assertEquals("Galaxy Watch 6 C", longAscii)
    }

    @Test
    fun parsesOptionalTrailingNamesAndRejectsMalformedBytes() {
        assertNull(DeviceNames.parseOptionalUtf8(ByteArray(0)))
        assertNull(DeviceNames.parseOptionalUtf8("   ".toByteArray(Charsets.UTF_8)))
        assertNull(DeviceNames.parseOptionalUtf8(byteArrayOf(0xFF.toByte(), 0xFE.toByte())))
        val packet = byteArrayOf(1, 0x40, 80, 90, 1) + " Desk PC ".toByteArray(Charsets.UTF_8)
        assertEquals("Desk PC", DeviceNames.parseOptionalUtf8(packet, 5, 16))
    }
}
