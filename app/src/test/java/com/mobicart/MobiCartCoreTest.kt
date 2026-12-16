package com.mobicart

import com.mobicart.data.model.DeviceStatus
import com.mobicart.data.model.DiagnosticReport
import com.mobicart.data.model.PhoneDevice
import com.mobicart.data.model.TacCatalog
import com.mobicart.ui.components.extract15DigitImei
import com.mobicart.util.ImageCompressor
import org.junit.Assert.*
import org.junit.Test

class MobiCartCoreTest {

    @Test
    fun `tac lookup auto-fills device specs from generated valid imei`() {
        val imei = TacCatalog.generateValidImeiForTac("35678911", "123456")
        assertTrue("Expected valid 15-digit Luhn IMEI", TacCatalog.isValidLuhnImei(imei))
        val spec = TacCatalog.lookupByImei(imei)
        assertNotNull(spec)
        assertEquals("Apple", spec?.brand)
        assertEquals("iPhone 15 Pro", spec?.model)
        assertEquals("256 GB", spec?.storage)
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
}
