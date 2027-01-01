package com.mobicart.data.model

import com.google.firebase.firestore.IgnoreExtraProperties

object Collections {
    const val BRANCHES = "branches"
    const val DEVICES = "devices"
    const val TRANSACTIONS = "transactions"
    const val DEALERS = "dealers"
    const val LEDGER_ENTRIES = "ledger_entries"
    const val SIM_SALES = "sim_sales"
    const val PENDING_ITEMS = "pending_items"
    const val STOCK_TRANSFERS = "stock_transfers"
    const val STOCK_AUDITS = "stock_audits"
    const val TAC_CATALOG = "tac_catalog"
    const val SHOP_CONFIG = "shop_config"
    const val USERS = "users"
    const val ROLES = "roles"
    const val FOLLOW_UPS = "follow_ups"
    const val APP_NOTIFICATIONS = "app_notifications"
    const val CASHIFY_RATES = "cashify_market_rates"
    const val BUYBACK_QUOTES = "buyback_quotes"
    // Synced from finalized Web App (Spark-compatible Firestore collections)
    const val REPAIR_TICKETS = "repair_tickets"
    const val EXPENSES = "expenses"
    const val VENDOR_BILLS = "vendor_bills"
    const val PURCHASE_ORDERS = "purchase_orders"
    const val AUDIT_LOGS = "audit_logs"
    const val BRANCH_ACCOUNTS = "branch_accounts"
    const val BRANCH_FUND_TRANSFERS = "branch_fund_transfers"
    const val BRANCH_FUND_LEDGER = "branch_fund_ledger"
    const val BRANCH_OBLIGATIONS = "branch_obligations"
    const val BRANCH_NAMED_ACCOUNTS = "branch_named_accounts"
    const val USER_SESSIONS = "user_sessions"
    const val SECURITY_AUDIT_LOGS = "security_audit_logs"
    const val SECURITY_CONFIG = "security_config"
}

object DeviceStatus {
    const val IN_STOCK = "In Stock"
    const val IN_REPAIR = "In Repair"
    const val RESERVED = "Reserved"
    const val IN_TRANSIT = "In Transit"
    const val SOLD = "Sold"
    val ALL = listOf(IN_STOCK, IN_REPAIR, RESERVED, IN_TRANSIT, SOLD)
}

object DeviceGrade {
    const val A = "Grade A"
    const val B = "Grade B"
    const val C = "Grade C"
    val ALL = listOf(A, B, C)
}

object PaymentMode {
    const val CASH = "Cash"
    const val UPI = "UPI"
    const val SPLIT = "Split (Cash+UPI)"
    const val BANK = "Bank"
    const val DUE = "Due / Credit"
    val ALL = listOf(CASH, UPI, SPLIT, BANK, DUE)
}

object PaymentStatus {
    const val PAID = "Paid"
    const val PARTIAL = "Partial"
    const val DUE = "Due"
    val ALL = listOf(PAID, PARTIAL, DUE)
}

object TransactionType {
    const val CUSTOMER_BUY = "Customer Buy"
    const val DEALER_BUY = "Dealer Buy"
    const val PHONE_SALE = "Phone Sale"
    const val REPAIR = "Repair"
}

object PendingCategory {
    const val REPAIR_PARTS = "Repair / Parts"
    const val MISSING_ACCESSORIES = "Missing Accessories"
    const val INCOMPLETE_KYC = "Incomplete KYC"
    val ALL = listOf(REPAIR_PARTS, MISSING_ACCESSORIES, INCOMPLETE_KYC)
}

object UserRole {
    const val SUPER_ADMIN = "Super Admin"
    const val BRANCH_MANAGER = "Branch Manager"
    const val SALES_PERSON = "Sales Person"
    // Legacy aliases retained for full backward compatibility
    const val OWNER = "Owner"
    const val ADMIN = "Admin"
    const val STAFF = "Seller"
    const val FLOOR_STAFF = "Staff"
    const val CASHIER = "Cashier"
    val ALL = listOf(SUPER_ADMIN, BRANCH_MANAGER, SALES_PERSON, OWNER, ADMIN, FLOOR_STAFF, CASHIER, STAFF)
    val STANDARDIZED = listOf(SUPER_ADMIN, BRANCH_MANAGER, SALES_PERSON)

