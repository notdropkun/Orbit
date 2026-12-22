package com.pieceofsheit.watchremote.wear

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Image helpers for the watch Files viewer. */
object BeamMedia {
    /**
     * Power-of-two downscale so a phone photo never allocates a full-size
     * bitmap on the watch. Pure so it is unit-testable.
     */
    fun sampleSize(width: Int, height: Int, maxDimension: Int = 320): Int {
        if (width <= 0 || height <= 0 || maxDimension <= 0) return 1
        var sample = 1
        while (maxOf(width, height) / (sample * 2) >= maxDimension) {
            sample *= 2
        }
        return sample
    }

    suspend fun loadSampled(file: File, maxDimension: Int = 320): Bitmap? =
        withContext(Dispatchers.IO) {
            if (!file.isFile) return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val sample = sampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            runCatching { BitmapFactory.decodeFile(file.absolutePath, options) }.getOrNull()
        }
}
