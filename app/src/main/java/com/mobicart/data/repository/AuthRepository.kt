package com.mobicart.data.repository

import android.app.Activity
import android.content.Context
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.gson.Gson
import com.mobicart.BuildConfig
import com.mobicart.MobiCartApp
import com.mobicart.data.model.AppNotification
import com.mobicart.data.model.Collections
import com.mobicart.data.model.DefaultRoles
import com.mobicart.data.model.ShopConfig
import com.mobicart.data.model.StaffUser
import com.mobicart.data.model.UserApprovalStatus
import com.mobicart.data.model.UserRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepository @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val genericRepo: GenericRepository
) {
    private val authScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gson = Gson()

    private fun sessionPrefs() = runCatching {
        val ctx = genericRepo.context ?: MobiCartApp.instance
        ctx.getSharedPreferences("mobicart_session_cache", Context.MODE_PRIVATE)
    }.getOrNull()

    private fun loadCachedApprovedUser(uid: String): StaffUser? {
        if (uid.isBlank()) return null
        return runCatching {
            val prefs = sessionPrefs() ?: return null
            val cachedUid = prefs.getString("cached_uid", null)
            val json = prefs.getString("cached_user_json", null)
            if (cachedUid != uid || json.isNullOrBlank()) return null
            gson.fromJson(json, StaffUser::class.java)?.takeIf { it.isApproved() }?.copy(id = uid)
        }.getOrNull()
    }

    private fun saveCachedUser(user: StaffUser?) {
        runCatching {
            val prefs = sessionPrefs() ?: return
            if (user == null || !user.isApproved()) {
                prefs.edit().remove("cached_uid").remove("cached_user_json").apply()
            } else {
                prefs.edit()
                    .putString("cached_uid", user.id)
                    .putString("cached_user_json", gson.toJson(user))
                    .apply()
            }
        }
    }

    private fun restoreInitialUser(): StaffUser? {
        if (BuildConfig.IS_DEMO) {
            return StaffUser(
                id = "user-owner",
                name = "Aarav Sharma (Owner)",
                email = "owner@mobicart.in",
                phone = "+91 98450 22334",
                role = UserRole.OWNER,
                branchId = "ALL",
                status = "approved",
                pinCode = "1234"
            )
        }
        val fbUser = auth.currentUser ?: return null
        return loadCachedApprovedUser(fbUser.uid)
    }

    private val _currentStaffUser = MutableStateFlow(restoreInitialUser())
    val currentStaffUser: StateFlow<StaffUser?> = _currentStaffUser.asStateFlow()

    private val _isSessionChecking = MutableStateFlow(
        !BuildConfig.IS_DEMO && auth.currentUser != null && _currentStaffUser.value == null
    )
    val isSessionChecking: StateFlow<Boolean> = _isSessionChecking.asStateFlow()

    private var pendingVerificationId: String? = null

    val isLoggedIn: Boolean
        get() = if (BuildConfig.IS_DEMO) _currentStaffUser.value != null else auth.currentUser != null

    private fun approvalGateError(user: StaffUser): String? = when {
        user.accountBlocked -> user.blockedReason.ifBlank { "Your account has been blocked by the Super Admin." }
        user.isApproved() -> null
        user.isRejected() -> "Your account has been deactivated or declined by an Admin."
        else -> "Your account is pending Admin approval."
    }

    private fun resolveRoleIdForName(roleName: String): String = when {
        roleName.equals(UserRole.SUPER_ADMIN, ignoreCase = true) -> DefaultRoles.superAdmin.id
        roleName.equals(UserRole.OWNER, ignoreCase = true) -> DefaultRoles.owner.id
        roleName.equals(UserRole.ADMIN, ignoreCase = true) -> DefaultRoles.admin.id
        roleName.equals(UserRole.FLOOR_STAFF, ignoreCase = true) -> DefaultRoles.staff.id
        roleName.equals(UserRole.CASHIER, ignoreCase = true) -> DefaultRoles.cashier.id
        else -> DefaultRoles.seller.id
    }

    suspend fun login(email: String, password: String): Result<StaffUser> {
        val cleanEmail = email.trim().lowercase()
        if (BuildConfig.IS_DEMO) {
            val users = genericRepo.getCollection<StaffUser>(Collections.USERS).first()
            val matched = users.firstOrNull { it.email.equals(cleanEmail, ignoreCase = true) }
            if (matched != null) {
                approvalGateError(matched)?.let { return Result.failure(Exception(it)) }
                _currentStaffUser.value = matched
                return Result.success(matched)
            }
            val demoProfile = buildDemoProfileForEmail(cleanEmail)
            _currentStaffUser.value = demoProfile
            return Result.success(demoProfile)
        }

        return try {
            val res = auth.signInWithEmailAndPassword(cleanEmail, password).await()
            val firebaseUser = res.user ?: throw IllegalStateException("Empty Firebase user")
            val profile = fetchOrBuildProdProfile(firebaseUser.uid, cleanEmail, firebaseUser.phoneNumber.orEmpty(), createPendingIfMissing = true)
            approvalGateError(profile)?.let { err ->
                auth.signOut()
                saveCachedUser(null)
                _currentStaffUser.value = null
                return Result.failure(Exception(err))
            }
            saveCachedUser(profile)
            _currentStaffUser.value = profile
            _isSessionChecking.value = false
            Result.success(profile)
        } catch (e: com.google.firebase.auth.FirebaseAuthException) {
            val msg = when (e.errorCode) {
                "ERROR_USER_DISABLED" -> "This account has been disabled in Firebase Authentication. Contact the Super Admin."
                "ERROR_TOO_MANY_REQUESTS" -> "Too many attempts. Please wait a few minutes or use Forgot Password."
                "ERROR_OPERATION_NOT_ALLOWED" -> "Email/Password sign-in is disabled in Firebase Console."
                "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND", "ERROR_INVALID_CREDENTIAL", "ERROR_INVALID_EMAIL", "INVALID_LOGIN_CREDENTIALS" ->
                    "Invalid email or password."
                else -> "Sign-in failed (${e.errorCode}). Please try again."
            }
            Result.failure(Exception(msg))
        } catch (e: com.google.firebase.FirebaseNetworkException) {
            Result.failure(Exception("Network error. Check your internet connection and try again."))
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Unable to complete sign-in. Please try again."))
        }
    }

    suspend fun register(
        name: String,
        email: String,
        phone: String,
        password: String,
        requestedRole: String = UserRole.STAFF
    ): Result<StaffUser> {
        val cleanEmail = email.trim().lowercase()
        val cleanName = name.trim()
        val cleanPhone = phone.trim()
        if (BuildConfig.IS_DEMO) {
            val existing = genericRepo.getCollection<StaffUser>(Collections.USERS).first()
            if (existing.any { it.email.equals(cleanEmail, ignoreCase = true) }) {
                return Result.failure(IllegalArgumentException("An account with this email already exists."))
            }
            val userId = "user-signup-${System.currentTimeMillis()}"
            val pendingUser = StaffUser(
                id = userId,
                name = cleanName,
                email = cleanEmail,
                phone = cleanPhone,
                role = requestedRole,
                roleId = resolveRoleIdForName(requestedRole),
                branchId = "",
                status = UserApprovalStatus.PENDING,
                pinCode = "1234"
            )
            genericRepo.setDocument(Collections.USERS, userId, pendingUser)
                .onFailure { return Result.failure(it) }
            _currentStaffUser.value = null
            return Result.success(pendingUser)
        }
        return try {
            val res = auth.createUserWithEmailAndPassword(cleanEmail, password).await()
            val uid = res.user?.uid ?: throw IllegalStateException("Failed to create account")
            val existingUsers = firestore.collection(Collections.USERS).limit(1).get().await()
            val isFirstUser = existingUsers.isEmpty
            val profile = if (isFirstUser) {
                StaffUser(
                    id = uid,
                    name = cleanName,
                    email = cleanEmail,
                    phone = cleanPhone,
                    role = UserRole.OWNER,
                    roleId = DefaultRoles.owner.id,
                    branchId = "ALL",
                    status = UserApprovalStatus.APPROVED,
                    pinCode = "1234"
                )
            } else {
                StaffUser(
                    id = uid,
                    name = cleanName,
                    email = cleanEmail,
                    phone = cleanPhone,
                    role = requestedRole,
                    roleId = resolveRoleIdForName(requestedRole),
                    branchId = "",
                    status = UserApprovalStatus.PENDING,
                    pinCode = "1234"
                )
            }
            firestore.collection(Collections.USERS).document(uid).set(profile).await()
            if (isFirstUser) {
                runCatching {
                    firestore.collection(Collections.SHOP_CONFIG).document("default").set(ShopConfig()).await()
                }
                saveCachedUser(profile)
                _currentStaffUser.value = profile
            } else {
                auth.signOut()
                runCatching {
                    val alert = AppNotification(
                        branchId = "ALL",
                        title = "New User Pending Approval",
                        message = "$cleanName ($requestedRole) registered and is awaiting Admin approval.",
                        type = "APPROVAL",
                        referenceId = uid,
                        createdBy = cleanName,
                        createdByUserId = uid
                    )
                    firestore.collection(Collections.APP_NOTIFICATIONS).add(alert).await()
                }
                saveCachedUser(null)
                _currentStaffUser.value = null
            }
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
        } catch (_: Exception) {
            // Non-enumerating: avoid confirming whether email exists
            Result.success(Unit)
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
                        authScope.launch {
                            val profile = fetchOrBuildProdProfile(uid, "", normalized, createPendingIfMissing = true)
                            val err = approvalGateError(profile)
                            if (err != null) {
                                auth.signOut()
                                saveCachedUser(null)
                                _currentStaffUser.value = null
                                onError(err)
                            } else {
                                saveCachedUser(profile)
                                _currentStaffUser.value = profile
                                _isSessionChecking.value = false
                                onAutoVerified(profile)
                            }
                        }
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
            val cleanDigits = normalized.filter { it.isDigit() }.takeLast(10)
            val users = genericRepo.getCollection<StaffUser>(Collections.USERS).first()
            val matched = users.firstOrNull {
                cleanDigits.isNotBlank() && it.phone.filter { c -> c.isDigit() }.takeLast(10) == cleanDigits
            }
            if (matched != null) {
                approvalGateError(matched)?.let { return Result.failure(Exception(it)) }
                _currentStaffUser.value = matched
                return Result.success(matched)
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
            val profile = fetchOrBuildProdProfile(uid, "", normalized, createPendingIfMissing = true)
            approvalGateError(profile)?.let { err ->
                auth.signOut()
                saveCachedUser(null)
                _currentStaffUser.value = null
                return Result.failure(Exception(err))
            }
            saveCachedUser(profile)
            _currentStaffUser.value = profile
            _isSessionChecking.value = false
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

    suspend fun refreshProdProfileIfSignedIn(): StaffUser? = withContext(Dispatchers.IO) {
        if (BuildConfig.IS_DEMO) {
            _isSessionChecking.value = false
            return@withContext _currentStaffUser.value
        }
        val user = auth.currentUser
        if (user == null) {
            saveCachedUser(null)
            _currentStaffUser.value = null
            _isSessionChecking.value = false
            return@withContext null
        }
        return@withContext try {
            val profile = fetchOrBuildProdProfile(user.uid, user.email ?: "", user.phoneNumber ?: "", createPendingIfMissing = false)
            if (approvalGateError(profile) != null) {
                auth.signOut()
                saveCachedUser(null)
                _currentStaffUser.value = null
                _isSessionChecking.value = false
                return@withContext null
            }
            saveCachedUser(profile)
            _currentStaffUser.value = profile
            _isSessionChecking.value = false
            profile
        } catch (_: Exception) {
            val fallback = _currentStaffUser.value ?: loadCachedApprovedUser(user.uid)
            _currentStaffUser.value = fallback
            _isSessionChecking.value = false
            fallback
        }
    }

    private suspend fun fetchOrBuildProdProfile(
        uid: String,
        email: String,
        phone: String,
        createPendingIfMissing: Boolean = false
    ): StaffUser {
        val byUid = firestore.collection(Collections.USERS).document(uid).get().await()
        if (byUid.exists()) {
            genericRepo.deserializeDocument(byUid, StaffUser::class.java)?.let { return it.copy(id = uid) }
        }
        if (email.isNotBlank()) {
            val byEmail = firestore.collection(Collections.USERS).document(email).get().await()
            if (byEmail.exists()) {
                genericRepo.deserializeDocument(byEmail, StaffUser::class.java)?.let { return it.copy(id = uid) }
            }
            val queryEmail = firestore.collection(Collections.USERS)
                .whereEqualTo("email", email.trim().lowercase())
                .limit(1)
                .get()
                .await()
            queryEmail.documents.firstOrNull()?.let { doc ->
                genericRepo.deserializeDocument(doc, StaffUser::class.java)?.let { return it.copy(id = uid) }
            }
        }
        val existingUsers = firestore.collection(Collections.USERS).limit(1).get().await()
        if (existingUsers.isEmpty) {
            val firstOwner = StaffUser(
                id = uid,
                name = email.substringBefore("@").ifBlank { phone.ifBlank { "Store Owner" } },
                email = email,
                phone = phone,
                role = UserRole.OWNER,
                roleId = DefaultRoles.owner.id,
                branchId = "ALL",
                status = UserApprovalStatus.APPROVED,
                pinCode = "1234"
            )
            runCatching {
                firestore.collection(Collections.USERS).document(uid).set(firstOwner).await()
                firestore.collection(Collections.SHOP_CONFIG).document("default").set(ShopConfig()).await()
            }
            return firstOwner
        }
        val pendingProfile = StaffUser(
            id = uid,
            name = email.substringBefore("@").ifBlank { phone.ifBlank { "New Staff" } },
            email = email,
            phone = phone,
            role = UserRole.STAFF,
            roleId = DefaultRoles.seller.id,
            branchId = "",
            status = UserApprovalStatus.PENDING,
            pinCode = "1234"
        )
        if (createPendingIfMissing) {
            runCatching { firestore.collection(Collections.USERS).document(uid).set(pendingProfile).await() }
        }
        return pendingProfile
    }

    fun switchDemoRole(user: StaffUser) {
        if (BuildConfig.IS_DEMO) {
            _currentStaffUser.value = user
        }
    }

    fun logout() {
        if (!BuildConfig.IS_DEMO) {
            auth.signOut()
            saveCachedUser(null)
        }
        _isSessionChecking.value = false
        _currentStaffUser.value = null
    }
}
