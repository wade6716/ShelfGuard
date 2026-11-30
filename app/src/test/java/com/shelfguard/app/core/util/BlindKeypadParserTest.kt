package com.shelfguard.app.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BlindKeypadParserTest {

    private val midYearRef = LocalDate.of(2026, 6, 15)
    private val janRef = LocalDate.of(2026, 1, 10)
    private val novRef = LocalDate.of(2026, 11, 20)

    @Test
    fun testStandard4DigitProdDate() {
        val parsed = BlindKeypadParser.parse("0518", isExpMode = false, referenceDate = midYearRef)
        assertEquals(LocalDate.of(2026, 5, 18), parsed)
    }

    @Test
    fun testCrossYearProductionDateHandling() {
        // Clerk is in January 2026, enters "1225" (Dec 25)
        // With current year 2026, Dec 25 would be in future.
        // It should automatically roll back to 2025-12-25.
        val parsedCrossYear = BlindKeypadParser.parse("1225", isExpMode = false, referenceDate = janRef)
        assertEquals(LocalDate.of(2025, 12, 25), parsedCrossYear)

        // Clerk enters "0105" (Jan 5) in January 2026 -> 2026-01-05
        val parsedCurrentYear = BlindKeypadParser.parse("0105", isExpMode = false, referenceDate = janRef)
        assertEquals(LocalDate.of(2026, 1, 5), parsedCurrentYear)
    }

    @Test
    fun testCrossYearExpiryDateHandling() {
        // Clerk is in November 2026, entering expiry date "0215" (Feb 15)
        // With current year 2026, Feb 15 is in past.
        // It should automatically roll forward to 2027-02-15.
        val parsedExp = BlindKeypadParser.parse("0215", isExpMode = true, referenceDate = novRef)
        assertEquals(LocalDate.of(2027, 2, 15), parsedExp)
    }

    @Test
    fun test6DigitYearMonthDay() {
        val parsed6 = BlindKeypadParser.parse("251120", isExpMode = false, referenceDate = midYearRef)
        assertEquals(LocalDate.of(2025, 11, 20), parsed6)

        val parsed6Next = BlindKeypadParser.parse("260308", isExpMode = false, referenceDate = midYearRef)
        assertEquals(LocalDate.of(2026, 3, 8), parsed6Next)
    }

    @Test
    fun test8DigitFullDate() {
        val parsed8 = BlindKeypadParser.parse("20251120", isExpMode = false, referenceDate = midYearRef)
        assertEquals(LocalDate.of(2025, 11, 20), parsed8)
    }

    @Test
    fun testExplicitSelectedYear() {
        // Clerk explicitly selects year 2025, types "1010" for a product from last year
        val parsed = BlindKeypadParser.parse("1010", isExpMode = false, selectedYear = 2025, referenceDate = novRef)
        assertEquals(LocalDate.of(2025, 10, 10), parsed)
    }

    @Test
    fun testInvalidInputs() {
        assertNull(BlindKeypadParser.parse("9999", isExpMode = false, referenceDate = midYearRef))
        assertNull(BlindKeypadParser.parse("1301", isExpMode = false, referenceDate = midYearRef)) // month 13
        assertNull(BlindKeypadParser.parse("123", isExpMode = false, referenceDate = midYearRef))  // 3 digits
        assertNull(BlindKeypadParser.parse("12345", isExpMode = false, referenceDate = midYearRef)) // 5 digits
    }

    @Test
    fun testIsPotentialYearPrefix() {
        assertTrue(BlindKeypadParser.isPotentialYearPrefix("20", 2026))
        assertTrue(BlindKeypadParser.isPotentialYearPrefix("25", 2026))
        assertTrue(BlindKeypadParser.isPotentialYearPrefix("26", 2026))
        assertTrue(BlindKeypadParser.isPotentialYearPrefix("27", 2026))

        // Regular months
        assertFalse(BlindKeypadParser.isPotentialYearPrefix("05", 2026))
        assertFalse(BlindKeypadParser.isPotentialYearPrefix("10", 2026))
        assertFalse(BlindKeypadParser.isPotentialYearPrefix("12", 2026))
    }
}
