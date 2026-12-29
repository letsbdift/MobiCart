package com.mobicart.data.repository

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import com.mobicart.BuildConfig
import com.mobicart.util.AppLogger
import com.mobicart.util.ImageCompressor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "StorageRepository"

@Singleton
open class StorageRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {

    /**
     * Always persists the compressed JPEG locally first so photos never fail to save,
     * and uploads to Firebase Storage when running in live Prod mode with valid Firebase config.
     */
    open suspend fun uploadCompressedImage(
        bytes: ByteArray,
        folder: String,
        fileNamePrefix: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Image bytes cannot be empty"))
        }
        val safeFolder = folder.replace(Regex("[^a-zA-Z0-9_/-]"), "_")
        val safePrefix = fileNamePrefix.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(30)
        val fileName = "${safePrefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg"

        val localUriString = try {
            val dir = File(context.filesDir, "mobicart_media/$safeFolder").apply { mkdirs() }
            val outFile = File(dir, fileName)
            outFile.writeBytes(bytes)
            Uri.fromFile(outFile).toString()
        } catch (e: Exception) {
            AppLogger.e(TAG, "Local media write failed", e)
            return@withContext Result.failure(e)
        }

        if (BuildConfig.IS_DEMO) {
            return@withContext Result.success(localUriString)
        }

        return@withContext try {
            val storageRef = FirebaseStorage.getInstance().reference
                .child("mobicart/$safeFolder/$fileName")
            val metadata = StorageMetadata.Builder()
                .setContentType("image/jpeg")
                .build()
            storageRef.putBytes(bytes, metadata).await()
            val url = storageRef.downloadUrl.await().toString()
            Result.success(url)
        } catch (e: Throwable) {
            // Fall back to a compact Base64 JPEG data URI in Prod so photos still render across
            // both Android and Web even when Firebase Storage upload is offline/blocked.
            AppLogger.w(TAG, "Firebase Storage unavailable (${e.message}); falling back to inline data URI", e)
            val compactBytes = ImageCompressor.compressBytesToTarget(bytes, 55 * 1024)
            val dataUri = "data:image/jpeg;base64,${Base64.encodeToString(compactBytes, Base64.NO_WRAP)}"
            Result.success(dataUri)
        }
    }

    /**
     * Uploads arbitrary documents, PDFs, signatures, CSVs, or backup files directly to Firebase Storage
     * under mobicart/{folder}/{fileName}, while maintaining a local cache copy in Demo mode.
     */
    open suspend fun uploadFileBytes(
        bytes: ByteArray,
        folder: String,
        fileName: String,
        contentType: String = "application/octet-stream"
    ): Result<String> = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("File bytes cannot be empty"))
        }
        val safeFolder = folder.replace(Regex("[^a-zA-Z0-9_/-]"), "_").trim('/')
        val dotIdx = fileName.lastIndexOf('.')
        val base = (if (dotIdx > 0) fileName.substring(0, dotIdx) else fileName)
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .take(40)
            .ifBlank { "file" }
        val ext = if (dotIdx > 0) fileName.substring(dotIdx).replace(Regex("[^a-zA-Z0-9.]"), "").take(12) else ""
        val uniqueName = "${base}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}$ext"

        val localUriString = try {
            val dir = File(context.filesDir, "mobicart_media/$safeFolder").apply { mkdirs() }
            val outFile = File(dir, uniqueName)
            outFile.writeBytes(bytes)
            Uri.fromFile(outFile).toString()
        } catch (e: Exception) {
            AppLogger.e(TAG, "Local document write failed", e)
            return@withContext Result.failure(e)
        }

        if (BuildConfig.IS_DEMO) {
            return@withContext Result.success(localUriString)
        }

        return@withContext try {
            val storageRef = FirebaseStorage.getInstance().reference
                .child("mobicart/$safeFolder/$uniqueName")
            val metadata = StorageMetadata.Builder()
                .setContentType(contentType.ifBlank { "application/octet-stream" })
                .build()
            storageRef.putBytes(bytes, metadata).await()
            val url = storageRef.downloadUrl.await().toString()
            Result.success(url)
        } catch (e: Throwable) {
            AppLogger.w(TAG, "Firebase Storage file upload failed (${e.message}); kept local copy", e)
            Result.failure(e)
        }
    }
}
