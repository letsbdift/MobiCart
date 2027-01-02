package com.mobicart.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Native Android on-device Bitmap image compressor targeting ~150-200 KB JPEG output
 * without third-party compression SDKs. Supports ImageDecoder (API 28+) and BitmapFactory fallback.
 */
object ImageCompressor {
    const val TARGET_MAX_BYTES = 195 * 1024
    const val MAX_DIMENSION_PX = 1280

    fun computeTargetDimensions(width: Int, height: Int, maxDimension: Int = MAX_DIMENSION_PX): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return maxDimension to maxDimension
        val largest = max(width, height)
        if (largest <= maxDimension) return width to height
        val scale = maxDimension.toFloat() / largest.toFloat()
        return (width * scale).roundToInt().coerceAtLeast(1) to
            (height * scale).roundToInt().coerceAtLeast(1)
    }

    private fun copyUriToTempFile(context: Context, uri: Uri): File? {
        val dir = File(context.cacheDir, "img_tmp").apply { mkdirs() }
        val tmp = File.createTempFile("pick_", ".bin", dir)
        val copied = try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                tmp.outputStream().use { output -> input.copyTo(output) }
            } != null && tmp.length() > 0L
        } catch (_: Throwable) {
            false
        }
        if (copied) return tmp

        // Fallback via FileDescriptor for providers where openInputStream returns null
        val fdCopied = try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { input ->
                    tmp.outputStream().use { output -> input.copyTo(output) }
                }
            } != null && tmp.length() > 0L
        } catch (_: Throwable) {
            false
        }
        if (fdCopied) return tmp

        // Fallback for direct file:// paths
        if (uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank()) {
            val src = File(uri.path!!)
            if (src.exists() && src.length() > 0L) {
                return try {
                    src.copyTo(tmp, overwrite = true)
                    tmp
                } catch (_: Throwable) {
                    tmp.delete()
                    null
                }
            }
        }

        tmp.delete()
        return null
    }

    suspend fun compressUriToJpegBytes(
        context: Context,
        uri: Uri,
        maxBytes: Int = TARGET_MAX_BYTES
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        val tempFile = copyUriToTempFile(context, uri)
        try {
            val rawBitmap: Bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    val source = if (tempFile != null) {
                        ImageDecoder.createSource(tempFile)
                    } else {
                        ImageDecoder.createSource(context.contentResolver, uri)
                    }
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        val (tw, th) = computeTargetDimensions(info.size.width, info.size.height)
                        decoder.setTargetSize(tw, th)
                    }
                } catch (_: Throwable) {
                    if (tempFile != null) decodeFileViaBitmapFactory(tempFile)
                    else decodeViaBitmapFactory(context, uri)
                }
            } else {
                if (tempFile != null) decodeFileViaBitmapFactory(tempFile)
                else decodeViaBitmapFactory(context, uri)
            }

            val (tw, th) = computeTargetDimensions(rawBitmap.width, rawBitmap.height)
            val scaled = if (rawBitmap.width != tw || rawBitmap.height != th) {
                Bitmap.createScaledBitmap(rawBitmap, tw, th, true).also {
                    if (it != rawBitmap) rawBitmap.recycle()
                }
            } else {
                rawBitmap
            }

            val bytes = compressBitmapToTarget(scaled, maxBytes)
            scaled.recycle()
            Result.success(bytes)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            tempFile?.delete()
        }
    }

    private fun decodeFileViaBitmapFactory(file: File): Bitmap {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        val largest = max(boundsOpts.outWidth, boundsOpts.outHeight).coerceAtLeast(1)
        var sampleSize = 1
        while (largest / sampleSize > MAX_DIMENSION_PX * 2) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
            ?: throw IllegalStateException("Unable to decode selected image")
    }

    private fun decodeViaBitmapFactory(context: Context, uri: Uri): Bitmap {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val largest = max(boundsOpts.outWidth, boundsOpts.outHeight).coerceAtLeast(1)
        var sampleSize = 1
        while (largest / sampleSize > MAX_DIMENSION_PX * 2) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: throw IllegalStateException("Unable to decode selected image")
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

    /**
     * Re-compresses an encoded image ByteArray down to fit within [maxBytes]
     * (used as an inline Firestore data-URI fallback when cloud storage is offline).
     */
    fun compressBytesToTarget(bytes: ByteArray, maxBytes: Int = 55 * 1024): ByteArray {
        if (bytes.size <= maxBytes) return bytes
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return bytes
        val (tw, th) = computeTargetDimensions(decoded.width, decoded.height, maxDimension = 720)
        val scaled = if (decoded.width != tw || decoded.height != th) {
            Bitmap.createScaledBitmap(decoded, tw, th, true).also {
                if (it != decoded) decoded.recycle()
            }
        } else {
            decoded
        }
        val out = compressBitmapToTarget(scaled, maxBytes)
        scaled.recycle()
        return out
    }
}
