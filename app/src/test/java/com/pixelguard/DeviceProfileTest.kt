package com.pixelguard

import com.pixelguard.core.model.DeviceProfile
import com.pixelguard.core.model.OemFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceProfileTest {

    @Test
    fun detectsPocoF7ProAsHyperOsSnapdragon() {
        val profile = DeviceProfile.detect(
            manufacturer = "Xiaomi",
            brand = "POCO",
            model = "24117RK2CG",
            socModel = "SM8650-AB"
        )
        assertEquals(OemFamily.XIAOMI_HYPEROS, profile.oemFamily)
        assertEquals("Snapdragon", profile.chipLabel)
        assertTrue(profile.isHyperOsFamily)
    }

    @Test
    fun detectsGooglePixelAsTensor() {
        val profile = DeviceProfile.detect(
            manufacturer = "Google",
            brand = "google",
            model = "Pixel 9 Pro",
            socModel = "Tensor G4"
        )
        assertEquals(OemFamily.PIXEL, profile.oemFamily)
        assertEquals("Tensor", profile.chipLabel)
        assertFalse(profile.isHyperOsFamily)
    }

    @Test
    fun detectsSamsungAndMediaTekDevicesCleanly() {
        val s25 = DeviceProfile.detect("samsung", "samsung", "SM-S9310", "SM8750")
        assertEquals(OemFamily.SAMSUNG, s25.oemFamily)
        assertEquals("Snapdragon", s25.chipLabel)

        val mtk = DeviceProfile.detect("Xiaomi", "Redmi", "Redmi K80 Ultra", "MT6991")
        assertEquals(OemFamily.XIAOMI_HYPEROS, mtk.oemFamily)
        assertEquals("Dimensity", mtk.chipLabel)
    }
}