    fun isSuperAdminOrOwner(role: String?): Boolean {
        return role.equals(SUPER_ADMIN, true) ||
            role.equals("super_admin", true) ||
            role.equals(OWNER, true)
    }

    fun isAdminOrOwner(role: String?): Boolean {
        return isSuperAdminOrOwner(role) ||
            role.equals(BRANCH_MANAGER, true) ||
            role.equals("branch_manager", true) ||
            role.equals(ADMIN, true)
    }

    fun isSeller(role: String?): Boolean {
        return role.equals(STAFF, true) ||
            role.equals(SALES_PERSON, true) ||
            role.equals("sales_person", true)
    }

    fun normalizeCanonical(role: String?): String = when {
        isSuperAdminOrOwner(role) -> SUPER_ADMIN
        role.equals(BRANCH_MANAGER, true) || role.equals("branch_manager", true) || role.equals(ADMIN, true) -> BRANCH_MANAGER
        else -> SALES_PERSON
    }
}

object SubscriptionPlan {
    const val TRIAL_14_DAY = "14-Day Free Trial"
    const val BASIC = "Basic (45 Purchases/Mo)"
    const val PRO = "Pro (Unlimited + Full Reports)"
    val ALL = listOf(TRIAL_14_DAY, BASIC, PRO)
}

object ShapathLanguage {
    const val ENGLISH = "English"
    const val HINDI = "Hindi"
    const val BILINGUAL = "Bilingual (Hindi + English)"
    val ALL = listOf(BILINGUAL, ENGLISH, HINDI)
}

@IgnoreExtraProperties
data class Branch(
    var id: String = "",
    var name: String = "",
    var code: String = "",
    var address: String = "",
    var phone: String = "",
    var gstin: String = "",
    var isHeadquarters: Boolean = false,
    var isActive: Boolean = true,
    var createdAt: Long = System.currentTimeMillis()
)

@IgnoreExtraProperties
data class DiagnosticReport(
    var displayOk: Boolean = true,
    var touchOk: Boolean = true,
    var frontCameraOk: Boolean = true,
    var backCameraOk: Boolean = true,
    var micOk: Boolean = true,
    var speakerOk: Boolean = true,
    var earpieceOk: Boolean = true,
    var chargingPortOk: Boolean = true,
    var batteryHealthPercent: Int = 90,
    var wifiBluetoothOk: Boolean = true,
    var biometricsOk: Boolean = true,
    var networkSimOk: Boolean = true,
    var physicalFrameOk: Boolean = true,
    var technicianName: String = "",
    var notes: String = "",
    var checkedAt: Long = System.currentTimeMillis()
) {
    fun passedCount(): Int {
        var count = 0
        if (displayOk) count++
        if (touchOk) count++
        if (frontCameraOk) count++
        if (backCameraOk) count++
        if (micOk) count++
        if (speakerOk) count++
        if (earpieceOk) count++
        if (chargingPortOk) count++
        if (batteryHealthPercent >= 80) count++
        if (wifiBluetoothOk) count++
        if (biometricsOk) count++
        if (networkSimOk) count++
        if (physicalFrameOk) count++
        return count
    }

    fun isOverallPassed(): Boolean {
        return displayOk && touchOk && frontCameraOk && backCameraOk &&
            micOk && speakerOk && earpieceOk && chargingPortOk &&
            wifiBluetoothOk && biometricsOk && networkSimOk
    }
}

