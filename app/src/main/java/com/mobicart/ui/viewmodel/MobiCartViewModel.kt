package com.mobicart.ui.viewmodel

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.mobicart.BuildConfig
import com.mobicart.data.model.*
import com.mobicart.data.repository.AuthRepository
import com.mobicart.data.repository.ImeiLookupResult
import com.mobicart.data.repository.ImeiLookupService
import com.mobicart.data.repository.MobiCartRepository
import com.mobicart.data.repository.SessionSecurityManager
import com.mobicart.data.repository.StorageRepository
import kotlinx.coroutines.tasks.await
import com.mobicart.ui.navigation.Routes
import com.mobicart.util.BackupManager
import com.mobicart.util.CashifySyncEngine
import com.mobicart.util.Formatters
import com.mobicart.util.GeminiModelManager
import com.mobicart.util.ImageCompressor
import com.mobicart.util.NotificationHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

data class DashboardMetrics(
    val todayProfit: Double = 0.0,
    val todaySales: Double = 0.0,
    val todayPurchases: Double = 0.0,
    val todayPurchaseCount: Int = 0,
    val todaySoldCount: Int = 0,
    val todayCashCollection: Double = 0.0,
    val todayUpiCollection: Double = 0.0,
    val currentStockCount: Int = 0,
    val readyToSellCount: Int = 0,
    val notReadyCount: Int = 0,
    val inRepairCount: Int = 0,
    val pipelineRepairValue: Double = 0.0,
    val pipelineRepairCount: Int = 0,
    val inStockOver30DaysCount: Int = 0,
    val soldStockCount: Int = 0,
    val stockValuation: Double = 0.0,
    val lastSyncedAt: Long = System.currentTimeMillis(),
    val monthlyProfit: Double = 0.0,
    val monthlySales: Double = 0.0,
    val monthlyPurchases: Double = 0.0,
    val monthlySoldCount: Int = 0,
    val monthlyPurchaseCount: Int = 0,
    val monthlyCashCollection: Double = 0.0,
    val monthlyUpiCollection: Double = 0.0,
    val cumulativeSales: Double = 0.0,
    val cumulativeProfit: Double = 0.0,
    val cumulativeMarginPercent: Double = 0.0,
    val simCommissionMonth: Double = 0.0,
    val simSalesTotalMonth: Double = 0.0,
    val receivableDues: Double = 0.0,
    val payableDues: Double = 0.0
)

data class BranchMetricRow(
    val branchId: String,
    val branchName: String,
    val stockCount: Int,
    val salesTotal: Double,
    val profitTotal: Double
)

data class DailySeriesPoint(
    val label: String,
    val sales: Double,
    val profit: Double
)

