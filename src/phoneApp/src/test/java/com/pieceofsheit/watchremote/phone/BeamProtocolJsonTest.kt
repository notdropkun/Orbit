package com.pieceofsheit.watchremote.phone

import com.pieceofsheit.watchremote.shared.BeamAck
import com.pieceofsheit.watchremote.shared.BeamKind
import com.pieceofsheit.watchremote.shared.BeamMeta
import com.pieceofsheit.watchremote.shared.BeamPaths
import com.pieceofsheit.watchremote.shared.BeamPendingCodec
import com.pieceofsheit.watchremote.shared.BeamRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JSON codecs in shared run here because the phone unit tests ship a real org.json. */
class BeamProtocolJsonTest {
    @Test fun metaCreateRoundTripsThroughJson() {
        val id = BeamPaths.newId()
        val created = BeamMeta.create(id, "Beach Day.JPG", "image/jpeg", 4_200_000L)
        assertNotNull(created)
        val meta = created!!
        val parsed = BeamMeta.fromJson(meta.toJson())
        assertEquals(meta, parsed)
        assertEquals(BeamKind.IMAGE, parsed!!.kind)
        assertEquals("Beach Day.JPG", parsed.name)
    }

    @Test fun metaRejectsInvalidInputAndSanitizesUntrustedJson() {
        assertNull(BeamMeta.create("../bad", "a.jpg", "image/jpeg", 10L))
        assertNull(BeamMeta.create(BeamPaths.newId(), "a.jpg", "image/jpeg", 0L))
        assertNull(BeamMeta.create(BeamPaths.newId(), "a.apk", "application/octet-stream", BeamRules.MAX_BYTES + 1))
        assertNull(BeamMeta.fromJson(null))
        assertNull(BeamMeta.fromJson("{"))
        assertNull(BeamMeta.fromJson("""{"id":"bad","size":10}"""))
        assertNull(BeamMeta.fromJson("""{"id":"${BeamPaths.newId()}","name":"a","size":-2}"""))
        assertNull(BeamMeta.fromJson("""{"id":"${BeamPaths.newId()}","name":"a","size":0}"""))

        val id = BeamPaths.newId()
        val parsed = BeamMeta.fromJson(
            """{"id":"$id","name":"../../x/evil.apk","mime":"text/html","kind":"image","size":123}""",
        )
        assertNotNull(parsed)
        assertEquals("evil.apk", parsed!!.name)
        assertEquals(BeamKind.APK, parsed.kind)
        assertEquals("text/html", parsed.mime)
    }

    @Test fun ackRoundTripsAndRejectsUnknownIds() {
        val id = BeamPaths.newId()
        val ack = BeamAck(id, ok = false, bytes = 0L, message = "No space on watch")
        val parsed = BeamAck.fromJson(ack.toJson())
        assertEquals(ack, parsed)
        assertTrue(BeamAck.fromJson(BeamAck(id, ok = true, bytes = 42L).toJson())!!.ok)
        assertNull(BeamAck.fromJson("""{"id":"../../x","ok":true}"""))
        assertNull(BeamAck.fromJson("nope"))
        assertEquals(200, BeamAck.fromJson(BeamAck(id, false, message = "x".repeat(400)).toJson())!!.message!!.length)
    }

    @Test fun pendingCodecKeepsValidEntriesOnly() {
        val metas = listOf(
            BeamMeta.create(BeamPaths.newId(), "one.jpg", "image/jpeg", 10L)!!,
            BeamMeta.create(BeamPaths.newId(), "two.mp3", "audio/mpeg", 20L)!!,
        )
        val decoded = BeamPendingCodec.decode(BeamPendingCodec.encode(metas))
        assertEquals(metas, decoded)
        assertTrue(BeamPendingCodec.decode(null).isEmpty())
        assertTrue(BeamPendingCodec.decode("not json").isEmpty())
        val dirty = """[{"id":"bad","name":"x","size":5},${metas[0].toJson()}]"""
        assertEquals(listOf(metas[0]), BeamPendingCodec.decode(dirty))
    }
}
