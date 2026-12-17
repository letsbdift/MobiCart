package com.mobicart.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import com.google.gson.Gson
import com.mobicart.data.model.*

class DemoDatabaseHelper private constructor(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    private val gson = Gson()

    companion object {
        private const val DATABASE_NAME = "mobicart_demo.db"
        private const val DATABASE_VERSION = 1
        private const val TABLE_RECORDS = "demo_records"
        private const val COL_COLLECTION = "collection"
        private const val COL_ID = "id"
        private const val COL_DATA = "data"
        private const val COL_UPDATED_AT = "updated_at"
        private const val TAG = "DemoDatabaseHelper"

        @Volatile
        private var instance: DemoDatabaseHelper? = null

        fun getInstance(context: Context): DemoDatabaseHelper {
            return instance ?: synchronized(this) {
                instance ?: DemoDatabaseHelper(context.applicationContext).also { instance = it }
            }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        val createTable = """
            CREATE TABLE IF NOT EXISTS $TABLE_RECORDS (
                $COL_COLLECTION TEXT NOT NULL,
                $COL_ID TEXT NOT NULL,
                $COL_DATA TEXT NOT NULL,
                $COL_UPDATED_AT INTEGER NOT NULL,
                PRIMARY KEY ($COL_COLLECTION, $COL_ID)
            )
        """.trimIndent()
        db.execSQL(createTable)
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_mobicart_collection ON $TABLE_RECORDS ($COL_COLLECTION)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_RECORDS")
        onCreate(db)
    }

    fun isSeeded(): Boolean {
        return try {
            val db = readableDatabase
            val cursor = db.rawQuery(
                "SELECT COUNT(*) FROM $TABLE_RECORDS WHERE $COL_COLLECTION = ?",
                arrayOf(Collections.BRANCHES)
            )
            val count = if (cursor.moveToFirst()) cursor.getInt(0) else 0
            cursor.close()
            count > 0
        } catch (e: Exception) {
            Log.e(TAG, "isSeeded error: ${e.message}")
            false
        }
    }

    fun <T : Any> getAll(collection: String, clazz: Class<T>): List<T> {
        val result = mutableListOf<T>()
        try {
            val db = readableDatabase
            val cursor = db.query(
                TABLE_RECORDS,
                arrayOf(COL_ID, COL_DATA),
                "$COL_COLLECTION = ?",
                arrayOf(collection),
                null,
                null,
                "$COL_UPDATED_AT ASC"
            )
            while (cursor.moveToNext()) {
                val docId = cursor.getString(0)
                val json = cursor.getString(1)
                try {
                    val item = gson.fromJson(json, clazz)
                    setIdOnObject(item, docId)
                    result.add(item)
                } catch (e: Exception) {
                    Log.w(TAG, "Deserialization warning on $collection/$docId: ${e.message}")
                }
            }
            cursor.close()
        } catch (e: Exception) {
            Log.e(TAG, "getAll error on $collection: ${e.message}")
        }
        return result
    }

    fun <T : Any> get(collection: String, id: String, clazz: Class<T>): T? {
        try {
            val db = readableDatabase
            val cursor = db.query(
                TABLE_RECORDS,
                arrayOf(COL_DATA),
                "$COL_COLLECTION = ? AND $COL_ID = ?",
                arrayOf(collection, id),
                null,
                null,
                null
            )
            if (cursor.moveToFirst()) {
                val json = cursor.getString(0)
                cursor.close()
                val item = gson.fromJson(json, clazz)
                setIdOnObject(item, id)
                return item
            }
            cursor.close()
        } catch (e: Exception) {
            Log.e(TAG, "get error on $collection/$id: ${e.message}")
        }
        return null
    }

    fun <T : Any> put(collection: String, id: String, item: T) {
        try {
            setIdOnObject(item, id)
            val json = gson.toJson(item)
            val db = writableDatabase
            val values = ContentValues().apply {
                put(COL_COLLECTION, collection)
                put(COL_ID, id)
                put(COL_DATA, json)
                put(COL_UPDATED_AT, System.currentTimeMillis())
            }
            db.insertWithOnConflict(TABLE_RECORDS, null, values, SQLiteDatabase.CONFLICT_REPLACE)
        } catch (e: Exception) {
            Log.e(TAG, "put error on $collection/$id: ${e.message}")
        }
    }

    fun delete(collection: String, id: String) {
        try {
            val db = writableDatabase
            db.delete(TABLE_RECORDS, "$COL_COLLECTION = ? AND $COL_ID = ?", arrayOf(collection, id))
        } catch (e: Exception) {
            Log.e(TAG, "delete error on $collection/$id: ${e.message}")
        }
    }

    fun resetDatabase() {
        try {
            val db = writableDatabase
            db.delete(TABLE_RECORDS, null, null)
            seedDemoData()
        } catch (e: Exception) {
            Log.e(TAG, "resetDatabase error: ${e.message}")
        }
    }

    private fun setIdOnObject(obj: Any, id: String) {
        try {
            val setter = obj.javaClass.methods.firstOrNull {
                it.name.equals("setId", ignoreCase = true) && it.parameterCount == 1
            }
            if (setter != null) {
                setter.invoke(obj, id)
            } else {
                val field = obj.javaClass.getDeclaredField("id")
                field.isAccessible = true
                field.set(obj, id)
            }
        } catch (_: Exception) {
        }
    }

    fun seedDemoData() {
        Log.i(TAG, "Seeding MobiCart Multi-Branch demo dataset...")
        val now = System.currentTimeMillis()
        val oneHour = 3600_000L
        val oneDay = 86_400_000L

        // 1. SHOP CONFIG
        val shopConfig = ShopConfig(
            id = "default",
            shopName = "M K COMMUNICATION",
            ownerName = "Aarav Sharma",
            gstin = "29AABCM7890K1Z2",
            phone = "+91 98450 22334",
            email = "owner@mkcommunication.in",
            address = "80 Feet Road, Koramangala 4th Block, Bengaluru 560034",
            invoiceFooter = "7-Day Testing Warranty on all Grade A/B devices. Physical/liquid damage not covered.",
            staffPin = "1234",
            currencySymbol = "₹"
        )
        put(Collections.SHOP_CONFIG, shopConfig.id, shopConfig)

        // 2. BRANCHES
        val b1 = Branch(
            id = "branch-kora",
            name = "Koramangala Flagship",
            code = "BLR-01",
            address = "80 Feet Road, Koramangala 4th Block, Bengaluru",
            phone = "+91 98450 22334",
            gstin = "29AABCM7890K1Z2",
            isHeadquarters = true
        )
        val b2 = Branch(
            id = "branch-indi",
            name = "Indiranagar Express",
            code = "BLR-02",
            address = "100 Feet Road, Indiranagar, Bengaluru",
            phone = "+91 98450 55667",
            gstin = "29AABCM7890K1Z2",
            isHeadquarters = false
        )
        val b3 = Branch(
            id = "branch-jaya",
            name = "Jayanagar Hub",
            code = "BLR-03",
            address = "11th Main, Jayanagar 4th Block, Bengaluru",
            phone = "+91 98450 88990",
            gstin = "29AABCM7890K1Z2",
            isHeadquarters = false
        )
        listOf(b1, b2, b3).forEach { put(Collections.BRANCHES, it.id, it) }

        // 3. ROLES & USERS
        DefaultRoles.builtInList.forEach { put(Collections.ROLES, it.id, it) }

        val users = listOf(
            StaffUser("user-super", "Vikramaditya (Super Admin)", "superadmin@mobicart.in", "+91 98450 00001", UserRole.SUPER_ADMIN, DefaultRoles.superAdmin.id, "ALL", "default", "approved", "1234"),
            StaffUser("user-owner", "Aarav Sharma (Owner)", "owner@mobicart.in", "+91 98450 22334", UserRole.OWNER, DefaultRoles.owner.id, "ALL", "default", "approved", "1234"),
            StaffUser("user-admin-kora", "Neha Verma (Branch Admin)", "neha@mobicart.in", "+91 98450 22335", UserRole.ADMIN, DefaultRoles.admin.id, b1.id, "default", "approved", "1234"),
            StaffUser("user-staff-indi", "Rohan Das (Seller)", "rohan@mobicart.in", "+91 98450 55667", UserRole.STAFF, DefaultRoles.seller.id, b2.id, "default", UserApprovalStatus.APPROVED, "1234"),
            StaffUser("user-staff-jaya", "Kiran Rao (Seller)", "kiran@mobicart.in", "+91 98450 88990", UserRole.STAFF, DefaultRoles.seller.id, b3.id, "default", UserApprovalStatus.APPROVED, "1234"),
            StaffUser("user-floor-staff", "Ananya Nair (Staff)", "staff@mobicart.in", "+91 98450 77881", UserRole.FLOOR_STAFF, DefaultRoles.staff.id, b1.id, "default", UserApprovalStatus.APPROVED, "1234"),
            StaffUser("user-cashier", "Karthik Iyer (Cashier)", "cashier@mobicart.in", "+91 98450 77882", UserRole.CASHIER, DefaultRoles.cashier.id, b1.id, "default", UserApprovalStatus.APPROVED, "1234"),
            StaffUser("user-pending-sneha", "Sneha Patel (New Signup)", "sneha@mobicart.in", "+91 98450 99112", UserRole.FLOOR_STAFF, DefaultRoles.staff.id, "", "default", UserApprovalStatus.PENDING, "1234")
        )
        users.forEach { put(Collections.USERS, it.id, it) }

        // 4. DEALERS
        val d1 = Dealer(
            id = "dealer-metro",
            branchId = b1.id,
            shopName = "Metro Wholesale Mobiles",
            contactPerson = "Suresh Jain",
            phone = "+91 99001 44556",
            address = "SP Road, Bengaluru",
            gstin = "29AAKCM4421R1Z8",
            totalPurchased = 218000.0,
            totalPaid = 175000.0,
            currentBalance = 43000.0,
            notes = "Primary Apple & Samsung B2B supplier"
        )
        val d2 = Dealer(
            id = "dealer-deccan",
            branchId = b2.id,
            shopName = "Deccan Refurb Distributors",
            contactPerson = "Imran Khan",
            phone = "+91 98802 77889",
            address = "National Market, Majestic, Bengaluru",
            gstin = "29BBDCD9912M1Z1",
            totalPurchased = 124000.0,
            totalPaid = 104000.0,
            currentBalance = 20000.0,
            notes = "OnePlus, Vivo, Xiaomi bulk lots"
        )
        listOf(d1, d2).forEach { put(Collections.DEALERS, it.id, it) }

        // 5. DEVICES
        val dev1 = PhoneDevice(
            id = "dev-01",
            branchId = b1.id,
            imei = TacCatalog.generateValidImeiForTac("35678911", "401001"),
            brand = "Apple",
            model = "iPhone 15 Pro",
            ram = "8 GB",
            storage = "256 GB",
            color = "Natural Titanium",
            grade = DeviceGrade.A,
            status = DeviceStatus.IN_STOCK,
            readyToSell = true,
            sourceType = "Customer",
            customerName = "Vikram Mehta",
            customerPhone = "+91 98451 11223",
            customerAddress = "HSR Layout, Bengaluru",
            kycDocType = "Aadhaar",
            kycDocNumber = "XXXX-XXXX-4521",
            kycComplete = true,
            hasBox = true,
            hasCharger = true,
            hasBill = true,
            buyPrice = 67000.0,
            repairCost = 0.0,
            targetSellPrice = 81500.0,
            minSellingPrice = 76000.0,
            warrantyDays = 7,
            paymentMode = PaymentMode.UPI,
            paymentStatus = PaymentStatus.PAID,
            paidAmount = 67000.0,
            purchasedAt = now - 3 * oneDay,
            diagnosticPassed = true,
            diagnosticReport = DiagnosticReport(batteryHealthPercent = 96, technicianName = "Aarav", notes = "Mint condition, AppleCare active")
        )
        val dev2 = PhoneDevice(
            id = "dev-02",
            branchId = b1.id,
            imei = TacCatalog.generateValidImeiForTac("35982124", "401002"),
            brand = "Samsung",
            model = "Galaxy S24 Ultra",
            ram = "12 GB",
            storage = "256 GB",
            color = "Black",
            grade = DeviceGrade.A,
            status = DeviceStatus.IN_STOCK,
            readyToSell = true,
            sourceType = "Dealer",
            dealerId = d1.id,
            dealerName = d1.shopName,
            kycComplete = true,
            hasBox = true,
            hasCharger = false,
            buyPrice = 64000.0,
            repairCost = 1200.0,
            targetSellPrice = 78000.0,
            minSellingPrice = 72000.0,
            warrantyDays = 7,
            paymentMode = PaymentMode.BANK,
            paymentStatus = PaymentStatus.PARTIAL,
            paidAmount = 50000.0,
            purchasedAt = now - 2 * oneDay,
            diagnosticPassed = true,
            diagnosticReport = DiagnosticReport(batteryHealthPercent = 94, technicianName = "Neha", notes = "S-Pen tested OK")
        )
        val dev3 = PhoneDevice(
            id = "dev-03",
            branchId = b2.id,
            imei = TacCatalog.generateValidImeiForTac("86914506", "401003"),
            brand = "OnePlus",
            model = "OnePlus 12",
            ram = "12 GB",
            storage = "256 GB",
            color = "Flowy Emerald",
            grade = DeviceGrade.A,
            status = DeviceStatus.IN_STOCK,
            readyToSell = true,
            sourceType = "Dealer",
            dealerId = d2.id,
            dealerName = d2.shopName,
            kycComplete = true,
            hasBox = true,
            hasCharger = true,
            buyPrice = 37500.0,
            repairCost = 500.0,
            targetSellPrice = 46500.0,
            minSellingPrice = 43000.0,
            warrantyDays = 7,
            purchasedAt = now - 4 * oneDay,
            diagnosticPassed = true,
            diagnosticReport = DiagnosticReport(batteryHealthPercent = 95, technicianName = "Rohan")
        )
        val dev4 = PhoneDevice(
            id = "dev-04",
            branchId = b2.id,
            imei = TacCatalog.generateValidImeiForTac("35482914", "401004"),
            brand = "Apple",
            model = "iPhone 14",
            ram = "6 GB",
            storage = "128 GB",
            color = "Midnight",
            grade = DeviceGrade.B,
            status = DeviceStatus.IN_REPAIR,
            readyToSell = false,
            sourceType = "Customer",
            customerName = "Pooja Nair",
            customerPhone = "+91 97400 33445",
            customerAddress = "Domlur, Bengaluru",
            kycDocType = "PAN",
            kycDocNumber = "ABCDE1234F",
            kycComplete = false,
            hasBox = false,
            hasCharger = false,
            buyPrice = 31000.0,
            repairCost = 2800.0,
            targetSellPrice = 42000.0,
            purchasedAt = now - 2 * oneDay,
            diagnosticPassed = false,
            diagnosticReport = DiagnosticReport(
                batteryHealthPercent = 76,
                speakerOk = false,
                technicianName = "Rohan",
                notes = "Battery replacement & speaker mesh cleaning queued"
            )
        )
        val dev5 = PhoneDevice(
            id = "dev-05",
            branchId = b3.id,
            imei = TacCatalog.generateValidImeiForTac("35771223", "401005"),
            brand = "Samsung",
            model = "Galaxy S23 5G",
            ram = "8 GB",
            storage = "256 GB",
            color = "Green",
            grade = DeviceGrade.B,
            status = DeviceStatus.IN_STOCK,
            readyToSell = true,
            sourceType = "Dealer",
            dealerId = d1.id,
            dealerName = d1.shopName,
            kycComplete = true,
            hasBox = false,
            hasCharger = true,
            buyPrice = 30500.0,
            repairCost = 800.0,
            targetSellPrice = 39500.0,
            minSellingPrice = 36000.0,
            warrantyDays = 7,
            purchasedAt = now - 5 * oneDay,
            diagnosticPassed = true,
            diagnosticReport = DiagnosticReport(batteryHealthPercent = 88, technicianName = "Kiran")
        )
        val dev6 = PhoneDevice(
            id = "dev-06",
            branchId = b3.id,
            imei = TacCatalog.generateValidImeiForTac("86452205", "401006"),
            brand = "Xiaomi",
            model = "Redmi Note 13 Pro",
            ram = "8 GB",
            storage = "256 GB",
            color = "Midnight Black",
            grade = DeviceGrade.C,
            status = DeviceStatus.RESERVED,
            readyToSell = false,
            sourceType = "Dealer",
            dealerId = d2.id,
            dealerName = d2.shopName,
            kycComplete = true,
            buyPrice = 12500.0,
            repairCost = 1000.0,
            targetSellPrice = 17500.0,
            purchasedAt = now - 3 * oneDay,
            diagnosticPassed = true
        )
        // SOLD DEVICES (Today + This Month for rich Analytics)
        val dev7 = PhoneDevice(
            id = "dev-07",
            branchId = b1.id,
            imei = TacCatalog.generateValidImeiForTac("35891215", "401007"),
            brand = "Apple",
            model = "iPhone 15",
            ram = "6 GB",
            storage = "128 GB",
            color = "Black",
            grade = DeviceGrade.A,
            status = DeviceStatus.SOLD,
            readyToSell = false,
            sourceType = "Customer",
            customerName = "Rahul Shetty",
            customerPhone = "+91 99801 22110",
            kycDocType = "Aadhaar",
            kycDocNumber = "XXXX-XXXX-8821",
            kycComplete = true,
            hasBox = true,
            hasCharger = true,
            buyPrice = 44500.0,
            repairCost = 0.0,
            targetSellPrice = 55000.0,
            soldPrice = 54500.0,
            discount = 500.0,
            paymentMode = PaymentMode.UPI,
            paymentStatus = PaymentStatus.PAID,
            paidAmount = 54000.0,
            soldToCustomerName = "Ananya Iyer",
            soldToCustomerPhone = "+91 98865 44321",
            purchasedAt = now - 4 * oneDay,
            soldAt = now - 2 * oneHour,
            diagnosticPassed = true
        )
        val dev8 = PhoneDevice(
            id = "dev-08",
            branchId = b2.id,
            imei = TacCatalog.generateValidImeiForTac("35390113", "401008"),
            brand = "Apple",
            model = "iPhone 13",
            ram = "4 GB",
            storage = "128 GB",
            color = "Starlight",
            grade = DeviceGrade.A,
            status = DeviceStatus.SOLD,
            readyToSell = false,
            sourceType = "Dealer",
            dealerId = d1.id,
            dealerName = d1.shopName,
            kycComplete = true,
            buyPrice = 27000.0,
            repairCost = 500.0,
            targetSellPrice = 35500.0,
            soldPrice = 35000.0,
            discount = 0.0,
            paymentMode = PaymentMode.CASH,
            paymentStatus = PaymentStatus.PARTIAL,
            paidAmount = 25000.0,
            soldToCustomerName = "Karthik Gowda",
            soldToCustomerPhone = "+91 98452 77661",
            purchasedAt = now - 6 * oneDay,
            soldAt = now - 4 * oneHour,
            diagnosticPassed = true
        )
        val dev9 = PhoneDevice(
            id = "dev-09",
            branchId = b3.id,
            imei = TacCatalog.generateValidImeiForTac("35512008", "401009"),
            brand = "Google",
            model = "Pixel 8",
            ram = "8 GB",
            storage = "128 GB",
            color = "Obsidian",
            grade = DeviceGrade.A,
            status = DeviceStatus.SOLD,
            readyToSell = false,
            sourceType = "Customer",
            customerName = "Meera Hegde",
            customerPhone = "+91 99160 55443",
            kycDocType = "Driving License",
            kycDocNumber = "KA01-2021-88912",
            kycComplete = true,
            buyPrice = 33000.0,
            repairCost = 0.0,
            soldPrice = 42500.0,
            discount = 500.0,
            paymentMode = PaymentMode.BANK,
            paymentStatus = PaymentStatus.PAID,
            paidAmount = 42000.0,
            soldToCustomerName = "Siddharth Kulkarni",
            soldToCustomerPhone = "+91 97390 11220",
            purchasedAt = now - 7 * oneDay,
            soldAt = now - 2 * oneDay,
            diagnosticPassed = true
        )
        listOf(dev1, dev2, dev3, dev4, dev5, dev6, dev7, dev8, dev9).forEach {
            put(Collections.DEVICES, it.id, it)
        }

        // 6. TRANSACTIONS
        val txns = listOf(
            Transaction(
                id = "txn-01",
                branchId = b1.id,
                type = TransactionType.PHONE_SALE,
                invoiceNumber = "INV-BLR01-1042",
                deviceId = dev7.id,
                imei = dev7.imei,
                itemTitle = dev7.displayTitle(),
                partyName = dev7.soldToCustomerName,
                partyPhone = dev7.soldToCustomerPhone,
                amount = 54000.0,
                discount = 500.0,
                costBasis = 44500.0,
                profit = 9500.0,
                paidAmount = 54000.0,
                upiAmount = 54000.0,
                dueAmount = 0.0,
                warrantyDays = 7,
                gstNumber = shopConfig.gstin,
                paymentMode = PaymentMode.UPI,
                paymentStatus = PaymentStatus.PAID,
                timestamp = now - 2 * oneHour
            ),
            Transaction(
                id = "txn-02",
                branchId = b2.id,
                type = TransactionType.PHONE_SALE,
                invoiceNumber = "INV-BLR02-1043",
                deviceId = dev8.id,
                imei = dev8.imei,
                itemTitle = dev8.displayTitle(),
                partyName = dev8.soldToCustomerName,
                partyPhone = dev8.soldToCustomerPhone,
                amount = 35000.0,
                discount = 0.0,
                costBasis = 27500.0,
                profit = 7500.0,
                paidAmount = 25000.0,
                cashAmount = 25000.0,
                dueAmount = 10000.0,
                warrantyDays = 7,
                gstNumber = shopConfig.gstin,
                dueDate = now + 5 * oneDay,
                paymentMode = PaymentMode.CASH,
                paymentStatus = PaymentStatus.PARTIAL,
                timestamp = now - 4 * oneHour
            ),
            Transaction(
                id = "txn-03",
                branchId = b3.id,
                type = TransactionType.PHONE_SALE,
                invoiceNumber = "INV-BLR03-1019",
                deviceId = dev9.id,
                imei = dev9.imei,
                itemTitle = dev9.displayTitle(),
                partyName = dev9.soldToCustomerName,
                partyPhone = dev9.soldToCustomerPhone,
                amount = 42000.0,
                discount = 500.0,
                costBasis = 33000.0,
                profit = 9000.0,
                paidAmount = 42000.0,
                dueAmount = 0.0,
                paymentMode = PaymentMode.BANK,
                paymentStatus = PaymentStatus.PAID,
                timestamp = now - 2 * oneDay
            ),
            Transaction(
                id = "txn-04",
                branchId = b1.id,
                type = TransactionType.CUSTOMER_BUY,
                invoiceNumber = "PUR-BLR01-501",
                deviceId = dev1.id,
                imei = dev1.imei,
                itemTitle = dev1.displayTitle(),
                partyName = dev1.customerName,
                partyPhone = dev1.customerPhone,
                amount = 67000.0,
                paidAmount = 67000.0,
                paymentMode = PaymentMode.UPI,
                paymentStatus = PaymentStatus.PAID,
                timestamp = now - 3 * oneDay
            ),
            Transaction(
                id = "txn-05",
                branchId = b1.id,
                type = TransactionType.DEALER_BUY,
                invoiceNumber = "B2B-BLR01-208",
                deviceId = dev2.id,
                imei = dev2.imei,
                itemTitle = "Metro Wholesale Lot (2 Units)",
                partyId = d1.id,
                partyName = d1.shopName,
                partyPhone = d1.phone,
                amount = 94500.0,
                paidAmount = 51500.0,
                dueAmount = 43000.0,
                dueDate = now + 7 * oneDay,
                paymentMode = PaymentMode.BANK,
                paymentStatus = PaymentStatus.PARTIAL,
                itemCount = 2,
                timestamp = now - 2 * oneDay
            )
        )
        txns.forEach { put(Collections.TRANSACTIONS, it.id, it) }

        // 7. LEDGER ENTRIES (Dealer Payables + Customer Receivables)
        val ledgerEntries = listOf(
            LedgerEntry(
                id = "led-01",
                branchId = b1.id,
                partyType = "Dealer",
                partyId = d1.id,
                partyName = d1.shopName,
                partyPhone = d1.phone,
                entryType = "Credit",
                amount = 94500.0,
                balanceAfter = 94500.0,
                paymentMode = PaymentMode.BANK,
                referenceId = "txn-05",
                dueDate = now + 7 * oneDay,
                settled = false,
                description = "Bulk Purchase B2B-BLR01-208",
                timestamp = now - 2 * oneDay
            ),
            LedgerEntry(
                id = "led-02",
                branchId = b1.id,
                partyType = "Dealer",
                partyId = d1.id,
                partyName = d1.shopName,
                partyPhone = d1.phone,
                entryType = "Debit",
                amount = 51500.0,
                balanceAfter = 43000.0,
                paymentMode = PaymentMode.BANK,
                referenceId = "txn-05",
                settled = true,
                description = "NEFT Advance against B2B-BLR01-208",
                timestamp = now - 2 * oneDay + oneHour
            ),
            LedgerEntry(
                id = "led-03",
                branchId = b2.id,
                partyType = "Dealer",
                partyId = d2.id,
                partyName = d2.shopName,
                partyPhone = d2.phone,
                entryType = "Credit",
                amount = 20000.0,
                balanceAfter = 20000.0,
                paymentMode = PaymentMode.UPI,
                dueDate = now - oneDay, // Overdue example
                settled = false,
                description = "Balance payable for OnePlus/Redmi lot",
                timestamp = now - 4 * oneDay
            ),
            LedgerEntry(
                id = "led-04",
                branchId = b2.id,
                partyType = "Customer",
                partyId = "cust-karthik",
                partyName = "Karthik Gowda",
                partyPhone = "+91 98452 77661",
                entryType = "Credit",
                amount = 10000.0,
                balanceAfter = 10000.0,
                paymentMode = PaymentMode.CASH,
                referenceId = "txn-02",
                imei = dev8.imei,
                dueDate = now + 5 * oneDay,
                settled = false,
                description = "Balance receivable on iPhone 13 (INV-BLR02-1043)",
                timestamp = now - 4 * oneHour
            )
        )
        ledgerEntries.forEach { put(Collections.LEDGER_ENTRIES, it.id, it) }

        // 8. SIM SALES
        val sims = listOf(
            SimSale(
                id = "sim-01",
                branchId = b1.id,
                operatorName = "Jio",
                mobileNumber = "9845099881",
                iccid = "89910009012345001",
                planName = "Jio True5G ₹299 FRC",
                customerName = "Ananya Iyer",
                customerPhone = "+91 98865 44321",
                saleAmount = 350.0,
                commission = 110.0,
                paymentMode = PaymentMode.UPI,
                timestamp = now - 2 * oneHour
            ),
            SimSale(
                id = "sim-02",
                branchId = b2.id,
                operatorName = "Airtel",
                mobileNumber = "9900177662",
                iccid = "89910009098765002",
                planName = "Airtel 5G ₹349 MNP",
                customerName = "Deepak Joshi",
                customerPhone = "+91 99001 77662",
                saleAmount = 350.0,
                commission = 125.0,
                paymentMode = PaymentMode.CASH,
                timestamp = now - 5 * oneHour
            ),
            SimSale(
                id = "sim-03",
                branchId = b3.id,
                operatorName = "Vi",
                mobileNumber = "9741055449",
                iccid = "89910009055443003",
                planName = "Vi Hero ₹299",
                customerName = "Sneha Patil",
                customerPhone = "+91 97410 55449",
                saleAmount = 300.0,
                commission = 95.0,
                paymentMode = PaymentMode.UPI,
                timestamp = now - 1 * oneDay
            )
        )
        sims.forEach { put(Collections.SIM_SALES, it.id, it) }

        // 9. PENDING ITEMS
        val pending = listOf(
            PendingItem(
                id = "pend-01",
                branchId = b2.id,
                deviceId = dev4.id,
                imei = dev4.imei,
                deviceTitle = dev4.displayTitle(),
                category = PendingCategory.REPAIR_PARTS,
                description = "Awaiting original iPhone 14 battery & speaker mesh replacement",
                assignedTo = "Rohan Das",
                estimatedCost = 2800.0,
                resolved = false,
                createdAt = now - 2 * oneDay
            ),
            PendingItem(
                id = "pend-02",
                branchId = b2.id,
                deviceId = dev4.id,
                imei = dev4.imei,
                deviceTitle = dev4.displayTitle(),
                category = PendingCategory.INCOMPLETE_KYC,
                description = "Customer Pooja Nair to upload clear back-side ID proof photo",
                assignedTo = "Rohan Das",
                resolved = false,
                createdAt = now - 2 * oneDay
            ),
            PendingItem(
                id = "pend-03",
                branchId = b1.id,
                deviceId = dev2.id,
                imei = dev2.imei,
                deviceTitle = dev2.displayTitle(),
                category = PendingCategory.MISSING_ACCESSORIES,
                description = "45W Samsung adapter pending from Metro Wholesale",
                assignedTo = "Neha Verma",
                estimatedCost = 1200.0,
                resolved = false,
                createdAt = now - oneDay
            )
        )
        pending.forEach { put(Collections.PENDING_ITEMS, it.id, it) }

        // 10. STOCK TRANSFER LOG
        val transfer = StockTransfer(
            id = "xfer-01",
            deviceId = dev5.id,
            imei = dev5.imei,
            deviceTitle = dev5.displayTitle(),
            fromBranchId = b1.id,
            fromBranchName = b1.name,
            toBranchId = b3.id,
            toBranchName = b3.name,
            transferredBy = "Aarav Sharma",
            notes = "Rebalanced Samsung inventory for Jayanagar weekend demand",
            timestamp = now - 3 * oneDay
        )
        put(Collections.STOCK_TRANSFERS, transfer.id, transfer)

        // 11. TAC CATALOG SEED & INITIAL CASHIFY RATE CACHE
        TacCatalog.builtInSpecs.forEach { spec ->
            put(Collections.TAC_CATALOG, spec.tac, spec)
            val rateId = com.mobicart.util.CashifySyncEngine.cacheKey(spec.brand, spec.model, spec.storage, DeviceGrade.A)
            put(
                Collections.CASHIFY_RATES,
                rateId,
                CashifyMarketRate(
                    id = rateId,
                    skuId = com.mobicart.util.CashifySyncEngine.normalizeSkuId(spec.brand, spec.model, spec.storage),
                    brand = spec.brand,
                    model = spec.model,
                    storage = spec.storage,
                    conditionGrade = DeviceGrade.A,
                    cashifySlug = com.mobicart.util.CashifySyncEngine.normalizeCashifySlug(spec.brand, spec.model, spec.storage),
                    rateAmount = (spec.baseBuybackPrice * 1.04).coerceAtLeast(1000.0),
                    sourceMode = CashifySourceMode.AUTO_SYNC,
                    fetchedAt = now - 2 * oneHour,
                    ttlExpiresAt = now + 4 * oneHour,
                    rawPayloadHash = com.mobicart.util.CashifySyncEngine.sha256("seed:$rateId"),
                    quoteReferenceUrl = com.mobicart.util.CashifySyncEngine.buildCashifyUrl(spec.brand, spec.model)
                )
            )
        }

        // 12. FOLLOW-UPS & REMINDERS SEED
        val followUps = listOf(
            FollowUpReminder(
                id = "rem-01",
                branchId = b2.id,
                module = "Dues Management",
                title = "Collect ₹10,000 balance from Karthik Gowda",
                partyName = "Karthik Gowda",
                partyPhone = "+91 98452 77661",
                imei = dev8.imei,
                referenceId = "led-04",
                scheduledAt = now + 4 * oneHour,
                notes = "Customer promised UPI payment this afternoon",
                createdBy = "Aarav Sharma"
            ),
            FollowUpReminder(
                id = "rem-02",
                branchId = b2.id,
                module = "KYC Register",
                title = "Verify Pooja Nair back-side ID proof",
                partyName = "Pooja Nair",
                partyPhone = "+91 97400 33445",
                imei = dev4.imei,
                referenceId = dev4.id,
                scheduledAt = now - 6 * oneHour, // Overdue
                notes = "Pending clear Aadhaar back photo",
                createdBy = "Rohan Das"
            ),
            FollowUpReminder(
                id = "rem-03",
                branchId = b1.id,
                module = "Dealer Buy",
                title = "Collect 45W charger & settle Metro Wholesale due",
                partyName = d1.shopName,
                partyPhone = d1.phone,
                referenceId = d1.id,
                scheduledAt = now + 2 * oneDay,
                notes = "Pending B2B balance ₹43,000",
                createdBy = "Neha Verma"
            ),
            FollowUpReminder(
                id = "rem-04",
                branchId = b1.id,
                module = "Sell Phone",
                title = "7-Day warranty check-in with Ananya Iyer",
                partyName = "Ananya Iyer",
                partyPhone = "+91 98865 44321",
                imei = dev7.imei,
                referenceId = dev7.id,
                scheduledAt = now + 5 * oneDay,
                notes = "Courtesy battery & feedback follow-up",
                createdBy = "Aarav Sharma"
            )
        )
        followUps.forEach { put(Collections.FOLLOW_UPS, it.id, it) }
    }
}
