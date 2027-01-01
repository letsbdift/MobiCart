package com.mobicart.data.repository

import android.content.Context
import android.os.Build
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.mobicart.data.model.Collections
import com.mobicart.data.model.SecurityAuditEvent
import com.mobicart.data.model.SecurityPolicyConfig
import com.mobicart.data.model.SessionStatus
import com.mobicart.data.model.StaffUser
import com.mobicart.data.model.UserRole
import com.mobicart.data.model.UserSessionRecord
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

data class PasswordValidationResult(
    val valid: Boolean,
    val errors: List<String>,
    val score: Int,
    val label: String
)

@Singleton
class SessionSecurityManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val firestore: FirebaseFirestore
) {
    private val prefs by lazy {
        context.getSharedPreferences("mobicart_session_security", Context.MODE_PRIVATE)
    }

    fun deviceLabel(): String {
        val mfg = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
        val model = Build.MODEL.orEmpty()
        val release = Build.VERSION.RELEASE.orEmpty()
        val base = listOf(mfg, model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Android Device" }
        return "$base / Android $release"
    }

    fun approxLocation(): String {
        return runCatching {
            val tz = TimeZone.getDefault().id
            if (tz.isNotBlank()) "Timezone: $tz" else ""
        }.getOrDefault("")
    }

    fun generateSessionId(): String {
        val bytes = ByteArray(8)
        SecureRandom().nextBytes(bytes)
        val hex = bytes.joinToString("") { "%02X".format(it) }
        return "SES-${java.lang.Long.toString(System.currentTimeMillis(), 36).uppercase()}-$hex"
    }

    fun getLocalSessionId(uid: String): String =
        prefs.getString("session_$uid", "") ?: ""

    fun setLocalSessionId(uid: String, sessionId: String) {
        prefs.edit().putString("session_$uid", sessionId).apply()
    }

    fun clearLocalSessionId(uid: String) {
        prefs.edit().remove("session_$uid").apply()
    }

    private fun lockKey(email: String) = "lock_${email.trim().lowercase()}"

    fun getLockoutRemainingMs(email: String): Long {
        if (email.isBlank()) return 0L
        val until = prefs.getLong("${lockKey(email)}_until", 0L)
        return if (until > System.currentTimeMillis()) until - System.currentTimeMillis() else 0L
    }

    fun recordFailedAttempt(email: String, policy: SecurityPolicyConfig): Long {
        val key = lockKey(email)
        val now = System.currentTimeMillis()
        val lastAt = prefs.getLong("${key}_last", 0L)
        val prev = if (now - lastAt > 3_600_000L) 0 else prefs.getInt("${key}_count", 0)
        val attempts = prev + 1
        val maxAttempts = policy.failedLoginMaxAttempts.coerceAtLeast(3)
        val lockMin = policy.failedLoginLockoutMinutes.coerceAtLeast(1)
        var lockUntil = 0L
        if (attempts >= maxAttempts) {
            val mult = (attempts / maxAttempts).coerceAtMost(4)
            lockUntil = now + lockMin * mult * 60_000L
        }
        prefs.edit()
            .putInt("${key}_count", attempts)
            .putLong("${key}_last", now)
            .putLong("${key}_until", lockUntil)
            .apply()
        return if (lockUntil > now) lockUntil - now else 0L
    }

    fun clearFailedAttempts(email: String) {
        val key = lockKey(email)
        prefs.edit().remove("${key}_count").remove("${key}_last").remove("${key}_until").apply()
    }

    fun validateStrongPassword(
        password: String,
        policy: SecurityPolicyConfig = SecurityPolicyConfig()
    ): PasswordValidationResult {
        val minLen = policy.passwordMinLength.coerceAtLeast(10)
        val errors = mutableListOf<String>()
        var score = 0
        if (password.length >= minLen) score++ else errors.add("At least $minLen characters")
        if (password.any { it.isUpperCase() }) score++ else if (policy.requireStrongPassword) errors.add("One uppercase letter")
        if (password.any { it.isLowerCase() }) score++ else if (policy.requireStrongPassword) errors.add("One lowercase letter")
        if (password.any { it.isDigit() }) score++ else if (policy.requireStrongPassword) errors.add("One number")
        if (password.any { !it.isLetterOrDigit() }) score++ else if (policy.requireStrongPassword) errors.add("One special character")
        val label = when {
            score >= 5 -> "Very Strong"
            score >= 4 -> "Strong"
            score >= 3 -> "Fair"
            else -> "Weak"
        }
        return PasswordValidationResult(errors.isEmpty(), errors, score, label)
    }

    fun allowsDualDevice(role: String?): Boolean {
        return UserRole.isAdminOrOwner(role)
    }

    fun activeAndroidSessionId(user: StaffUser): String {
        if (user.activeAndroidSessionId.isNotBlank()) return user.activeAndroidSessionId
        if (user.activeSessionId.isNotBlank() && user.activeSessionBrowser.contains("android", ignoreCase = true)) {
            return user.activeSessionId
        }
        return ""
    }

    fun roleTimeoutMinutes(role: String?, policy: SecurityPolicyConfig): Int {
        return when (UserRole.normalizeCanonical(role)) {
            UserRole.SUPER_ADMIN -> policy.roleTimeoutsMinutes.superAdmin.coerceAtLeast(0)
            UserRole.BRANCH_MANAGER -> policy.roleTimeoutsMinutes.branchManager.coerceAtLeast(0)
            else -> policy.roleTimeoutsMinutes.salesPerson.coerceAtLeast(0)
        }
    }

    suspend fun createOrReplaceSession(
        user: StaffUser,
        branchName: String,
        policy: SecurityPolicyConfig,
        replaceExistingSessionId: String? = null
    ): Result<UserSessionRecord> = runCatching {
        val now = System.currentTimeMillis()
        val newSessionId = generateSessionId()
        val label = deviceLabel()
        val loc = approxLocation()
        val timeoutMin = roleTimeoutMinutes(user.role, policy)
        val expiresAt = if (timeoutMin > 0) now + timeoutMin * 60_000L else 0L
        val userRef = firestore.collection(Collections.USERS).document(user.id)
        val newRef = firestore.collection(Collections.USER_SESSIONS).document(newSessionId)
        var displacedId = ""
        var nextEpoch = 1

        firestore.runTransaction { tx ->
            val snap = tx.get(userRef)
            val snapRole = snap.getString("role") ?: user.role
            val dual = allowsDualDevice(snapRole)
            val legacySid = snap.getString("activeSessionId").orEmpty()
            val legacyBrowser = snap.getString("activeSessionBrowser").orEmpty()
            val prevAndroidSid = snap.getString("activeAndroidSessionId").orEmpty().ifBlank {
                if (legacySid.isNotBlank() && legacyBrowser.contains("android", ignoreCase = true)) legacySid else ""
            }
            val prevSid = if (dual) prevAndroidSid else legacySid
            val prevEpoch = (snap.getLong("sessionEpoch") ?: 0L).toInt()
            val blocked = snap.getBoolean("accountBlocked") ?: false
            if (blocked) throw IllegalStateException("Your account has been blocked by the Super Admin.")
            nextEpoch = prevEpoch + 1

            if (prevSid.isNotBlank() && prevSid != newSessionId) {
                displacedId = replaceExistingSessionId?.takeIf { it.isNotBlank() } ?: prevSid
                val oldRef = firestore.collection(Collections.USER_SESSIONS).document(displacedId)
                val oldSnap = tx.get(oldRef)
                if (oldSnap.exists()) {
                    tx.update(
                        oldRef,
                        mapOf(
                            "status" to SessionStatus.REPLACED,
                            "logoutAt" to now,
                            "logoutReason" to "Replaced by Android login from $label"
                        )
                    )
                }
            }

            val record = UserSessionRecord(
                id = newSessionId,
                userId = user.id,
                userName = user.name.ifBlank { user.email },
                userEmail = user.email,
                role = user.role,
                branchId = user.branchId,
                branchName = branchName,
                deviceType = "Mobile",
                platform = "android",
                browserName = "Android App",
                osName = "Android ${Build.VERSION.RELEASE.orEmpty()}",
                deviceLabel = label,
                approxLocation = loc,
                loginAt = now,
                lastActivityAt = now,
                expiresAt = expiresAt,
                status = SessionStatus.ACTIVE,
                sessionEpoch = nextEpoch
            )
            tx.set(newRef, record)
            tx.update(
                userRef,
                mapOf(
                    "activeSessionId" to newSessionId,
                    "activeSessionDevice" to label,
                    "activeSessionBrowser" to "Android App",
                    "activeSessionLocation" to loc,
                    "activeSessionLoginAt" to now,
                    "activeSessionLastActivityAt" to now,
                    "activeAndroidSessionId" to newSessionId,
                    "activeAndroidSessionDevice" to label,
                    "activeAndroidSessionLocation" to loc,
                    "activeAndroidSessionLoginAt" to now,
                    "activeAndroidSessionLastActivityAt" to now,
                    "sessionEpoch" to nextEpoch,
                    "sessionExpiresAt" to expiresAt,
                    "lastLoginAt" to now
                )
            )
        }.await()

        setLocalSessionId(user.id, newSessionId)

        if (displacedId.isNotBlank()) {
            appendAuditEvent(
                eventType = "Previous Session Replaced",
                user = user,
                actor = user,
                sessionId = displacedId,
                details = "Previous session $displacedId replaced by Android login ($label)."
            )
            appendAuditEvent(
                eventType = "New Device Login",
                user = user,
                actor = user,
                sessionId = newSessionId,
                details = "Signed in on $label after replacing previous session."
            )
        } else {
            appendAuditEvent(
                eventType = "Successful Login",
                user = user,
                actor = user,
                sessionId = newSessionId,
                details = "Signed in on Android ($label)."
            )
        }

        UserSessionRecord(
            id = newSessionId,
            userId = user.id,
            userName = user.name.ifBlank { user.email },
            userEmail = user.email,
            role = user.role,
            branchId = user.branchId,
            branchName = branchName,
            deviceType = "Mobile",
            browserName = "Android App",
            osName = "Android ${Build.VERSION.RELEASE.orEmpty()}",
            deviceLabel = label,
            approxLocation = loc,
            loginAt = now,
            lastActivityAt = now,
            expiresAt = expiresAt,
            status = SessionStatus.ACTIVE,
            sessionEpoch = nextEpoch
        )
    }

    suspend fun terminateSession(
        userId: String,
        sessionId: String?,
        status: String,
        reason: String
    ) {
        val now = System.currentTimeMillis()
        val userRef = firestore.collection(Collections.USERS).document(userId)
        runCatching {
            firestore.runTransaction { tx ->
                val snap = tx.get(userRef)
                val activeSid = snap.getString("activeSessionId").orEmpty()
                val targetSid = sessionId?.takeIf { it.isNotBlank() } ?: activeSid
                if (targetSid.isNotBlank()) {
                    val sRef = firestore.collection(Collections.USER_SESSIONS).document(targetSid)
                    val sSnap = tx.get(sRef)
                    if (sSnap.exists()) {
                        tx.update(
                            sRef,
                            mapOf(
                                "status" to status,
                                "logoutAt" to now,
                                "logoutReason" to reason
                            )
                        )
                    }
                }
                val activeAndroid = snap.getString("activeAndroidSessionId").orEmpty()
                val activeWeb = snap.getString("activeWebSessionId").orEmpty()
                val patch = mutableMapOf<String, Any>()
                if (sessionId.isNullOrBlank() || activeAndroid == sessionId || (activeAndroid.isBlank() && activeSid == sessionId)) {
                    patch["activeAndroidSessionId"] = ""
                    patch["activeAndroidSessionDevice"] = ""
                    patch["activeAndroidSessionLocation"] = ""
                    patch["activeAndroidSessionLastActivityAt"] = now
                }
                if (sessionId.isNullOrBlank() || activeWeb == sessionId) {
                    patch["activeWebSessionId"] = ""
                    patch["activeWebSessionDevice"] = ""
                    patch["activeWebSessionLocation"] = ""
                    patch["activeWebSessionLastActivityAt"] = now
                }
                if (sessionId.isNullOrBlank() || activeSid == sessionId) {
                    patch["activeSessionId"] = ""
                    patch["activeSessionDevice"] = ""
                    patch["activeSessionBrowser"] = ""
                    patch["activeSessionLocation"] = ""
                    patch["activeSessionLastActivityAt"] = now
                    patch["sessionExpiresAt"] = 0L
                }
                if (patch.isNotEmpty()) {
                    val epoch = (snap.getLong("sessionEpoch") ?: 0L).toInt() + 1
                    patch["sessionEpoch"] = epoch
                    patch["lastLogoutReason"] = reason
                    tx.update(userRef, patch)
                }
            }.await()
        }
    }

    suspend fun revokeAllSessionsForUser(
        targetUser: StaffUser,
        status: String,
        reason: String
    ): Int {
        val now = System.currentTimeMillis()
        val snap = runCatching {
            firestore.collection(Collections.USER_SESSIONS)
                .whereEqualTo("userId", targetUser.id)
                .whereEqualTo("status", SessionStatus.ACTIVE)
                .get()
                .await()
        }.getOrNull()
        val batch = firestore.batch()
        snap?.documents?.forEach { doc ->
            batch.update(
                doc.reference,
                mapOf(
                    "status" to status,
                    "logoutAt" to now,
                    "logoutReason" to reason
                )
            )
        }
        batch.update(
            firestore.collection(Collections.USERS).document(targetUser.id),
            mapOf(
                "activeSessionId" to "",
                "activeSessionDevice" to "",
                "activeSessionBrowser" to "",
                "activeSessionLocation" to "",
                "activeSessionLastActivityAt" to now,
                "activeWebSessionId" to "",
                "activeWebSessionDevice" to "",
                "activeWebSessionLocation" to "",
                "activeWebSessionLastActivityAt" to now,
                "activeAndroidSessionId" to "",
                "activeAndroidSessionDevice" to "",
                "activeAndroidSessionLocation" to "",
                "activeAndroidSessionLastActivityAt" to now,
                "sessionExpiresAt" to 0L,
                "sessionEpoch" to (targetUser.sessionEpoch + 1),
                "lastLogoutReason" to reason
            )
        )
        runCatching { batch.commit().await() }
        return snap?.size() ?: 0
    }

    suspend fun appendAuditEvent(
        eventType: String,
        user: StaffUser? = null,
        actor: StaffUser? = null,
        sessionId: String = "",
        details: String
    ) {
        runCatching {
            val id = "SEC-${System.currentTimeMillis()}-${(1000..9999).random()}"
            val event = SecurityAuditEvent(
                id = id,
                eventType = eventType,
                userId = user?.id.orEmpty(),
                userName = user?.name.orEmpty(),
                userEmail = user?.email.orEmpty(),
                role = user?.role.orEmpty(),
                branchId = user?.branchId.orEmpty(),
                actorId = actor?.id.orEmpty(),
                actorName = actor?.name.orEmpty(),
                actorRole = actor?.role.orEmpty(),
                sessionId = sessionId,
                deviceLabel = deviceLabel(),
                details = details,
                timestamp = System.currentTimeMillis()
            )
            firestore.collection(Collections.SECURITY_AUDIT_LOGS).document(id).set(event).await()
        }
    }

    suspend fun saveSecurityPolicy(policy: SecurityPolicyConfig, actor: StaffUser): Result<Unit> = runCatching {
        val updated = policy.copy(
            id = "policy",
            singleDeviceEnabled = true,
            otpEnabled = false,
            updatedAt = System.currentTimeMillis(),
            updatedBy = actor.name.ifBlank { actor.email }
        )
        firestore.collection(Collections.SECURITY_CONFIG)
            .document("policy")
            .set(updated, SetOptions.merge())
            .await()
        appendAuditEvent(
            eventType = "Security Settings Changed",
            actor = actor,
            details = "Updated Android/shared security policy (max fails: ${updated.failedLoginMaxAttempts}, lock: ${updated.failedLoginLockoutMinutes}m, min pass: ${updated.passwordMinLength})."
        )
    }
}
