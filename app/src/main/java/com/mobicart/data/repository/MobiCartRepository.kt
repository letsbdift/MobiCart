package com.mobicart.data.repository

import com.mobicart.data.model.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MobiCartRepository @Inject constructor(
    private val genericRepo: GenericRepository
) {
    val branchesFlow: Flow<List<Branch>> = genericRepo.getCollection(Collections.BRANCHES)
    val devicesFlow: Flow<List<PhoneDevice>> = genericRepo.getCollection(Collections.DEVICES)
    val transactionsFlow: Flow<List<Transaction>> = genericRepo.getCollection(Collections.TRANSACTIONS)
    val dealersFlow: Flow<List<Dealer>> = genericRepo.getCollection(Collections.DEALERS)
    val ledgerEntriesFlow: Flow<List<LedgerEntry>> = genericRepo.getCollection(Collections.LEDGER_ENTRIES)
    val simSalesFlow: Flow<List<SimSale>> = genericRepo.getCollection(Collections.SIM_SALES)
    val pendingItemsFlow: Flow<List<PendingItem>> = genericRepo.getCollection(Collections.PENDING_ITEMS)
    val stockTransfersFlow: Flow<List<StockTransfer>> = genericRepo.getCollection(Collections.STOCK_TRANSFERS)
    val stockAuditsFlow: Flow<List<StockAuditRecord>> = genericRepo.getCollection(Collections.STOCK_AUDITS)
    val tacSpecsFlow: Flow<List<TacSpec>> = genericRepo.getCollection(Collections.TAC_CATALOG)
    val usersFlow: Flow<List<StaffUser>> = genericRepo.getCollection(Collections.USERS)
    val rolesFlow: Flow<List<RoleDefinition>> = genericRepo.getCollection(Collections.ROLES)
    val followUpsFlow: Flow<List<FollowUpReminder>> = genericRepo.getCollection(Collections.FOLLOW_UPS)
    val appNotificationsFlow: Flow<List<AppNotification>> = genericRepo.getCollection(Collections.APP_NOTIFICATIONS)
    val cashifyRatesFlow: Flow<List<CashifyMarketRate>> = genericRepo.getCollection(Collections.CASHIFY_RATES)
    val buybackQuotesFlow: Flow<List<BuybackQuote>> = genericRepo.getCollection(Collections.BUYBACK_QUOTES)

    val shopConfigFlow: Flow<ShopConfig> = genericRepo.getCollection<ShopConfig>(Collections.SHOP_CONFIG)
        .map { list -> list.firstOrNull() ?: ShopConfig() }

    /**
     * Backend-level authorization enforcement: validates module permission AND branch access
     * before executing any write operation.
     */
    fun authorizeModule(
        user: StaffUser?,
        role: RoleDefinition?,
        module: AppModuleKey,
        action: PermissionAction,
        targetBranchId: String? = null
    ): Result<Unit> {
        if (user == null) {
            return Result.failure(SecurityException("Unauthorized: user is not signed in."))
        }
        val activeRole = role ?: DefaultRoles.resolveRoleForUser(user, DefaultRoles.builtInList)
        if (!activeRole.hasModulePermission(module, action)) {
            return Result.failure(
                SecurityException("Access Denied: ${activeRole.name} lacks ${action.label} permission on ${module.displayName}.")
            )
        }
        if (!targetBranchId.isNullOrBlank() &&
            targetBranchId != "ALL" &&
            !activeRole.allowsAllBranches() &&
            user.branchId != "ALL" &&
            user.branchId.isNotBlank() &&
            user.branchId != targetBranchId
        ) {
            return Result.failure(
                SecurityException("Branch Access Denied: restricted to branch ${user.branchId}.")
            )
        }
        return Result.success(Unit)
    }

    fun authorizeCalendar(
        user: StaffUser?,
        role: RoleDefinition?,
        action: CalendarPermissionAction,
        targetBranchId: String? = null
    ): Result<Unit> {
        if (user == null) {
            return Result.failure(SecurityException("Unauthorized: user is not signed in."))
        }
        val activeRole = role ?: DefaultRoles.resolveRoleForUser(user, DefaultRoles.builtInList)
        if (!activeRole.calendarPermissions.allows(action)) {
            return Result.failure(
                SecurityException("Calendar Permission Denied: ${activeRole.name} cannot ${action.label}.")
            )
        }
        if (!targetBranchId.isNullOrBlank() &&
            targetBranchId != "ALL" &&
            !activeRole.allowsAllBranches() &&
            user.branchId != "ALL" &&
            user.branchId.isNotBlank() &&
            user.branchId != targetBranchId
        ) {
            return Result.failure(
                SecurityException("Branch Access Denied for calendar action.")
            )
        }
        return Result.success(Unit)
    }

    suspend fun saveShopConfig(config: ShopConfig): Result<Unit> =
        genericRepo.setDocument(Collections.SHOP_CONFIG, config.id.ifBlank { "default" }, config)

    suspend fun saveBranch(branch: Branch): Result<String> {
        return if (branch.id.isBlank()) {
            genericRepo.addDocument(Collections.BRANCHES, branch)
        } else {
            genericRepo.setDocument(Collections.BRANCHES, branch.id, branch).map { branch.id }
        }
    }

    suspend fun saveRoleDefinition(role: RoleDefinition): Result<String> {
        val id = role.id.ifBlank { "role-${UUID.randomUUID().toString().take(8)}" }
        return genericRepo.setDocument(Collections.ROLES, id, role.copy(id = id)).map { id }
    }

    suspend fun deleteRoleDefinition(roleId: String): Result<Unit> =
        genericRepo.deleteDocument(Collections.ROLES, roleId)

    suspend fun saveStaffUser(user: StaffUser): Result<String> {
        val id = user.id.ifBlank { "user-${UUID.randomUUID().toString().take(8)}" }
        return genericRepo.setDocument(Collections.USERS, id, user.copy(id = id)).map { id }
    }

    fun authorizeUserApproval(
        actor: StaffUser?,
        actorRole: RoleDefinition?,
        targetBranchId: String? = null
    ): Result<Unit> {
        if (actor == null || !actor.isApproved()) {
            return Result.failure(SecurityException("Unauthorized: approved Admin session required."))
        }
        val resolved = actorRole ?: DefaultRoles.resolveRoleForUser(actor, DefaultRoles.builtInList)
        if (!UserRole.isAdminOrOwner(actor.role) && !UserRole.isAdminOrOwner(resolved.name)) {
            return Result.failure(SecurityException("Only Admins or Owners can approve or reject signups."))
        }
        if (!targetBranchId.isNullOrBlank() &&
            !resolved.allowsAllBranches() &&
            actor.branchId != "ALL" &&
            actor.branchId.isNotBlank() &&
            (targetBranchId == "ALL" || targetBranchId != actor.branchId)
        ) {
            return Result.failure(SecurityException("Branch Admin can only approve users into their own branch."))
        }
        return Result.success(Unit)
    }

    suspend fun approveUser(
        targetUser: StaffUser,
        assignedRole: RoleDefinition,
        branchId: String,
        actor: StaffUser?,
        actorRole: RoleDefinition?
    ): Result<StaffUser> {
        authorizeUserApproval(actor, actorRole, branchId)
            .onFailure { return Result.failure(it) }
        val resolvedBranch = branchId.ifBlank {
            if (assignedRole.allowsAllBranches()) "ALL" else actor?.branchId?.takeIf { it.isNotBlank() && it != "ALL" } ?: ""
        }
        val updated = targetUser.copy(
            status = UserApprovalStatus.APPROVED,
            role = assignedRole.name,
            roleId = assignedRole.id,
            branchId = resolvedBranch,
            approvedBy = actor?.name ?: "Admin",
            approvedAt = System.currentTimeMillis()
        )
        return genericRepo.setDocument(Collections.USERS, updated.id, updated).map { updated }
    }

    suspend fun rejectUser(
        targetUser: StaffUser,
        actor: StaffUser?,
        actorRole: RoleDefinition?
    ): Result<StaffUser> {
        authorizeUserApproval(actor, actorRole)
            .onFailure { return Result.failure(it) }
        val updated = targetUser.copy(
            status = UserApprovalStatus.REJECTED,
            approvedBy = actor?.name ?: "Admin",
            approvedAt = System.currentTimeMillis()
        )
        return genericRepo.setDocument(Collections.USERS, updated.id, updated).map { updated }
    }

    suspend fun saveDealer(dealer: Dealer): Result<String> {
        return if (dealer.id.isBlank()) {
            genericRepo.addDocument(Collections.DEALERS, dealer)
        } else {
            genericRepo.setDocument(Collections.DEALERS, dealer.id, dealer).map { dealer.id }
        }
    }

    suspend fun findDuplicateActiveDevice(imei: String): PhoneDevice? {
        val clean = imei.filter { it.isDigit() }
        if (clean.isBlank()) return null
        val list = devicesFlow.first()
        return list.firstOrNull { it.imei == clean && it.status != DeviceStatus.SOLD }
    }

    suspend fun saveTacSpecIfNeeded(device: PhoneDevice) {
        val digits = device.imei.filter { it.isDigit() }
        if (digits.length < 8 || device.model.isBlank()) return
        val tac = digits.substring(0, 8)
        val spec = TacSpec(
            id = tac,
            tac = tac,
            brand = device.brand,
            model = device.model,
            ram = device.ram,
            storage = device.storage,
            color = device.color,
            baseBuybackPrice = device.buyPrice,
            typicalRetailPrice = device.targetSellPrice
        )
        genericRepo.setDocument(Collections.TAC_CATALOG, tac, spec)
    }

    suspend fun buyPhoneFromCustomer(
        device: PhoneDevice,
        actor: StaffUser? = null,
        actorRole: RoleDefinition? = null
    ): Result<String> {
        if (actor != null) {
            authorizeModule(actor, actorRole, AppModuleKey.BUY_PHONE, PermissionAction.CREATE, device.branchId)
                .onFailure { return Result.failure(it) }
        }
        findDuplicateActiveDevice(device.imei)?.let { dup ->
            return Result.failure(IllegalStateException("Duplicate IMEI! ${dup.displayTitle()} is already in ${dup.status}."))
        }

        val sanitizedDevice = device.copy(
            devicePhotoUrls = device.devicePhotoUrls.orEmpty().filter { it.isNotBlank() }.distinct(),
            kycImageUrls = device.kycImageUrls.orEmpty().filter { it.isNotBlank() }.distinct(),
            purchaseDocumentUrls = device.purchaseDocumentUrls.orEmpty().filter { it.isNotBlank() }.distinct(),
            sellerSignatureUrl = device.sellerSignatureUrl.trim()
        )
        val deviceResult = genericRepo.addDocument(Collections.DEVICES, sanitizedDevice)
        val deviceId = deviceResult.getOrElse { return Result.failure(it) }
        val savedDevice = sanitizedDevice.copy(id = deviceId)

        saveTacSpecIfNeeded(savedDevice)

        val dueAmount = (savedDevice.buyPrice - savedDevice.paidAmount).coerceAtLeast(0.0)
        val invNo = "PUR-${savedDevice.branchId.takeLast(4).uppercase()}-${(1000..9999).random()}"

        val txn = Transaction(
            branchId = savedDevice.branchId,
            type = TransactionType.CUSTOMER_BUY,
            invoiceNumber = invNo,
            deviceId = deviceId,
            imei = savedDevice.imei,
            itemTitle = savedDevice.displayTitle(),
            partyName = savedDevice.customerName,
            partyPhone = savedDevice.customerPhone,
            amount = savedDevice.buyPrice,
            paidAmount = savedDevice.paidAmount,
            cashAmount = savedDevice.cashPaid,
            upiAmount = savedDevice.upiPaid,
            dueAmount = dueAmount,
            paymentMode = savedDevice.paymentMode,
            paymentStatus = savedDevice.paymentStatus,
            photoUrls = (savedDevice.devicePhotoUrls + savedDevice.kycImageUrls).distinct(),
            documentUrls = savedDevice.purchaseDocumentUrls,
            timestamp = savedDevice.purchasedAt,
            notes = savedDevice.notes
        )
        genericRepo.addDocument(Collections.TRANSACTIONS, txn)

        if (dueAmount > 0.0) {
            genericRepo.addDocument(
                Collections.LEDGER_ENTRIES,
                LedgerEntry(
                    branchId = savedDevice.branchId,
                    partyType = "CustomerBuyDue",
                    partyId = savedDevice.customerPhone.ifBlank { savedDevice.customerName },
                    partyName = savedDevice.customerName,
                    partyPhone = savedDevice.customerPhone,
                    entryType = "Credit",
                    amount = dueAmount,
                    originalAmount = dueAmount,
                    balanceAfter = dueAmount,
                    paymentMode = savedDevice.paymentMode,
                    referenceId = deviceId,
                    imei = savedDevice.imei,
                    dueDate = savedDevice.purchasedAt + 7L * 86_400_000L,
                    timestamp = savedDevice.purchasedAt,
                    description = "Balance payable to seller for ${savedDevice.displayTitle()}"
                )
            )
        }

        if (!savedDevice.kycComplete) {
            genericRepo.addDocument(
                Collections.PENDING_ITEMS,
                PendingItem(
                    branchId = savedDevice.branchId,
                    deviceId = deviceId,
                    imei = savedDevice.imei,
                    deviceTitle = savedDevice.displayTitle(),
                    category = PendingCategory.INCOMPLETE_KYC,
                    description = "Customer KYC pending for ${savedDevice.customerName}"
                )
            )
        }

        if (!savedDevice.hasBox || !savedDevice.hasCharger) {
            val missing = buildList {
                if (!savedDevice.hasBox) add("Box")
                if (!savedDevice.hasCharger) add("Charger")
            }.joinToString(" & ")
            genericRepo.addDocument(
                Collections.PENDING_ITEMS,
                PendingItem(
                    branchId = savedDevice.branchId,
                    deviceId = deviceId,
                    imei = savedDevice.imei,
                    deviceTitle = savedDevice.displayTitle(),
                    category = PendingCategory.MISSING_ACCESSORIES,
                    description = "Missing accessories: $missing"
                )
            )
        }

        return Result.success(deviceId)
    }

    suspend fun bulkDealerBuy(
        dealer: Dealer,
        branchId: String,
        devices: List<PhoneDevice>,
        paidNow: Double,
        paymentMode: String,
        dueDate: Long,
        transactionDate: Long = System.currentTimeMillis(),
        actor: StaffUser? = null,
        actorRole: RoleDefinition? = null
    ): Result<String> {
        if (actor != null) {
            authorizeModule(actor, actorRole, AppModuleKey.DEALER_BUY, PermissionAction.CREATE, branchId)
                .onFailure { return Result.failure(it) }
        }
        if (devices.isEmpty()) return Result.failure(IllegalArgumentException("No devices in dealer batch"))
        val totalBatchCost = devices.sumOf { it.buyPrice }
        val clampedPaid = paidNow.coerceIn(0.0, totalBatchCost)
        val dueAmount = (totalBatchCost - clampedPaid).coerceAtLeast(0.0)
        val cashOutflow = if (paymentMode == PaymentMode.CASH) clampedPaid else 0.0
        val upiOutflow = if (paymentMode == PaymentMode.UPI) clampedPaid else 0.0
        val batchNo = "B2B-${branchId.takeLast(4).uppercase()}-${(100..999).random()}"

        devices.forEach { d ->
            val ratio = if (totalBatchCost > 0.0) d.buyPrice / totalBatchCost else 1.0 / devices.size
            val prepared = d.copy(
                branchId = branchId,
                sourceType = "Dealer",
                dealerId = dealer.id,
                dealerName = dealer.shopName,
                kycComplete = true,
                purchasedAt = transactionDate,
                paymentMode = paymentMode,
                paymentStatus = when {
                    dueAmount <= 0.0 -> PaymentStatus.PAID
                    clampedPaid <= 0.0 -> PaymentStatus.DUE
                    else -> PaymentStatus.PARTIAL
                },
                paidAmount = clampedPaid * ratio,
                cashPaid = cashOutflow * ratio,
                upiPaid = upiOutflow * ratio
            )
            genericRepo.addDocument(Collections.DEVICES, prepared)
            saveTacSpecIfNeeded(prepared)
        }

        val txn = Transaction(
            branchId = branchId,
            type = TransactionType.DEALER_BUY,
            invoiceNumber = batchNo,
            imei = devices.first().imei,
            itemTitle = "${dealer.shopName} Lot (${devices.size} Units)",
            partyId = dealer.id,
            partyName = dealer.shopName,
            partyPhone = dealer.phone,
            amount = totalBatchCost,
            paidAmount = clampedPaid,
            cashAmount = cashOutflow,
            upiAmount = upiOutflow,
            dueAmount = dueAmount,
            dueDate = dueDate,
            paymentMode = paymentMode,
            paymentStatus = when {
                dueAmount <= 0.0 -> PaymentStatus.PAID
                clampedPaid <= 0.0 -> PaymentStatus.DUE
                else -> PaymentStatus.PARTIAL
            },
            itemCount = devices.size,
            timestamp = transactionDate
        )
        val txnId = genericRepo.addDocument(Collections.TRANSACTIONS, txn).getOrDefault(UUID.randomUUID().toString())

        val newBalance = dealer.currentBalance + dueAmount
        genericRepo.updateDocument(
            Collections.DEALERS,
            dealer.id,
            dealer.copy(
                totalPurchased = dealer.totalPurchased + totalBatchCost,
                totalPaid = dealer.totalPaid + clampedPaid,
                currentBalance = newBalance
            )
        )

        if (dueAmount > 0.0) {
            genericRepo.addDocument(
                Collections.LEDGER_ENTRIES,
                LedgerEntry(
                    branchId = branchId,
                    partyType = "Dealer",
                    partyId = dealer.id,
                    partyName = dealer.shopName,
                    partyPhone = dealer.phone,
                    entryType = "Credit",
                    amount = dueAmount,
                    originalAmount = dueAmount,
                    paidTowardDue = clampedPaid,
                    balanceAfter = newBalance,
                    paymentMode = paymentMode,
                    referenceId = txnId,
                    dueDate = dueDate,
                    settled = false,
                    timestamp = transactionDate,
                    description = "Bulk Purchase $batchNo (${devices.size} phones • Bal payable)"
                )
            )
        }

        if (clampedPaid > 0.0) {
            genericRepo.addDocument(
                Collections.LEDGER_ENTRIES,
                LedgerEntry(
                    branchId = branchId,
                    partyType = "Dealer",
                    partyId = dealer.id,
                    partyName = dealer.shopName,
                    partyPhone = dealer.phone,
                    entryType = "Debit",
                    amount = clampedPaid,
                    balanceAfter = newBalance,
                    paymentMode = paymentMode,
                    referenceId = txnId,
                    settled = true,
                    timestamp = transactionDate,
                    description = "Upfront payment against $batchNo"
                )
            )
        }

        return Result.success(batchNo)
    }

    suspend fun sellPhone(
        device: PhoneDevice,
        customerName: String,
        customerPhone: String,
        sellingPrice: Double,
        discount: Double,
        paidAmount: Double,
        cashAmount: Double,
        upiAmount: Double,
        paymentMode: String,
        dueDate: Long,
        warrantyDays: Int,
        gstNumber: String,
        enforceMinPriceForSeller: Boolean,
        sellingDate: Long = System.currentTimeMillis(),
        saleChannel: String = "Customer",
        soldToDealerId: String = "",
        salePhotoUrls: List<String> = emptyList(),
        saleDocumentUrls: List<String> = emptyList(),
        actor: StaffUser? = null,
        actorRole: RoleDefinition? = null
    ): Result<Transaction> {
        if (actor != null) {
            authorizeModule(actor, actorRole, AppModuleKey.SELL_PHONE, PermissionAction.CREATE, device.branchId)
                .onFailure { return Result.failure(it) }
        }
        if (device.status == DeviceStatus.SOLD) {
            return Result.failure(IllegalStateException("This device (${device.imei}) is already marked as Sold."))
        }
        val netSelling = (sellingPrice - discount).coerceAtLeast(0.0)
        if (enforceMinPriceForSeller && device.minSellingPrice > 0.0 && netSelling < device.minSellingPrice) {
            return Result.failure(
                IllegalArgumentException(
                    "Cannot sell below Admin Minimum Price (₹${device.minSellingPrice.toLong()})"
                )
            )
        }

        val dueAmount = (netSelling - paidAmount).coerceAtLeast(0.0)
        val costBasis = device.totalCost()
        val netProfit = netSelling - costBasis
        val payStatus = when {
            dueAmount <= 0.0 -> PaymentStatus.PAID
            paidAmount <= 0.0 -> PaymentStatus.DUE
            else -> PaymentStatus.PARTIAL
        }

        val updatedTags = if (saleChannel == "Dealer") {
            (device.inventoryTags + "Dealer Liquidation").distinct()
        } else {
            device.inventoryTags
        }
        val updatedDevice = device.copy(
            status = DeviceStatus.SOLD,
            readyToSell = false,
            soldPrice = sellingPrice,
            discount = discount,
            warrantyDays = warrantyDays,
            soldToCustomerName = customerName,
            soldToCustomerPhone = customerPhone,
            saleChannel = saleChannel,
            soldToDealerId = soldToDealerId,
            inventoryTags = updatedTags,
            paymentMode = paymentMode,
            paymentStatus = payStatus,
            paidAmount = paidAmount,
            cashPaid = cashAmount,
            upiPaid = upiAmount,
            salePhotoUrls = (device.salePhotoUrls + salePhotoUrls).filter { it.isNotBlank() }.distinct(),
            saleDocumentUrls = (device.saleDocumentUrls + saleDocumentUrls).filter { it.isNotBlank() }.distinct(),
            soldAt = sellingDate
        )
        genericRepo.updateDocument(Collections.DEVICES, device.id, updatedDevice)

        val invoiceNo = "INV-${device.branchId.takeLast(4).uppercase()}-${(1000..9999).random()}"
        val txn = Transaction(
            branchId = device.branchId,
            type = TransactionType.PHONE_SALE,
            invoiceNumber = invoiceNo,
            deviceId = device.id,
            imei = device.imei,
            itemTitle = device.displayTitle(),
            partyName = customerName,
            partyPhone = customerPhone,
            amount = netSelling,
            discount = discount,
            costBasis = costBasis,
            profit = netProfit,
            paidAmount = paidAmount,
            cashAmount = cashAmount,
            upiAmount = upiAmount,
            dueAmount = dueAmount,
            dueDate = dueDate,
            warrantyDays = warrantyDays,
            gstNumber = gstNumber,
            paymentMode = paymentMode,
            paymentStatus = payStatus,
            photoUrls = (device.devicePhotoUrls + salePhotoUrls).filter { it.isNotBlank() }.distinct(),
            documentUrls = saleDocumentUrls.filter { it.isNotBlank() }.distinct(),
            timestamp = sellingDate
        )
        val txnId = genericRepo.addDocument(Collections.TRANSACTIONS, txn).getOrDefault("")

        if (dueAmount > 0.0) {
            genericRepo.addDocument(
                Collections.LEDGER_ENTRIES,
                LedgerEntry(
                    branchId = device.branchId,
                    partyType = "Customer",
                    partyId = soldToDealerId.ifBlank { customerPhone.ifBlank { customerName } },
                    partyName = customerName,
                    partyPhone = customerPhone,
                    entryType = "Credit",
                    amount = dueAmount,
                    originalAmount = dueAmount,
                    balanceAfter = dueAmount,
                    paymentMode = paymentMode,
                    referenceId = txnId,
                    imei = device.imei,
                    dueDate = dueDate,
                    settled = false,
                    timestamp = sellingDate,
                    description = "Balance receivable on ${device.displayTitle()} ($invoiceNo)"
                )
            )
        }

        return Result.success(txn.copy(id = txnId))
    }

    suspend fun sellDealerLot(
        lotItems: List<Pair<PhoneDevice, Double>>,
        dealerName: String,
        dealerPhone: String,
        discount: Double,
        paidAmount: Double,
        cashAmount: Double,
        upiAmount: Double,
        paymentMode: String,
        dueDate: Long,
        warrantyDays: Int,
        gstNumber: String,
        enforceMinPriceForSeller: Boolean,
        sellingDate: Long = System.currentTimeMillis(),
        soldToDealerId: String = "",
        salePhotoUrls: List<String> = emptyList(),
        saleDocumentUrls: List<String> = emptyList(),
        actor: StaffUser? = null,
        actorRole: RoleDefinition? = null
    ): Result<Transaction> {
        if (lotItems.isEmpty()) {
            return Result.failure(IllegalArgumentException("Select at least one phone for Dealer B2B Lot sale."))
        }
        if (actor != null) {
            lotItems.map { it.first.branchId }.distinct().forEach { bId ->
                authorizeModule(actor, actorRole, AppModuleKey.SELL_PHONE, PermissionAction.CREATE, bId)
                    .onFailure { return Result.failure(it) }
            }
        }
        val soldAlready = lotItems.firstOrNull { it.first.status == DeviceStatus.SOLD }
        if (soldAlready != null) {
            return Result.failure(IllegalStateException("Device ${soldAlready.first.displayTitle()} (${soldAlready.first.imei}) is already marked as Sold."))
        }
        val invalidPrice = lotItems.firstOrNull { it.second <= 0.0 }
        if (invalidPrice != null) {
            return Result.failure(IllegalArgumentException("Enter a valid selling price for ${invalidPrice.first.displayTitle()}."))
        }

        val grossTotal = lotItems.sumOf { it.second }
        val effectiveDiscount = discount.coerceIn(0.0, grossTotal)
        lotItems.forEach { (device, unitPrice) ->
            val ratio = if (grossTotal > 0.0) unitPrice / grossTotal else 0.0
            val unitNet = (unitPrice - effectiveDiscount * ratio).coerceAtLeast(0.0)
            if (enforceMinPriceForSeller && device.minSellingPrice > 0.0 && unitNet < device.minSellingPrice) {
                return Result.failure(
                    IllegalArgumentException(
                        "${device.displayTitle()} net price ₹${unitNet.toLong()} is below Admin Minimum Price (₹${device.minSellingPrice.toLong()})"
                    )
                )
            }
        }

        val netSelling = (grossTotal - effectiveDiscount).coerceAtLeast(0.0)
        val clampedPaid = paidAmount.coerceIn(0.0, netSelling)
        val dueAmount = (netSelling - clampedPaid).coerceAtLeast(0.0)
        val totalCostBasis = lotItems.sumOf { it.first.totalCost() }
        val netProfit = netSelling - totalCostBasis
        val payStatus = when {
            dueAmount <= 0.0 -> PaymentStatus.PAID
            clampedPaid <= 0.0 -> PaymentStatus.DUE
            else -> PaymentStatus.PARTIAL
        }

        lotItems.forEach { (device, unitPrice) ->
            val ratio = if (grossTotal > 0.0) unitPrice / grossTotal else 1.0 / lotItems.size
            val unitDiscount = effectiveDiscount * ratio
            val unitPaid = clampedPaid * ratio
            val unitCash = cashAmount * ratio
            val unitUpi = upiAmount * ratio
            val updatedDevice = device.copy(
                status = DeviceStatus.SOLD,
                readyToSell = false,
                soldPrice = unitPrice,
                discount = unitDiscount,
                warrantyDays = warrantyDays,
                soldToCustomerName = dealerName,
                soldToCustomerPhone = dealerPhone,
                saleChannel = "Dealer",
                soldToDealerId = soldToDealerId,
                inventoryTags = (device.inventoryTags + "Dealer Liquidation").distinct(),
                paymentMode = paymentMode,
                paymentStatus = payStatus,
                paidAmount = unitPaid,
                cashPaid = unitCash,
                upiPaid = unitUpi,
                salePhotoUrls = (device.salePhotoUrls + salePhotoUrls).filter { it.isNotBlank() }.distinct(),
                saleDocumentUrls = (device.saleDocumentUrls + saleDocumentUrls).filter { it.isNotBlank() }.distinct(),
                soldAt = sellingDate
            )
            genericRepo.updateDocument(Collections.DEVICES, device.id, updatedDevice)
        }

        val primaryBranch = lotItems.first().first.branchId
        val invoiceNo = "B2B-INV-${primaryBranch.takeLast(4).uppercase()}-${(1000..9999).random()}"
        val lotImeis = lotItems.joinToString(",") { it.first.imei.ifBlank { it.first.id } }
        val txn = Transaction(
            branchId = primaryBranch,
            type = TransactionType.PHONE_SALE,
            invoiceNumber = invoiceNo,
            deviceId = lotItems.first().first.id,
            imei = lotImeis,
            itemTitle = "${dealerName.ifBlank { "Dealer" }} B2B Lot (${lotItems.size} Units)",
            partyId = soldToDealerId.ifBlank { dealerPhone },
            partyName = dealerName,
            partyPhone = dealerPhone,
            amount = netSelling,
            discount = effectiveDiscount,
            costBasis = totalCostBasis,
            profit = netProfit,
            paidAmount = clampedPaid,
            cashAmount = cashAmount,
            upiAmount = upiAmount,
            dueAmount = dueAmount,
            dueDate = dueDate,
            warrantyDays = warrantyDays,
            gstNumber = gstNumber,
            paymentMode = paymentMode,
            paymentStatus = payStatus,
            itemCount = lotItems.size,
            photoUrls = salePhotoUrls.filter { it.isNotBlank() }.distinct(),
            documentUrls = saleDocumentUrls.filter { it.isNotBlank() }.distinct(),
            timestamp = sellingDate,
            notes = lotItems.joinToString(" | ") { (dev, price) ->
                "${dev.displayTitle()} (${dev.imei}): ₹${price.toLong()}"
            }
        )
        val txnId = genericRepo.addDocument(Collections.TRANSACTIONS, txn).getOrDefault("")

        if (dueAmount > 0.0) {
            genericRepo.addDocument(
                Collections.LEDGER_ENTRIES,
                LedgerEntry(
                    branchId = primaryBranch,
                    partyType = "Customer",
                    partyId = soldToDealerId.ifBlank { dealerPhone.ifBlank { dealerName } },
                    partyName = dealerName,
                    partyPhone = dealerPhone,
                    entryType = "Credit",
                    amount = dueAmount,
                    originalAmount = dueAmount,
                    balanceAfter = dueAmount,
                    paymentMode = paymentMode,
                    referenceId = txnId,
                    imei = lotImeis,
                    dueDate = dueDate,
                    settled = false,
                    timestamp = sellingDate,
                    description = "B2B lot balance receivable (${lotItems.size} units • $invoiceNo)"
                )
            )
        }

        return Result.success(txn.copy(id = txnId))
    }

    suspend fun updateDevice(
        device: PhoneDevice,
        actor: StaffUser? = null,
        actorRole: RoleDefinition? = null,
        module: AppModuleKey = AppModuleKey.INVENTORY_MANAGEMENT
    ): Result<Unit> {
        if (actor != null) {
            authorizeModule(actor, actorRole, module, PermissionAction.EDIT, device.branchId)
                .onFailure { return Result.failure(it) }
        }
        return genericRepo.updateDocument(Collections.DEVICES, device.id, device)
    }

    suspend fun completeRepairAndMoveToStock(
        device: PhoneDevice,
        addedRepairCost: Double,
        markReadyForSale: Boolean = true,
        repairNotes: String = "",
        actor: StaffUser? = null,
        actorRole: RoleDefinition? = null
    ): Result<Unit> {
        if (actor != null) {
            val invAuth = authorizeModule(actor, actorRole, AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.EDIT, device.branchId)
            val buyAuth = authorizeModule(actor, actorRole, AppModuleKey.BUY_PHONE, PermissionAction.EDIT, device.branchId)
            if (invAuth.isFailure && buyAuth.isFailure) {
                return Result.failure(invAuth.exceptionOrNull() ?: SecurityException("Edit permission required."))
            }
        }
        if (addedRepairCost.isNaN() || addedRepairCost.isInfinite() || addedRepairCost < 0.0) {
            return Result.failure(IllegalArgumentException("Repair cost must be 0 or greater."))
        }
        val newRepairCost = (device.repairCost + addedRepairCost).coerceAtLeast(0.0)
        val mergedNotes = if (repairNotes.isBlank()) device.notes else listOf(device.notes, "Repair: ${repairNotes.trim()}")
            .filter { it.isNotBlank() }.joinToString(" • ")
        val updated = device.copy(
            status = DeviceStatus.IN_STOCK,
            readyToSell = markReadyForSale,
            diagnosticPassed = if (markReadyForSale) true else device.diagnosticPassed,
            repairCost = newRepairCost,
            notes = mergedNotes
        )
        genericRepo.updateDocument(Collections.DEVICES, updated.id, updated)
            .onFailure { return Result.failure(it) }

        if (addedRepairCost > 0.0) {
            val repNo = "REP-${updated.branchId.takeLast(4).uppercase()}-${(1000..9999).random()}"
            genericRepo.addDocument(
                Collections.TRANSACTIONS,
                Transaction(
                    branchId = updated.branchId,
                    type = TransactionType.REPAIR,
                    invoiceNumber = repNo,
                    deviceId = updated.id,
                    imei = updated.imei,
                    itemTitle = "${updated.displayTitle()} (Repair)",
                    partyName = repairNotes.ifBlank { "Refurb / Parts" },
                    amount = addedRepairCost,
                    costBasis = addedRepairCost,
                    paidAmount = addedRepairCost,
                    paymentMode = PaymentMode.CASH,
                    paymentStatus = PaymentStatus.PAID,
                    timestamp = System.currentTimeMillis(),
                    notes = repairNotes.ifBlank { "Completed repair -> ${if (markReadyForSale) "Ready to Sell" else "In Stock"}" }
                )
            )
        }
        return Result.success(Unit)
    }

    suspend fun updatePurchaseRecord(
        device: PhoneDevice,
        linkedPurchaseTxn: Transaction? = null,
        addedRepairDelta: Double = 0.0,
        actor: StaffUser? = null,
        actorRole: RoleDefinition? = null
    ): Result<Unit> {
        if (actor != null) {
            val invAuth = authorizeModule(actor, actorRole, AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.EDIT, device.branchId)
            val buyAuth = authorizeModule(actor, actorRole, AppModuleKey.BUY_PHONE, PermissionAction.EDIT, device.branchId)
            if (invAuth.isFailure && buyAuth.isFailure) {
                return Result.failure(invAuth.exceptionOrNull() ?: SecurityException("Edit permission required."))
            }
        }
        if (device.repairCost < 0.0 || device.buyPrice < 0.0) {
            return Result.failure(IllegalArgumentException("Prices and repair cost cannot be negative."))
        }
        val sanitizedDevice = device.copy(
            devicePhotoUrls = device.devicePhotoUrls.orEmpty().filter { it.isNotBlank() }.distinct(),
            kycImageUrls = device.kycImageUrls.orEmpty().filter { it.isNotBlank() }.distinct(),
            sellerSignatureUrl = device.sellerSignatureUrl.trim()
        )
        genericRepo.updateDocument(Collections.DEVICES, sanitizedDevice.id, sanitizedDevice)
            .onFailure { return Result.failure(it) }

        if (addedRepairDelta > 0.0) {
            val repNo = "REP-${sanitizedDevice.branchId.takeLast(4).uppercase()}-${(1000..9999).random()}"
            genericRepo.addDocument(
                Collections.TRANSACTIONS,
                Transaction(
                    branchId = sanitizedDevice.branchId,
                    type = TransactionType.REPAIR,
                    invoiceNumber = repNo,
                    deviceId = sanitizedDevice.id,
                    imei = sanitizedDevice.imei,
                    itemTitle = "${sanitizedDevice.displayTitle()} (Repair)",
                    partyName = "Repair / Parts",
                    amount = addedRepairDelta,
                    costBasis = addedRepairDelta,
                    paidAmount = addedRepairDelta,
                    paymentMode = PaymentMode.CASH,
                    paymentStatus = PaymentStatus.PAID,
                    timestamp = System.currentTimeMillis(),
                    notes = "Repair cost logged on status update"
                )
            )
        }

        if (linkedPurchaseTxn != null && linkedPurchaseTxn.id.isNotBlank() && device.status != DeviceStatus.SOLD) {
            val dueAmt = (device.buyPrice - device.paidAmount).coerceAtLeast(0.0)
            val updatedTxn = linkedPurchaseTxn.copy(
                itemTitle = device.displayTitle(),
                imei = device.imei,
                partyName = device.customerName.ifBlank { device.dealerName }.ifBlank { linkedPurchaseTxn.partyName },
                partyPhone = device.customerPhone.ifBlank { linkedPurchaseTxn.partyPhone },
                amount = device.buyPrice,
                paidAmount = device.paidAmount,
                cashAmount = device.cashPaid,
                upiAmount = device.upiPaid,
                dueAmount = dueAmt,
                paymentMode = device.paymentMode,
                paymentStatus = device.paymentStatus,
                timestamp = device.purchasedAt,
                notes = device.notes
            )
            genericRepo.updateDocument(Collections.TRANSACTIONS, linkedPurchaseTxn.id, updatedTxn)
        }
        return Result.success(Unit)
    }

    suspend fun deleteDevice(
        deviceId: String,
        branchId: String = "",
        actor: StaffUser? = null,
        actorRole: RoleDefinition? = null
    ): Result<Unit> {
        if (actor != null) {
            authorizeModule(actor, actorRole, AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.DELETE, branchId)
                .onFailure { return Result.failure(it) }
        }
        return genericRepo.deleteDocument(Collections.DEVICES, deviceId)
    }

    suspend fun transferDeviceBranch(
        device: PhoneDevice,
        fromBranchName: String,
        toBranch: Branch,
        transferredBy: String,
        notes: String,
        actor: StaffUser? = null,
        actorRole: RoleDefinition? = null
    ): Result<Unit> {
        if (actor != null) {
            authorizeModule(actor, actorRole, AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.EDIT, device.branchId)
                .onFailure { return Result.failure(it) }
        }
        val transfer = StockTransfer(
            deviceId = device.id,
            imei = device.imei,
            deviceTitle = device.displayTitle(),
            fromBranchId = device.branchId,
            fromBranchName = fromBranchName,
            toBranchId = toBranch.id,
            toBranchName = toBranch.name,
            transferredBy = transferredBy,
            notes = notes
        )
        genericRepo.addDocument(Collections.STOCK_TRANSFERS, transfer)
        return genericRepo.updateDocument(
            Collections.DEVICES,
            device.id,
            device.copy(branchId = toBranch.id)
        )
    }

    suspend fun saveDiagnosticReport(
        device: PhoneDevice,
        report: DiagnosticReport,
        actor: StaffUser? = null,
        actorRole: RoleDefinition? = null
    ): Result<Unit> {
        if (actor != null) {
            val editAuth = authorizeModule(actor, actorRole, AppModuleKey.PHONE_CHECK, PermissionAction.EDIT, device.branchId)
            val createAuth = authorizeModule(actor, actorRole, AppModuleKey.PHONE_CHECK, PermissionAction.CREATE, device.branchId)
            if (editAuth.isFailure && createAuth.isFailure) {
                return Result.failure(editAuth.exceptionOrNull() ?: SecurityException("Access Denied"))
            }
        }
        val passed = report.isOverallPassed()
        val updated = device.copy(
            diagnosticPassed = passed,
            diagnosticReport = report,
            readyToSell = if (passed && device.status == DeviceStatus.IN_STOCK) true else device.readyToSell
        )
        return genericRepo.updateDocument(Collections.DEVICES, device.id, updated)
    }

    suspend fun recordDealerPayment(
        dealer: Dealer,
        amount: Double,
        paymentMode: String,
        description: String,
        paymentDate: Long = System.currentTimeMillis(),
        actor: StaffUser? = null,
        actorRole: RoleDefinition? = null
    ): Result<Unit> {
        if (actor != null) {
            authorizeModule(actor, actorRole, AppModuleKey.DUES_MANAGEMENT, PermissionAction.EDIT, dealer.branchId)
                .onFailure { return Result.failure(it) }
        }
        val newBalance = (dealer.currentBalance - amount).coerceAtLeast(0.0)
        genericRepo.updateDocument(
            Collections.DEALERS,
            dealer.id,
            dealer.copy(
                totalPaid = dealer.totalPaid + amount,
                currentBalance = newBalance
            )
        )
        return genericRepo.addDocument(
            Collections.LEDGER_ENTRIES,
            LedgerEntry(
                branchId = dealer.branchId,
                partyType = "Dealer",
                partyId = dealer.id,
                partyName = dealer.shopName,
                partyPhone = dealer.phone,
                entryType = "Debit",
                amount = amount,
                balanceAfter = newBalance,
                paymentMode = paymentMode,
                settled = true,
                timestamp = paymentDate,
                lastPaymentAt = paymentDate,
                description = description.ifBlank { "Payment to ${dealer.shopName}" }
            )
        ).map { }
    }

    /**
     * Records a Partial or Full Due Payment with payment date, updated remaining balance,
     * and optional next collection reminder.
     */
    suspend fun recordPartialDuePayment(
        entry: LedgerEntry,
        paidAmount: Double,
        paymentDate: Long,
        paymentMode: String,
        nextDueDate: Long,
        actor: StaffUser? = null,
        actorRole: RoleDefinition? = null
    ): Result<LedgerEntry> {
        if (actor != null) {
            val action = if (paidAmount >= entry.amount) PermissionAction.APPROVE else PermissionAction.CREATE
            authorizeModule(actor, actorRole, AppModuleKey.PARTIAL_DUE_PAYMENTS, action, entry.branchId)
                .onFailure { return Result.failure(it) }
        }
        if (paidAmount <= 0.0) {
            return Result.failure(IllegalArgumentException("Payment amount must be greater than zero."))
        }
        if (paidAmount > entry.amount + 0.01) {
            return Result.failure(
                IllegalArgumentException("Payment amount cannot exceed outstanding due (₹${entry.amount.toLong()}).")
            )
        }
        val effectivePaid = paidAmount.coerceAtMost(entry.amount)
        val remaining = (entry.amount - effectivePaid).let { if (it < 0.01) 0.0 else it }
        val isSettled = remaining <= 0.0
        val updated = entry.copy(
            amount = remaining,
            originalAmount = if (entry.originalAmount > 0) entry.originalAmount else entry.amount,
            paidTowardDue = entry.paidTowardDue + effectivePaid,
            balanceAfter = remaining,
            settled = isSettled,
            lastPaymentAt = paymentDate,
            dueDate = if (!isSettled && nextDueDate > 0L) nextDueDate else entry.dueDate
        )
        genericRepo.updateDocument(Collections.LEDGER_ENTRIES, entry.id, updated)
            .onFailure { return Result.failure(it) }

        // Log payment receipt entry in ledger
        genericRepo.addDocument(
            Collections.LEDGER_ENTRIES,
            LedgerEntry(
                branchId = entry.branchId,
                partyType = entry.partyType,
                partyId = entry.partyId,
                partyName = entry.partyName,
                partyPhone = entry.partyPhone,
                entryType = "Debit",
                amount = effectivePaid,
                balanceAfter = remaining,
                paymentMode = paymentMode,
                referenceId = entry.id,
                imei = entry.imei,
                settled = true,
                lastPaymentAt = paymentDate,
                timestamp = paymentDate,
                description = "Partial payment for ${entry.description} (Remaining: ₹${remaining.toLong()})"
            )
        )
        return Result.success(updated)
    }

    suspend fun settleLedgerDue(
        entry: LedgerEntry,
        paymentDate: Long = System.currentTimeMillis(),
        actor: StaffUser? = null,
        actorRole: RoleDefinition? = null
    ): Result<Unit> {
        if (actor != null) {
            authorizeModule(actor, actorRole, AppModuleKey.DUES_MANAGEMENT, PermissionAction.APPROVE, entry.branchId)
                .onFailure { return Result.failure(it) }
        }
        return genericRepo.updateDocument(
            Collections.LEDGER_ENTRIES,
            entry.id,
            entry.copy(
                settled = true,
                paidTowardDue = entry.paidTowardDue + entry.amount,
                amount = 0.0,
                balanceAfter = 0.0,
                lastPaymentAt = paymentDate
            )
        )
    }

    suspend fun updateDueDate(
        entry: LedgerEntry,
        newDueDate: Long,
        actor: StaffUser? = null,
        actorRole: RoleDefinition? = null
    ): Result<Unit> {
        if (actor != null) {
            authorizeModule(actor, actorRole, AppModuleKey.DUES_MANAGEMENT, PermissionAction.EDIT, entry.branchId)
                .onFailure { return Result.failure(it) }
        }
        return genericRepo.updateDocument(
            Collections.LEDGER_ENTRIES,
            entry.id,
            entry.copy(dueDate = newDueDate)
        )
    }

    // Follow-up & Calendar CRUD
    private fun canCreateBuySellReminder(
        reminder: FollowUpReminder,
        actor: StaffUser?,
        actorRole: RoleDefinition?
    ): Boolean {
        if (actor == null) return false
        val role = actorRole ?: DefaultRoles.resolveRoleForUser(actor, DefaultRoles.builtInList)
        return when (reminder.module) {
            "Buy Phone" -> role.hasModulePermission(AppModuleKey.BUY_PHONE, PermissionAction.CREATE)
            "Sell Phone" -> role.hasModulePermission(AppModuleKey.SELL_PHONE, PermissionAction.CREATE)
            else -> false
        }
    }

    suspend fun saveFollowUp(
        reminder: FollowUpReminder,
        actor: StaffUser? = null,
        actorRole: RoleDefinition? = null
    ): Result<String> {
        val isEdit = reminder.id.isNotBlank()
        if (actor != null) {
            val calAction = if (isEdit) CalendarPermissionAction.EDIT_RESCHEDULE else CalendarPermissionAction.CREATE_REMINDER
            val calAuth = authorizeCalendar(actor, actorRole, calAction, reminder.branchId)
            val buySellAllowed = !isEdit && canCreateBuySellReminder(reminder, actor, actorRole)
            if (calAuth.isFailure && !buySellAllowed) {
                return Result.failure(calAuth.exceptionOrNull() ?: SecurityException("Permission denied"))
            }
        }
        return if (!isEdit) {
            genericRepo.addDocument(Collections.FOLLOW_UPS, reminder)
        } else {
            genericRepo.setDocument(Collections.FOLLOW_UPS, reminder.id, reminder).map { reminder.id }
        }
    }

    suspend fun completeFollowUp(
        reminder: FollowUpReminder,
        actor: StaffUser? = null,
        actorRole: RoleDefinition? = null
    ): Result<Unit> {
        if (actor != null) {
            val calAuth = authorizeCalendar(actor, actorRole, CalendarPermissionAction.COMPLETE_APPROVE, reminder.branchId)
            val buySellAllowed = canCreateBuySellReminder(reminder, actor, actorRole)
            if (calAuth.isFailure && !buySellAllowed) {
                return Result.failure(calAuth.exceptionOrNull() ?: SecurityException("Permission denied"))
            }
        }
        return genericRepo.updateDocument(
            Collections.FOLLOW_UPS,
            reminder.id,
            reminder.copy(completed = true, approved = true, completedAt = System.currentTimeMillis())
        )
    }

    suspend fun deleteFollowUp(
        reminder: FollowUpReminder,
        actor: StaffUser? = null,
        actorRole: RoleDefinition? = null
    ): Result<Unit> {
        if (actor != null) {
            authorizeCalendar(actor, actorRole, CalendarPermissionAction.DELETE_REMINDER, reminder.branchId)
                .onFailure { return Result.failure(it) }
        }
        return genericRepo.deleteDocument(Collections.FOLLOW_UPS, reminder.id)
    }

    suspend fun logSimSale(simSale: SimSale): Result<String> =
        genericRepo.addDocument(Collections.SIM_SALES, simSale)

    suspend fun addPendingItem(item: PendingItem): Result<String> =
        genericRepo.addDocument(Collections.PENDING_ITEMS, item)

    suspend fun resolvePendingItem(item: PendingItem): Result<Unit> =
        genericRepo.updateDocument(
            Collections.PENDING_ITEMS,
            item.id,
            item.copy(resolved = true, resolvedAt = System.currentTimeMillis())
        )

    suspend fun saveStockAudit(record: StockAuditRecord): Result<String> =
        genericRepo.addDocument(Collections.STOCK_AUDITS, record)

    suspend fun publishNotification(notification: AppNotification): Result<String> =
        genericRepo.addDocument(Collections.APP_NOTIFICATIONS, notification)

    suspend fun markNotificationRead(notification: AppNotification, userId: String): Result<Unit> {
        if (notification.id.isBlank() || userId.isBlank()) return Result.success(Unit)
        val updated = notification.copy(
            readByUserIds = (notification.readByUserIds.orEmpty() + userId).distinct()
        )
        return genericRepo.setDocument(Collections.APP_NOTIFICATIONS, notification.id, updated)
    }

    suspend fun saveCashifyRate(rate: CashifyMarketRate): Result<Unit> {
        val docId = rate.id.ifBlank {
            "${rate.skuId.ifBlank { "sku" }}_${rate.conditionGrade.lowercase().replace(" ", "_")}"
        }
        return genericRepo.setDocument(Collections.CASHIFY_RATES, docId, rate.copy(id = docId))
    }

    suspend fun saveBuybackQuote(
        quote: BuybackQuote,
        actor: StaffUser? = null,
        actorRole: RoleDefinition? = null
    ): Result<String> {
        if (actor != null) {
            authorizeModule(actor, actorRole, AppModuleKey.BUY_BACK_GUESS, PermissionAction.CREATE, quote.branchId)
                .onFailure { return Result.failure(it) }
        }
        val docId = quote.id.ifBlank { "quote-${UUID.randomUUID().toString().take(8)}" }
        return genericRepo.setDocument(Collections.BUYBACK_QUOTES, docId, quote.copy(id = docId)).map { docId }
    }

    suspend fun resetDemoData(): Result<Unit> = genericRepo.clearLocalCache()

    suspend fun exportSnapshotJson(): MobiCartBackupPayload {
        return MobiCartBackupPayload(
            exportedAt = System.currentTimeMillis(),
            shopConfig = shopConfigFlow.first(),
            branches = branchesFlow.first(),
            devices = devicesFlow.first(),
            transactions = transactionsFlow.first(),
            dealers = dealersFlow.first(),
            ledgerEntries = ledgerEntriesFlow.first(),
            simSales = simSalesFlow.first(),
            pendingItems = pendingItemsFlow.first(),
            stockTransfers = stockTransfersFlow.first(),
            tacSpecs = tacSpecsFlow.first(),
            roles = rolesFlow.first(),
            followUps = followUpsFlow.first()
        )
    }

    suspend fun restoreSnapshot(payload: MobiCartBackupPayload): Result<Int> {
        var count = 0
        genericRepo.setDocument(Collections.SHOP_CONFIG, payload.shopConfig.id.ifBlank { "default" }, payload.shopConfig)
        payload.branches.forEach { if (it.id.isNotBlank()) { genericRepo.setDocument(Collections.BRANCHES, it.id, it); count++ } }
        payload.devices.forEach { if (it.id.isNotBlank()) { genericRepo.setDocument(Collections.DEVICES, it.id, it); count++ } }
        payload.transactions.forEach { if (it.id.isNotBlank()) { genericRepo.setDocument(Collections.TRANSACTIONS, it.id, it); count++ } }
        payload.dealers.forEach { if (it.id.isNotBlank()) { genericRepo.setDocument(Collections.DEALERS, it.id, it); count++ } }
        payload.ledgerEntries.forEach { if (it.id.isNotBlank()) { genericRepo.setDocument(Collections.LEDGER_ENTRIES, it.id, it); count++ } }
        payload.simSales.forEach { if (it.id.isNotBlank()) { genericRepo.setDocument(Collections.SIM_SALES, it.id, it); count++ } }
        payload.pendingItems.forEach { if (it.id.isNotBlank()) { genericRepo.setDocument(Collections.PENDING_ITEMS, it.id, it); count++ } }
        payload.tacSpecs.forEach { if (it.tac.isNotBlank()) { genericRepo.setDocument(Collections.TAC_CATALOG, it.tac, it); count++ } }
        payload.roles.forEach { if (it.id.isNotBlank()) { genericRepo.setDocument(Collections.ROLES, it.id, it); count++ } }
        payload.followUps.forEach { if (it.id.isNotBlank()) { genericRepo.setDocument(Collections.FOLLOW_UPS, it.id, it); count++ } }
        return Result.success(count)
    }

    suspend fun attachShapathPdfUrl(deviceId: String, pdfUrl: String) {
        if (deviceId.isBlank() || pdfUrl.isBlank()) return
        val dev = devicesFlow.first().firstOrNull { it.id == deviceId } ?: return
        genericRepo.updateDocument(Collections.DEVICES, deviceId, dev.copy(shapathPdfUrl = pdfUrl, shapathGenerated = true))
    }

    suspend fun attachSaleInvoicePdfUrl(txnId: String, deviceIds: List<String>, pdfUrl: String) {
        if (pdfUrl.isBlank()) return
        if (txnId.isNotBlank()) {
            transactionsFlow.first().firstOrNull { it.id == txnId }?.let { txn ->
                genericRepo.updateDocument(Collections.TRANSACTIONS, txnId, txn.copy(invoicePdfUrl = pdfUrl))
            }
        }
        val allDevs = devicesFlow.first()
        deviceIds.forEach { dId ->
            allDevs.firstOrNull { it.id == dId }?.let { dev ->
                genericRepo.updateDocument(Collections.DEVICES, dId, dev.copy(invoicePdfUrl = pdfUrl))
            }
        }
    }
}

data class MobiCartBackupPayload(
    val version: Int = 2,
    val exportedAt: Long = System.currentTimeMillis(),
    val shopConfig: ShopConfig = ShopConfig(),
    val branches: List<Branch> = emptyList(),
    val devices: List<PhoneDevice> = emptyList(),
    val transactions: List<Transaction> = emptyList(),
    val dealers: List<Dealer> = emptyList(),
    val ledgerEntries: List<LedgerEntry> = emptyList(),
    val simSales: List<SimSale> = emptyList(),
    val pendingItems: List<PendingItem> = emptyList(),
    val stockTransfers: List<StockTransfer> = emptyList(),
    val tacSpecs: List<TacSpec> = emptyList(),
    val roles: List<RoleDefinition> = emptyList(),
    val followUps: List<FollowUpReminder> = emptyList()
)