@IgnoreExtraProperties
data class PhoneDevice(
    var id: String = "",
    var branchId: String = "",
    var imei: String = "",
    var imei2: String = "",
    var brand: String = "",
    var model: String = "",
    var ram: String = "",
    var storage: String = "",
    var color: String = "",
    var grade: String = DeviceGrade.A,
    var status: String = DeviceStatus.IN_STOCK,
    var readyToSell: Boolean = false,
    var sourceType: String = "Customer", // "Customer" or "Dealer"
    var dealerId: String = "",
    var dealerName: String = "",
    var customerName: String = "",
    var customerPhone: String = "",
    var customerAddress: String = "",
    var kycDocType: String = "Aadhaar",
    var kycDocNumber: String = "",
    var kycComplete: Boolean = false,
    var kycSubmittedAt: Long = System.currentTimeMillis(),
    var kycImageUrls: List<String> = emptyList(),
    var devicePhotoUrls: List<String> = emptyList(),
    var purchaseDocumentUrls: List<String> = emptyList(),
    var sellerSignatureUrl: String = "",
    var shapathGenerated: Boolean = false,
    var shapathPdfUrl: String = "",
    var salePhotoUrls: List<String> = emptyList(),
    var saleDocumentUrls: List<String> = emptyList(),
    var invoicePdfUrl: String = "",
    var hasBox: Boolean = false,
    var hasCharger: Boolean = false,
    var hasBill: Boolean = false,
    var buyPrice: Double = 0.0,
    var originalBuyPrice: Double? = null,
    var lastApprovedRepairCost: Double? = null,
    var repairCost: Double = 0.0,
    var mrp: Double? = null,
    var wholesalePrice: Double? = null,
    var targetSellPrice: Double = 0.0,
    var minSellingPrice: Double = 0.0,
    var soldPrice: Double = 0.0,
    var discount: Double = 0.0,
    var warrantyDays: Int = 7,
    var companyWarranty: String = "",
    var batteryHealthPercent: Int? = null,
    var sku: String = "",
    var lotId: String = "",
    var sourceFileUrl: String = "",
    var discrepancyFlag: Boolean = false,
    var discrepancyNote: String = "",
    var activeTransferId: String = "",
    var activeTransferCode: String = "",
    var paymentMode: String = PaymentMode.CASH,
    var paymentStatus: String = PaymentStatus.PAID,
    var paidAmount: Double = 0.0,
    var cashPaid: Double = 0.0,
    var upiPaid: Double = 0.0,
    var soldToCustomerName: String = "",
    var soldToCustomerPhone: String = "",
    var soldAt: Long = 0L,
    var purchasedAt: Long = System.currentTimeMillis(),
    var diagnosticPassed: Boolean = false,
    var diagnosticReport: DiagnosticReport = DiagnosticReport(),
    var cashifyRateSnapshot: Double? = null,
    var cashifySourceMode: String = "",
    var cashifySyncedAt: Long = 0L,
    var buybackQuoteId: String = "",
    var inventoryTags: List<String> = emptyList(),
    var saleChannel: String = "Customer", // "Customer" or "Dealer"
    var soldToDealerId: String = "",
    var notes: String = ""
) {
    companion object {
        val TRACKING_TAG_PRESETS = listOf(
            "Walk-in KYC",
            "B2B Verified Lot",
            "Ready for Retail",
            "Dealer Liquidation",
            "High Margin",
            "QC Cleared",
            "Box Missing"
        )
    }
    fun totalCost(): Double = buyPrice + repairCost
    fun netProfit(): Double = if (status == DeviceStatus.SOLD) (soldPrice - discount - totalCost()) else 0.0
    fun displayTitle(): String = listOf<String?>(brand, model, storage)
        .filterNotNull()
        .filter { it.isNotBlank() }
        .joinToString(" ")
        .ifBlank { "Mobile Device" }
    fun readyStatusLabel(): String = if (status == DeviceStatus.IN_STOCK && (readyToSell || diagnosticPassed)) "Ready" else "Not Ready"

    @Suppress("USELESS_ELVIS", "UNNECESSARY_SAFE_CALL")
    fun safeDiagnosticReport(): DiagnosticReport {
        val raw: DiagnosticReport? = diagnosticReport
        return if (raw == null) {
            DiagnosticReport()
        } else {
            val safeTech: String? = raw.technicianName
            val safeNotes: String? = raw.notes
            raw.copy(
                batteryHealthPercent = raw.batteryHealthPercent.coerceIn(0, 100),
                technicianName = safeTech ?: "",
                notes = safeNotes ?: ""
            )
        }
    }
}

