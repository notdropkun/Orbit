package com.pieceofsheit.watchremote.wear

import com.pieceofsheit.watchremote.shared.BeamKind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BeamFormatTest {
    @Test fun sizeLabelsUseBytesKilobytesAndMegabytes() {
        assertEquals("0 B", BeamText.sizeLabel(0L))
        assertEquals("512 B", BeamText.sizeLabel(512L))
        assertEquals("1.5 KB", BeamText.sizeLabel(1_536L))
        assertEquals("2.0 MB", BeamText.sizeLabel(2L * 1024L * 1024L))
        assertEquals("—", BeamText.sizeLabel(-4L))
    }

    @Test fun durationLabelsAreMinutesAndSeconds() {
        assertEquals("0:00", BeamText.durationLabel(0L))
        assertEquals("0:09", BeamText.durationLabel(9_999L))
        assertEquals("1:05", BeamText.durationLabel(65_000L))
        assertEquals("12:34", BeamText.durationLabel(754_000L))
        assertEquals("0:00", BeamText.durationLabel(-1_000L))
    }

    @Test fun metaAndGroupLabelsMatchFileKinds() {
        assertEquals("Photo · 2.0 MB", BeamText.metaLine(BeamKind.IMAGE, 2L * 1024L * 1024L))
        assertEquals("Audio · 1.5 KB", BeamText.metaLine(BeamKind.AUDIO, 1_536L))
        assertEquals("APKs", BeamText.groupLabel(BeamKind.APK))
        assertEquals("Photos", BeamText.groupLabel(BeamKind.IMAGE))
        assertEquals("Audio", BeamText.groupLabel(BeamKind.AUDIO))
        assertEquals("Files", BeamText.groupLabel(BeamKind.FILE))
    }

    @Test fun imageSamplingDownscalesLargePhotosOnly() {
        assertEquals(1, BeamMedia.sampleSize(320, 320))
        assertEquals(1, BeamMedia.sampleSize(200, 100))
        assertEquals(2, BeamMedia.sampleSize(640, 480))
        assertEquals(4, BeamMedia.sampleSize(1280, 960))
        assertEquals(8, BeamMedia.sampleSize(4000, 3000))
        assertEquals(16, BeamMedia.sampleSize(8000, 6000))
        assertEquals(1, BeamMedia.sampleSize(0, 0))
        assertEquals(1, BeamMedia.sampleSize(-5, 100))
        assertEquals(1, BeamMedia.sampleSize(1000, 1000, 0))
    }

    @Test fun totalSummaryAndTextPreviewHandleShortAndLargeFiles() {
        assertEquals("1 file · 500 B", BeamText.totalSummary(1, 500L))
        assertEquals("3 files · 2.0 KB", BeamText.totalSummary(3, 2_048L))
        assertTrue(BeamText.isTextPreviewable("text/plain", "note.txt"))
        assertFalse(BeamText.isTextPreviewable("image/png", "photo.png"))

        val missing = File("does-not-exist-${System.nanoTime()}.txt")
        assertNull(BeamText.readTextPreview(missing))

        val tmp = kotlin.io.path.createTempFile("beam-note-", ".txt").toFile()
        try {
            tmp.writeText("Hello watch!", Charsets.UTF_8)
            val full = BeamText.readTextPreview(tmp, maxBytes = 512)
            assertNotNull(full)
            assertEquals("Hello watch!", full!!.text)
            assertFalse(full.truncated)

            tmp.writeText("A".repeat(600), Charsets.UTF_8)
            val capped = BeamText.readTextPreview(tmp, maxBytes = 300)
            assertNotNull(capped)
            assertEquals(300, capped!!.text.length)
            assertTrue(capped.truncated)
        } finally {
            tmp.delete()
        }
    }
}