@HiltViewModel
class MobiCartViewModel @Inject constructor(
    private val repo: MobiCartRepository,
    private val authRepo: AuthRepository,
    private val storageRepo: StorageRepository,
    private val imeiLookupService: ImeiLookupService,
    val securityManager: SessionSecurityManager,
    private val firestore: FirebaseFirestore,
    private val firebaseAuth: FirebaseAuth,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    // Single-device session & security state (100% Spark-free)
    private val _securityPolicy = MutableStateFlow(SecurityPolicyConfig())
    val securityPolicy: StateFlow<SecurityPolicyConfig> = _securityPolicy.asStateFlow()

    private val _userSessions = MutableStateFlow<List<UserSessionRecord>>(emptyList())
    val userSessions: StateFlow<List<UserSessionRecord>> = _userSessions.asStateFlow()

    private val _securityAuditLogs = MutableStateFlow<List<SecurityAuditEvent>>(emptyList())
    val securityAuditLogs: StateFlow<List<SecurityAuditEvent>> = _securityAuditLogs.asStateFlow()

    private val _currentSessionId = MutableStateFlow("")
    val currentSessionId: StateFlow<String> = _currentSessionId.asStateFlow()

    private val _isSessionVerified = MutableStateFlow(BuildConfig.IS_DEMO)
    val isSessionVerified: StateFlow<Boolean> = _isSessionVerified.asStateFlow()

    private val _pendingSessionConflict = MutableStateFlow<PendingSessionConflict?>(null)
    val pendingSessionConflict: StateFlow<PendingSessionConflict?> = _pendingSessionConflict.asStateFlow()

    private val _sessionEndedNotice = MutableStateFlow<Pair<String, String>?>(null)
    val sessionEndedNotice: StateFlow<Pair<String, String>?> = _sessionEndedNotice.asStateFlow()

    private var sessionProfileListener: ListenerRegistration? = null
    private var sessionsListListener: ListenerRegistration? = null
    private var auditListListener: ListenerRegistration? = null
    private var policyListener: ListenerRegistration? = null
    private var sessionAdmitted = BuildConfig.IS_DEMO
    private var loginInFlight = false

    val currentUser: StateFlow<StaffUser?> = authRepo.currentStaffUser
    val isSessionChecking: StateFlow<Boolean> = authRepo.isSessionChecking

    val roles: StateFlow<List<RoleDefinition>> = repo.rolesFlow
        .map { list ->
            if (list.isEmpty()) DefaultRoles.builtInList
            else list + DefaultRoles.builtInList.filter { def -> list.none { it.id == def.id } }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DefaultRoles.builtInList)

    val staffUsers: StateFlow<List<StaffUser>> = repo.usersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingUsers: StateFlow<List<StaffUser>> = staffUsers
        .map { list -> list.filter { it.isPending() }.sortedByDescending { it.createdAt } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingUserCount: StateFlow<Int> = pendingUsers
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val activeRole: StateFlow<RoleDefinition> = combine(currentUser, roles) { user, roleList ->
        DefaultRoles.resolveRoleForUser(user, roleList)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DefaultRoles.seller)

    val isSellerRole: StateFlow<Boolean> = activeRole.map { role ->
        role.id == DefaultRoles.seller.id || UserRole.isSeller(role.name)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val branches: StateFlow<List<Branch>> = repo.branchesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allDevices: StateFlow<List<PhoneDevice>> = repo.devicesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allTransactions: StateFlow<List<Transaction>> = repo.transactionsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allDealers: StateFlow<List<Dealer>> = repo.dealersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allLedgerEntries: StateFlow<List<LedgerEntry>> = repo.ledgerEntriesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allSimSales: StateFlow<List<SimSale>> = repo.simSalesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allPendingItems: StateFlow<List<PendingItem>> = repo.pendingItemsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allFollowUps: StateFlow<List<FollowUpReminder>> = repo.followUpsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allAppNotifications: StateFlow<List<AppNotification>> = repo.appNotificationsFlow
        .map { it.sortedByDescending { n -> n.createdAt } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val stockTransfers: StateFlow<List<StockTransfer>> = repo.stockTransfersFlow
        .map { it.sortedByDescending { t -> t.timestamp } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val stockAudits: StateFlow<List<StockAuditRecord>> = repo.stockAuditsFlow
        .map { it.sortedByDescending { a -> a.timestamp } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tacSpecs: StateFlow<List<TacSpec>> = repo.tacSpecsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cashifyRates: StateFlow<List<CashifyMarketRate>> = repo.cashifyRatesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val buybackQuotes: StateFlow<List<BuybackQuote>> = repo.buybackQuotesFlow
        .map { it.sortedByDescending { q -> q.createdAt } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val shopConfig: StateFlow<ShopConfig> = repo.shopConfigFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ShopConfig())

    private val _selectedBranchId = MutableStateFlow("ALL")
    val selectedBranchId: StateFlow<String> = _selectedBranchId.asStateFlow()

    val isBranchLocked: StateFlow<Boolean> = combine(currentUser, activeRole) { user, role ->
        user != null && !role.allowsAllBranches() && user.branchId != "ALL" && user.branchId.isNotBlank()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _isPinUnlocked = MutableStateFlow(false)
    val isPinUnlocked: StateFlow<Boolean> = _isPinUnlocked.asStateFlow()

    private val _buybackDraft = MutableStateFlow<TacSpec?>(null)
    val buybackDraft: StateFlow<TacSpec?> = _buybackDraft.asStateFlow()
    private val _buybackSuggestedOffer = MutableStateFlow<Double?>(null)
    val buybackSuggestedOffer: StateFlow<Double?> = _buybackSuggestedOffer.asStateFlow()
    private val _buybackFloorPrice = MutableStateFlow<Double?>(null)
    val buybackFloorPrice: StateFlow<Double?> = _buybackFloorPrice.asStateFlow()
    private val _buybackQuoteDraft = MutableStateFlow<BuybackQuote?>(null)
    val buybackQuoteDraft: StateFlow<BuybackQuote?> = _buybackQuoteDraft.asStateFlow()
    private val _buybackDiagnosticDraft = MutableStateFlow<DiagnosticReport?>(null)
    val buybackDiagnosticDraft: StateFlow<DiagnosticReport?> = _buybackDiagnosticDraft.asStateFlow()
    private val _isSyncingCashify = MutableStateFlow(false)
    val isSyncingCashify: StateFlow<Boolean> = _isSyncingCashify.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _aiResponse = MutableStateFlow<String?>(null)
    val aiResponse: StateFlow<String?> = _aiResponse.asStateFlow()
    private val _aiError = MutableStateFlow<String?>(null)
    val aiError: StateFlow<String?> = _aiError.asStateFlow()
    private val _isAiLoading = MutableStateFlow(false)
    val isAiLoading: StateFlow<Boolean> = _isAiLoading.asStateFlow()

    init {
        GeminiModelManager.init(appContext)
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            authRepo.refreshProdProfileIfSignedIn()
        }
        // Scheduled 6-hour background Cashify sync worker for cached SKU benchmarks
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            while (isActive) {
                delay(20_000L)
                if (currentUser.value != null && !isSellerRole.value) {
                    val catalog = (tacSpecs.value + TacCatalog.builtInSpecs).distinctBy { it.tac }.take(5)
                    val existing = cashifyRates.value
                    catalog.forEach { spec ->
                        val key = CashifySyncEngine.cacheKey(spec.brand, spec.model, spec.storage, DeviceGrade.A)
                        val cached = existing.firstOrNull { it.id == key }
                        if (cached == null || cached.isStale()) {
                            val synced = CashifySyncEngine.syncRate(
                                brand = spec.brand,
                                model = spec.model,
                                storage = spec.storage,
                                grade = DeviceGrade.A,
                                baseValue = spec.baseBuybackPrice,
                                existingCached = cached
                            )
                            if (synced.rateAmount > 0.0 || cached == null) {
                                repo.saveCashifyRate(synced)
                            }
                        }
                    }
                }
                delay(CashifySyncEngine.CACHE_TTL_MS)
            }
        }
        viewModelScope.launch {
            combine(currentUser, activeRole) { user, role -> user to role }.collect { (user, role) ->
                if (user != null) {
                    if (!role.allowsAllBranches() && user.branchId.isNotBlank() && user.branchId != "ALL") {
                        _selectedBranchId.value = user.branchId
                        if (UserRole.isSeller(role.name)) _isPinUnlocked.value = false
                    } else if (user.branchId.isNotBlank() && user.branchId != "ALL" && _selectedBranchId.value == "ALL") {
                        if (user.role == UserRole.ADMIN) {
                            _selectedBranchId.value = user.branchId
                        }
                    }
                }
            }
        }
        // Dual-channel push notification dispatcher for all users (in-app alerts + OS push tray)
        viewModelScope.launch {
            combine(repo.appNotificationsFlow, currentUser) { list, user -> list to user }
                .collect { (list, user) ->
                    if (user == null) return@collect
                    val cutoff = System.currentTimeMillis() - 86_400_000L
                    list.filter { it.createdAt >= cutoff && !it.readByUserIds.contains(user.id) }
                        .sortedBy { it.createdAt }
                        .forEach { n ->
                            val key = "notif-${n.id.ifBlank { "${n.createdAt}-${n.title.hashCode()}" }}"
                            NotificationHelper.showPushNotification(
                                context = appContext,
                                uniqueKey = key,
                                title = n.title.ifBlank { "MobiCart Alert" },
                                body = n.message.ifBlank { "New store activity" }
                            )
                        }
                }
        }
        viewModelScope.launch {
            combine(repo.followUpsFlow, currentUser) { list, user -> list to user }
                .collect { (list, user) ->
                    if (user == null) return@collect
                    val now = System.currentTimeMillis()
                    val windowEnd = now + 15 * 60_000L
                    val cutoff = now - 86_400_000L
                    list.filter { !it.completed && it.scheduledAt in cutoff..windowEnd }
                        .forEach { rem ->
                            NotificationHelper.showPushNotification(
                                context = appContext,
                                uniqueKey = "rem-${rem.id}-${rem.scheduledAt}",
                                title = "Reminder: ${rem.title}",
                                body = rem.notes.ifBlank { "Scheduled follow-up (${branchName(rem.branchId)})" }
                            )
                        }
                }
        }
        // Real-time single-device session revocation & security listeners (Spark-free)
        if (!BuildConfig.IS_DEMO) {
            viewModelScope.launch {
                currentUser.collect { user ->
                    detachSecurityListeners()
                    if (user == null) {
                        _currentSessionId.value = ""
                        _isSessionVerified.value = false
                        _pendingSessionConflict.value = null
                        _userSessions.value = emptyList()
                        _securityAuditLogs.value = emptyList()
                        sessionAdmitted = false
                        return@collect
                    }
                    attachSecurityListeners(user)
                }
            }
        }
    }

    private fun detachSecurityListeners() {
        sessionProfileListener?.remove(); sessionProfileListener = null
        sessionsListListener?.remove(); sessionsListListener = null
        auditListListener?.remove(); auditListListener = null
        policyListener?.remove(); policyListener = null
    }

    private fun attachSecurityListeners(user: StaffUser) {
        policyListener = firestore.collection(Collections.SECURITY_CONFIG)
            .document("policy")
            .addSnapshotListener { snap, _ ->
                runCatching { snap?.toObject(SecurityPolicyConfig::class.java)?.copy(id = snap.id) }.getOrNull()?.let { p ->
                    _securityPolicy.value = p.copy(singleDeviceEnabled = true, otpEnabled = false)
                }
            }

        val isSuper = UserRole.isSuperAdminOrOwner(user.role)
        val sessionsQuery = if (isSuper) {
            firestore.collection(Collections.USER_SESSIONS)
        } else {
            firestore.collection(Collections.USER_SESSIONS).whereEqualTo("userId", user.id)
        }
        sessionsListListener = sessionsQuery.addSnapshotListener { snap, _ ->
            if (snap != null) {
                _userSessions.value = snap.documents
                    .mapNotNull { runCatching { it.toObject(UserSessionRecord::class.java)?.copy(id = it.id) }.getOrNull() }
                    .sortedByDescending { it.loginAt }
            }
        }

        if (isSuper) {
            auditListListener = firestore.collection(Collections.SECURITY_AUDIT_LOGS)
                .addSnapshotListener { snap, _ ->
                    if (snap != null) {
                        _securityAuditLogs.value = snap.documents
                            .mapNotNull { runCatching { it.toObject(SecurityAuditEvent::class.java)?.copy(id = it.id) }.getOrNull() }
                            .sortedByDescending { it.timestamp }
                    }
                }
        }

        sessionProfileListener = firestore.collection(Collections.USERS)
            .document(user.id)
            .addSnapshotListener { snap, _ ->
                if (snap == null || !snap.exists() || loginInFlight) return@addSnapshotListener
                val live = runCatching { snap.toObject(StaffUser::class.java)?.copy(id = snap.id) }.getOrNull() ?: return@addSnapshotListener
                if (live.accountBlocked) {
                    securityManager.clearLocalSessionId(live.id)
                    sessionAdmitted = false
                    _isSessionVerified.value = false
                    _sessionEndedNotice.value = "Account Blocked" to (
                        live.blockedReason.ifBlank { "Your account has been blocked for security reasons. Contact the Super Admin." }
                        )
                    authRepo.logout()
                    return@addSnapshotListener
                }
                val localSid = securityManager.getLocalSessionId(live.id)
                val dual = securityManager.allowsDualDevice(live.role)
                val remoteSid = if (dual) securityManager.activeAndroidSessionId(live) else live.activeSessionId
                if (sessionAdmitted && localSid.isNotBlank() && remoteSid != localSid) {
                    securityManager.clearLocalSessionId(live.id)
                    sessionAdmitted = false
                    _isSessionVerified.value = false
                    _currentSessionId.value = ""
                    val reason = live.lastLogoutReason.lowercase()
                    _sessionEndedNotice.value = if (remoteSid.isNotBlank()) {
                        "Session Ended" to "Your account was signed in on another device. For security reasons, this session has been closed."
                    } else if (reason.contains("emergency")) {
                        "Session Ended" to "All active sessions were closed by the Super Admin. Please sign in again."
                    } else if (reason.contains("admin") || reason.contains("terminated")) {
                        "Session Ended" to "Your session was closed by an administrator. Please sign in again."
                    } else {
                        "Session Ended" to "For security reasons, this session has been closed. Please sign in again."
                    }
                    authRepo.logout()
                    return@addSnapshotListener
                }
                if (!sessionAdmitted && live.isApproved()) {
                    when {
                        localSid.isNotBlank() && remoteSid == localSid -> {
                            _currentSessionId.value = localSid
                            _isSessionVerified.value = true
                            sessionAdmitted = true
                        }
                        remoteSid.isNotBlank() && remoteSid != localSid -> {
                            _pendingSessionConflict.value = PendingSessionConflict(
                                uid = live.id,
                                user = live,
                                existingSessionId = remoteSid,
                                deviceLabel = (if (dual) live.activeAndroidSessionDevice else live.activeSessionDevice).ifBlank { live.activeSessionDevice.ifBlank { "Another Device" } },
                                lastActivityAt = (if (dual) live.activeAndroidSessionLastActivityAt else live.activeSessionLastActivityAt).takeIf { it > 0L } ?: System.currentTimeMillis(),
                                approxLocation = (if (dual) live.activeAndroidSessionLocation else live.activeSessionLocation),
                                dualDeviceAllowed = dual
                            )
                            _isSessionVerified.value = false
                        }
                        else -> {
                            viewModelScope.launch {
                                securityManager.createOrReplaceSession(live, branchName(live.branchId), _securityPolicy.value)
                                    .onSuccess { ses ->
                                        _currentSessionId.value = ses.id
                                        _isSessionVerified.value = true
                                        sessionAdmitted = true
                                    }
                            }
                        }
                    }
                }
            }
    }

    override fun onCleared() {
        detachSecurityListeners()
        super.onCleared()
    }

    // Permission Helpers
    fun hasPermission(module: AppModuleKey, action: PermissionAction): Boolean =
        activeRole.value.hasModulePermission(module, action)

    fun canViewFinancial(field: FinancialFieldPermission): Boolean =
        activeRole.value.allowsFinancial(field)

    fun canPerformCalendarAction(action: CalendarPermissionAction): Boolean =
        activeRole.value.calendarPermissions.allows(action)

    fun canAccessRoute(route: String): Boolean {
        val base = route.substringBefore("?")
        val role = activeRole.value
        return when (base) {
            Routes.DASHBOARD -> true
            Routes.BUY_PHONE -> role.hasModulePermission(AppModuleKey.BUY_PHONE, PermissionAction.VIEW)
            Routes.SELL_PHONE -> role.hasModulePermission(AppModuleKey.SELL_PHONE, PermissionAction.VIEW)
            Routes.SOLD -> role.hasModulePermission(AppModuleKey.TRANSACTION_HISTORY, PermissionAction.VIEW) ||
                role.hasModulePermission(AppModuleKey.SELL_PHONE, PermissionAction.VIEW) ||
                role.hasModulePermission(AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.VIEW)
            Routes.DEALER_BUY -> role.hasModulePermission(AppModuleKey.DEALER_BUY, PermissionAction.VIEW)
            Routes.READY_STOCK, Routes.OVERALL_STOCK, Routes.DEALER_GRADING, Routes.STOCK_AUDIT ->
                role.hasModulePermission(AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.VIEW)
            Routes.REPORTS -> role.hasModulePermission(AppModuleKey.DASHBOARD_ANALYTICS, PermissionAction.VIEW) && !isSellerRole.value
            Routes.SALES_HISTORY -> role.hasModulePermission(AppModuleKey.TRANSACTION_HISTORY, PermissionAction.VIEW)
            Routes.DEALERS_LEDGER -> role.hasModulePermission(AppModuleKey.DUES_MANAGEMENT, PermissionAction.VIEW) &&
                !role.name.equals(UserRole.CASHIER, ignoreCase = true)
            Routes.DUES -> role.hasModulePermission(AppModuleKey.DUES_MANAGEMENT, PermissionAction.VIEW) ||
                role.hasModulePermission(AppModuleKey.PARTIAL_DUE_PAYMENTS, PermissionAction.VIEW)
            Routes.KYC_MANAGEMENT -> role.hasModulePermission(AppModuleKey.KYC_REGISTER, PermissionAction.VIEW)
            Routes.BUYBACK_CALC -> role.hasModulePermission(AppModuleKey.BUY_BACK_GUESS, PermissionAction.VIEW)
            Routes.DIAGNOSTICS -> role.hasModulePermission(AppModuleKey.PHONE_CHECK, PermissionAction.VIEW)
            Routes.TOOLS_HUB -> !isSellerRole.value || role.hasModulePermission(AppModuleKey.PHONE_CHECK, PermissionAction.VIEW) ||
                role.hasModulePermission(AppModuleKey.BUY_BACK_GUESS, PermissionAction.VIEW)
            Routes.CALENDAR_FOLLOWUPS -> role.calendarPermissions.viewCalendar ||
                role.hasModulePermission(AppModuleKey.NOTIFICATIONS_FOLLOWUPS, PermissionAction.VIEW)
            Routes.ROLE_PERMISSIONS -> UserRole.isAdminOrOwner(role.name) && !isSellerRole.value
            Routes.SECURITY_SETTINGS -> UserRole.isSuperAdminOrOwner(role.name)
            Routes.MY_SHOP, Routes.CUSTOMERS, Routes.PENDING_ITEMS, Routes.SIM_SALE -> !isSellerRole.value
            else -> !isSellerRole.value
        }
    }

    suspend fun lookupImeiDetails(imei: String): ImeiLookupResult {
        return imeiLookupService.verifyAndLookup(imei, tacSpecs.value)
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun clearMessage() {
        _snackbarMessage.value = null
    }

    fun selectBranch(branchId: String) {
        val user = currentUser.value
        val role = activeRole.value
        if (user != null && !role.allowsAllBranches() && user.branchId != "ALL") {
            _selectedBranchId.value = user.branchId
            showMessage("Role restriction: locked to assigned branch.")
            return
        }
        _selectedBranchId.value = branchId
    }

    fun activeWriteBranchId(): String {
        val selected = _selectedBranchId.value
        if (selected != "ALL") return selected
        return branches.value.firstOrNull()?.id ?: "branch-kora"
    }

    fun branchName(branchId: String): String {
        if (branchId == "ALL") return "All Branches"
        return branches.value.firstOrNull { it.id == branchId }?.name ?: branchId
    }

    fun verifyPin(enteredPin: String): Boolean {
        if (isSellerRole.value) {
            showMessage("Restricted to Admin / Owner accounts.")
            return false
        }
        val configuredPin = shopConfig.value.staffPin.ifBlank { "1234" }
        val userPin = currentUser.value?.pinCode?.ifBlank { configuredPin } ?: configuredPin
        return if (enteredPin == configuredPin || enteredPin == userPin) {
            _isPinUnlocked.value = true
            true
        } else {
            false
        }
    }

    fun lockPin() {
        _isPinUnlocked.value = false
    }

    fun setBuybackHandoff(
        spec: TacSpec?,
        offer: Double?,
        floorPrice: Double? = null,
        quote: BuybackQuote? = null,
        diagnosticReport: DiagnosticReport? = null
    ) {
        _buybackDraft.value = spec
        _buybackSuggestedOffer.value = offer
        _buybackFloorPrice.value = floorPrice
        _buybackQuoteDraft.value = quote
        _buybackDiagnosticDraft.value = diagnosticReport
    }

    fun clearBuybackHandoff() {
        _buybackDraft.value = null
        _buybackSuggestedOffer.value = null
        _buybackFloorPrice.value = null
        _buybackQuoteDraft.value = null
        _buybackDiagnosticDraft.value = null
    }

    fun refreshCashifyRate(spec: TacSpec, grade: String, baseValue: Double) {
        viewModelScope.launch {
            _isSyncingCashify.value = true
            val key = CashifySyncEngine.cacheKey(spec.brand, spec.model, spec.storage, grade)
            val existing = cashifyRates.value.firstOrNull { it.id == key }
            val result = CashifySyncEngine.syncRate(
                brand = spec.brand,
                model = spec.model,
                storage = spec.storage,
                grade = grade,
                baseValue = baseValue,
                existingCached = existing
            )
            repo.saveCashifyRate(result)
            _isSyncingCashify.value = false
            if (result.sourceMode == CashifySourceMode.UNAVAILABLE || result.isStale()) {
                showMessage("Live Cashify rate stale/unavailable. Use Open Cashify In-App for live quote.")
            } else {
                showMessage("Cashify market rate synced (${Formatters.currency(result.rateAmount)})")
            }
        }
    }

    fun captureWebViewCashifyQuote(
        spec: TacSpec,
        imei: String,
        grade: String,
        checklist: BuybackDeductionChecklist,
        internalOffer: Double,
        adminFloor: Double,
        capturedAmount: Double,
        referenceUrl: String,
        onSaved: (BuybackQuote) -> Unit = {}
    ) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val key = CashifySyncEngine.cacheKey(spec.brand, spec.model, spec.storage, grade)
            val rate = CashifyMarketRate(
                id = key,
                skuId = CashifySyncEngine.normalizeSkuId(spec.brand, spec.model, spec.storage),
                brand = spec.brand,
                model = spec.model,
                storage = spec.storage,
                conditionGrade = grade,
                cashifySlug = CashifySyncEngine.normalizeCashifySlug(spec.brand, spec.model, spec.storage),
                rateAmount = capturedAmount,
                sourceMode = CashifySourceMode.MANUAL_WEBVIEW,
                fetchedAt = now,
                ttlExpiresAt = now + CashifySyncEngine.CACHE_TTL_MS,
                rawPayloadHash = CashifySyncEngine.sha256("webview:$key:${capturedAmount.toLong()}:$now"),
                quoteReferenceUrl = referenceUrl.ifBlank { CashifySyncEngine.CASHIFY_BASE_URL }
            )
            repo.saveCashifyRate(rate)

            val quote = BuybackQuote(
                branchId = activeWriteBranchId(),
                imei = imei,
                brand = spec.brand,
                model = spec.model,
                ram = spec.ram,
                storage = spec.storage,
                conditionGrade = grade,
                deductionChecklist = checklist,
                internalOfferAmount = internalOffer,
                internalPricingRuleId = "MK-RULE-${grade.uppercase().replace(" ", "")}-V1",
                adminFloorMinSellingPrice = adminFloor,
                cashifyRateAmount = capturedAmount,
                cashifySourceMode = CashifySourceMode.MANUAL_WEBVIEW,
                cashifySyncedAt = now,
                cashifySyncedAtIso = CashifySyncEngine.formatIsoTimestamp(now),
                cashifyQuoteReferenceUrl = rate.quoteReferenceUrl,
                selectedMode = CashifySourceMode.MANUAL_WEBVIEW,
                capturedByUserId = currentUser.value?.id.orEmpty(),
                createdAt = now
            )
            repo.saveBuybackQuote(quote, currentUser.value, activeRole.value)
                .onSuccess { id ->
                    val savedQuote = quote.copy(id = id)
                    showMessage("Captured Cashify quote: ${Formatters.currency(capturedAmount)}")
                    onSaved(savedQuote)
                }
                .onFailure {
                    showMessage("Quote audit save note: ${it.message}")
                    onSaved(quote)
                }
        }
    }

    fun saveBuybackQuoteAudit(quote: BuybackQuote, onSaved: (BuybackQuote) -> Unit = {}) {
        viewModelScope.launch {
            val prepared = quote.copy(
                branchId = quote.branchId.ifBlank { activeWriteBranchId() },
                capturedByUserId = currentUser.value?.id.orEmpty()
            )
            repo.saveBuybackQuote(prepared, currentUser.value, activeRole.value)
                .onSuccess { id -> onSaved(prepared.copy(id = id)) }
                .onFailure { onSaved(prepared) }
        }
    }

    // Branch-scoped flows
    val devices: StateFlow<List<PhoneDevice>> = combine(allDevices, selectedBranchId) { list, b ->
        if (b == "ALL") list else list.filter { it.branchId == b }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val readyToSellDevices: StateFlow<List<PhoneDevice>> = devices.map { list ->
        list.filter { it.status == DeviceStatus.IN_STOCK && (it.readyToSell || it.diagnosticPassed) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transactions: StateFlow<List<Transaction>> = combine(allTransactions, selectedBranchId) { list, b ->
        val filtered = if (b == "ALL") list else list.filter { it.branchId == b }
        filtered.sortedByDescending { it.timestamp }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dealers: StateFlow<List<Dealer>> = combine(allDealers, selectedBranchId) { list, b ->
        if (b == "ALL") list else list.filter { it.branchId == b || it.branchId.isBlank() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val ledgerEntries: StateFlow<List<LedgerEntry>> = combine(allLedgerEntries, selectedBranchId) { list, b ->
        val filtered = if (b == "ALL") list else list.filter { it.branchId == b }
        filtered.sortedByDescending { it.timestamp }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val simSales: StateFlow<List<SimSale>> = combine(allSimSales, selectedBranchId) { list, b ->
        val filtered = if (b == "ALL") list else list.filter { it.branchId == b }
        filtered.sortedByDescending { it.timestamp }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingItems: StateFlow<List<PendingItem>> = combine(allPendingItems, selectedBranchId) { list, b ->
        val filtered = if (b == "ALL") list else list.filter { it.branchId == b }
        filtered.sortedBy { it.resolved }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val followUps: StateFlow<List<FollowUpReminder>> = combine(allFollowUps, selectedBranchId) { list, b ->
        val filtered = if (b == "ALL") list else list.filter { it.branchId == b || it.branchId.isBlank() }
        filtered.sortedBy { it.scheduledAt }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val overdueFollowUpCount: StateFlow<Int> = followUps.map { list ->
        val now = System.currentTimeMillis()
        list.count { !it.completed && it.scheduledAt < now }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val activeReminders: StateFlow<List<FollowUpReminder>> = followUps
        .map { list -> list.filter { !it.completed }.sortedBy { it.scheduledAt } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeReminderCount: StateFlow<Int> = activeReminders
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val appNotifications: StateFlow<List<AppNotification>> = combine(allAppNotifications, selectedBranchId) { list, b ->
        val filtered = if (b == "ALL") list else list.filter { it.branchId == "ALL" || it.branchId == b || it.branchId.isBlank() }
        filtered.sortedByDescending { it.createdAt }.take(40)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val unreadAppNotifications: StateFlow<List<AppNotification>> = combine(appNotifications, currentUser) { list, user ->
        val uid = user?.id.orEmpty()
        if (uid.isBlank()) list else list.filter { !it.readByUserIds.contains(uid) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customers: StateFlow<List<CustomerSummary>> = combine(devices, ledgerEntries) { devList, ledList ->
        val map = linkedMapOf<String, CustomerSummary>()
        devList.forEach { d ->
            if (d.customerName.isNotBlank()) {
                val key = d.customerPhone.ifBlank { d.customerName }.trim()
                val prev = map[key]
                map[key] = CustomerSummary(
                    name = d.customerName,
                    phone = d.customerPhone,
                    address = d.customerAddress.ifBlank { prev?.address.orEmpty() },
                    devicesSoldToCount = prev?.devicesSoldToCount ?: 0,
                    devicesBoughtFromCount = (prev?.devicesBoughtFromCount ?: 0) + 1,
                    totalSpend = prev?.totalSpend ?: 0.0,
                    pendingDue = prev?.pendingDue ?: 0.0
                )
            }
            if (d.soldToCustomerName.isNotBlank()) {
                val key = d.soldToCustomerPhone.ifBlank { d.soldToCustomerName }.trim()
                val prev = map[key]
                map[key] = CustomerSummary(
                    name = d.soldToCustomerName,
                    phone = d.soldToCustomerPhone,
                    address = prev?.address.orEmpty(),
                    devicesSoldToCount = (prev?.devicesSoldToCount ?: 0) + 1,
                    devicesBoughtFromCount = prev?.devicesBoughtFromCount ?: 0,
                    totalSpend = (prev?.totalSpend ?: 0.0) + (d.soldPrice - d.discount).coerceAtLeast(0.0),
                    pendingDue = prev?.pendingDue ?: 0.0
                )
            }
        }
        ledList.filter { !it.settled && it.partyType == "Customer" }.forEach { led ->
            val key = led.partyPhone.ifBlank { led.partyName }.trim()
            val prev = map[key]
            if (prev != null) {
                map[key] = prev.copy(pendingDue = prev.pendingDue + led.amount)
            } else {
                map[key] = CustomerSummary(led.partyName, led.partyPhone, "", 0, 0, 0.0, led.amount)
            }
        }
        map.values.sortedByDescending { it.totalSpend + it.pendingDue }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dashboardMetrics: StateFlow<DashboardMetrics> = combine(
        devices,
        transactions,
        simSales,
        ledgerEntries
    ) { devList, txnList, simList, ledList ->
        val startOfToday = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val startOfMonth = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val todaySalesTxns = txnList.filter { it.type == TransactionType.PHONE_SALE && it.timestamp >= startOfToday }
        val todayBuyTxns = txnList.filter {
            (it.type == TransactionType.CUSTOMER_BUY || it.type == TransactionType.DEALER_BUY) && it.timestamp >= startOfToday
        }
        val todaySims = simList.filter { it.timestamp >= startOfToday }

        val monthSalesTxns = txnList.filter { it.type == TransactionType.PHONE_SALE && it.timestamp >= startOfMonth }
        val monthBuyTxns = txnList.filter {
            (it.type == TransactionType.CUSTOMER_BUY || it.type == TransactionType.DEALER_BUY) && it.timestamp >= startOfMonth
        }
        val monthSims = simList.filter { it.timestamp >= startOfMonth }

        fun cashOf(t: Transaction): Double = when {
            t.cashAmount > 0.0 -> t.cashAmount
            t.paymentMode == PaymentMode.CASH -> t.paidAmount
            else -> 0.0
        }
        fun upiOf(t: Transaction): Double = when {
            t.upiAmount > 0.0 -> t.upiAmount
            t.paymentMode == PaymentMode.UPI -> t.paidAmount
            else -> 0.0
        }

        val now = System.currentTimeMillis()
        val thirtyDaysAgo = now - 30L * 86_400_000L
        val activeStock = devList.filter { it.status != DeviceStatus.SOLD }
        val ready = devList.filter { it.status == DeviceStatus.IN_STOCK && (it.readyToSell || it.diagnosticPassed) }
        val repair = devList.filter { it.status == DeviceStatus.IN_REPAIR }
        // Pipeline value = physical stock undergoing repair/refurb or awaiting parts (not ready for sale),
        // completely separate from customer/dealer pending receivables.
        val repairPipelineDevices = activeStock.filter {
            it.status == DeviceStatus.IN_REPAIR || (!it.readyToSell && !it.diagnosticPassed)
        }
        val aging30Plus = activeStock.count { it.purchasedAt > 0L && it.purchasedAt <= thirtyDaysAgo }
        val sold = devList.filter { it.status == DeviceStatus.SOLD }

        val allSalesTxns = txnList.filter { it.type == TransactionType.PHONE_SALE }
        val cumulativeSalesVal = allSalesTxns.sumOf { it.amount } + simList.sumOf { it.saleAmount }
        val cumulativeProfitVal = allSalesTxns.sumOf { it.profit } + simList.sumOf { it.commission }
        val cumulativeMarginPct = if (cumulativeSalesVal > 0.0) (cumulativeProfitVal / cumulativeSalesVal) * 100.0 else 0.0

        val receivables = ledList.filter {
            !it.settled && it.amount > 0.0 && it.partyType == "Customer" && it.entryType == "Credit"
        }.sumOf { it.amount }
        val payables = ledList.filter {
            !it.settled && it.partyType != "Customer" && it.entryType == "Credit"
        }.sumOf { it.amount }

        DashboardMetrics(
            todayProfit = todaySalesTxns.sumOf { it.profit } + todaySims.sumOf { it.commission },
            todaySales = todaySalesTxns.sumOf { it.amount } + todaySims.sumOf { it.saleAmount },
            todayPurchases = todayBuyTxns.sumOf { it.amount },
            todayPurchaseCount = todayBuyTxns.sumOf { it.itemCount.coerceAtLeast(1) },
            todaySoldCount = todaySalesTxns.sumOf { it.itemCount.coerceAtLeast(1) },
            todayCashCollection = todaySalesTxns.sumOf(::cashOf) + todaySims.filter { it.paymentMode == PaymentMode.CASH }.sumOf { it.saleAmount },
            todayUpiCollection = todaySalesTxns.sumOf(::upiOf) + todaySims.filter { it.paymentMode == PaymentMode.UPI }.sumOf { it.saleAmount },
            currentStockCount = activeStock.size,
            readyToSellCount = ready.size,
            notReadyCount = (activeStock.size - ready.size).coerceAtLeast(0),
            inRepairCount = repair.size,
            pipelineRepairValue = repairPipelineDevices.sumOf { it.totalCost() },
            pipelineRepairCount = repairPipelineDevices.size,
            inStockOver30DaysCount = aging30Plus,
            soldStockCount = sold.size,
            stockValuation = activeStock.sumOf { it.totalCost() },
            lastSyncedAt = now,
            monthlyProfit = monthSalesTxns.sumOf { it.profit } + monthSims.sumOf { it.commission },
            monthlySales = monthSalesTxns.sumOf { it.amount } + monthSims.sumOf { it.saleAmount },
            monthlyPurchases = monthBuyTxns.sumOf { it.amount },
            monthlySoldCount = monthSalesTxns.sumOf { it.itemCount.coerceAtLeast(1) },
            monthlyPurchaseCount = monthBuyTxns.sumOf { it.itemCount.coerceAtLeast(1) },
            monthlyCashCollection = monthSalesTxns.sumOf(::cashOf) + monthSims.filter { it.paymentMode == PaymentMode.CASH }.sumOf { it.saleAmount },
            monthlyUpiCollection = monthSalesTxns.sumOf(::upiOf) + monthSims.filter { it.paymentMode == PaymentMode.UPI }.sumOf { it.saleAmount },
            cumulativeSales = cumulativeSalesVal,
            cumulativeProfit = cumulativeProfitVal,
            cumulativeMarginPercent = cumulativeMarginPct,
            simCommissionMonth = monthSims.sumOf { it.commission },
            simSalesTotalMonth = monthSims.sumOf { it.saleAmount },
            receivableDues = receivables,
            payableDues = payables
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DashboardMetrics())

    val branchComparison: StateFlow<List<BranchMetricRow>> = combine(
        branches,
        allDevices,
        allTransactions
    ) { branchList, devList, txnList ->
        branchList.map { b ->
            val bDevs = devList.filter { it.branchId == b.id && it.status != DeviceStatus.SOLD }
            val bSales = txnList.filter { it.branchId == b.id && it.type == TransactionType.PHONE_SALE }
            BranchMetricRow(
                branchId = b.id,
                branchName = b.name,
                stockCount = bDevs.size,
                salesTotal = bSales.sumOf { it.amount },
                profitTotal = bSales.sumOf { it.profit }
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val weeklySeries: StateFlow<List<DailySeriesPoint>> = transactions.map { txnList ->
        val dayMillis = 86_400_000L
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val todayStart = cal.timeInMillis
        (6 downTo 0).map { offset ->
            val start = todayStart - offset * dayMillis
            val end = start + dayMillis
            val dayTxns = txnList.filter { it.type == TransactionType.PHONE_SALE && it.timestamp in start until end }
            val label = if (offset == 0) "Today" else Formatters.date(start).take(6)
            DailySeriesPoint(label, dayTxns.sumOf { it.amount }, dayTxns.sumOf { it.profit })
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Auth actions (Password-only + single-device session enforcement)
    fun login(email: String, pass: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            val clean = email.trim().lowercase()
            val lockMs = securityManager.getLockoutRemainingMs(clean)
            if (!BuildConfig.IS_DEMO && lockMs > 0L) {
                val mins = ((lockMs + 59_999L) / 60_000L).coerceAtLeast(1L)
                onError("Too many failed login attempts. Try again in $mins minute(s).")
                return@launch
            }
            _sessionEndedNotice.value = null
            loginInFlight = true
            try {
                authRepo.login(clean, pass)
                    .onSuccess { profile ->
                        securityManager.clearFailedAttempts(clean)
                        if (BuildConfig.IS_DEMO) {
                            _isSessionVerified.value = true
                            sessionAdmitted = true
                            onSuccess()
                            return@onSuccess
                        }
                        val localSid = securityManager.getLocalSessionId(profile.id)
                        val dual = securityManager.allowsDualDevice(profile.role)
                        val remoteSid = if (dual) securityManager.activeAndroidSessionId(profile) else profile.activeSessionId
                        val expired = profile.sessionExpiresAt > 0L && System.currentTimeMillis() >= profile.sessionExpiresAt
                        if (_securityPolicy.value.singleDeviceEnabled && remoteSid.isNotBlank() && remoteSid != localSid && !expired) {
                            _pendingSessionConflict.value = PendingSessionConflict(
                                uid = profile.id,
                                user = profile,
                                existingSessionId = remoteSid,
                                deviceLabel = (if (dual) profile.activeAndroidSessionDevice else profile.activeSessionDevice).ifBlank { profile.activeSessionDevice.ifBlank { "Another Device" } },
                                lastActivityAt = (if (dual) profile.activeAndroidSessionLastActivityAt else profile.activeSessionLastActivityAt).takeIf { it > 0L } ?: System.currentTimeMillis(),
                                approxLocation = (if (dual) profile.activeAndroidSessionLocation else profile.activeSessionLocation),
                                dualDeviceAllowed = dual
                            )
                            _isSessionVerified.value = false
                            onError("")
                        } else {
                            securityManager.createOrReplaceSession(profile, branchName(profile.branchId), _securityPolicy.value)
                                .onSuccess { ses ->
                                    _currentSessionId.value = ses.id
                                    _isSessionVerified.value = true
                                    sessionAdmitted = true
                                    onSuccess()
                                }
                                .onFailure { onError(it.message ?: "Failed to initialize session.") }
                        }
                    }
                    .onFailure {
                        if (!BuildConfig.IS_DEMO) {
                            val lockedMs = securityManager.recordFailedAttempt(clean, _securityPolicy.value)
                            val lockNote = if (lockedMs > 0L) {
                                " Account temporarily locked for ${((lockedMs + 59_999L) / 60_000L)} minute(s)."
                            } else ""
                            onError((it.message ?: "Invalid email or password.") + lockNote)
                        } else {
                            onError(it.message ?: "Invalid email or password.")
                        }
                    }
            } finally {
                loginInFlight = false
            }
        }
    }

    fun confirmReplaceSession(onSuccess: () -> Unit, onError: (String) -> Unit) {
        val conflict = _pendingSessionConflict.value ?: return
        viewModelScope.launch {
            securityManager.createOrReplaceSession(
                user = conflict.user,
                branchName = branchName(conflict.user.branchId),
                policy = _securityPolicy.value,
                replaceExistingSessionId = conflict.existingSessionId
            ).onSuccess { ses ->
                _pendingSessionConflict.value = null
                _currentSessionId.value = ses.id
                _isSessionVerified.value = true
                sessionAdmitted = true
                showMessage("Previous device session closed. You are now signed in.")
                onSuccess()
            }.onFailure { onError(it.message ?: "Could not replace active session.") }
        }
    }

    fun cancelPendingSessionConflict() {
        _pendingSessionConflict.value = null
        _isSessionVerified.value = false
        sessionAdmitted = false
        authRepo.logout()
    }

    fun dismissSessionEndedNotice() {
        _sessionEndedNotice.value = null
    }

    fun logoutAllDevices(targetUser: StaffUser? = null) {
        val actor = currentUser.value ?: return
        val target = targetUser ?: actor
        val isSelf = target.id == actor.id
        if (!isSelf && !UserRole.isSuperAdminOrOwner(actor.role)) {
            showMessage("Only Super Admin can terminate other users' sessions.")
            return
        }
        viewModelScope.launch {
            val status = if (isSelf) SessionStatus.LOGGED_OUT else SessionStatus.TERMINATED_BY_ADMIN
            val reason = if (isSelf) "Logged out from all devices by user" else "Terminated by admin (${actor.name})"
            if (!BuildConfig.IS_DEMO) {
                securityManager.revokeAllSessionsForUser(target, status, reason)
                securityManager.appendAuditEvent(
                    eventType = if (isSelf) "Logout All Devices" else "Admin Force Logout",
                    user = target,
                    actor = actor,
                    details = "$reason."
                )
            }
            if (isSelf) {
                securityManager.clearLocalSessionId(target.id)
                sessionAdmitted = false
                _isSessionVerified.value = false
                _currentSessionId.value = ""
                _sessionEndedNotice.value = "Logged Out" to "All active sessions associated with your account have been closed."
                authRepo.logout()
            } else {
                showMessage("Force logged out ${target.name}.")
            }
        }
    }

    fun terminateSpecificSession(session: UserSessionRecord) {
        val actor = currentUser.value ?: return
        val isSelf = session.userId == actor.id
        if (!isSelf && !UserRole.isSuperAdminOrOwner(actor.role)) {
            showMessage("Only Super Admin can terminate other users' sessions.")
            return
        }
        viewModelScope.launch {
            if (!BuildConfig.IS_DEMO) {
                val status = if (isSelf) SessionStatus.LOGGED_OUT else SessionStatus.TERMINATED_BY_ADMIN
                val reason = if (isSelf) "Session closed by user" else "Terminated by admin (${actor.name})"
                securityManager.terminateSession(session.userId, session.id, status, reason)
                securityManager.appendAuditEvent(
                    eventType = if (isSelf) "User Logout" else "Admin Force Logout",
                    actor = actor,
                    sessionId = session.id,
                    details = "$reason (${session.deviceLabel})."
                )
            }
            if (isSelf && session.id == _currentSessionId.value) {
                logout()
            } else {
                showMessage("Session terminated.")
            }
        }
    }

    fun setUserBlockedStatus(targetUser: StaffUser, blocked: Boolean, reason: String = "") {
        val actor = currentUser.value ?: return
        if (!UserRole.isSuperAdminOrOwner(actor.role)) {
            showMessage("Only Super Admin can block or restore user accounts.")
            return
        }
        if (blocked && targetUser.id == actor.id) {
            showMessage("You cannot block your own Super Admin account.")
            return
        }
        viewModelScope.launch {
            if (!BuildConfig.IS_DEMO) {
                if (blocked) {
                    securityManager.revokeAllSessionsForUser(
                        targetUser,
                        SessionStatus.BLOCKED,
                        reason.ifBlank { "Account blocked by Super Admin" }
                    )
                }
                runCatching {
                    firestore.collection(Collections.USERS).document(targetUser.id).update(
                        mapOf(
                            "accountBlocked" to blocked,
                            "blockedReason" to if (blocked) reason.ifBlank { "Blocked by Super Admin" } else "",
                            "blockedAt" to if (blocked) System.currentTimeMillis() else 0L,
                            "blockedBy" to if (blocked) actor.name else "",
                            "status" to if (blocked) UserApprovalStatus.DISABLED else UserApprovalStatus.APPROVED
                        )
                    ).await()
                }
                securityManager.appendAuditEvent(
                    eventType = if (blocked) "Account Blocked" else "Account Unblocked",
                    user = targetUser,
                    actor = actor,
                    details = if (blocked) "Blocked. Reason: ${reason.ifBlank { "None" }}" else "Access restored."
                )
            }
            showMessage(if (blocked) "${targetUser.name} blocked." else "${targetUser.name} restored.")
        }
    }

    fun emergencyLogoutAllUsers(adminPassword: String, onDone: () -> Unit, onError: (String) -> Unit) {
        val actor = currentUser.value ?: return onError("Not signed in.")
        if (!UserRole.isSuperAdminOrOwner(actor.role)) return onError("Only Super Admin can execute emergency logout.")
        val fbUser = firebaseAuth.currentUser
        if (!BuildConfig.IS_DEMO && (fbUser == null || fbUser.email.isNullOrBlank())) {
            return onError("Authentication session missing.")
        }
        viewModelScope.launch {
            runCatching {
                if (!BuildConfig.IS_DEMO && fbUser != null) {
                    val cred = EmailAuthProvider.getCredential(fbUser.email!!, adminPassword)
                    fbUser.reauthenticate(cred).await()
                    staffUsers.value.forEach { u ->
                        securityManager.revokeAllSessionsForUser(
                            u,
                            SessionStatus.TERMINATED_BY_ADMIN,
                            "Emergency Logout All Users by ${actor.name}"
                        )
                    }
                    securityManager.appendAuditEvent(
                        eventType = "Emergency Logout All",
                        actor = actor,
                        details = "Closed active sessions across all branches (${staffUsers.value.size} users)."
                    )
                }
                securityManager.clearLocalSessionId(actor.id)
                sessionAdmitted = false
                _isSessionVerified.value = false
                _currentSessionId.value = ""
                _sessionEndedNotice.value = "Emergency Logout Executed" to "All active sessions across all branches were closed."
                authRepo.logout()
            }.onSuccess { onDone() }.onFailure { onError(it.message ?: "Verification failed.") }
        }
    }

    fun changeOwnPassword(currentPassword: String, newPassword: String, onDone: () -> Unit, onError: (String) -> Unit) {
        val actor = currentUser.value ?: return onError("Not signed in.")
        val check = securityManager.validateStrongPassword(newPassword, _securityPolicy.value)
        if (!check.valid) return onError("Weak password: ${check.errors.joinToString(", ")}")
        val fbUser = firebaseAuth.currentUser
        if (BuildConfig.IS_DEMO) {
            showMessage("Password updated (Demo mode).")
            onDone()
            return
        }
        if (fbUser == null || fbUser.email.isNullOrBlank()) return onError("Authentication session missing.")
        viewModelScope.launch {
            runCatching {
                val cred = EmailAuthProvider.getCredential(fbUser.email!!, currentPassword)
                fbUser.reauthenticate(cred).await()
                fbUser.updatePassword(newPassword).await()
                securityManager.revokeAllSessionsForUser(actor, SessionStatus.LOGGED_OUT, "Password changed")
                securityManager.appendAuditEvent(
                    eventType = "Password Changed",
                    user = actor,
                    actor = actor,
                    details = "Password updated and active sessions revoked."
                )
                securityManager.clearLocalSessionId(actor.id)
                sessionAdmitted = false
                _isSessionVerified.value = false
                _currentSessionId.value = ""
                _sessionEndedNotice.value = "Password Updated" to "Please sign in with your new password."
                authRepo.logout()
            }.onSuccess { onDone() }.onFailure { onError(it.message ?: "Could not update password.") }
        }
    }

    fun saveSecurityPolicy(policy: SecurityPolicyConfig) {
        val actor = currentUser.value ?: return
        if (!UserRole.isSuperAdminOrOwner(actor.role)) {
            showMessage("Only Super Admin can update security settings.")
            return
        }
        viewModelScope.launch {
            securityManager.saveSecurityPolicy(policy, actor)
                .onSuccess { showMessage("Security policy saved.") }
                .onFailure { showMessage("Save failed: ${it.message}") }
        }
    }

    fun register(
        name: String,
        email: String,
        phone: String,
        pass: String,
        requestedRole: String = UserRole.STAFF,
        onSuccess: (StaffUser) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            authRepo.register(name, email, phone, pass, requestedRole)
                .onSuccess { created ->
                    if (created.isPending()) {
                        showMessage("Signup submitted! Waiting for Admin approval.")
                    }
                    onSuccess(created)
                }
                .onFailure { onError(it.message ?: "Registration failed") }
        }
    }

    fun sendPasswordReset(email: String) {
        viewModelScope.launch {
            authRepo.sendPasswordReset(email)
                .onSuccess { showMessage("Password reset email sent (if account exists).") }
                .onFailure { showMessage("Reset error: ${it.message}") }
        }
    }

    fun sendMobileOtp(
        phone: String,
        activity: Activity?,
        onCodeSent: (String) -> Unit,
        onAutoVerified: () -> Unit,
        onError: (String) -> Unit
    ) {
        authRepo.sendMobileOtp(phone, activity, onCodeSent, { onAutoVerified() }, onError)
    }

    fun verifyMobileOtp(phone: String, otp: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            authRepo.verifyMobileOtp(phone, otp)
                .onSuccess { onSuccess() }
                .onFailure { onError(it.message ?: "OTP verification failed") }
        }
    }

    fun switchDemoRole(user: StaffUser) {
        authRepo.switchDemoRole(user)
        _isPinUnlocked.value = false
        val resolved = DefaultRoles.resolveRoleForUser(user, roles.value)
        if (!resolved.allowsAllBranches() && user.branchId != "ALL") {
            _selectedBranchId.value = user.branchId
        } else {
            _selectedBranchId.value = "ALL"
        }
        showMessage("Switched session to ${user.name}")
    }

    fun logout() {
        val user = currentUser.value
        val sid = _currentSessionId.value
        _isPinUnlocked.value = false
        sessionAdmitted = false
        _isSessionVerified.value = false
        _currentSessionId.value = ""
        if (!BuildConfig.IS_DEMO && user != null) {
            securityManager.clearLocalSessionId(user.id)
            viewModelScope.launch {
                securityManager.terminateSession(user.id, sid, SessionStatus.LOGGED_OUT, "User logged out")
                securityManager.appendAuditEvent(
                    eventType = "User Logout",
                    user = user,
                    actor = user,
                    sessionId = sid,
                    details = "User signed out on Android."
                )
            }
        }
        authRepo.logout()
    }

    suspend fun compressAndUploadImage(uri: Uri, folder: String, prefix: String): Result<String> {
        val compressed = ImageCompressor.compressUriToJpegBytes(appContext, uri)
            .getOrElse { return Result.failure(it) }
        return storageRepo.uploadCompressedImage(compressed, folder, prefix)
    }

    suspend fun saveSignatureBitmap(bitmap: Bitmap, imei: String): Result<String> {
        val compressed = ImageCompressor.compressBitmapToTarget(bitmap)
        return storageRepo.uploadCompressedImage(compressed, "signatures", imei.ifBlank { "sig" })
    }

    suspend fun uploadDocumentUri(uri: Uri, folder: String, prefix: String): Result<String> {
        val mime = appContext.contentResolver.getType(uri).orEmpty()
        if (mime.startsWith("image/", ignoreCase = true)) {
            return compressAndUploadImage(uri, folder, prefix)
        }
        val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return Result.failure(IllegalStateException("Unable to read selected file"))
        var displayName = prefix
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = cursor.getString(idx)
                    if (!name.isNullOrBlank()) displayName = name
                }
            }
        }
        return storageRepo.uploadFileBytes(bytes, folder, displayName, mime.ifBlank { "application/octet-stream" })
    }

    fun uploadAndAttachShapathPdf(deviceId: String, uri: Uri) {
        viewModelScope.launch {
            val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@launch
            storageRepo.uploadFileBytes(bytes, "shapath_patra", "Shapath_$deviceId.pdf", "application/pdf")
                .onSuccess { url -> repo.attachShapathPdfUrl(deviceId, url) }
        }
    }

    fun uploadAndAttachSaleInvoicePdf(txnId: String, deviceIds: List<String>, invoiceNo: String, uri: Uri) {
        viewModelScope.launch {
            val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@launch
            val safeInv = invoiceNo.replace("/", "_").ifBlank { txnId }
            storageRepo.uploadFileBytes(bytes, "invoices", "$safeInv.pdf", "application/pdf")
                .onSuccess { url -> repo.attachSaleInvoicePdfUrl(txnId, deviceIds, url) }
        }
    }

    fun checkPurchasePlanAllowance(): String? {
        val cfg = shopConfig.value
        if (cfg.subscriptionPlan == SubscriptionPlan.BASIC && dashboardMetrics.value.monthlyPurchaseCount >= 45) {
            return "Basic Plan limit reached (45 purchases/month). Upgrade to Pro in My Shop."
        }
        return null
    }

    fun findActiveDuplicateByImei(imei: String): PhoneDevice? {
        val clean = imei.filter { it.isDigit() }
        if (clean.length < 8) return null
        return allDevices.value.firstOrNull { it.imei == clean && it.status != DeviceStatus.SOLD }
    }

    fun submitCustomerPurchase(
        device: PhoneDevice,
        followUpAt: Long? = null,
        followUpNote: String = "",
        reminders: List<BuySellReminderDraft> = emptyList(),
        onDone: (PhoneDevice) -> Unit
    ) {
        checkPurchasePlanAllowance()?.let { msg ->
            showMessage(msg)
            return
        }
        viewModelScope.launch {
            val targetBranch = if (device.branchId.isBlank() || device.branchId == "ALL") activeWriteBranchId() else device.branchId
            val prepared = device.copy(branchId = targetBranch)
            val res = repo.buyPhoneFromCustomer(prepared, currentUser.value, activeRole.value)
            res.onSuccess { id ->
                clearBuybackHandoff()
                val drafts = buildList {
                    addAll(reminders)
                    if (followUpAt != null) {
                        add(
                            BuySellReminderDraft(
                                category = ReminderCategory.FOLLOW_UP,
                                scheduledAt = followUpAt,
                                notes = followUpNote.ifBlank { "Purchase follow-up / KYC check" }
                            )
                        )
                    }
                }
                drafts.forEach { draft ->
                    val prefix = when (draft.category) {
                        ReminderCategory.MISSING_ACCESSORY_COLLECT -> "Collect Accessories"
                        ReminderCategory.PARTIAL_PAYMENT -> "Partial Pay Balance"
                        else -> "Follow-up"
                    }
                    repo.saveFollowUp(
                        FollowUpReminder(
                            branchId = targetBranch,
                            module = "Buy Phone",
                            category = draft.category,
                            title = "$prefix: ${prepared.displayTitle()} (${prepared.customerName})",
                            partyName = prepared.customerName,
                            partyPhone = prepared.customerPhone,
                            imei = prepared.imei,
                            referenceId = id,
                            scheduledAt = draft.scheduledAt,
                            notes = draft.notes,
                            createdBy = currentUser.value?.name.orEmpty()
                        ),
                        currentUser.value,
                        activeRole.value
                    )
                }
                notifyAllUsers(
                    branchId = targetBranch,
                    title = "New Purchase: ${prepared.displayTitle()}",
                    message = "${currentUser.value?.name ?: "Staff"} bought ${prepared.displayTitle()} (${prepared.imei.takeLast(6)}) at ${branchName(targetBranch)}.",
                    type = "BUY",
                    referenceId = id
                )
                showMessage("Device purchased & added to ${branchName(targetBranch)}")
                onDone(prepared.copy(id = id))
            }.onFailure {
                showMessage(it.message ?: "Purchase failed")
            }
        }
    }

    fun submitDealerBulkBuy(
        dealer: Dealer,
        devices: List<PhoneDevice>,
        paidNow: Double,
        paymentMode: String,
        dueDays: Int,
        transactionDate: Long = System.currentTimeMillis(),
        followUpAt: Long? = null,
        onDone: (String) -> Unit
    ) {
        checkPurchasePlanAllowance()?.let { msg ->
            showMessage(msg)
            return
        }
        viewModelScope.launch {
            val dueDate = transactionDate + dueDays * 86_400_000L
            val branchId = activeWriteBranchId()
            val res = repo.bulkDealerBuy(
                dealer = dealer,
                branchId = branchId,
                devices = devices,
                paidNow = paidNow,
                paymentMode = paymentMode,
                dueDate = dueDate,
                transactionDate = transactionDate,
                actor = currentUser.value,
                actorRole = activeRole.value
            )
            res.onSuccess { batchNo ->
                if (followUpAt != null && canPerformCalendarAction(CalendarPermissionAction.CREATE_REMINDER)) {
                    repo.saveFollowUp(
                        FollowUpReminder(
                            branchId = branchId,
                            module = "Dealer Buy",
                            title = "Dealer follow-up: ${dealer.shopName} ($batchNo)",
                            partyName = dealer.shopName,
                            partyPhone = dealer.phone,
                            referenceId = dealer.id,
                            scheduledAt = followUpAt,
                            notes = "Batch $batchNo (${devices.size} units)",
                            createdBy = currentUser.value?.name.orEmpty()
                        ),
                        currentUser.value,
                        activeRole.value
                    )
                }
                notifyAllUsers(
                    branchId = branchId,
                    title = "Dealer Buy: ${devices.size} Units ($batchNo)",
                    message = "${dealer.shopName} lot added to ${branchName(branchId)} by ${currentUser.value?.name ?: "Staff"}.",
                    type = "BUY",
                    referenceId = batchNo
                )
                showMessage("Added ${devices.size} phones ($batchNo) to ${branchName(branchId)}")
                onDone(batchNo)
            }.onFailure {
                showMessage("Dealer bulk buy failed: ${it.message}")
            }
        }
    }

    fun sellDevice(
        device: PhoneDevice,
        customerName: String,
        customerPhone: String,
        sellingPrice: Double,
        discount: Double,
        paidAmount: Double,
        cashAmount: Double,
        upiAmount: Double,
        paymentMode: String,
        dueDays: Int,
        warrantyDays: Int,
        gstNumber: String,
        sellingDate: Long = System.currentTimeMillis(),
        saleChannel: String = "Customer",
        soldToDealerId: String = "",
        salePhotoUrls: List<String> = emptyList(),
        saleDocumentUrls: List<String> = emptyList(),
        followUpAt: Long? = null,
        reminders: List<BuySellReminderDraft> = emptyList(),
        onSold: (Transaction) -> Unit
    ) {
        viewModelScope.launch {
            val dueDate = sellingDate + dueDays * 86_400_000L
            val res = repo.sellPhone(
                device = device,
                customerName = customerName,
                customerPhone = customerPhone,
                sellingPrice = sellingPrice,
                discount = discount,
                paidAmount = paidAmount,
                cashAmount = cashAmount,
                upiAmount = upiAmount,
                paymentMode = paymentMode,
                dueDate = dueDate,
                warrantyDays = warrantyDays,
                gstNumber = gstNumber,
                enforceMinPriceForSeller = isSellerRole.value,
                sellingDate = sellingDate,
                saleChannel = saleChannel,
                soldToDealerId = soldToDealerId,
                salePhotoUrls = salePhotoUrls,
                saleDocumentUrls = saleDocumentUrls,
                actor = currentUser.value,
                actorRole = activeRole.value
            )
            res.onSuccess { txn ->
                val drafts = buildList {
                    addAll(reminders)
                    if (followUpAt != null) {
                        add(
                            BuySellReminderDraft(
                                category = ReminderCategory.FOLLOW_UP,
                                scheduledAt = followUpAt,
                                notes = "Invoice ${txn.invoiceNumber} follow-up"
                            )
                        )
                    }
                }
                drafts.forEach { draft ->
                    val prefix = when (draft.category) {
                        ReminderCategory.MISSING_ACCESSORY_HANDOVER -> "Handover Accessories"
                        ReminderCategory.PARTIAL_PAYMENT -> "Partial Payment Due"
                        else -> "Customer Follow-up"
                    }
                    repo.saveFollowUp(
                        FollowUpReminder(
                            branchId = device.branchId,
                            module = "Sell Phone",
                            category = draft.category,
                            title = "$prefix: $customerName (${device.displayTitle()})",
                            partyName = customerName,
                            partyPhone = customerPhone,
                            imei = device.imei,
                            referenceId = txn.id,
                            scheduledAt = draft.scheduledAt,
                            notes = draft.notes.ifBlank { "Invoice ${txn.invoiceNumber}" },
                            createdBy = currentUser.value?.name.orEmpty()
                        ),
                        currentUser.value,
                        activeRole.value
                    )
                }
                notifyAllUsers(
                    branchId = device.branchId,
                    title = "Sold: ${device.displayTitle()}",
                    message = "Invoice ${txn.invoiceNumber} to $customerName (${branchName(device.branchId)}) by ${currentUser.value?.name ?: "Staff"}.",
                    type = "SALE",
                    referenceId = txn.id
                )
                showMessage("Sold ${device.displayTitle()} (${txn.invoiceNumber})")
                onSold(txn)
            }.onFailure {
                showMessage(it.message ?: "Sale failed")
            }
        }
    }

    fun sellDealerLot(
        lotItems: List<Pair<PhoneDevice, Double>>,
        dealerName: String,
        dealerPhone: String,
        discount: Double,
        paidAmount: Double,
        cashAmount: Double,
        upiAmount: Double,
        paymentMode: String,
        dueDays: Int,
        warrantyDays: Int,
        gstNumber: String,
        sellingDate: Long = System.currentTimeMillis(),
        soldToDealerId: String = "",
        salePhotoUrls: List<String> = emptyList(),
        saleDocumentUrls: List<String> = emptyList(),
        followUpAt: Long? = null,
        reminders: List<BuySellReminderDraft> = emptyList(),
        onSold: (Transaction) -> Unit
    ) {
        viewModelScope.launch {
            val dueDate = sellingDate + dueDays * 86_400_000L
            val res = repo.sellDealerLot(
                lotItems = lotItems,
                dealerName = dealerName,
                dealerPhone = dealerPhone,
                discount = discount,
                paidAmount = paidAmount,
                cashAmount = cashAmount,
                upiAmount = upiAmount,
                paymentMode = paymentMode,
                dueDate = dueDate,
                warrantyDays = warrantyDays,
                gstNumber = gstNumber,
                enforceMinPriceForSeller = isSellerRole.value,
                sellingDate = sellingDate,
                soldToDealerId = soldToDealerId,
                salePhotoUrls = salePhotoUrls,
                saleDocumentUrls = saleDocumentUrls,
                actor = currentUser.value,
                actorRole = activeRole.value
            )
            res.onSuccess { txn ->
                val primaryDevice = lotItems.first().first
                val drafts = buildList {
                    addAll(reminders)
                    if (followUpAt != null) {
                        add(
                            BuySellReminderDraft(
                                category = ReminderCategory.FOLLOW_UP,
                                scheduledAt = followUpAt,
                                notes = "B2B Lot Invoice ${txn.invoiceNumber} (${lotItems.size} units) follow-up"
                            )
                        )
                    }
                }
                drafts.forEach { draft ->
                    val prefix = when (draft.category) {
                        ReminderCategory.MISSING_ACCESSORY_HANDOVER -> "Handover Accessories"
                        ReminderCategory.PARTIAL_PAYMENT -> "Partial Payment Due"
                        else -> "Dealer Follow-up"
                    }
                    repo.saveFollowUp(
                        FollowUpReminder(
                            branchId = primaryDevice.branchId,
                            module = "Sell Phone",
                            category = draft.category,
                            title = "$prefix: $dealerName (${lotItems.size} units)",
                            partyName = dealerName,
                            partyPhone = dealerPhone,
                            imei = txn.imei,
                            referenceId = txn.id,
                            scheduledAt = draft.scheduledAt,
                            notes = draft.notes.ifBlank { "B2B Lot Invoice ${txn.invoiceNumber}" },
                            createdBy = currentUser.value?.name.orEmpty()
                        ),
                        currentUser.value,
                        activeRole.value
                    )
                }
                notifyAllUsers(
                    branchId = primaryDevice.branchId,
                    title = "Dealer Sell: ${lotItems.size} Units",
                    message = "B2B lot ${txn.invoiceNumber} to $dealerName (${branchName(primaryDevice.branchId)}).",
                    type = "SALE",
                    referenceId = txn.id
                )
                showMessage("Sold ${lotItems.size} phones in B2B lot (${txn.invoiceNumber})")
                onSold(txn)
            }.onFailure {
                showMessage(it.message ?: "B2B lot sale failed")
            }
        }
    }

    fun updateDevice(
        device: PhoneDevice,
        successMsg: String = "Device updated",
        module: AppModuleKey = AppModuleKey.INVENTORY_MANAGEMENT
    ) {
        viewModelScope.launch {
            repo.updateDevice(device, currentUser.value, activeRole.value, module)
                .onSuccess { showMessage(successMsg) }
                .onFailure { showMessage("Update error: ${it.message}") }
        }
    }

    fun completeDeviceRepair(
        device: PhoneDevice,
        addedRepairCost: Double,
        markReadyForSale: Boolean = true,
        repairNotes: String = "",
        onDone: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repo.completeRepairAndMoveToStock(
                device = device,
                addedRepairCost = addedRepairCost,
                markReadyForSale = markReadyForSale,
                repairNotes = repairNotes,
                actor = currentUser.value,
                actorRole = activeRole.value
            ).onSuccess {
                notifyAllUsers(
                    branchId = device.branchId,
                    title = "Repair Done: ${device.displayTitle()}",
                    message = "${device.displayTitle()} moved to In Stock${if (markReadyForSale) " & Ready to Sell" else ""} (${branchName(device.branchId)}).",
                    type = "REPAIR_DONE",
                    referenceId = device.id
                )
                showMessage(
                    if (markReadyForSale) "Moved to In Stock & Ready to Sell"
                    else "Moved to In Stock"
                )
                onDone()
            }.onFailure {
                showMessage("Repair update failed: ${it.message}")
            }
        }
    }

    fun updatePurchaseRecord(
        device: PhoneDevice,
        linkedPurchaseTxn: Transaction? = null,
        addedRepairDelta: Double = 0.0,
        successMsg: String = "Purchase record updated"
    ) {
        viewModelScope.launch {
            repo.updatePurchaseRecord(device, linkedPurchaseTxn, addedRepairDelta, currentUser.value, activeRole.value)
                .onSuccess { showMessage(successMsg) }
                .onFailure { showMessage("Update error: ${it.message}") }
        }
    }

    fun deleteDevice(device: PhoneDevice) {
        viewModelScope.launch {
            repo.deleteDevice(device.id, device.branchId, currentUser.value, activeRole.value)
                .onSuccess { showMessage("Device deleted") }
                .onFailure { showMessage("Delete error: ${it.message}") }
        }
    }

    fun transferDevice(device: PhoneDevice, toBranch: Branch, notes: String) {
        viewModelScope.launch {
            val fromName = branchName(device.branchId)
            val by = currentUser.value?.name ?: "Manager"
            repo.transferDeviceBranch(device, fromName, toBranch, by, notes, currentUser.value, activeRole.value)
                .onSuccess {
                    notifyAllUsers(
                        branchId = "ALL",
                        title = "Stock Transfer: ${device.displayTitle()}",
                        message = "Moved from $fromName to ${toBranch.name} by $by.",
                        type = "TRANSFER",
                        referenceId = device.id
                    )
                    showMessage("Transferred ${device.model} to ${toBranch.name}")
                }
                .onFailure { showMessage("Transfer failed: ${it.message}") }
        }
    }

    fun saveDiagnostics(device: PhoneDevice, report: DiagnosticReport, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repo.saveDiagnosticReport(device, report, currentUser.value, activeRole.value)
                .onSuccess {
                    showMessage("Diagnostics saved (${report.passedCount()}/13 passed)")
                    onDone()
                }
                .onFailure { showMessage("Failed to save diagnostics: ${it.message}") }
        }
    }

    fun logSimSale(simSale: SimSale, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val branchId = if (simSale.branchId.isBlank() || simSale.branchId == "ALL") activeWriteBranchId() else simSale.branchId
            repo.logSimSale(simSale.copy(branchId = branchId))
                .onSuccess {
                    showMessage("SIM sale logged (${simSale.operatorName})")
                    onDone()
                }
                .onFailure { showMessage("SIM sale failed: ${it.message}") }
        }
    }

    fun saveDealer(dealer: Dealer, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val bId = if (dealer.branchId.isBlank() || dealer.branchId == "ALL") activeWriteBranchId() else dealer.branchId
            repo.saveDealer(dealer.copy(branchId = bId))
                .onSuccess {
                    showMessage("Dealer saved: ${dealer.shopName}")
                    onDone()
                }
                .onFailure { showMessage("Save dealer failed: ${it.message}") }
        }
    }

    fun verifyDealer(dealer: Dealer) {
        val code = dealer.verificationCode.ifBlank { "MKD-${dealer.id.takeLast(4).uppercase().ifBlank { "B2B" }}" }
        saveDealer(
            dealer.copy(
                isVerifiedDealer = true,
                verificationCode = code,
                verifiedBy = currentUser.value?.name ?: "Admin",
                verifiedAt = System.currentTimeMillis()
            )
        )
    }

    fun recordDealerPayment(dealer: Dealer, amount: Double, mode: String, note: String, paymentDate: Long = System.currentTimeMillis()) {
        viewModelScope.launch {
            repo.recordDealerPayment(dealer, amount, mode, note, paymentDate, currentUser.value, activeRole.value)
                .onSuccess { showMessage("Recorded payment of ${Formatters.currency(amount)}") }
                .onFailure { showMessage("Payment error: ${it.message}") }
        }
    }

    fun recordPartialDuePayment(
        entry: LedgerEntry,
        paidAmount: Double,
        paymentDate: Long,
        paymentMode: String,
        nextDueDate: Long,
        reminderAt: Long? = null
    ) {
        viewModelScope.launch {
            repo.recordPartialDuePayment(
                entry = entry,
                paidAmount = paidAmount,
                paymentDate = paymentDate,
                paymentMode = paymentMode,
                nextDueDate = nextDueDate,
                actor = currentUser.value,
                actorRole = activeRole.value
            ).onSuccess { updated ->
                if (!updated.settled && reminderAt != null && canPerformCalendarAction(CalendarPermissionAction.CREATE_REMINDER)) {
                    runCatching {
                        repo.saveFollowUp(
                            FollowUpReminder(
                                branchId = entry.branchId,
                                module = "Partial Due Payments",
                                category = ReminderCategory.PARTIAL_PAYMENT,
                                title = "Collect remaining ₹${updated.amount.toLong()} from ${entry.partyName}",
                                partyName = entry.partyName,
                                partyPhone = entry.partyPhone,
                                imei = entry.imei,
                                referenceId = entry.id,
                                scheduledAt = reminderAt,
                                notes = "After partial payment of ₹${paidAmount.toLong()}",
                                createdBy = currentUser.value?.name.orEmpty()
                            ),
                            currentUser.value,
                            activeRole.value
                        )
                    }
                }
                showMessage(
                    if (updated.settled) "Due fully settled for ${entry.partyName}"
                    else "Partial payment ₹${paidAmount.toLong()} recorded; remaining ₹${updated.amount.toLong()}"
                )
            }.onFailure {
                showMessage(it.message ?: "Partial payment failed")
            }
        }
    }

    fun settleDue(entry: LedgerEntry, paymentDate: Long = System.currentTimeMillis()) {
        viewModelScope.launch {
            repo.settleLedgerDue(entry, paymentDate, currentUser.value, activeRole.value)
                .onSuccess { showMessage("Due settled for ${entry.partyName}") }
                .onFailure { showMessage("Failed to settle due: ${it.message}") }
        }
    }

    fun updateDueDate(entry: LedgerEntry, newDueDate: Long) {
        viewModelScope.launch {
            repo.updateDueDate(entry, newDueDate, currentUser.value, activeRole.value)
                .onSuccess { showMessage("Updated due date to ${Formatters.date(newDueDate)}") }
                .onFailure { showMessage("Update failed: ${it.message}") }
        }
    }

    // Calendar & Follow-up actions
    fun saveFollowUp(reminder: FollowUpReminder, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val branchId = if (reminder.branchId.isBlank() || reminder.branchId == "ALL") activeWriteBranchId() else reminder.branchId
            val prepared = reminder.copy(
                branchId = branchId,
                createdBy = reminder.createdBy.ifBlank { currentUser.value?.name.orEmpty() }
            )
            repo.saveFollowUp(prepared, currentUser.value, activeRole.value)
                .onSuccess { newId ->
                    if (reminder.id.isBlank()) {
                        notifyAllUsers(
                            branchId = branchId,
                            title = "Reminder: ${prepared.title}",
                            message = "${prepared.notes.ifBlank { prepared.module }} • Due ${Formatters.dateTime(prepared.scheduledAt)}",
                            type = "REMINDER",
                            referenceId = newId
                        )
                    }
                    showMessage(if (reminder.id.isBlank()) "Reminder scheduled" else "Reminder updated")
                    onDone()
                }
                .onFailure { showMessage(it.message ?: "Reminder error") }
        }
    }

    fun completeFollowUp(reminder: FollowUpReminder) {
        viewModelScope.launch {
            repo.completeFollowUp(reminder, currentUser.value, activeRole.value)
                .onSuccess { showMessage("Follow-up completed") }
                .onFailure { showMessage(it.message ?: "Action denied") }
        }
    }

    fun deleteFollowUp(reminder: FollowUpReminder) {
        viewModelScope.launch {
            repo.deleteFollowUp(reminder, currentUser.value, activeRole.value)
                .onSuccess { showMessage("Reminder deleted") }
                .onFailure { showMessage(it.message ?: "Delete denied") }
        }
    }

    // Role & Permission Management
    fun saveRoleDefinition(role: RoleDefinition, onDone: () -> Unit = {}) {
        if (!UserRole.isAdminOrOwner(activeRole.value.name) || isSellerRole.value) {
            showMessage("Only Admins/Owners can modify roles.")
            return
        }
        viewModelScope.launch {
            repo.saveRoleDefinition(role)
                .onSuccess {
                    showMessage("Saved role: ${role.name}")
                    onDone()
                }
                .onFailure { showMessage("Save role failed: ${it.message}") }
        }
    }

    fun deleteRoleDefinition(role: RoleDefinition) {
        if (role.isSystemRole) {
            showMessage("System roles cannot be deleted.")
            return
        }
        if (!UserRole.isAdminOrOwner(activeRole.value.name) || isSellerRole.value) {
            showMessage("Only Admins/Owners can delete custom roles.")
            return
        }
        viewModelScope.launch {
            repo.deleteRoleDefinition(role.id)
                .onSuccess { showMessage("Deleted role ${role.name}") }
                .onFailure { showMessage("Delete role failed: ${it.message}") }
        }
    }

    fun approvePendingUser(user: StaffUser, role: RoleDefinition, branchId: String) {
        if (!UserRole.isSuperAdminOrOwner(currentUser.value?.role)) {
            showMessage("Only Super Admin can approve users.")
            return
        }
        viewModelScope.launch {
            repo.approveUser(user, role, branchId, currentUser.value, activeRole.value)
                .onSuccess { updated ->
                    showMessage("Approved ${updated.name} as ${updated.role}")
                }
                .onFailure { showMessage("Approval failed: ${it.message}") }
        }
    }

    fun rejectPendingUser(user: StaffUser) {
        if (!UserRole.isSuperAdminOrOwner(currentUser.value?.role)) {
            showMessage("Only Super Admin can decline or revoke users.")
            return
        }
        viewModelScope.launch {
            repo.rejectUser(user, currentUser.value, activeRole.value)
                .onSuccess { updated ->
                    showMessage("Declined signup for ${updated.name}")
                }
                .onFailure { showMessage("Decline failed: ${it.message}") }
        }
    }

    fun assignRoleToUser(user: StaffUser, role: RoleDefinition, branchId: String) {
        if (!UserRole.isSuperAdminOrOwner(currentUser.value?.role)) {
            showMessage("Only Super Admin can assign user roles or branches.")
            return
        }
        viewModelScope.launch {
            val updated = user.copy(
                role = role.name,
                roleId = role.id,
                branchId = branchId,
                status = user.status.ifBlank { UserApprovalStatus.APPROVED }
            )
            repo.saveStaffUser(updated)
                .onSuccess {
                    if (currentUser.value?.id == updated.id) {
                        authRepo.switchDemoRole(updated)
                    }
                    showMessage("Assigned ${role.name} to ${user.name}")
                }
                .onFailure { showMessage("Assign failed: ${it.message}") }
        }
    }

    fun addPendingItem(item: PendingItem) {
        viewModelScope.launch {
            val bId = if (item.branchId.isBlank() || item.branchId == "ALL") activeWriteBranchId() else item.branchId
            repo.addPendingItem(item.copy(branchId = bId))
                .onSuccess { showMessage("Pending item logged") }
                .onFailure { showMessage("Error: ${it.message}") }
        }
    }

    fun resolvePendingItem(item: PendingItem) {
        viewModelScope.launch {
            repo.resolvePendingItem(item)
                .onSuccess { showMessage("Marked resolved") }
                .onFailure { showMessage("Error: ${it.message}") }
        }
    }

    fun saveStockAudit(
        branchId: String,
        matchedCount: Int,
        missingImeis: List<String>,
        unrecordedImeis: List<String>,
        totalExpected: Int
    ) {
        viewModelScope.launch {
            val record = StockAuditRecord(
                branchId = branchId,
                branchName = branchName(branchId),
                totalExpected = totalExpected,
                matchedCount = matchedCount,
                missingImeis = missingImeis,
                unrecordedImeis = unrecordedImeis,
                auditedBy = currentUser.value?.name ?: "Staff"
            )
            repo.saveStockAudit(record)
                .onSuccess { showMessage("Stock Audit saved ($matchedCount/$totalExpected matched)") }
                .onFailure { showMessage("Audit save error: ${it.message}") }
        }
    }

    fun saveBranch(branch: Branch, onDone: () -> Unit = {}) {
        if (!UserRole.isSuperAdminOrOwner(currentUser.value?.role)) {
            showMessage("Only Super Admin can create or edit branches.")
            return
        }
        viewModelScope.launch {
            repo.saveBranch(branch)
                .onSuccess {
                    showMessage("Branch saved: ${branch.name}")
                    onDone()
                }
                .onFailure { showMessage("Branch save error: ${it.message}") }
        }
    }

    fun saveShopConfig(config: ShopConfig) {
        val effective = if (!UserRole.isSuperAdminOrOwner(currentUser.value?.role)) {
            val cur = shopConfig.value
            config.copy(
                shopName = cur.shopName,
                ownerName = cur.ownerName,
                gstin = cur.gstin,
                phone = cur.phone,
                address = cur.address
            )
        } else config
        viewModelScope.launch {
            repo.saveShopConfig(effective)
                .onSuccess { showMessage("Shop settings saved") }
                .onFailure { showMessage("Settings error: ${it.message}") }
        }
    }

    fun resetDemoDatabase() {
        viewModelScope.launch {
            repo.resetDemoData()
                .onSuccess { showMessage("Demo data reset to fresh multi-branch defaults") }
                .onFailure { showMessage("Reset failed: ${it.message}") }
        }
    }

    suspend fun buildEncryptedBackupString(passphrase: String): Result<String> {
        return try {
            val payload = repo.exportSnapshotJson()
            val enc = BackupManager.encryptPayload(payload, passphrase)
            repo.saveShopConfig(shopConfig.value.copy(lastBackupAt = System.currentTimeMillis()))
            Result.success(enc)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createShareableBackupUri(passphrase: String): Result<Uri> {
        return try {
            val payload = repo.exportSnapshotJson()
            val res = BackupManager.writeEncryptedBackupToCache(appContext, payload, passphrase)
            res.onSuccess { uri ->
                repo.saveShopConfig(shopConfig.value.copy(lastBackupAt = System.currentTimeMillis()))
                appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let { bytes ->
                    storageRepo.uploadFileBytes(bytes, "backups", "MobiCart_Backup_${System.currentTimeMillis()}.mbk", "application/octet-stream")
                }
            }
            res
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun restoreEncryptedBackup(rawText: String, passphrase: String) {
        viewModelScope.launch {
            val payload = BackupManager.decryptPayload(rawText, passphrase).getOrElse {
                showMessage(it.message ?: "Restore failed")
                return@launch
            }
            repo.restoreSnapshot(payload)
                .onSuccess { count -> showMessage("Restored $count records from encrypted backup!") }
                .onFailure { showMessage("Restore error: ${it.message}") }
        }
    }

    fun askGeminiBuyback(
        modelSummary: String,
        estimatedOffer: Double = 0.0,
        typicalRetail: Double = 0.0
    ) {
        viewModelScope.launch {
            _isAiLoading.value = true
            _aiResponse.value = null
            _aiError.value = null
            val prompt = "You are a second-hand mobile phone buyback pricing expert in India (currency INR ₹). " +
                "Give a concise 3-bullet buyback valuation estimate (Conservative Offer, Fair Buyback Offer, Max Ceiling) " +
                "and resale margin guidance for: $modelSummary"
            val res = GeminiModelManager.generateText(appContext, prompt)
            _isAiLoading.value = false
            res.onSuccess { reply ->
                _aiResponse.value = reply
            }.onFailure { err ->
                // Suppress local/fallback baseline prices: expose only live Gemini status
                _aiError.value = err.message ?: "Unable to fetch Gemini AI valuation right now."
            }
        }
    }

    fun buildLocalBuybackEstimate(
        modelSummary: String,
        estimatedOffer: Double,
        typicalRetail: Double,
        reason: String?
    ): String {
        val fair = estimatedOffer.coerceAtLeast(1000.0)
        val conservative = (fair * 0.90).coerceAtLeast(1000.0)
        val ceiling = (fair * 1.06).coerceAtLeast(fair + 500.0)
        val floor = if (typicalRetail > 0.0) maxOf(fair * 1.12, typicalRetail * 0.92) else (fair * 1.15)
        return buildString {
            appendLine("Smart Local Valuation ($modelSummary):")
            appendLine("• Conservative Offer: ${Formatters.currency(conservative)}")
            appendLine("• Fair Buyback Offer: ${Formatters.currency(fair)}")
            appendLine("• Max Ceiling Offer: ${Formatters.currency(ceiling)}")
            appendLine("• Resale Tip: Target floor ≥ ${Formatters.currency(floor)} to protect ~12–15% margin after minor servicing.")
            if (!reason.isNullOrBlank()) {
                append("\n(Live Gemini note: $reason)")
            }
        }.trim()
    }

    fun askGeminiAnalytics(question: String) {
        viewModelScope.launch {
            _isAiLoading.value = true
            _aiResponse.value = null
            val m = dashboardMetrics.value
            val branch = branchName(selectedBranchId.value)
            val contextData = "BranchScope=$branch, " +
                "StockCount=${m.currentStockCount}, ReadyToSell=${m.readyToSellCount}, InRepair=${m.inRepairCount}, " +
                "StockValuation=₹${m.stockValuation.toLong()}, TodaySales=₹${m.todaySales.toLong()}, " +
                "TodayProfit=₹${m.todayProfit.toLong()}, MonthlySales=₹${m.monthlySales.toLong()}, " +
                "MonthlyProfit=₹${m.monthlyProfit.toLong()}, Receivables=₹${m.receivableDues.toLong()}, " +
                "Payables=₹${m.payableDues.toLong()}."
            val prompt = "You are MobiCart Retail AI Analyst. Store snapshot: $contextData\nUser query: $question\nAnswer concisely with actionable bullets in INR (₹)."
            val res = GeminiModelManager.generateText(appContext, prompt)
            _isAiLoading.value = false
            _aiResponse.value = res.getOrElse { err ->
                buildString {
                    appendLine("Store Snapshot Brief ($branch):")
                    appendLine("• Active Stock: ${m.currentStockCount} units (${m.readyToSellCount} Ready, ${m.inRepairCount} Repair) • Value ${Formatters.currency(m.stockValuation)}")
                    appendLine("• Sales & Profit: Today ${Formatters.currency(m.todaySales)} (Profit ${Formatters.currency(m.todayProfit)}) | Month ${Formatters.currency(m.monthlySales)} (Profit ${Formatters.currency(m.monthlyProfit)})")
                    appendLine("• Dues: Receivables ${Formatters.currency(m.receivableDues)} | Payables ${Formatters.currency(m.payableDues)}")
                    if (!err.message.isNullOrBlank()) {
                        append("\n(Live Gemini note: ${err.message})")
                    }
                }.trim()
            }
        }
    }

    private fun notifyAllUsers(
        branchId: String,
        title: String,
        message: String,
        type: String = "ALERT",
        referenceId: String = ""
    ) {
        viewModelScope.launch {
            val alert = AppNotification(
                branchId = branchId.ifBlank { "ALL" },
                title = title,
                message = message,
                type = type,
                referenceId = referenceId,
                createdBy = currentUser.value?.name ?: "System",
                createdByUserId = currentUser.value?.id.orEmpty()
            )
            repo.publishNotification(alert)
        }
    }

    fun broadcastNotificationToAllUsers(title: String, message: String, onDone: () -> Unit = {}) {
        val cleanTitle = title.trim()
        val cleanMessage = message.trim()
        if (cleanTitle.isBlank() || cleanMessage.isBlank()) {
            showMessage("Enter both title and message to notify all users.")
            return
        }
        viewModelScope.launch {
            val alert = AppNotification(
                branchId = "ALL",
                title = cleanTitle,
                message = cleanMessage,
                type = "BROADCAST",
                createdBy = currentUser.value?.name ?: "Admin",
                createdByUserId = currentUser.value?.id.orEmpty()
            )
            repo.publishNotification(alert)
                .onSuccess { id ->
                    NotificationHelper.showPushNotification(
                        context = appContext,
                        uniqueKey = "notif-$id",
                        title = cleanTitle,
                        body = cleanMessage
                    )
                    showMessage("Push & in-app notification sent to all users!")
                    onDone()
                }
                .onFailure { showMessage("Failed to notify users: ${it.message}") }
        }
    }

    fun markAppNotificationRead(notification: AppNotification) {
        val uid = currentUser.value?.id.orEmpty()
        if (uid.isBlank()) return
        viewModelScope.launch {
            repo.markNotificationRead(notification, uid)
        }
    }

    fun markAllAppNotificationsRead() {
        val uid = currentUser.value?.id.orEmpty()
        if (uid.isBlank()) return
        viewModelScope.launch {
            unreadAppNotifications.value.forEach { n ->
                repo.markNotificationRead(n, uid)
            }
        }
    }

    fun clearAiResponse() {
        _aiResponse.value = null
        _aiError.value = null
    }
}