@IgnoreExtraProperties
data class Transaction(
    var id: String = "",
    var branchId: String = "",
    var type: String = TransactionType.PHONE_SALE,
    var invoiceNumber: String = "",
    var deviceId: String = "",
    var imei: String = "",
    var itemTitle: String = "",
    var partyId: String = "",
    var partyName: String = "",
    var partyPhone: String = "",
    var amount: Double = 0.0,
    var discount: Double = 0.0,
    var costBasis: Double = 0.0,
    var profit: Double = 0.0,
    var paidAmount: Double = 0.0,
    var cashAmount: Double = 0.0,
    var upiAmount: Double = 0.0,
    var dueAmount: Double = 0.0,
    var dueDate: Long = 0L,
    var warrantyDays: Int = 7,
    var gstNumber: String = "",
    var paymentMode: String = PaymentMode.CASH,
    var paymentStatus: String = PaymentStatus.PAID,
    var itemCount: Int = 1,
    var photoUrls: List<String> = emptyList(),
    var documentUrls: List<String> = emptyList(),
    var invoicePdfUrl: String = "",
    var timestamp: Long = System.currentTimeMillis(),
    var notes: String = ""
)

@IgnoreExtraProperties
data class Dealer(
    var id: String = "",
    var branchId: String = "",
    var shopName: String = "",
    var contactPerson: String = "",
    var phone: String = "",
    var address: String = "",
    var gstin: String = "",
    var isVerifiedDealer: Boolean = false,
    var verificationCode: String = "",
    var verifiedBy: String = "",
    var verifiedAt: Long = 0L,
    var totalPurchased: Double = 0.0,
    var totalPaid: Double = 0.0,
    var currentBalance: Double = 0.0,
    var notes: String = "",
    var createdAt: Long = System.currentTimeMillis()
)

@IgnoreExtraProperties
data class LedgerEntry(
    var id: String = "",
    var branchId: String = "",
    var partyType: String = "Dealer", // "Dealer" or "Customer"
    var partyId: String = "",
    var partyName: String = "",
    var partyPhone: String = "",
    var entryType: String = "Credit",
    var amount: Double = 0.0,
    var originalAmount: Double = 0.0,
    var paidTowardDue: Double = 0.0,
    var balanceAfter: Double = 0.0,
    var paymentMode: String = PaymentMode.CASH,
    var referenceId: String = "",
    var imei: String = "",
    var dueDate: Long = 0L,
    var lastPaymentAt: Long = 0L,
    var settled: Boolean = false,
    var description: String = "",
    var timestamp: Long = System.currentTimeMillis()
)

@IgnoreExtraProperties
data class SimSale(
    var id: String = "",
    var branchId: String = "",
    var operatorName: String = "Jio",
    var mobileNumber: String = "",
    var iccid: String = "",
    var planName: String = "",
    var customerName: String = "",
    var customerPhone: String = "",
    var saleAmount: Double = 0.0,
    var commission: Double = 0.0,
    var paymentMode: String = PaymentMode.CASH,
    var timestamp: Long = System.currentTimeMillis(),
    var notes: String = ""
)

@IgnoreExtraProperties
data class PendingItem(
    var id: String = "",
    var branchId: String = "",
    var deviceId: String = "",
    var imei: String = "",
    var deviceTitle: String = "",
    var category: String = PendingCategory.REPAIR_PARTS,
    var description: String = "",
    var assignedTo: String = "",
    var estimatedCost: Double = 0.0,
    var resolved: Boolean = false,
    var createdAt: Long = System.currentTimeMillis(),
    var resolvedAt: Long = 0L
)

@IgnoreExtraProperties
data class StockTransfer(
    var id: String = "",
    var deviceId: String = "",
    var imei: String = "",
    var deviceTitle: String = "",
    var fromBranchId: String = "",
    var fromBranchName: String = "",
    var toBranchId: String = "",
    var toBranchName: String = "",
    var transferredBy: String = "",
    var notes: String = "",
    var timestamp: Long = System.currentTimeMillis()
)

