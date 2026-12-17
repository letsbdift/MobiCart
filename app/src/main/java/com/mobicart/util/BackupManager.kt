package com.mobicart.util

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.gson.Gson
import com.mobicart.data.repository.MobiCartBackupPayload
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM encrypted backup & restore helper (.mbk files)
 * compatible with Google Drive (via SAF CreateDocument/OpenDocument), WhatsApp sharing, and API 24+.
 */
object BackupManager {
    private const val HEADER = "MOBICART_ENC_V1:"
    private const val B64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val gson = Gson()

    private fun deriveAesKey(passphrase: String): SecretKeySpec {
        val digest = MessageDigest.getInstance("SHA-256").digest(passphrase.toByteArray(Charsets.UTF_8))
        return SecretKeySpec(digest, "AES")
    }

    private fun encodeBase64(data: ByteArray): String {
        val out = StringBuilder((data.size + 2) / 3 * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val hasB2 = i + 2 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(B64_ALPHABET[(triple shr 18) and 0x3F])
            out.append(B64_ALPHABET[(triple shr 12) and 0x3F])
            out.append(if (hasB1) B64_ALPHABET[(triple shr 6) and 0x3F] else '=')
            out.append(if (hasB2) B64_ALPHABET[triple and 0x3F] else '=')
            i += 3
        }
        return out.toString()
    }

    private fun decodeBase64(input: String): ByteArray {
        val clean = input.filter { !it.isWhitespace() }
        val out = ByteArrayOutputStream(clean.length * 3 / 4)
        var i = 0
        while (i + 3 < clean.length) {
            val c0 = B64_ALPHABET.indexOf(clean[i])
            val c1 = B64_ALPHABET.indexOf(clean[i + 1])
            val c2 = if (clean[i + 2] == '=') -1 else B64_ALPHABET.indexOf(clean[i + 2])
            val c3 = if (clean[i + 3] == '=') -1 else B64_ALPHABET.indexOf(clean[i + 3])
            if (c0 < 0 || c1 < 0) throw IllegalArgumentException("Invalid Base64 character")

            out.write((c0 shl 2) or (c1 shr 4))
            if (c2 >= 0) {
                out.write(((c1 and 0x0F) shl 4) or (c2 shr 2))
                if (c3 >= 0) {
                    out.write(((c2 and 0x03) shl 6) or c3)
                }
            }
            i += 4
        }
        return out.toByteArray()
    }

    fun encryptPayload(payload: MobiCartBackupPayload, passphrase: String): String {
        val json = gson.toJson(payload).toByteArray(Charsets.UTF_8)
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveAesKey(passphrase), GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(json)
        return HEADER + encodeBase64(iv + encrypted)
    }

    fun decryptPayload(rawText: String, passphrase: String): Result<MobiCartBackupPayload> {
        return try {
            val trimmed = rawText.trim()
            if (!trimmed.startsWith(HEADER)) {
                return Result.failure(IllegalArgumentException("Invalid backup file format"))
            }
            val combined = decodeBase64(trimmed.removePrefix(HEADER))
            if (combined.size < 16) return Result.failure(IllegalArgumentException("Corrupted backup payload"))
            val iv = combined.copyOfRange(0, 12)
            val encrypted = combined.copyOfRange(12, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveAesKey(passphrase), GCMParameterSpec(128, iv))
            val plain = String(cipher.doFinal(encrypted), Charsets.UTF_8)
            val payload = gson.fromJson(plain, MobiCartBackupPayload::class.java)
            Result.success(payload)
        } catch (e: Exception) {
            Result.failure(Exception("Decryption failed: check backup passphrase (${e.message})"))
        }
    }

    fun writeEncryptedBackupToCache(
        context: Context,
        payload: MobiCartBackupPayload,
        passphrase: String
    ): Result<Uri> {
        return try {
            val encrypted = encryptPayload(payload, passphrase)
            val dir = File(context.cacheDir, "reports").apply { mkdirs() }
            val file = File(dir, "MobiCart_Backup_${System.currentTimeMillis()}.mbk")
            file.writeText(encrypted)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            Result.success(uri)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
