package com.mobicart.ui.viewmodel

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mobicart.data.model.*
import com.mobicart.data.repository.AuthRepository
import com.mobicart.data.repository.MobiCartRepository
import com.mobicart.data.repository.StorageRepository
import com.mobicart.util.BackupManager
import com.mobicart.util.Formatters
import com.mobicart.util.GeminiModelManager
import com.mobicart.util.ImageCompressor
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

data class DashboardMetrics(
    val todayProfit: Double = 0.0,
    val todaySales: Double = 0.0,
    val todayPurchases: Double = 0.0,
    val todayCashCollection: Double = 0.0,
    val todayUpiCollection: Double = 0.0,
    val currentStockCount: Int = 0,
    val readyToSellCount: Int = 0,
    val notReadyCount: Int = 0,
    val inRepairCount: Int = 0,
    val soldStockCount: Int = 0,
    val stockValuation: Double = 0.0,
    val monthlyProfit: Double = 0.0,
    val monthlySales: Double = 0.0,
    val monthlySoldCount: Int = 0,
    val monthlyPurchaseCount: Int = 0,
    val monthlyCashCollection: Double = 0.0,
    val monthlyUpiCollection: Double = 0.0,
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
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    val currentUser: StateFlow<StaffUser?> = authRepo.currentStaffUser

    val isSellerRole: StateFlow<Boolean> = currentUser.map { UserRole.isSeller(it?.role) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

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

    val stockTransfers: StateFlow<List<StockTransfer>> = repo.stockTransfersFlow
        .map { it.sortedByDescending { t -> t.timestamp } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val stockAudits: StateFlow<List<StockAuditRecord>> = repo.stockAuditsFlow
        .map { it.sortedByDescending { a -> a.timestamp } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tacSpecs: StateFlow<List<TacSpec>> = repo.tacSpecsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val shopConfig: StateFlow<ShopConfig> = repo.shopConfigFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ShopConfig())

    private val _selectedBranchId = MutableStateFlow("ALL")
    val selectedBranchId: StateFlow<String> = _selectedBranchId.asStateFlow()

    val isBranchLocked: StateFlow<Boolean> = currentUser.map { user ->
        user != null && UserRole.isSeller(user.role) && user.branchId != "ALL" && user.branchId.isNotBlank()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    // Staff PIN Security
    private val _isPinUnlocked = MutableStateFlow(false)
    val isPinUnlocked: StateFlow<Boolean> = _isPinUnlocked.asStateFlow()

    // Buyback -> Buy Phone handoff state
    private val _buybackDraft = MutableStateFlow<TacSpec?>(null)
    val buybackDraft: StateFlow<TacSpec?> = _buybackDraft.asStateFlow()
    private val _buybackSuggestedOffer = MutableStateFlow<Double?>(null)
    val buybackSuggestedOffer: StateFlow<Double?> = _buybackSuggestedOffer.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _aiResponse = MutableStateFlow<String?>(null)
    val aiResponse: StateFlow<String?> = _aiResponse.asStateFlow()
    private val _isAiLoading = MutableStateFlow(false)
    val isAiLoading: StateFlow<Boolean> = _isAiLoading.asStateFlow()

    init {
        GeminiModelManager.init(appContext)
        viewModelScope.launch {
            authRepo.refreshProdProfileIfSignedIn()
        }
        viewModelScope.launch {
            currentUser.collect { user ->
                if (user != null) {
                    if (UserRole.isSeller(user.role) && user.branchId.isNotBlank() && user.branchId != "ALL") {
                        _selectedBranchId.value = user.branchId
                        _isPinUnlocked.value = false
                    } else if (user.branchId.isNotBlank() && user.branchId != "ALL" && _selectedBranchId.value == "ALL") {
                        if (user.role == UserRole.ADMIN) {
                            _selectedBranchId.value = user.branchId
                        }
                    }
                }
            }
        }
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun clearMessage() {
        _snackbarMessage.value = null
    }

    fun selectBranch(branchId: String) {
        val user = currentUser.value
        if (user != null && UserRole.isSeller(user.role) && user.branchId != "ALL") {
            _selectedBranchId.value = user.branchId
            showMessage("Seller account is locked to assigned branch.")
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

    fun setBuybackHandoff(spec: TacSpec?, offer: Double?) {
        _buybackDraft.value = spec
        _buybackSuggestedOffer.value = offer
    }

    fun clearBuybackHandoff() {
        _buybackDraft.value = null
        _buybackSuggestedOffer.value = null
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

        val activeStock = devList.filter { it.status != DeviceStatus.SOLD }
        val ready = devList.filter { it.status == DeviceStatus.IN_STOCK && (it.readyToSell || it.diagnosticPassed) }
        val repair = devList.filter { it.status == DeviceStatus.IN_REPAIR }
        val sold = devList.filter { it.status == DeviceStatus.SOLD }

        val receivables = ledList.filter { !it.settled && it.partyType == "Customer" }.sumOf { it.amount }
        val payables = ledList.filter { !it.settled && it.partyType != "Customer" && it.entryType == "Credit" }.sumOf { it.amount }

        DashboardMetrics(
            todayProfit = todaySalesTxns.sumOf { it.profit } + todaySims.sumOf { it.commission },
            todaySales = todaySalesTxns.sumOf { it.amount } + todaySims.sumOf { it.saleAmount },
            todayPurchases = todayBuyTxns.sumOf { it.amount },
            todayCashCollection = todaySalesTxns.sumOf(::cashOf) + todaySims.filter { it.paymentMode == PaymentMode.CASH }.sumOf { it.saleAmount },
            todayUpiCollection = todaySalesTxns.sumOf(::upiOf) + todaySims.filter { it.paymentMode == PaymentMode.UPI }.sumOf { it.saleAmount },
            currentStockCount = activeStock.size,
            readyToSellCount = ready.size,
            notReadyCount = (activeStock.size - ready.size).coerceAtLeast(0),
            inRepairCount = repair.size,
            soldStockCount = sold.size,
            stockValuation = activeStock.sumOf { it.totalCost() },
            monthlyProfit = monthSalesTxns.sumOf { it.profit } + monthSims.sumOf { it.commission },
            monthlySales = monthSalesTxns.sumOf { it.amount } + monthSims.sumOf { it.saleAmount },
            monthlySoldCount = monthSalesTxns.size,
            monthlyPurchaseCount = monthBuyTxns.sumOf { it.itemCount.coerceAtLeast(1) },
            monthlyCashCollection = monthSalesTxns.sumOf(::cashOf) + monthSims.filter { it.paymentMode == PaymentMode.CASH }.sumOf { it.saleAmount },
            monthlyUpiCollection = monthSalesTxns.sumOf(::upiOf) + monthSims.filter { it.paymentMode == PaymentMode.UPI }.sumOf { it.saleAmount },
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

    // Auth actions
    fun login(email: String, pass: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            authRepo.login(email, pass)
                .onSuccess { onSuccess() }
                .onFailure { onError(it.message ?: "Login failed") }
        }
    }

    fun register(name: String, email: String, phone: String, pass: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            authRepo.register(name, email, phone, pass)
                .onSuccess { onSuccess() }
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
        if (UserRole.isSeller(user.role)) {
            _selectedBranchId.value = user.branchId
        } else if (user.role == UserRole.OWNER || user.role == UserRole.SUPER_ADMIN) {
            _selectedBranchId.value = "ALL"
        } else {
            _selectedBranchId.value = user.branchId
        }
        showMessage("Switched session to ${user.name}")
    }

    fun logout() {
        _isPinUnlocked.value = false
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

    fun submitCustomerPurchase(device: PhoneDevice, onDone: (PhoneDevice) -> Unit) {
        checkPurchasePlanAllowance()?.let { msg ->
            showMessage(msg)
            return
        }
        viewModelScope.launch {
            val targetBranch = if (device.branchId.isBlank() || device.branchId == "ALL") activeWriteBranchId() else device.branchId
            val prepared = device.copy(branchId = targetBranch)
            val res = repo.buyPhoneFromCustomer(prepared)
            res.onSuccess { id ->
                clearBuybackHandoff()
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
        onDone: (String) -> Unit
    ) {
        checkPurchasePlanAllowance()?.let { msg ->
            showMessage(msg)
            return
        }
        viewModelScope.launch {
            val dueDate = System.currentTimeMillis() + dueDays * 86_400_000L
            val branchId = activeWriteBranchId()
            val res = repo.bulkDealerBuy(dealer, branchId, devices, paidNow, paymentMode, dueDate)
            res.onSuccess { batchNo ->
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
        onSold: (Transaction) -> Unit
    ) {
        viewModelScope.launch {
            val dueDate = System.currentTimeMillis() + dueDays * 86_400_000L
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
                enforceMinPriceForSeller = isSellerRole.value
            )
            res.onSuccess { txn ->
                showMessage("Sold ${device.displayTitle()} (${txn.invoiceNumber})")
                onSold(txn)
            }.onFailure {
                showMessage(it.message ?: "Sale failed")
            }
        }
    }

    fun updateDevice(device: PhoneDevice, successMsg: String = "Device updated") {
        viewModelScope.launch {
            repo.updateDevice(device)
                .onSuccess { showMessage(successMsg) }
                .onFailure { showMessage("Update error: ${it.message}") }
        }
    }

    fun deleteDevice(deviceId: String) {
        viewModelScope.launch {
            repo.deleteDevice(deviceId)
                .onSuccess { showMessage("Device deleted") }
                .onFailure { showMessage("Delete error: ${it.message}") }
        }
    }

    fun transferDevice(device: PhoneDevice, toBranch: Branch, notes: String) {
        viewModelScope.launch {
            val fromName = branchName(device.branchId)
            val by = currentUser.value?.name ?: "Manager"
            repo.transferDeviceBranch(device, fromName, toBranch, by, notes)
                .onSuccess { showMessage("Transferred ${device.model} to ${toBranch.name}") }
                .onFailure { showMessage("Transfer failed: ${it.message}") }
        }
    }

    fun saveDiagnostics(device: PhoneDevice, report: DiagnosticReport, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repo.saveDiagnosticReport(device, report)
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

    fun recordDealerPayment(dealer: Dealer, amount: Double, mode: String, note: String) {
        viewModelScope.launch {
            repo.recordDealerPayment(dealer, amount, mode, note)
                .onSuccess { showMessage("Recorded payment of ${Formatters.currency(amount)}") }
                .onFailure { showMessage("Payment error: ${it.message}") }
        }
    }

    fun settleDue(entry: LedgerEntry) {
        viewModelScope.launch {
            repo.settleLedgerDue(entry)
                .onSuccess { showMessage("Due settled for ${entry.partyName}") }
                .onFailure { showMessage("Failed to settle due: ${it.message}") }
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
        viewModelScope.launch {
            repo.saveShopConfig(config)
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
            if (res.isSuccess) {
                repo.saveShopConfig(shopConfig.value.copy(lastBackupAt = System.currentTimeMillis()))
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

    fun askGeminiBuyback(modelSummary: String) {
        viewModelScope.launch {
            _isAiLoading.value = true
            _aiResponse.value = null
            val prompt = "You are a second-hand mobile phone buyback pricing expert in India (currency INR ₹). " +
                "Give a concise 3-bullet buyback offer range (Conservative, Fair Offer, Max Ceiling) and resale margin tip for: $modelSummary"
            val res = GeminiModelManager.generateText(appContext, prompt)
            _isAiLoading.value = false
            _aiResponse.value = res.getOrElse { "AI Error: ${it.message}" }
        }
    }

    fun askGeminiAnalytics(question: String) {
        viewModelScope.launch {
            _isAiLoading.value = true
            _aiResponse.value = null
            val m = dashboardMetrics.value
            val contextData = "BranchScope=${branchName(selectedBranchId.value)}, " +
                "StockCount=${m.currentStockCount}, ReadyToSell=${m.readyToSellCount}, InRepair=${m.inRepairCount}, " +
                "StockValuation=₹${m.stockValuation.toLong()}, TodaySales=₹${m.todaySales.toLong()}, " +
                "TodayProfit=₹${m.todayProfit.toLong()}, MonthlySales=₹${m.monthlySales.toLong()}, " +
                "MonthlyProfit=₹${m.monthlyProfit.toLong()}, Receivables=₹${m.receivableDues.toLong()}, " +
                "Payables=₹${m.payableDues.toLong()}."
            val prompt = "You are MobiCart Retail AI Analyst. Store snapshot: $contextData\nUser query: $question\nAnswer concisely with actionable bullets in INR (₹)."
            val res = GeminiModelManager.generateText(appContext, prompt)
            _isAiLoading.value = false
            _aiResponse.value = res.getOrElse { "AI Error: ${it.message}" }
        }
    }

    fun clearAiResponse() {
        _aiResponse.value = null
    }
}