@IgnoreExtraProperties
data class StockAuditRecord(
    var id: String = "",
    var branchId: String = "",
    var branchName: String = "",
    var totalExpected: Int = 0,
    var matchedCount: Int = 0,
    var missingImeis: List<String> = emptyList(),
    var unrecordedImeis: List<String> = emptyList(),
    var auditedBy: String = "",
    var timestamp: Long = System.currentTimeMillis()
)

@IgnoreExtraProperties
data class TacSpec(
    var id: String = "",
    var tac: String = "",
    var brand: String = "",
    var model: String = "",
    var ram: String = "",
    var storage: String = "",
    var color: String = "",
    var baseBuybackPrice: Double = 0.0,
    var typicalRetailPrice: Double = 0.0
)

@IgnoreExtraProperties
data class ShopConfig(
    var id: String = "default",
    var shopName: String = "M K COMMUNICATION",
    var ownerName: String = "Store Owner",
    var gstin: String = "29AABCM1234F1Z5",
    var phone: String = "+91 98450 00111",
    var email: String = "support@mkcommunication.in",
    var address: String = "MG Road, Bengaluru, Karnataka 560001",
    var stateCode: String = "29",
    var openingFloatDefault: Double = 0.0,
    var invoiceFooter: String = "Thank you for your business! Warranty as per invoice terms.",
    var staffPin: String = "1234",
    var defaultWarrantyDays: Int = 7,
    var defaultPrintFormat: String = "A4", // "A4" or "Thermal 80mm"
    var currencySymbol: String = "₹",
    var subscriptionPlan: String = SubscriptionPlan.TRIAL_14_DAY,
    var trialStartedAt: Long = System.currentTimeMillis(),
    var lastBackupAt: Long = 0L
)

object UserApprovalStatus {
    const val PENDING = "pending"
    const val APPROVED = "approved"
    const val REJECTED = "rejected"
    const val DISABLED = "disabled"
}

object SessionStatus {
    const val ACTIVE = "Active"
    const val EXPIRED = "Expired"
    const val LOGGED_OUT = "Logged Out"
    const val REPLACED = "Replaced by New Login"
    const val TERMINATED_BY_ADMIN = "Terminated by Admin"
    const val BLOCKED = "Blocked"
}

@IgnoreExtraProperties
data class StaffUser(
    var id: String = "",
    var name: String = "",
    var email: String = "",
    var phone: String = "",
    var role: String = UserRole.OWNER,
    var roleId: String = "",
    var branchId: String = "ALL",
    var storeId: String = "default",
    var status: String = UserApprovalStatus.APPROVED,
    var pinCode: String = "1234",
    var approvedBy: String = "",
    var approvedAt: Long = 0L,
    var createdAt: Long = System.currentTimeMillis(),
    // Additive Web parity & single-device session fields kept at end to preserve positional constructors
    var isApprovedFlag: Boolean? = null,
    var isCashHandler: Boolean = false,
    var activeSessionId: String = "",
    var activeSessionDevice: String = "",
    var activeSessionBrowser: String = "",
    var activeSessionLocation: String = "",
    var activeSessionLoginAt: Long = 0L,
    var activeSessionLastActivityAt: Long = 0L,
    var sessionEpoch: Int = 0,
    var sessionExpiresAt: Long = 0L,
    var lastLogoutReason: String = "",
    var accountBlocked: Boolean = false,
    var blockedReason: String = "",
    var blockedAt: Long = 0L,
    var blockedBy: String = "",
    var lastLoginAt: Long = 0L,
    // Dual-device slot fields (Super Admin & Branch Manager: 1 Web + 1 Android)
    var activeWebSessionId: String = "",
    var activeWebSessionDevice: String = "",
    var activeWebSessionLocation: String = "",
    var activeWebSessionLoginAt: Long = 0L,
    var activeWebSessionLastActivityAt: Long = 0L,
    var activeAndroidSessionId: String = "",
    var activeAndroidSessionDevice: String = "",
    var activeAndroidSessionLocation: String = "",
    var activeAndroidSessionLoginAt: Long = 0L,
    var activeAndroidSessionLastActivityAt: Long = 0L
) {
    fun isApproved(): Boolean =
        status.equals(UserApprovalStatus.APPROVED, ignoreCase = true) && !accountBlocked
    fun isPending(): Boolean = status.equals(UserApprovalStatus.PENDING, ignoreCase = true)
    fun isRejected(): Boolean =
        status.equals(UserApprovalStatus.REJECTED, ignoreCase = true) ||
            status.equals(UserApprovalStatus.DISABLED, ignoreCase = true)
}

