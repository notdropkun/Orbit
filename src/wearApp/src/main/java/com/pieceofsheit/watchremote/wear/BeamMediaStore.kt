package com.pieceofsheit.watchremote.wear

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.pieceofsheit.watchremote.shared.BeamRules
import com.pieceofsheit.watchremote.shared.BeamStorageRules
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Publishes watch-received audio to shared MediaStore (Music/Orbit) on API 29+.
 * The app owns only the rows it inserts; no storage permission is requested.
 * Any failure returns null so the caller keeps the app-private file.
 */
object BeamMediaStore {
    fun isAvailable(context: Context): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    fun publishAudio(context: Context, item: StoredBeam, sourceFile: File): String? {
        if (!isAvailable(context)) return null
        val app = context.applicationContext
        val resolver = app.contentResolver
        val displayName = displayNameFor(item)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, item.mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, BeamStorageRules.MEDIA_RELATIVE_DIR)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = runCatching { resolver.insert(collection, values) }.getOrNull() ?: return null
        return try {
            val output = resolver.openOutputStream(uri, "w") ?: throw IOException("No output stream")
            output.use { out -> sourceFile.inputStream().use { input -> input.copyTo(out) } }
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            uri.toString()
        } catch (_: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    fun deleteAudio(context: Context, uriString: String): Boolean {
        if (!BeamStorageRules.isSafeMediaUri(uriString)) return false
        return runCatching {
            context.applicationContext.contentResolver.delete(Uri.parse(uriString), null, null) > 0
        }.getOrDefault(false)
    }

    fun canRead(context: Context, uriString: String): Boolean {
        if (!BeamStorageRules.isSafeMediaUri(uriString)) return false
        return runCatching {
            context.applicationContext.contentResolver
                .openFileDescriptor(Uri.parse(uriString), "r")
                ?.use { true } ?: false
        }.getOrDefault(false)
    }

    fun openInput(context: Context, uriString: String): InputStream? {
        if (!BeamStorageRules.isSafeMediaUri(uriString)) return null
        return runCatching {
            context.applicationContext.contentResolver.openInputStream(Uri.parse(uriString))
        }.getOrNull()
    }

    private fun displayNameFor(item: StoredBeam): String {
        val clean = BeamRules.sanitizeName(item.name, BeamRules.extensionFor(item.mime))
        if (clean.contains('.')) return clean
        val ext = BeamRules.extensionFor(item.mime).ifBlank { "mp3" }
        return "$clean.$ext"
    }
}
