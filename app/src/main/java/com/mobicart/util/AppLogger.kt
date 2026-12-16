package com.mobicart.util

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestoreException

object AppLogger {
    enum class Level { DEBUG, INFO, WARN, ERROR }

    object ErrorCodes {
        const val NETWORK_OFFLINE = "NETWORK_OFFLINE"
        const val PERMISSION_DENIED = "PERMISSION_DENIED"
        const val NOT_FOUND = "NOT_FOUND"
        const val SERIALIZATION_ERROR = "SERIALIZATION_ERROR"
        const val UNKNOWN = "UNKNOWN"
    }

    fun d(tag: String, msg: String) {
        try { Log.d(tag, msg) } catch (_: Throwable) {}
    }

    fun i(tag: String, msg: String) {
        try { Log.i(tag, msg) } catch (_: Throwable) {}
    }

    fun w(tag: String, msg: String, t: Throwable? = null) {
        try { Log.w(tag, msg, t) } catch (_: Throwable) {}
    }

    fun e(tag: String, msg: String, t: Throwable? = null) {
        try { Log.e(tag, msg, t) } catch (_: Throwable) {}
    }

    fun logOp(
        level: Level,
        tag: String,
        operation: String,
        collection: String = "",
        docId: String = "",
        status: String = "",
        errorCode: String = "",
        correlationId: String = "",
        durationMs: Long = 0L,
        message: String = "",
        throwable: Throwable? = null
    ) {
        val line = "[$operation][$collection/$docId][$status][$errorCode](${durationMs}ms) $message"
        when (level) {
            Level.DEBUG -> d(tag, line)
            Level.INFO -> i(tag, line)
            Level.WARN -> w(tag, line, throwable)
            Level.ERROR -> e(tag, line, throwable)
        }
    }

    fun classifyFirestoreError(e: Exception): Pair<String, String> {
        val ffe = e as? FirebaseFirestoreException
        return when (ffe?.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                ErrorCodes.PERMISSION_DENIED to "Permission denied by Firestore security rules."
            FirebaseFirestoreException.Code.UNAVAILABLE ->
                ErrorCodes.NETWORK_OFFLINE to "Firestore offline or unreachable; cached offline persistence active."
            FirebaseFirestoreException.Code.NOT_FOUND ->
                ErrorCodes.NOT_FOUND to "Requested Firestore document was not found."
            else -> ErrorCodes.UNKNOWN to (e.message ?: "Unexpected repository error")
        }
    }
}