@IgnoreExtraProperties
data class UserSessionRecord(
    var id: String = "",
    var userId: String = "",
    var userName: String = "",
    var userEmail: String = "",
    var role: String = "",
    var branchId: String = "",
    var branchName: String = "",
    var deviceType: String = "Mobile",
    var platform: String = "android",
    var browserName: String = "Android App",
    var osName: String = "Android",
    var deviceLabel: String = "Android / MobiCart App",
    var approxLocation: String = "",
    var loginAt: Long = System.currentTimeMillis(),
    var lastActivityAt: Long = System.currentTimeMillis(),
    var expiresAt: Long = 0L,
    var status: String = SessionStatus.ACTIVE,
    var logoutAt: Long? = null,
    var logoutReason: String = "",
    var sessionEpoch: Int = 1
)

@IgnoreExtraProperties
data class RoleTimeoutConfig(
    var superAdmin: Int = 0,
    var branchManager: Int = 0,
    var salesPerson: Int = 0
)

@IgnoreExtraProperties
data class SecurityPolicyConfig(
    var id: String = "policy",
    var singleDeviceEnabled: Boolean = true,
    var otpEnabled: Boolean = false,
    var roleTimeoutsMinutes: RoleTimeoutConfig = RoleTimeoutConfig(),
    var failedLoginMaxAttempts: Int = 5,
    var failedLoginLockoutMinutes: Int = 15,
    var passwordMinLength: Int = 10,
    var requireStrongPassword: Boolean = true,
    var updatedAt: Long = 0L,
    var updatedBy: String = ""
)

@IgnoreExtraProperties
data class SecurityAuditEvent(
    var id: String = "",
    var eventType: String = "",
    var userId: String = "",
    var userName: String = "",
    var userEmail: String = "",
    var role: String = "",
    var branchId: String = "",
    var actorId: String = "",
    var actorName: String = "",
    var actorRole: String = "",
    var sessionId: String = "",
    var deviceLabel: String = "",
    var details: String = "",
    var timestamp: Long = System.currentTimeMillis()
)

data class PendingSessionConflict(
    val uid: String,
    val user: StaffUser,
    val existingSessionId: String,
    val deviceLabel: String,
    val lastActivityAt: Long,
    val approxLocation: String = "",
    val dualDeviceAllowed: Boolean = false
)

object ReminderCategory {
    const val MISSING_ACCESSORY_COLLECT = "Accessory Collect"
    const val MISSING_ACCESSORY_HANDOVER = "Accessory Handover"
    const val PARTIAL_PAYMENT = "Partial Payment"
    const val FOLLOW_UP = "Follow-up"
    val ALL = listOf(MISSING_ACCESSORY_COLLECT, MISSING_ACCESSORY_HANDOVER, PARTIAL_PAYMENT, FOLLOW_UP)
}

data class BuySellReminderDraft(
    val category: String = ReminderCategory.FOLLOW_UP,
    val scheduledAt: Long = System.currentTimeMillis() + 86_400_000L,
    val notes: String = ""
)

