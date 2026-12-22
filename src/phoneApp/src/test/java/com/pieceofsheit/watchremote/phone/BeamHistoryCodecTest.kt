package com.pieceofsheit.watchremote.phone

import com.pieceofsheit.watchremote.shared.BeamKind
import com.pieceofsheit.watchremote.shared.BeamPaths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BeamHistoryCodecTest {
    private fun transfer(
        id: String = BeamPaths.newId(),
        status: BeamStatus = BeamStatus.SAVED,
        size: Long = 2_048L,
        bytes: Long = size,
        error: String? = null,
    ) = BeamTransfer(
        id = id,
        name = "holiday.jpg",
        mime = "image/jpeg",
        kind = BeamKind.IMAGE,
        sizeBytes = size,
        status = status,
        bytesSent = bytes,
        error = error,
        createdAt = 1_700_000_000_000L,
    )

    @Test fun roundTripsSavedAndFailedTransfers() {
        val saved = transfer()
        val failed = transfer(
            status = BeamStatus.FAILED,
            size = 10L,
            bytes = 4L,
            error = "Watch could not save the file",
        ).copy(name = "track.mp3", mime = "audio/mpeg", kind = BeamKind.AUDIO)
        val decoded = BeamHistoryCodec.decode(BeamHistoryCodec.encode(listOf(saved, failed)))
        assertEquals(listOf(saved, failed), decoded)
    }

    @Test fun restoreMarksInFlightTransfersInterrupted() {
        val queued = transfer(status = BeamStatus.QUEUED, size = 20L, bytes = 0L)
        val sending = transfer(status = BeamStatus.SENDING, size = 20L, bytes = 10L)
        val sent = transfer(status = BeamStatus.SENT, size = 20L, bytes = 20L)
        val decoded = BeamHistoryCodec.decode(BeamHistoryCodec.encode(listOf(queued, sending, sent)))
        assertEquals(BeamStatus.FAILED, decoded[0].status)
        assertEquals("Interrupted", decoded[0].error)
        assertEquals(BeamStatus.FAILED, decoded[1].status)
        assertEquals(BeamStatus.SENT, decoded[2].status)
    }

    @Test fun rejectsUnsafeIdsAndDropsUnparseableRows() {
        val good = transfer()
        val dirty = "[{\"id\":\"../bad\",\"name\":\"x\",\"size\":5}," +
            "{\"id\":\"${good.id}\",\"name\":\"\",\"size\":5}," +
            "null," +
            "{\"id\":\"${good.id}\",\"name\":\"holiday.jpg\",\"kind\":\"image\"," +
            "\"mime\":\"IMAGE/JPEG\",\"size\":999999999999,\"status\":\"SAVED\",\"bytes\":999999999999}]"
        val decoded = BeamHistoryCodec.decode(dirty)
        assertEquals(1, decoded.size)
        assertEquals(good.id, decoded[0].id)
        assertEquals(100L * 1024 * 1024, decoded[0].sizeBytes)
        assertEquals(decoded[0].sizeBytes, decoded[0].bytesSent)
        assertEquals("image/jpeg", decoded[0].mime)
        assertEquals("image", decoded[0].kind.id)
    }

    @Test fun malformedOrBlankHistoryDecodesToEmpty() {
        assertTrue(BeamHistoryCodec.decode(null).isEmpty())
        assertTrue(BeamHistoryCodec.decode("").isEmpty())
        assertTrue(BeamHistoryCodec.decode("{not json").isEmpty())
        assertTrue(BeamHistoryCodec.decode("{}").isEmpty())
    }

    @Test fun labelsAndProgressDescribeStatePlainly() {
        assertEquals("Queued", transfer(status = BeamStatus.QUEUED).pillLabel())
        val sending = transfer(status = BeamStatus.SENDING, size = 1_000L, bytes = 420L)
        assertEquals("Sending 42%", sending.pillLabel())
        assertEquals(420, sending.progressPermille())
        assertEquals("42% of 1000 B", sending.detailLabel())
        assertEquals("Sent", transfer(status = BeamStatus.SENT).pillLabel())
        assertEquals("Sent — waiting for watch to save", transfer(status = BeamStatus.SENT).detailLabel())
        assertEquals("Saved", transfer().pillLabel())
        assertTrue(transfer().detailLabel().startsWith("Saved on watch"))
        val failed = transfer(status = BeamStatus.FAILED, error = "File is empty")
        assertEquals("Failed", failed.pillLabel())
        assertEquals("File is empty", failed.detailLabel())
        assertEquals("2.0 KB", formatBytes(2_048L))
        assertEquals("1.0 MB", formatBytes(1_048_576L))
        assertFalse(formatBytes(-1L).contains("KB"))
    }
}
