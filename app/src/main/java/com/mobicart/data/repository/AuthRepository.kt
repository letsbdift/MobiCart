package com.mobicart.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.mobicart.BuildConfig
import com.mobicart.data.model.Collections
import com.mobicart.data.model.StaffUser
import com.mobicart.data.model.UserRole
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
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
                role = UserRole.OWNER,
                branchId = "ALL",
                status = "approved",
                pinCode = "1234"
            )
        } else null
    )
    val currentStaffUser: StateFlow<StaffUser?> = _currentStaffUser.asStateFlow()

    val isLoggedIn: Boolean
        get() = if (BuildConfig.IS_DEMO) _currentStaffUser.value != null else auth.currentUser != null

    suspend fun login(email: String, password: String): Result<StaffUser> {
        val cleanEmail = email.trim().lowercase()
        if (BuildConfig.IS_DEMO) {
            val demoProfile = when {
                cleanEmail.contains("rohan") || cleanEmail.contains("staff") -> StaffUser(
                    id = "user-staff-indi",
                    name = "Rohan Das (Indiranagar Staff)",
                    email = cleanEmail.ifBlank { "rohan@mobicart.in" },
                    role = UserRole.STAFF,
                    branchId = "branch-indi",
                    status = "approved",
                    pinCode = "1234"
                )
                cleanEmail.contains("neha") || cleanEmail.contains("admin") -> StaffUser(
                    id = "user-admin-kora",
                    name = "Neha Verma (Koramangala Admin)",
                    email = cleanEmail.ifBlank { "neha@mobicart.in" },
                    role = UserRole.ADMIN,
                    branchId = "branch-kora",
                    status = "approved",
                    pinCode = "1234"
                )
                else -> StaffUser(
                    id = "user-owner",
                    name = "Aarav Sharma (Owner)",
                    email = cleanEmail.ifBlank { "owner@mobicart.in" },
                    role = UserRole.OWNER,
                    branchId = "ALL",
                    status = "approved",
                    pinCode = "1234"
                )
            }
            _currentStaffUser.value = demoProfile
            return Result.success(demoProfile)
        }

        return try {
            val res = auth.signInWithEmailAndPassword(cleanEmail, password).await()
            val firebaseUser = res.user ?: throw IllegalStateException("Empty Firebase user")
            val profile = fetchOrBuildProdProfile(firebaseUser.uid, cleanEmail)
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

    suspend fun refreshProdProfileIfSignedIn(): StaffUser? {
        if (BuildConfig.IS_DEMO) return _currentStaffUser.value
        val user = auth.currentUser ?: return null
        return try {
            val profile = fetchOrBuildProdProfile(user.uid, user.email ?: "")
            _currentStaffUser.value = profile
            profile
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun fetchOrBuildProdProfile(uid: String, email: String): StaffUser {
        val byUid = firestore.collection(Collections.USERS).document(uid).get().await()
        if (byUid.exists()) {
            byUid.toObject(StaffUser::class.java)?.let { return it.copy(id = uid) }
        }
        val byEmail = firestore.collection(Collections.USERS).document(email).get().await()
        if (byEmail.exists()) {
            byEmail.toObject(StaffUser::class.java)?.let { return it.copy(id = uid) }
        }
        return StaffUser(
            id = uid,
            name = email.substringBefore("@"),
            email = email,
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
