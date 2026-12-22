package com.pieceofsheit.watchremote.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BeamProtocolTest {
    @Test fun channelPathRoundTripsAndRejectsUnsafePaths() {
        val id = BeamPaths.newId()
        assertTrue(BeamPaths.isSafeId(id))
        assertEquals(id, BeamPaths.idFromChannelPath(BeamPaths.channelPath(id)))

        assertNull(BeamPaths.idFromChannelPath(null))
        assertNull(BeamPaths.idFromChannelPath(""))
        assertNull(BeamPaths.idFromChannelPath("/remote/beam/"))
        assertNull(BeamPaths.idFromChannelPath("/remote/beam/../secret"))
        assertNull(BeamPaths.idFromChannelPath("/remote/beam/short"))
        assertNull(BeamPaths.idFromChannelPath("/remote/other/${BeamPaths.newId()}"))
        assertNull(BeamPaths.idFromChannelPath("${BeamPaths.PREFIX}/${BeamPaths.newId()}/extra"))
    }

    @Test fun newIdsAreSafeAndDistinct() {
        val ids = List(20) { BeamPaths.newId() }
        assertEquals(20, ids.toSet().size)
        assertTrue(ids.all { BeamPaths.isSafeId(it) })
        assertFalse(BeamPaths.isSafeId("bad/id1234"))
        assertFalse(BeamPaths.isSafeId("has space"))
    }

    @Test fun kindDetectionPrefersApkThenMimeThenExtension() {
        assertEquals(BeamKind.APK, BeamRules.kindFor("application/octet-stream", "Orbit.apk"))
        assertEquals(BeamKind.APK, BeamRules.kindFor("application/vnd.android.package-archive", "download"))
        assertEquals(BeamKind.IMAGE, BeamRules.kindFor("image/jpeg", "IMG_0001"))
        assertEquals(BeamKind.IMAGE, BeamRules.kindFor(null, "holiday.PNG"))
        assertEquals(BeamKind.AUDIO, BeamRules.kindFor("audio/mpeg", "track"))
        assertEquals(BeamKind.AUDIO, BeamRules.kindFor("application/octet-stream", "song.flac"))
        assertEquals(BeamKind.FILE, BeamRules.kindFor("application/pdf", "manual.pdf"))
        assertEquals(BeamKind.FILE, BeamRules.kindFor("text/plain", "notes.txt"))
    }

    @Test fun sanitizeNameStripsDirectoriesAndUnsafeCharacters() {
        assertEquals("passwd", BeamRules.sanitizeName("../../etc/passwd"))
        assertEquals("photo_1.jpg", BeamRules.sanitizeName("C:\\Users\\me\\photo?1.jpg"))
        assertEquals("evil_rm -rf.sh", BeamRules.sanitizeName("evil;rm -rf.sh"))
        assertEquals("file", BeamRules.sanitizeName(".."))
        assertEquals("file", BeamRules.sanitizeName("   "))
        assertEquals("file.mp3", BeamRules.sanitizeName("", ".mp3"))
        assertEquals("my_song.mp3", BeamRules.sanitizeName("my\tsong.mp3"))
        assertFalse(BeamRules.sanitizeName("a/b").contains('/'))
        assertFalse(BeamRules.sanitizeName("a\\b").contains('\\'))
    }

    @Test fun sanitizeNameBoundsLengthAndKeepsExtension() {
        val long = "a".repeat(200) + ".jpeg"
        val cleaned = BeamRules.sanitizeName(long)
        assertTrue(cleaned.length <= BeamRules.MAX_NAME_CHARS)
        assertTrue(cleaned.endsWith(".jpeg"))

        val noExt = "b".repeat(200)
        assertTrue(BeamRules.sanitizeName(noExt).length <= BeamRules.MAX_NAME_CHARS)

        val manyUnderscores = BeamRules.sanitizeName("a" + "?".repeat(50) + "b.jpg")
        assertFalse(manyUnderscores.contains("__"))
        assertEquals("file.jpeg", BeamRules.sanitizeName("..", ".jpeg"))
        assertEquals("file", BeamRules.sanitizeName("..", "bad/ext"))
    }

    @Test fun mimeCleaningFallsBackSafely() {
        assertEquals("image/jpeg", BeamRules.cleanMime(" Image/JPEG "))
        assertEquals(BeamRules.DEFAULT_MIME, BeamRules.cleanMime(null))
        assertEquals(BeamRules.DEFAULT_MIME, BeamRules.cleanMime("text/html; charset=utf-8"))
        assertEquals(BeamRules.DEFAULT_MIME, BeamRules.cleanMime("text/html\r\n<script>"))
        assertEquals(".jpg", BeamRules.extensionFor("image/jpeg"))
        assertEquals(".txt", BeamRules.extensionFor("text/plain"))
        assertEquals("", BeamRules.extensionFor("application/octet-stream"))
    }

    @Test fun readableTextAndExternalPathGuardRulesWork() {
        assertTrue(BeamRules.isReadableText("text/plain", "note"))
        assertTrue(BeamRules.isReadableText("application/octet-stream", "notes.md"))
        assertTrue(BeamRules.isReadableText("application/json", "config"))
        assertFalse(BeamRules.isReadableText("image/png", "note.txt"))
        assertFalse(BeamRules.isReadableText("application/vnd.android.package-archive", "app.apk"))
        assertFalse(BeamRules.isReadableText("application/pdf", "manual.pdf"))

        val restricted = listOf("/data/user/0/com.pieceofsheit.watchremote", "/data/data/com.pieceofsheit.watchremote")
        assertFalse(BeamRules.isSafeExternalPath("/data/user/0/com.pieceofsheit.watchremote/shared_prefs/a.xml", restricted))
        assertFalse(BeamRules.isSafeExternalPath("/data/data/com.pieceofsheit.watchremote", restricted))
        assertFalse(BeamRules.isSafeExternalPath("", restricted))
        assertTrue(BeamRules.isSafeExternalPath("/storage/emulated/0/Download/song.mp3", restricted))
        assertTrue(BeamRules.isSafeExternalPath("/data/user/0/com.pieceofsheit.watchremote.other/file.apk", restricted))
    }

    @Test fun uniqueFileNameAvoidsCollisionsAndKeepsExtension() {
        assertEquals("cat.jpg", BeamRules.uniqueFileName("cat.jpg", emptySet()))
        assertEquals("cat (2).jpg", BeamRules.uniqueFileName("cat.jpg", setOf("CAT.JPG")))
        assertEquals(
            "cat (3).jpg",
            BeamRules.uniqueFileName("cat.jpg", setOf("cat.jpg", "cat (2).jpg")),
        )
        assertEquals("notes (2)", BeamRules.uniqueFileName("notes", setOf("notes")))
        assertEquals("evil_rm.sh", BeamRules.uniqueFileName("../evil;rm.sh", emptySet()))

        val long = "a".repeat(90) + ".jpeg"
        val next = BeamRules.uniqueFileName(long, setOf(BeamRules.sanitizeName(long)))
        assertTrue(next.length <= BeamRules.MAX_NAME_CHARS)
        assertTrue(next.endsWith(" (2).jpeg"))
    }
}
