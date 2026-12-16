package com.mobicart.data.model

import com.google.firebase.firestore.DocumentId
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
}

object DeviceStatus {
    const val IN_STOCK = "In Stock"
    const val IN_REPAIR = "In Repair"
    const val RESERVED = "Reserved"
    const val SOLD = "Sold"
    val ALL = listOf(IN_STOCK, IN_REPAIR, RESERVED, SOLD)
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
    const val BANK = "Bank"
    val ALL = listOf(CASH, UPI, BANK)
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
    const val OWNER = "Owner"
    const val ADMIN = "Admin"
    const val STAFF = "Staff"
    val ALL = listOf(OWNER, ADMIN, STAFF)
}

@IgnoreExtraProperties
data class Branch(
    @DocumentId var id: String = "",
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
    @DocumentId var id: String = "",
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
    var kycImageUrls: List<String> = emptyList(),
    var devicePhotoUrls: List<String> = emptyList(),
    var hasBox: Boolean = false,
    var hasCharger: Boolean = false,
    var hasBill: Boolean = false,
    var buyPrice: Double = 0.0,
    var repairCost: Double = 0.0,
    var targetSellPrice: Double = 0.0,
    var soldPrice: Double = 0.0,
    var discount: Double = 0.0,
    var paymentMode: String = PaymentMode.CASH,
    var paymentStatus: String = PaymentStatus.PAID,
    var paidAmount: Double = 0.0,
    var soldToCustomerName: String = "",
    var soldToCustomerPhone: String = "",
    var soldAt: Long = 0L,
    var purchasedAt: Long = System.currentTimeMillis(),
    var diagnosticPassed: Boolean = false,
    var diagnosticReport: DiagnosticReport = DiagnosticReport(),
    var notes: String = ""
) {
    fun totalCost(): Double = buyPrice + repairCost
    fun netProfit(): Double = if (status == DeviceStatus.SOLD) (soldPrice - discount - totalCost()) else 0.0
    fun displayTitle(): String = listOf(brand, model, storage).filter { it.isNotBlank() }.joinToString(" ")
}

@IgnoreExtraProperties
data class Transaction(
    @DocumentId var id: String = "",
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
    var dueAmount: Double = 0.0,
    var dueDate: Long = 0L,
    var paymentMode: String = PaymentMode.CASH,
    var paymentStatus: String = PaymentStatus.PAID,
    var itemCount: Int = 1,
    var timestamp: Long = System.currentTimeMillis(),
    var notes: String = ""
)

@IgnoreExtraProperties
data class Dealer(
    @DocumentId var id: String = "",
    var branchId: String = "",
    var shopName: String = "",
    var contactPerson: String = "",
    var phone: String = "",
    var address: String = "",
    var gstin: String = "",
    var totalPurchased: Double = 0.0,
    var totalPaid: Double = 0.0,
    var currentBalance: Double = 0.0, // Positive = payable to dealer
    var notes: String = "",
    var createdAt: Long = System.currentTimeMillis()
)

@IgnoreExtraProperties
data class LedgerEntry(
    @DocumentId var id: String = "",
    var branchId: String = "",
    var partyType: String = "Dealer", // "Dealer" or "Customer"
    var partyId: String = "",
    var partyName: String = "",
    var partyPhone: String = "",
    var entryType: String = "Credit", // "Debit" (payment made / received) or "Credit" (purchase payable / customer receivable)
    var amount: Double = 0.0,
    var balanceAfter: Double = 0.0,
    var paymentMode: String = PaymentMode.CASH,
    var referenceId: String = "",
    var imei: String = "",
    var dueDate: Long = 0L,
    var settled: Boolean = false,
    var description: String = "",
    var timestamp: Long = System.currentTimeMillis()
)

@IgnoreExtraProperties
data class SimSale(
    @DocumentId var id: String = "",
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
    @DocumentId var id: String = "",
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
    @DocumentId var id: String = "",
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
    @DocumentId var id: String = "",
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
    @DocumentId var id: String = "", // 8-digit TAC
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
    @DocumentId var id: String = "default",
    var shopName: String = "MobiCart Retail & Buyback",
    var ownerName: String = "Store Owner",
    var gstin: String = "29AABCM1234F1Z5",
    var phone: String = "+91 98450 00111",
    var email: String = "support@mobicart.in",
    var address: String = "MG Road, Bengaluru, Karnataka 560001",
    var invoiceFooter: String = "Thank you for choosing MobiCart! Warranty as per invoice terms.",
    var staffPin: String = "1234",
    var currencySymbol: String = "₹"
)

@IgnoreExtraProperties
data class StaffUser(
    @DocumentId var id: String = "",
    var name: String = "",
    var email: String = "",
    var role: String = UserRole.OWNER,
    var branchId: String = "ALL", // "ALL" for Owner/Admin, specific branchId for Staff
    var status: String = "approved",
    var pinCode: String = "1234",
    var createdAt: Long = System.currentTimeMillis()
)
