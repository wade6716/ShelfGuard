package com.shelfguard.app.core.util

import java.time.LocalDate
import java.util.regex.Pattern

enum class OcrDateType {
    PRODUCTION,
    EXPIRY,
    UNKNOWN
}

data class DateParseResult(
    val date: LocalDate,
    val isHighConfidence: Boolean,
    val dateType: OcrDateType = OcrDateType.UNKNOWN
)

object ProductionDateParser {

    // Matches dates with explicit separators: 2025.10.15, 2025-10-15, 2025/10/15, 2025年10月15日, 25.10.15, 25-10-15, etc.
    private val SEPARATED_DATE_REGEX = Pattern.compile(
        "(?<!\\d)(20[2-3]\\d|[2-3]\\d)[\\s.\\-/年]+(0?[1-9]|1[0-2])[\\s.\\-/月]+(0?[1-9]|[12]\\d|3[01])[\\s日]*(?!\\d)"
    )

    // Matches compact 8-digit dates: 20251015, 20260408
    private val COMPACT_8_DIGIT_REGEX = Pattern.compile(
        "(?<!\\d)(20[2-3]\\d)(0[1-9]|1[0-2])(0[1-9]|[12]\\d|3[01])(?!\\d)"
    )

    // Matches compact 6-digit dates: 251015, 260301 (usually following a keyword or separator)
    private val COMPACT_6_DIGIT_REGEX = Pattern.compile(
        "(?<!\\d)([2-3]\\d)(0[1-9]|1[0-2])(0[1-9]|[12]\\d|3[01])(?!\\d)"
    )

    private val MFG_KEYWORDS = listOf("生产日期", "生产日", "生产", "PD", "MFG", "PROD")
    private val EXP_KEYWORDS = listOf("保质期至", "有效期至", "到期日", "失效日期", "EXP", "BEST BEFORE", "BB")
    private val NEUTRAL_KEYWORDS = listOf("日期", "DATE", "合格")

    private val EXCLUDE_PATTERNS = listOf(
        Pattern.compile("GB/?T?\\s*\\d+", Pattern.CASE_INSENSITIVE),
        Pattern.compile("SC1\\d+", Pattern.CASE_INSENSITIVE),
        Pattern.compile("69\\d{10,12}") // standard EAN-13 barcodes
    )

    /**
     * Clean character confusion commonly produced by OCR on dot-matrix or ink-jet text.
     * Replaces visually similar letters with digits.
     */
    fun normalizeOcrText(raw: String): String {
        val sb = StringBuilder()
        for (ch in raw) {
            val normalized = when (ch) {
                'O', 'o', 'Q' -> '0'
                'I', 'l', '|' -> '1'
                'Z', 'z' -> '2'
                'S', 's' -> '5'
                'B' -> '8'
                else -> ch
            }
            sb.append(normalized)
        }
        return sb.toString()
    }

    /**
     * Parses structured OCR result (lines + fullText) using semantic anchor matching.
     * Distinguishes PRODUCTION vs EXPIRY vs UNKNOWN keywords so an expiry label
     * is never silently mistaken for a production date.
     */
    fun extractWithConfidence(
        lines: List<String>,
        fullText: String,
        referenceDate: LocalDate = LocalDate.now()
    ): DateParseResult? {
        if (lines.isEmpty() && fullText.isBlank()) return null

        // 1a. Explicit Production Date anchor (High Confidence)
        for (line in lines) {
            val trimmed = line.trim()
            if (MFG_KEYWORDS.any { trimmed.contains(it, ignoreCase = true) }) {
                val date = parseSingleLine(trimmed, referenceDate, hasKeywordContext = true)
                if (date != null && !date.isAfter(referenceDate.plusDays(1))) {
                    return DateParseResult(date, isHighConfidence = true, dateType = OcrDateType.PRODUCTION)
                }
            }
        }

        // 1b. Explicit Expiry Date anchor (High Confidence)
        for (line in lines) {
            val trimmed = line.trim()
            if (EXP_KEYWORDS.any { trimmed.contains(it, ignoreCase = true) }) {
                val date = parseSingleLine(trimmed, referenceDate, hasKeywordContext = true)
                if (date != null) {
                    return DateParseResult(date, isHighConfidence = true, dateType = OcrDateType.EXPIRY)
                }
            }
        }

        // 1c. Neutral anchor (e.g. "合格 2026-05-01")
        for (line in lines) {
            val trimmed = line.trim()
            if (NEUTRAL_KEYWORDS.any { trimmed.contains(it, ignoreCase = true) }) {
                val date = parseSingleLine(trimmed, referenceDate, hasKeywordContext = true)
                if (date != null) {
                    return DateParseResult(date, isHighConfidence = true, dateType = OcrDateType.UNKNOWN)
                }
            }
        }

        // 2. Line-by-line search for standard separated dates
        for (line in lines) {
            val trimmed = line.trim()
            val date = parseSingleLine(trimmed, referenceDate, hasKeywordContext = false)
            if (date != null) {
                val isHigh = trimmed.contains("202") || trimmed.contains("203")
                return DateParseResult(date, isHighConfidence = isHigh, dateType = OcrDateType.UNKNOWN)
            }
        }

        // 3. Fallback: Parse full raw text
        val fallbackDate = extractValidDate(fullText, referenceDate)
        return fallbackDate?.let { DateParseResult(it, isHighConfidence = false, dateType = OcrDateType.UNKNOWN) }
    }

