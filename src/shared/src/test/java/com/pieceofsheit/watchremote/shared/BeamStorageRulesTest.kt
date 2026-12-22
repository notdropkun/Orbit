package com.pieceofsheit.watchremote.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BeamStorageRulesTest {
    @Test
    fun onlyAudioPublishesToMediaStore() {
        assertTrue(BeamStorageRules.shouldPublishToMediaStore(BeamKind.AUDIO, true))
        assertFalse(BeamStorageRules.shouldPublishToMediaStore(BeamKind.AUDIO, false))
        assertFalse(BeamStorageRules.shouldPublishToMediaStore(BeamKind.APK, true))
        assertFalse(BeamStorageRules.shouldPublishToMediaStore(BeamKind.IMAGE, true))
        assertFalse(BeamStorageRules.shouldPublishToMediaStore(BeamKind.FILE, true))
    }

    @Test
    fun locationAndResolutionPreferReadableMediaStoreThenPrivate() {
        val uri = "content://media/external/audio/media/42"
        assertEquals(BeamStorageRules.LOCATION_MEDIASTORE, BeamStorageRules.locationFor(uri))
        assertEquals(BeamStorageRules.LOCATION_PRIVATE, BeamStorageRules.locationFor(null))
        assertEquals(BeamSourceChoice.MEDIASTORE, BeamStorageRules.resolveSource(uri, true, true))
        assertEquals(BeamSourceChoice.PRIVATE, BeamStorageRules.resolveSource(uri, false, true))
        assertEquals(BeamSourceChoice.MISSING, BeamStorageRules.resolveSource(uri, false, false))
        assertEquals(BeamSourceChoice.PRIVATE, BeamStorageRules.resolveSource(null, true, true))
        assertEquals(BeamSourceChoice.MISSING, BeamStorageRules.resolveSource(null, false, false))
    }

    @Test
    fun safeMediaUriRejectsNonContentAndMalformedValues() {
        assertTrue(BeamStorageRules.isSafeMediaUri("content://media/external/audio/media/1"))
        assertFalse(BeamStorageRules.isSafeMediaUri(null))
        assertFalse(BeamStorageRules.isSafeMediaUri(""))
        assertFalse(BeamStorageRules.isSafeMediaUri("file:///data/file.mp3"))
        assertFalse(BeamStorageRules.isSafeMediaUri("content://media/a b"))
        assertFalse(BeamStorageRules.isSafeMediaUri("content://" + "a".repeat(600)))
    }
}
