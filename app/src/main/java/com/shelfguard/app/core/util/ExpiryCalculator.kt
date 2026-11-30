package com.shelfguard.app.core.util

import com.shelfguard.app.data.local.entity.ShelfLifeUnit
import java.time.LocalDate
import java.time.temporal.ChronoUnit

object ExpiryCalculator {

    data class WarningThresholds(
        val warningDaysBefore: Int,
        val discountDaysBefore: Int
    )

    enum class ExpiryTier {
        RED,       // Expired or expiring today
        ORANGE,    // Exceeded warning date (must remove)
        YELLOW,    // Exceeded discount date (apply discount)
        NORMAL     // Fresh
    }

    /**
     * Compute tier warning days according to total days of shelf life:
     * - >= 180 days (大于6个月): warning = 60, discount = 90
     * - 90..179 days: warning = 10, discount = 15
     * - 30..89 days: warning = 5, discount = 7
     * - < 30 days: warning = 1, discount = 2
     */
    fun calculateWarningThresholds(shelfLifeDays: Int): WarningThresholds {
        return when {
            shelfLifeDays >= 365 -> WarningThresholds(warningDaysBefore = 60, discountDaysBefore = 90)
            shelfLifeDays >= 180 -> WarningThresholds(warningDaysBefore = 60, discountDaysBefore = 90)
            shelfLifeDays >= 90  -> WarningThresholds(warningDaysBefore = 10, discountDaysBefore = 15)
            shelfLifeDays >= 30  -> WarningThresholds(warningDaysBefore = 5,  discountDaysBefore = 7)
            else                 -> WarningThresholds(warningDaysBefore = 1,  discountDaysBefore = 2)
        }
    }

    fun approximateDays(shelfLifeValue: Int, shelfLifeUnit: ShelfLifeUnit): Int {
        return when (shelfLifeUnit) {
            ShelfLifeUnit.DAY -> shelfLifeValue
            ShelfLifeUnit.MONTH -> shelfLifeValue * 30
            ShelfLifeUnit.YEAR -> shelfLifeValue * 365
            ShelfLifeUnit.EXP_ONLY -> 0
        }
    }

    fun calculateWarningThresholds(value: Int, unit: ShelfLifeUnit): WarningThresholds {
        if (unit == ShelfLifeUnit.EXP_ONLY) {
            return WarningThresholds(warningDaysBefore = 3, discountDaysBefore = 7)
        }
        val days = approximateDays(value, unit)
        return calculateWarningThresholds(days)
    }

    /**
     * Calculate expiry date from production date:
     * - MONTH: plusMonths(value)
     * - DAY: plusDays(value)
     * - YEAR: plusYears(value)
     * - EXP_ONLY: input date is already expiry date
     */
    fun calculateExpiryDate(
        inputDate: LocalDate,
        shelfLifeValue: Int,
        shelfLifeUnit: ShelfLifeUnit
    ): LocalDate {
        return when (shelfLifeUnit) {
            ShelfLifeUnit.DAY -> inputDate.plusDays(shelfLifeValue.toLong())
            ShelfLifeUnit.MONTH -> inputDate.plusMonths(shelfLifeValue.toLong())
            ShelfLifeUnit.YEAR -> inputDate.plusYears(shelfLifeValue.toLong())
            ShelfLifeUnit.EXP_ONLY -> inputDate
        }
    }

    fun calculateTriggerDates(
        expiryDate: LocalDate,
        warningDaysBefore: Int,
        discountDaysBefore: Int
    ): Pair<LocalDate, LocalDate> {
        val warningTriggerDate = expiryDate.minusDays(warningDaysBefore.toLong())
        val discountTriggerDate = expiryDate.minusDays(discountDaysBefore.toLong())
        return Pair(warningTriggerDate, discountTriggerDate)
    }

    fun determineExpiryTier(
        today: LocalDate,
        expiryDate: LocalDate,
        warningTriggerDate: LocalDate,
        discountTriggerDate: LocalDate
    ): ExpiryTier {
        return when {
            !today.isBefore(expiryDate) -> ExpiryTier.RED
            !today.isBefore(warningTriggerDate) -> ExpiryTier.ORANGE
            !today.isBefore(discountTriggerDate) -> ExpiryTier.YELLOW
            else -> ExpiryTier.NORMAL
        }
    }

    fun daysRemaining(today: LocalDate, expiryDate: LocalDate): Long {
        return ChronoUnit.DAYS.between(today, expiryDate)
    }
}
