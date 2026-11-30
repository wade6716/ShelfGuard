package com.shelfguard.app.core.util

import com.shelfguard.app.data.local.entity.ShelfLifeUnit
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ExpiryCalculatorTest {

    @Test
    fun testWarningThresholdsByDays() {
        val tier365 = ExpiryCalculator.calculateWarningThresholds(365)
        assertEquals(60, tier365.warningDaysBefore)
        assertEquals(90, tier365.discountDaysBefore)

        val tier200 = ExpiryCalculator.calculateWarningThresholds(200)
        assertEquals(60, tier200.warningDaysBefore)
        assertEquals(90, tier200.discountDaysBefore)

        val tier120 = ExpiryCalculator.calculateWarningThresholds(120)
        assertEquals(10, tier120.warningDaysBefore)
        assertEquals(15, tier120.discountDaysBefore)

        val tier60 = ExpiryCalculator.calculateWarningThresholds(60)
        assertEquals(5, tier60.warningDaysBefore)
        assertEquals(7, tier60.discountDaysBefore)

        val tier15 = ExpiryCalculator.calculateWarningThresholds(15)
        assertEquals(1, tier15.warningDaysBefore)
        assertEquals(2, tier15.discountDaysBefore)
    }

    @Test
    fun testExpiryDateCalculationUnits() {
        val prodDate = LocalDate.of(2026, 1, 15)

        // Day
        val expDays = ExpiryCalculator.calculateExpiryDate(prodDate, 30, ShelfLifeUnit.DAY)
        assertEquals(LocalDate.of(2026, 2, 14), expDays)

        // Month
        val expMonths = ExpiryCalculator.calculateExpiryDate(prodDate, 6, ShelfLifeUnit.MONTH)
        assertEquals(LocalDate.of(2026, 7, 15), expMonths)

        // Month end edge case
        val jan31 = LocalDate.of(2026, 1, 31)
        val febEnd = ExpiryCalculator.calculateExpiryDate(jan31, 1, ShelfLifeUnit.MONTH)
        assertEquals(LocalDate.of(2026, 2, 28), febEnd)

        // Year
        val expYears = ExpiryCalculator.calculateExpiryDate(prodDate, 2, ShelfLifeUnit.YEAR)
        assertEquals(LocalDate.of(2028, 1, 15), expYears)

        // Exp Only
        val expOnly = ExpiryCalculator.calculateExpiryDate(prodDate, 0, ShelfLifeUnit.EXP_ONLY)
        assertEquals(prodDate, expOnly)
    }

    @Test
    fun testTriggerDatesAndTiers() {
        val expiryDate = LocalDate.of(2026, 11, 20)
        val (warningTrigger, discountTrigger) = ExpiryCalculator.calculateTriggerDates(
            expiryDate = expiryDate,
            warningDaysBefore = 20,
            discountDaysBefore = 30
        )

        assertEquals(LocalDate.of(2026, 10, 31), warningTrigger)
        assertEquals(LocalDate.of(2026, 10, 21), discountTrigger)

        // Test tiers
        val todayRed = LocalDate.of(2026, 11, 20)
        val tierRed = ExpiryCalculator.determineExpiryTier(todayRed, expiryDate, warningTrigger, discountTrigger)
        assertEquals(ExpiryCalculator.ExpiryTier.RED, tierRed)

        val todayOrange = LocalDate.of(2026, 11, 5)
        val tierOrange = ExpiryCalculator.determineExpiryTier(todayOrange, expiryDate, warningTrigger, discountTrigger)
        assertEquals(ExpiryCalculator.ExpiryTier.ORANGE, tierOrange)

        val todayYellow = LocalDate.of(2026, 10, 25)
        val tierYellow = ExpiryCalculator.determineExpiryTier(todayYellow, expiryDate, warningTrigger, discountTrigger)
        assertEquals(ExpiryCalculator.ExpiryTier.YELLOW, tierYellow)

        val todayFresh = LocalDate.of(2026, 10, 1)
        val tierFresh = ExpiryCalculator.determineExpiryTier(todayFresh, expiryDate, warningTrigger, discountTrigger)
        assertEquals(ExpiryCalculator.ExpiryTier.NORMAL, tierFresh)
    }
}
