package com.mobicart.data.repository

import android.app.Activity
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.mobicart.BuildConfig
import com.mobicart.data.model.Collections
import com.mobicart.data.model.DefaultRoles
import com.mobicart.data.model.StaffUser
import com.mobicart.data.model.UserRole
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepository @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore
) {
    private val _currentStaffUser = MutableStateFlow<StaffUser?>(
        if (BuildConfig.IS_DEMO) {
            StaffUser(
                id = "user-owner",
                name = "Aarav Sharma (Owner)",
                email = "owner@mobicart.in",
                phone = "+91 98450 22334",
                role = UserRole.OWNER,
                branchId = "ALL",
                status = "approved",
                pinCode = "1234"
            )
        } else null
    )
    val currentStaffUser: StateFlow<StaffUser?> = _currentStaffUser.asStateFlow()

    private var pendingVerificationId: String? = null

    val isLoggedIn: Boolean
        get() = if (BuildConfig.IS_DEMO) _currentStaffUser.value != null else auth.currentUser != null

    suspend fun login(email: String, password: String): Result<StaffUser> {
        val cleanEmail = email.trim().lowercase()
        if (BuildConfig.IS_DEMO) {
            val demoProfile = buildDemoProfileForEmail(cleanEmail)
            _currentStaffUser.value = demoProfile
            return Result.success(demoProfile)
        }

        return try {
            val res = auth.signInWithEmailAndPassword(cleanEmail, password).await()
            val firebaseUser = res.user ?: throw IllegalStateException("Empty Firebase user")
            val profile = fetchOrBuildProdProfile(firebaseUser.uid, cleanEmail, firebaseUser.phoneNumber.orEmpty())
            if (profile.status.lowercase() != "approved") {
                auth.signOut()
                return Result.failure(Exception("Account pending admin approval."))
            }
            _currentStaffUser.value = profile
            Result.success(profile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun register(name: String, email: String, phone: String, password: String, role: String = UserRole.OWNER): Result<StaffUser> {
        val cleanEmail = email.trim().lowercase()
        if (BuildConfig.IS_DEMO) {
            val user = StaffUser(
                id = "user-demo-${System.currentTimeMillis()}",
                name = name,
                email = cleanEmail,
                phone = phone,
                role = role,
                branchId = if (UserRole.isSeller(role)) "branch-kora" else "ALL",
                status = "approved",
                pinCode = "1234"
            )
            _currentStaffUser.value = user
            return Result.success(user)
        }
        return try {
            val res = auth.createUserWithEmailAndPassword(cleanEmail, password).await()
            val uid = res.user?.uid ?: throw IllegalStateException("Failed to create account")
            val profile = StaffUser(
                id = uid,
                name = name,
                email = cleanEmail,
                phone = phone,
                role = role,
                branchId = "ALL",
                status = "approved",
                pinCode = "1234"
            )
            firestore.collection(Collections.USERS).document(uid).set(profile).await()
            _currentStaffUser.value = profile
            Result.success(profile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendPasswordReset(email: String): Result<Unit> {
        if (BuildConfig.IS_DEMO) return Result.success(Unit)
        return try {
            auth.sendPasswordResetEmail(email.trim()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun sendMobileOtp(
        phoneNumber: String,
        activity: Activity?,
        onCodeSent: (String) -> Unit,
        onAutoVerified: (StaffUser) -> Unit,
        onError: (String) -> Unit
    ) {
        val normalized = if (phoneNumber.startsWith("+")) phoneNumber.trim() else "+91${phoneNumber.filter { it.isDigit() }}"
        if (BuildConfig.IS_DEMO || activity == null) {
            pendingVerificationId = "DEMO_OTP_123456"
            onCodeSent("DEMO_OTP_123456")
            return
        }

        val options = PhoneAuthOptions.newBuilder(auth)
            .setPhoneNumber(normalized)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                    auth.signInWithCredential(credential).addOnSuccessListener { res ->
                        val uid = res.user?.uid ?: return@addOnSuccessListener
                        val profile = StaffUser(
                            id = uid,
                            name = "Store User ($normalized)",
                            phone = normalized,
                            role = UserRole.OWNER,
                            branchId = "ALL"
                        )
                        _currentStaffUser.value = profile
                        onAutoVerified(profile)
                    }
                }

                override fun onVerificationFailed(e: FirebaseException) {
                    onError(e.message ?: "OTP verification failed")
                }

                override fun onCodeSent(verificationId: String, token: PhoneAuthProvider.ForceResendingToken) {
                    pendingVerificationId = verificationId
                    onCodeSent(verificationId)
                }
            })
            .build()
        PhoneAuthProvider.verifyPhoneNumber(options)
    }

    suspend fun verifyMobileOtp(phoneNumber: String, otpCode: String): Result<StaffUser> {
        val normalized = if (phoneNumber.startsWith("+")) phoneNumber.trim() else "+91${phoneNumber.filter { it.isDigit() }}"
        if (BuildConfig.IS_DEMO) {
            if (otpCode != "123456") {
                return Result.failure(IllegalArgumentException("Invalid Demo OTP (use 123456)"))
            }
            val demoUser = if (normalized.endsWith("55667")) {
                StaffUser("user-staff-indi", "Rohan Das (Seller)", "rohan@mobicart.in", normalized, UserRole.STAFF, DefaultRoles.seller.id, "branch-indi")
            } else {
                StaffUser("user-owner", "Aarav Sharma (Owner)", "owner@mobicart.in", normalized, UserRole.OWNER, DefaultRoles.owner.id, "ALL")
            }
            _currentStaffUser.value = demoUser
            return Result.success(demoUser)
        }

        val verId = pendingVerificationId ?: return Result.failure(IllegalStateException("Request OTP first"))
        return try {
            val cred = PhoneAuthProvider.getCredential(verId, otpCode)
            val res = auth.signInWithCredential(cred).await()
            val uid = res.user?.uid ?: throw IllegalStateException("Auth returned empty user")
            val profile = fetchOrBuildProdProfile(uid, "", normalized)
            _currentStaffUser.value = profile
            Result.success(profile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildDemoProfileForEmail(cleanEmail: String): StaffUser {
        return when {
            cleanEmail.contains("super") -> StaffUser(
                id = "user-super",
                name = "Vikramaditya (Super Admin)",
                email = cleanEmail,
                phone = "+91 98450 00001",
                role = UserRole.SUPER_ADMIN,
                branchId = "ALL"
            )
            cleanEmail.contains("rohan") || cleanEmail.contains("staff") || cleanEmail.contains("seller") -> StaffUser(
                id = "user-staff-indi",
                name = "Rohan Das (Seller)",
                email = cleanEmail.ifBlank { "rohan@mobicart.in" },
                phone = "+91 98450 55667",
                role = UserRole.STAFF,
                branchId = "branch-indi"
            )
            cleanEmail.contains("neha") || cleanEmail.contains("admin") -> StaffUser(
                id = "user-admin-kora",
                name = "Neha Verma (Koramangala Admin)",
                email = cleanEmail.ifBlank { "neha@mobicart.in" },
                phone = "+91 98450 22335",
                role = UserRole.ADMIN,
                branchId = "branch-kora"
            )
            else -> StaffUser(
                id = "user-owner",
                name = "Aarav Sharma (Owner)",
                email = cleanEmail.ifBlank { "owner@mobicart.in" },
                phone = "+91 98450 22334",
                role = UserRole.OWNER,
                branchId = "ALL"
            )
        }
    }

    suspend fun refreshProdProfileIfSignedIn(): StaffUser? {
        if (BuildConfig.IS_DEMO) return _currentStaffUser.value
        val user = auth.currentUser ?: return null
        return try {
            val profile = fetchOrBuildProdProfile(user.uid, user.email ?: "", user.phoneNumber ?: "")
            _currentStaffUser.value = profile
            profile
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun fetchOrBuildProdProfile(uid: String, email: String, phone: String): StaffUser {
        val byUid = firestore.collection(Collections.USERS).document(uid).get().await()
        if (byUid.exists()) {
            byUid.toObject(StaffUser::class.java)?.let { return it.copy(id = uid) }
        }
        if (email.isNotBlank()) {
            val byEmail = firestore.collection(Collections.USERS).document(email).get().await()
            if (byEmail.exists()) {
                byEmail.toObject(StaffUser::class.java)?.let { return it.copy(id = uid) }
            }
        }
        return StaffUser(
            id = uid,
            name = email.substringBefore("@").ifBlank { phone.ifBlank { "Store Owner" } },
            email = email,
            phone = phone,
            role = UserRole.OWNER,
            branchId = "ALL",
            status = "approved",
            pinCode = "1234"
        )
    }

    fun switchDemoRole(user: StaffUser) {
        if (BuildConfig.IS_DEMO) {
            _currentStaffUser.value = user
        }
    }

    fun logout() {
        if (!BuildConfig.IS_DEMO) {
            auth.signOut()
        }
        _currentStaffUser.value = null
    }
}
