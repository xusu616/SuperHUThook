package dev.xvsu.hutwatch

import org.junit.Assert.*
import org.junit.Test

class DeviceCodeTest {
    @Test fun acceptsEmptyAndPreservesLeadingZeroes() {
        assertTrue(isValidDeviceCode(""))
        assertTrue(isValidDeviceCode("001234"))
        assertTrue(isDeviceCodeDraft("001"))
        assertFalse(isValidDeviceCode("001"))
    }

    @Test fun rejectsIncompleteNonAsciiAndOverlongCodes() {
        for (code in listOf("12345", "1234567", "12a456", "１２３４５６", "123 45")) {
            assertFalse(code, isValidDeviceCode(code))
        }
    }
}