    /**
     * Parse date from OCR text string.
     * Returns LocalDate if a valid date within [referenceDate - 5 years, referenceDate + 3 years] is found.
     */
    fun extractValidDate(
        rawText: String,
        referenceDate: LocalDate = LocalDate.now(),
        hasKeywordContext: Boolean = false
    ): LocalDate? {
        if (rawText.isBlank()) return null
        return parseSingleLine(rawText, referenceDate, hasKeywordContext)
    }

    private fun parseSingleLine(
        raw: String,
        referenceDate: LocalDate,
        hasKeywordContext: Boolean
    ): LocalDate? {
        var text = raw
        for (pattern in EXCLUDE_PATTERNS) {
            text = pattern.matcher(text).replaceAll(" ")
        }

        val normalized = normalizeOcrText(text)
        val minAllowed = referenceDate.minusYears(5)
        val maxAllowed = referenceDate.plusYears(3)

        // Try 1: Separated date (e.g. 2025.10.15, 2025-10-15, 2025年10月15日, 25.10.15)
        val separatedMatcher = SEPARATED_DATE_REGEX.matcher(normalized)
        while (separatedMatcher.find()) {
            val rawYear = separatedMatcher.group(1) ?: continue
            val rawMonth = separatedMatcher.group(2) ?: continue
            val rawDay = separatedMatcher.group(3) ?: continue

            val year = if (rawYear.length == 2) 2000 + rawYear.toInt() else rawYear.toInt()
            val month = rawMonth.toInt()
            val day = rawDay.toInt()

            val date = tryConstructDate(year, month, day) ?: continue
            if (!date.isBefore(minAllowed) && !date.isAfter(maxAllowed)) {
                return date
            }
        }

        // Try 2: Compact 8-digit date (e.g. 20251015)
        val compact8Matcher = COMPACT_8_DIGIT_REGEX.matcher(normalized)
        while (compact8Matcher.find()) {
            val year = compact8Matcher.group(1)?.toIntOrNull() ?: continue
            val month = compact8Matcher.group(2)?.toIntOrNull() ?: continue
            val day = compact8Matcher.group(3)?.toIntOrNull() ?: continue

            val date = tryConstructDate(year, month, day) ?: continue
            if (!date.isBefore(minAllowed) && !date.isAfter(maxAllowed)) {
                return date
            }
        }

        // Try 3: Compact 6-digit date (e.g. 251015) - only with keyword context
        if (hasKeywordContext) {
            val compact6Matcher = COMPACT_6_DIGIT_REGEX.matcher(normalized)
            while (compact6Matcher.find()) {
                val yy = compact6Matcher.group(1)?.toIntOrNull() ?: continue
                val month = compact6Matcher.group(2)?.toIntOrNull() ?: continue
                val day = compact6Matcher.group(3)?.toIntOrNull() ?: continue

                val year = 2000 + yy
                val date = tryConstructDate(year, month, day) ?: continue
                if (!date.isBefore(minAllowed) && !date.isAfter(maxAllowed)) {
                    return date
                }
            }
        }

        return null
    }

    private fun tryConstructDate(year: Int, month: Int, day: Int): LocalDate? {
        return try {
            LocalDate.of(year, month, day)
        } catch (_: Exception) {
            null
        }
    }
}
