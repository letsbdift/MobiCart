package com.mobicart.data.repository

import android.content.Context
import android.net.Uri
import com.google.firebase.storage.FirebaseStorage
import com.mobicart.BuildConfig
import com.mobicart.util.AppLogger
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
            storageRef.putBytes(bytes).await()
            val url = storageRef.downloadUrl.await().toString()
            Result.success(url)
        } catch (e: Throwable) {
            // Graceful fallback to compressed local file URI if Firebase Storage is offline or unconfigured
            AppLogger.w(TAG, "Firebase Storage unavailable (${e.message}); using local compressed file", e)
            Result.success(localUriString)
        }
    }
}
