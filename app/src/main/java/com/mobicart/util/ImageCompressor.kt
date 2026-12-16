package com.mobicart.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Native Android on-device Bitmap image compressor targeting ~150-200 KB JPEG output
 * without any third-party compression SDKs.
 */
object ImageCompressor {
    const val TARGET_MAX_BYTES = 195 * 1024 // ~195 KB (within 150-200 KB target)
    const val TARGET_MIN_BYTES = 140 * 1024
    const val MAX_DIMENSION_PX = 1280

    fun computeTargetDimensions(width: Int, height: Int, maxDimension: Int = MAX_DIMENSION_PX): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return maxDimension to maxDimension
        val largest = max(width, height)
        if (largest <= maxDimension) return width to height
        val scale = maxDimension.toFloat() / largest.toFloat()
        return (width * scale).roundToInt().coerceAtLeast(1) to
            (height * scale).roundToInt().coerceAtLeast(1)
    }

    suspend fun compressUriToJpegBytes(
        context: Context,
        uri: Uri,
        maxBytes: Int = TARGET_MAX_BYTES
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            } ?: return@withContext Result.failure(IllegalStateException("Unable to read image URI"))

            val largest = max(boundsOpts.outWidth, boundsOpts.outHeight)
            var sampleSize = 1
            while (largest / sampleSize > MAX_DIMENSION_PX * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@withContext Result.failure(IllegalStateException("Failed to decode image"))

            val (tw, th) = computeTargetDimensions(decoded.width, decoded.height)
            val scaled = if (decoded.width != tw || decoded.height != th) {
                Bitmap.createScaledBitmap(decoded, tw, th, true).also {
                    if (it != decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            val bytes = compressBitmapToTarget(scaled, maxBytes)
            scaled.recycle()
            Result.success(bytes)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun compressBitmapToTarget(bitmap: Bitmap, maxBytes: Int = TARGET_MAX_BYTES): ByteArray {
        var quality = 88
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        while (baos.size() > maxBytes && quality > 25) {
            baos.reset()
            quality -= 8
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        }
        return baos.toByteArray()
    }
}
