package com.shelfguard.app.core.util

import java.time.LocalDate

object BlindKeypadParser {

    /**
     * Parses numeric digits typed on keypad into a valid LocalDate.
     * Supports:
     * - 6 digits: YYMMDD (e.g. 251015 -> 2025-10-15).
     *   Since 2020-2029 years (20..29) never overlap with months (01..12),
     *   6-digit YYMMDD has zero ambiguity with 4-digit MMDD!
     * - 4 digits: MMDD (with selectedYear or smart cross-year deduction)
     * - 8 digits: YYYYMMDD
     *
     * @param input Raw digit string
     * @param isExpMode True if recording Expiry Date (EXP_ONLY), False if recording Production Date
     * @param selectedYear Explicit year chosen by clerk (e.g. 2025, 2026), null for auto deduction
     * @param referenceDate Reference date for current time (defaults to LocalDate.now())
     */
    fun parse(
        input: String,
        isExpMode: Boolean = false,
        selectedYear: Int? = null,
        referenceDate: LocalDate = LocalDate.now()
    ): LocalDate? {
        val digits = input.filter { it.isDigit() }
        return when (digits.length) {
            4 -> parse4Digits(digits, isExpMode, selectedYear, referenceDate)
            6 -> parse6Digits(digits)
            8 -> parse8Digits(digits)
            else -> null
        }
    }

    /**
     * Checks if the digit sequence starts with a year (e.g. 20..29 or 202x)
     * rather than a month (01..12).
     */
    fun isYearFirstInput(digits: String): Boolean {
        if (digits.isEmpty()) return false
        if (digits.startsWith("2")) {
            // In the 2020s, year starts with 2 (20..29 or 202x).
            // A month never starts with 2 (max month is 12).
            return true
        }
        return false
    }

    private fun parse4Digits(
        digits: String,
        isExpMode: Boolean,
        selectedYear: Int?,
        referenceDate: LocalDate
    ): LocalDate? {
        val month = digits.substring(0, 2).toIntOrNull() ?: return null
        val day = digits.substring(2, 4).toIntOrNull() ?: return null

        if (month !in 1..12 || day !in 1..31) return null

        val targetYear = selectedYear ?: referenceDate.year
        val candidate = tryConstructDate(targetYear, month, day)
            ?: tryConstructLeapFallback(targetYear, month, day, isExpMode)
            ?: return null

        // If clerk explicitly specified a year (e.g. 2025), honor it directly
        if (selectedYear != null) {
            return candidate
        }

        return if (!isExpMode) {
            // Production date cannot be after today. If candidate is in the future, clerk is scanning last year's inventory.
            if (candidate.isAfter(referenceDate)) {
                candidate.minusYears(1)
            } else {
                candidate
            }
        } else {
            // Expiry date mode: if candidate is in the past, roll forward to next year
            if (candidate.isBefore(referenceDate)) {
                candidate.plusYears(1)
            } else {
                candidate
            }
        }
    }

    private fun parse6Digits(digits: String): LocalDate? {
        val yy = digits.substring(0, 2).toIntOrNull() ?: return null
        val month = digits.substring(2, 4).toIntOrNull() ?: return null
        val day = digits.substring(4, 6).toIntOrNull() ?: return null

        if (month !in 1..12 || day !in 1..31) return null
        val year = 2000 + yy
        return tryConstructDate(year, month, day)
    }

    private fun parse8Digits(digits: String): LocalDate? {
        val year = digits.substring(0, 4).toIntOrNull() ?: return null
        val month = digits.substring(4, 6).toIntOrNull() ?: return null
        val day = digits.substring(6, 8).toIntOrNull() ?: return null

        if (month !in 1..12 || day !in 1..31) return null
        return tryConstructDate(year, month, day)
    }

    /**
     * Determines whether the 4-digit input might be the start of a year (e.g. "2026", "2511")
     * rather than MMDD.
     */
    fun isPotentialYearPrefix(digits: String, referenceYear: Int = LocalDate.now().year): Boolean {
        return isYearFirstInput(digits)
    }

    private fun tryConstructDate(year: Int, month: Int, day: Int): LocalDate? {
        return try {
            LocalDate.of(year, month, day)
        } catch (e: Exception) {
            null
        }
    }

    private fun tryConstructLeapFallback(
        year: Int,
        month: Int,
        day: Int,
        isExpMode: Boolean
    ): LocalDate? {
        if (month == 2 && day == 29) {
            return try {
                if (isExpMode) LocalDate.of(year, 3, 1) else LocalDate.of(year, 2, 28)
            } catch (e: Exception) {
                null
            }
        }
        return null
    }
}
