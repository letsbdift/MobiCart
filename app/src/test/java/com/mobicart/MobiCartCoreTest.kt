package com.mobicart

import com.google.firebase.firestore.FirebaseFirestore
import com.google.gson.Gson
import com.mobicart.data.model.*
import com.mobicart.data.repository.GenericRepository
import com.mobicart.data.repository.MobiCartBackupPayload
import com.mobicart.data.repository.MobiCartRepository
import org.mockito.Mockito.mock
import com.mobicart.ui.components.DateFilterState
import com.mobicart.ui.components.DateRangePreset
import com.mobicart.ui.components.extract15DigitImei
import com.mobicart.ui.screens.sales.buildSoldPhoneRecords
import com.mobicart.util.BackupManager
import com.mobicart.util.CashifySyncEngine
import com.mobicart.util.ExcelXlsxExporter
import com.mobicart.util.GeminiModelManager
import com.mobicart.util.ImageCompressor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class MobiCartCoreTest {

    @Test
    fun `tac lookup auto-fills device specs from generated valid imei and unknown tac falls back`() {
        val imei = TacCatalog.generateValidImeiForTac("35678911", "123456")
        assertTrue("Expected valid 15-digit Luhn IMEI", TacCatalog.isValidLuhnImei(imei))
        val spec = TacCatalog.lookupByImei(imei)
        assertNotNull(spec)
        assertEquals("Apple", spec?.brand)
        assertEquals("iPhone 15 Pro", spec?.model)
        assertEquals("256 GB", spec?.storage)

        val unknownFallback = TacCatalog.lookupByImei("860000991234567")
        assertNotNull("Unknown TAC should still resolve a sensible fallback", unknownFallback)
        assertEquals("OnePlus", unknownFallback?.brand)
    }

    @Test
    fun `device net profit calculates selling minus discount minus buy plus repair`() {
        val device = PhoneDevice(
            status = DeviceStatus.SOLD,
            buyPrice = 30000.0,
            repairCost = 2500.0,
            soldPrice = 40000.0,
            discount = 1000.0
        )
        assertEquals(32500.0, device.totalCost(), 0.01)
        assertEquals(6500.0, device.netProfit(), 0.01)
    }

    @Test
    fun `diagnostic report evaluates 13 hardware checks`() {
        val passing = DiagnosticReport(batteryHealthPercent = 92)
        assertTrue(passing.isOverallPassed())
        assertEquals(13, passing.passedCount())

        val failing = passing.copy(speakerOk = false, batteryHealthPercent = 74)
        assertFalse(failing.isOverallPassed())
        assertEquals(11, failing.passedCount())
    }

    @Test
    fun `image compressor preserves aspect ratio within max dimension`() {
        val (w, h) = ImageCompressor.computeTargetDimensions(4000, 3000, 1280)
        assertEquals(1280, w)
        assertEquals(960, h)

        val (sw, sh) = ImageCompressor.computeTargetDimensions(800, 600, 1280)
        assertEquals(800, sw)
        assertEquals(600, sh)
    }

    @Test
    fun `extract15DigitImei extracts imei from barcode strings`() {
        assertEquals("356789111234567", extract15DigitImei("IMEI: 356789111234567 SN:ABC"))
        assertNull(extract15DigitImei("12345"))
    }

    @Test
    fun `xlsx exporter creates valid zip workbook with required columns`() {
        val headers = listOf("IMEI Number", "Model Name", "Storage", "RAM", "Selling Price")
        val rows = listOf(listOf("356789111234567", "Apple iPhone 15 Pro", "256 GB", "8 GB", "81500"))
        val bytes = ExcelXlsxExporter.generateXlsxBytes(headers, rows)
        assertTrue(bytes.isNotEmpty())

        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                entry = zis.nextEntry
            }
        }
        assertTrue(entries.containsKey("xl/workbook.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet1.xml"))
        val sheet = entries["xl/worksheets/sheet1.xml"]!!
        assertTrue(sheet.contains("IMEI Number"))
        assertTrue(sheet.contains("Model Name"))
        assertTrue(sheet.contains("Selling Price"))
        assertTrue(sheet.contains("356789111234567"))
    }

    @Test
    fun `backup manager encrypts and decrypts payload cleanly`() {
        val payload = MobiCartBackupPayload(
            devices = listOf(PhoneDevice(id = "d1", imei = "356789111234567", brand = "Apple", model = "iPhone 15"))
        )
        val encrypted = BackupManager.encryptPayload(payload, "secretPass123")
        assertTrue(encrypted.startsWith("MOBICART_ENC_V1:"))

        val decrypted = BackupManager.decryptPayload(encrypted, "secretPass123")
        assertTrue(decrypted.isSuccess)
        assertEquals(1, decrypted.getOrThrow().devices.size)
        assertEquals("iPhone 15", decrypted.getOrThrow().devices.first().model)

        val wrongKey = BackupManager.decryptPayload(encrypted, "wrongPass")
        assertTrue(wrongKey.isFailure)
    }

    @Test
    fun `rbac role permissions restrict seller and support custom roles`() {
        val sellerRole = DefaultRoles.seller
        assertTrue(sellerRole.hasModulePermission(AppModuleKey.BUY_PHONE, PermissionAction.CREATE))
        assertTrue(sellerRole.hasModulePermission(AppModuleKey.SELL_PHONE, PermissionAction.CREATE))
        assertTrue(sellerRole.hasModulePermission(AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.VIEW))
        assertFalse(sellerRole.hasModulePermission(AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.DELETE))
        assertFalse(sellerRole.hasModulePermission(AppModuleKey.DUES_MANAGEMENT, PermissionAction.VIEW))
        assertFalse(sellerRole.allowsFinancial(FinancialFieldPermission.PROFIT_MARGIN))
        assertFalse(sellerRole.calendarPermissions.allows(CalendarPermissionAction.CREATE_REMINDER))

        val customCashier = RoleDefinition(
            id = "role-cashier",
            name = "Cashier",
            modulePermissions = mapOf(
                AppModuleKey.PARTIAL_DUE_PAYMENTS.key to ModulePermissionSet.viewAndCreate()
            ),
            calendarPermissions = CalendarPermissions(viewCalendar = true, createReminder = true)
        )
        assertTrue(customCashier.hasModulePermission(AppModuleKey.PARTIAL_DUE_PAYMENTS, PermissionAction.CREATE))
        assertFalse(customCashier.hasModulePermission(AppModuleKey.PARTIAL_DUE_PAYMENTS, PermissionAction.APPROVE))
        assertTrue(customCashier.calendarPermissions.allows(CalendarPermissionAction.CREATE_REMINDER))
        assertFalse(customCashier.calendarPermissions.allows(CalendarPermissionAction.DELETE_REMINDER))
    }

    @Test
    fun `date filter state evaluates today yesterday and custom bounds`() {
        val now = 1_700_000_000_000L
        val oneDay = 86_400_000L
        assertTrue(DateFilterState(DateRangePreset.TODAY).matches(now, now))
        assertFalse(DateFilterState(DateRangePreset.TODAY).matches(now - 2 * oneDay, now))
        assertTrue(DateFilterState(DateRangePreset.YESTERDAY).matches(now - oneDay, now))
        assertTrue(DateFilterState(DateRangePreset.ALL).matches(now - 30 * oneDay, now))
    }

    @Test
    fun `gemini model manager ranks latest flash models highest`() {
        assertTrue(GeminiModelManager.scoreModel("gemini-2.5-flash") > GeminiModelManager.scoreModel("gemini-2.0-flash"))
        assertTrue(GeminiModelManager.scoreModel("gemini-2.0-flash") > GeminiModelManager.scoreModel("gemini-1.5-pro"))
    }

    @Test
    fun `user signup approval authorization enforces admin role and branch bounds`() {
        val repo = MobiCartRepository(mock(GenericRepository::class.java))
        val pendingSignup = StaffUser(id = "u-new", name = "New User", status = UserApprovalStatus.PENDING)
        assertTrue(pendingSignup.isPending())
        assertFalse(pendingSignup.isApproved())

        val seller = StaffUser(id = "u-seller", role = UserRole.STAFF, roleId = DefaultRoles.seller.id, branchId = "branch-indi", status = UserApprovalStatus.APPROVED)
        assertTrue(repo.authorizeUserApproval(seller, DefaultRoles.seller, "branch-indi").isFailure)

        val pendingAdmin = StaffUser(id = "u-padmin", role = UserRole.ADMIN, roleId = DefaultRoles.admin.id, branchId = "branch-kora", status = UserApprovalStatus.PENDING)
        assertTrue(repo.authorizeUserApproval(pendingAdmin, DefaultRoles.admin, "branch-kora").isFailure)

        val branchAdmin = StaffUser(id = "u-admin", role = UserRole.ADMIN, roleId = DefaultRoles.admin.id, branchId = "branch-kora", status = UserApprovalStatus.APPROVED)
        assertTrue(repo.authorizeUserApproval(branchAdmin, DefaultRoles.admin, "branch-kora").isSuccess)
        assertTrue(repo.authorizeUserApproval(branchAdmin, DefaultRoles.admin, "branch-indi").isFailure)
        assertTrue(repo.authorizeUserApproval(branchAdmin, DefaultRoles.admin, "ALL").isFailure)

        val owner = StaffUser(id = "u-owner", role = UserRole.OWNER, roleId = DefaultRoles.owner.id, branchId = "ALL", status = UserApprovalStatus.APPROVED)
        assertTrue(repo.authorizeUserApproval(owner, DefaultRoles.owner, "ALL").isSuccess)
    }

    @Test
    fun `built-in admin staff and cashier roles match role guide permissions`() {
        val admin = DefaultRoles.admin
        assertEquals("ASSIGNED_BRANCH_ONLY", admin.branchRestriction)
        assertEquals("ALL_STORES", admin.storeRestriction)
        assertTrue(admin.allowsFinancial(FinancialFieldPermission.SELLING_PRICE))
        assertTrue(admin.allowsFinancial(FinancialFieldPermission.OUTSTANDING_DUES))
        assertFalse(admin.allowsFinancial(FinancialFieldPermission.PURCHASE_AMOUNT))
        assertFalse(admin.allowsFinancial(FinancialFieldPermission.PROFIT_MARGIN))
        assertTrue(admin.calendarPermissions.allows(CalendarPermissionAction.COMPLETE_APPROVE))
        assertFalse(admin.calendarPermissions.allows(CalendarPermissionAction.DELETE_REMINDER))
        assertFalse(admin.calendarPermissions.allows(CalendarPermissionAction.CUSTOM_TXN_DATE))
        assertTrue(admin.hasModulePermission(AppModuleKey.DEALER_BUY, PermissionAction.APPROVE))
        assertFalse(admin.hasModulePermission(AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.DELETE))

        val staff = DefaultRoles.staff
        assertEquals("ASSIGNED_BRANCH_ONLY", staff.branchRestriction)
        assertEquals("ASSIGNED_STORE_ONLY", staff.storeRestriction)
        assertFalse(UserRole.isSeller(staff.name))
        assertTrue(staff.allowsFinancial(FinancialFieldPermission.SELLING_PRICE))
        assertTrue(staff.allowsFinancial(FinancialFieldPermission.OUTSTANDING_DUES))
        assertFalse(staff.allowsFinancial(FinancialFieldPermission.PURCHASE_AMOUNT))
        assertFalse(staff.allowsFinancial(FinancialFieldPermission.PROFIT_MARGIN))
        assertTrue(staff.calendarPermissions.allows(CalendarPermissionAction.CREATE_REMINDER))
        assertTrue(staff.calendarPermissions.allows(CalendarPermissionAction.COMPLETE_APPROVE))
        assertFalse(staff.calendarPermissions.allows(CalendarPermissionAction.EDIT_RESCHEDULE))
        assertFalse(staff.calendarPermissions.allows(CalendarPermissionAction.CUSTOM_TXN_DATE))
        assertTrue(staff.hasModulePermission(AppModuleKey.KYC_REGISTER, PermissionAction.CREATE))
        assertTrue(staff.hasModulePermission(AppModuleKey.PHONE_CHECK, PermissionAction.CREATE))
        assertTrue(staff.hasModulePermission(AppModuleKey.DUES_MANAGEMENT, PermissionAction.VIEW))
        assertFalse(staff.hasModulePermission(AppModuleKey.DUES_MANAGEMENT, PermissionAction.CREATE))
        assertFalse(staff.hasModulePermission(AppModuleKey.DEALER_BUY, PermissionAction.VIEW))

        val cashier = DefaultRoles.cashier
        assertEquals("ASSIGNED_BRANCH_ONLY", cashier.branchRestriction)
        assertEquals("ASSIGNED_STORE_ONLY", cashier.storeRestriction)
        assertTrue(cashier.allowsFinancial(FinancialFieldPermission.SELLING_PRICE))
        assertTrue(cashier.allowsFinancial(FinancialFieldPermission.OUTSTANDING_DUES))
        assertFalse(cashier.allowsFinancial(FinancialFieldPermission.PURCHASE_AMOUNT))
        assertFalse(cashier.allowsFinancial(FinancialFieldPermission.PROFIT_MARGIN))
        assertTrue(cashier.calendarPermissions.allows(CalendarPermissionAction.VIEW_CALENDAR))
        assertFalse(cashier.calendarPermissions.allows(CalendarPermissionAction.CREATE_REMINDER))
        assertTrue(cashier.hasModulePermission(AppModuleKey.PARTIAL_DUE_PAYMENTS, PermissionAction.CREATE))
        assertTrue(cashier.hasModulePermission(AppModuleKey.KYC_REGISTER, PermissionAction.CREATE))
        assertTrue(cashier.hasModulePermission(AppModuleKey.TRANSACTION_HISTORY, PermissionAction.VIEW))
        assertFalse(cashier.hasModulePermission(AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.VIEW))
    }

    @Test
    fun `phone device safely recovers from null diagnosticReport or nested map deserialization`() {
        val gsonNullDevice = Gson().fromJson(
            """{"id":"d-null","brand":"Apple","model":"iPhone 13","diagnosticReport":null,"imei":null}""",
            PhoneDevice::class.java
        )
        val recovered = gsonNullDevice.safeDiagnosticReport()
        assertNotNull(recovered)
        assertEquals(13, recovered.passedCount())
        assertEquals("Apple iPhone 13", gsonNullDevice.displayTitle())

        val genericRepo = GenericRepository(mock(FirebaseFirestore::class.java), null)
        val mapped = genericRepo.deserializeFromMap(
            "d-map",
            mapOf(
                "brand" to "Samsung",
                "model" to "S23",
                "diagnosticReport" to mapOf(
                    "batteryHealthPercent" to 84,
                    "speakerOk" to false,
                    "notes" to "Low speaker"
                )
            ),
            PhoneDevice::class.java
        )
        assertEquals("Samsung", mapped.brand)
        val mappedReport = mapped.safeDiagnosticReport()
        assertEquals(84, mappedReport.batteryHealthPercent)
        assertFalse(mappedReport.speakerOk)
        assertEquals("Low speaker", mappedReport.notes)
    }

    @Test
    fun `buy and sell reminders for missing accessories and partial payments save and complete for sellers`() = runBlocking {
        var lastUpdated: FollowUpReminder? = null
        val fakeGeneric = object : GenericRepository(mock(FirebaseFirestore::class.java), mock(android.content.Context::class.java)) {
            override fun <T : Any> getCollectionInternal(
                collectionPath: String,
                clazz: Class<T>
            ): kotlinx.coroutines.flow.Flow<List<T>> = kotlinx.coroutines.flow.emptyFlow()

            override suspend fun <T : Any> addDocument(collectionPath: String, item: T): Result<String> =
                Result.success("rem-1")

            override suspend fun updateDocument(collectionPath: String, id: String, item: Any): Result<Unit> {
                lastUpdated = item as? FollowUpReminder
                return Result.success(Unit)
            }
        }

        val repo = MobiCartRepository(fakeGeneric)
        val seller = StaffUser(id = "u-s", role = UserRole.STAFF, roleId = DefaultRoles.seller.id, branchId = "branch-indi", status = UserApprovalStatus.APPROVED)

        val collectRem = FollowUpReminder(
            branchId = "branch-indi",
            module = "Buy Phone",
            category = ReminderCategory.MISSING_ACCESSORY_COLLECT,
            title = "Collect Accessories: iPhone 14",
            notes = "Collect Box & Charger"
        )
        assertTrue(repo.saveFollowUp(collectRem, seller, DefaultRoles.seller).isSuccess)

        val handoverRem = FollowUpReminder(
            id = "rem-1",
            branchId = "branch-indi",
            module = "Sell Phone",
            category = ReminderCategory.MISSING_ACCESSORY_HANDOVER,
            title = "Handover Accessories: iPhone 14",
            notes = "Handover original charger"
        )
        assertTrue(repo.completeFollowUp(handoverRem, seller, DefaultRoles.seller).isSuccess)
        assertTrue(lastUpdated?.completed == true)

        val generalRem = FollowUpReminder(
            branchId = "branch-indi",
            module = "Notifications & Follow-ups",
            category = ReminderCategory.FOLLOW_UP,
            title = "General reminder"
        )
        assertTrue(repo.saveFollowUp(generalRem, seller, DefaultRoles.seller).isFailure)
    }

    @Test
    fun `cashify sync engine normalizes slugs calculates variance validates domains and detects stale cache`() {
        assertEquals("apple-iphone-15-pro-256-gb", CashifySyncEngine.normalizeCashifySlug("Apple", "iPhone 15 Pro", "256 GB"))
        assertTrue(CashifySyncEngine.isAllowedCashifyUrl("https://www.cashify.in/sell-old-mobile-phone"))
        assertTrue(CashifySyncEngine.isAllowedCashifyUrl("https://cashify.in/sell-used-phone"))
        assertFalse(CashifySyncEngine.isAllowedCashifyUrl("https://evil.example.com/cashify.in"))

        val checklist = BuybackDeductionChecklist(screenOk = true, bodyOk = true, cameraOk = true, batteryOk = true, hasBox = true, hasCharger = true, hasBill = false)
        val offer = CashifySyncEngine.calculateInternalOffer(50000.0, 0.90, DeviceGrade.A, checklist)
        assertEquals(45000.0, offer, 0.01)

        val variance = CashifySyncEngine.computeVariance(offer, 40000.0)
        assertNotNull(variance)
        assertEquals(5000.0, variance!!.deltaAmount, 0.01)
        assertTrue(variance.badgeText.startsWith("+₹5000"))

        val now = 1_700_000_000_000L
        val fresh = CashifyMarketRate(
            id = "sku",
            rateAmount = 42000.0,
            sourceMode = CashifySourceMode.AUTO_SYNC,
            fetchedAt = now - 600_000L,
            ttlExpiresAt = now + 3_600_000L
        )
        assertEquals("Synced 10m ago", CashifySyncEngine.formatFreshnessLabel(fresh, now))

        val stale = fresh.copy(fetchedAt = now - 25 * 3_600_000L, ttlExpiresAt = now - 1000L)
        assertEquals("STALE (>24h)", CashifySyncEngine.formatFreshnessLabel(stale, now))

        val manual = fresh.copy(sourceMode = CashifySourceMode.MANUAL_WEBVIEW, fetchedAt = now)
        assertTrue(CashifySyncEngine.formatFreshnessLabel(manual, now).startsWith("Manual Capture"))
        assertNull(CashifySyncEngine.parsePublicQuoteFromHtml("<html>cf-turnstile captcha</html>"))
    }

    @Test
    fun `gemini model manager extracts friendly error messages from json responses`() {
        val raw = """HTTP 400: {"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","status":"INVALID_ARGUMENT"}}"""
        assertEquals("API key not valid. Please pass a valid API key.", GeminiModelManager.extractFriendlyError(raw))
        assertEquals("Network or service unavailable", GeminiModelManager.extractFriendlyError(null))
        assertTrue(GeminiModelManager.scoreModel("gemini-2.5-flash-lite") > GeminiModelManager.scoreModel("gemini-2.0-flash"))
    }

    @Test
    fun `partial due payment validates bounds updates balance and prevents overpayment`() = runBlocking {
        var updatedLedger: LedgerEntry? = null
        val fakeGeneric = object : GenericRepository(mock(FirebaseFirestore::class.java), mock(android.content.Context::class.java)) {
            override fun <T : Any> getCollectionInternal(
                collectionPath: String,
                clazz: Class<T>
            ): kotlinx.coroutines.flow.Flow<List<T>> = kotlinx.coroutines.flow.emptyFlow()

            override suspend fun updateDocument(collectionPath: String, id: String, item: Any): Result<Unit> {
                if (collectionPath == Collections.LEDGER_ENTRIES) updatedLedger = item as? LedgerEntry
                return Result.success(Unit)
            }

            override suspend fun <T : Any> addDocument(collectionPath: String, item: T): Result<String> =
                Result.success("receipt-1")
        }
        val repo = MobiCartRepository(fakeGeneric)
        val cashier = StaffUser(id = "u-cashier", role = UserRole.CASHIER, roleId = DefaultRoles.cashier.id, branchId = "branch-indi", status = UserApprovalStatus.APPROVED)
        val admin = StaffUser(id = "u-admin", role = UserRole.ADMIN, roleId = DefaultRoles.admin.id, branchId = "branch-indi", status = UserApprovalStatus.APPROVED)
        val dueEntry = LedgerEntry(
            id = "due-1",
            branchId = "branch-indi",
            partyType = "Customer",
            partyName = "Kiran",
            entryType = "Credit",
            amount = 5000.0,
            originalAmount = 5000.0
        )

        assertTrue(repo.recordPartialDuePayment(dueEntry, 0.0, 1000L, PaymentMode.CASH, 2000L, cashier, DefaultRoles.cashier).isFailure)
        assertTrue(repo.recordPartialDuePayment(dueEntry, 6000.0, 1000L, PaymentMode.CASH, 2000L, admin, DefaultRoles.admin).isFailure)

        val res = repo.recordPartialDuePayment(dueEntry, 2000.0, 1_700_000_000_000L, PaymentMode.UPI, 1_700_500_000_000L, cashier, DefaultRoles.cashier)
        assertTrue(res.isSuccess)
        val resultEntry = res.getOrThrow()
        assertEquals(3000.0, resultEntry.amount, 0.01)
        assertEquals(2000.0, resultEntry.paidTowardDue, 0.01)
        assertFalse(resultEntry.settled)
        assertEquals(3000.0, updatedLedger?.amount ?: 0.0, 0.01)
    }

    @Test
    fun `sold module builds deduplicated records links transactions dues and rejects duplicate sales`() = runBlocking {
        val fakeGeneric = object : GenericRepository(mock(FirebaseFirestore::class.java), mock(android.content.Context::class.java)) {
            override fun <T : Any> getCollectionInternal(
                collectionPath: String,
                clazz: Class<T>
            ): kotlinx.coroutines.flow.Flow<List<T>> = kotlinx.coroutines.flow.emptyFlow()
        }
        val repo = MobiCartRepository(fakeGeneric)
        val seller = StaffUser(id = "u-s", role = UserRole.STAFF, roleId = DefaultRoles.seller.id, branchId = "b1", status = UserApprovalStatus.APPROVED)
        val alreadySold = PhoneDevice(id = "d1", branchId = "b1", imei = "356789111234567", status = DeviceStatus.SOLD)

        val dupSaleResult = repo.sellPhone(
            device = alreadySold,
            customerName = "Buyer",
            customerPhone = "9999999999",
            sellingPrice = 25000.0,
            discount = 0.0,
            paidAmount = 25000.0,
            cashAmount = 0.0,
            upiAmount = 25000.0,
            paymentMode = PaymentMode.UPI,
            dueDate = 1000L,
            warrantyDays = 7,
            gstNumber = "",
            enforceMinPriceForSeller = true,
            actor = seller,
            actorRole = DefaultRoles.seller
        )
        assertTrue(dupSaleResult.isFailure)

        val soldOlder = PhoneDevice(
            id = "d-old",
            branchId = "b1",
            imei = "356789111234567",
            brand = "Apple",
            model = "iPhone 14",
            status = DeviceStatus.SOLD,
            buyPrice = 30000.0,
            soldPrice = 40000.0,
            soldAt = 1000L,
            purchasedAt = 500L
        )
        val soldLatest = soldOlder.copy(
            id = "d-new",
            soldAt = 2000L,
            devicePhotoUrls = listOf("p1", "p2")
        )
        val activeDevice = PhoneDevice(id = "d-act", branchId = "b1", imei = "860000991234567", status = DeviceStatus.IN_STOCK)
        val purTxn = Transaction(id = "t-buy", type = TransactionType.CUSTOMER_BUY, deviceId = "d-new", imei = "356789111234567", invoiceNumber = "PUR-1001")
        val saleTxn = Transaction(id = "t-sell", type = TransactionType.PHONE_SALE, deviceId = "d-new", imei = "356789111234567", invoiceNumber = "INV-1001", amount = 40000.0, dueAmount = 10000.0, paidAmount = 30000.0, timestamp = 2000L)
        val dueLedger = LedgerEntry(id = "l-1", referenceId = "t-sell", partyType = "Customer", entryType = "Credit", imei = "356789111234567", amount = 4000.0, settled = false)

        val records = buildSoldPhoneRecords(listOf(soldOlder, soldLatest, activeDevice), listOf(purTxn, saleTxn), listOf(dueLedger))
        assertEquals(1, records.size)
        val rec = records.first()
        assertEquals("d-new", rec.device.id)
        assertEquals("PUR-1001", rec.purchaseTransaction?.invoiceNumber)
        assertEquals("INV-1001", rec.saleTransaction.invoiceNumber)
        assertEquals(36000.0, rec.totalPaidAmount, 0.01)
        assertEquals(4000.0, rec.outstandingDueAmount, 0.01)
        assertEquals(PaymentStatus.PARTIAL, rec.resolvedPaymentStatus)
    }
}
