package com.pieceofsheit.watchremote.shared

enum class BeamSourceChoice { MEDIASTORE, PRIVATE, MISSING }

/** Pure storage decisions for watch audio in shared MediaStore vs app-private files. */
object BeamStorageRules {
    const val MEDIA_RELATIVE_DIR = "Music/Orbit"
    const val LOCATION_PRIVATE = "private"
    const val LOCATION_MEDIASTORE = "mediastore"
    private const val MAX_URI_CHARS = 512

    fun shouldPublishToMediaStore(kind: BeamKind, mediaStoreAvailable: Boolean): Boolean =
        kind == BeamKind.AUDIO && mediaStoreAvailable

    fun locationFor(mediaUri: String?): String =
        if (isSafeMediaUri(mediaUri)) LOCATION_MEDIASTORE else LOCATION_PRIVATE

    fun resolveSource(mediaUri: String?, mediaReadable: Boolean, privateFileExists: Boolean): BeamSourceChoice =
        when {
            isSafeMediaUri(mediaUri) && mediaReadable -> BeamSourceChoice.MEDIASTORE
            privateFileExists -> BeamSourceChoice.PRIVATE
            else -> BeamSourceChoice.MISSING
        }

    fun isSafeMediaUri(raw: String?): Boolean {
        val value = raw?.trim() ?: return false
        if (value.isEmpty() || value.length > MAX_URI_CHARS) return false
        if (!value.startsWith("content://")) return false
        return value.none { it.isWhitespace() || Character.isISOControl(it) }
    }
}