@IgnoreExtraProperties
data class FollowUpReminder(
    var id: String = "",
    var branchId: String = "",
    var module: String = "General", // Buy Phone, Sell Phone, Dealer Buy, Dues Management, Partial Due Payments, KYC Register, Notifications
    var category: String = ReminderCategory.FOLLOW_UP,
    var title: String = "",
    var partyName: String = "",
    var partyPhone: String = "",
    var imei: String = "",
    var referenceId: String = "",
    var scheduledAt: Long = System.currentTimeMillis() + 86_400_000L,
    var completed: Boolean = false,
    var approved: Boolean = false,
    var completedAt: Long = 0L,
    var notes: String = "",
    var createdBy: String = "",
    var createdAt: Long = System.currentTimeMillis()
)

@IgnoreExtraProperties
data class AppNotification(
    var id: String = "",
    var branchId: String = "ALL",
    var title: String = "",
    var message: String = "",
    var type: String = "ALERT", // SALE, BUY, REPAIR_DONE, TRANSFER, REMINDER, APPROVAL, BROADCAST
    var referenceId: String = "",
    var createdBy: String = "",
    var createdByUserId: String = "",
    var createdAt: Long = System.currentTimeMillis(),
    var readByUserIds: List<String> = emptyList()
)

data class CustomerSummary(
    val name: String,
    val phone: String,
    val address: String,
    val devicesSoldToCount: Int,
    val devicesBoughtFromCount: Int,
    val totalSpend: Double,
    val pendingDue: Double
)

object CashifySourceMode {
    const val AUTO_SYNC = "AUTO_SYNC"
    const val MANUAL_WEBVIEW = "MANUAL_WEBVIEW"
    const val UNAVAILABLE = "UNAVAILABLE"
}

@IgnoreExtraProperties
data class BuybackDeductionChecklist(
    var screenOk: Boolean = true,
    var bodyOk: Boolean = true,
    var cameraOk: Boolean = true,
    var batteryOk: Boolean = true,
    var hasBox: Boolean = true,
    var hasCharger: Boolean = true,
    var hasBill: Boolean = false
)

@IgnoreExtraProperties
data class CashifyMarketRate(
    var id: String = "",
    var skuId: String = "",
    var brand: String = "",
    var model: String = "",
    var storage: String = "",
    var conditionGrade: String = DeviceGrade.A,
    var cashifySlug: String = "",
    var rateAmount: Double = 0.0,
    var sourceMode: String = CashifySourceMode.AUTO_SYNC,
    var fetchedAt: Long = System.currentTimeMillis(),
    var ttlExpiresAt: Long = System.currentTimeMillis() + 6 * 3_600_000L,
    var rawPayloadHash: String = "",
    var quoteReferenceUrl: String = "https://www.cashify.in/sell-old-mobile-phone"
) {
    fun isStale(nowMillis: Long = System.currentTimeMillis()): Boolean =
        sourceMode == CashifySourceMode.UNAVAILABLE || ttlExpiresAt < nowMillis || (nowMillis - fetchedAt) > 86_400_000L
}

@IgnoreExtraProperties
data class BuybackQuote(
    var id: String = "",
    var branchId: String = "",
    var deviceId: String = "",
    var imei: String = "",
    var brand: String = "",
    var model: String = "",
    var ram: String = "",
    var storage: String = "",
    var conditionGrade: String = DeviceGrade.A,
    var deductionChecklist: BuybackDeductionChecklist = BuybackDeductionChecklist(),
    var internalOfferAmount: Double = 0.0,
    var internalPricingRuleId: String = "MK-RULE-V1",
    var adminFloorMinSellingPrice: Double = 0.0,
    var cashifyRateAmount: Double? = null,
    var cashifySourceMode: String = CashifySourceMode.UNAVAILABLE,
    var cashifySyncedAt: Long = 0L,
    var cashifySyncedAtIso: String = "",
    var cashifyQuoteReferenceUrl: String = "https://www.cashify.in/sell-old-mobile-phone",
    var selectedMode: String = CashifySourceMode.AUTO_SYNC,
    var adminOverrideAmount: Double? = null,
    var overrideLocked: Boolean = true,
    var capturedByUserId: String = "",
    var createdAt: Long = System.currentTimeMillis()
)
