package com.mobicart

import com.mobicart.data.model.*
import com.mobicart.data.repository.MobiCartBackupPayload
import com.mobicart.ui.components.DateFilterState
import com.mobicart.ui.components.DateRangePreset
import com.mobicart.ui.components.extract15DigitImei
import com.mobicart.util.BackupManager
import com.mobicart.util.ExcelXlsxExporter
import com.mobicart.util.GeminiModelManager
import com.mobicart.util.ImageCompressor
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
}
